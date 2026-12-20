# Kirkwood compatibility fixture

This fixture uses a separate package, `org.casa.runtimecore`, and starts a
new Home Assistant instance on loopback port 39127. On first run it
creates a minimal configuration in the lab app's private storage.
It packages the tested ARM64 CLI and helpers as executable payloads of a
32-bit-installable diagnostic APK. This is a lab packaging choice for a
32-bit Android userspace on a 64-bit kernel, not an Android ARMv7 native
library. Do not copy it into a release package.

Use the upstream Shroot 1.2.0 Android bundle. In a separate Shroot source
checkout, apply `static-image-worker.patch`, configure the Android NDK
toolchain for `arm64-v8a` with `ANDROID_PLATFORM=android-34` and
`SHROOT_BUILD_TESTS=OFF`, then build the `image` target. Apply `import-progress.patch` as well when collecting phase progress. This builds the
image worker with static Bionic and removes its dependency on the absent
system linker. Static Bionic does not have the same Android DNS integration
as upstream's dynamic worker. This fixture uses an offline image.

The fixture uses the existing verified ARM64 Home Assistant rootfs prepared
for the server's offline path. It must not be built with a home backup,
Matter fabric, or real credentials. The app copies the fixture image into
its private storage, imports it under its Android UID, and reports stages
to its private `lab.log`. It uses no Shizuku IPC or ADB connection. ADB can
install, observe, and remove this debuggable fixture without interrupting
the production app. The shell can start the bounded, permission-protected
foreground service without bringing an activity to the foreground. The lab
activity's D-pad button uses the continuous mode, which preserves the
configuration file and has no five-minute diagnostic cutoff. Uninstalling
the lab removes its private Shroot library and Home Assistant data. The
instrumented worker reports the archive pass and entry count in the lab
log without printing any filenames for successful entries.

After staging the original archive with the parent project's `prepare.py`:

```sh
bash build-fixture.sh ../build/runtime/jniLibs/arm64-v8a \
  /path/to/ndk-build/libshroot_guest_image.so /path/to/test-rootfs.tar.gz /tmp/casa-core-lab.apk
```

The rootfs archive used for the initial experiment had SHA-256
`6759935626e9d14a54f12099a520faf4b82252b29dc369d99d9576f0e4c46f6e`.

## Prepared library path

Build the same Shroot 1.2.0 library on a Linux ARM64 host using the verified
clean input archive. Keep the environment name `corelab`. Stop all operations
on the library before archiving it, and archive the complete `library`
directory without flattening links. Package the archive into the diagnostic
APK with the optional flag:

```sh
bash build-fixture.sh --prepared-library ../build/runtime/jniLibs/arm64-v8a \
  /path/to/ndk-build/libshroot_guest_image.so /path/to/prepared-library.tar.gz /tmp/casa-core-lab.apk
```

The app streams the archive into its private directory through Android's
tar utility. This skips reconstruction from a distribution tarball on the
target, but still requires validating that the imported environment opens
and can run under the target Android UID.

For diagnosis, apply `job-errors.patch` to the upstream source and build
`shroot-cli` as well. Stage that CLI in place of `libshroot_cli.so` in the
diagnostic native files. The planned checks resolve the catalog entry,
run a guest program, and ask Python for its version before starting Core.

## Portable export

The Linux image worker defaults to the C locale without calling
`setlocale`. The lab compared synthetic ASCII and non-ASCII names. With
the UTF-8 adapter loaded, the native Linux worker imports and exports the
non-ASCII fixture. Compile the adapter for Linux ARM64 and use it only in
the disposable Linux environment performing the export:

```sh
clang --target=aarch64-linux-gnu -nostdlib -shared -fPIC -fuse-ld=lld \
  -Wl,-z,noexecstack utf8-locale.c -o utf8-locale.so
LD_PRELOAD=/path/to/utf8-locale.so shroot --library /path/to/clean/library \
  backup corelab /path/to/corelab.tar.zst
bash build-fixture.sh --portable-backup ../build/runtime/jniLibs/arm64-v8a \
  /path/to/ndk-build/libshroot_guest_image.so /path/to/corelab.tar.zst /tmp/casa-portable-lab.apk
```

A portable snapshot restores through Shroot's importer on the Android host,
which reconstructs backing-file identities locally. It is not a raw copy of
the source machine's namespace database.

## Release signing

To build a non-debuggable APK, provide the repository's existing release
settings through `HOMERUNTIME_RELEASE_KEYSTORE`,
`HOMERUNTIME_RELEASE_KEY_ALIAS`, `HOMERUNTIME_RELEASE_STORE_PASSWORD`, and
`HOMERUNTIME_RELEASE_KEY_PASSWORD`. The build verifies the resulting APK.
Keep the keystore and its passwords outside the checkout.

An existing test installation can retain its package data only when
Android accepts the release as an update. For a key change, use an
authorized signing certificate lineage supplied through
`HOMERUNTIME_RELEASE_LINEAGE`. Verify the update on a disposable install
before applying any key change to a real installation. A disposable-key
build confirmed that the fixture can be signed with a lineage, uses an
APK Signature Scheme v3 signature, and disables the debuggable flag.

