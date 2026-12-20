"""Home Assistant bridge for the optional Casa Server broker."""
import os
import asyncio
import aiohttp
import voluptuous as vol
from homeassistant.components import websocket_api
from homeassistant.components.http import HomeAssistantView, KEY_HASS_USER
from homeassistant.const import EVENT_HOMEASSISTANT_STOP
from homeassistant.core import callback
from homeassistant.exceptions import HomeAssistantError
from homeassistant.helpers.service import async_register_admin_service
from .broker import Broker
from .doorbell import Doorbells
from .push import Push, Mobile

DOMAIN = "casa_ntfy"

class Status(HomeAssistantView):
    url = "/api/casa_ntfy"
    name = "api:casa_ntfy"
    requires_auth = True

    def __init__(self, broker):
        self.broker = broker

    async def get(self, request):
        broker = self.broker
        user=request[KEY_HASS_USER].id
        try:
            options=await broker.push.request("config",user)
        except (OSError,ValueError):
            options={}
        return self.json({"online":broker.online, "user_id":user, "firebase":options})

@websocket_api.websocket_command({vol.Required("type"): "casa_ntfy/subscribe"})
@callback
def subscribe(hass, connection, msg):
    broker = hass.data[DOMAIN]
    if not broker.online:
        connection.send_error(msg["id"], "offline", "ntfy unavailable")
        return
    key = (connection, msg["id"])
    broker.listeners[key] = (connection.user.id, lambda data: connection.send_event(msg["id"], data))
    def count():
        hass.async_add_executor_job(broker.write_count, len(broker.listeners))
    @callback
    def remove():
        broker.listeners.pop(key, None)
        count()
    connection.subscriptions[msg["id"]] = remove
    count()
    connection.send_result(msg["id"])

async def async_setup(hass, config):
    if os.getenv("CASA_NTFY") != "1":
        return True
    broker = hass.data[DOMAIN] = Broker()
    broker.push = Push()
    broker.push.bells = Doorbells(hass,broker)
    await broker.push.bells.start()
    hass.http.register_view(Status(broker))
    hass.http.register_view(Mobile(broker.push))
    websocket_api.async_register_command(hass, subscribe)

    async def send(call):
        user, text = call.data["user_id"], call.data["message"]
        level = call.data["priority"]
        channel = call.data["channel"]
        data = {"priority": level, "actions": call.data.get("actions",[])}
        # Companion-style options; Hogar checks each one again before using it.
        for key in ("tag", "group", "image", "url", "persistent", "sticky"):
            if key in call.data:
                data[key] = call.data[key]
        if "notification_channel" in call.data:
            data["channel"] = call.data["notification_channel"]
        alert = {"message": text, "title": call.data.get("title",""), "data": data}
        if channel == "ntfy":
            try:
                await broker.publish(user, alert)
            except (OSError, aiohttp.ClientError, TimeoutError) as error:
                raise HomeAssistantError("ntfy unavailable") from error
            return
        if channel == "fcm":
            try:
                result = await broker.push.notify(user, alert)
            except (OSError, ValueError, TimeoutError) as error:
                raise HomeAssistantError("FCM unavailable") from error
            # A phone that is gone must not fail the automation while another phone got the alert.
            if not result.get("sent"):
                raise HomeAssistantError("FCM delivery failed")
            return
        results = await asyncio.gather(broker.publish(user,alert), broker.push.notify(user,alert),
                                       return_exceptions=True)
        ntfy_delivered = not isinstance(results[0], Exception)
        fcm_delivered = not isinstance(results[1], Exception) and bool(results[1].get("sent"))
        if not ntfy_delivered and not fcm_delivered:
            raise HomeAssistantError("No notification channel available")

    async_register_admin_service(hass, DOMAIN, "send", send, schema=vol.Schema({
        vol.Required("user_id"): vol.All(str, vol.Match(r"^[a-f0-9]{32}$")),
        vol.Optional("channel", default="auto"): vol.In(("auto","ntfy","fcm")),
        vol.Optional("title"): vol.All(str, vol.Length(min=1, max=100)),
        vol.Optional("priority", default=3): vol.All(vol.Coerce(int), vol.Range(min=1,max=5)),
        vol.Optional("actions"): vol.All([{
            vol.Required("action"): vol.All(str, vol.Match(r"^[A-Za-z0-9_-]{1,128}\Z")),
            vol.Required("title"): vol.All(str, vol.Length(min=1,max=100)),
            vol.Optional("uri"): vol.All(str, vol.Match(r"^https://[^\s@]{1,2040}\Z")),
        }],vol.Length(max=4)),
        vol.Optional("tag"): vol.All(str, vol.Match(r"^[A-Za-z0-9_.-]{1,64}\Z")),
        vol.Optional("group"): vol.All(str, vol.Match(r"^[A-Za-z0-9_.-]{1,64}\Z")),
        vol.Optional("image"): vol.All(str, vol.Match(r"^(?!.*\.\.)/(api/camera_proxy|api/image_proxy|api/image/serve|media/local|local)/[^\s@\\]{1,480}\Z")),
        vol.Optional("url"): vol.All(str, vol.Match(r"^https://[^\s@]{1,2040}\Z")),
        vol.Optional("notification_channel"): vol.All(str, vol.Length(min=1, max=40)),
        vol.Optional("persistent"): bool,
        vol.Optional("sticky"): bool,
        vol.Required("message"): vol.All(str, vol.Length(min=1, max=500)),
    }))
    task = hass.async_create_background_task(broker.run(), "Hogar ntfy")
    @callback
    def stop(event):
        task.cancel()
    hass.bus.async_listen_once(EVENT_HOMEASSISTANT_STOP, stop)
    return True
