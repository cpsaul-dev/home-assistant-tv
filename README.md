# Casa for Home Assistant

Casa Server runs upstream Home Assistant Core directly on a compatible ARM64 Android device without root. Casa is the companion app for controlling Home Assistant from Android phones, tablets, and Google TV.

## What guides Casa Server

- **Use what you already have.** A compatible Android tablet or Google TV device can host Home Assistant. If you already own one, you can get started without buying a dedicated server.
- **Run fewer devices and use less electricity.** Hosting Home Assistant on a device you already keep powered can replace a separate always-on computer or hub. The savings depend on your setup.
- **Privacy by default.** Home Assistant runs on your device, and local integrations can control devices over your home network without a cloud subscription or a separate vendor hub when the devices support direct local control. Some integrations still require a manufacturer account, cloud service, or bridge.

## What Zigbee and Thread require

| Devices | What you need |
| --- | --- |
| Zigbee | A compatible Zigbee coordinator, such as a network-connected adapter. Casa Server does not use the Google TV Streamer’s internal radio as a Zigbee coordinator. |
| Matter over Thread | A Thread border router. If you have a Google TV Streamer, you can use its built-in Thread border router. Otherwise, use a compatible border router you already have or add one. |

## Try the Android client

1. Download **casa-cliente-favoritos.apk** from [Releases](https://github.com/cpsaul-dev/home-assistant-tv/releases).
2. Open the APK on your device and allow that source to install apps when Android prompts you.
3. Open Casa, choose the option to connect to an existing Home Assistant, and use the server address from your local network. For plain HTTP, enter the server’s private IPv4 address and port, for example `http://192.168.1.50:8123`, and allow local HTTP when prompted. Use the actual port from your installation.
4. Sign in using the pairing flow or supply a Home Assistant access token in the connection settings. The client also offers QR pairing so you can authorize from a browser on your phone.

The client uses Android 8 (API 26) or later. These preview APKs are signed with a development key. The Android TV client has been tested on a Google TV Streamer. Physical phone and tablet testing is still in progress.

## Run the Android server

- **casa-servidor-reanudacion-pruebas.apk** downloads the pinned upstream ARM64 image.
- **casa-servidor-offline-candidato.apk** includes the image for offline installation.
- Allow at least 5 GB of free storage before installing. The server requires a compatible ARM64 runtime and Shizuku authorization. It is experimental and may need intervention after Android restarts.
- Keep the server on your local network.

The server and Matter have run on the Streamer. A complete clean installation using the latest download build, autonomous recovery, and physical Zigbee commissioning still need verification.

## Launcher integration

The matching Clean Your TV test build opens the quick favorites panel from its Casa entry. The full dashboard is available from the quick panel. Server controls remain in launcher settings. See [the intent contract](docs/casa-launcher.md).

See [preview validation](docs/release-validation.md) for what has been tested and what remains.

## Build

The Android source is in [runtime](runtime). Use Android SDK 36, JDK 17 or newer, and Gradle 9.4.1. From `runtime`, run `./gradlew :app:lintRelease :app:assembleRelease` for the client. To prepare the optional server runtime bundle, see `runtime/deploy/prepare-android-runtime.py --help` and set `HOMERUNTIME_SERVER_ASSETS` before running `./gradlew :app:lintServer :app:verifyServerApk`.
