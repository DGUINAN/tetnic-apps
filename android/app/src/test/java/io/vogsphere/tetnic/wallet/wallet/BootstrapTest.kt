package io.vogsphere.tetnic.wallet.wallet

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.math.BigInteger
import java.security.KeyFactory
import java.security.PrivateKey
import java.security.PublicKey
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import java.security.spec.ECPrivateKeySpec
import java.security.spec.ECParameterSpec
import java.security.spec.X509EncodedKeySpec
import java.util.Base64

/**
 * Genesis phone bootstrap (plan §3) — JVM unit test with a fixed test key.
 * The canonical bytes are deterministic; ECDSA sigs are randomized, so the test verifies the canonical bytes
 * exactly and verifies the signature against the test public key.
 */
class BootstrapTest {

    // Test key (same as docs/approvals-vectors.json — TEST KEY ONLY, never a real key)
    private val testPrivateScalarHex = "c9afa9d845ba75166b5c215767b1d6934e50c3db36e89b127b8a622b120f6721"
    private val testPubkeySpkiB64 = "MFkwEwYHKoZIzj0CAQYIKoZIzj0DAQcDQgAEYP7UuiVanTHJYet0xjVtaMBJuJI7Yfps5mliLmDyn7Z5A/4QCLi8maQa6elWKLxk8vGyDC1+n1F3o8KU1EYimQ=="

    private fun testPrivateKey(): PrivateKey {
        val scalar = BigInteger(testPrivateScalarHex, 16)
        val kpg = java.security.KeyPairGenerator.getInstance("EC")
        kpg.initialize(ECGenParameterSpec("secp256r1"))
        val paramSpec = (kpg.generateKeyPair().public as java.security.interfaces.ECPublicKey).params
        val spec = ECPrivateKeySpec(scalar, paramSpec)
        return KeyFactory.getInstance("EC").generatePrivate(spec)
    }

    private fun testPublicKey(): PublicKey {
        val spec = X509EncodedKeySpec(Base64.getDecoder().decode(testPubkeySpkiB64))
        return KeyFactory.getInstance("EC").generatePublic(spec)
    }

    @Test fun parseQrExtractsFields() {
        val uri = "tetnic-bootstrap://v1?chain=abc123&k=https%3A%2F%2Fhal.tail1234.ts.net%2Fkeychain&s=deadbeef&u=https%3A%2F%2Fhal.tail1234.ts.net"
        val qr = Bootstrap.parseQr(uri)
        assertNotNull(qr)
        assertEquals("abc123", qr!!.chain)
        assertEquals("https://hal.tail1234.ts.net/keychain", qr.keychainUrl)
        assertEquals("deadbeef", qr.secret)
        assertEquals("https://hal.tail1234.ts.net", qr.endpoints)
    }

    @Test fun parseQrRejectsBadScheme() {
        assertEquals(null, Bootstrap.parseQr("https://hal.tail1234.ts.net/?chain=abc"))
        assertEquals(null, Bootstrap.parseQr("tetnic-bootstrap://v1"))
    }

    // ---- Two kinds share the scheme (Claude). Same payload shapes as the tetnic ----

    @Test fun parseQrAcceptsAdminKindWithSecret() {
        // An ADMIN QR carries chain + k + s + u. The presence of s makes it ADMIN; the secret is what enrolment consumes.
        val uri = "tetnic-bootstrap://v1?chain=e874ed9fe7b807a7ad24e6e351681bc5c9aba324c360f5d8d00b38becabcc0d4" +
                "&k=https%3A%2F%2Fhal.tail1234.ts.net" +
                "&s=00112233445566778899aabbccddeeff00112233445566778899aabbccddeeff" +
                "&u=https%3A%2F%2Fhal.tail1234.ts.net"
        val qr = Bootstrap.parseQr(uri)
        assertNotNull(qr)
        assertEquals(Bootstrap.QrKind.ADMIN, qr!!.kind)
        assertEquals("e874ed9fe7b807a7ad24e6e351681bc5c9aba324c360f5d8d00b38becabcc0d4", qr.chain)
        assertEquals("https://hal.tail1234.ts.net", qr.keychainUrl)
        assertEquals("00112233445566778899aabbccddeeff00112233445566778899aabbccddeeff", qr.secret)
        assertEquals("https://hal.tail1234.ts.net", qr.endpoints)
    }

