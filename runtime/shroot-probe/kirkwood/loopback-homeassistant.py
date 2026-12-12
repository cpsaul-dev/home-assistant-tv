"""Start the isolated Core fixture with a loopback adapter on restricted Android."""
import errno
import runpy
import sys

import ifaddr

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
from homeassistant.const import EVENT_HOMEASSISTANT_STARTED

load_http = http.async_load_config


async def load_lab_http(hass, config):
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
    return active


http.async_load_config = load_lab_http
sys.argv[0] = "homeassistant"
runpy.run_module("homeassistant", run_name="__main__", alter_sys=True)
