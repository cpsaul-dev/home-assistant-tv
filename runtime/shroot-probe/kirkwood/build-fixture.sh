#!/usr/bin/env bash
# Build the isolated diagnostic APK. This script never uses ADB.
set -euo pipefail

asset=core.tar.gz
case "${1:-}" in
    --prepared-library) asset=prepared-library.tar.gz; shift ;;
    --portable-backup) asset=portable-backup.tar.zst; shift ;;
    --reuse-restored) asset=; shift ;;
esac
if [[ -z "$asset" ]]; then expected=3; else expected=4; fi
if [[ $# != "$expected" ]]; then
    echo "Usage: $0 [--prepared-library|--portable-backup] STAGED_ARM64_NATIVE_DIR STATIC_IMAGE_WORKER ARCHIVE OUTPUT_APK" >&2
    echo "       $0 --reuse-restored STAGED_ARM64_NATIVE_DIR STATIC_IMAGE_WORKER OUTPUT_APK" >&2
    exit 2
fi
project=$(cd "$(dirname "$0")" && pwd)
native=$(cd "$1" && pwd)
worker=$(cd "$(dirname "$2")" && pwd)/$(basename "$2")
if [[ -n "$asset" ]]; then
    rootfs=$(cd "$(dirname "$3")" && pwd)/$(basename "$3")
    shift
fi
output=$(cd "$(dirname "$3")" && pwd)/$(basename "$3")
matter=${CASA_MATTER_BACKUP:-}
if [[ -n "$matter" ]]; then
    matter=$(cd "$(dirname "$matter")" && pwd)/$(basename "$matter")
fi
cloudflared=${CASA_CLOUDFLARED:-}
if [[ -n "$cloudflared" ]]; then
    cloudflared=$(cd "$(dirname "$cloudflared")" && pwd)/$(basename "$cloudflared")
fi
matter_compat=${CASA_MATTER_COMPAT_DIR:-}
if [[ -n "$matter_compat" ]]; then
    matter_compat=$(cd "$matter_compat" && pwd)
fi
dreame_compat=${CASA_DREAME_COMPAT_ARCHIVE:-}
if [[ -n "$dreame_compat" ]]; then
    dreame_compat=$(cd "$(dirname "$dreame_compat")" && pwd)/$(basename "$dreame_compat")
fi
if [[ -n "${HOMERUNTIME_RELEASE_KEYSTORE:-}" ]]; then
    HOMERUNTIME_RELEASE_KEYSTORE=$(cd "$(dirname "$HOMERUNTIME_RELEASE_KEYSTORE")" && pwd)/$(basename "$HOMERUNTIME_RELEASE_KEYSTORE")
    if [[ -n "${HOMERUNTIME_RELEASE_LINEAGE:-}" ]]; then
        HOMERUNTIME_RELEASE_LINEAGE=$(cd "$(dirname "$HOMERUNTIME_RELEASE_LINEAGE")" && pwd)/$(basename "$HOMERUNTIME_RELEASE_LINEAGE")
    fi
fi
sdk="${ANDROID_SDK_ROOT:-${ANDROID_HOME:-$HOME/Library/Android/sdk}}"
tools="$sdk/build-tools/36.0.0"
platform="$sdk/platforms/android-36/android.jar"
scratch=$(mktemp -d "$(dirname "$output")/.casa-apk-build.XXXXXX")
trap 'rm -rf "$scratch"' EXIT
cd "$scratch"
mkdir -p classes assets lib/armeabi-v7a res/xml
cp -R "$project/res/." res/
cp "$project/lab_network.xml" res/xml/

for part in cli guest_bootstrap guest_image guest_run guest_service guest_supervisor; do
    cp "$native/libshroot_$part.so" lib/armeabi-v7a/
done
cp "$worker" lib/armeabi-v7a/libshroot_guest_image.so
cp "$project/loopback-homeassistant.py" "$project/casa_reports.py" "$project/../../app/src/server/assets/lan-access.py" assets/
mkdir assets/casa_ble
cp "$project/ble-component/"*.py "$project/ble-component/manifest.json" assets/casa_ble/
files=(assets/casa_ble/* classes.dex lib/armeabi-v7a/*.so assets/loopback-homeassistant.py assets/casa_reports.py assets/lan-access.py)
if [[ -n "$asset" ]]; then
    ln "$rootfs" "assets/$asset" 2>/dev/null || cp "$rootfs" "assets/$asset"
    files+=("assets/$asset")
fi

if [[ "${CASA_RING_AUDIO:-0}" == 1 ]]; then
    mkdir assets/ring_intercom_camera
    cp "$project/ring_intercom_camera/"{*.py,manifest.json,LICENSE} assets/ring_intercom_camera/
    files+=(assets/ring_intercom_camera/*)
fi
cp -R "$project/alarmo" assets/alarmo
rm -f assets/alarmo/README.casa.md
while IFS= read -r -d '' file; do files+=("$file"); done < <(find assets/alarmo -type f -print0 | sort -z)
cp "$project/matter-android-network.cjs" "$project/matter-reports.cjs" assets/
files+=(assets/matter-android-network.cjs assets/matter-reports.cjs)
sh "$project/fetch-ntfy.sh" "${CASA_NTFY_CACHE:-$scratch/cache}"
cp "${CASA_NTFY_CACHE:-$scratch/cache}"/ntfy{,-LICENSE} "$project/ntfy.yml" assets/
mkdir assets/casa_ntfy
cp "$project/casa_ntfy/"{*.py,manifest.json,services.yaml} assets/casa_ntfy/
files+=(assets/ntfy assets/ntfy-LICENSE assets/ntfy.yml assets/casa_ntfy/*)
if [[ -n "$matter" ]]; then
    ln "$matter" assets/matter-backup.tar.zst 2>/dev/null || cp "$matter" assets/matter-backup.tar.zst
    files+=(assets/matter-backup.tar.zst)
fi
if [[ -n "$matter_compat" ]]; then
    mkdir assets/matter-compat
    for library in ld-linux-aarch64.so.1 libc.so.6 libm.so.6 libpthread.so.0                    libdl.so.2 librt.so.1 libgcc_s.so.1 libstdc++.so.6; do
        cp "$matter_compat/$library" assets/matter-compat/
    done
    files+=(assets/matter-compat/*)
fi

if [[ -n "$cloudflared" ]]; then
    cp "$cloudflared" assets/cloudflared
    files+=(assets/cloudflared)
fi

if [[ -n "$dreame_compat" ]]; then
    cp "$dreame_compat" assets/dreame-runtime-v2.tar.gz
    files+=(assets/dreame-runtime-v2.tar.gz)
fi

"$tools/aapt2" compile --dir res -o resources.zip
"$tools/aapt2" link -I "$platform" --manifest "$project/AndroidManifest.xml" --java generated -o resources.apk resources.zip
if [[ -n "${CASA_SENTRY_DSN:-}" ]]; then
    printf '%s' "$CASA_SENTRY_DSN" >assets/casa-sentry.dsn
    files+=(assets/casa-sentry.dsn)
fi
# The Streamer's Android runtime lacks some Java 11 methods that the SDK lists (Files.readString crashed 0.2.26).
# Refuse them here, because javac and d8 accept them.
if grep -nE 'Files\.(readString|writeString)\(|\.readNBytes\(|\.transferTo\(|\.repeat\(' "$project"/*.java >&2; then
    echo "Use readAllBytes/plain loops instead of the Java 11 methods above: they are missing on the Streamer." >&2
    exit 7
fi
javac --release 11 -cp "$platform" -d classes "$project"/../../app/src/main/java/org/casa/diagnostics/TechnicalReports.java "$project"/*.java generated/org/casa/runtimecore/R.java
"$tools/d8" --min-api 34 --lib "$platform" --output . classes/org/casa/runtimecore/*.class classes/org/casa/diagnostics/*.class
manifest="$project/AndroidManifest.xml"
if [[ -n "${HOMERUNTIME_RELEASE_KEYSTORE:-}" ]]; then
    : "${HOMERUNTIME_RELEASE_STORE_PASSWORD:?Missing release keystore password}"
    : "${HOMERUNTIME_RELEASE_KEY_ALIAS:?Missing release key alias}"
    : "${HOMERUNTIME_RELEASE_KEY_PASSWORD:?Missing release key password}"
    manifest="$scratch/AndroidManifest.xml"
    sed 's/android:debuggable="true"/android:debuggable="false"/' "$project/AndroidManifest.xml" > "$manifest"
    signing=(--ks "$HOMERUNTIME_RELEASE_KEYSTORE"
             --ks-key-alias "$HOMERUNTIME_RELEASE_KEY_ALIAS"
             --ks-pass env:HOMERUNTIME_RELEASE_STORE_PASSWORD
             --key-pass env:HOMERUNTIME_RELEASE_KEY_PASSWORD)
    if [[ -n "${HOMERUNTIME_RELEASE_LINEAGE:-}" ]]; then
        # This fixture requires API 34, where APK Signature Scheme v3 is available.
        signing+=(--lineage "$HOMERUNTIME_RELEASE_LINEAGE"
                  --min-sdk-version 34 --rotation-min-sdk-version 33
                  --v1-signing-enabled false --v2-signing-enabled false)
    fi
else
    # A debug-signed Casa Server cannot update a real installation, and it is debuggable:
    # never produce one under a release file name by accident.
    case "$(basename "$output")" in
        casa-server.apk|casa-server-update.apk)
            if [[ "${CASA_ALLOW_DEBUG_KEY:-0}" != 1 ]]; then
                echo "Refusing to sign $(basename "$output") with the debug key: set HOMERUNTIME_RELEASE_* (or CASA_ALLOW_DEBUG_KEY=1 for a test build)." >&2
                exit 3
            fi ;;
    esac
    signing=(--ks "$HOME/.android/debug.keystore" --ks-pass pass:android)
fi

"$tools/aapt2" link -I "$platform" --manifest "$manifest" -o unsigned.apk resources.zip
zip -q -0 unsigned.apk "${files[@]}"
"$tools/zipalign" -f 4 unsigned.apk aligned.apk
rm unsigned.apk
"$tools/apksigner" sign "${signing[@]}" --out "$output" aligned.apk
"$tools/apksigner" verify "$output"

if [[ -n "${HOMERUNTIME_RELEASE_KEYSTORE:-}" ]]; then
    # Release checks: not debuggable, and signed with the production certificate when it is pinned.
    if "$tools/aapt2" dump badging "$output" | grep -q "application-debuggable"; then
        echo "Release APK is debuggable" >&2
        rm -f "$output" "$output.idsig"
        exit 4
    fi
    certificate=$("$tools/apksigner" verify --print-certs "$output" \
        | sed -n 's/^Signer #1 certificate SHA-256 digest: //p' | head -n 1)
    echo "Signing certificate SHA-256: $certificate"
    if [[ -n "${CASA_RELEASE_CERT_SHA256:-}" ]] \
            && [[ "$(tr 'A-F' 'a-f' <<<"${CASA_RELEASE_CERT_SHA256//:/}")" != "$certificate" ]]; then
        echo "APK is not signed with the expected release certificate" >&2
        rm -f "$output" "$output.idsig"
        exit 5
    fi
fi

if [[ -n "${CASA_PREVIOUS_APK:-}" ]]; then
    # An update must keep every runtime piece of the previous release (tunnel, Matter libraries, Dreame...).
    # The first-install images may be left out of an update built with --reuse-restored.
    missing=$(comm -23 \
        <(unzip -Z1 "$CASA_PREVIOUS_APK" | grep '^assets/' | grep -vE '^assets/(core\.tar\.gz|prepared-library\.tar\.gz|portable-backup\.tar\.zst|matter-backup\.tar\.zst)$' | sort) \
        <(unzip -Z1 "$output" | grep '^assets/' | sort))
    if [[ -n "$missing" ]]; then
        echo "These files of the previous release are missing from the new APK:" >&2
        echo "$missing" >&2
        rm -f "$output" "$output.idsig"
        exit 6
    fi
fi

# Record what went into this APK, so the next release can be compared with it.
(cd "$scratch" && shasum -a 256 "${files[@]}") > "$output.inputs.sha256"
