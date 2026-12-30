/*
 * TWO COPIES UNTIL AFTER THE RELEASE (Claude, 2026-12-27, card ff719b9992e6): this file is the source the
 * committed .so files were built from and Android does not change; walletkeys_core.inc is the SAME
 * derivation, used by the iPhone only. After the release Android moves to the core, with a new build and
 * a test on a phone. Until then the two are kept equal by the old-against-new gate, not by sharing code.
 * walletkeys_jni.c - the wallet's own seeded keypair library (libtetnicwalletkeys.so).
 *
 * M-11. Two API functions:
 *   - sigKeypairSeeded(alg, seed)   -> [publicKey, secretKey]   (Falcon-512, armed randombytes)
 *   - kemKeypairSeeded(alg, seed)   -> [publicKey, secretKey]   (ML-KEM-1024, deterministic derand)
 *
 * Design (Claude, 2026-12-17, card 10ba93ee7a3e; ML-KEM addition card 9ef6f67d064a):
 *  - Its own static liboqs, release pin c6afe364978323eedd045038c94035ecb00cec38, with Falcon-512 and
 *    ML-KEM-1024 built in (OQS_MINIMAL_BUILD="SIG_falcon_512;KEM_ml_kem_1024", OQS_DIST_BUILD=OFF). No
 *    avx2/aarch64 variant exists here, so there is no dispatcher to disagree with.
 *  - Its own randombytes callback with NO fallback: not armed -> abort(), never the system's random
 *    numbers. A wallet key is derived from the seed and from nothing else.
 *  - All symbols hidden except the JNI entry points (-fvisibility=hidden + -Wl,--exclude-libs,ALL), so
 *    this library's callback and liboqs state can never meet the ones in libtetnicpqc.so when both are
 *    loaded in one process.
 *  - Falcon is called by its CLEAN variant by name (PQCLEAN_FALCON512_CLEAN_crypto_sign_keypair), never
 *    through OQS_SIG_keypair / the dispatcher, so a wallet key can never move with a CPU or liboqs
 *    change (Falcon signing uses floating point and is not bit-defined).
 *  - ML-KEM is called through the PUBLIC liboqs entry OQS_KEM_ml_kem_1024_keypair_derand (NOT the
 *    OQS_KEM dispatcher, NOT a private PQCP_/PQCLEAN_ symbol): FIPS 203 defines KeyGen_internal(d, z)
 *    bit for bit, so every correct backend gives the same key; a private backend symbol would only break
 *    at the next liboqs update. keypair_derand draws no randomness, so kemKeypairSeeded never arms
 *    tl_stream.
 *
 * The Falcon seed is the 64-byte wallet seed (WalletSeed.derive: SHAKE256("TETNIC-WALLET-KEY-v1" ||
 * entropy || walletNumber)). The KEM seed is the 64-byte d||z from WalletSeed.deriveKem (its own domain
 * "TETNIC-WALLET-KEY-v1-kem"). sigKeypairSeeded refuses any seed that is not exactly 64 bytes, and
 * refuses any algorithm other than Falcon-512; kemKeypairSeeded likewise refuses non-64-byte seeds and
 * any algorithm other than ML-KEM-1024.
 *
 * Measured (2026-12-17, server-2): this exact arming + clean-by-name path reproduces the 20 fixed
 * Falcon vectors identically on x86_64 and aarch64, and the callback is asked once for exactly 48 bytes.
 */
#include <jni.h>
#include <stdlib.h>
#include <string.h>
#include <oqs/oqs.h>
#include <oqs/sha3.h>
#include <oqs/kem_ml_kem.h>

/* The clean Falcon-512 keypair, called by name. Defined in liboqs.a (hidden from the export list).
 * Returns 0 on success, -1 on error. It draws its 48-byte internal seed via randombytes(), which this
 * library routes to walletkeys_randombytes() below. */
int PQCLEAN_FALCON512_CLEAN_crypto_sign_keypair(uint8_t *pk, uint8_t *sk);

#define WALLET_SEED_BYTES 64
#define WALLET_ALG "Falcon-512"
#define WALLET_KEM_ALG "ML-KEM-1024"

/* Thread-local armed stream. NULL = not armed. */
static __thread OQS_SHA3_shake256_inc_ctx *tl_stream = NULL;