    @Test fun parseQrAcceptsPairKindWithoutSecret() {
        // A PAIR QR carries chain + k + u and NO s — the shareable identity of a tetnic, meant to be shared.
        val uri = "tetnic-bootstrap://v1?chain=e874ed9fe7b807a7ad24e6e351681bc5c9aba324c360f5d8d00b38becabcc0d4" +
                "&k=https%3A%2F%2Fhal.tail1234.ts.net" +
                "&u=https%3A%2F%2Fhal.tail1234.ts.net"
        val qr = Bootstrap.parseQr(uri)
        assertNotNull(qr)
        assertEquals(Bootstrap.QrKind.PAIR, qr!!.kind)
        assertEquals("e874ed9fe7b807a7ad24e6e351681bc5c9aba324c360f5d8d00b38becabcc0d4", qr.chain)
        assertEquals("https://hal.tail1234.ts.net", qr.keychainUrl)
        assertEquals(null, qr.secret)
        assertEquals("https://hal.tail1234.ts.net", qr.endpoints)
    }

    @Test fun parseQrPairFailsClosedWithoutEndpoints() {
        // A pair QR with no endpoints has nothing to add and nothing to verify against — fail closed, never fall back.
        val uri = "tetnic-bootstrap://v1?chain=e874ed9fe7b807a7ad24e6e351681bc5c9aba324c360f5d8d00b38becabcc0d4" +
                "&k=https%3A%2F%2Fhal.tail1234.ts.net"
        assertEquals(null, Bootstrap.parseQr(uri))
    }

    @Test fun requireAdminSecretYieldsSecretForAdminAndRefusesPair() {
        // The gate that makes "a PAIR code can never enrol" structural.
        val admin = Bootstrap.parseQr(
            "tetnic-bootstrap://v1?chain=e874ed9fe7b807a7ad24e6e351681bc5c9aba324c360f5d8d00b38becabcc0d4" +
                    "&k=https%3A%2F%2Fhal.tail1234.ts.net&s=deadbeef&u=https%3A%2F%2Fhal.tail1234.ts.net")!!
        assertEquals(Bootstrap.QrKind.ADMIN, admin.kind)
        assertEquals("deadbeef", Bootstrap.requireAdminSecret(admin))

        val pair = Bootstrap.parseQr(
            "tetnic-bootstrap://v1?chain=e874ed9fe7b807a7ad24e6e351681bc5c9aba324c360f5d8d00b38becabcc0d4" +
                    "&k=https%3A%2F%2Fhal.tail1234.ts.net&u=https%3A%2F%2Fhal.tail1234.ts.net")!!
        assertEquals(Bootstrap.QrKind.PAIR, pair.kind)
        try {
            Bootstrap.requireAdminSecret(pair)
            fail("a PAIR QR must never yield a secret for enrolment")
        } catch (e: IllegalArgumentException) {
            assertTrue("the refusal must say a PAIR cannot enrol", e.message!!.lowercase().contains("pair"))
        }
    }

    @Test fun pairTetnicEntryMapsChainAndEndpointsAndStartsWithEmptyToken() {
        // "Add this tetnic": chain becomes the keychain root, the primary endpoint becomes the url, the token is the user's.
        val pair = Bootstrap.parseQr(
            "tetnic-bootstrap://v1?chain=e874ed9fe7b807a7ad24e6e351681bc5c9aba324c360f5d8d00b38becabcc0d4" +
                    "&k=https%3A%2F%2Fhal.tail1234.ts.net&u=https%3A%2F%2Fhal.tail1234.ts.net")!!
        val entry = Bootstrap.pairTetnicEntry(pair, token = "my-access-token", nowMillis = 1796532000000L)
        assertEquals("tetnic-1796532000000", entry.id)
        assertEquals("https://hal.tail1234.ts.net", entry.url)
        assertEquals("e874ed9fe7b807a7ad24e6e351681bc5c9aba324c360f5d8d00b38becabcc0d4", entry.keychainRoot)
        assertEquals("my-access-token", entry.token)
    }

    @Test fun pairTetnicEntryRefusesAdminQr() {
        // An ADMIN QR enrols; it is not added as a tetnic.
        val admin = Bootstrap.parseQr(
            "tetnic-bootstrap://v1?chain=e874ed9fe7b807a7ad24e6e351681bc5c9aba324c360f5d8d00b38becabcc0d4" +
                    "&k=https%3A%2F%2Fhal.tail1234.ts.net&s=deadbeef&u=https%3A%2F%2Fhal.tail1234.ts.net")!!
        try {
            Bootstrap.pairTetnicEntry(admin, "t")
            fail("an ADMIN QR enrols; it is not added as a tetnic")
        } catch (e: IllegalArgumentException) { /* ok */ }
    }

