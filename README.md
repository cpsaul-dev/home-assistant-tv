# Casa for Home Assistant

Run upstream Home Assistant Core on a Google TV Streamer with **Casa Server**. Control your home from **Home** (called **Hogar** in Spanish), a separate Android app for an existing Home Assistant server. Start with the [welcome and installation guide](docs/index.md).

## Why Casa Server

- **Use what you already have.** A compatible Google TV Streamer can host your smart home. The server edition for tablets is planned.
- **Run fewer devices.** Reusing an Android device that already stays powered can reduce the hardware and electricity your setup needs. Actual savings depend on your setup.
- **Keep control local by default.** Home Assistant and its configuration live on your device. Integrations that support local control can work over your home network. Some devices still require a vendor bridge or account.

## Choose your app

| App | Use it to |
| --- | --- |
| **Casa Server** | Run Home Assistant Core, manage the local server and configure the optional Cloudflare connector. Verified on a Google TV Streamer. |
| **Home / Hogar** | Connect to an existing Home Assistant from Android 8 or later. This includes phones, tablets and Android TV. The Streamer client has been tested on hardware. |
| **Clean Your TV integration** | Open Home favorites from a compatible launcher. See the [launcher integration contract](docs/casa-launcher.md). |

## What the server needs

The current Casa Server build targets the tested **Google TV Streamer** with Android 14 or later and an ARM64 kernel. The signed offline APK is about **880 MiB**. Leave several gigabytes free for preparation and allow extra room for a backup and updates. On the tested Streamer, available space fell by about 8 GiB from the beginning of runtime reconstruction to peak temporary usage. Required space varies by build and update method.

Casa Server runs Shroot as an ordinary Android app. Shroot uses the existing Android kernel to run the Linux userspace for Home Assistant and Matter. The server works without root, a virtual machine, Shizuku, or ongoing ADB access. Android can interrupt the service during upgrades, reboots or system shutdowns. See [runtime validation and recovery](docs/single-apk-runtime-research.md).

| Devices | Hardware needed |
| --- | --- |
| Wi-Fi and Ethernet devices | Your existing network and a compatible Home Assistant integration. |
| Matter over Thread | A Thread border router. The Google TV Streamer has one built in. The Aqara U200 Lite has been observed online after restoring the Matter fabric. |
| Zigbee | A compatible coordinator, such as an Ethernet coordinator. The Streamer’s internal radio serves its Thread role. Pairing with a physical Zigbee adapter remains to be verified for this build. |

## Releases and installation

Check [GitHub Releases](https://github.com/cpsaul-dev/home-assistant-tv/releases) for available downloads. An artifact from the older Shizuku-based preview has a different installation process. Follow the [current installation guide](docs/index.md) when you have the signed Shroot-based Casa Server APK.

Before upgrading or uninstalling, save a verified recovery copy of your Home Assistant configuration and Matter fabric outside the app. Uninstalling Casa Server removes its private runtime and data. For ADB updates, the current verified path uses a full reinstall over the existing package with the same signing lineage.

```sh
adb install --no-incremental -r casa-server.apk
```

See the [update and recovery notes](docs/single-apk-runtime-research.md#installing-a-casa-server-update-over-adb) for the Streamer installation incident and the recovery plan.

## Project status

The signed Streamer build runs Home Assistant Core with a separate local Matter process. The recovery test restored both services and Matter reported the existing Aqara node online. Casa Server’s **Update** tile opens the Home Assistant update screen. Applying Core releases from Casa Server, automatic encrypted backups, remote Cloudflare validation, and physical NFC and Zigbee commissioning remain work in progress. See [the full status in the welcome guide](docs/index.md#what-is-still-in-progress).

## Build

Use Android SDK 36 and JDK 17 or newer. From [runtime](runtime), run `./gradlew :app:lintRelease :app:assembleRelease` for Home. See [the Shroot-based server build notes](runtime/shroot-probe/kirkwood/README.md) for the server APK and its runtime artifacts.

## Credits and licensing

Designed by Saúl Castellano Pacheco. Built with Codex by OpenAI. Casa is an independent, unofficial project for Home Assistant. The original Casa code is available under the [European Union Public Licence, version 1.2](LICENSE). See [third-party licenses and source](THIRD_PARTY_NOTICES.md) for included components.
