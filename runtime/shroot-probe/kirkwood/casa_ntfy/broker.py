"""In-process delivery to Hogar devices subscribed over the Home Assistant WebSocket.

Until Casa Server 0.2.28 every alert went through a private ntfy server that only Home Assistant
used, publishing and reading it back. Delivering directly is the same for Hogar and needs no extra
process.
"""
from pathlib import Path

ROOT = Path("/casa-alerts")


class Broker:
    # Kept for Hogar, which reads it from /api/casa_ntfy: delivery is always possible now.
    online = True

    def __init__(self, root=ROOT):
        self.root = root
        self.listeners = {}

    def write_count(self, count):
        try:
            (self.root / "clients").write_text(str(count))
        except OSError:
            pass

    async def publish(self, user, text):
        if not isinstance(text, dict) or not 1 <= len(text) <= 500:
            raise ConnectionError("invalid message")
        self.deliver(user, text)

    def deliver(self, user, text):
        # One listener that fails must never stop delivery to the others.
        for owner, send in list(self.listeners.values()):
            if owner != user:
                continue
            try:
                send(text)
            except Exception:  # noqa: BLE001 - a closed connection is simply skipped
                pass
