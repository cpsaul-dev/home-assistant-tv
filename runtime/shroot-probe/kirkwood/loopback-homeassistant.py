"""Start the isolated Core fixture with a loopback adapter on restricted Android."""
from collections import namedtuple
import errno
from ipaddress import ip_address, ip_interface, ip_network
import json
import os
from pathlib import Path
import runpy
import socket
import sys
import tempfile

dreame_bootstrap = Path("/casa-dreame/activate.py")
if dreame_bootstrap.is_file():
    runpy.run_path(str(dreame_bootstrap))

casa_reports = Path("/casa-reports/reporter.py")
if casa_reports.is_file():
    try:
        runpy.run_path(str(casa_reports), run_name="casa_reports")
    except Exception:  # Reporting must never stop Home Assistant from starting.
        print("CASA_REPORTS_SKIPPED", flush=True)

import ifaddr
import psutil


def _padded_b64decode(data, *args, **kwargs):
    """urlsafe_b64decode that accepts keys sent without '=' padding."""
    import base64
    if isinstance(data, str):
        data = data.encode("ascii")
    return base64.urlsafe_b64decode(data + b"=" * (-len(data) % 4), *args, **kwargs)


async def _no_dhcp_init():
    """Android gives apps no raw or netlink sockets, so DHCP watching cannot work here."""


async def _no_dhcp_start(*_args, **_kwargs):
    return lambda: None


def _patch_firebase(module):
    # Ring's push client decodes crypto-key and salt without padding, gets "Incorrect padding"
    # and shuts down for good, so doorbell and motion events stop arriving.
    module.urlsafe_b64decode = _padded_b64decode


def _patch_dhcp(module):
    # Without this, scapy's netlink bind fails with PermissionError on every start.
    module.async_init = _no_dhcp_init
    module.async_start = _no_dhcp_start


class _AndroidPatches:
    """Adjusts a few third-party modules right after they are imported, without importing them early."""

    PATCHES = {
        "firebase_messaging.fcmpushclient": _patch_firebase,
        "aiodhcpwatcher": _patch_dhcp,
    }

    def find_spec(self, name, path=None, target=None):
        patch = self.PATCHES.get(name)
        if patch is None:
            return None
        import importlib.machinery
        spec = importlib.machinery.PathFinder.find_spec(name, path)
        if spec is None or spec.loader is None or not hasattr(spec.loader, "exec_module"):
            return spec
        loader = spec.loader

        class Loader:
            def create_module(self, spec):
                return loader.create_module(spec)

            def exec_module(self, module):
                loader.exec_module(module)
                try:
                    patch(module)
                except Exception:  # A changed library must never stop Home Assistant.
                    print("CASA_PATCH_SKIPPED " + name, flush=True)

        spec.loader = Loader()
        return spec


sys.meta_path.insert(0, _AndroidPatches())

CORE_NETWORK_SNAPSHOT = Path("/casa-core-network/interfaces.json")
InterfaceAddress = namedtuple("snicaddr", "family address netmask broadcast ptp")


def android_interface_addresses():
    """Return psutil address records without calling the guest's native getifaddrs."""
    try:
        interfaces = json.loads(CORE_NETWORK_SNAPSHOT.read_bytes())
    except (OSError, ValueError):
        interfaces = {}
    if not isinstance(interfaces, dict):
        interfaces = {}
    interfaces["lo"] = ["127.0.0.1/8", "::1/128"]
    result = {}
    for name, addresses in interfaces.items():
        if not isinstance(addresses, list):
            continue
        records = []
        for address in addresses:
            try:
                interface = ip_interface(address)
            except ValueError:
                continue
            ipv4 = interface.version == 4
            ip = str(interface.ip)
            if not ipv4 and interface.ip.is_link_local:
                ip += "%" + name
            records.append(InterfaceAddress(
                socket.AF_INET if ipv4 else socket.AF_INET6,
                ip,
                str(interface.netmask),
                str(interface.network.broadcast_address) if ipv4 and name != "lo" else None,
                None,
            ))
        if records:
            result[name] = records
    return result


psutil.net_if_addrs = android_interface_addresses

get_adapters = ifaddr.get_adapters


def adapters(*args, **kwargs):
    try:
        return get_adapters(*args, **kwargs)
    except OSError as error:
        if error.errno not in (errno.EACCES, errno.EPERM):
            raise
        return [ifaddr.Adapter("lo", "lo", [ifaddr.IP("127.0.0.1", 8, "lo")], index=1)]


ifaddr.get_adapters = adapters

