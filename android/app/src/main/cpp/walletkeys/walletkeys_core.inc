/*
 * TWO COPIES UNTIL AFTER THE RELEASE (Claude, 2026-12-27, card ff719b9992e6): this file is the SAME
 * derivation as walletkeys_jni.c and is used by the iPhone only; Android keeps its own file, the source
 * the committed .so were built from, and does not change. After the release Android moves to this core,
 * with a new build and a test on a phone. The two are kept equal by the old-against-new gate
 * (WalletKeysOldNewTest + cpp/walletkeys/tools/walletkeys_vectors.c), not by sharing code.
 * walletkeys_core.inc - the wallet's own seeded key derivation, portable C, no JNI.
 *
 * Split out of walletkeys_jni.c on 2026-12-27 (Prax, Claude's card e7904fa0ad34) so the iPhone can use the
 * SAME derivation code as Android. This file is #included, not compiled separately: the Android build compiles
 * it inside walletkeys_jni.c, in one translation unit, exactly as before the split, and the iOS build compiles
 * it inside its own glue (ios/native/walletkeys/). The functions are `static inline` for the same reason.
 *
 * What is here is the whole reason a wallet key is a wallet key, and it is not to be re-implemented anywhere:
 *  - Falcon is called by its CLEAN variant BY NAME (PQCLEAN_FALCON512_CLEAN_crypto_sign_keypair), never through
 *    the OQS_SIG dispatcher: Falcon signing uses floating point and is not bit-defined (design card
 *    10ba93ee7a3e). ML-KEM goes through the PUBLIC liboqs entry OQS_KEM_ml_kem_1024_keypair_derand (card
 *    9ef6f67d064a): FIPS 203 defines KeyGen_internal(d, z) bit for bit, so every correct backend agrees, and a
 *    private backend symbol would only break at the next liboqs update.
 *  - The library's own randombytes callback has NO fallback: not armed -> abort(), never the system's random
 *    numbers. A wallet key is derived from the seed and from nothing else.
 *  - The seed is exactly 64 bytes and from WalletSeed.derive (domain "TETNIC-WALLET-KEY-v1") for Falcon and
 *    WalletSeed.deriveKem (domain "TETNIC-WALLET-KEY-v1-kem") for ML-KEM. Those domain strings are named for
 *    ever; a change moves every wallet's address.
 *  - The seed copy is cleansed on every way out, and the armed stream is disarmed on every way out, including
 *    an error, so no later key generation on this thread is predictable from a stale stream.
 *
 * liboqs: its own static build, release pin c6afe364978323eedd045038c94035ecb00cec38, ONLY Falcon-512 +
 * ML-KEM-1024 clean (OQS_MINIMAL_BUILD="SIG_falcon_512;KEM_ml_kem_1024", OQS_DIST_BUILD=OFF, the CPU-extension
 * options pre-defined OFF). All symbols hidden except the platform entry points.
 */
#ifndef WALLETKEYS_CORE_INC
#define WALLETKEYS_CORE_INC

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

/* The answers the platform glue turns into its own exception text. The strings live in the glue so the
 * messages the app shows stay exactly what they were before the split. */
#define WK_OK 0
#define WK_ERR_ALG 1          /* not Falcon-512 / not ML-KEM-1024 */
#define WK_ERR_NOALG 2        /* liboqs was built without it */
#define WK_ERR_SEEDLEN 3      /* the seed is not exactly 64 bytes */
#define WK_ERR_NOMEM 4
#define WK_ERR_KEYPAIR 5
#define WK_ERR_SEEDNOMEM 6   /* the 64-byte seed copy could not be made */

/* Thread-local armed stream. NULL = not armed. */
static __thread OQS_SHA3_shake256_inc_ctx *tl_stream = NULL;

/* NO fallback: if the wallet keypair is ever asked for randomness while not armed, abort. It must
 * never fall back to the system's random numbers - that would make a wallet key unpredictable and
 * unrecoverable from its words. */
static void walletkeys_randombytes(uint8_t *out, size_t n) {
    if (tl_stream == NULL) abort();
    OQS_SHA3_shake256_inc_squeeze(out, n, tl_stream);
}

/* Bring up liboqs, then route ALL of its randomness through the no-fallback callback. OQS_init() runs
 * first (on the default callback); from here on, any randomness this library draws goes through
 * walletkeys_randombytes(), which aborts unless a seed is armed. Call once at load. */
static inline void wk_init(void) {
    OQS_init();
    OQS_randombytes_custom_algorithm(&walletkeys_randombytes);
}

/* Falcon-512 [publicKey, secretKey] derived deterministically from the 64-byte wallet seed. On WK_OK the
 * caller owns *pk_out and *sk_out and frees them with wk_free_keypair(); the secret key is cleansed there. */
