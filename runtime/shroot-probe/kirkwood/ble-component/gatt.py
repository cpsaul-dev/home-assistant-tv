"""Bleak client backend for the app-private Casa Server GATT transport."""

import asyncio
from base64 import b64decode, b64encode
from contextlib import suppress
import json
from pathlib import Path
import struct

from bleak.backends.characteristic import BleakGATTCharacteristic
from bleak.backends.client import BaseBleakClient
from bleak.backends.descriptor import BleakGATTDescriptor
from bleak.backends.service import BleakGATTService, BleakGATTServiceCollection
from bleak.exc import BleakError


MAX_FRAME = 128 * 1024
# Concurrent links Casa Server offers. Keep in sync with GattSlots.LIMIT on the Android side.
SLOTS = 4
PROPERTIES = {
    0x01: "broadcast",
    0x02: "read",
    0x04: "write-without-response",
    0x08: "write",
    0x10: "notify",
    0x20: "indicate",
    0x40: "authenticated-signed-writes",
    0x80: "extended-properties",
}


BUSY_RETRY_SECONDS = 1.0


class BridgeBusy(BleakError):
    """Casa Server has no free link right now; the connect waits and asks again."""


class CasaGattClient(BaseBleakClient):
    """Connect to a Bluetooth peripheral using Android as the adapter."""

    endpoint: Path
    slot: asyncio.Semaphore

    def __init__(self, address_or_ble_device, **kwargs):
        super().__init__(address_or_ble_device, **kwargs)
        self._wire = asyncio.Lock()
        self._reader = None
        self._writer = None
        self._poller = None
        self._notifications = {}
        self._owns_slot = False

    @property
    def is_connected(self):
        return self._writer is not None and not self._writer.is_closing()

    @property
    def mtu_size(self):
        return 23

    async def connect(self, pair=False, **kwargs):
        if pair:
            raise BleakError("Pair protected devices in Android Bluetooth settings first")
        if self.is_connected:
            return
        try:
            async with asyncio.timeout(self._timeout):
                # Waits in arrival order when every link is busy, within the connect timeout.
                await self.slot.acquire()
                self._owns_slot = True
                while True:
                    text = await asyncio.to_thread(self.endpoint.read_text, encoding="utf-8")
                    endpoint = json.loads(text)
                    self._reader, self._writer = await asyncio.open_connection(
                        "127.0.0.1", int(endpoint["port"])
                    )
                    try:
                        services = await self._exchange({"key": endpoint["key"], "address": self.address})
                        break
                    except BridgeBusy:
                        # Android is still closing a link that Home Assistant already let go.
                        self._close_wire()
                        await asyncio.sleep(BUSY_RETRY_SECONDS)
                self.services = self._describe_services(services)
            self._poller = asyncio.create_task(self._poll_notifications())
        except (OSError, TimeoutError, ValueError, KeyError, asyncio.IncompleteReadError) as error:
            self._drop()
            raise BleakError("Android GATT connection failed") from error
        except BaseException:
            self._drop()
            raise

    async def disconnect(self):
        poller, self._poller = self._poller, None
        if poller is not None:
            poller.cancel()
            with suppress(asyncio.CancelledError):
                await poller
        async with self._wire:
            self._drop()

    async def pair(self, *args, **kwargs):
        raise BleakError("Pair protected devices in Android Bluetooth settings first")

    async def unpair(self):
        raise BleakError("Remove existing bonds through Android Bluetooth settings")

    @staticmethod
    def _describe_services(records):
        result = BleakGATTServiceCollection()
        for service_info in records:
            service = BleakGATTService(service_info, service_info["id"], service_info["uuid"])
            result.add_service(service)
            for info in service_info["characteristics"]:
                properties = [name for mask, name in PROPERTIES.items() if info["properties"] & mask]
                characteristic = BleakGATTCharacteristic(
                    info, info["id"], info["uuid"], properties, lambda: 20, service
                )
                result.add_characteristic(characteristic)
                for data in info["descriptors"]:
                    descriptor = BleakGATTDescriptor(data, data["id"], data["uuid"], characteristic)
                    result.add_descriptor(descriptor)
        return result

    async def _exchange(self, message):
        if not self.is_connected:
            raise BleakError("Android GATT is disconnected")
        payload = json.dumps(message, separators=(",", ":")).encode()
        self._writer.write(struct.pack("!I", len(payload)) + payload)
        await self._writer.drain()
        length = struct.unpack("!I", await self._reader.readexactly(4))[0]
        if not 0 < length <= MAX_FRAME:
            raise BleakError("Invalid Android GATT response")
        reply = json.loads(await self._reader.readexactly(length))
        if "error" in reply:
            if reply["error"] == "bridge_busy":
                raise BridgeBusy("Every Android Bluetooth link is in use")
            raise BleakError("Android GATT did not complete the request")
        return reply["value"]

    async def _request(self, operation, **kwargs):
        async with self._wire:
            try:
                async with asyncio.timeout(12):
                    return await self._exchange({"operation": operation, **kwargs})
            except asyncio.CancelledError:
                self._drop()
                raise
            except (OSError, asyncio.IncompleteReadError, TimeoutError, ValueError, KeyError, BleakError) as error:
                self._drop()
                raise BleakError("Android GATT operation failed") from error

    def _close_wire(self):
        writer, self._writer = self._writer, None
        self._reader = None
        if writer is not None:
            writer.close()

    def _drop(self):
        self._close_wire()
        self._notifications.clear()
        if self._owns_slot:
            self._owns_slot = False
            self.slot.release()

    async def _poll_notifications(self):
        try:
            while self.is_connected:
                events = await self._request("events")
                for event in events:
                    if callback := self._notifications.get(event["id"]):
                        callback(bytearray(b64decode(event["data"], validate=True)))
                await asyncio.sleep(0.15 if self._notifications else 1.0)
        except (BleakError, ValueError):
            self._drop()
            if self._disconnected_callback:
                self._disconnected_callback()

    async def read_gatt_char(self, characteristic, **kwargs):
        value = await self._request("read", id=characteristic.handle)
        return bytearray(b64decode(value, validate=True))

    async def write_gatt_char(self, characteristic, data, response):
        await self._request("write", id=characteristic.handle,
                            data=b64encode(data).decode("ascii"), response=response)

    async def read_gatt_descriptor(self, descriptor, **kwargs):
        value = await self._request("read_descriptor", id=getattr(descriptor, "handle", descriptor))
        return bytearray(b64decode(value, validate=True))

    async def write_gatt_descriptor(self, descriptor, data):
        await self._request("write_descriptor", id=getattr(descriptor, "handle", descriptor),
                            data=b64encode(data).decode("ascii"))

    async def start_notify(self, characteristic, callback, **kwargs):
        self._notifications[characteristic.handle] = callback
        await self._request("notify", id=characteristic.handle, enabled=True)

    async def stop_notify(self, characteristic):
        await self._request("notify", id=characteristic.handle, enabled=False)
        self._notifications.pop(characteristic.handle, None)


def client_for(endpoint):
    """Bind the client to a Home Assistant config directory without exporting the key."""
    class Client(CasaGattClient):
        pass

    Client.endpoint = endpoint
    Client.slot = asyncio.Semaphore(SLOTS)
    return Client
