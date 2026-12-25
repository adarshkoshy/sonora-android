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

# AndroidManifest.xml is binary XML in an APK. Decode it with aapt instead
# of searching its raw bytes (which can produce false negatives).
AAPT="$(command -v aapt || true)"
if [[ -z "$AAPT" && -n "${ANDROID_HOME:-}" ]]; then
  AAPT="$(find "$ANDROID_HOME/build-tools" -maxdepth 2 -type f -name aapt -print 2>/dev/null | sort -V | tail -n 1)"
fi
[[ -x "${AAPT:-}" ]] || { echo "aapt not found; cannot inspect packaged manifest" >&2; exit 1; }
MANIFEST_XML="$("$AAPT" dump xmltree "$APK" AndroidManifest.xml)"
grep -Fq "org.sonora.android.mornye.MornyeDownloadService" <<<"$MANIFEST_XML" || {
  echo "Mornye download service is not registered in the packaged manifest" >&2
  exit 1
}
grep -Fq "android.permission.FOREGROUND_SERVICE_DATA_SYNC" <<<"$MANIFEST_XML" || {
  echo "FOREGROUND_SERVICE_DATA_SYNC permission is missing from the packaged manifest" >&2
  exit 1
}
MORNYE_SERVICE_BLOCK="$(grep -B 8 -A 8 -F 'MornyeDownloadService' <<<"$MANIFEST_XML")"
grep -Eq 'foregroundServiceType.*(0x00000001|dataSync)' <<<"$MORNYE_SERVICE_BLOCK" || {
  echo "Mornye download service is not declared with foregroundServiceType=dataSync" >&2
  exit 1
}

echo "APK verification passed: Mornye service, UI, runtime, manifest and all three native ABIs are packaged."
