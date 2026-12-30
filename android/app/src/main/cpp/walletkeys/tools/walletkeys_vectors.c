/*
 * walletkeys_vectors.c - the wallet key derivation checked against the published vectors, with no JVM.
 *
 * Prax, 2026-12-27 (Claude's card e7904fa0ad34). The split of walletkeys_jni.c into walletkeys_core.inc plus
 * the platform glue must not move a wallet key by one byte. The vectors are the reference for that, and they
 * are the same files the app's own tests use:
 *   android/app/src/test/resources/golden/falcon-seed-keygen-vectors.json   (20 seed -> Falcon-512 pk)
 *   android/app/src/test/resources/golden/mlkem1024-acvp-keygen-vectors.json (25 seed -> ML-KEM-1024 ek, dk)
 *
 * Build (host):
 *   cc -O2 -I<liboqs-build>/include walletkeys_vectors.c <liboqs-build>/lib/liboqs.a -lpthread -o walletkeys_vectors
 * Run:
 *   ./walletkeys_vectors sig falcon-vectors.txt      # lines: <seed_hex> <pk_hex>
 *   ./walletkeys_vectors kem mlkem-vectors.txt       # lines: <seed_hex> <ek_hex> <dk_hex>
 * Exit 0 only when every vector matches.
 */
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <strings.h>
#include "walletkeys_core.inc"

#define WALLET_DOMAIN_SIG "TETNIC-WALLET-KEY-v1"
#define WALLET_DOMAIN_KEM "TETNIC-WALLET-KEY-v1-kem"

static int hexval(int c) {
    if (c >= '0' && c <= '9') return c - '0';
    if (c >= 'a' && c <= 'f') return c - 'a' + 10;
    if (c >= 'A' && c <= 'F') return c - 'A' + 10;
    return -1;
}

/** Hex to bytes; returns the number of bytes written, or -1 on a bad character. */
static int unhex(const char *s, uint8_t *out, size_t cap) {
    size_t n = 0;
    for (const char *p = s; *p && *p != '\n' && *p != '\r'; p += 2) {
        int hi = hexval(p[0]), lo = hexval(p[1]);
        if (hi < 0 || lo < 0) return -1;
        if (n >= cap) return -1;
        out[n++] = (uint8_t)((hi << 4) | lo);
    }
    return (int)n;
}

static void tohex(const uint8_t *p, size_t n, char *out) {
    for (size_t i = 0; i < n; i++) sprintf(out + 2 * i, "%02x", p[i]);
    out[2 * n] = 0;
}


/* ---- the old-against-new gate: dump the core's answers in the same format as the JVM side -------------- */

static void tohex_lower(const uint8_t *p, size_t n, char *out) {
    for (size_t i = 0; i < n; i++) sprintf(out + 2 * i, "%02x", p[i]);
    out[2 * n] = 0;
}

/* The sentences the Android glue gives for each refusal, written here independently: the gate compares two
 * separate copies of the answer, so a copy that drifts is caught. */
static const char *sig_sentence(int rc) {
    switch (rc) {
        case WK_ERR_ALG:     return "walletkeys: only Falcon-512 is supported by this library";
        case WK_ERR_NOALG:   return "liboqs: Falcon-512 not enabled";
        case WK_ERR_SEEDLEN: return "wallet seed must be 64 bytes";
        case WK_ERR_NOMEM:   return "keypair buffers: out of memory";
        case WK_ERR_SEEDNOMEM: return "wallet seed: out of memory";
        default:             return "wallet keypair failed";
    }
}
static const char *kem_sentence(int rc) {
    switch (rc) {
        case WK_ERR_ALG:     return "walletkeys: only ML-KEM-1024 is supported by kemKeypairSeeded";
        case WK_ERR_NOALG:   return "liboqs: ML-KEM-1024 not enabled";
        case WK_ERR_SEEDLEN: return "KEM seed must be 64 bytes";
        case WK_ERR_NOMEM:   return "keypair buffers: out of memory";
        case WK_ERR_SEEDNOMEM: return "KEM seed: out of memory";
        default:             return "KEM keypair failed";
    }
}

