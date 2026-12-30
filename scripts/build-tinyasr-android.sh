#!/usr/bin/env bash
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
APP="$ROOT/app-native"
BUILD="$APP/build/tinyasr-native"
SOURCE="$BUILD/upstream"
OUT="$APP/build/generated/tinyasr/jniLibs/arm64-v8a/libtinyasr_jni.so"
REV="39021c5372df3d311c9968583c60331e03ab097b"
TOOLCHAIN="1.100.1"
TARGET="aarch64-linux-android"

if ! command -v rustup >/dev/null 2>&1; then
    echo "TinyASR: rustup is required. Install Rust 1.100.1 and target $TARGET." >&2
    exit 1
fi
if ! rustup toolchain list | grep -q "^${TOOLCHAIN}"; then
    echo "TinyASR: install toolchain with: rustup toolchain install ${TOOLCHAIN} --profile minimal --target ${TARGET}" >&2
    exit 1
fi
if ! rustup target list --installed --toolchain "$TOOLCHAIN" | grep -qx "$TARGET"; then
    echo "TinyASR: missing Rust target. Run: rustup target add ${TARGET} --toolchain ${TOOLCHAIN}" >&2
    exit 1
fi

if [[ -z "${JAVA_HOME:-}" && -n "${PREFIX:-}" ]]; then
    for candidate in "$PREFIX"/lib/jvm/*; do
        if [[ -f "$candidate/include/jni.h" ]]; then JAVA_HOME="$candidate"; break; fi
    done
    export JAVA_HOME
fi

if [[ -n "${PREFIX:-}" && -x "$PREFIX/bin/clang" && -x "$PREFIX/bin/llvm-ar" ]]; then
    # Native Termux builds: Clang already targets Android/Bionic and avoids requiring an x86-hosted NDK.
    CC="$BUILD/termux-android-clang"
    cat > "$CC" <<EOF
#!/usr/bin/env bash
exec "$PREFIX/bin/clang" --target=aarch64-linux-android24 "\$@"
EOF
    chmod +x "$CC"
    AR="$PREFIX/bin/llvm-ar"
else
    NDK="${ANDROID_NDK_HOME:-${ANDROID_NDK_ROOT:-}}"
    if [[ -z "$NDK" && -n "${ANDROID_HOME:-}" ]]; then
        NDK="$(find "$ANDROID_HOME/ndk" -mindepth 1 -maxdepth 1 -type d 2>/dev/null | sort -V | tail -n 1 || true)"
    fi
    if [[ -z "$NDK" || ! -d "$NDK/toolchains/llvm/prebuilt" ]]; then
        echo "TinyASR: install Termux clang or set ANDROID_NDK_HOME to an installed NDK." >&2
        exit 1
    fi

    HOST_TAG="linux-x86_64"
    case "$(uname -s)" in
        Darwin) HOST_TAG="darwin-x86_64" ;;
    esac
    TOOLCHAIN_DIR="$NDK/toolchains/llvm/prebuilt/$HOST_TAG"
    if [[ ! -x "$TOOLCHAIN_DIR/bin/${TARGET}24-clang" ]]; then
        echo "TinyASR: NDK host toolchain not found: $TOOLCHAIN_DIR" >&2
        exit 1
    fi
    CC="$TOOLCHAIN_DIR/bin/${TARGET}24-clang"
    AR="$TOOLCHAIN_DIR/bin/llvm-ar"
fi
if [[ -z "${JAVA_HOME:-}" || ! -f "$JAVA_HOME/include/jni.h" ]]; then
    echo "TinyASR: JAVA_HOME must point to a JDK containing include/jni.h." >&2
    exit 1
fi
if ! command -v git >/dev/null 2>&1; then
    echo "TinyASR: git is required to fetch the pinned upstream source." >&2
    exit 1
fi

mkdir -p "$BUILD" "$(dirname "$OUT")"
if [[ ! -d "$SOURCE/.git" ]]; then
    git clone --filter=blob:none --no-checkout https://github.com/dkaraush/tinyasr.git "$SOURCE"
fi
git -C "$SOURCE" sparse-checkout init --no-cone
printf '/Cargo.toml\n/src/\n/include/\n/LICENSE\n' > "$SOURCE/.git/info/sparse-checkout"
git -C "$SOURCE" fetch --depth 1 origin "$REV"
git -C "$SOURCE" checkout --force FETCH_HEAD

export CARGO_TARGET_AARCH64_LINUX_ANDROID_LINKER="$CC"
export CC_aarch64_linux_android="$CC"
export AR_aarch64_linux_android="$AR"

echo "TinyASR source: $REV"
echo "Rust toolchain: $TOOLCHAIN"
echo "Android target: $TARGET"
(
    cd "$SOURCE"
    cargo +"$TOOLCHAIN" build --release --features c-api --target "$TARGET"
)

STATIC_LIB="$SOURCE/target/$TARGET/release/libtinyasr.a"
if [[ ! -s "$STATIC_LIB" ]]; then
    echo "TinyASR static library was not produced: $STATIC_LIB" >&2
    exit 1
fi

"$CC" -std=c11 -O3 -fPIC -shared \
    -I"$JAVA_HOME/include" \
    -I"$JAVA_HOME/include/linux" \
    -I"$SOURCE/include" \
    "$APP/src/main/cpp/tinyasr_jni.c" \
    "$STATIC_LIB" \
    -Wl,--no-undefined \
    -ldl -lm -lc \
    -o "$OUT"

test -s "$OUT"
echo "TinyASR JNI library ready: $OUT"