    @Test fun twoEndpointUgivesFirstEndpointAsUrlForPair() {
        // The genesis CLI writes k = endpoints[0] and u = all endpoints joined by spaces. The saved tetnic url is
        // ONE address — k when present (Claude) — not the whole u list.
        val pair = Bootstrap.parseQr(
            "tetnic-bootstrap://v1?chain=e874ed9fe7b807a7ad24e6e351681bc5c9aba324c360f5d8d00b38becabcc0d4" +
                    "&k=https%3A%2F%2Fhal.tail1234.ts.net" +
                    "&u=https%3A%2F%2Fhal.tail1234.ts.net%20https%3A%2F%2Fe2.tail1234.ts.net")!!
        assertEquals(Bootstrap.QrKind.PAIR, pair.kind)
        assertEquals("https://hal.tail1234.ts.net", Bootstrap.pairTetnicEntry(pair, "t", nowMillis = 1796532000000L).url)
    }

    @Test fun pairUrlFallsBackToFirstEndpointWhenKAbsent() {
        // k absent: the first space-separated token of u is the address.
        val pair = Bootstrap.parseQr(
            "tetnic-bootstrap://v1?chain=e874ed9fe7b807a7ad24e6e351681bc5c9aba324c360f5d8d00b38becabcc0d4" +
                    "&u=https%3A%2F%2Fhal.tail1234.ts.net%20https%3A%2F%2Fe2.tail1234.ts.net")!!
        assertEquals("https://hal.tail1234.ts.net", Bootstrap.pairTetnicEntry(pair, "t").url)
    }

    @Test fun twoEndpointUgivesFirstEndpointAsUrlForAdmin() {
        // singleAddress is the PRIMARY endpoint (k = endpoints[0]): the keychain-root verification and the
        // PAIR entry use it. Claim-all walks every address of the group via allAddresses below.
        val admin = Bootstrap.parseQr(
            "tetnic-bootstrap://v1?chain=e874ed9fe7b807a7ad24e6e351681bc5c9aba324c360f5d8d00b38becabcc0d4" +
                    "&k=https%3A%2F%2Fhal.tail1234.ts.net&s=deadbeef" +
                    "&u=https%3A%2F%2Fhal.tail1234.ts.net%20https%3A%2F%2Fe2.tail1234.ts.net")!!
        assertEquals(Bootstrap.QrKind.ADMIN, admin.kind)
        assertEquals("https://hal.tail1234.ts.net", Bootstrap.singleAddress(admin))
    }

    @Test fun allAddressesListsEveryEndpointInOrder() {
        // Claude, 2026-12-16 (#3): the QR carries every address of the machine's tetnics; the phone claims
        // each one. Order kept, duplicates dropped, each normalised like singleAddress (trailing slash cut).
        val admin = Bootstrap.parseQr(
            "tetnic-bootstrap://v1?chain=e874ed9fe7b807a7ad24e6e351681bc5c9aba324c360f5d8d00b38becabcc0d4" +
                    "&k=https%3A%2F%2Fhal.tail1234.ts.net&s=deadbeef" +
                    "&u=https%3A%2F%2Fhal.tail1234.ts.net%20https%3A%2F%2Fe2.tail1234.ts.net%20https%3A%2F%2Fhal.tail1234.ts.net%2F")!!
        assertEquals(
            listOf("https://hal.tail1234.ts.net", "https://e2.tail1234.ts.net"),
            Bootstrap.allAddresses(admin),
        )
    }

    @Test fun parseQrRejectsAdminWithBlankSecret() {
        // the tetnic decides the kind by the PRESENCE of s and rejects a blank secret on an ADMIN QR. The app
        // must agree: `s=` (or whitespace) is a malformed admin QR — null — and never silently a PAIR.
        val base = "tetnic-bootstrap://v1?chain=e874ed9fe7b807a7ad24e6e351681bc5c9aba324c360f5d8d00b38becabcc0d4" +
                "&k=https%3A%2F%2Fhal.tail1234.ts.net&u=https%3A%2F%2Fhal.tail1234.ts.net"
        assertEquals(null, Bootstrap.parseQr("$base&s="))
        assertEquals(null, Bootstrap.parseQr("$base&s=%20"))
    }

    @Test fun canonicalBytesMatchSpec() {
        val chain = "abc123"
        val pubkeySha256Hex = "a".repeat(64)
        val secretHex = "deadbeef"
        val created = 1796532000L
        val bytes = Bootstrap.authCanonicalBytes(chain, pubkeySha256Hex, secretHex, created)
        assertEquals("tetnic-admin-auth-v1\n$chain\nES256\n$pubkeySha256Hex\n$secretHex\n$created\n", bytes)
    }

