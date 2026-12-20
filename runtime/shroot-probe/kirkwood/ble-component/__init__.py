"""Read announcements from Casa Server's Android BLE scanner."""

from datetime import timedelta
import json
import os
from pathlib import Path
import time

from habluetooth import BaseHaRemoteScanner, BluetoothScanningMode, HaBluetoothConnector
from homeassistant.components import bluetooth
from homeassistant.const import EVENT_HOMEASSISTANT_STOP
from homeassistant.helpers.event import async_track_time_interval

from .gatt import SLOTS, client_for


class CasaScanner(BaseHaRemoteScanner):
    """Report Android advertisements to Home Assistant."""

    def publish(self, item):
        self._async_on_advertisement(
            item["address"],
            item["rssi"],
            item.get("name"),
            item["uuids"],
            {key: bytes.fromhex(value) for key, value in item["services"].items()},
            {int(key): bytes.fromhex(value) for key, value in item["manufacturers"].items()},
            None,
            {},
            time.monotonic(),
        )


def read_snapshot(path, previous):
    """Read each atomically replaced file once and ignore old batches."""
    try:
        with path.open(encoding="utf-8") as file:
            modified = os.fstat(file.fileno()).st_mtime_ns
            if modified == previous or time.time_ns() - modified > 30_000_000_000:
                return previous, []
            return modified, json.load(file)
    except (OSError, ValueError):
        return previous, []


async def async_setup(hass, config):
    """Register the scanner and poll the app-private handoff."""
    passive = CasaScanner(
        "Casa Server BLE", "Casa Server BLE",
        connectable=False, current_mode=BluetoothScanningMode.PASSIVE,
    )
    endpoint = Path(hass.config.path(".casa-ble-gatt.json"))
    client = client_for(endpoint)
    active_source = "Casa Server GATT"
    active = CasaScanner(
        active_source, active_source,
        connector=HaBluetoothConnector(client, active_source, lambda: not client.slot.locked()),
        connectable=True, current_mode=BluetoothScanningMode.PASSIVE,
    )
    stop_passive = passive.async_setup()
    unregister_passive = bluetooth.async_register_scanner(hass, passive)
    stop_active = active.async_setup()
    unregister_active = bluetooth.async_register_scanner(hass, active, connection_slots=SLOTS)
    path = Path(hass.config.path(".casa-ble-advertisements.json"))
    previous = None

    async def refresh(_now):
        nonlocal previous
        previous, items = await hass.async_add_executor_job(read_snapshot, path, previous)
        for item in items:
            if item.get("connectable"):
                active.publish(item)
            else:
                passive.publish(item)

    cancel = async_track_time_interval(hass, refresh, timedelta(seconds=5))

    async def stop(_event):
        cancel()
        unregister_active()
        stop_active()
        unregister_passive()
        stop_passive()

    hass.bus.async_listen_once(EVENT_HOMEASSISTANT_STOP, stop)
    return True
