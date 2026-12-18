"""Relay only fresh Ring doorbell events, never lock commands."""
import asyncio
import re
import time
from datetime import datetime

from homeassistant.auth.permissions.const import POLICY_READ
from homeassistant.core import callback
from homeassistant.helpers import entity_registry as er
from homeassistant.helpers.event import async_track_state_change_event
from homeassistant.helpers.storage import Store


def bell_time(state, now):
    if state is None or state.attributes.get("event_type") not in ("ding", "ring"):
        return 0
    try:
        stamp = datetime.fromisoformat(state.state)
        if stamp.tzinfo is None:
            return 0
        at = int(stamp.timestamp() * 1000)
        return at if now - 45000 < at <= now + 5000 else 0
    except (ValueError, OverflowError, OSError):
        return 0


class Doorbells:
    def __init__(self, hass, broker):
        self.hass = hass
        self.broker = broker
        self.store = Store(hass, 1, "casa_ntfy.doorbells")
        self.links = {}
        self.last = {}
        self.unsubscribe = None
        self.lock = asyncio.Lock()

    async def start(self):
        self.links = await self.store.async_load() or {}
        self.watch()

    def watch(self):
        if self.unsubscribe:
            self.unsubscribe()
            self.unsubscribe = None
        sources = set(self.links.values())
        if sources:
            self.unsubscribe = async_track_state_change_event(self.hass, sources, self.changed)

    def authorized(self, user, entity):
        row = er.async_get(self.hass).async_get(entity)
        return (user and user.is_active and row and row.platform == "ring"
                and user.permissions.check_entity(entity, POLICY_READ))

    async def bind(self, user, device, entity, channel, challenge):
        if not re.fullmatch("[a-f0-9-]{36}", device):
            raise ValueError()
        if entity and (not re.fullmatch(r"event\.[a-z0-9_]+", entity)
                       or not self.authorized(user, entity) or channel not in ("ntfy","fcm")
                       or not re.fullmatch("[a-f0-9-]{36}",challenge)):
            raise ValueError()
        key = user.id + "." + device
        async with self.lock:
            if entity and key not in self.links and len(self.links) >= 64:
                raise ValueError()
            updated = self.links.copy()
            if entity:
                updated[key] = entity
            else:
                updated.pop(key, None)
            if updated != self.links:
                await self.store.async_save(updated)
                self.links = updated
                self.watch()
        if entity:
            probe = {"probe": challenge, "bell": entity, "device":device}
            if channel == "ntfy":
                await self.broker.publish(user.id, probe)
            else:
                await self.broker.push.notify(user.id, probe)

    @callback
    def changed(self, event):
        source = event.data["entity_id"]
        at = bell_time(event.data["new_state"], int(time.time()*1000))
        if at <= self.last.get(source, 0):
            return
        self.last[source] = at
        self.hass.async_create_background_task(self.relay(source, at), "Hogar Ring")

    async def relay(self, source, at):
        for uid in {key.split(".")[0] for key, value in self.links.items() if value == source}:
            user = await self.hass.auth.async_get_user(uid)
            if not self.authorized(user, source):
                continue
            payload = {"bell": source, "at": at}
            await asyncio.gather(self.broker.publish(uid, payload),
                                 self.broker.push.notify(uid, payload), return_exceptions=True)
