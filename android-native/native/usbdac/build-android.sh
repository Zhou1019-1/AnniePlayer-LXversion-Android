#!/usr/bin/env bash
set -euo pipefail

here="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
cd "$here"

if ! command -v cargo >/dev/null 2>&1; then
    echo "cargo not found: libusbdac.so is not committed, so Rust must be installed to build the app." >&2
    exit 1
fi

if [ -z "${ANDROID_NDK_HOME:-}" ]; then
    echo "ANDROID_NDK_HOME is not set." >&2
    exit 1
fi

cargo ndk -t arm64-v8a build --release -p usbdac-jni

artifact="target/aarch64-linux-android/release/libusbdac.so"
out="../../app/src/main/jniLibs/arm64-v8a/libusbdac.so"

if [ ! -f "$artifact" ]; then
    echo "artifact missing: $artifact" >&2
    exit 1
fi

cp -f "$artifact" "$out"
echo "libusbdac.so -> $out"