/* NO fallback: if the wallet keypair is ever asked for randomness while not armed, abort. It must
 * never fall back to the system's random numbers - that would make a wallet key unpredictable and
 * unrecoverable from its words. */
static void walletkeys_randombytes(uint8_t *out, size_t n) {
    if (tl_stream == NULL) abort();
    OQS_SHA3_shake256_inc_squeeze(out, n, tl_stream);
}

static void throw_ex(JNIEnv *env, const char *msg) {
    jclass c = (*env)->FindClass(env, "java/lang/IllegalStateException");
    if (c != NULL) (*env)->ThrowNew(env, c, msg);
}

static jbyteArray to_jbytes(JNIEnv *env, const uint8_t *p, size_t n) {
    jbyteArray a = (*env)->NewByteArray(env, (jsize)n);
    if (a != NULL) (*env)->SetByteArrayRegion(env, a, 0, (jsize)n, (const jbyte *)p);
    return a;
}

static jobjectArray pair(JNIEnv *env, jbyteArray a, jbyteArray b) {
    jclass bc = (*env)->FindClass(env, "[B");
    jobjectArray r = (*env)->NewObjectArray(env, 2, bc, NULL);
    (*env)->SetObjectArrayElement(env, r, 0, a);
    (*env)->SetObjectArrayElement(env, r, 1, b);
    return r;
}

static void wipe_free(uint8_t *p, size_t n) { if (p != NULL) { OQS_MEM_cleanse(p, n); free(p); } }

/* Installed once when the library loads: bring up liboqs, then route ALL of its randomness through the
 * no-fallback callback. OQS_init() runs first (on the default callback); from here on, any randomness
 * this library draws goes through walletkeys_randombytes(), which aborts unless a seed is armed. */
JNIEXPORT jint JNI_OnLoad(JavaVM *vm, void *reserved) {
    (void)vm; (void)reserved;
    OQS_init();
    OQS_randombytes_custom_algorithm(&walletkeys_randombytes);
    return JNI_VERSION_1_6;
}

/* [publicKey, secretKey] derived deterministically from the 64-byte wallet seed. The clean variant is
 * called by name; the armed stream is disarmed on every way out, including an error, so that no later
 * key generation on this thread is ever predictable from a stale stream. */
JNIEXPORT jobjectArray JNICALL
Java_io_vogsphere_tetnic_wallet_keys_WalletKeysNative_sigKeypairSeeded(JNIEnv *env, jclass cls,
        jstring jalg, jbyteArray jseed) {
    (void)cls;
    OQS_SHA3_shake256_inc_ctx st;
    uint8_t *seed = NULL, *pk = NULL, *sk = NULL;
    jobjectArray r = NULL;

    const char *alg = (*env)->GetStringUTFChars(env, jalg, NULL);
    if (alg == NULL || strcmp(alg, WALLET_ALG) != 0) {
        if (alg != NULL) (*env)->ReleaseStringUTFChars(env, jalg, alg);
        throw_ex(env, "walletkeys: only Falcon-512 is supported by this library");
        return NULL;
    }
    OQS_SIG *s = OQS_SIG_new(alg);   /* used only for the key lengths; the keypair is called by name below */
    (*env)->ReleaseStringUTFChars(env, jalg, alg);
    if (s == NULL) { throw_ex(env, "liboqs: Falcon-512 not enabled"); return NULL; }

    jsize seedlen = (*env)->GetArrayLength(env, jseed);
    if (seedlen != WALLET_SEED_BYTES) {
        throw_ex(env, "wallet seed must be 64 bytes");
        OQS_SIG_free(s);
        return NULL;
    }

    seed = malloc(WALLET_SEED_BYTES);
    if (seed == NULL) { throw_ex(env, "wallet seed: out of memory"); OQS_SIG_free(s); return NULL; }
    (*env)->GetByteArrayRegion(env, jseed, 0, WALLET_SEED_BYTES, (jbyte *)seed);

    pk = malloc(s->length_public_key);
    sk = malloc(s->length_secret_key);
    if (pk == NULL || sk == NULL) { throw_ex(env, "keypair buffers: out of memory"); goto done; }

    /* Arm: the keypair's single randombytes(48) draw becomes SHAKE256(seed). */
    OQS_SHA3_shake256_inc_init(&st);
    OQS_SHA3_shake256_inc_absorb(&st, seed, WALLET_SEED_BYTES);
    OQS_SHA3_shake256_inc_finalize(&st);
    wipe_free(seed, WALLET_SEED_BYTES);
    seed = NULL;
    tl_stream = &st;

    int ok = PQCLEAN_FALCON512_CLEAN_crypto_sign_keypair(pk, sk);

    /* Disarm on every way out, also on an error. */
    tl_stream = NULL;
    OQS_SHA3_shake256_inc_ctx_release(&st);

    if (ok == 0)
        r = pair(env, to_jbytes(env, pk, s->length_public_key), to_jbytes(env, sk, s->length_secret_key));
    else
        throw_ex(env, "wallet keypair failed");

done:
    free(pk);
    wipe_free(sk, s->length_secret_key);
    wipe_free(seed, WALLET_SEED_BYTES);   /* no-op when already cleansed above */
    OQS_SIG_free(s);
    return r;
}