    @Test fun fingerprintFormatsXXXXXXXX() {
        assertEquals("ABCD-EF01", Bootstrap.fingerprint("abcdef01" + "0".repeat(56)))
    }

    @Test fun signAndVerifyWithTestKey() {
        val chain = "abc123"
        val pubkeySha256Hex = Bootstrap.sha256Hex(Base64.getDecoder().decode(testPubkeySpkiB64))
        val secretHex = "deadbeef"
        val created = 1796532000L
        val bytes = Bootstrap.authCanonicalBytes(chain, pubkeySha256Hex, secretHex, created)

        val sig = Signature.getInstance("SHA256withECDSA")
        sig.initSign(testPrivateKey())
        sig.update(bytes.toByteArray(Charsets.UTF_8))
        val signature = sig.sign()

        val verify = Signature.getInstance("SHA256withECDSA")
        verify.initVerify(testPublicKey())
        verify.update(bytes.toByteArray(Charsets.UTF_8))
        assertTrue("signature must verify", verify.verify(signature))

        val fp = Bootstrap.fingerprint(pubkeySha256Hex)
        assertTrue("fingerprint is XXXX-XXXX", fp.matches(Regex("[0-9A-F]{4}-[0-9A-F]{4}")))
    }

    @Test fun bootstrapRequestBodyHasAllFields() {
        val body = Bootstrap.bootstrapRequest("chain123", "secret456", "pubkey789", "ES256", 1796532000L, "sigabc", "Pixel 9")
        assertEquals("chain123", body.getString("chain"))
        assertEquals("secret456", body.getString("s"))
        assertEquals("pubkey789", body.getString("pubkey"))
        assertEquals("ES256", body.getString("alg"))
        assertEquals(1796532000L, body.getLong("created"))
        assertEquals("sigabc", body.getString("sig"))
        assertEquals("Pixel 9", body.getString("device_name"))
    }

    @Test fun verifyKeychainRootHashRecomputesFromRootBytes() {
        // The phone fetches root_bytes_b64 from /auth/chain-root.json, base64-decodes, sha256 -> lowercase hex,
        // and compares with the QR chain. Never use chain_id_hex for the check.
        val rootBytes = "test root bytes".toByteArray(Charsets.UTF_8)
        val rootBytesB64 = Base64.getEncoder().encodeToString(rootBytes)
        val chain = Bootstrap.sha256Hex(rootBytes)
        val fetchBytes: (String) -> ByteArray = { url ->
            assertEquals("https://hal.tail1234.ts.net/auth/chain-root.json", url)
            rootBytes
        }
        assertTrue(Bootstrap.verifyKeychainRootHash("https://hal.tail1234.ts.net", chain, fetchBytes))
        assertTrue(!Bootstrap.verifyKeychainRootHash("https://hal.tail1234.ts.net", "wrongchain", fetchBytes))
    }

    @Test fun parseChainRootResponseDecodesRootBytes() {
        // The response shape: {"chain_id_hex","root_bytes_b64","algorithm"}.
        // Never use chain_id_hex for the check.
        val rootBytes = "test root bytes".toByteArray(Charsets.UTF_8)
        val rootBytesB64 = Base64.getEncoder().encodeToString(rootBytes)
        val json = "{\"chain_id_hex\":\"wrong\",\"root_bytes_b64\":\"$rootBytesB64\",\"algorithm\":\"sha256\"}"
        val decoded = Bootstrap.parseChainRootResponse(json)
        assertEquals(rootBytes.toList(), decoded.toList())
    }

