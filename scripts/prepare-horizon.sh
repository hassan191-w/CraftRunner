#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")/.." && pwd)"
WORK_DIR="${RUNNER_TEMP:-${TMPDIR:-/tmp}}/craftrunner-horizon-android"
HORIZON_ANDROID_COMMIT="f7cb2f62f991c0b81efed533f5506257613e9cee"

rm -rf "$WORK_DIR"
git clone --filter=blob:none https://github.com/micr0softstore/horizon-android.git "$WORK_DIR"
git -C "$WORK_DIR" checkout --detach "$HORIZON_ANDROID_COMMIT"

export ANDROID_HOME="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"
export ANDROID_NDK_HOME="${ANDROID_NDK_HOME:-$ANDROID_HOME/ndk/27.2.12479018}"
export HORIZON_ABIS="arm64-v8a"
export CARGO_BUILD_JOBS="${CARGO_BUILD_JOBS:-2}"

bash "$WORK_DIR/scripts/build-native.sh"

SOURCE_LIB="$WORK_DIR/app/src/main/jniLibs/arm64-v8a/libmain.so"
DEST_DIR="$ROOT_DIR/ZalithLauncher/src/main/jniLibs/arm64-v8a"
test -s "$SOURCE_LIB" || { echo "Horizon arm64 native library was not produced." >&2; exit 1; }
mkdir -p "$DEST_DIR"
install -m 0644 "$SOURCE_LIB" "$DEST_DIR/libmain.so"
echo "Horizon arm64 runtime copied into CraftRunner."
