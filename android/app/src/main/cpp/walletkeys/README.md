# libtetnicwalletkeys.so — the wallet's own seeded keypair library

M-11 (wallet on the phone). One C file, two API functions: `sigKeypairSeeded(alg, seed)` →
`[publicKey, secretKey]` (Falcon-512) and `kemKeypairSeeded(alg, seed)` → `[publicKey, secretKey]`
(ML-KEM-1024), both derived deterministically from wallet seeds:
`WalletSeed.derive`: SHAKE256("TETNIC-WALLET-KEY-v1" ‖ entropy ‖ walletNumber-BE) for the Falcon
seed; `WalletSeed.deriveKem`: the same shape under its own domain "TETNIC-WALLET-KEY-v1-kem" for the KEM d||z input.

## Why both halves come from the words (Claude, M-11/M-13, card 64d3bb6de359)

The wallet address hashes the WHOLE public-key envelope, so the ML-KEM key half must be derived from
the recovery words too: a random ML-KEM half would restore the Falcon key but NOT the address, and
coins would be lost with the phone. The KEM seed has its own domain so neither half reveals the other.

## Why it is its own library (Claude, 2026-12-17, card 10ba93ee7a3e; ML-KEM ruling 9ef6f67d064a)

- **Its own static liboqs** at the release pin below, with **only Falcon-512 + ML-KEM-1024** built in — no
  AVX2/AARCH64 variant exists, so there is no dispatcher and no variant to disagree with. The Falcon
  variant is called **by name** (`PQCLEAN_FALCON512_CLEAN_crypto_sign_keypair`), never through
  `OQS_SIG_keypair`, so a wallet key can never move with a CPU or liboqs change. The ML-KEM keypair is
  called through the **public** `OQS_KEM_ml_kem_1024_keypair_derand`: FIPS 203 defines
  KeyGen_internal(d, z) bit for bit, so every correct backend gives the same key, and a private
  backend symbol would only break at the next liboqs update. keypair_derand draws no randomness, so
  `kemKeypairSeeded` never arms the randombytes stream.
- **Its own randombytes callback with NO fallback**: not armed = `abort()`, never the system's random
  numbers. A wallet key is derived from the seed and from nothing else.
- **All symbols hidden except the JNI entry points** (`-fvisibility=hidden` +
  `-Wl,--exclude-libs,ALL`), so this library's callback and liboqs state can never meet the ones in
  `libtetnicpqc.so` when both are loaded in one process. A copy of `tetnicpqc_jni.c` would drift, and
  the chain's library has no use for these functions.

## Building

```sh
./build.sh                      # TARGETS="android host" by default
TARGETS=host ./build.sh         # just the host build (JVM tests)
TARGETS=android ./build.sh      # jniLibs/arm64-v8a + jniLibs/x86_64 (needs an Android NDK)
```

Environment: `LIBOQS_SRC` (liboqs checkout; default: cloned into `build/liboqs`), `NDK_DIR` (or
`ANDROID_NDK_HOME`), `JAVA_HOME` (jni.h for the host build; default `/opt/graalvm`), `JOBS`.

The script refuses on: a dirty liboqs tree or HEAD ≠ the pin; a keypair variant in `liboqs.a` other
than `PQCLEAN_FALCON512_CLEAN_crypto_sign_keypair` (unchanged gate — ML-KEM has no PQCLEAN symbol at
this pin, see below); any exported symbol that is not `JNI_OnLoad`/`Java_*`; a dynamic dependency on
liboqs/libcrypto/libssl. It prints the sha256 of every .so it builds.

Two traps measured on this pin (2026-12-17), both handled by the script:

1. `OQS_DIST_BUILD=OFF` alone is **not** enough — `.CMake/gcc_clang_intrinsics.cmake` auto-detects the
   host compiler's CPU extensions and sets `OQS_USE_AVX2_INSTRUCTIONS=ON` unless already defined, and
   the falcon avx2/aarch64 guards are `DIST_* OR USE_*_INSTRUCTIONS`. The script pre-defines
   `OQS_USE_AVX2_INSTRUCTIONS=OFF` and `OQS_USE_ARM_NEON_INSTRUCTIONS=OFF`.
