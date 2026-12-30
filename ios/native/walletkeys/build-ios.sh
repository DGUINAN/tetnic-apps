#!/bin/bash
# =============================================================================
# build-ios.sh - build the wallet's seeded keypair library for the iPhone.
#
# Prax, 2026-12-27 (Claude's card e7904fa0ad34: "Add the .def for Kotlin and the script that builds arm64 for
# phone and simulator, I run it on the Mac"). Run this on the Mac; it needs Xcode and cmake.
#
# It builds the SAME code Android builds: android/app/src/main/cpp/walletkeys/walletkeys_core.inc is the whole
# derivation, and ios/native/walletkeys/walletkeys_ios.c is the only iOS-specific file in the library.
#
# Products, under build/:
#   ios-arm64/libtetnicwalletkeys.a            the phone
#   ios-simulator-arm64/libtetnicwalletkeys.a  the Apple-silicon simulator
#   TetnicWalletKeys.xcframework               both, for the app target
# and it prints WALLETKEYS_LIB_DIR for the cinterop def.
#
# Environment:
#   LIBOQS_SRC   liboqs checkout; default: cloned into build/liboqs at the pin below.
#   JOBS         parallel jobs (default: sysctl -n hw.ncpu).
#   VECTORS_ON   simulator (default, needs a booted one) or mac: the same code built for the Mac itself, checks the
#                arithmetic on an Apple chip but not the iPhone build.
#
# Gates — the script refuses on any of them, same list as the Android build.sh:
#   - liboqs tree dirty, or HEAD != the release pin;
#   - liboqs.a contains anything but the FALCON512 CLEAN keypair (no AVX2/AARCH64 variant may exist);
#   - the library exports anything but the wki_* entry points;
#   - the library has an undefined OpenSSL symbol.
# Then the vectors: 20 Falcon seed->pk and 25 ML-KEM seed->ek,dk. All must match, on the simulator slice,
# and the harness must REFUSE a tampered vector. Every gate can be proven to fire with:
#   ./build-ios.sh check-gates   (no Mac, no Xcode, no library needed)
# =============================================================================
set -euo pipefail

HERE="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO="$(cd "$HERE/../../.." && pwd)"
CORE="$REPO/android/app/src/main/cpp/walletkeys"
BUILD="$HERE/build"
LIBOQS_PIN="c6afe364978323eedd045038c94035ecb00cec38"
LIBOQS_URL="https://github.com/open-quantum-safe/liboqs.git"
IOS_MIN=17.0   # the lowest iOS of the app, as in Tetnic.xcodeproj
JOBS="${JOBS:-$( (sysctl -n hw.ncpu 2>/dev/null) || nproc 2>/dev/null || echo 4 )}"

# ---- the gates, as functions, so that they can be tested (see check-gates) ------------------------------
# A gate nobody has seen refuse something is not a gate, it is a line in a script. Each of these reads
# an nm output file (the pin gate takes a directory) and return 0 when all is well, 1 when they refuse.

gate_clean_falcon() { # <nm-file>: liboqs.a must hold the CLEAN Falcon keypair and no other
  local v
  v="$(grep -oE 'PQCLEAN_FALCON512_[A-Z0-9]+_crypto_sign_keypair' "$1" | sort -u)"
  [ "$v" = "PQCLEAN_FALCON512_CLEAN_crypto_sign_keypair" ]
}

gate_exports() { # <nm-file>: exactly the seven wki_* names, and nothing else
  local n other
  n="$(grep -c ' _wki_' "$1" || true)"
  other="$(awk 'NF==3 && $3 !~ /^_wki_/ {print $3}' "$1" | sort -u)"
  [ "$n" = "7" ] && [ -z "$other" ]
}

gate_no_openssl() { # <nm-file>: no OpenSSL symbol may be referenced anywhere
  [ -s "$1" ] && ! grep -qE '_EVP_|_CRYPTO_|_OPENSSL_|_RAND_' "$1"
}

gate_pin() { # <liboqs src>: stock upstream, clean, at the release pin
  local src="$1"
  git -C "$src" rev-parse --git-dir > /dev/null 2>&1 || return 1
  [ -z "$(git -C "$src" status --porcelain --untracked-files=no)" ] || return 1
  [ "$(git -C "$src" rev-parse HEAD)" = "$LIBOQS_PIN" ] || return 1
}

