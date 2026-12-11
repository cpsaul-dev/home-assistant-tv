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

## Install Home for Android

1. Download [hogar.apk](https://github.com/cpsaul-dev/home-assistant-tv/releases/download/v0.2.0-preview.1/hogar.apk). The app appears as **Home** in English and **Hogar** in Spanish.
2. Open the APK on your device and allow that source to install apps when Android prompts you.
3. Open Home, choose the option to connect to an existing Home Assistant, and use the server address from your local network. For plain HTTP, enter the server’s private IPv4 address and port, for example `http://192.168.1.50:8123`, and allow local HTTP when prompted. Use the actual port from your installation.
4. Sign in using the pairing flow or supply a Home Assistant access token in the connection settings. The client also offers QR pairing so you can authorize from a browser on your phone.

The client uses Android 8 (API 26) or later. These preview APKs are signed with a development key. The Android TV client has been tested on a Google TV Streamer. Physical phone and tablet testing is still in progress.

## Install Casa Server

You need a compatible ARM64 Android tablet or Google TV device, at least **5 GB of free storage**, and a local network connection. The download build also needs internet access to fetch the pinned official Home Assistant image. Casa Server bundles Shizuku, Shroot, and the Matter runtime. Android still requires you to approve installation and authorize Shizuku.

1. **Download and open the server APK on the device that will host Home Assistant.** Use [the 137 MiB download build](https://github.com/cpsaul-dev/home-assistant-tv/releases/download/v0.2.0-preview.1/casa-servidor-recuperacion.apk). The [offline candidate](https://github.com/cpsaul-dev/home-assistant-tv/releases/download/v0.2.0-preview.1/casa-servidor-offline-candidato.apk) includes the Home Assistant image in the APK and is about 947 MiB.
2. **Allow the APK installation.** If prompted, allow installs from the app that opened the APK. Open Casa Server, start setup, and accept the introductory screen.
3. **Authorize Shizuku.** If it is missing, let Casa install its bundled copy and approve the Android prompt. In Android developer options, enable wireless debugging. Follow the pairing and start prompts in Shizuku, return to Casa Server, and grant its Shizuku permission when asked.
4. **Wait for installation and startup.** Casa prepares the runtime, obtains and verifies the image, and starts Home Assistant. The setup progress appears on screen.
5. **Create your Home Assistant account.** When the setup screen opens, create the owner account and complete the initial Home Assistant setup. If the screen does not open automatically, choose **Set up Home Assistant** in Casa Server.
6. **Connect other devices if you want to use Casa from another screen.** Enable local network access in Casa Server settings. Open the separate Casa client on your phone, tablet, or TV, choose **Connect to an existing Home Assistant**, and use the local address displayed by Casa Server. Configure Matter separately if you use it.

If Home Assistant stops after Android restarts, make sure wireless debugging and Shizuku are running, then choose **Resume server** in Casa Server. A complete clean installation of the latest download build using only the TV remote, recovery without a computer, and physical Zigbee commissioning still need verification.

## What Shroot and Shizuku do

These components are part of **Casa Server**. The lightweight **Home** app (shown as **Hogar** in Spanish) connects to an existing Home Assistant server and needs neither component.

- **Shroot** provides the Linux environment that runs the official ARM64 Home Assistant Core image on Android's existing kernel, without a virtual machine. Casa Server uses it to install and launch Core and the Matter runtime. Android compatibility, storage space, and the health of the host device affect whether the server stays available. [Shroot project](https://github.com/mekhontsev/shroot/tree/v1.2.0)
- **Shizuku** lets Casa Server start and manage its runtime with Android's ADB shell privileges. Android still controls access, and Casa Server does not need root. The current build requires wireless debugging and user approval. If Android stops Shizuku or wireless debugging is disabled, Casa Server may need you to re-enable it and resume the server. [Shizuku setup guide](https://shizuku.rikka.app/guide/setup/)

### Permissions and risks

- **Wireless debugging grants elevated access.** An approved ADB peer can run commands with Android shell privileges. Enable it on a trusted network, pair only clients you recognize, and grant Shizuku access only to apps you trust. If you stop using Casa Server, revoke its Shizuku permission, forget unneeded paired devices, and disable wireless debugging in Android settings. [Android wireless debugging](https://developer.android.com/tools/adb#connect-to-a-device-over-wi-fi)
- **Installing the APK grants permission to an installation source.** Allow it for the app that opens the downloaded APK when Android prompts. You can turn that permission off again after setup. Download packages from [the project's release page](https://github.com/cpsaul-dev/home-assistant-tv/releases).
- **Home Assistant can control real devices and holds integration credentials.** Use a strong owner password and keep the server on your local network unless you have configured secure remote access. The server runs on the same Android device you use for TV or tablet tasks, so a reboot, sleep policy, or loss of network can interrupt automations. Keep a backup before updating or removing the server.

## Launcher integration

The matching Clean Your TV test build opens the quick favorites panel from its Casa entry. The full dashboard is available from the quick panel. Server controls remain in launcher settings. See [the intent contract](docs/casa-launcher.md).

See [preview validation](docs/release-validation.md) for what has been tested and what remains.

## Build

The Android source is in [runtime](runtime). Use Android SDK 36, JDK 17 or newer, and Gradle 9.4.1. From `runtime`, run `./gradlew :app:lintRelease :app:assembleRelease` for the client. To prepare the optional server runtime bundle, see `runtime/deploy/prepare-android-runtime.py --help` and set `HOMERUNTIME_SERVER_ASSETS` before running `./gradlew :app:lintServer :app:verifyServerApk`.
