"""Audio-only adaptation of cmos486/ring-intercom-video, Apache-2.0.

Based on aff35327cc4b7fe216848fa4b1c420d995b78c81. Keep WebRTC streams local
to the entity instead of patching RingOther. No snapshots, no video, no unlock.
"""
import asyncio

from homeassistant.components.camera import (
    Camera, CameraEntityFeature, WebRTCAnswer, WebRTCCandidate, WebRTCError,
)
from homeassistant.core import callback
from homeassistant.helpers import entity_registry as er
from ring_doorbell.webrtcstream import RingWebRtcStream
from webrtc_models import RTCIceCandidateInit


async def async_setup_platform(hass, config, async_add_entities, discovery_info=None):
    devices = []
    for entry in hass.config_entries.async_entries("ring"):
        data = getattr(entry, "runtime_data", None)
        if data:
            for device in data.devices.other:
                if device.kind == "intercom_handset_audio":
                    devices.append(RingIntercomCamera(entry, device))
    async_add_entities(devices)


class RingIntercomCamera(Camera):
    _attr_supported_features = CameraEntityFeature.STREAM
    _attr_brand = "Ring"
    _attr_model = "Intercom Audio"
    _attr_should_poll = False

    def __init__(self, entry, device):
        super().__init__()
        self._entry = entry
        self._device_id = device.device_api_id
        self._attr_name = f"{device.name} Audio"
        self._attr_unique_id = f"ring_intercom_camera_{self._device_id}"
        self._streams = {}

    @property
    def is_recording(self):
        return False

    @property
    def motion_detection_enabled(self):
        return False

    @property
    def extra_state_attributes(self):
        event = er.async_get(self.hass).async_get_entity_id("event", "ring", f"{self._device_id}-ding")
        return {"audio_only": True, "device_kind": "intercom_handset_audio", "ring_event": event}

    async def async_camera_image(self, width=None, height=None):
        return None

    async def async_handle_async_webrtc_offer(self, offer_sdp, session_id, send_message):
        data = getattr(self._entry, "runtime_data", None)
        device = next((d for d in data.devices.other if d.device_api_id == self._device_id), None) if data else None
        if not device or "m=video" in offer_sdp or "m=audio" not in offer_sdp:
            send_message(WebRTCError("invalid_offer", "Audio unavailable"))
            return

        def receive(msg):
            if msg.error_code:
                send_message(WebRTCError("ring_error", "Ring session failed"))
            elif msg.answer:
                send_message(WebRTCAnswer(msg.answer))
            elif msg.candidate:
                send_message(WebRTCCandidate(RTCIceCandidateInit(
                    msg.candidate, sdp_m_line_index=msg.sdp_m_line_index or 0)))

        async def closed():
            if self._streams.pop(session_id, None):
                send_message(WebRTCError("ended", "Call ended"))
            if stream.read_task is asyncio.current_task():
                stream.read_task = None

        stream = RingWebRtcStream(device._ring, device.device_api_id,
                                  on_message_callback=receive, keep_alive_timeout=None,
                                  on_close_callback=closed)
        self._streams[session_id] = stream
        try:
            async with asyncio.timeout(30):
                await stream.generate(offer_sdp)
            if session_id not in self._streams:
                await stream.close()
        except Exception:
            self.close_webrtc_session(session_id)
            send_message(WebRTCError("ring_error", "Ring session unavailable"))

    async def async_on_webrtc_candidate(self, session_id, candidate):
        if stream := self._streams.get(session_id):
            await stream.on_ice_candidate(candidate.candidate, candidate.sdp_m_line_index or 0)

    @callback
    def close_webrtc_session(self, session_id):
        if stream := self._streams.pop(session_id, None):
            stream.sync_close()

    async def async_will_remove_from_hass(self):
        for session in list(self._streams):
            self.close_webrtc_session(session)
        await super().async_will_remove_from_hass()
