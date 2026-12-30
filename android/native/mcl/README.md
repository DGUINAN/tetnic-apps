# libmcljava.so for the phone

One self-contained JNI library per ABI, built from **unmodified herumi/mcl v4.30, commit `9f49ba06`**: the same
source as the frozen server library `lib/libmcljava.so` (sha256 `d129e974...`). The source is never changed; only
the build target differs.

## Why a .so and not a fully static binary
Android loads app native code only through JNI (`System.loadLibrary`), and JNI loads only shared objects. So this is
as static as Android allows:
- MCL, the SWIG JNI wrapper and libc++ (`APP_STL := c++_static`) are linked into ONE library. The only dynamic
  dependencies are bionic `libc.so`, `libm.so`, `libdl.so`, which every Android process has.
- Only JNI entry points are exported (`jni/exports.map`: 116 `Java_com_herumi_mcl_*` symbols, nothing else;
  `-fvisibility=hidden`).
- The app stores it uncompressed and loads it from inside the signed APK (`jniLibs.useLegacyPackaging = false`), so
  it is never extracted to disk and the APK signature covers the code that runs.
- 16 KB page alignment (`-z max-page-size=16384`) for current Android.
- iOS (later): MCL links statically into the app binary, fully static.

## Build
```
MCL_DIR=/path/to/mcl@9f49ba06 ./build.sh    # NDK r30 (30.0.16248370); ABIs arm64-v8a armeabi-v7a x86_64
```
`build.sh` refuses an MCL tree that is not at `9f49ba06` or has local changes. Flags: `MCL_FP_BIT=384`,
`MCL_FR_BIT=256` (as on the server), `MCL_USE_LLVM=1`, `MCL_BINT_ASM=1` with the portable LLVM bint
(`bint64.ll`/`bint32.ll`; the server's x86-64 assembly and AVX MSM do not exist on ARM). MCL's own
`ffi/java/android/jni/Android.mk` is stale for v4.30 (no bint sources); ours adds them.

sha256 (2026-11-29):
```
e4d6b58839034c245f6783fd26e6b0bce9e713c94e807ddf8f8129b94b59c09b  arm64-v8a/libmcljava.so
962d89139d2eb85f793f528ef37840ec27892a9fe374cf084d188cd4c885e196  armeabi-v7a/libmcljava.so
f9d3e6883b8ac21403132b65290469ad6130511817e656a8ac99ee7f3d74f757  x86_64/libmcljava.so
```

## Parity with the frozen server library
Known-answer vectors (`MclVectors`, BLS12-381, 6 fixed inputs: secret key, generator, hash-to-G1, signature,
public key, pairing, serialize round trip, hex string; 42 values, no randomness) must be byte-identical to the
frozen lib.
- frozen `d129e974` on the build machine (JVM): the reference, 42 values + OK.
- **x86_64, Android 15 emulator (`app_process`): 42/42 identical. PASS 2026-11-29.**
- arm64-v8a: needs a real device (Honor). PENDING.
- armeabi-v7a: needs a 32-bit-capable device. PENDING.
A library that has not passed parity on its ABI must not sign real transactions.

## Security notes (tracked, not blockers)
- The JNI surface is the SWIG wrapper: any code in the app process can call it, as with any app library.
- Keys live in Android Keystore-wrapped storage (KeyVault); MCL sees a secret key only while signing.
- MCL's portable C++ path on ARM is not side-channel hardened the way its x86 assembly is; acceptable for v1
  wallets, revisit for high-value custody.
