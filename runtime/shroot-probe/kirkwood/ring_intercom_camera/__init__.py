"""Adapted for audio only from cmos486/ring-intercom-video, Apache-2.0."""
from homeassistant.const import Platform
from homeassistant.helpers import discovery
from homeassistant.helpers.start import async_at_started


async def async_setup(hass, config):
    async def load(_hass):
        await discovery.async_load_platform(hass, Platform.CAMERA, "ring_intercom_camera", {}, config)

    async_at_started(hass, load)
    return True