    @Test fun realVectorFixtureChainA() {
        // Real vector: fixture-chainA (Claude 2026-12-06). sha256(rootBytes) == chain_id_hex.
        val rootBytesB64 = "AQNWT0cAAAABAwAAAAAAAAABHwAFfwAAAaCNAGANrW6aPpeoeJLMluB5QhBMQ35z39ataBPRPIkVtnpbpeu8aT5hB61BYpnInaHyUQwPtM175L4hHZXSShqgoR5xKYj6/Jh4hkUZfhy9rhByBTJPqzDxu1sjnPC32oV2JAowlVUQzhv+kTq5M6CNL2+xLy+zFyT7blTPU+QmbqnUaYPCcC8KtbOr8K/LavPBnMcZfwAAAaCOAGAfXtJJBOekJBhofD9Ovst9vfuOdQk8hD/FN8YWtKddup/AGwrYUyh8/T/Y929p9gst/jGbd9Xg8Lebwnv37sKbAwrT4AqQ4llzR8f8blguIyPoKBAuh6O+t6MbL+vSMxgwHFgye8rTyZXO/Xv4zBqBSzuxdTgbOhaR9lFuUFgfWWA62ij6Db9jdYIzZv37SLAKfwAAAaCPAGCa0LYh0lOw8gi/rQ8zgZke42C34yrh7UWvM2QBM0O67zoaCqQPiBuHSi08tx458wTaiFW2u24cu1so6K2A3H/g2KYMs5D6QpslvUR3kaEAbBl66q2ByCHrjrtM0Gvhz40wLQeTLsT8imgjxQh+4BVTLEgoEIPwI8+H6IYM7O3JxqGVSOXxEzbxUXsvgTk7akeMfwAAAaCQAGDoKaEKJNQi/lIW8nCpnYNDhL96ileBjAfP+w+AHSNUWiR/VJgkIXQYxLsz2ik2ogkSHXmRSBNW+hf8AHim4k99+uOoCu0X4rVXX6yZUZcaVqJCLtonu9pgE7sa47aa9hkwi4rpD5ffHCgUONCzQee64gcTWUyiZZ0hLBy3o0+gYSDxO7+fpyMy1f2jFD4/0u8JfwAAAaCRAGCrEpJYmcHy5+AfPpICI5wxvugKK0onsnmsxxB36UnJy2AqhTDKD+2QFQVGTjo9SwoSLt9xHp76IguLRTKvMj6Q1V89UR59VBRKNEbkW63Oxgr8cpIkle5Rm/H/PfQU9YUw1+RO3Fh/m4WeLku24IS/YS8w6auFXQblwky/4A8le5Pl5W6JgBwmJ9a75kR/R1eFAQAAAAEfADDWQM16j6gtAVsWIKCU4xPcncMn7gViizyIJKyBMBsi5Dp7WVzGv+az1Xx4fKlsQ4E="
        val rootBytes = Base64.getDecoder().decode(rootBytesB64)
        val chainIdHex = Bootstrap.sha256Hex(rootBytes)
        assertEquals("288f4408c1d68ed2477389cc10c715bd3a4a7f1c5572c939efb14cbbede052fa", chainIdHex)
    }

    @Test fun realVectorLiveLabMember() {
        // Real vector from a test member
        // sha256(rootBytes) == chain_id_hex. Decoded length must be exactly 536.
        val rootBytesB64 = "AQNURVQAAAABAgAAAAAAAAABBwADZGnUbLhhAGD8O8WT5F8SACDFR4NlftbBBqzozWA329xBCeGWUuBUeB8EVhhLOWZXu/qFiGywpQCMlmOnNqdHrXEjZP/GDLhTeg31x1mDaoYk5oy1D/KScjgU3gdubvQlhr1ZZlg1fIkwaXE4HMTKMQNhWBadYcRLF/XQ+rd6Hv/mbuZG++5f7rx6gjSsbmn7viFEQu/MWd8JZGnUbLhiAWCKAkNbslkZ7tlXifBXPWM9Si+qt4bvnYwIFvrbOGvjhCq5NCgGx96PnaNlH8TWEBjrnB9PFq1FDVzHg79bYjp6Jbh9Hf936G0VN2/P5246WtPbwKwom5JwFnx+He/FTxYwjAsZUm6hvvkbCTKZ2cdf0/H+7qto0X8wnDFng7o607tT4b4j0awBf9GryjUB7LgKZGnUbLhjAmCIwLQrsh3r6Uu59ZCU9q7SA0irBCo9lwY+M1LF08Brmh8Y0s6QksS5Xlpxwvp3EgtR/O0hnYDuEushjl5OO3FBDgO/1gWbCOezP7mhvdb4XX96ifc0ExClmXtbVu+TqoUwCooNK/J8KTfFC+xyLCqTItWm+x3oeKC/1B7NFnItPLF2tZdpnsfOz1IfPLMgeGSCAQAAAAEHADB0D5B9tkGvRarDtt32zGXBfNpFRVrcTtcQc4FqOSDHlrP2JxXuLiwaFYeuamQAJRY="
        val rootBytes = Base64.getDecoder().decode(rootBytesB64)
        assertEquals(536, rootBytes.size)
        val chainIdHex = Bootstrap.sha256Hex(rootBytes)
        assertEquals("cad19b5de78be9595aa1fe017d1c7cfc65e78a14318efdde56a526740c4a9264", chainIdHex)
    }