/* [publicKey, secretKey] for ML-KEM-1024, derived deterministically from the 64-byte KEM seed
 * (d||z). The PUBLIC liboqs entry OQS_KEM_ml_kem_1024_keypair_derand is called (Claude, card
 * 9ef6f67d064a): FIPS 203 defines KeyGen_internal(d, z) bit for bit, so every correct backend gives
 * the same key, and a private backend symbol would only break at the next liboqs update. This is NOT
 * the OQS_KEM dispatcher (OQS_KEM_keypair_derand) and NOT the Falcon path: keypair_derand is fully
 * deterministic - it draws no randomness - so this function never arms tl_stream and never touches
 * the no-fallback randombytes callback. The 64 seed bytes are cleansed after use, exactly as the
 * Falcon seed is. alg must be exactly "ML-KEM-1024"; the seed must be exactly 64 bytes. */
JNIEXPORT jobjectArray JNICALL
Java_io_vogsphere_tetnic_wallet_keys_WalletKeysNative_kemKeypairSeeded(JNIEnv *env, jclass cls,
        jstring jalg, jbyteArray jseed) {
    (void)cls;
    uint8_t *seed = NULL, *pk = NULL, *sk = NULL;
    jobjectArray r = NULL;

    const char *alg = (*env)->GetStringUTFChars(env, jalg, NULL);
    if (alg == NULL || strcmp(alg, WALLET_KEM_ALG) != 0) {
        if (alg != NULL) (*env)->ReleaseStringUTFChars(env, jalg, alg);
        throw_ex(env, "walletkeys: only ML-KEM-1024 is supported by kemKeypairSeeded");
        return NULL;
    }
    OQS_KEM *s = OQS_KEM_new(alg);   /* used only for the key lengths; the derand keypair is called by name below */
    (*env)->ReleaseStringUTFChars(env, jalg, alg);
    if (s == NULL) { throw_ex(env, "liboqs: ML-KEM-1024 not enabled"); return NULL; }

    jsize seedlen = (*env)->GetArrayLength(env, jseed);
    if (seedlen != WALLET_SEED_BYTES) {
        throw_ex(env, "KEM seed must be 64 bytes");
        OQS_KEM_free(s);
        return NULL;
    }

    seed = malloc(WALLET_SEED_BYTES);
    if (seed == NULL) { throw_ex(env, "KEM seed: out of memory"); OQS_KEM_free(s); return NULL; }
    (*env)->GetByteArrayRegion(env, jseed, 0, WALLET_SEED_BYTES, (jbyte *)seed);

    pk = malloc(s->length_public_key);
    sk = malloc(s->length_secret_key);
    if (pk == NULL || sk == NULL) { throw_ex(env, "keypair buffers: out of memory"); goto kdone; }

    int ok = OQS_KEM_ml_kem_1024_keypair_derand(pk, sk, seed);

    /* The seed has served its only purpose: wipe it now, on every way out (like the Falcon path). */
    wipe_free(seed, WALLET_SEED_BYTES);
    seed = NULL;

    if (ok == OQS_SUCCESS)
        r = pair(env, to_jbytes(env, pk, s->length_public_key), to_jbytes(env, sk, s->length_secret_key));
    else
        throw_ex(env, "KEM keypair failed");

kdone:
    free(pk);
    wipe_free(sk, s->length_secret_key);
    OQS_KEM_free(s);
    return r;
}