static void dump_pair(FILE *f, const char *kind, const char *tag, const uint8_t *seed, size_t seed_len, int kem) {
    uint8_t *pk = NULL, *sk = NULL; size_t pl = 0, sl = 0;
    int rc = kem ? wk_kem_keypair_seeded(kem ? WALLET_KEM_ALG : WALLET_ALG, seed, seed_len, &pk, &pl, &sk, &sl)
                 : wk_sig_keypair_seeded(WALLET_ALG, seed, seed_len, &pk, &pl, &sk, &sl);
    char *h = malloc(4 * (pl + sl) + 16);
    if (rc != WK_OK) { fprintf(f, "%s %s ERROR %d\n", kind, tag, rc); free(h); return; }
    fprintf(f, "%s %s ", kind, tag);
    tohex_lower(seed, seed_len, h); fputs(h, f); fputc(' ', f);
    tohex_lower(pk, pl, h); fputs(h, f); fputc(' ', f);
    tohex_lower(sk, sl, h); fputs(h, f); fputc('\n', f);
    free(h);
    wk_free_keypair(pk, pl, sk, sl);
}

static int dump(const char *path) {
    FILE *f = fopen(path, "w");
    if (f == NULL) { fprintf(stderr, "cannot write %s\n", path); return 2; }
    wk_init();

    /* (1) 1000 seeds from a fixed starting number: SHAKE256("TETNIC-OLDSNEW-1227" || i as 4 BE bytes || 4 zeros). */
    for (int i = 0; i < 1000; i++) {
        uint8_t in[19 + 8], seed[64];
        memcpy(in, "TETNIC-OLDSNEW-1227", 19);
        in[19] = (uint8_t)(i >> 24); in[20] = (uint8_t)(i >> 16); in[21] = (uint8_t)(i >> 8); in[22] = (uint8_t)i;
        memset(in + 23, 0, 4);
        OQS_SHA3_shake256(seed, 64, in, sizeof in);
        char tag[24]; sprintf(tag, "%d", i);
        dump_pair(f, "SIG", tag, seed, 64, 0);
        dump_pair(f, "KEM", tag, seed, 64, 1);
    }

    /* (2) the three wallet seeds of the fixed addresses: WalletSeed.derive and deriveKem of the zero entropy. */
    for (int n = 0; n <= 2; n++) {
        uint8_t in[64], seed[64];
        size_t dl = strlen(WALLET_DOMAIN_SIG);
        memcpy(in, WALLET_DOMAIN_SIG, dl); memset(in + dl, 0, 32);
        in[dl + 32] = (uint8_t)(n >> 24); in[dl + 33] = (uint8_t)(n >> 16); in[dl + 34] = (uint8_t)(n >> 8); in[dl + 35] = (uint8_t)n;
        OQS_SHA3_shake256(seed, 64, in, dl + 36);
        char tag[8]; sprintf(tag, "W%d", n);
        dump_pair(f, "SIG", tag, seed, 64, 0);

        size_t kl = strlen(WALLET_DOMAIN_KEM);
        memcpy(in, WALLET_DOMAIN_KEM, kl); memset(in + kl, 0, 32);
        in[kl + 32] = (uint8_t)(n >> 24); in[kl + 33] = (uint8_t)(n >> 16); in[kl + 34] = (uint8_t)(n >> 8); in[kl + 35] = (uint8_t)n;
        OQS_SHA3_shake256(seed, 64, in, kl + 36);
        dump_pair(f, "KEM", tag, seed, 64, 1);
    }

    /* (3) every refusal: the same bad inputs, and the sentence each one gives. */
    uint8_t good[64]; OQS_SHA3_shake256(good, 64, (const uint8_t *)"TETNIC-OLDSNEW-1227", 19);
    uint8_t *pk, *sk; size_t pl, sl; int rc;
    rc = wk_sig_keypair_seeded("Falcon-1024", good, 64, &pk, &pl, &sk, &sl); fprintf(f, "REFUSE sig-alg %s\n", sig_sentence(rc));
    rc = wk_sig_keypair_seeded("", good, 64, &pk, &pl, &sk, &sl);            fprintf(f, "REFUSE sig-alg-empty %s\n", sig_sentence(rc));
    rc = wk_sig_keypair_seeded(WALLET_ALG, good, 63, &pk, &pl, &sk, &sl);    fprintf(f, "REFUSE sig-seed-short %s\n", sig_sentence(rc));
    rc = wk_sig_keypair_seeded(WALLET_ALG, good, 65, &pk, &pl, &sk, &sl);    fprintf(f, "REFUSE sig-seed-long %s\n", sig_sentence(rc));
    rc = wk_sig_keypair_seeded(WALLET_ALG, good, 0, &pk, &pl, &sk, &sl);     fprintf(f, "REFUSE sig-seed-empty %s\n", sig_sentence(rc));
    rc = wk_kem_keypair_seeded("ML-KEM-768", good, 64, &pk, &pl, &sk, &sl);  fprintf(f, "REFUSE kem-alg %s\n", kem_sentence(rc));
    rc = wk_kem_keypair_seeded("Falcon-512", good, 64, &pk, &pl, &sk, &sl);  fprintf(f, "REFUSE kem-alg-sig %s\n", kem_sentence(rc));
    rc = wk_kem_keypair_seeded(WALLET_KEM_ALG, good, 63, &pk, &pl, &sk, &sl);fprintf(f, "REFUSE kem-seed-short %s\n", kem_sentence(rc));
    rc = wk_kem_keypair_seeded(WALLET_KEM_ALG, good, 65, &pk, &pl, &sk, &sl);fprintf(f, "REFUSE kem-seed-long %s\n", kem_sentence(rc));
    rc = wk_kem_keypair_seeded(WALLET_KEM_ALG, good, 0, &pk, &pl, &sk, &sl); fprintf(f, "REFUSE kem-seed-empty %s\n", kem_sentence(rc));

    fclose(f);
    printf("dumped to %s\n", path);
    return 0;
}

