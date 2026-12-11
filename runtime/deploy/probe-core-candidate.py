#!/usr/bin/env python3
"""Boot a candidate Core with temporary settings in an isolated Shroot launch."""

import argparse
from importlib.metadata import version
from pathlib import Path
import runpy
import socket
import sqlite3
import subprocess
import sys
import tempfile
import time
from urllib.error import HTTPError, URLError
from urllib.request import build_opener, ProxyHandler


def verify(expected, port, seconds, checkpoint=None, manifest=None,
           checkpoint_output=None, restore_checkpoint=None):
    installed = version("homeassistant")
    if installed != expected:
        raise ValueError(f"Expected Core {expected}, found {installed}")

    with socket.socket() as test:
        test.bind(("127.0.0.1", port))
    origin = f"http://127.0.0.1:{port}"
    request = build_opener(ProxyHandler({}))

    def status(path):
        try:
            with request.open(origin + path, timeout=2) as response:
                return response.status
        except HTTPError as error:
            return error.code
        except (URLError, TimeoutError):
            return 0

    with tempfile.TemporaryDirectory(prefix="core-probe-") as work:
        workspace = Path(work)
        config = workspace / "config"
        previous_runs = set()
        if restore_checkpoint:
            commands = runpy.run_path(str(checkpoint))
            if commands["restore"](restore_checkpoint, config) == manifest:
                raise ValueError("Migration probe requires a checkpoint from another Core image")
            previous_runs = recorder_runs(config)
            if not previous_runs:
                raise ValueError("Migration checkpoint has no closed recorder run")
        else:
            config.mkdir()
            (config / "configuration.yaml").write_text(
                f"frontend:\napi:\nhttp:\n  server_host: 127.0.0.1\n  server_port: {port}\n"
                + ("recorder:\n" if checkpoint else "")
            )
        started = config / ".probe-started"
        started.unlink(missing_ok=True)
        log_path = workspace / "probe.log"
        with log_path.open("wb") as log:
            # Shroot's isolated network has TCP loopback but no source-IP
            # discovery via the UDP route probes that Core normally uses.
            boot = """
import runpy
from pathlib import Path
import sys
from homeassistant.components import http
from homeassistant.const import EVENT_HOMEASSISTANT_STARTED

config_path = Path(sys.argv[-1])
original_load_http = http.async_load_config

async def load_http(hass, config):
    async def started(_event):
        (config_path / ".probe-started").touch()
    hass.bus.async_listen_once(EVENT_HOMEASSISTANT_STARTED, started)
    return await original_load_http(hass, config)

async def local_address(_hass):
    return "127.0.0.1"

http.async_get_source_ip = local_address
http.async_load_config = load_http
runpy.run_module("homeassistant", run_name="__main__", alter_sys=True)
"""
            core = subprocess.Popen(
                [sys.executable, "-c", boot, "--config", str(config)],
                stdout=log, stderr=subprocess.STDOUT,
            )
        try:
            deadline = time.monotonic() + seconds
            while time.monotonic() < deadline and core.poll() is None:
                if started.is_file() and status("/") == 200 and status("/api/") == 401:
                    print(f"Core {installed}: interfaz HTTP 200, API sin autenticación HTTP 401", flush=True)
                    break
                time.sleep(2)
            else:
                with log_path.open("rb") as log:
                    # The first errors identify the cause. Later messages tend
                    # to list the integrations blocked by it.
                    sys.stderr.write(log.read(4000).decode("utf-8", "replace"))
                raise RuntimeError("Core did not pass the HTTP readiness check")
        finally:
            if core.poll() is None:
                core.terminate()
                try:
                    core.wait(timeout=20)
                except subprocess.TimeoutExpired:
                    core.kill()
                    core.wait(timeout=10)
        if checkpoint:
            if core.returncode != 0:
                raise RuntimeError(f"Core did not stop cleanly ({core.returncode})")
            started.unlink(missing_ok=True)
            print(f"Core stopped with status {core.returncode}", flush=True)
            verify_checkpoint(workspace, config, checkpoint, manifest, checkpoint_output, previous_runs)


def verify_checkpoint(workspace, config, checkpoint, manifest, checkpoint_output, previous_runs):
    commands = runpy.run_path(str(checkpoint))
    snapshot, restored = workspace / "snapshot", workspace / "restored"
    commands["create"](config, snapshot, manifest)
    if commands["restore"](snapshot, restored) != manifest:
        raise RuntimeError("Checkpoint changed the version identity")
    if (config / "configuration.yaml").read_bytes() != (restored / "configuration.yaml").read_bytes():
        raise RuntimeError("Checkpoint changed the configuration")
    if not previous_runs < recorder_runs(restored):
        raise RuntimeError("Restored database did not preserve the previous runs and record a new one")
    if checkpoint_output:
        commands["create"](config, checkpoint_output, manifest)
    print("Copia restaurada con la configuración y el historial de un Core real")


def recorder_runs(config):
    database = config / "home-assistant_v2.db"
    with sqlite3.connect(database.as_uri() + "?mode=ro", uri=True) as db:
        row = db.execute("PRAGMA quick_check").fetchone()
        if row != ("ok",):
            raise RuntimeError("Restored database failed integrity check")
        return set(db.execute("SELECT run_id, start, end FROM recorder_runs WHERE end IS NOT NULL"))


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("version")
    parser.add_argument("--port", type=int, default=18128)
    parser.add_argument("--seconds", type=int, default=155)
    parser.add_argument("--checkpoint", type=Path)
    parser.add_argument("--manifest")
    parser.add_argument("--checkpoint-output", type=Path)
    parser.add_argument("--restore-checkpoint", type=Path)
    args = parser.parse_args()
    if (args.checkpoint is None) != (args.manifest is None):
        parser.error("--checkpoint and --manifest must be given together")
    if (args.checkpoint_output or args.restore_checkpoint) and not args.checkpoint:
        parser.error("--checkpoint and --manifest are required for migration probes")
    verify(args.version, args.port, args.seconds, args.checkpoint, args.manifest,
           args.checkpoint_output, args.restore_checkpoint)


if __name__ == "__main__":
    main()
