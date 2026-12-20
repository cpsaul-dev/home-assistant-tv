"""Private ntfy transport. Only the authenticated HA API is exposed."""
import asyncio
import json
from pathlib import Path
import aiohttp

ROOT = Path("/casa-alerts")
TOPIC = "http://localhost/hogar"

class Broker:
    def __init__(self, root=ROOT):
        self.root = root
        self.listeners = {}
        self.online = False

    def write_count(self, count):
        try:
            (self.root / "clients").write_text(str(count))
        except OSError:
            pass

    def session(self):
        return aiohttp.ClientSession(
            connector=aiohttp.UnixConnector(path=str(self.root / "bus.sock")),
            timeout=aiohttp.ClientTimeout(total=None, sock_connect=4, sock_read=90),
        )

    async def publish(self, user, text):
        if not self.online or not 1 <= len(text) <= 500:
            raise ConnectionError("ntfy unavailable or invalid message")
        priority = text.get("data",{}).get("priority",3) if isinstance(text,dict) else 3
        async with asyncio.timeout(5), self.session() as http:
            async with http.post(TOPIC, data=json.dumps(
                {"user": user, "text": text}, ensure_ascii=False).encode(),
                headers={"Priority":str(priority), "Cache": "no", "Firebase": "no"}, allow_redirects=False) as response:
                if response.status != 200:
                    raise ConnectionError("ntfy rejected message")

    def dispatch(self, line):
        packet = json.loads(line)
        if not isinstance(packet, dict):
            return
        if packet.get("event") == "open":
            self.online = True
        if packet.get("event") != "message":
            return
        data = json.loads(packet["message"])
        # A malformed message must never stop the listener for everyone else.
        if not isinstance(data, dict):
            return
        for user, deliver in list(self.listeners.values()):
            if data.get("test") is True:
                deliver({"test": True})
            elif data.get("user") == user and isinstance(data.get("text"), dict):
                deliver(data["text"])
            elif data.get("user") == user and isinstance(data.get("text"), str):
                deliver({"message": data["text"][:500]})

    async def run(self):
        delay = 1
        while True:
            try:
                async with self.session() as http:
                    async with http.get(TOPIC + "/json", allow_redirects=False) as response:
                        response.raise_for_status()
                        async for line in response.content:
                            self.dispatch(line)
                            delay = 1
            except (OSError, aiohttp.ClientError, TimeoutError, ValueError, KeyError, TypeError,
                    AttributeError):
                pass
            finally:
                self.online = False
            await asyncio.sleep(delay)
            delay = min(60, delay * 2)
