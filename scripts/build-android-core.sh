#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "$0")/.." && pwd)"
SDK_DIR="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-$HOME/Android/Sdk}}"
NDK_DIR="$(ls -d "$SDK_DIR"/ndk/* | sort -V | tail -n 1)"
LINKER="$NDK_DIR/toolchains/llvm/prebuilt/linux-x86_64/bin/aarch64-linux-android26-clang"

echo "Building libauralis_visualizer_core.so (arm64-v8a) using $NDK_DIR"
CARGO_TARGET_AARCH64_LINUX_ANDROID_LINKER="$LINKER" \
  cargo build \
  --manifest-path "$ROOT_DIR/visualizer-core/Cargo.toml" \
  --lib --no-default-features --release \
  --target aarch64-linux-android

OUT_DIR="$ROOT_DIR/androidApp/src/main/jniLibs/arm64-v8a"
mkdir -p "$OUT_DIR"
cp "$ROOT_DIR/visualizer-core/target/aarch64-linux-android/release/libauralis_visualizer_core.so" "$OUT_DIR/"
ls -lh "$OUT_DIR/libauralis_visualizer_core.so"
