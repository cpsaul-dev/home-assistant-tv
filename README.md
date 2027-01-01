<p align="center">
  <img src="docs/assets/casa-icon.svg" width="88" height="88" alt="Casa">
</p>

<h1 align="center">Casa</h1>

<p align="center"><strong>Local smart home control for Android</strong></p>

<p align="center"><a href="docs/index.md">English installation guide</a> · <a href="docs/index.es.md">Guía en español</a></p>

> **Alpha.** Casa Server, Hogar and the Clean Your TV integration are early builds for testing. Features and compatibility may change.

Run upstream Home Assistant Core on a Google TV Streamer with **Casa Server**. Control your home from **Home** (called **Hogar** in Spanish), a separate Android app for an existing Home Assistant server. Start with the [welcome and installation guide](docs/index.md).

[Install Obtainium](https://github.com/ImranR98/Obtainium/releases/latest) · [Add Hogar or Clean Your TV](#current-downloads)

[Design and development index](docs/design/README.md)
[Flujo de la cerradura y sus automatizaciones](docs/lock-automation-flow.md)

## Reference setup

The goal is a Home Assistant setup that looks good on the TV and gives older Android devices a second life as control panels.

- **Server and TV.** A Google TV Streamer (4K) runs Casa Server and Home Assistant Core in the background. The TV can show the same home in Hogar or open favorites from Clean Your TV. The Streamer has 4 GB of RAM, 32 GB of storage, Ethernet, and a built-in Thread border router. [Google TV Streamer specifications](https://support.google.com/googletv/answer/15273676?hl=en)
- **Zigbee.** The planned setup connects a compatible Zigbee Ethernet coordinator to the same local network. Hogar detected a simulated Ethernet coordinator in the Streamer test. Pairing is still to be verified with physical Zigbee hardware.
- **Wall or tabletop panel.** Install Hogar on an Android phone or an older tablet and connect it to the same Home Assistant. The client supports Android 8 or later.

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

## Screenshots

| Hogar on a phone | Hogar on a tablet |
| --- | --- |
| <img src="docs/screenshots/hogar-phone.png" alt="Hogar phone dashboard with example sensors and door lock" width="220"> | <img src="docs/screenshots/hogar-tablet.png" alt="Hogar landscape tablet dashboard with example sensors" width="540"> |

| Hogar on Google TV | Casa Server | Clean Your TV |
| --- | --- | --- |
| ![Hogar settings on Google TV](docs/screenshots/hogar-tv.png) | ![Casa Server cards with Home Assistant and Matter running](docs/screenshots/casa-server.png) | ![Clean Your TV with the Hogar tile selected](docs/screenshots/clean-your-tv.png) |

The phone and tablet screenshots use an example home in an Android emulator. The original TV screenshots were captured on the Google TV Streamer. The Rooms and interface guide screenshots were captured on a TCL Android TV. The Casa Server screen shows the Bluetooth test build.

## What the server needs

The current Casa Server build requires **Android 14 or later** and an **ARM64 kernel**. The tested host is the Google TV Streamer with **4 GB of RAM**, which is the recommended starting point. Lower-memory hosts and a tablet server edition have not been validated. The signed offline APK is about **880 MiB**. Leave several gigabytes free for preparation and allow extra room for a backup and updates. On the tested Streamer, available space fell by about 8 GiB from the beginning of runtime reconstruction to peak temporary usage. Required space varies by build and update method.

Casa Server runs Shroot as an ordinary Android app. Shroot uses the existing Android kernel to run the Linux userspace for Home Assistant and Matter. The server works without root, a virtual machine, Shizuku, or ongoing ADB access. Android can interrupt the service during upgrades, reboots or system shutdowns. See [runtime validation and recovery](docs/single-apk-runtime-research.md).

| Devices | Hardware needed |
| --- | --- |
| Wi-Fi and Ethernet devices | Your existing network and a compatible Home Assistant integration. |
| Matter over Thread | A Thread border router. The Google TV Streamer has one built in. The Aqara U200 Lite has been observed online after restoring the Matter fabric. |
| Zigbee | A compatible coordinator, such as an Ethernet coordinator. The Streamer’s internal radio serves its Thread role. Pairing with a physical Zigbee adapter remains to be verified for this build. |

| Interface guide on Android TV | Rooms drawer on Android TV | Room icon picker |
| --- | --- | --- |
| ![Interface guide on Android TV](docs/screenshots/hogar-guide-tv.png) | ![Rooms drawer on Android TV](docs/screenshots/hogar-rooms-tv.png) | ![Room icon picker](docs/screenshots/hogar-room-icons-tv.png) |

![Room presets on Android TV](docs/screenshots/hogar-room-presets-tv.png)

In **Automations**, use **Add trigger** to pick an option from Home Assistant, choose an **NFC tag**, or leave the automation manual. Saving writes the configuration to Home Assistant and refreshes the list. For NFC, save after selecting the tag trigger. On an NFC-capable phone, hold the tag against the phone when prompted. Writing replaces existing NDEF content.

## Organize your dashboard

Open **Rooms** and press and hold a room or **All** to create, edit, reorder, or delete a room. Choose an icon and suggested name and assign device tiles. On TV, press Left at the left edge of the dashboard to open Rooms, then Right to close it. The drawer moves the dashboard aside. Tablets open Rooms at the left edge. On a phone, swipe right from the middle of the left edge to open the Rooms drawer. Rooms and category selections are stored on each client.

In **Settings → Edit device categories**, select a category and choose the devices it should display. You can restore automatic selection at any time.

Hold a device tile and choose **Rename** to update its name in Home Assistant. This requires an administrator account.

A skippable interface guide opens after the first connection. Find it again under **Settings → Interface guide**.

## Current downloads

[Install Casa Server from Home](docs/instalar-casa-server.md) · [Privacy policy](docs/privacy.md) · [Política de privacidad](docs/privacidad.md) · [Legal notice](docs/legal-notice.md) · [Aviso legal](docs/aviso-legal.md) · [Notifications](docs/avisos-hogar.md) · [Home Assistant Demo lab](docs/pruebas/hogar-demo/README.md)

| App | Android devices | GitHub | Obtainium |
| --- | --- | --- | --- |
| **Hogar / Home 0.4.4** | Phone, tablet and TV | [Download APK](https://github.com/cpsaul-dev/home-assistant-tv/releases/download/hogar-v0.4.4/hogar.apk) | [<img src="docs/assets/badge_obtainium.png" alt="Add Hogar to Obtainium" width="155">](https://apps.obtainium.imranr.dev/redirect?r=obtainium%3A%2F%2Fapp%2F%257B%2522id%2522%253A%2522org.homeruntime.tv%2522%252C%2522name%2522%253A%2522Hogar%2520%252F%2520Home%2522%252C%2522author%2522%253A%2522Casa%2520Project%2522%252C%2522url%2522%253A%2522https%253A%252F%252Fgithub.com%252Fcpsaul-dev%252Fhome-assistant-tv%2522%252C%2522additionalSettings%2522%253A%2522%257B%255C%2522filterReleaseTitlesByRegEx%255C%2522%253A%255C%2522%255EHogar%2520%252F%2520Home%2520%255B0-9%255D%255C%2522%252C%255C%2522apkFilterRegEx%255C%2522%253A%255C%2522%255Ehogar%255C%255C%255C%255C.apk%2524%255C%2522%252C%255C%2522verifyLatestTag%255C%2522%253Afalse%252C%255C%2522versionExtractionRegEx%255C%2522%253A%255C%2522%255B0-9%255D%252B%2528%253F%253A%255C%255C%255C%255C.%255B0-9%255D%252B%2529%252B%2524%255C%2522%257D%2522%257D) |
| **Clean Your TV for Casa 3.6.3** | TV | [Download APK](https://github.com/cpsaul-dev/home-assistant-tv/releases/download/clean-your-tv-v3.6.3/clean-your-tv.apk) | [<img src="docs/assets/badge_obtainium.png" alt="Add Clean Your TV to Obtainium" width="155">](https://apps.obtainium.imranr.dev/redirect?r=obtainium%3A%2F%2Fapp%2F%257B%2522id%2522%253A%2522com.gathin.tvhome%2522%252C%2522name%2522%253A%2522Clean%2520Your%2520TV%2520for%2520Casa%2522%252C%2522author%2522%253A%2522Casa%2520Project%2522%252C%2522url%2522%253A%2522https%253A%252F%252Fgithub.com%252Fcpsaul-dev%252Fhome-assistant-tv%2522%252C%2522additionalSettings%2522%253A%2522%257B%255C%2522filterReleaseTitlesByRegEx%255C%2522%253A%255C%2522%255EClean%2520Your%2520TV%2520for%2520Casa%2520%255B0-9%255D%255C%2522%252C%255C%2522apkFilterRegEx%255C%2522%253A%255C%2522%255Eclean-your-tv%255C%255C%255C%255C.apk%2524%255C%2522%252C%255C%2522verifyLatestTag%255C%2522%253Afalse%252C%255C%2522versionExtractionRegEx%255C%2522%253A%255C%2522%255B0-9%255D%252B%2528%253F%253A%255C%255C%255C%255C.%255B0-9%255D%252B%2529%252B%2524%255C%2522%257D%2522%257D) |
| **Casa Server 0.2.17** | Existing Google TV Streamer installation | [Signed update](https://github.com/cpsaul-dev/home-assistant-tv/releases/download/casa-server-v0.2.17/casa-server-update.apk) | |
| **Casa Server 0.2.19** | Google TV Streamer | [Signed offline installer](https://github.com/cpsaul-dev/home-assistant-tv/releases/download/casa-server-v0.2.19/casa-server.apk) | |

[Install Obtainium](https://github.com/ImranR98/Obtainium/releases/latest) on Android, then use the links above. Each link selects its own release title and APK filename from the same GitHub repository. The client and launcher have separate Android package IDs.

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
