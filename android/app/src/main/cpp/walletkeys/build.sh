#!/bin/bash
# =============================================================================
# build.sh - build libtetnicwalletkeys.so: the wallet's OWN seeded keypair library.
#
#   M-11 (Claude, 2026-12-17). One C file (walletkeys_jni.c), two API functions (sigKeypairSeeded for
#   Falcon-512, kemKeypairSeeded for ML-KEM-1024), its own static liboqs at the release pin with ONLY
#   Falcon-512 + ML-KEM-1024 clean built in, its own no-fallback randombytes callback (the Falcon path
#   only - ML-KEM keygen is deterministic), all symbols hidden except the JNI entry points.
#
# Targets (TARGETS env, default "android host"):
#   android  -> ../../jniLibs/arm64-v8a/libtetnicwalletkeys.so
#               ../../jniLibs/x86_64/libtetnicwalletkeys.so   (needs an Android NDK)
#   host     -> build/host/libtetnicwalletkeys.so             (JVM tests; needs jni.h headers)
#
# Environment:
#   LIBOQS_SRC   liboqs checkout; default: cloned into build/liboqs at the pin below.
#   NDK_DIR      Android NDK home (default: $ANDROID_NDK_HOME, then $ANDROID_NDK_ROOT).
#   JAVA_HOME    JDK with include/jni.h for the host build (default: /opt/graalvm).
#   JOBS         parallel jobs for the liboqs cmake build (default: nproc).
#
# Gates (the script refuses on any of them):
#   - liboqs tree dirty or HEAD != release pin (same rule as the chain's tetnicpqc build.sh);
#   - liboqs.a contains anything but the FALCON512 CLEAN keypair (no AVX2/AARCH64 variant may exist);
#   - the .so exports anything but JNI_OnLoad and Java_* symbols;
#   - the .so has a dynamic dependency on liboqs/libcrypto/libssl, or unresolved OpenSSL symbols.
# =============================================================================
set -euo pipefail

HERE="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
JNI_LIBS="$(cd "$HERE/../../jniLibs" && pwd)"
BUILD="$HERE/build"
LIBOQS_PIN="c6afe364978323eedd045038c94035ecb00cec38"
LIBOQS_URL="https://github.com/open-quantum-safe/liboqs.git"
TARGETS="${TARGETS:-android host}"
JOBS="${JOBS:-$(nproc)}"

[ -f "$HERE/walletkeys_jni.c" ] || { echo "[walletkeys] walletkeys_jni.c missing" >&2; exit 1; }

# --- liboqs source: use LIBOQS_SRC, or clone it at the pin -------------------------------
LIBOQS_SRC="${LIBOQS_SRC:-$BUILD/liboqs}"
if [ ! -d "$LIBOQS_SRC" ]; then
  echo "[walletkeys] cloning liboqs into $LIBOQS_SRC ..."
  git clone --quiet "$LIBOQS_URL" "$LIBOQS_SRC"
  git -C "$LIBOQS_SRC" checkout --quiet "$LIBOQS_PIN"
fi
if [ -d "$LIBOQS_SRC/.git" ]; then
  if [ -n "$(git -C "$LIBOQS_SRC" status --porcelain --untracked-files=no)" ]; then
    echo "[walletkeys] $LIBOQS_SRC has local changes - liboqs must be stock upstream" >&2; exit 1
  fi
  _have="$(git -C "$LIBOQS_SRC" rev-parse HEAD)"
  if [ "$_have" != "$LIBOQS_PIN" ]; then
    echo "[walletkeys] liboqs at $_have, release pin is $LIBOQS_PIN" >&2; exit 1
  fi
  echo "[walletkeys] liboqs $(git -C "$LIBOQS_SRC" log -1 --format='%h %ad' --date=short) (pin ok)"
fi

