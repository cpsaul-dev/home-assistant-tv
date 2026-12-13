# Casa Server as a single Android package

## Objective

Install, run, recover and uninstall Casa Server from one Casa APK. Build native components from pinned source and ship them inside that package. No Shizuku, MagicDesk, Termux or other companion APK is part of the target design. Home Assistant Core remains upstream. A separate application identity, synthetic configuration and separate ports are required for every prototype. The daily installation remains outside the experiment.

## Findings

| Evidence | Implication |
| --- | --- |
| Shroot exposes an embeddable C API and documents execution under an Android application's identity. MagicDesk Linux Capsules demonstrate a self-contained APK with an app-private Linux environment without Shizuku. | Use the upstream architectural pattern and compile our own native component from source. The upstream example does not validate Kirkwood or Home Assistant. |
| Kirkwood exposes only 32-bit ARM application ABIs on the tested firmware. Prior device reports record a 32-bit zygote and no Android linker64. The kernel executed a minimal AArch64 process launched by a test APK. The production Shroot binary terminated with status 159 from that APK before printing its version. | Test the exact native component and both process identities before integrating it. A 32-bit Android process cannot load a 64-bit JNI library. The documented Linux Capsule APK is ARM64-only. An earlier BusyBox test using the Alpine loader also reported a bad system call in the app context. This narrows the issue to the native execution path, but the recorded exit code does not identify the failing system call. |
| Shizuku exposes an IPC interface to a process that already has ADB shell or root privileges. | Embedding its code could remove the auxiliary APK, but Android authorization and the elevated execution context would remain. This does not satisfy the preferred app-identity design. |
| Android links private data to the app identity and applies platform restrictions to native execution and background services. | Package executable code at build time. Store images, configuration, databases and diagnostics in private app storage. Test foreground-service lifetime and reboot separately on supported devices. |

## Proposed prototype

1. Confirm the Android application ABI, page size and kernel requirements. On a device advertising an ARM64 Android app ABI, build an independent test APK around the pinned upstream Shroot C API and a minimal Android native worker. Use a disposable package name and the normal Android app identity.
2. On Kirkwood, verify whether upstream offers a compatible packaging and execution path for its 32-bit Android userspace and 64-bit kernel. Keep the 64-bit runtime outside the 32-bit JNI process. If there is no supported entry point, record the firmware limitation and continue on an Android device with an ARM64 application ABI.
3. Validate upstream’s host-capability probe and a minimal ARM64 Linux guest before using Home Assistant. Check process start, stop, private storage persistence, DNS, a loopback listener and cleanup. Record native startup failures and diagnose them without changing platform security settings.
4. Import the verified upstream OCI image into the prototype's private directory. Bring up Home Assistant Core and Matter on test ports. Confirm authenticated read-only access, IPv6 and multicast discovery. Use a new test fabric and a disposable device for any commissioning tests.
5. Verify the TV-remote onboarding, automatic recovery after a controlled Core exit, manual resume after reboot, and automatic boot where Android permits the chosen service. Verify backups, reinstall, updates and Android uninstall cleanup. Production pairing and migration require a separate test.
6. Before distribution, check pinned artifacts and offer the corresponding source and notices for GPL-licensed components. Do not combine source or link libraries into a distributable APK before reviewing that distribution model.

## Alternative if Shroot cannot run under the app identity

On full ARM64 Android, evaluate embedding Android-native CPython from upstream source with Android-compatible Python dependencies. This would require its own Home Assistant dependency validation, with Matter as a separate port. It does not import the upstream Linux OCI image. No CPython path is established for Kirkwood's 32-bit application ABI.

For continuous operation on Android TV, evaluate the documented foreground-service types against the actual daemon use. Android 15 targets cannot start a data-sync foreground service from the boot receiver. Startup from the remote, recovery after a daemon exit, and unattended resume after reboot have separate acceptance criteria.

## Sources

