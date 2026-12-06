#!/usr/bin/env bash
set -euo pipefail

sdk="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"
if [[ -z "$sdk" ]]; then
    echo "Set ANDROID_HOME to an SDK with Android 35 and Build Tools 35.0.0." >&2
    exit 1
fi
tools="$sdk/build-tools/35.0.0"
output="${1:-dist}"
tag="${2:-}"
if [[ -n "$tag" && ! "$tag" =~ ^v[0-9]+\.[0-9]+(\.[0-9]+)?$ ]]; then
    echo "Use a version tag such as v1.2 or v1.2.0." >&2
    exit 1
fi

keystore="${MOVE_ALARM_KEYSTORE_BASE64:-}"
if [[ -n "$keystore${MOVE_ALARM_KEYSTORE_PASSWORD:-}${MOVE_ALARM_KEY_ALIAS:-}${MOVE_ALARM_KEY_PASSWORD:-}" ]]; then
    : "${MOVE_ALARM_KEYSTORE_BASE64:?Set all four release signing values}"
    : "${MOVE_ALARM_KEYSTORE_PASSWORD:?Set all four release signing values}"
    : "${MOVE_ALARM_KEY_ALIAS:?Set all four release signing values}"
    : "${MOVE_ALARM_KEY_PASSWORD:?Set all four release signing values}"
    signing=release
    variant=Release
    split_options=(-PreleaseAbiApks)
else
    signing=debug
    variant=Debug
    split_options=()
fi

./gradlew --no-daemon :app:lintDebug ":app:assemble$variant" "${split_options[@]}"
if [[ "$signing" == release ]]; then
    source_apk=app/build/outputs/apk/release/app-universal-release-unsigned.apk
    source_arm64=app/build/outputs/apk/release/app-arm64-v8a-release-unsigned.apk
else
    source_apk=app/build/outputs/apk/debug/app-debug.apk
fi

metadata=$("$tools/aapt" dump badging "$source_apk")
version=$(sed -n "s/^package:.* versionName='\([^']*\)'.*/\1/p" <<< "$metadata")
if [[ ! "$version" =~ ^[0-9]+\.[0-9]+(\.[0-9]+)?$ ]]; then
    echo "Expected a numeric versionName in the APK, found '$version'." >&2
    exit 1
fi
if [[ -n "$tag" && "$tag" != "v$version" ]]; then
    echo "Tag $tag does not match Android versionName $version." >&2
    exit 1
fi

mkdir -p "$output"
name="Move-Alarm-v$version"
if [[ "$signing" == debug ]]; then
    name="$name-debug"
fi
apk="$output/$name.apk"
arm64=""
if [[ "$signing" == release ]]; then
    temporary=$(mktemp -d)
    trap 'rm -rf -- "$temporary"' EXIT
    (umask 077; printf '%s' "$keystore" | base64 --decode > "$temporary/signing.jks")
    sign() {
        "$tools/zipalign" -P 16 -f 4 "$1" "$temporary/aligned.apk"
        "$tools/apksigner" sign --ks "$temporary/signing.jks" --ks-key-alias "$MOVE_ALARM_KEY_ALIAS" \
            --ks-pass env:MOVE_ALARM_KEYSTORE_PASSWORD --key-pass env:MOVE_ALARM_KEY_PASSWORD \
            --out "$2" "$temporary/aligned.apk"
    }
    arm64="$output/$name-arm64-v8a.apk"
    sign "$source_apk" "$apk"
    sign "$source_arm64" "$arm64"
else
    cp "$source_apk" "$apk"
fi
certificates=$("$tools/apksigner" verify --print-certs "$apk")
signer=$(sed -n 's/^Signer #1 certificate SHA-256 digest: //p' <<< "$certificates")
if [[ ! "$signer" =~ ^[0-9a-f]{64}$ ]]; then
    echo "Unable to read the APK signing certificate." >&2
    exit 1
fi
"$tools/zipalign" -c -P 16 4 "$apk"

checksum() {
    (cd "$output"; sha256sum "${1##*/}" > "${1##*/}.sha256")
}

checksum "$apk"
arm64_checksum=""
if [[ -n "$arm64" ]]; then
    arm_metadata=$("$tools/aapt" dump badging "$arm64")
    if ! grep -Fxq "native-code: 'arm64-v8a'" <<< "$arm_metadata" \
            || ! grep -Fq "versionName='$version'" <<< "$arm_metadata"; then
        echo "Unexpected processor or version in the arm64 APK." >&2
        exit 1
    fi
    arm_certificates=$("$tools/apksigner" verify --print-certs "$arm64")
    if ! grep -Fxq "Signer #1 certificate SHA-256 digest: $signer" <<< "$arm_certificates"; then
        echo "The arm64 APK uses a different signing certificate." >&2
        exit 1
    fi
    "$tools/zipalign" -c -P 16 4 "$arm64"
    checksum "$arm64"
    arm64_checksum="$arm64.sha256"
fi
if [[ -n "${GITHUB_OUTPUT:-}" ]]; then
    printf 'apk=%s\nchecksum=%s\nname=%s\nsigning=%s\nsigner=%s\narm64=%s\narm64_checksum=%s\n' \
        "$apk" "$apk.sha256" "$name" "$signing" "$signer" "$arm64" "$arm64_checksum" >> "$GITHUB_OUTPUT"
fi
printf 'Built and verified %s\n' "$apk"
if [[ -n "$arm64" ]]; then printf 'Built and verified %s\n' "$arm64"; fi