    @Test fun realVectorNegativeTest() {
        // Negative test: flip one byte in the middle of the b64 and confirm the verifier rejects it.
        val rootBytesB64 = "AQNURVQAAAABAgAAAAAAAAABBwADZGnUbLhhAGD8O8WT5F8SACDFR4NlftbBBqzozWA329xBCeGWUuBUeB8EVhhLOWZXu/qFiGywpQCMlmOnNqdHrXEjZP/GDLhTeg31x1mDaoYk5oy1D/KScjgU3gdubvQlhr1ZZlg1fIkwaXE4HMTKMQNhWBadYcRLF/XQ+rd6Hv/mbuZG++5f7rx6gjSsbmn7viFEQu/MWd8JZGnUbLhiAWCKAkNbslkZ7tlXifBXPWM9Si+qt4bvnYwIFvrbOGvjhCq5NCgGx96PnaNlH8TWEBjrnB9PFq1FDVzHg79bYjp6Jbh9Hf936G0VN2/P5246WtPbwKwom5JwFnx+He/FTxYwjAsZUm6hvvkbCTKZ2cdf0/H+7qto0X8wnDFng7o607tT4b4j0awBf9GryjUB7LgKZGnUbLhjAmCIwLQrsh3r6Uu59ZCU9q7SA0irBCo9lwY+M1LF08Brmh8Y0s6QksS5Xlpxwvp3EgtR/O0hnYDuEushjl5OO3FBDgO/1gWbCOezP7mhvdb4XX96ifc0ExClmXtbVu+TqoUwCooNK/J8KTfFC+xyLCqTItWm+x3oeKC/1B7NFnItPLF2tZdpnsfOz1IfPLMgeGSCAQAAAAEHADB0D5B9tkGvRarDtt32zGXBfNpFRVrcTtcQc4FqOSDHlrP2JxXuLiwaFYeuamQAJRY="
        // Flip one byte in the middle (change one base64 char)
        val corrupted = rootBytesB64.substring(0, 200) + "A" + rootBytesB64.substring(201)
        val rootBytes = Base64.getDecoder().decode(corrupted)
        val chainIdHex = Bootstrap.sha256Hex(rootBytes)
        assertTrue("corrupted chain must not match", chainIdHex != "cad19b5de78be9595aa1fe017d1c7cfc65e78a14318efdde56a526740c4a9264")
    }

    @Test fun realVectorHalLabGroup() {
        // Real vector: /opt/tetnic/group/vogon.keychain (Claude 2026-12-06). sha256(rootBytes) == chain_id_hex.
        val rootBytesB64 = "AQNURVQAAAABAwAAAAAAAAABHwAFZGnUbJxBAGDIiLRmkVNm2lFFvlrGr4Ucx+CoXwxub7gkkdXYqjqXKmDtXkqa15jT8+ZCRNDfGg3P64i0QGgfkUgm3OMo3wzcs1AUuqgsaA7aDBlzEBGEMF+mjxoBJHeQ7OjM07QQl4ww5N6AtFiSHtgDtf007jFXjaZ9r2hvrK1xel60D9mYLgrryW3nj0yoetgIGxa4t0iUZGnUbJxCAWBs4tHnUIFQCMbii7unQOTyvaA0MmQntZPr4/BcDxwLKVYqc03840Tk9Ks289C9FBgNcv68p5EwJQwpNCz8Hkc21NhsUe7/a6dIiLydNImtl+59wyvyf/T92m8HUsZBQJYw28DVf7pbzjdUbCDK8CQfAZbpZhQVHIIlc596Gxs6qIHl0UTeYKIDVbHEM8HDw7yAZGnUbJxDAmBOZ+aMb7GEdIZOFydTazAt+o1+2bDsUho9k110gUzK6xySnlC/MBGv+OnMr4BEHRhaSWYzM3xuauA0CXwJ77kSkUwDmYY8/lqFyQIH+4rqkvZ84+4bYzdL736bZwJPNoEwvBip3XyKLCEkznyVhT4OIxwqryhbseUSl0hebpVIzQTGZTxArKjRzRs9DJPepB4WZGnUbJxEA2BZshoi6f5mfHn+6KJTb6VTVd0XcPXAYKqDhMpZYN2tKORa/iw+0/XhnfVMAab6zxbTCct6Cb4hPr7LUnEECqmjkqNEAl7N84n9pKoZcdSyoTceibpWi3EYDgvbDQUDnwowhNLwvFyC3ojiigDt6XT36DknzQpo3HxS9lN1o77/P7Q2DOzGYqXyCv8v5e4uQMaTZGnUbJxFBGC/H44vFa/IHEaztiW7iXnnFWUuVGMRXOjTabfhVNUO5pSyRGLtSChs4fiymmmUkAXO5d1RTFoQxCEEBJPZMfxHiF+NAfaak5ZERUl46g+G3pJLJDsOXGpfe4ITd6ouXQkwpHwAhRkJB+A5JS9sIyD3CKDtZa+nkrUtKWWTH6cc3t+zw+C1GqIWXJl4PwJoiesSAQAAAAEfADAYsEmGweLTq/u/wCBcIZs8OCJM25kEOTc2149fXsZBqkCSm4Q20Ba5srmPW2vuF44="
        val rootBytes = Base64.getDecoder().decode(rootBytesB64)
        val chainIdHex = Bootstrap.sha256Hex(rootBytes)
        assertEquals("e874ed9fe7b807a7ad24e6e351681bc5c9aba324c360f5d8d00b38becabcc0d4", chainIdHex)
    }

