"""Update only the HTTP listener managed by Home Runtime."""
import ipaddress
import hashlib
import json
import os
from pathlib import Path
import re
import socket
import sys
import tempfile

MANAGED_HTTP = ".home-runtime-http.yaml"
# Same as homeassistant.components.onboarding.const.STEPS. Importing that module loads most of
# Home Assistant and took about 18 s on the Streamer before every start.
ONBOARDING_STEPS = ("user", "core_config", "analytics", "integration")


def listener_path(config):
    settings = config / "configuration.yaml"
    managed = config / MANAGED_HTTP
    if (not settings.is_symlink() and settings.is_file()
            and not managed.is_symlink() and managed.is_file()
            and not re.search(r"(?m)^http[ \t]*:", settings.read_text())):
        return managed
    return settings


def managed_listener(port):
    return re.compile(
        r"(?m)^(http:\n  server_host: )(127\.0\.0\.1|\[127\.0\.0\.1, [0-9.]+\])"
        r"(\n  server_port: " + re.escape(port) + r"$)"
    )


def configured_port(settings, fallback):
    managed = listener_path(settings.parent)
    source = managed.read_text()
    candidates = re.findall(r"(?m)^  server_port: ([0-9]{1,5})$", source)
    ports = [port for port in set(candidates) if managed_listener(port).search(source)]
    port = ports[0] if len(ports) == 1 else fallback
    if managed.name != MANAGED_HTTP:
        return port
    storage = settings.parent / ".storage" / "http"
    if storage.is_symlink() or storage.parent.is_symlink():
        return ""
    try:
        document = json.loads(storage.read_text())
        data = document["data"]
        stable = data["stable"]
        match = managed_listener(port).fullmatch(source.rstrip("\n"))
        if (match and document["key"] == "http" and document["version"] == 3
                and data.get("pending") is None
                and stable.get("server_port") == int(port)
                and stable.get("server_host") == match[2].strip("[]").split(", ")):
            return port
    except (OSError, KeyError, TypeError, ValueError, AttributeError):
        pass
    return ""


def withdraw_stale_listener(config, port, address):
    settings = listener_path(config)
    if settings.is_symlink() or not settings.is_file():
        return 0
    matches = list(managed_listener(port).finditer(settings.read_text()))
    if len(matches) == 1 and matches[0][2] not in ("127.0.0.1", f"[127.0.0.1, {address}]"):
        return change_listener(config, port, "")
    return 0


def change_listener(config, port, address):
    settings = config / "configuration.yaml"
    if settings.is_symlink():
        return 12
    host = "127.0.0.1"
    if address:
        candidate = ipaddress.IPv4Address(address)
        if not any(candidate in ipaddress.IPv4Network(network)
                   for network in ("10.0.0.0/8", "172.16.0.0/12", "192.168.0.0/16")):
            return 13
        try:
            onboarding = json.loads((config / ".storage" / "onboarding").read_text())
            if not set(ONBOARDING_STEPS).issubset(onboarding["data"]["done"]):
                return 11
        except (FileNotFoundError, KeyError, TypeError, ValueError):
            return 11
        host = f"[127.0.0.1, {candidate}]"

    return update_listener(config, port, host)


def change_port(config, port, requested_port):
    if not requested_port.isascii() or not requested_port.isdecimal() or len(requested_port) > 5:
        return 14
    requested_port = str(int(requested_port))
    if not 1024 <= int(requested_port) <= 65535:
        return 14
    if requested_port == port:
        return 0
    return update_listener(config, port, None, requested_port)