# Prove the gates fire. Run: ./build-ios.sh check-gates   (no Mac, no Xcode, no library needed)
check_gates() {
  local tmp fails=0; tmp="$(mktemp -d)"; trap 'rm -rf "${tmp:-}"' EXIT
  echo "[walletkeys] checking that each gate can refuse something"

  printf ' T 0000 PQCLEAN_FALCON512_CLEAN_crypto_sign_keypair\n' > "$tmp/clean.good"
  printf ' T 0000 PQCLEAN_FALCON512_CLEAN_crypto_sign_keypair\n T 0001 PQCLEAN_FALCON512_AVX2_crypto_sign_keypair\n' > "$tmp/clean.bad"
  printf ' T 0000 _wki_init\n T 0001 _wki_sig_lengths\n T 0002 _wki_kem_lengths\n T 0003 _wki_sig_keypair_seeded\n T 0004 _wki_kem_keypair_seeded\n T 0005 _wki_sig_sign_seeded\n T 0006 _wki_sig_verify\n' > "$tmp/exp.good"
  printf ' T 0000 _wki_init\n T 0001 _wki_sig_lengths\n T 0002 _wki_kem_lengths\n T 0003 _wki_sig_keypair_seeded\n T 0004 _wki_kem_keypair_seeded\n T 0006 _wki_sig_sign_seeded\n T 0007 _wki_sig_verify\n T 0005 _wk_extra_name\n' > "$tmp/exp.bad"
  printf ' U _malloc\n U _memcpy\n' > "$tmp/ssl.good"
  printf ' U _malloc\n U _EVP_encrypt\n' > "$tmp/ssl.bad"

  for g in clean_falcon exports no_openssl; do
    local fn="gate_$g" good="$tmp/$( [ $g = clean_falcon ] && echo clean.good || { [ $g = exports ] && echo exp.good || echo ssl.good; } )" \
             bad="$tmp/$( [ $g = clean_falcon ] && echo clean.bad || { [ $g = exports ] && echo exp.bad || echo ssl.bad; } )"
    if ! "$fn" "$good"; then echo "  $g: REFUSED the good input - the gate is too strict"; fails=$((fails+1)); fi
    if "$fn" "$bad"; then echo "  $g: ACCEPTED the bad input - THIS GATE CANNOT FAIL"; fails=$((fails+1));
    else echo "  $g: fires on bad input, passes good input"; fi
  done

  # Nothing to read is not "all is well".
  : > "$tmp/empty"
  for g in clean_falcon exports no_openssl; do
    if "gate_$g" "$tmp/empty"; then echo "  $g: ACCEPTED an empty list"; fails=$((fails+1)); else echo "  $g: fires on an empty list"; fi
  done
  mkdir "$tmp/plain"
  if gate_pin "$tmp/plain"; then echo "  pin: ACCEPTED a folder that is no checkout"; fails=$((fails+1)); else echo "  pin: fires on a folder that is no checkout"; fi

  # The pin gate: a checkout at any other commit must be refused.
  git init -q "$tmp/pin" && git -C "$tmp/pin" -c user.email=t@t -c user.name=t commit -q --allow-empty -m x
  if gate_pin "$tmp/pin"; then echo "  pin: ACCEPTED a checkout at the wrong commit - THIS GATE CANNOT FAIL"; fails=$((fails+1));
  else echo "  pin: fires on a checkout at the wrong commit"; fi
  echo "x" >> "$tmp/pin/README"
  git -C "$tmp/pin" add -A && git -C "$tmp/pin" -c user.email=t@t -c user.name=t commit -q -m dirty
  echo "y" >> "$tmp/pin/README"
  if gate_pin "$tmp/pin"; then echo "  pin: ACCEPTED a dirty tree - THIS GATE CANNOT FAIL"; fails=$((fails+1));
  else echo "  pin: fires on a dirty tree"; fi

  if [ "$fails" = "0" ]; then echo "[walletkeys] all gates can refuse. Good."; return 0
  else echo "[walletkeys] $fails gate problem(s) above - fix the gate before trusting the build"; return 1; fi
}

if [ "${1:-}" = "check-gates" ]; then check_gates; exit $?; fi

[ -f "$CORE/walletkeys_core.inc" ] || { echo "[walletkeys] $CORE/walletkeys_core.inc missing" >&2; exit 1; }
[ -f "$CORE/tools/walletkeys_vectors.c" ] || { echo "[walletkeys] the vector harness is missing" >&2; exit 1; }

LIBOQS_SRC="${LIBOQS_SRC:-$BUILD/liboqs}"
if [ ! -d "$LIBOQS_SRC" ]; then
  echo "[walletkeys] cloning liboqs into $LIBOQS_SRC ..."
  git clone --quiet "$LIBOQS_URL" "$LIBOQS_SRC"
  git -C "$LIBOQS_SRC" checkout --quiet "$LIBOQS_PIN"
fi
gate_pin "$LIBOQS_SRC" || {
  echo "[walletkeys] $LIBOQS_SRC is not stock upstream at $LIBOQS_PIN (dirty, or HEAD $(git -C "$LIBOQS_SRC" rev-parse HEAD))" >&2; exit 1; }
