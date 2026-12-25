#!/usr/bin/env bash
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
NDK="${ANDROID_NDK_HOME:-}"
if [[ -z "$NDK" || ! -d "$NDK/toolchains/llvm/prebuilt" ]]; then
  echo "ANDROID_NDK_HOME must point to an installed Android NDK." >&2
  exit 1
fi

HOST_TAG="$(uname -s | tr '[:upper:]' '[:lower:]')-x86_64"
if [[ "$HOST_TAG" == "darwin-x86_64" ]]; then HOST_TAG="darwin-x86_64"; fi
TOOLCHAIN="$NDK/toolchains/llvm/prebuilt/$HOST_TAG"
if [[ ! -d "$TOOLCHAIN" ]]; then
  echo "Android NDK toolchain not found: $TOOLCHAIN" >&2
  exit 1
fi

SYSROOT="$TOOLCHAIN/sysroot"
cd "$ROOT"
cargo generate-lockfile

OUT="$ROOT/android/app/build/generated/mornye"
mkdir -p "$OUT/kotlin" "$OUT/jniLibs/arm64-v8a" "$OUT/jniLibs/armeabi-v7a" "$OUT/jniLibs/x86_64"

export BINDGEN_EXTRA_CLANG_ARGS="--sysroot=$SYSROOT"
export CC_aarch64_linux_android="$TOOLCHAIN/bin/aarch64-linux-android26-clang"
export AR_aarch64_linux_android="$TOOLCHAIN/bin/llvm-ar"
export CARGO_TARGET_AARCH64_LINUX_ANDROID_LINKER="$CC_aarch64_linux_android"
export BINDGEN_EXTRA_CLANG_ARGS_aarch64_linux_android="--target=aarch64-linux-android26 --sysroot=$SYSROOT -I$SYSROOT/usr/include/aarch64-linux-android"

export CC_armv7_linux_androideabi="$TOOLCHAIN/bin/armv7a-linux-androideabi26-clang"
export AR_armv7_linux_androideabi="$TOOLCHAIN/bin/llvm-ar"
export CARGO_TARGET_ARMV7_LINUX_ANDROIDEABI_LINKER="$CC_armv7_linux_androideabi"
export BINDGEN_EXTRA_CLANG_ARGS_armv7_linux_androideabi="--target=armv7a-linux-androideabi26 --sysroot=$SYSROOT -I$SYSROOT/usr/include/arm-linux-androideabi"

export CC_x86_64_linux_android="$TOOLCHAIN/bin/x86_64-linux-android26-clang"
export AR_x86_64_linux_android="$TOOLCHAIN/bin/llvm-ar"
export CARGO_TARGET_X86_64_LINUX_ANDROID_LINKER="$CC_x86_64_linux_android"
export BINDGEN_EXTRA_CLANG_ARGS_x86_64_linux_android="--target=x86_64-linux-android26 --sysroot=$SYSROOT -I$SYSROOT/usr/include/x86_64-linux-android"

rustup target add aarch64-linux-android armv7-linux-androideabi x86_64-linux-android
cargo build --locked --release --package mornye-android-bridge --target aarch64-linux-android
cargo build --locked --release --package mornye-android-bridge --target armv7-linux-androideabi
cargo build --locked --release --package mornye-android-bridge --target x86_64-linux-android

cp "$ROOT/target/aarch64-linux-android/release/libmornye_android_bridge.so" "$OUT/jniLibs/arm64-v8a/"
cp "$ROOT/target/armv7-linux-androideabi/release/libmornye_android_bridge.so" "$OUT/jniLibs/armeabi-v7a/"
cp "$ROOT/target/x86_64-linux-android/release/libmornye_android_bridge.so" "$OUT/jniLibs/x86_64/"

cargo install uniffi --version 0.33.0 --locked --features cli --bin uniffi-bindgen
uniffi-bindgen generate \
  --library "$ROOT/target/aarch64-linux-android/release/libmornye_android_bridge.a" \
  --language kotlin \
  --out-dir "$OUT/kotlin"

echo "Mornye Android bridge staged under $OUT."
