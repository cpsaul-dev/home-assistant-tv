"""Run with: python3 -I tests/broker_test.py casa_ntfy/broker.py (no Home Assistant needed)."""
import importlib.util
import json
import sys
import types

sys.modules["aiohttp"] = types.SimpleNamespace(ClientError=Exception)
spec = importlib.util.spec_from_file_location("broker", sys.argv[1])
broker = importlib.util.module_from_spec(spec)
spec.loader.exec_module(broker)

bus = broker.Broker()
received = []
bus.listeners[1] = ("u", received.append)
for raw in ["123", '"x"', "[1]", json.dumps({"event": "message", "message": "123"}),
            json.dumps({"event": "message", "message": "[1, 2]"})]:
    bus.dispatch(raw)
bus.dispatch(json.dumps({"event": "message", "message": json.dumps({"user": "u", "text": "hola"})}))
assert received == [{"message": "hola"}], received
print("malformed ntfy messages ignored")
