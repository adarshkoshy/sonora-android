#!/usr/bin/env bash
set -euo pipefail

APK="${1:?Usage: verify_sonora_android_apk.sh path/to/app-debug.apk}"
[[ -s "$APK" ]] || { echo "APK missing or empty: $APK" >&2; exit 1; }
command -v unzip >/dev/null
command -v strings >/dev/null

TMP="$(mktemp -d)"
trap 'rm -rf "$TMP"' EXIT
unzip -q "$APK" 'classes*.dex' -d "$TMP"
DEX_FILES=("$TMP"/classes*.dex)
(("${#DEX_FILES[@]}" > 0)) || { echo "No DEX files found in APK" >&2; exit 1; }

for ABI in arm64-v8a armeabi-v7a x86_64; do
  unzip -Z1 "$APK" | grep -Fxq "lib/$ABI/libmornye_android_bridge.so" || {
    echo "Missing Mornye native bridge for ABI $ABI" >&2
    exit 1
  }
done

DEX_STRINGS="$(cat "${DEX_FILES[@]}" | strings)"
for CLASS in MornyeDownloadService MornyeDownloadCommands MornyeDownloadStateRepository MornyeProviderCatalogViewModel SonoraMornyeDownloadsScreen MornyeRuntimeOwner; do
  grep -Fq "$CLASS" <<<"$DEX_STRINGS" || {
    echo "Missing expected Mornye class/string in APK DEX: $CLASS" >&2
    exit 1
  }
done

MANIFEST_STRINGS="$(unzip -p "$APK" AndroidManifest.xml | strings)"
grep -Fq "MornyeDownloadService" <<<"$MANIFEST_STRINGS" || {
  echo "Mornye download service is not registered in the packaged manifest" >&2
  exit 1
}
grep -Fq "FOREGROUND_SERVICE_DATA_SYNC" <<<"$MANIFEST_STRINGS" || {
  echo "FOREGROUND_SERVICE_DATA_SYNC permission is missing from the packaged manifest" >&2
  exit 1
}

echo "APK verification passed: Mornye service, UI, runtime, manifest and all three native ABIs are packaged."
