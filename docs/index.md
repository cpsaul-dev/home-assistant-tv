# Welcome to Casa

Make the Android device you already own the center of your smart home. **Casa Server** runs Home Assistant on your Google TV Streamer. **Home**, called **Hogar** in Spanish, is the lightweight app for controlling a Home Assistant server from your phone, tablet or TV.

[Current downloads and Obtainium links](../README.md#current-downloads)

## Set up Casa Server on a Google TV Streamer

The tested host is the Google TV Streamer with 4 GB of RAM. Casa Server requires Android 14 or later, an ARM64 kernel, free storage for setup, and a connection to your home network. The signed offline server APK is about 880 MiB and includes the runtime images. Initial setup performs a local import that can take considerably longer than later launches.

1. Get the signed **Shroot-based Casa Server** APK. Open it on the Streamer and approve installation if Android asks. The older Shizuku-based preview has its own setup.
2. Open **Casa Server**. Select **Server** and choose **Start server**.
3. Wait for Home Assistant to become available. From **Server**, choose **Open Home Assistant**. Create your owner account and complete Home Assistant’s first-run setup.
4. To connect from another device, enable **Allow access from the local network** in the **Server** options. Restart the server to apply the setting. Use the Streamer’s private IP address and the configured Home Assistant HTTP port in Home.
5. Turn on **Start when the device starts** if you want Android to bring the server back after a reboot. A prepared runtime is required. After a normal signed update, Android can also resume it automatically.

The server holds your Home Assistant data and credentials in its Android app storage. Automations depend on the Streamer staying powered and connected to the appropriate networks.

## Connect Home to the server you already have

1. Install the **Home / Hogar** APK on Android 8 or later.
2. Open **Home** and choose to connect to an existing Home Assistant server. Enter its address and sign in. The QR option lets you authorize the connection from a browser on your phone.
3. Use your actual server address and port. For HTTP on a trusted local network, enter a private IPv4 address such as `http://192.168.1.50:8123` and enable local HTTP when prompted.

### Use Home without the web dashboard

- Open **Settings → Integrations** to see installed integrations or start setup.
- Open **⋯ → Automations** to create, enable, disable or edit rules. The guided editor supports time and state triggers, an optional state condition, and common actions. Existing configurations can be edited in the advanced JSON editor if Home Assistant allows editing.
- On phones or tablets with NFC, open **Settings → NFC actions** to write a tag for a lock or an enabled automation. Home requires an unlocked device for tag actions. Direct lock actions ask for confirmation when Home cannot verify that you are near the Home zone.
- Use **Settings → Ventilation reminders** to opt into a daily notification. The schedule follows the season and the Home Assistant server time zone. The client uses the Home zone to determine the hemisphere and does not request phone location for these reminders.

## Add devices

- **Matter over Thread** uses a Thread border router. The Streamer’s built-in Thread border router can fill that role. A device linked to another Matter controller may need to be shared with Home Assistant from that controller’s app.
- **Zigbee** requires a compatible external coordinator. An Ethernet coordinator is one option. The Streamer’s built-in Thread role does not provide a Zigbee coordinator to Casa Server.
- **Other devices** follow their Home Assistant integration’s requirements. Local integrations are preferred. Some vendors require an account or hub.

## Update or uninstall

Keep a safe copy of your Home Assistant configuration and Matter fabric outside the app before replacing or removing Casa Server. Uninstalling clears the app’s private data. Use a standard signed update or the documented full ADB install. An incremental ADB install on the tested Streamer made its app data unavailable and required recovery from a backup. [Update and recovery notes](single-apk-runtime-research.md#installing-a-casa-server-update-over-adb)

## What is still in progress

- **Server maintenance.** Downloading and applying Core updates in Casa Server, retaining the previous release, and restoring from encrypted backups with the remote.
- **Remote access.** The current server includes a Cloudflare connector and token settings. A live tunnel through Cloudflare Access still needs end-to-end testing.
- **Mobile.** Background event alerts and physical phone, tablet and NFC validation remain pending.
- **Hardware.** Zigbee pairing on a physical coordinator, a clean installation walkthrough using only the TV remote, and a separate Casa Server edition for tablets.