# Load HTTP after installing the Android interface fallback. The initial YAML
# listener remains pending until Core reports that it has started.
from homeassistant.components import http
from homeassistant.components.http.config import ActiveConfigType, async_get_and_load_store
from homeassistant.const import (
    EVENT_HOMEASSISTANT_STARTED,
    EVENT_HOMEASSISTANT_STOP,
    RESTART_EXIT_CODE,
)

config_path = Path(sys.argv[sys.argv.index("--config") + 1]) if "--config" in sys.argv else None


def report_phase(phase):
    if config_path is None:
        return
    target = config_path / ".casa-core-lifecycle"
    pending = config_path / ".casa-core-lifecycle.tmp"
    try:
        # A fixed allowlisted phase only. Keep lifecycle diagnostics free of configuration and secrets.
        pending.write_text(phase, encoding="utf-8")
        pending.replace(target)
    except OSError:
        pass

load_http = http.async_load_config


async def load_lab_http(hass, config):
    async def started(_event):
        await hass.async_add_executor_job(report_phase, "running")

    async def stopping(_event):
        phase = "stopping_restart" if hass.exit_code == RESTART_EXIT_CODE else "stopping_normal"
        await hass.async_add_executor_job(report_phase, phase)

    hass.bus.async_listen_once(EVENT_HOMEASSISTANT_STARTED, started)
    hass.bus.async_listen_once(EVENT_HOMEASSISTANT_STOP, stopping)
    store = await async_get_and_load_store(hass)
    first_migration = not store.yaml_migration_done
    active = await load_http(hass, config)
    if (
        first_migration
        and active.get("server_port") == 39127
        and active.get("server_host") == ["127.0.0.1"]
        and store.active_config_type is ActiveConfigType.PENDING
    ):
        async def confirm_listener(_event):
            if store.active_config_type is ActiveConfigType.PENDING and store.pending == active:
                await store.async_promote_pending()
                print("CASA_LAB_HTTP_CONFIG_CONFIRMED", flush=True)

        hass.bus.async_listen_once(EVENT_HOMEASSISTANT_STARTED, confirm_listener)
    if os.environ.get("CASA_CLOUDFLARE_PROXY") == "1":
        proxies = list(active.get("trusted_proxies") or ())
        loopback = ip_address("127.0.0.1")
        if not any(loopback in network for network in proxies):
            proxies.append(ip_network("127.0.0.1/32"))
        return {**active, "use_x_forwarded_for": True, "trusted_proxies": proxies}
    return active


http.async_load_config = load_lab_http


def load_automation_file(config):
    """Include automations created by the web editor in a stock runtime config."""
    import yaml

    settings = config / "configuration.yaml"
    automations = config / "automations.yaml"
    if (settings.is_symlink() or automations.is_symlink()
            or not settings.is_file() or not automations.is_file()):
        return
    original = settings.read_text()
    try:
        document = yaml.compose(original, Loader=yaml.SafeLoader)
    except yaml.YAMLError:
        return
    if not isinstance(document, yaml.MappingNode) or document.flow_style:
        return
    for key, value in document.value:
        if not isinstance(key, yaml.ScalarNode) or key.value == "<<" or key.value.split(" ")[0] == "automation":
            return
        if key.value == "homeassistant" and (
            not isinstance(value, yaml.MappingNode)
            or any(getattr(option, "value", None) in {"packages", "<<"} for option, _ in value.value)
        ):
            return
    if original.rstrip().endswith(("...", "---")):
        return
    with tempfile.NamedTemporaryFile(mode="w", dir=config, delete=False) as pending:
        path = Path(pending.name)
        try:
            pending.write(original.rstrip("\n") + "\nautomation: !include automations.yaml\n")
            pending.flush()
            os.fchmod(pending.fileno(), settings.stat().st_mode & 0o777)
            os.replace(path, settings)
            print("CASA_AUTOMATIONS_INCLUDE_ADDED", flush=True)
        finally:
            path.unlink(missing_ok=True)


try:
    if "--config" in sys.argv:
        load_automation_file(Path(sys.argv[sys.argv.index("--config") + 1]))
except (OSError, ValueError, IndexError):
    print("CASA_AUTOMATIONS_INCLUDE_SKIPPED", flush=True)

sys.argv[0] = "homeassistant"
report_phase("booting")
try:
    runpy.run_module("homeassistant", run_name="__main__", alter_sys=True)
except SystemExit as error:
    report_phase("exited_restart" if error.code == RESTART_EXIT_CODE
                 else "exited_normal" if error.code in (0, None) else "exited_error")
    raise
except Exception:
    report_phase("exited_error")
    raise
