"""Run with: python3 -I tests/broker_test.py casa_ntfy/broker.py (no Home Assistant needed)."""
import asyncio
import importlib.util
import sys

spec = importlib.util.spec_from_file_location("broker", sys.argv[1])
broker = importlib.util.module_from_spec(spec)
spec.loader.exec_module(broker)

bus = broker.Broker()
assert bus.online
received, other = [], []


def broken(_data):
    raise RuntimeError("closed")


bus.listeners[1] = ("u", broken)
bus.listeners[2] = ("u", received.append)
bus.listeners[3] = ("v", other.append)
asyncio.run(bus.publish("u", {"message": "hola"}))
assert received == [{"message": "hola"}], received
assert other == [], other
for bad in ("texto", {}):
    try:
        asyncio.run(bus.publish("u", bad))
    except ConnectionError:
        pass
    else:
        raise AssertionError(bad)
print("alerts delivered only to their user, one broken listener skipped, invalid alerts refused")