def update_listener(config, port, host, requested_port=None):
    if recover_listener(config) != 0:
        return 12
    settings = listener_path(config)
    if settings.is_symlink() or not settings.is_file():
        return 12
    original = settings.read_text()
    managed = managed_listener(port)
    matches = list(managed.finditer(original))
    if len(matches) != 1:
        return 12
    if requested_port is None:
        requested_port = port
    if host is None:
        host = matches[0][2]
    hosts = host.strip("[]").split(", ")
    if requested_port != port:
        try:
            for address in hosts:
                with socket.socket(socket.AF_INET, socket.SOCK_STREAM) as listener:
                    listener.bind((address, int(requested_port)))
        except OSError:
            return 15
    modified = managed.sub(
        lambda match: match[1] + host + "\n  server_port: " + requested_port, original
    )
    if modified == original:
        return 0

    storage = config / ".storage" / "http"
    if storage.is_symlink() or storage.parent.is_symlink():
        return 12
    persisted = None
    raw_storage = None
    if storage.is_file():
        try:
            raw_storage = storage.read_text()
            persisted = json.loads(raw_storage)
            data = persisted["data"]
            stable = data["stable"]
            previous_hosts = matches[0][2].strip("[]").split(", ")
            if (persisted["key"] != "http" or persisted["version"] != 3
                    or data.get("pending") is not None
                    or stable.get("server_port") != int(port)
                    or stable.get("server_host") != previous_hosts):
                return 12
            stable["server_host"] = hosts
            stable["server_port"] = int(requested_port)
        except (KeyError, TypeError, ValueError, AttributeError):
            return 12

    if persisted is None:
        if settings.name == MANAGED_HTTP:
            return 12
        replace_text(settings, modified)
        return 0

    next_storage = json.dumps(persisted)
    journal = config / ".home-runtime-http-change"
    replace_text(journal, json.dumps({
        "old_yaml": digest(original), "new_yaml": digest(modified),
        "old_http": digest(raw_storage), "new_http": digest(next_storage),
        "old_listener": matches[0][0], "port": requested_port, "file": settings.name,
    }))
    try:
        replace_text(settings, modified)
        replace_text(storage, next_storage)
    except OSError:
        recover_listener(config)
        raise
    journal.unlink()
    return 0


def digest(contents):
    return hashlib.sha256(contents.encode("utf-8")).hexdigest()


def recover_listener(config):
    journal = config / ".home-runtime-http-change"
    if journal.is_symlink():
        return 12
    if not journal.exists():
        return 0
    storage = config / ".storage" / "http"
    if storage.is_symlink() or storage.parent.is_symlink():
        return 12
    try:
        change = json.loads(journal.read_text())
        name = change.get("file", "configuration.yaml")
        if name not in ("configuration.yaml", MANAGED_HTTP):
            return 12
        settings = config / name
        if settings.is_symlink():
            return 12
        yaml = settings.read_text()
        yaml_hash = digest(yaml)
        storage_hash = digest(storage.read_text())
        if storage_hash == change["old_http"] and yaml_hash == change["new_yaml"]:
            previous = managed_listener(change["port"]).sub(lambda _: change["old_listener"], yaml)
            if digest(previous) != change["old_yaml"]:
                return 12
            replace_text(settings, previous)
        elif (yaml_hash, storage_hash) not in (
            (change["old_yaml"], change["old_http"]),
            (change["new_yaml"], change["new_http"]),
        ):
            return 12
        journal.unlink()
    except (OSError, KeyError, TypeError, ValueError):
        return 12
    return 0


def retire_migrated_yaml(config, port):
    settings = config / "configuration.yaml"
    managed = config / MANAGED_HTTP
    storage = config / ".storage" / "http"
    if any(path.is_symlink() for path in (settings, managed, storage, storage.parent)):
        return
    if not settings.is_file() or not storage.is_file():
        return
    source = settings.read_text()
    matches = list(managed_listener(port).finditer(source))
    if len(matches) != 1 or len(re.findall(r"(?m)^http[ \t]*:", source)) != 1:
        return
    match = matches[0]
    remainder = source[match.end():]
    following = next((line for line in remainder.splitlines()
                      if line.strip() and not line.lstrip().startswith("#")), "")
    if following.startswith((" ", "\t")):
        return
    try:
        document = json.loads(storage.read_text())
        data = document["data"]
        stable = data["stable"]
        if (document["key"] != "http" or document["version"] != 3
                or not data.get("yaml_migration_done") or data.get("pending") is not None
                or stable.get("server_port") != int(port)
                or stable.get("server_host") != match[2].strip("[]").split(", ")):
            return
    except (KeyError, TypeError, ValueError, AttributeError):
        return
    previous = match[0] + "\n"
    if managed.exists():
        if not managed.is_file() or managed.read_text() != previous:
            return
    else:
        replace_text(managed, previous)
    replace_text(settings, source[:match.start()] + remainder.removeprefix("\n"))


def replace_text(path, contents):
    descriptor, name = tempfile.mkstemp(dir=path.parent)
    try:
        with os.fdopen(descriptor, "w") as stream:
            stream.write(contents)
            stream.flush()
            os.fsync(stream.fileno())
        os.replace(name, path)
    finally:
        Path(name).unlink(missing_ok=True)


if __name__ == "__main__":
    if len(sys.argv) == 5 and sys.argv[3] == "--port":
        sys.exit(change_port(Path(sys.argv[1]), sys.argv[2], sys.argv[4]))
    sys.exit(change_listener(Path(sys.argv[1]), sys.argv[2], sys.argv[3]))
