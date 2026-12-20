"""Run with: python3 -I tests/gatt_slots_test.py ble-component/gatt.py (no Home Assistant or bleak needed)."""
import asyncio
import importlib.util
import json
from pathlib import Path
import struct
import sys
import tempfile
import types


def stub_bleak():
    class BleakError(Exception):
        pass

    class BaseBleakClient:
        def __init__(self, address, **kwargs):
            self.address = address
            self._timeout = kwargs.get("timeout", 10.0)
            self._disconnected_callback = None

    class Collection:
        def __init__(self):
            self.services = []

        def add_service(self, service):
            self.services.append(service)

        def add_characteristic(self, _item):
            pass

        def add_descriptor(self, _item):
            pass

    modules = {
        "bleak": types.ModuleType("bleak"),
        "bleak.backends": types.ModuleType("bleak.backends"),
        "bleak.backends.characteristic": types.ModuleType("c"),
        "bleak.backends.client": types.ModuleType("cl"),
        "bleak.backends.descriptor": types.ModuleType("d"),
        "bleak.backends.service": types.ModuleType("s"),
        "bleak.exc": types.ModuleType("e"),
    }
    modules["bleak.backends.characteristic"].BleakGATTCharacteristic = object
    modules["bleak.backends.client"].BaseBleakClient = BaseBleakClient
    modules["bleak.backends.descriptor"].BleakGATTDescriptor = object
    modules["bleak.backends.service"].BleakGATTService = lambda *args: args
    modules["bleak.backends.service"].BleakGATTServiceCollection = Collection
    modules["bleak.exc"].BleakError = BleakError
    sys.modules.update(modules)


stub_bleak()
spec = importlib.util.spec_from_file_location("gatt", sys.argv[1])
gatt = importlib.util.module_from_spec(spec)
spec.loader.exec_module(gatt)
gatt.BUSY_RETRY_SECONDS = 0.05


class FakeBridge:
    """Speaks the Android bridge protocol with a fixed number of links."""

    def __init__(self, limit, busy_first=0):
        self.limit = limit
        self.busy_first = busy_first
        self.links = 0
        self.peak = 0
        self.order = []

    async def start(self, folder):
        self.server = await asyncio.start_server(self.peer, "127.0.0.1", 0)
        port = self.server.sockets[0].getsockname()[1]
        endpoint = Path(folder) / ".casa-ble-gatt.json"
        endpoint.write_text(json.dumps({"port": port, "key": "k"}), encoding="utf-8")
        return endpoint

    async def peer(self, reader, writer):
        async def read():
            length = struct.unpack("!I", await reader.readexactly(4))[0]
            return json.loads(await reader.readexactly(length))

        def send(value):
            payload = json.dumps(value).encode()
            writer.write(struct.pack("!I", len(payload)) + payload)

        try:
            auth = await read()
            assert auth["key"] == "k"
            if self.busy_first or self.links >= self.limit:
                self.busy_first = max(0, self.busy_first - 1)
                send({"error": "bridge_busy"})
                return
            self.links += 1
            self.peak = max(self.peak, self.links)
            self.order.append(auth["address"])
            try:
                send({"value": []})
                while True:
                    request = await read()
                    send({"value": [] if request["operation"] == "events" else None})
            except (asyncio.IncompleteReadError, ConnectionError):
                pass
            finally:
                self.links -= 1
        finally:
            writer.close()


async def several_devices_share_the_bridge(folder):
    bridge = FakeBridge(gatt.SLOTS)
    Client = gatt.client_for(await bridge.start(folder))
    clients = [Client(f"AA:00:00:00:00:{index:02X}", timeout=5) for index in range(gatt.SLOTS + 2)]
    first = clients[: gatt.SLOTS]
    await asyncio.gather(*(client.connect() for client in first))
    assert all(client.is_connected for client in first)
    assert Client.slot.locked()

    # Two more wait their turn instead of failing.
    waiting = [asyncio.create_task(client.connect()) for client in clients[gatt.SLOTS:]]
    await asyncio.sleep(0.2)
    assert not any(task.done() for task in waiting)
    await first[0].disconnect()
    await asyncio.wait_for(waiting[0], 2)
    assert not waiting[1].done()
    await first[1].disconnect()
    await asyncio.wait_for(waiting[1], 2)
    assert bridge.order[-2:] == [clients[-2].address, clients[-1].address], bridge.order
    assert bridge.peak == gatt.SLOTS, bridge.peak

    for client in clients:
        await client.disconnect()
    await asyncio.sleep(0.05)
    assert not Client.slot.locked() and bridge.links == 0
    bridge.server.close()


async def a_busy_bridge_is_retried(folder):
    bridge = FakeBridge(gatt.SLOTS, busy_first=2)
    Client = gatt.client_for(await bridge.start(folder))
    kettle = Client("AA:00:00:00:00:10", timeout=5)
    await kettle.connect()
    assert kettle.is_connected and bridge.busy_first == 0
    await kettle.disconnect()
    bridge.server.close()


async def a_full_bridge_times_out_and_frees_the_slot(folder):
    bridge = FakeBridge(0)
    Client = gatt.client_for(await bridge.start(folder))
    kettle = Client("AA:00:00:00:00:11", timeout=0.3)
    try:
        await kettle.connect()
    except gatt.BleakError:
        pass
    else:
        raise AssertionError("connect should fail")
    assert not kettle.is_connected
    assert Client.slot._value == gatt.SLOTS
    bridge.server.close()


async def main():
    with tempfile.TemporaryDirectory() as folder:
        await several_devices_share_the_bridge(folder)
        await a_busy_bridge_is_retried(folder)
        await a_full_bridge_times_out_and_frees_the_slot(folder)
    print("3 GATT slot scenarios passed")


asyncio.run(main())
