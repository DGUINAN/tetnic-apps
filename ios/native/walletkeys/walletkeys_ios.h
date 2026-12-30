/*
 * walletkeys_ios.h - the iPhone's C API of the wallet's seeded keypair library.
 *
 * Prax, 2026-12-27 (Claude's card e7904fa0ad34). Kotlin/Native calls these through the cinterop def in this
 * folder; there is no JNI on iOS. The derivation is the SAME code as Android's: walletkeys_core.inc, included
 * by walletkeys_ios.c, is the whole of it. Nothing is re-implemented here.
 *
 * All functions return 0 on success and the WK_ERR_* codes from the core otherwise:
 *   1 not that algorithm   2 liboqs built without it   3 the seed is not 64 bytes
 *   4 out of memory        5 the keypair failed        6 the seed copy could not be made
 *
 * The caller owns the pk / sk buffers it passes in; the library writes the key into them and reports the
 * length. Ask wki_sig_lengths / wki_kem_lengths for the sizes first, so no length is guessed in Swift or Kotlin.
 */
#ifndef WALLETKEYS_IOS_H
#define WALLETKEYS_IOS_H

#include <stdint.h>

#ifdef __cplusplus
extern "C" {
#endif

/* The library is compiled with everything hidden; the entry points below are the only visible names. */
#pragma GCC visibility push(default)

/* Bring up liboqs and install the wallet's no-fallback randombytes callback. Call once at start-up. */
void wki_init(void);

/* The key sizes of an algorithm ("Falcon-512" / "ML-KEM-1024"). 0 on success. */
int wki_sig_lengths(const char *alg, int *pk_len, int *sk_len);
int wki_kem_lengths(const char *alg, int *pk_len, int *sk_len);

/* Falcon-512 [publicKey, secretKey] from the 64-byte wallet seed (WalletSeed.derive). */
int wki_sig_keypair_seeded(const char *alg, const uint8_t *seed, int seed_len,
                           uint8_t *pk, int pk_cap, int *pk_len,
                           uint8_t *sk, int sk_cap, int *sk_len);

/* ML-KEM-1024 [publicKey, secretKey] from the 64-byte KEM seed d||z (WalletSeed.deriveKem). */
int wki_kem_keypair_seeded(const char *alg, const uint8_t *seed, int seed_len,
                           uint8_t *pk, int pk_cap, int *pk_len,
                           uint8_t *sk, int sk_cap, int *sk_len);

/* A payment's signature (2026-12-28), byte for byte as Android's libtetnicpqc.so makes it: all signing randomness is SHAKE256(seed), and
 * the seed is PqSigning.deterministicSeed (64 bytes). Anything missing or of a wrong length is refused before a byte is signed: a signature
 * made without its own seed can give the secret key away. The app verifies it before it goes out (WalletSend). */
#define WKI_SIG_MAX 1024
int wki_sig_sign_seeded(const char *alg, const uint8_t *sk, int sk_len,
                        const uint8_t *msg, int msg_len, const uint8_t *seed, int seed_len,
                        uint8_t *sig, int sig_cap, int *sig_len);

/* 0 when the signature is genuine. */
int wki_sig_verify(const char *alg, const uint8_t *pk, int pk_len, const uint8_t *msg, int msg_len, const uint8_t *sig, int sig_len);

#pragma GCC visibility pop

#ifdef __cplusplus
}
#endif

#endif /* WALLETKEYS_IOS_H */
