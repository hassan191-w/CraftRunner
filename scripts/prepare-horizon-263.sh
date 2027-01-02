#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")/.." && pwd)"
WORK_DIR="${RUNNER_TEMP:-${TMPDIR:-/tmp}}/craftrunner-horizon-26.3"
HORIZON_COMMIT="a7e7101547ba5aa778ce791e3ac004584bc7759e"

rm -rf "$WORK_DIR"
git clone --filter=blob:none --no-checkout https://github.com/MocLG/horizon-android.git "$WORK_DIR"
git -C "$WORK_DIR" fetch --depth 1 origin "$HORIZON_COMMIT"
git -C "$WORK_DIR" checkout --detach "$HORIZON_COMMIT"

export CARGO_TARGET_DIR="${RUNNER_TEMP:-/tmp}/horizon263-cargo-target"
export HORIZON_DOWNLOAD_CACHE="${RUNNER_TEMP:-/tmp}/horizon263-download-cache"
mkdir -p "$HORIZON_DOWNLOAD_CACHE"
export HORIZON_ANDROID_PROFILE="${HORIZON_ANDROID_PROFILE:-android}"
export HORIZON_ANDROID_JOBS="${HORIZON_ANDROID_JOBS:-2}"
export HORIZON_MSA_CLIENT_ID=""

# Give the 26.3 engine its own files, cache, saves and embedded preparer bundle.
python3 - "$WORK_DIR/crates/horizon-client/src/android/install.rs" "$WORK_DIR/android/build.sh" "$WORK_DIR/android/tools/env.sh" "$WORK_DIR/crates/horizon-guest-stack/src/lib.rs" "$WORK_DIR/crates/horizon-mod-package/src/runtime_leases/cleanup.rs" <<'PY'
from pathlib import Path
import sys

install = Path(sys.argv[1])
s = install.read_text()
replacements = {
    'data: internal.join("launcher"),': 'data: internal.join("launcher-26.3"),',
    'root: internal.join("horizon"),': 'root: internal.join("horizon-26.3"),',
    'home: internal.join("game"),': 'home: internal.join("game-26.3"),',
    'unpack(app, "horizon.zip", &paths.root, log)?;': 'unpack(app, "horizon-26.3.zip", &paths.root, log)?;',
}
for old, new in replacements.items():
    if old not in s:
        raise SystemExit(f"Missing expected 26.3 Horizon source pattern: {old}")
    s = s.replace(old, new)
install.write_text(s)

build = Path(sys.argv[2])
s = build.read_text()
s = s.replace('cache="$build/cache"', 'cache="${HORIZON_DOWNLOAD_CACHE:-$build/cache}"')
s = s.replace(
    '"$repo/target/aarch64-linux-android/$profile/examples/libhorizon.so"',
    '"$CARGO_TARGET_DIR/aarch64-linux-android/$profile/examples/libhorizon.so"'
)
s = s.replace(
    '"$here/java-launcher/target/aarch64-linux-android/release/horizon-java-launcher"',
    '"$CARGO_TARGET_DIR/aarch64-linux-android/release/horizon-java-launcher"'
)
s = s.replace(
    'export HORIZON_MSA_CLIENT_ID="${HORIZON_MSA_CLIENT_ID:-5be5d759-7f2f-4790-be62-438977cdc7a5}"',
    'export HORIZON_MSA_CLIENT_ID="${HORIZON_MSA_CLIENT_ID-}"'
)
if '$CARGO_TARGET_DIR/aarch64-linux-android/$profile/examples/libhorizon.so' not in s:
    raise SystemExit("Could not redirect 26.3 game build output")
if '$CARGO_TARGET_DIR/aarch64-linux-android/release/horizon-java-launcher' not in s:
    raise SystemExit("Could not redirect 26.3 Java launcher output")
marker = 'echo "== The APK"'
if marker not in s:
    raise SystemExit("Could not find the upstream APK-only section")
s = s.split(marker, 1)[0] + 'echo "26.3 Horizon native runtime and preparation bundle staged."\n'
build.write_text(s)

# Match the 16 KiB Android page-size linker setting used by the 26.4.1 build.
env_file = Path(sys.argv[3])
env_text = env_file.read_text()
if "CARGO_TARGET_AARCH64_LINUX_ANDROID_RUSTFLAGS" not in env_text:
    env_text += '\nexport CARGO_TARGET_AARCH64_LINUX_ANDROID_RUSTFLAGS="${CARGO_TARGET_AARCH64_LINUX_ANDROID_RUSTFLAGS:--C link-arg=-Wl,-z,max-page-size=16384}"\n'
    env_file.write_text(env_text)

# Match the Android dead-code warning fix used by the 26.4.1 preparation script.
stack = Path(sys.argv[4])
stack_text = stack.read_text()
needle = "const REQUIRED: usize = GUEST_STACK_BYTES + HOST_HEADROOM;"
guard = '#[cfg(any(target_os = "linux", target_vendor = "apple", windows, test))]\n' + needle
if needle not in stack_text:
    raise SystemExit("Missing expected 26.3 REQUIRED stack constant")
if guard not in stack_text:
    stack_text = stack_text.replace(needle, guard, 1)
    stack.write_text(stack_text)

# Android does not read Cleanup.data in this upstream target, and the crate
# denies dead-code warnings. Match the corresponding 26.4.1 Android fix.
cleanup = Path(sys.argv[5])
cleanup_text = cleanup.read_text()
field = "    pub(crate) data: Dir,"
guard = '    #[cfg_attr(target_os = "android", allow(dead_code))]\n' + field
if field not in cleanup_text:
    raise SystemExit("Missing expected 26.3 Cleanup.data field")
if guard not in cleanup_text:
    cleanup_text = cleanup_text.replace(field, guard, 1)
    cleanup.write_text(cleanup_text)
PY

bash "$WORK_DIR/android/build.sh"

SOURCE="$WORK_DIR/android/build/stage"
SOURCE_LIBS="$SOURCE/jniLibs/arm64-v8a"
DEST_LIBS="$ROOT_DIR/ZalithLauncher/src/main/jniLibs/arm64-v8a"
DEST_ASSETS="$ROOT_DIR/ZalithLauncher/src/main/assets"
mkdir -p "$DEST_LIBS" "$DEST_ASSETS"

test -s "$SOURCE_LIBS/libhorizon.so" || { echo "Missing Horizon 26.3 native engine" >&2; exit 1; }
test -s "$SOURCE/assets/horizon.zip" || { echo "Missing Horizon 26.3 preparation bundle" >&2; exit 1; }
install -m 0644 "$SOURCE_LIBS/libhorizon.so" "$DEST_LIBS/libhorizon263.so"
install -m 0644 "$SOURCE/assets/horizon.zip" "$DEST_ASSETS/horizon-26.3.zip"

echo "Horizon 26.3 ARM64 engine and isolated preparation bundle staged."