echo "[walletkeys] liboqs $(git -C "$LIBOQS_SRC" log -1 --format='%h %ad' --date=short) (pin ok)"

# The same flags as the Android build, and the same two traps: the intrinsics auto-detect must be beaten by
# pre-defining the options OFF, and the build dir must start empty.
OQS_FLAGS=(
  -DOQS_MINIMAL_BUILD="SIG_falcon_512;KEM_ml_kem_1024"
  -DOQS_ENABLE_KEM_ML_KEM=ON
  -DBUILD_SHARED_LIBS=OFF
  -DCMAKE_POSITION_INDEPENDENT_CODE=ON
  -DCMAKE_BUILD_TYPE=Release
  -DOQS_BUILD_ONLY_LIB=ON
  -DOQS_DIST_BUILD=OFF
  -DOQS_USE_OPENSSL=OFF
  -DOQS_USE_AVX2_INSTRUCTIONS=OFF
  -DOQS_USE_ARM_NEON_INSTRUCTIONS=OFF
)

build_liboqs() { # <builddir> <sdk> <system> <lowest version>
  local bdir="$1" sdk="$2" system="$3" minimum="$4"
  if [ ! -f "$bdir/lib/liboqs.a" ]; then
  rm -rf "$bdir"; mkdir -p "$bdir"
  cmake -S "$LIBOQS_SRC" -B "$bdir" -G "Unix Makefiles" \
    -DCMAKE_SYSTEM_NAME="$system" -DCMAKE_SYSTEM_PROCESSOR=arm64 -DCMAKE_OSX_ARCHITECTURES=arm64 -DCMAKE_OSX_SYSROOT="$sdk" \
    -DCMAKE_OSX_DEPLOYMENT_TARGET="$minimum" \
    "${OQS_FLAGS[@]}" > "$bdir/cmake.log" 2>&1 || { tail -12 "$bdir/cmake.log" >&2; exit 1; }
  cmake --build "$bdir" --config Release -j "$JOBS" > "$bdir/build.log" 2>&1 || { grep -iE "error|undefined" "$bdir/build.log" | head -12 >&2; tail -5 "$bdir/build.log" >&2; exit 1; }
  fi
  [ -f "$bdir/lib/liboqs.a" ] || { echo "[walletkeys] liboqs build failed, see $bdir/build.log" >&2; exit 1; }
  # Gate: only the CLEAN Falcon keypair may exist. This is what proves no CPU can move a wallet key.
  # (Every name starts with PQCLEAN, so the whole name is compared, and there must be exactly one.)
  nm -gU "$bdir/lib/liboqs.a" > "$bdir/nm.txt" 2>/dev/null || true
  echo "[walletkeys] liboqs built: $bdir (Falcon keypair: $(grep -oE 'PQCLEAN_FALCON512_[A-Z0-9]+_crypto_sign_keypair' "$bdir/nm.txt" | sort -u | tr '\n' ' '))"
  gate_clean_falcon "$bdir/nm.txt" || {
    echo "[walletkeys] liboqs.a must hold the CLEAN Falcon keypair and no other" >&2; exit 1; }
}

build_slice() { # <name> <sdk> <target>   the target says phone or simulator; the linker refuses to mix them
  local name="$1" sdk="$2" target="$3"
  local out="$BUILD/$name"
  mkdir -p "$out"
  build_liboqs "$BUILD/liboqs-$name" "$sdk" iOS "$IOS_MIN"
  cc -O2 -fPIC -fvisibility=hidden -Wall -Wextra -Wno-unused-parameter \
     -isysroot "$sdk" -target "$target" \
     -I"$CORE" -I"$HERE" -I"$BUILD/liboqs-$name/include" \
     -c "$HERE/walletkeys_ios.c" -o "$out/walletkeys_ios.o"
  # One object with everything in it, and only the wki_* names visible: another liboqs in the app cannot be mixed up with this one.
  # (`ar` would put liboqs.a INTO the archive as a file, and the linker does not look inside.)
  printf '_wki_*\n' > "$out/names.txt"
  xcrun ld -r -arch arm64 -force_load "$BUILD/liboqs-$name/lib/liboqs.a" "$out/walletkeys_ios.o" -exported_symbols_list "$out/names.txt" -o "$out/one.o"
  rm -f "$out/libtetnicwalletkeys.a"; xcrun libtool -static -o "$out/libtetnicwalletkeys.a" "$out/one.o"
  # Gate: the library exports only the wki_* entry points.
  nm -gU "$out/libtetnicwalletkeys.a" > "$out/nm-g.txt" 2>/dev/null || true
  gate_exports "$out/nm-g.txt" || {
    echo "[walletkeys] $name must export exactly the seven wki_* entry points and nothing else" >&2; exit 1; }
  # Gate: no OpenSSL anywhere.
  nm -u "$out/libtetnicwalletkeys.a" > "$out/nm-u.txt" 2>/dev/null || true
  gate_no_openssl "$out/nm-u.txt" || { echo "[walletkeys] $name references OpenSSL" >&2; exit 1; }
  echo "[walletkeys] $name: libtetnicwalletkeys.a sha256 $(shasum -a 256 "$out/libtetnicwalletkeys.a" | cut -c1-64)"
}