static inline int wk_sig_keypair_seeded(const char *alg, const uint8_t *seed, size_t seed_len,
                                        uint8_t **pk_out, size_t *pk_len,
                                        uint8_t **sk_out, size_t *sk_len) {
    *pk_out = NULL; *sk_out = NULL; *pk_len = 0; *sk_len = 0;
    if (alg == NULL || strcmp(alg, WALLET_ALG) != 0) return WK_ERR_ALG;
    OQS_SIG *s = OQS_SIG_new(alg);   /* used only for the key lengths; the keypair is called by name below */
    if (s == NULL) return WK_ERR_NOALG;
    int rc = WK_ERR_SEEDLEN;
    if (seed_len == WALLET_SEED_BYTES) {
        if (seed == NULL) return WK_ERR_SEEDNOMEM;
        uint8_t *copy = malloc(WALLET_SEED_BYTES);
        rc = WK_ERR_NOMEM;
        if (copy != NULL) {
            memcpy(copy, seed, WALLET_SEED_BYTES);
            uint8_t *pk = malloc(s->length_public_key), *sk = malloc(s->length_secret_key);
            rc = WK_ERR_NOMEM;
            if (pk != NULL && sk != NULL) {
                /* Arm: the keypair's single randombytes(48) draw becomes SHAKE256(seed). */
                OQS_SHA3_shake256_inc_ctx st;
                OQS_SHA3_shake256_inc_init(&st);
                OQS_SHA3_shake256_inc_absorb(&st, copy, WALLET_SEED_BYTES);
                OQS_SHA3_shake256_inc_finalize(&st);
                OQS_MEM_cleanse(copy, WALLET_SEED_BYTES);
                tl_stream = &st;
                int ok = PQCLEAN_FALCON512_CLEAN_crypto_sign_keypair(pk, sk);
                /* Disarm on every way out, also on an error. */
                tl_stream = NULL;
                OQS_SHA3_shake256_inc_ctx_release(&st);
                if (ok == 0) {
                    *pk_out = pk; *pk_len = s->length_public_key;
                    *sk_out = sk; *sk_len = s->length_secret_key;
                    pk = NULL; sk = NULL;
                    rc = WK_OK;
                } else rc = WK_ERR_KEYPAIR;
            }
            free(pk);
            if (sk != NULL) { OQS_MEM_cleanse(sk, s->length_secret_key); free(sk); }
            free(copy);
        }
    }
    OQS_SIG_free(s);
    return rc;
}

/* ML-KEM-1024 [publicKey, secretKey] from the 64-byte KEM seed (d||z). keypair_derand draws no randomness,
 * so this never arms tl_stream and never touches the no-fallback callback. The seed copy is cleansed on every
 * way out, exactly as the Falcon seed is. */
static inline int wk_kem_keypair_seeded(const char *alg, const uint8_t *seed, size_t seed_len,
                                        uint8_t **pk_out, size_t *pk_len,
                                        uint8_t **sk_out, size_t *sk_len) {
    *pk_out = NULL; *sk_out = NULL; *pk_len = 0; *sk_len = 0;
    if (alg == NULL || strcmp(alg, WALLET_KEM_ALG) != 0) return WK_ERR_ALG;
    OQS_KEM *s = OQS_KEM_new(alg);   /* used only for the key lengths; the derand keypair is called by name below */
    if (s == NULL) return WK_ERR_NOALG;
    int rc = WK_ERR_SEEDLEN;
    if (seed_len == WALLET_SEED_BYTES) {
        if (seed == NULL) return WK_ERR_SEEDNOMEM;
        uint8_t *copy = malloc(WALLET_SEED_BYTES);
        rc = WK_ERR_NOMEM;
        if (copy != NULL) {
            memcpy(copy, seed, WALLET_SEED_BYTES);
            uint8_t *pk = malloc(s->length_public_key), *sk = malloc(s->length_secret_key);
            rc = WK_ERR_NOMEM;
            if (pk != NULL && sk != NULL) {
                int ok = OQS_KEM_ml_kem_1024_keypair_derand(pk, sk, copy);
                rc = (ok == OQS_SUCCESS) ? WK_OK : WK_ERR_KEYPAIR;
                if (rc == WK_OK) {
                    *pk_out = pk; *pk_len = s->length_public_key;
                    *sk_out = sk; *sk_len = s->length_secret_key;
                    pk = NULL; sk = NULL;
                }
            }
            free(pk);
            if (sk != NULL) { OQS_MEM_cleanse(sk, s->length_secret_key); free(sk); }
            free(copy);
        }
    }
    OQS_KEM_free(s);
    return rc;
}

/* Free a keypair from wk_sig_keypair_seeded / wk_kem_keypair_seeded. The secret key is cleansed first. */
static inline void wk_free_keypair(uint8_t *pk, size_t pk_len, uint8_t *sk, size_t sk_len) {
    (void)pk_len;
    free(pk);
    if (sk != NULL) { OQS_MEM_cleanse(sk, sk_len); free(sk); }
}

#endif /* WALLETKEYS_CORE_INC */
