"""Adapt Home Assistant networking to the Android host runtime."""

import ipaddress
import runpy

import ifaddr
from homeassistant.components import http, zeroconf
from homeassistant.components.http.config import ActiveConfigType, async_get_and_load_store
from homeassistant.const import EVENT_HOMEASSISTANT_STARTED


original_get_zc_args = zeroconf._async_get_zc_args
original_load_http = http.async_load_config


def get_zc_args(hass):
    args = original_get_zc_args(hass)
    interfaces = args.get("interfaces")
    if not isinstance(interfaces, list):
        return args

    scoped_addresses = {}
    for adapter in ifaddr.get_adapters():
        for address in adapter.ips:
            if isinstance(address.ip, tuple):
                scoped_addresses[ipaddress.IPv6Address(address.ip[0])] = address.ip

    args["interfaces"] = [
        scoped_addresses.get(ipaddress.ip_address(address.split("%")[0]), address)
        for address in interfaces
    ]
    return args


async def load_http(hass, config):
    store = await async_get_and_load_store(hass)
    first_migration = not store.yaml_migration_done
    active = await original_load_http(hass, config)
    confirm = (
        first_migration
        and active.get("server_port") == 18127
        and active.get("server_host") == ["127.0.0.1"]
        and store.active_config_type is ActiveConfigType.PENDING
    )

    async def on_started(_event):
        if confirm and store.active_config_type is ActiveConfigType.PENDING and store.pending == active:
            await store.async_promote_pending()
        print("HOME_RUNTIME_CORE_STARTED", flush=True)

    hass.bus.async_listen_once(EVENT_HOMEASSISTANT_STARTED, on_started)
    return active


zeroconf._async_get_zc_args = get_zc_args
http.async_load_config = load_http
runpy.run_module("homeassistant", run_name="__main__", alter_sys=True)
