#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")/.." && pwd)"
WORK_DIR="${RUNNER_TEMP:-${TMPDIR:-/tmp}}/craftrunner-horizon-26.4.1"
HORIZON_ANDROID_COMMIT="9d4c666b2e1ec7a49f7c3f773dc8c38f4cdcb73d"

rm -rf "$WORK_DIR"
git clone --filter=blob:none --no-checkout https://github.com/Con-Artist-1/horizon-android.git "$WORK_DIR"
git -C "$WORK_DIR" fetch --depth 1 origin "$HORIZON_ANDROID_COMMIT"
git -C "$WORK_DIR" checkout --detach "$HORIZON_ANDROID_COMMIT"

# Isolate 26.4.1's files and unpack its own preparation bundle at runtime.
python3 - "$WORK_DIR/crates/horizon-client/src/android/install.rs" <<'PY'
from pathlib import Path
import sys
p = Path(sys.argv[1])
s = p.read_text()
replacements = {
    'data: internal.join("launcher"),': 'data: internal.join("launcher-26.4.1"),',
    'root: internal.join("horizon"),': 'root: internal.join("horizon-26.4.1"),',
    'home: internal.join("game"),': 'home: internal.join("game-26.4.1"),',
    'unpack(app, "horizon.zip", &paths.root, log)?;': 'unpack(app, "horizon-26.4.1.zip", &paths.root, log)?;',
}
for old, new in replacements.items():
    if old not in s:
        raise SystemExit(f"Missing expected Horizon 26.4.1 source pattern: {old}")
    s = s.replace(old, new)
p.write_text(s)
PY

# Keep Cargo outputs and the downloaded JRE outside the disposable checkout.
CARGO_TARGET_DIR="${CARGO_TARGET_DIR:-$WORK_DIR/target}"
export CARGO_TARGET_DIR
HORIZON_DOWNLOAD_CACHE="${HORIZON_DOWNLOAD_CACHE:-$WORK_DIR/android/build/cache}"
mkdir -p "$HORIZON_DOWNLOAD_CACHE" "$WORK_DIR/android/build"
rm -rf "$WORK_DIR/android/build/cache"
ln -s "$HORIZON_DOWNLOAD_CACHE" "$WORK_DIR/android/build/cache"

# The upstream script collects artifacts using repository-relative paths.
python3 - "$WORK_DIR/android/build.sh" <<'PY'
from pathlib import Path
import sys
path = Path(sys.argv[1])
text = path.read_text()
text = text.replace('"$repo/target/aarch64-linux-android/$profile/examples/libhorizon.so"', '"$CARGO_TARGET_DIR/aarch64-linux-android/$profile/examples/libhorizon.so"')
text = text.replace('"$here/java-launcher/target/aarch64-linux-android/release/horizon-java-launcher"', '"$CARGO_TARGET_DIR/aarch64-linux-android/release/horizon-java-launcher"')
if '$CARGO_TARGET_DIR/aarch64-linux-android/$profile/examples/libhorizon.so' not in text:
    raise SystemExit('Could not patch Horizon Cargo output path')
if '$CARGO_TARGET_DIR/aarch64-linux-android/release/horizon-java-launcher' not in text:
    raise SystemExit('Could not patch Horizon Java launcher output path')
text = text.replace(
    'export HORIZON_MSA_CLIENT_ID="${HORIZON_MSA_CLIENT_ID:-5be5d759-7f2f-4790-be62-438977cdc7a5}"',
    'export HORIZON_MSA_CLIENT_ID="${HORIZON_MSA_CLIENT_ID-}"'
)
if 'HORIZON_MSA_CLIENT_ID="${HORIZON_MSA_CLIENT_ID-}"' not in text:
    raise SystemExit('Could not disable Horizon-owned Microsoft sign-in')
path.write_text(text)
PY

# Rust now warns that unicode_xid trait methods may collide with future std methods.
# The upstream pp-rs crate is built with -D warnings, so use explicit trait calls.
PP_LEXER="$WORK_DIR/third_party/pp-rs/src/lexer.rs"
sed -i \
  -e 's/c\.is_xid_start()/UnicodeXID::is_xid_start(c)/g' \
  -e 's/c\.is_xid_continue()/UnicodeXID::is_xid_continue(c)/g' \
  -e 's/current_char\.is_xid_start()/UnicodeXID::is_xid_start(current_char)/g' \
  "$PP_LEXER"