# --- shared liboqs cmake settings ----------------------------------------------------------
# CLEAN ONLY. Two traps, both measured 2026-12-17 on this pin:
#  - OQS_DIST_BUILD=OFF alone is NOT enough: .CMake/gcc_clang_intrinsics.cmake auto-detects the host
#    compiler's CPU extensions and sets OQS_USE_AVX2_INSTRUCTIONS=ON unless already defined, and the
#    falcon avx2/aarch64 guards are "DIST_* OR USE_*_INSTRUCTIONS". Pre-defining both OFF wins.
#  - The build dir must start empty: a stale cache entry for an option that is no longer evaluated
#    would survive reconfiguration. Hence the rm -rf below - fresh, reproducible, every time.
# ML-KEM-1024 (Claude, card 9ef6f67d064a): OQS_KEM_ml_kem_1024_keypair_derand is called by name in
# walletkeys_jni.c; FIPS 203 defines KeyGen_internal(d,z) bit for bit, so every backend agrees.
# Minimal build now carries SIG_falcon_512 AND KEM_ml_kem_1024; OQS_ENABLE_KEM_ML_KEM=ON exposes the
# public oqs/kem_ml_kem.h that the JNI file includes. The clean gate below is UNCHANGED (Claude: no
# wider clean gate); adding ML-KEM to liboqs.a is watched by that gate's own verdict.
CMAKE_FLAGS=(-DOQS_MINIMAL_BUILD="SIG_falcon_512;KEM_ml_kem_1024" -DOQS_ENABLE_KEM_ML_KEM=ON -DBUILD_SHARED_LIBS=OFF
  -DCMAKE_POSITION_INDEPENDENT_CODE=ON -DCMAKE_BUILD_TYPE=Release
  -DOQS_BUILD_ONLY_LIB=ON -DOQS_DIST_BUILD=OFF -DOQS_USE_OPENSSL=OFF
  -DOQS_USE_AVX2_INSTRUCTIONS=OFF -DOQS_USE_ARM_NEON_INSTRUCTIONS=OFF)

build_liboqs() { # $1 = build dir, rest = extra cmake args
  local bdir="$1"; shift
  rm -rf "$bdir"
  cmake -S "$LIBOQS_SRC" -B "$bdir" "${CMAKE_FLAGS[@]}" "$@" >/dev/null
  cmake --build "$bdir" -j"$JOBS" >/dev/null
  # Gate: only the CLEAN Falcon-512 keypair may exist in the static archive.
  local variants
  variants="$(nm --defined-only "$bdir/lib/liboqs.a" 2>/dev/null | grep -oE 'PQCLEAN_FALCON512_[A-Z0-9]+_crypto_sign_keypair' | sort -u)"
  if [ "$variants" != "PQCLEAN_FALCON512_CLEAN_crypto_sign_keypair" ]; then
    echo "[walletkeys] $bdir liboqs.a keypair variants: '$variants' - expected CLEAN only" >&2; exit 1
  fi
  echo "[walletkeys] liboqs built: $bdir (CLEAN only)"
}

# --- symbol gates on a finished .so -------------------------------------------------------
check_so() { # $1 = path, $2 = "host"|"android"
  local so="$1" kind="$2"
  if [ "$kind" = host ]; then
    if ldd "$so" | grep -qiE "oqs|libcrypto|libssl"; then
      echo "[walletkeys] $so: unexpected dynamic crypto dependency" >&2; exit 1
    fi
    if nm -u "$so" | grep -qE "CRYPTO_|EVP_|OPENSSL_"; then
      echo "[walletkeys] $so: unresolved OpenSSL symbols" >&2; exit 1
    fi
  fi
  # Exported dynamic symbols: JNI_OnLoad + Java_* only. This is what keeps this library's callback and
  # liboqs state from meeting libtetnicpqc.so's when both are loaded in one process.
  local bad
  bad="$(readelf --dyn-syms --wide "$so" 2>/dev/null | awk '$1 ~ /^[0-9]+:$/ && $7 != "UND" {print $8}' \
        | grep -vE '^(_|Java_|JNI_OnLoad)' || true)"
  if [ -n "$bad" ]; then
    echo "[walletkeys] $so exports non-JNI symbols:" >&2; echo "$bad" >&2; exit 1
  fi
  echo "[walletkeys] $(basename "$so") sha256 $(sha256sum "$so" | cut -d' ' -f1)"
}