Release builds also check the result. The script fails when the APK is
debuggable, when `CASA_RELEASE_CERT_SHA256` is set and the APK is signed with
another certificate, and when `CASA_PREVIOUS_APK` is set and the new APK lacks
an asset that the previous release had, such as `assets/cloudflared`. A
`casa-server.apk` or `casa-server-update.apk` is never signed with the debug
key unless `CASA_ALLOW_DEBUG_KEY=1` is set. Each build writes
`<output>.inputs.sha256` with the digest of every packaged file, for comparing
releases.

## Casa Server on Google TV

The server APK has its own icon and manages Home Assistant, Matter, and
the optional Cloudflare connector. The separate Home client shows the
house, favorites, and device controls. Keep the two packages installed
when you want both views. The signed Google TV package does not cover
the separate tablet build.

The Server card provides the service state and controls. The Updates
card opens Home Assistant's update page. Downloading and replacing the
Core runtime entirely from that card remains separate work.

For Cloudflare, create a remotely managed tunnel and protect the
application with Cloudflare Access. Configure its origin as the
Streamer connector's loopback Home Assistant URL. The migrated setup
uses `http://127.0.0.1:18127`. When Cloudflare is configured, Casa Server
enables forwarded headers in Home Assistant at startup and adds only
`127.0.0.1/32` to the existing trusted proxies. It leaves the YAML intact.
Enter the connector token in Casa Server, then restart Casa Server.
Casa Server encrypts the saved token with AES-GCM using a key in Android
Keystore. An in-place signed update preserves it and migrates an existing
plaintext token. The connector uses a private temporary file during startup.
Clearing app data, uninstalling or moving to another device requires entering
the token again. Test remote access with the configured domain and Access policy.

- [Cloudflare Tunnel setup](https://developers.cloudflare.com/tunnel/get-started/)
- [Cloudflare Access for self-hosted web apps](https://developers.cloudflare.com/cloudflare-one/setup/secure-private-apps/private-web-app/)
- [Home Assistant reverse proxy settings](https://www.home-assistant.io/integrations/http/#reverse-proxies)

## Experimental Bluetooth scanner

Casa Server can use Android's BLE scanner to pass nearby BLE
advertisements to the Home Assistant Bluetooth subsystem on the same
device. The permission prompt uses Android's Nearby devices permission.
Casa Server also registers a connectable GATT adapter for nearby BLE
peripherals that advertise connectability. It uses Android's Bluetooth
stack for characteristic and descriptor reads, writes and notifications.
The connection transport is bound to loopback and authenticated with an
app-private key. Integrations configure devices and their credentials in
Home Assistant. Devices needing Android bonding must be paired in Android.

1. In Casa Server, open **Bluetooth bridge**, enable it and grant Nearby
   devices access.
2. Restart Casa Server to install and load the local `casa_ble` integration.
3. In Home Assistant's Bluetooth settings, check for **Casa Server BLE**
   and **Casa Server GATT**. Validate discovery, connection and readback
   with the particular integration before relying on its controls.

Casa Server maintains a single private, short-lived snapshot of matched
advertisements. Home Assistant ignores expired snapshots. Disabling the
scanner takes effect on the next Casa Server restart. Casa Server removes the entry it manages when the scanner is disabled.

Build and syntax checks do not establish device or standby compatibility.

## Resume after an APK update

Install the new build over the existing package with a compatible signing
certificate. For ADB, use `adb install --no-incremental -r casa-server.apk`.
Keep the Home Assistant configuration and Matter fabric in the existing
app data directory. Both the native libraries and the bundled runtime
archives can be replaced in the APK while the installed guest libraries
and writable state are reused.

If the server was started in Casa Server, Android's package-replaced
broadcast resumes it after the update. A manual stop clears that setting.
The choice to start after a device reboot is independent. With an
existing Matter library, Casa Server waits up to one minute for the
local Matter WebSocket before launching Core. If Matter cannot start,
Core still starts, reports the transport failure in the runtime log
and can retry from its integrations. The Matter endpoint is unchanged.

Keep a verified external backup before installing an update. In Casa Server,
**Backup › Export backup** stops the server and saves the Home Assistant
configuration and the Matter fabric (`matter-lab-data`) as a `.tar.gz`, without
Home Assistant's own `config/backups`. **Restore backup** checks the whole file
before changing anything, keeps the replaced folders as `*.before-restore` and
starts the server. The file holds credentials and Matter keys: store it away
from the device. A normal
in-place update preserves app data. Uninstalling or clearing app data
requires restoring the Home Assistant configuration and Matter fabric
before the same devices can be used again.


## Integration dependencies

Casa Server prepares a private integration asset at first launch. MiniRacer
uses the bundled ARM64 wheel and loads Alpine's compatibility libraries when
the integration imports it. A local wheel directory is made available to
Home Assistant's standard dependency installer. It installs packages when an
integration requires them and can still use its configured indexes.

Stage the inputs pinned by `prepare-dreame.py` and the wheels listed in
`community-wheels.sha256`. Build the asset with:

```sh
python3 prepare-dreame.py /path/to/verified-inputs /tmp/dreame-runtime-v2.tar.gz \
  --wheels /path/to/verified-wheels
```

Set `CASA_DREAME_COMPAT_ARCHIVE=/tmp/dreame-runtime-v2.tar.gz` for
`build-fixture.sh`. The digests are checked before copying files into the
asset. See the [dependency audit](../../../docs/integration-dependencies.md)
for the image and integration versions used in resolution.
