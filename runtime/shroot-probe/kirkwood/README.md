# Kirkwood compatibility fixture

This fixture uses a separate package, `org.casa.runtimecore`, and starts a
new Home Assistant instance on loopback port 39127 with empty configuration.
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
foreground service without bringing an activity to the foreground. The
instrumented worker reports the archive pass and entry count in the lab
log without printing any filenames for successful entries.

After staging the original archive with the parent project's `prepare.py`:

```sh
bash build-fixture.sh ../build/runtime/jniLibs/arm64-v8a \
  /path/to/ndk-build/libshroot_guest_image.so /path/to/test-rootfs.tar.gz /tmp/casa-core-lab.apk
```

The rootfs archive used for the initial experiment had SHA-256
`6759935626e9d14a54f12099a520faf4b82252b29dc369d99d9576f0e4c46f6e`.