mkdir -p "$BUILD"

for t in $TARGETS; do
  case "$t" in
    host)
      JAVA_HOME="${JAVA_HOME:-/opt/graalvm}"
      [ -f "$JAVA_HOME/include/jni.h" ] || { echo "[walletkeys] no jni.h under JAVA_HOME=$JAVA_HOME" >&2; exit 1; }
      build_liboqs "$BUILD/liboqs-host"
      mkdir -p "$BUILD/host"
      cc -O2 -fPIC -shared -fvisibility=hidden -Wall -Wextra -Wno-unused-parameter \
        -I"$JAVA_HOME/include" -I"$JAVA_HOME/include/linux" -I"$BUILD/liboqs-host/include" \
        -o "$BUILD/host/libtetnicwalletkeys.so" "$HERE/walletkeys_jni.c" "$BUILD/liboqs-host/lib/liboqs.a" \
        -Wl,--exclude-libs,ALL -Wl,-z,noexecstack
      check_so "$BUILD/host/libtetnicwalletkeys.so" host
      ;;
    android)
      NDK_DIR="${NDK_DIR:-${ANDROID_NDK_HOME:-${ANDROID_NDK_ROOT:-}}}"
      [ -n "$NDK_DIR" ] && [ -d "$NDK_DIR" ] || { echo "[walletkeys] set NDK_DIR (or ANDROID_NDK_HOME) for the android target" >&2; exit 1; }
      NDK_BIN="$NDK_DIR/toolchains/llvm/prebuilt/linux-x86_64/bin"
      NDK_INC="$NDK_DIR/toolchains/llvm/prebuilt/linux-x86_64/sysroot/usr/include"
      for abi in arm64-v8a x86_64; do
        case "$abi" in
          arm64-v8a) CC="$NDK_BIN/aarch64-linux-android21-clang" ;;
          x86_64)    CC="$NDK_BIN/x86_64-linux-android21-clang" ;;
        esac
        TC="$BUILD/toolchain-$abi.cmake"
        cat > "$TC" <<EOF
# Generated by build.sh - minimal Android toolchain for liboqs (pure C), CLEAN variant only.
set(CMAKE_SYSTEM_NAME Android)
set(CMAKE_SYSTEM_VERSION 21)
set(CMAKE_ANDROID_ARCH_ABI $abi)
set(CMAKE_ANDROID_NDK $NDK_DIR)
set(CMAKE_ANDROID_STL_TYPE c++_static)
set(CMAKE_C_COMPILER $CC)
set(CMAKE_FIND_ROOT_PATH_MODE_PROGRAM NEVER)
set(CMAKE_FIND_ROOT_PATH_MODE_LIBRARY ONLY)
set(CMAKE_FIND_ROOT_PATH_MODE_INCLUDE ONLY)
EOF
        build_liboqs "$BUILD/liboqs-$abi" "-DCMAKE_TOOLCHAIN_FILE=$TC"
        mkdir -p "$JNI_LIBS/$abi"
        "$CC" -O2 -fPIC -shared -fvisibility=hidden -Wall -Wextra -Wno-unused-parameter \
          -I"$NDK_INC" -I"$BUILD/liboqs-$abi/include" \
          -o "$JNI_LIBS/$abi/libtetnicwalletkeys.so" "$HERE/walletkeys_jni.c" "$BUILD/liboqs-$abi/lib/liboqs.a" \
          -Wl,--exclude-libs,ALL -Wl,-z,noexecstack
        check_so "$JNI_LIBS/$abi/libtetnicwalletkeys.so" android
      done
      ;;
    *)
      echo "[walletkeys] unknown target '$t' (android|host)" >&2; exit 1 ;;
  esac
done

echo "[walletkeys] done"