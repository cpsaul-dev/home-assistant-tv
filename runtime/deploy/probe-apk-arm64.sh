#!/usr/bin/env bash
# Run only against the existing debug APK on an explicitly selected test device.
set -euo pipefail

target="${1:?Usage: probe-apk-arm64.sh ADB_TARGET}"
sdk="${ANDROID_SDK_ROOT:-${ANDROID_HOME:-$HOME/Library/Android/sdk}}"
compiler=( "$sdk"/ndk/29.0.14206865/toolchains/llvm/prebuilt/*/bin/aarch64-linux-android26-clang )
[[ -x "${compiler[0]}" ]] || { echo "Android NDK compiler unavailable" >&2; exit 1; }
fixture=$(mktemp -d)
remote=""
cleanup() {
    adb -s "$target" shell run-as org.homeruntime.tv rm -f files/arm64-preflight >/dev/null 2>&1 || true
    if [[ -n "$remote" ]]; then
        adb -s "$target" shell rm -f "$remote" >/dev/null 2>&1 || true
    fi
    rm -rf "$fixture"
}
trap cleanup EXIT

cat > "$fixture/arm64.S" <<'ASM'
.text
.global _start
_start:
    mov x0, #42
    mov x8, #93
    svc #0
ASM
"${compiler[0]}" -nostdlib -static -Wl,-e,_start "$fixture/arm64.S" -o "$fixture/arm64"
remote=$(adb -s "$target" shell mktemp /data/local/tmp/homeruntime-arm64.XXXXXX | tr -d '\r')
[[ "$remote" =~ ^/data/local/tmp/homeruntime-arm64\.[a-zA-Z0-9]+$ ]]
adb -s "$target" push "$fixture/arm64" "$remote" >/dev/null
adb -s "$target" shell "chmod 500 '$remote'; '$remote'; status=\$?; echo ARM64_SHELL_EXIT=\$status; test \$status -eq 42"
adb -s "$target" shell -T 'run-as org.homeruntime.tv sh -c "mkdir -p files && cat > files/arm64-preflight && chmod 500 files/arm64-preflight"' < "$fixture/arm64"
result=$(adb -s "$target" shell am broadcast -n org.homeruntime.tv/.DebugProbeReceiver -a org.homeruntime.tv.ARM64_PREFLIGHT)
printf '%s\n' "$result"
case "$result" in
    *ARM64_PREFLIGHT_EXIT=42*) exit 0 ;;
    *ARM64_PREFLIGHT_EXEC_FAILED:*|*ARM64_PREFLIGHT_TIMEOUT*|*ARM64_PREFLIGHT_INTERRUPTED*) exit 2 ;;
    *) exit 1 ;;
esac