int main(int argc, char **argv) {
    if (argc >= 3 && strcmp(argv[1], "dump") == 0) return dump(argv[2]);
    if (argc < 3) { fprintf(stderr, "usage: %s sig|kem <vectors.txt> | dump <out.txt>\n", argv[0]); return 2; }
    int kem = strcmp(argv[1], "kem") == 0;
    FILE *f = fopen(argv[2], "r");
    if (f == NULL) { fprintf(stderr, "cannot read %s\n", argv[2]); return 2; }

    wk_init();
    char line[200000];
    int n = 0, bad = 0;
    while (fgets(line, sizeof line, f)) {
        if (line[0] == 0 || line[0] == '\n') continue;
        char *seed_s = strtok(line, " \t\n");
        char *pk_s = strtok(NULL, " \t\n");
        char *sk_s = strtok(NULL, " \t\n");
        if (seed_s == NULL || pk_s == NULL) continue;
        uint8_t seed[64];
        if (unhex(seed_s, seed, sizeof seed) != 64) { printf("FAIL vector %d: the seed is not 64 bytes\n", n); bad++; n++; continue; }

        uint8_t *pk = NULL, *sk = NULL;
        size_t pk_len = 0, sk_len = 0;
        int rc = kem ? wk_kem_keypair_seeded(WALLET_KEM_ALG, seed, 64, &pk, &pk_len, &sk, &sk_len)
                     : wk_sig_keypair_seeded(WALLET_ALG, seed, 64, &pk, &pk_len, &sk, &sk_len);
        if (rc != WK_OK) { printf("FAIL vector %d: rc %d\n", n, rc); bad++; n++; continue; }

        char *hex = malloc(4 * pk_len + 8);
        tohex(pk, pk_len, hex);
        int ok = strcasecmp(hex, pk_s) == 0;
        if (kem && sk_s != NULL) {
            char *h2 = malloc(4 * sk_len + 8);
            tohex(sk, sk_len, h2);
            ok = ok && strcasecmp(h2, sk_s) == 0;
            free(h2);
        }
        if (!ok) { printf("FAIL vector %d: the key is not the vector's key\n", n); bad++; }
        free(hex);
        wk_free_keypair(pk, pk_len, sk, sk_len);
        n++;
    }
    fclose(f);
    printf("%s: %d vectors, %d bad\n", kem ? "ML-KEM-1024" : "Falcon-512", n, bad);
    return bad == 0 && n > 0 ? 0 : 1;
}
