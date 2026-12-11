# Casa Shroot Lab

This independent diagnostic APK packages the upstream Android ARM64 Shroot CLI and its five executable helpers. Android installs the executables as native APK content. The app runs them under its own Android identity, with Shroot storage under its private files directory. It declares no Android permissions and accepts no external commands. The app contains no companion APK and does not connect to a Home Assistant server.

## Build and check

Use the Android SDK 36, a JDK supported by AGP 9.1.1, and the official Shroot 1.2.0 Android ARM64 archive. The staging script pins the release archive's SHA-256 and copies its license notices. For a build from source, use the matching upstream tag and verify the resulting bundle with upstream's audit tooling before adding a new supported artifact digest.

```sh
python3 prepare.py /path/to/shroot-1.2.0-android-aarch64.tar.gz
../gradlew lintDebug assembleDebug
```

Open the app on a separate Android 14+ test device advertising `arm64-v8a` and choose **Check Shroot runtime** with the remote. The report shows the app UID and the exit statuses of `--version` and `--probe`. The latter runs upstream's native host checks. This build does not target the Streamer's 32-bit Android app ABI. A successful host probe is a prerequisite for testing a minimal guest, then Home Assistant and Matter.

[Shroot 1.2.0](https://github.com/mekhontsev/shroot/releases/tag/v1.2.0) · [Research notes](../../docs/single-apk-runtime-research.md)
