/*
 * walletkeys_ios.c - the iPhone glue of the wallet's seeded keypair library.
 *
 * Prax, 2026-12-27 (Claude's card e7904fa0ad34). This file is the iOS shape of walletkeys_jni.c: it holds no
 * derivation of its own. The whole derivation is walletkeys_core.inc, the same file Android compiles, so a
 * wallet key cannot differ between the two phones. Build with -I pointing at
 * android/app/src/main/cpp/walletkeys (see build-ios.sh).
 */
#include "walletkeys_ios.h"

#include <stdlib.h>
#include <string.h>

#include "walletkeys_core.inc"

/* Answers of the signing part, beside those of the core. */
#define WKI_ERR_INPUT 7   /* something is missing or has a wrong length */
#define WKI_ERR_SIGN 8    /* no signature, or a verified one that is not genuine */

void wki_init(void) { wk_init(); }

static int lengths(int kem, const char *alg, int *pk_len, int *sk_len) {
    if (pk_len == NULL || sk_len == NULL) return WK_ERR_ALG;
    *pk_len = 0; *sk_len = 0;
    /* the same answer as the keypair functions give, so a wrong name gets the sentence Android has for it */
    if (alg == NULL || strcmp(alg, kem ? WALLET_KEM_ALG : WALLET_ALG) != 0) return WK_ERR_ALG;
    if (kem) {
        OQS_KEM *k = OQS_KEM_new(alg);
        if (k == NULL) return WK_ERR_NOALG;
        *pk_len = (int)k->length_public_key; *sk_len = (int)k->length_secret_key;
        OQS_KEM_free(k);
        return WK_OK;
    }
    OQS_SIG *s = OQS_SIG_new(alg);
    if (s == NULL) return WK_ERR_NOALG;
    *pk_len = (int)s->length_public_key; *sk_len = (int)s->length_secret_key;
    OQS_SIG_free(s);
    return WK_OK;
}

int wki_sig_lengths(const char *alg, int *pk_len, int *sk_len) { return lengths(0, alg, pk_len, sk_len); }
int wki_kem_lengths(const char *alg, int *pk_len, int *sk_len) { return lengths(1, alg, pk_len, sk_len); }

/** Copy a core keypair into the caller's buffers, refusing when they are too small. */
static int hand_out(uint8_t *pk, int pk_cap, int *pk_len, uint8_t *sk, int sk_cap, int *sk_len,
                    uint8_t *src_pk, size_t src_pk_len, uint8_t *src_sk, size_t src_sk_len) {
    if (pk == NULL || sk == NULL || pk_len == NULL || sk_len == NULL) return WK_ERR_NOMEM;
    if ((int)src_pk_len > pk_cap || (int)src_sk_len > sk_cap) return WK_ERR_NOMEM;
    memcpy(pk, src_pk, src_pk_len);
    memcpy(sk, src_sk, src_sk_len);
    *pk_len = (int)src_pk_len;
    *sk_len = (int)src_sk_len;
    return WK_OK;
}

int wki_sig_keypair_seeded(const char *alg, const uint8_t *seed, int seed_len,
                           uint8_t *pk, int pk_cap, int *pk_len,
                           uint8_t *sk, int sk_cap, int *sk_len) {
    uint8_t *kp = NULL, *ks = NULL;
    size_t pl = 0, sl = 0;
    int rc = wk_sig_keypair_seeded(alg, seed, (size_t)seed_len, &kp, &pl, &ks, &sl);
    if (rc != WK_OK) return rc;
    int out = hand_out(pk, pk_cap, pk_len, sk, sk_cap, sk_len, kp, pl, ks, sl);
    wk_free_keypair(kp, pl, ks, sl);
    return out;
}

int wki_kem_keypair_seeded(const char *alg, const uint8_t *seed, int seed_len,
                           uint8_t *pk, int pk_cap, int *pk_len,
                           uint8_t *sk, int sk_cap, int *sk_len) {
    uint8_t *kp = NULL, *ks = NULL;
    size_t pl = 0, sl = 0;
    int rc = wk_kem_keypair_seeded(alg, seed, (size_t)seed_len, &kp, &pl, &ks, &sl);
    if (rc != WK_OK) return rc;
    int out = hand_out(pk, pk_cap, pk_len, sk, sk_cap, sk_len, kp, pl, ks, sl);
    wk_free_keypair(kp, pl, ks, sl);
    return out;
}

int wki_sig_verify(const char *alg, const uint8_t *pk, int pk_len, const uint8_t *msg, int msg_len, const uint8_t *sig, int sig_len) {
    if (alg == NULL || strcmp(alg, WALLET_ALG) != 0) return WK_ERR_ALG;
    OQS_SIG *s = OQS_SIG_new(alg);
    if (s == NULL) return WK_ERR_NOALG;
    int rc = WKI_ERR_INPUT;
    if (pk != NULL && msg != NULL && sig != NULL && pk_len == (int)s->length_public_key && msg_len > 0
        && sig_len > 0 && sig_len <= (int)s->length_signature)
        rc = OQS_SIG_verify(s, msg, (size_t)msg_len, sig, (size_t)sig_len, pk) == OQS_SUCCESS ? WK_OK : WKI_ERR_SIGN;
    OQS_SIG_free(s);
    return rc;
}

int wki_sig_sign_seeded(const char *alg, const uint8_t *sk, int sk_len,
                        const uint8_t *msg, int msg_len, const uint8_t *seed, int seed_len,
                        uint8_t *sig, int sig_cap, int *sig_len) {
    if (sig_len == NULL) return WKI_ERR_INPUT;
    *sig_len = 0;
    if (alg == NULL || strcmp(alg, WALLET_ALG) != 0) return WK_ERR_ALG;
    OQS_SIG *s = OQS_SIG_new(alg);
    if (s == NULL) return WK_ERR_NOALG;
    int rc = WKI_ERR_INPUT;
    if (sk != NULL && msg != NULL && seed != NULL && sig != NULL && sk_len == (int)s->length_secret_key
        && msg_len > 0 && seed_len == WALLET_SEED_BYTES && sig_cap >= (int)s->length_signature) {
        /* Arm: every draw of this signature is SHAKE256(seed). Disarmed on every way out. */
        OQS_SHA3_shake256_inc_ctx st;
        OQS_SHA3_shake256_inc_init(&st);
        OQS_SHA3_shake256_inc_absorb(&st, seed, (size_t)seed_len);
        OQS_SHA3_shake256_inc_finalize(&st);
        size_t n = 0;
        tl_stream = &st;
        OQS_STATUS ok = OQS_SIG_sign(s, sig, &n, msg, (size_t)msg_len, sk);
        tl_stream = NULL;
        OQS_SHA3_shake256_inc_ctx_release(&st);
        rc = WKI_ERR_SIGN;
        if (ok == OQS_SUCCESS && n > 0 && n <= s->length_signature) {
            *sig_len = (int)n;
            rc = WK_OK;
        } else OQS_MEM_cleanse(sig, (size_t)sig_cap);
    }
    OQS_SIG_free(s);
    return rc;
}