# The pinned upstream snapshot declares REQUIRED for Apple/Linux/Windows stack
# inspection, but Android does not compile any of its consumers. Gate the constant
# to the same supported platforms so Android builds do not fail under -D warnings.
STACK_SOURCE="$WORK_DIR/crates/horizon-guest-stack/src/lib.rs"
sed -i '/^const REQUIRED: usize = GUEST_STACK_BYTES + HOST_HEADROOM;$/i #[cfg(any(target_os = "linux", target_vendor = "apple", windows, test))]' "$STACK_SOURCE"

# The Android proxy shim keeps this API for parity with the desktop launcher,
# but direct Android requests do not call its agent builder.
PROXY_SOURCE="$WORK_DIR/crates/horizon-client/src/lib.rs"
sed -i '/^    pub fn agent(builder: ureq::AgentBuilder, _url: &str) -> ureq::AgentBuilder {$/i\\    #[allow(dead_code)]' "$PROXY_SOURCE"

# Android does not currently read Cleanup.data in the runtime-lease collector.
# Keep the field and behavior intact on other targets while silencing this
# target-specific dead-code warning under the upstream -D warnings policy.
CLEANUP_SOURCE="$WORK_DIR/crates/horizon-mod-package/src/runtime_leases/cleanup.rs"
sed -i '/^    pub(crate) data: Dir,$/i\    #[cfg_attr(target_os = "android", allow(dead_code))]' "$CLEANUP_SOURCE"

export ANDROID_HOME="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"
export ANDROID_NDK_HOME="${ANDROID_NDK_HOME:-$ANDROID_HOME/ndk/27.2.12479018}"
export HORIZON_ANDROID_PROFILE="${HORIZON_ANDROID_PROFILE:-android}"
export HORIZON_ANDROID_JOBS="${HORIZON_ANDROID_JOBS:-2}"

rustup target add aarch64-linux-android
rustup component add rust-src

# This upstream snapshot omits the Gradle wrapper JAR; fetch the pinned
# Gradle 8.14.5 wrapper and verify it before running the build.
GRADLE_WRAPPER="$WORK_DIR/android/gradle/wrapper/gradle-wrapper.jar"
if [[ ! -s "$GRADLE_WRAPPER" ]]; then
    mkdir -p "$(dirname "$GRADLE_WRAPPER")"
    curl -fsSL -o "$GRADLE_WRAPPER" \
      https://raw.githubusercontent.com/gradle/gradle/v8.14.5/gradle/wrapper/gradle-wrapper.jar
    echo "7d3a4ac4de1c32b59bc6a4eb8ecb8e612ccd0cf1ae1e99f66902da64df296172  $GRADLE_WRAPPER" | sha256sum -c -
fi

bash "$WORK_DIR/android/build.sh"

STAGE="$WORK_DIR/android/build/stage"
SOURCE_LIBS="$STAGE/jniLibs/arm64-v8a"
DEST_LIBS="$ROOT_DIR/ZalithLauncher/src/main/jniLibs/arm64-v8a"
DEST_ASSETS="$ROOT_DIR/ZalithLauncher/src/main/assets"
mkdir -p "$DEST_LIBS" "$DEST_ASSETS"

# Package both Horizon engines side by side; Java helpers and the JRE are shared.
rm -f "$DEST_LIBS/libmain.so" "$DEST_LIBS/libhorizon.so"
test -s "$SOURCE_LIBS/libhorizon.so" || { echo "Missing Horizon 26.4.1 engine" >&2; exit 1; }
install -m 0644 "$SOURCE_LIBS/libhorizon.so" "$DEST_LIBS/libhorizon264.so"
for lib in libhorizonjava.so libhorizonjavac.so libc++_shared.so; do
    test -s "$SOURCE_LIBS/$lib" || { echo "Missing Horizon runtime library: $lib" >&2; exit 1; }
    install -m 0644 "$SOURCE_LIBS/$lib" "$DEST_LIBS/$lib"
done

test -s "$STAGE/assets/horizon.zip" || { echo "Missing Horizon 26.4.1 preparation bundle" >&2; exit 1; }
install -m 0644 "$STAGE/assets/horizon.zip" "$DEST_ASSETS/horizon-26.4.1.zip"
test -s "$STAGE/assets/jre-25.zip" || { echo "Missing Horizon Java 25 runtime" >&2; exit 1; }
install -m 0644 "$STAGE/assets/jre-25.zip" "$DEST_ASSETS/jre-25.zip"

echo "Horizon 26.4.1 ARM64 runtime, Java helper libraries, and prepared launcher assets copied into CraftRunner."