- [Shroot upstream and libshroot](https://github.com/mekhontsev/shroot)
- [Shroot runtime bundle and embedding](https://github.com/mekhontsev/shroot/blob/develop/embedding.md#runtime-bundle)
- [Shroot kernel capability checks](https://github.com/mekhontsev/shroot/blob/develop/kernel-compatibility.md)
- [MagicDesk Linux Capsules](https://github.com/mekhontsev/magicdesk#linux-with-shroot)
- [MagicDesk runtime API levels and ABI](https://github.com/mekhontsev/magicdesk/blob/main/docs/runtime-api-levels.md)
- [Shizuku architecture](https://github.com/RikkaApps/Shizuku#how-does-shizuku-work)
- [Android application sandbox](https://source.android.com/docs/security/app-sandbox)
- [Android app-specific storage](https://developer.android.com/training/data-storage/app-specific)
- [Android executable storage behavior](https://developer.android.com/about/versions/10/behavior-changes-10#execute-permission)
- [Android foreground service restrictions](https://developer.android.com/develop/background-work/services/fgs/restrictions-bg-start)
- [CPython on Android](https://docs.python.org/3.14/using/android.html)
- [Android 15 foreground service changes](https://developer.android.com/about/versions/15/changes/foreground-service-types)

## Kirkwood app-identity test

A temporary package launched the Linux and Android Shroot 1.2.0 executables
under its normal Android app UID. The Linux executable exited with 159. The
Android executable returned zero for both `--version` and `--probe`. Separate
minimal AArch64 probes also exited with 159 when making `set_robust_list` or
`rseq` calls. This identifies calls restricted in that execution context but
does not establish which one the Linux executable attempted first.

The Android image worker is an AArch64 PIE with an ELF interpreter of
`/system/bin/linker64`. The app confirmed that this interpreter is absent and
a direct launch of the existing worker returned `ENOENT`. Importing a test
Alpine rootfs failed before a guest could start. The next candidate is an
Android-native image worker build that does not require the system linker.
Upstream uses dynamic Bionic to obtain Android's DNS resolver, so an offline
import test and registry networking are separate gates.

No production data was used by the temporary app. ADB installed and observed
the diagnostic APK. The probe itself opened no ADB connection, and wireless
debugging was left enabled for the running production installation. Home
Assistant and Matter responded after the temporary tests.

## Static image worker result

Building the Android worker against static Bionic removed the requirement for
`linker64`. In a temporary APK under its ordinary app UID, the Streamer
passed Shroot's host probe, imported the offline Alpine test rootfs, and ran
`/bin/true` in the guest with exit status zero. This demonstrates that Shroot
can run a minimal guest on this firmware without opening a Shizuku or ADB
session from the app.

The separate Home Assistant fixture imported the 813 MiB archive into its
private storage. The archive contained 182,075 entries and 2.28 GiB of file
payload. The five-minute trial timed out while importing. The longer trial
wrote approximately 2.3 GiB but also reached its configured import timeout
before Shroot reported success. Neither trial reached the isolated HTTP
listener. The next investigation is to instrument import phases and compare
a verified, prebuilt library image with the current tarball importer.

## Background import with phase instrumentation

A 25-minute test ran as a permission-protected foreground service without
opening a lab screen. The first pass validated the complete archive. The
second pass processed all entries and reported tree finalization and commit.
The worker still had no published instance or name when the import timed out.
Approximately 4 GiB remained free near the timeout. The evidence narrows the
blocker to final storage work after processing archive entries, before
the Home Assistant process is started. It does not isolate a particular
database operation or filesystem call within that final phase.

The next useful comparison is a verified prebuilt Shroot library or
instrumentation of the save, seal, snapshot and catalog steps, rather than a
new run with the same preparation path. The probe used loopback port 39127;
the production service ports were unchanged. Android removed the lab package
and the production Home Assistant and Matter endpoints continued responding.

## Prepared library from a separate Linux host

A temporary ARM64 Linux VM built a clean Shroot 1.2.0 library from the
verified Home Assistant rootfs. The archive was 871 MiB and was bundled
in a signed, isolated fixture. On the Streamer, the app unpacked it into
private storage with status zero and Shroot resolved the named environment.

The first guest command failed with `ESTALE` (Shroot job error -116) before
Python. The instance database contains a source identity and per-object inode
identities referring to the originating filesystem. Shroot validates the
stored device and inode of its backing sources in `mdi_sources_open`. An
archive restores the files at a different filesystem identity. Copying the
raw library is therefore not a supported way to seed this device. The
diagnostic did not alter or weaken Shroot's identity validation.

The upstream portable backup exporter was tried with output on both the
shared SSD mount and the Linux VM filesystem. It reported `EIO` on both,
so no portable restore artifact was available to test. The next viable
experiment is to isolate that exporter failure or optimize installation from
a supported image format on the target. Neither prepared-library attempt
opened the isolated HTTP port. The test APK was removed and the production
Home Assistant and Matter services were verified again.

## Portable export and UTF-8

The Linux Shroot 1.2.0 worker successfully exported a one-file ASCII
fixture, but it failed on the non-ASCII fixture with its default C locale.
The clean Home Assistant image includes non-ASCII paths. Initializing
the export worker to `C.UTF-8` made the non-ASCII fixture pass and produced
a complete 701 MiB portable snapshot of the clean Home Assistant library
on the ARM64 Linux VM. The lab adapter is local to the Linux exporter. It
does not change Android permissions or Shroot's stored identity checks.

The Streamer fixture verifies the snapshot hash before packaging, uses
Shroot's supported restore operation under the app UID, and performs guest
and Python checks before startup. The native runtime is not obtained
through a separately installed application.

The Streamer accepted the checksummed portable snapshot and processed both
archive passes, including all 182,075 entries, under the lab app UID. The
worker reported the final transaction step, but did not publish the named
instance before the 25-minute cutoff. Approximately 1.8 GiB remained free
near the end of the run. The test did not reach the guest, Python or HTTP
checks. The UTF-8 export issue is fixed in the lab workflow. The remaining
blocker is the target's SQLite and filesystem finalization path, which
requires finer instrumentation before another long attempt.

## Comparison with native ARM64 Linux

The checksummed portable snapshot restored successfully on the separate
Linux VM. It ran Python 3.14.10 and served the Home Assistant onboarding
page (HTTP 302) with the unauthenticated API returning HTTP 401. This
verifies the portable artifact and the test configuration independently
of the Streamer.

On the Streamer, the extended diagnostic run committed the archive tree's
SQLite transaction successfully in 35 seconds and then entered
`md_image_layers_finish`. That phase writes restored ownership, mode and
timestamps and performs a file-level synchronization before final
publication. The previous timeouts did not establish a corrupt image.

## Isolated Home Assistant on the physical Streamer

The portable restore finished on Kirkwood. Archive import, library lookup,
guest startup, and the Python check all returned zero. Home Assistant then
failed while enumerating interfaces through `ifaddr`, which returned a
permission error under the Android app UID. The lab now falls back to the
loopback interface only on that error. The test data and listener on
`127.0.0.1:39127` are dedicated to the lab.

Under the regular app UID, Home Assistant returned HTTP 302 at `/`,
HTTP 200 at `/onboarding.html`, HTTP 401 at `/api/`, and switched protocols
at `/api/websocket` (HTTP 101). After stopping the app, the listener
closed. On the second start, the onboarding and API endpoints again
returned HTTP 200 and 401. The production Core and Matter endpoints
remained healthy. ADB was used for package installation and observation.
The isolated runtime used neither Shizuku nor an ADB connection, and
wireless debugging stayed enabled for the production installation.

The successful device sequence comprised a fresh portable restore and an
in-place update of the lab APK to test the corrected startup. This
demonstrates local Core startup only. The lab uses a bounded run and does
not validate LAN discovery, Matter in the lab, or startup after a reboot.

On the physical Streamer, a D-pad center event on the lab's launcher button
started its foreground service. Home Assistant then returned HTTP 200 on
the onboarding page and HTTP 401 on the API. Hogar regained window focus
while the lab finished starting in the background.
After the test, removal of the lab package was verified. Hogar held window
focus and the existing Core and Matter endpoints returned 200 and 101.

## Continuous-start trial

The continuous-start build keeps Core running when launched from the lab's
TV activity and preserves an existing `configuration.yaml`. The bounded
ADB-triggered diagnostic remains available. The fresh APK was installed
as a separate package on the physical Streamer and the D-pad started its
foreground service. After about 12 minutes, Android `du -sk` reported
4,488,941 KiB for the in-progress library and 718,776 KiB for the staged
archive. These values exclude the installed APK and extracted native
libraries and are an interim measurement, not an installation minimum.

Both Home Runtime Gradle quality gates were exercised in the research
checkout. Debug lint and unit tests passed. Server lint and APK
verification passed when built with the prepared official-OCI server
assets. The 13 LAN policy tests and two Core checkpoint tests also
passed. These checks cover app and packaging regressions separately
from the isolated on-device runtime trial.

The fresh offline APK restored its library and reached onboarding (HTTP
200), with zero status from the import, lookup, guest, and Python checks.
The finalized library occupied 3,114,751 KiB. Core later logged a restart
and returned status 100. The first continuous build treated this as exit,
so the 330-second HTTP probe failed. The follow-up build relaunches Core
on that status in continuous mode and is being tested with the restored
library.

The restart was triggered by Home Assistant's five-minute HTTP
configuration rollback. The fixture now uses the same confirmation
pattern as Casa Server. It confirms the initial YAML migration only when
the pending listener matches the lab's loopback address and port and Core
reports successful startup. On Kirkwood, the updated lab APK served
onboarding beyond 330 seconds and its HTTP store contained the stable
loopback listener with no pending configuration. The update reused the
freshly restored library. Production Core and Matter remained healthy.

Stopping only the lab APK closed its endpoint. Relaunching with the D-pad
reused the restored library and returned HTTP 200 on the persisted port.
The lab activity also now opens the real Home Assistant welcome screen in
an embedded WebView restricted to the lab origin for navigation. The
welcome page was visually verified on Kirkwood. No account was created.
Hogar was returned to the foreground and production Core and Matter
again returned 200 and 101.

The isolated instance completed all onboarding steps with a disposable
account. An authenticated request to `/api/states` returned a list. After
onboarding, the existing Casa Server LAN configuration helper was run
under the lab app UID to temporarily bind its listener to the Streamer's
LAN address. A direct Mac request without an ADB forward reached the lab
API and returned HTTP 401. The temporary LAN binding was then removed and
the lab was stopped. Hogar regained focus and production Core and Matter
still responded. The LAN helper is not yet exposed from the lab controls.

The lab now includes a D-pad checkbox for LAN access on the next start.
It uses Android's active network address and reuses Casa Server's policy
helper, which gates LAN access on completed onboarding. On the physical
Streamer, enabling the checkbox allowed a direct Mac response (HTTP 401).
Disabling it restored the loopback-only listener (local HTTP 401 and no
direct LAN response). The lab was stopped at the end of the test. Hogar
held focus and production Core and Matter again responded.

The lab has an opt-in boot setting. Its receiver starts the foreground
runtime only after Android sends `BOOT_COMPLETED` and the private library
has already been restored. D-pad changes to the setting were verified
on Kirkwood and the setting was returned to off. The shell's targeted
test broadcast was rejected by the Streamer's Android build because
`BOOT_COMPLETED` is protected. A real device restart remains required to
verify delivery and startup. Production was left running.

Continuous mode also retries unexpected exits with backoff and a limit
of three consecutive failures. On Kirkwood, the test terminated only
the ARM64 guest process owned by the lab APK. Shroot reported exit 137,
the lab recorded its first retry, and authenticated-required Core API
access returned (HTTP 401) without a second D-pad launch. The production
Core and Matter endpoints returned 200 and 101. The lab was stopped
and Hogar remained in the foreground at the end of the test.

A physical reboot was attempted with the lab's boot and LAN options
enabled and the existing wireless-debugging setting left enabled. The
lab did not start. Android reported `BOOT_COMPLETED` system state and
marked the lab package stopped for the active user. Opening the lab
activity cleared that package flag. The previous trial had deliberately
force-stopped the package. Its stopped state was not measured again
before sending the first reboot command, so the cause of the persisted
flag is unconfirmed.

The existing installation also needed a manual resume. Its installed
Shizuku starter was run, Casa Server was reopened, and its normal Resume
action restored Core and Matter (200 and 101). The lab was stopped with
boot and LAN settings off, and Hogar held foreground focus.

Before the second physical reboot, the package state was explicitly
verified as unstopped after a 30-second delay. Both lab opt-ins were
enabled. After sending the reboot command, the physical ADB transport
and its TLS discovery record disappeared. The Mac did not receive an
HTTP response from the lab during the observed interval. Without the
physical connection, the boot receiver state and production recovery
could not be verified. The receiver now logs whether it was delivered,
whether it skipped startup, and whether Android rejected the request.

The second reboot ultimately succeeded for the lab. Its pre-reboot IP
probe timed out, so the Streamer was rediscovered through its Google Cast
mDNS advertisement. A direct Mac request to the authenticated lab API
then returned HTTP 401 on port 39127. No ADB transport was available and
no manual launch was performed after the second reboot. The production
API on 18127 was unreachable over the same LAN at that point. Recovery of
the existing production installation still requires reconnecting to the
device. Because the system debugging setting could not be read after
reboot, the evidence establishes boot without a Mac ADB session, not
that the device-level debugging toggle was off.

## Production migration preparation

A Casa Server recovery checkpoint was created, copied to private local
storage, and checksum-verified. Production resumed with Core 200 and
Matter 101. The checkpoint uses Core 2026.12.2, whereas the first lab
used 2026.12.0. The official ARM64 image pinned by the checkpoint
manifest was pulled and used to validate the restored configuration in
a local disposable container with networking disabled. The matching
portable Shroot archive was prepared and its transfer to the Streamer
was checksum-verified. It restores to a separate private library.

The verified Matter image was restored from a portable archive under
the lab UID and ran Node v24.22.3. Node's default interface enumeration
failed with EACCES on Android. A Node adapter fed interface data to the
guest and Matter negotiated an independent WebSocket at port 39581.
The test did not commission or actuate any physical device. The
integrated APK obtains the interface information through Android's
network APIs. A first on-device launch exposed an unavailable Android
Java file method. Replacing that method with byte-based I/O compiled,
and the revised integrated APK still needs a device run after the
Core image restore. No production cutover or destructive cleanup has
been performed.

The isolated 2026.12.2 restore reached its second archive pass and failed
with device ENOSPC before publishing its catalog. The older test library
was a disposable configuration with an already verified portable archive.
It and the failed partial library were removed to recover space for a
second restore. Production and the verified production checkpoint were
kept. The new APK also preserves the existing Core port for migration;
the existing clients can continue to use that address after cutover.
Legacy data removal remains gated on a successful cutover.

The 2026.12.2 restore succeeded after reclaiming the disposable old
lab library. Core answered HTTP 401 on the lab port. Matter's
application-launched guest initially terminated with SIGSYS. A temporary
signal probe identified AArch64 syscall 435 (`clone3`). A test using a
compatible GNU linker and libraries with the existing Node executable
then brought up both lab ports (Core 401, Matter WebSocket 101). Android's
global permissions and security settings were left in place during this
compatibility test.

The cutover takes a fresh Core checkpoint while the old service is
stopped. It also backs up the old Matter fabric before staging it for
the new process. No physical accessory is actuated by these checks.

The production cutover succeeded on the Streamer. The last stopped-state
Core checkpoint and a separate Matter fabric archive were validated
before activating the new app. Core resumed using the existing HTTP port
18127. The new Matter process responded on its private loopback port
39581. Hogar displayed the existing lock as locked after the switch,
using its existing Home Assistant connection. No lock command was sent.
The previous server and rollback copies are retained pending reboot and
release verification.

A physical reboot of the migrated installation succeeded. Android
delivered the boot event and started Casa Server. Home Assistant
answered HTTP 401 on 18127 and Matter negotiated the WebSocket on
39581 after the accessory initialization completed. Matter reported
the existing node online and available. Hogar was returned to the
foreground. Wireless debugging was re-enabled for observation after
the reboot. That transport was not used to start the new server.

Casa Server was updated in place to the non-debuggable, signed APK using
an Android signing lineage. The package replacement event resumed the
service. Core returned 401 on 18127 and Matter switched protocols on
39581. Hogar displayed the surviving lock without a command being sent.
After checking both recovery archives, the previous server APK, the
wireless lab APK, and the previous runtime directories were removed
from Kirkwood. Available storage increased by approximately 8.63 GiB.
The protected Mac backups were retained. Hogar and the Launcher were
signed and verified, and the Launcher was not made the TV's default
home activity as part of this migration.

## Installing a Casa Server update over ADB

Keep a current recovery copy of the Home Assistant configuration and
the Matter fabric. Verify both before replacing the server APK. Use the
same production signing key and a full streamed install:

```sh
adb install --no-incremental -r casa-server.apk
```

On the tested Streamer, an incremental installation reported success but
the package subsequently became unavailable. The next full installation
was registered as a fresh install and required restoring both recovery
archives. A successful install command alone is insufficient. Verify the
Home Assistant API, the Matter connection and the existing dashboard
after the update.

### Recovery design for future releases

Before an update, Casa Server should export a consistent snapshot of
the Home Assistant configuration, history database and Matter fabric
to a user-selected destination outside Android app-private storage.
Encrypt the snapshot with a recovery passphrase that remains usable
after reinstalling the app. Keep the two newest verified snapshots
and offer restore during setup. Verify the archive and its manifest
before marking it available for recovery.

Download and verify the replacement Core image while the current version
is running. Keep the previous runtime and its matching configuration
snapshot until the replacement passes its health checks, so a failed
database migration can be rolled back together with the runtime.

Use one app-private staging directory for downloads and temporary files.
Once the new release passes its checks, remove staging files and retain
only the active and previous Core releases. Keep the two encrypted
recovery snapshots together in the destination selected during setup.

### Verified update-only build

The update-only package includes the application and native helpers.
It reuses the installed Core and Matter libraries and their data, so it
requires an existing Casa Server installation. The tested package used
a full streamed replacement. Android retained the app data directory
and delivered the package-replaced broadcast. Core returned HTTP 401,
the existing Matter integration reached `loaded`, and the dashboard
displayed the existing Aqara lock as locked without commissioning or
sending a command to it.
