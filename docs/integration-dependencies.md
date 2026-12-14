# Integration dependency audit

Home Assistant Analytics snapshot from 2026-12-13 13:35 UTC. Its 603,168 reporting installations are an opt-in sample. The Core group covers the 20 most reported integrations plus 24 widely used integrations for devices, protocols and services. The community group covers its ten most reported domains plus Alarmo, Tuya Local, Xiaomi Home and Dreame Vacuum. [Home Assistant Analytics](https://analytics.home-assistant.io/integrations/) · [Data methodology](https://contributors.home-assistant.io/data/guides/public-data/)

The baseline is the Home Assistant Core 2026.12.2 Linux ARM64 image used by Casa Server. The audit compares versioned integration manifests against the Python distribution metadata in that image, using Python 3.14 on Linux ARM64 to evaluate markers. It checks direct Python requirements. It does not recursively resolve all dependencies, import every package or validate a device pairing.

## Home Assistant Core

| Integration | Reporting installations | Direct Python requirements in the image |
| --- | ---: | --- |
| Sun | 601,026 | None declared |
| Person | 600,642 | None declared |
| Automation | 599,944 | None declared |
| Scripts | 596,881 | None declared |
| Default Config | 593,958 | None declared |
| Scenes | 590,104 | None declared |
| Backup | 579,043 | All 2 present |
| Google Translate text-to-speech | 561,196 | All 1 present |
| Home Assistant frontend | 560,575 | All 1 present |
| Analytics | 521,762 | None declared |
| Mobile App | 518,316 | All 1 present |
| Meteorologisk institutt (Met.no) | 504,200 | All 1 present |
| Radio Browser | 504,170 | All 1 present |
| Home Assistant Supervisor | 483,510 | All 1 present |
| Shopping list | 467,989 | None declared |
| Marketplace | 401,052 | All 1 present |
| Google Cast | 308,363 | All 1 present |
| Bluetooth | 293,578 | All 7 present |
| MQTT | 289,931 | All 1 present |
| Matter | 257,981 | All 2 present |
| Thread | 231,791 | All 2 present |
| UPnP/IGD | 191,932 | All 2 present |
| Tuya | 178,431 | All 2 present |
| Internet Printing Protocol (IPP) | 174,600 | All 1 present |
| Home Assistant Link | 169,177 | All 2 present |
| ESPHome | 167,463 | All 3 present |
| DLNA Digital Media Renderer | 164,961 | All 2 present |
| Shelly | 154,474 | All 1 present |
| Zigbee Home Automation | 151,117 | All 2 present |
| Android TV Remote | 126,476 | All 1 present |
| Samsung Smart TV | 103,445 | All 2 present |
| HomeKit Bridge | 100,412 | All 5 present |
| iBeacon Tracker | 99,526 | All 1 present |
| Sonos | 98,095 | All 3 present |
| Apple TV | 96,169 | All 1 present |
| Philips Hue | 94,742 | All 1 present |
| HomeKit Device | 88,200 | All 1 present |
| TP-Link Smart Home | 83,962 | All 1 present |
| LG webOS TV | 73,654 | All 1 present |
| Music Assistant | 70,944 | All 1 present |
| Reolink | 68,320 | All 1 present |
| Roborock | 62,331 | All 2 present |
| SmartThings | 59,552 | All 1 present |
| Alexa Devices | 32,673 | All 1 present |

## Community integrations

| Integration and sampled release | Reporting installations | Direct requirements absent or incompatible |
| --- | ---: | --- |
| [HACS 2.0.5](https://raw.githubusercontent.com/hacs/integration/2.0.5/custom_components/hacs/manifest.json) | 105,548 | All 1 present |
| [Sonoff v3.13.3](https://raw.githubusercontent.com/AlexxIT/SonoffLAN/v3.13.3/custom_components/sonoff/manifest.json) | 49,378 | None declared |
| [LocalTuya integration v5.2.3](https://raw.githubusercontent.com/rospogrigio/localtuya/v5.2.3/custom_components/localtuya/manifest.json) | 34,734 | None declared |
| [HA-MCP — Manage Home Assistant with AI v9.5.0](https://raw.githubusercontent.com/homeassistant-ai/ha-mcp-integration/v9.5.0/custom_components/ha_mcp_tools/manifest.json) | 32,550 | `ruamel.yaml>=0.18.0`, `voluptuous-openapi>=0.4.1`, `ha-mcp==9.5.0` |
| [Spook v5.12.0](https://raw.githubusercontent.com/frenck/spook/v5.12.0/custom_components/spook/manifest.json) | 32,505 | None declared |
| [Frigate v5.16.0](https://raw.githubusercontent.com/blakeblackshear/frigate-hass-integration/v5.16.0/custom_components/frigate/manifest.json) | 32,286 | `hass-web-proxy-lib==0.0.8` |
| [Alexa Media Player v5.24.1](https://raw.githubusercontent.com/alandtse/alexa_media_player/v5.24.1/custom_components/alexa_media/manifest.json) | 31,621 | `alexapy==1.40.0`, `dictor<0.2,>=0.1.12` |
| [Browser mod v3.5.0](https://raw.githubusercontent.com/thomasloven/hass-browser_mod/v3.5.0/custom_components/browser_mod/manifest.json) | 31,561 | None declared |
| [WebRTC Camera v3.6.1](https://raw.githubusercontent.com/AlexxIT/WebRTC/v3.6.1/custom_components/webrtc/manifest.json) | 29,422 | None declared |
| [Waste Collection Schedule v2.36.0](https://raw.githubusercontent.com/mampfes/hacs_waste_collection_schedule/v2.36.0/custom_components/waste_collection_schedule/manifest.json) | 29,113 | `pdfminer.six`, `icalevents>=0.2.1`, `pypdf` |
| [Alarmo v1.10.20](https://raw.githubusercontent.com/nielsfaber/alarmo/v1.10.20/custom_components/alarmo/manifest.json) | 28,106 | None declared |
| [Tuya Local 2026.11.2](https://raw.githubusercontent.com/make-all/tuya-local/2026.11.2/custom_components/tuya_local/manifest.json) | 26,584 | `tinytuya==1.21.2` |
| [Xiaomi Home v0.5.0](https://raw.githubusercontent.com/XiaoMi/ha_xiaomi_home/v0.5.0/custom_components/xiaomi_home/manifest.json) | 23,747 | All 5 present |
| [Dreame Vacuum v2.0.3](https://raw.githubusercontent.com/Tasshack/dreame-vacuum/v2.0.3/custom_components/dreame_vacuum/manifest.json) | 21,969 | `mini-racer` missing from the base image. Casa Server 0.2.15 bundles `mini-racer 0.14.1` with Alpine compatibility libraries. |

## Runtime and hardware checks

- Home Assistant on the Streamer opened the Xiaomi Home and Alexa Devices account forms. Account registration and device import are separate checks.
- Casa Server bundles the Matter Server with its own fabric storage. Matter over Thread also uses a Thread border router. Zigbee uses an appropriate coordinator. MQTT communicates with a broker. Frigate needs its own Frigate instance as well as a configured MQTT integration. [Matter](https://www.home-assistant.io/integrations/matter/) · [ZHA](https://www.home-assistant.io/integrations/zha/) · [MQTT](https://www.home-assistant.io/integrations/mqtt/) · [Frigate](https://docs.frigate.video/integrations/home-assistant/)
- Casa Server 0.2.16 bundles 28 wheels selected against the installed Core 2026.12.2 distributions on Linux ARM64 with Python 3.14. Home Assistant sees the local wheel directory when it resolves requirements during integration setup. PyPI remains available for other packages. The wheel set includes a build of dictor 0.1.12, whose upstream release publishes a source distribution only.
- Package resolution and APK installation are separate from signing in, pairing devices, and validating the capabilities of a particular model. [Home Assistant integration requirements](https://contributors.home-assistant.io/core/integrations/manifest/#requirements)