    @Test fun bootstrapClientPostsToAuthBootstrap() {
        var capturedUrl = ""
        var capturedBody: org.json.JSONObject? = null
        val client = BootstrapClient("https://hal.tail1234.ts.net") { url, body ->
            capturedUrl = url
            capturedBody = body
            404 to "not found"
        }
        val result = client.bootstrap("chain123", "secret456", "pubkey789", "ES256", 1796532000L, "sigabc", "Pixel 9")
        assertEquals("https://hal.tail1234.ts.net/auth/bootstrap", capturedUrl)
        assertEquals("chain123", capturedBody!!.getString("chain"))
        assertEquals("secret456", capturedBody!!.getString("s"))
        assertEquals("pubkey789", capturedBody!!.getString("pubkey"))
        assertEquals("ES256", capturedBody!!.getString("alg"))
        assertEquals(1796532000L, capturedBody!!.getLong("created"))
        assertEquals("sigabc", capturedBody!!.getString("sig"))
        assertEquals("Pixel 9", capturedBody!!.getString("device_name"))
        assertEquals(404, result.status)
    }

    // ---- The phone_token answer (Claude, 2026-12-16): parse it, store it, never show it ----

    @Test fun bootstrapAnswerParsesPhoneTokenFields() {
        val answer = "{\"ok\":true,\"proof\":\"local:1234567890abcdef\",\"fingerprint\":\"D874-5622\"," +
                "\"phone_id\":\"1234567890abcdef\",\"tetnic_id\":\"0123456789abcdef0123456789abcdef\",\"phone_token\":\"tok-xyz\"}"
        val r = BootstrapClient.parseResult(200, answer)
        assertEquals(200, r.status)
        assertEquals("1234567890abcdef", r.phoneId)
        assertEquals("0123456789abcdef0123456789abcdef", r.tetnicId)
        assertEquals("tok-xyz", r.phoneToken)
        assertEquals(null, r.errorMessage)
    }

    @Test fun bootstrapAnswerWithoutTokenFieldKeepsEnrolment() {
        // A tetnic older than build 212 answers {ok, proof, fingerprint} — no token field. Enrolment kept:
        // the claim still counts (claimReport lists it as claimed); there is just no phone_token to store.
        val r = BootstrapClient.parseResult(200, "{\"ok\":true,\"proof\":\"local:x\",\"fingerprint\":\"D874-5622\"}")
        assertEquals(null, r.phoneToken)
        assertEquals(null, r.errorMessage)
    }

    @Test fun bootstrapRefusalShowsCodeAndErrorNotRawBody() {
        // A refusal: parseResult keeps the code and the server's error text, never the raw body (which
        // could carry a phone_token). claimReport turns this into the address's failure clause.
        val r = BootstrapClient.parseResult(403, "{\"ok\":false,\"error\":\"bootstrap secret does not match the recorded commitment\"}")
        assertEquals(null, r.phoneToken)
        assertEquals("bootstrap secret does not match the recorded commitment", r.errorMessage)
    }

    @Test fun claimReportNamesTheTetnicForAClaimedAnswer() {
        // Claude, 2026-12-16 (#3): "administrator of <tetnic>" for each claimed address.
        assertEquals("administrator of https://hal.tail1234.ts.net",
            Bootstrap.claimReport(listOf(Bootstrap.Claim.Claimed("https://hal.tail1234.ts.net"))))
    }