SDK_DEVICE="$(xcrun --sdk iphoneos --show-sdk-path)"
SDK_SIM="$(xcrun --sdk iphonesimulator --show-sdk-path)"
build_slice ios-arm64 "$SDK_DEVICE" arm64-apple-ios$IOS_MIN
build_slice ios-simulator-arm64 "$SDK_SIM" arm64-apple-ios$IOS_MIN-simulator

rm -rf "$BUILD/TetnicWalletKeys.xcframework" "$BUILD/headers"; mkdir -p "$BUILD/headers"; cp "$HERE/walletkeys_ios.h" "$BUILD/headers/"
xcodebuild -create-xcframework \
  -library "$BUILD/ios-arm64/libtetnicwalletkeys.a" -headers "$BUILD/headers" \
  -library "$BUILD/ios-simulator-arm64/libtetnicwalletkeys.a" -headers "$BUILD/headers" \
  -output "$BUILD/TetnicWalletKeys.xcframework" > "$BUILD/xcframework.log" 2>&1 || { tail -5 "$BUILD/xcframework.log" >&2; exit 1; }
echo "[walletkeys] TetnicWalletKeys.xcframework built"

# ---- the vectors, on the simulator slice: the keys must be the published ones -------------------------
python3 -I - "$REPO" "$BUILD" <<'PY'
import json, sys, os
repo, build = sys.argv[1], sys.argv[2]
d = json.load(open(f"{repo}/android/app/src/test/resources/golden/falcon-seed-keygen-vectors.json"))
open(f"{build}/falcon-vectors.txt","w").write("".join(v["seed_hex"]+" "+v["public_key_hex"]+"\n" for v in d["vectors"]))
k = json.load(open(f"{repo}/android/app/src/test/resources/golden/mlkem1024-acvp-keygen-vectors.json"))
open(f"{build}/mlkem-vectors.txt","w").write("".join(v["seed_hex"]+" "+v["ek_hex"]+" "+v["dk_hex"]+"\n" for v in k["vectors"]))
print(f"[walletkeys] vectors written: {len(d['vectors'])} Falcon, {len(k['vectors'])} ML-KEM")
PY
if [ "${VECTORS_ON:-simulator}" = mac ]; then
  sdk="$(xcrun --sdk macosx --show-sdk-path)"; oqs="$BUILD/liboqs-mac"; target=arm64-apple-macos13.0; run=()
  build_liboqs "$oqs" "$sdk" Darwin 13.0
else
  sdk="$SDK_SIM"; oqs="$BUILD/liboqs-ios-simulator-arm64"; target=arm64-apple-ios$IOS_MIN-simulator; run=(xcrun simctl spawn booted)
fi
cc -O2 -isysroot "$sdk" -target "$target" -I"$CORE" -I"$oqs/include" "$CORE/tools/walletkeys_vectors.c" "$oqs/lib/liboqs.a" -lz -o "$BUILD/walletkeys_vectors"
${run[@]+"${run[@]}"} "$BUILD/walletkeys_vectors" sig "$BUILD/falcon-vectors.txt"
${run[@]+"${run[@]}"} "$BUILD/walletkeys_vectors" kem "$BUILD/mlkem-vectors.txt"
# A check nobody has seen refuse is not a check: change one seed, and the harness must say so.
python3 -I - "$BUILD" <<'PYT'
import sys
b = sys.argv[1]
seed, pk = open(f"{b}/falcon-vectors.txt").readline().split()
seed = ("1" if seed[0] != "1" else "2") + seed[1:]
open(f"{b}/falcon-tampered.txt", "w").write(seed + " " + pk + "\n")
PYT
if ${run[@]+"${run[@]}"} "$BUILD/walletkeys_vectors" sig "$BUILD/falcon-tampered.txt" > /dev/null 2>&1; then
  echo "[walletkeys] the harness ACCEPTED a tampered vector - it is not a check" >&2; exit 1
fi
echo "[walletkeys] the harness refuses a tampered vector"
echo "[walletkeys] vectors checked on: ${VECTORS_ON:-simulator}"

echo "[walletkeys] done. For the cinterop def:  export WALLETKEYS_LIB_DIR=$BUILD"
