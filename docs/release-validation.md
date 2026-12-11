# Preview validation

| Area | Evidence from the current preview | Remaining validation |
| --- | --- | --- |
| Android client | Connected native dashboard, real device state, compact favorites, category settings, and launcher entry tested on Google TV Streamer. QR authorization completed against a real Home Assistant in an emulator. | Repeat on physical phones and tablets, including NFC writes, actions, and mobile QR scanning. |
| Lock controls | The tested Matter lock reported door-opening support and Casa showed separate unlock and latch-opening controls. Delayed and missing state confirmations were tested against a simulated lock. | Time state feedback on hardware and verify latch opening with the owner present. |
| Android server | Upstream Core and Matter ran on the Streamer. A clean offline install and supervised recovery passed in the lab. The download APK fetched and verified the official image before the emulator stopped responding during import. | Finish a clean download install, repeat the latest offline install, and verify recovery without a computer. |
| Networking and radios | The Streamer works as a Thread border router for the existing Matter lock. | Commission a Zigbee device through a compatible coordinator and test migration of existing Matter data. |
| Remote and voice access | Local access works without Home Assistant Cloud. | Validate Pangolin and Cloudflare access options, voice control without the Home Assistant subscription, and the specific Ring/Alexa/Sonos devices in use. |
| Release | APK signatures and SHA-256 files are available for the test builds. The project is distributed as a testing preview. | Production signing and broader hardware testing. |

## Server recovery candidate

The recovery APK resumes the requested server action after Shizuku setup. Server compilation and Android lint passed. The published asset matches the local APK by SHA-256. A fresh setup with the TV remote and recovery after a full reboot without a computer remain release gates.

The checkpoint and LAN test suites pass 15 cases, including interrupted port changes, port conflicts, corrupt checkpoints, and preservation of existing HTTP settings. The tests use temporary configuration and a loopback listener.

On the Streamer, local DNS-SD resolved the Thread border router announcement to the same LAN address as the server. Matter Server reported the paired lock available and included its lock-state attribute. These checks cover router discovery and the existing device. Commissioning a new device remains a separate hardware test.

A temporary Android APK executed a packaged ARM64 test binary on the Streamer. The packaged Shroot binary exited with status 159 during its version check. Recovery without Shizuku remains unverified.

[Recovery APK](https://github.com/cpsaul-dev/home-assistant-tv/releases/download/v0.2.0-preview.1/casa-servidor-recuperacion.apk)

## Native Docker on a rooted Fire HD 8

LineageOS now lists the 2024 Fire HD 8, including models KFRAPWI and KFRASWI. Its published device configuration uses the ARM64 GKI defconfig plus a `raspite.config` fragment. The defconfig disables `CONFIG_PID_NS`, and the published device fragment does not override it. The Moby kernel checker lists PID namespaces among the general prerequisites. Confirm the effective configuration on the actual device before planning a native Docker install.

[LineageOS device information](https://lineageos.github.io/lineage_wiki/devices/raspite/variant3/) · [Device build configuration](https://github.com/LineageOS/android_device_amazon_mt8169-common/blob/lineage-24.0/BoardConfigCommon.mk) · [Kernel defconfig](https://github.com/LineageOS/android_kernel_amazon_mt8169/blob/lineage-24.0/arch/arm64/configs/gki_defconfig) · [Moby kernel checker](https://github.com/moby/moby/blob/master/contrib/check-config.sh)