    @Test fun claimReportSeparatesClaimedFromUnreachable() {
        // Claude, 2026-12-16 (#3), verbatim shape: "administrator of 45001, 45002; 45003 can't be reached,
        // scan again later". One that fails must not stop the others, and a failure never hides the rest.
        val report = Bootstrap.claimReport(
            listOf(
                Bootstrap.Claim.Claimed("http://10.0.2.2:45001"),
                Bootstrap.Claim.Claimed("http://10.0.2.2:45002"),
                Bootstrap.Claim.Failed("http://10.0.2.2:45003", "can't be reached, scan again later"),
            )
        )
        assertEquals(
            "administrator of http://10.0.2.2:45001, http://10.0.2.2:45002; " +
                "http://10.0.2.2:45003 can't be reached, scan again later",
            report,
        )
    }

    @Test fun answerWithPhoneTokenLeaksNoPieceOfItOnTheScreen() {
        // Claude, 2026-12-16: "an answer with a phone_token leaves no piece of the token in any text on
        // the screen." The screen's answer-derived text is the status line; the fingerprint comes from
        // the pubkey, not the answer. Check the whole token and every 4-char window against both.
        val token = "f1e2d3c4b5a697887766554433221100f"
        val answer = "{\"ok\":true,\"proof\":\"local:abc\",\"fingerprint\":\"D874-5622\",\"phone_id\":\"ph1\"," +
                "\"tetnic_id\":\"0123456789abcdef0123456789abcdef\",\"phone_token\":\"$token\"}"
        val r = BootstrapClient.parseResult(200, answer)
        assertEquals(token, r.phoneToken) // the client carries it — for storage, encrypted, never on screen
        // The screen renders claimReport over each address's Claim; the fingerprint comes from the pubkey,
        // not the answer. Check the whole token and every 4-char window.
        val claim = if (r.status in 200..299 && r.errorMessage == null)
            Bootstrap.Claim.Claimed("https://hal.tail1234.ts.net")
        else
            Bootstrap.Claim.Failed("https://hal.tail1234.ts.net", r.errorMessage ?: "the server refused the request")
        val screenTexts = listOf(
            Bootstrap.claimReport(listOf(claim)),
            Bootstrap.fingerprint(Bootstrap.sha256Hex("test pubkey".toByteArray(Charsets.UTF_8))),
        )
        for (text in screenTexts) {
            assertFalse("the whole token must not appear on screen", text.contains(token))
            for (i in 0 until token.length - 3) {
                val piece = token.substring(i, i + 4)
                assertFalse("no 4-char piece of the token may appear on screen ('$piece' in '$text')",
                    text.contains(piece))
            }
        }
    }

    @Test fun claimReportNamesAClaimedAddressWhoseTokenCouldNotBeKept() {
        // Claude, 2026-12-16, point 1: a storing failure after a succeeded claim gets its own text, and the
        // address still counts as claimed — it is named as an administrator, with the note.
        val report = Bootstrap.claimReport(
            listOf(Bootstrap.Claim.ClaimedTokenNotKept("http://10.0.2.2:45001", "Caller-provided IV not permitted"))
        )
        assertEquals(
            "administrator of http://10.0.2.2:45001, but the phone could not keep its token: Caller-provided IV not permitted",
            report,
        )
    }

    @Test fun aClaimWhoseTokenCouldNotBeKeptStillCountsAsClaimed() {
        // point 1: the fingerprint and onDone follow once at least one tetnic really enrolled; a claim whose
        // token could not be kept still counts. A plain failure does not.
        assertTrue(Bootstrap.anyClaimed(listOf(Bootstrap.Claim.Claimed("a"))))
        assertTrue(Bootstrap.anyClaimed(listOf(Bootstrap.Claim.ClaimedTokenNotKept("a", "x"))))
        assertFalse(Bootstrap.anyClaimed(listOf(Bootstrap.Claim.Failed("a", "x"))))
        assertFalse(Bootstrap.anyClaimed(emptyList()))
    }

    @Test fun aCodeThatRanOutIsSaidPlainly() {
        assertEquals("This code was used already or has run out. Ask for a new one.",
            Bootstrap.plainReason("this member has no open admin QR; run the admin-QR command on its machine for a new one"))
        assertEquals("something new.", Bootstrap.plainReason("something new"))
    }

    @Test fun aCodeIsFoundInAMessage() {
        assertEquals("tetnic-bootstrap://v1?chain=ab&u=x", Bootstrap.findCode("Marvin, ai-3:\ntetnic-bootstrap://v1?chain=ab&u=x\n48 hours"))
        assertEquals(null, Bootstrap.findCode("hello"))
    }
}