2. The liboqs build directory must start empty — a stale cache entry for an option that is no longer
   evaluated survives reconfiguration. The script `rm -rf`s each build dir every run.

## A note on the ML-KEM symbols at this pin (measured 2026-12-17)

ML-KEM is **not** implemented in PQCgenKAT/Dilithium3-style `PQCLEAN_*` clean code at this pin: it
ships vendored **mlkem-native**, so `liboqs.a` exposes the public `OQS_KEM_ml_kem_1024_*` API over a
namespaced backend (`PQCP_MLKEM_NATIVE_MLKEM1024_C_*`). With `OQS_DIST_BUILD=OFF` and the AVX2/NEON
auto-detect off, both the host x86_64 and the android arm64-v8a builds compile the **same portable C
backend** (`ml_kem_1024_ref`) — no arch-specific assembly is built for either target (verified: zero
`*_X86_64_*`/`*_AARCH64_*` keypair symbols, identical backend object set). FIPS 203 defines
KeyGen_internal(d, z) bit for bit, so the deterministic `OQS_KEM_ml_kem_1024_keypair_derand` output is
the same key on every correct backend; that is the by-name rule's replacement for ML-KEM (Claude,
card 9ef6f67d064a), and it survives liboqs updates that Falcon's private `PQCLEAN_*` symbol would not.

## Release pin

liboqs `c6afe364978323eedd045038c94035ecb00cec38` (2026-12-04) — the same pin as the chain's
`tetnicpqc` build and every PQ test. Moving it is a deliberate act: change the pin in `build.sh`,
rebuild, rerun the vectors.

## Built artifacts (sha256, 2026-12-17, after the ML-KEM addition)

| ABI | path | sha256 |
|---|---|---|
| arm64-v8a | `../../jniLibs/arm64-v8a/libtetnicwalletkeys.so` | `fde7c89dc186f89040d8b196d0307ba778f9834afa83129c298bf12121290a17` |
| x86_64 (android) | `../../jniLibs/x86_64/libtetnicwalletkeys.so` | `3bb613a317bcbcacb1ab1e25b74d192b92dbeea945bdaeda171436aa65739eae` |
| x86_64 (host, JVM tests) | `build/host/libtetnicwalletkeys.so` | `59d9fcbd17d2ce5d72b282c155198a60db16488f19f2524764727e355db2ef34` |

## Verified (2026-12-17)

- Falcon: the 20 fixed seed-keygen vectors (`../../../../test/resources/golden/falcon-seed-keygen-vectors.json`)
  reproduce **20/20** through the JNI surface on the host build; the same seed twice gives the same
  keypair; 63/65-byte seeds and any algorithm other than Falcon-512 are refused.
- ML-KEM-1024: **25/25 NIST ACVP vectors** (ML-KEM-keyGen-FIPS203, v1.1.0.42; the first five rechecked
  against a standalone harness outside the JVM) reproduce ek+dk through `kemKeypairSeeded` on the host
  build; 63/65-byte seeds and any algorithm other than ML-KEM-1024 are refused; `sigKeypairSeeded`
  refuses ML-KEM-1024 too. Both entry points export only `JNI_OnLoad`/`Java_*`.
- **Cross-arch**: host x86_64 KAT passes on NIST vectors; the android arm64-v8a build compiles the
  same portable-C backend (above) but was **not run** on this host — no qemu-aarch64 / device — so the
  arm64 leg is a device-side follow-up (Claude runs it on a phone build).
- `WalletKeysNativeTest` (JVM, runs against the host build; skipped when absent) and
  `WalletKeysInstrumentedTest` (device-side, both libraries from the APK) carry these checks in the
  repo. The clean-variant output was additionally measured identical on x86_64 and aarch64 (1000
  seeds) — see the M-11 measurement memory.