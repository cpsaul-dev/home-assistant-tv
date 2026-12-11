# Casa Server as a single Android package

## Objective

Install, run, recover and uninstall Casa Server from one Casa APK. Build native components from pinned source and ship them inside that package. No Shizuku, MagicDesk, Termux or other companion APK is part of the target design. Home Assistant Core remains upstream. A separate application identity, synthetic configuration and separate ports are required for every prototype. The daily installation remains outside the experiment.

## Findings

| Evidence | Implication |
| --- | --- |
| Shroot exposes an embeddable C API and documents execution under an Android application's identity. MagicDesk Linux Capsules demonstrate a self-contained APK with an app-private Linux environment without Shizuku. | Use the upstream architectural pattern and compile our own native component from source. The upstream example does not validate Kirkwood or Home Assistant. |
| Kirkwood exposes only 32-bit ARM application ABIs on the tested firmware. The kernel executed a minimal AArch64 process launched by a test APK. The production Shroot binary terminated with status 159 from that APK before printing its version. | Test the exact native component and both process identities before integrating it. A 32-bit Android process cannot load a 64-bit JNI library. The recorded exit code does not establish the failing system call. |
| Shizuku exposes an IPC interface to a process that already has ADB shell or root privileges. | Embedding its code could remove the auxiliary APK, but Android authorization and the elevated execution context would remain. This does not satisfy the preferred app-identity design. |
| Android links private data to the app identity and applies platform restrictions to native execution and background services. | Package executable code at build time. Store images, configuration, databases and diagnostics in private app storage. Test foreground-service lifetime and reboot separately on supported devices. |

## Proposed prototype

1. Confirm the Android application ABI, page size and kernel requirements. On a device advertising an ARM64 Android app ABI, build an independent test APK around the pinned upstream Shroot C API and a minimal Android native worker. Use a disposable package name and the normal Android app identity.
2. On Kirkwood, verify whether upstream offers a compatible packaging and execution path for its 32-bit Android userspace and 64-bit kernel. Keep the 64-bit runtime outside the 32-bit JNI process. If there is no supported entry point, record the firmware limitation and continue on an Android device with an ARM64 application ABI.
3. Validate a minimal ARM64 Linux guest before using Home Assistant. Check process start, stop, private storage persistence, DNS, a loopback listener and cleanup. Record native startup failures and diagnose them without changing platform security settings.
4. Import the verified upstream OCI image into the prototype's private directory. Bring up Home Assistant Core and Matter on test ports. Confirm authenticated read-only access, IPv6 and multicast discovery. Use a new test fabric and a disposable device for any commissioning tests.
5. Verify the TV-remote onboarding, automatic recovery after a controlled Core exit, manual resume after reboot, and automatic boot where Android permits the chosen service. Verify backups, reinstall, updates and Android uninstall cleanup. Production pairing and migration require a separate test.
6. Before distribution, check pinned artifacts and offer the corresponding source and notices for GPL-licensed components. Do not combine source or link libraries into a distributable APK before reviewing that distribution model.

## Sources

- [Shroot upstream and libshroot](https://github.com/mekhontsev/shroot)
- [MagicDesk Linux Capsules](https://github.com/mekhontsev/magicdesk#linux-with-shroot)
- [Shizuku architecture](https://github.com/RikkaApps/Shizuku#how-does-shizuku-work)
- [Android application sandbox](https://source.android.com/docs/security/app-sandbox)
- [Android app-specific storage](https://developer.android.com/training/data-storage/app-specific)
- [Android executable storage behavior](https://developer.android.com/about/versions/10/behavior-changes-10#execute-permission)
- [Android foreground service restrictions](https://developer.android.com/develop/background-work/services/fgs/restrictions-bg-start)
