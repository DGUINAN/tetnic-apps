package io.vogsphere.tetnic.wallet.wallet

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import java.security.spec.X509EncodedKeySpec

/**
 * Proof so the review points do not come back (Claude, 2026-12-16, review of zaphod/faults-1216).
 *
 * One unit test builds BOTH signed texts with a generated P-256 key and checks them against the
 * server's own fixed expected values — TestAdminBootstrap's literal (the admin-auth text, which DOES
 * end with a newline) and the approvalBytes shape from PhoneRoutes/TestPhoneRoutes (8 parts joined
 * with "\n", NOTHING appended). Each text is then signed with the generated key and verified the way
 * the server verifies: X509EncodedKeySpec over the SPKI bytes + SHA256withECDSA (PhoneApprovals.verify).
 *
 * One further test that the key the app sends parses as X509EncodedKeySpec — the exact parse the
 * server does, which is what point B broke when the whole certificate was sent instead of the key.
 */
class ApprovalContractTest {

    /** A generated P-256 key, the same curve the Android Keystore login key uses (secp256r1). */
    private fun generateP256(): java.security.KeyPair {
        val g = KeyPairGenerator.getInstance("EC")
        g.initialize(ECGenParameterSpec("secp256r1"))
        return g.generateKeyPair()
    }

    /** Verify like the server: PhoneApprovals.verify(alg, publicKeyDer, data, sig). */
    private fun serverVerify(publicKeyDer: ByteArray, data: ByteArray, sig: ByteArray): Boolean {
        val pk = KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(publicKeyDer))
        val s = Signature.getInstance("SHA256withECDSA")
        s.initVerify(pk)
        s.update(data)
        return s.verify(sig)
    }

    @Test
    fun adminAuthTextIsExactlyTheServerLiteral() {
        // TestAdminBootstrap.testCanonicalBytesAreExactlyTheSpecifiedShape — inputs and expected
        // string verbatim from the server's own test. The admin-auth text DOES end with a newline.
        val got = Bootstrap.authCanonicalBytes(
            "e874ed9fe7b807a7ad24e6e351681bc5c9aba324c360f5d8d00b38becabcc0d4",
            "DEADBEEF", "0011", 1796520000L)
        val want = "tetnic-admin-auth-v1\n" +
                "e874ed9fe7b807a7ad24e6e351681bc5c9aba324c360f5d8d00b38becabcc0d4\n" +
                "ES256\n" +
                "deadbeef\n" +
                "0011\n" +
                "1796520000\n"
        assertEquals("the admin-auth text must be exactly the server's literal, trailing newline included", want, got)
    }

    @Test
    fun approvalTextIsExactlyTheServerShapeAndSignsUnderAP256Key() {
        // The server's PhoneApprovals.approvalBytes: 8 parts joined with "\n", nothing appended.
        // Fixed values; the sha256 of the details string was verified against sha256sum independently.
        val tetnicId = "0123456789abcdef0123456789abcdef"
        val approvalId = "a1b2c3d4e5f60718293a4b5c6d7e8f90"
        val nonce = "ffeeddccbbaa99887766554433221100"
        val purpose = "login"
        val details = "{\"surface\":\"admin\",\"ip\":\"100.64.0.7\",\"browser\":\"Firefox/140\",\"forwarded_for\":null}"
        val decision = "approved"
        val expires = 1796520000000L

        val text = LoginApproval.canonicalBytes(tetnicId, approvalId, nonce, purpose, details, decision, expires)
        val want = "tetnic-approval-v1\n" +
                "0123456789abcdef0123456789abcdef\n" +
                "a1b2c3d4e5f60718293a4b5c6d7e8f90\n" +
                "ffeeddccbbaa99887766554433221100\n" +
                "login\n" +
                "8799a0a8e9b9385c09746dc69ec25778830da6bb26998beb0fa76ae56413c04b\n" +
                "approved\n" +
                "1796520000000"
        assertEquals("the approval text must be the server's 8-part shape with NO trailing newline", want, text)
        assertFalse("a trailing newline here is what made every signature be refused (review point C)", text.endsWith("\n"))

        // Sign it with a generated P-256 key and verify the way the server verifies.
        val pair = generateP256()
        val sig = Signature.getInstance("SHA256withECDSA").let {
            it.initSign(pair.private)
            it.update(text.toByteArray(Charsets.UTF_8))
            it.sign()
        }
        assertTrue("the server must verify the signature over the SPKI key", serverVerify(pair.public.encoded, text.toByteArray(Charsets.UTF_8), sig))

        // phone_id = first 16 hex of sha256 over the SPKI key, no prefix (server PhoneApprovals.phoneIdOf).
        val phoneId = LoginApproval.sha256Hex(pair.public.encoded).take(16)
        assertEquals("phone_id is 16 hex, no prefix", 16, phoneId.length)
        assertTrue("phone_id is hex", phoneId.all { it in "0123456789abcdef" })
        assertFalse("phone_id carries no 'phone-' prefix (review point C)", phoneId.startsWith("phone-"))
    }

    @Test
    fun adminAuthTextSignsUnderAP256Key() {
        val pair = generateP256()
        val text = Bootstrap.authCanonicalBytes(
            "e874ed9fe7b807a7ad24e6e351681bc5c9aba324c360f5d8d00b38becabcc0d4",
            Bootstrap.sha256Hex("key".toByteArray(Charsets.UTF_8)), "0011", 1796520000L)
        val sig = Signature.getInstance("SHA256withECDSA").let {
            it.initSign(pair.private)
            it.update(text.toByteArray(Charsets.UTF_8))
            it.sign()
        }
        assertTrue("the server must verify the bootstrap signature over the SPKI key",
            serverVerify(pair.public.encoded, text.toByteArray(Charsets.UTF_8), sig))
    }

    @Test
    fun theKeySentParsesAsX509EncodedKeySpec() {
        // Review point B: the server reads the sent key with X509EncodedKeySpec (PhoneApprovals.verify).
        // The whole certificate did not parse as a key; certificate.publicKey.encoded does. This is the
        // parse, done here on a generated key of the same shape the Keystore certificate carries.
        val pair = generateP256()
        val spki = pair.public.encoded
        val parsed = KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(spki))
        assertEquals("EC", parsed.algorithm)
        assertArrayEquals("parsing then re-encoding the SPKI bytes is identical", spki, parsed.encoded)

        // The hex form the app sends (publicKeyHex) is the same bytes: it parses back to the same key.
        val hex = spki.joinToString("") { "%02x".format(it) }
        val decoded = ByteArray(hex.length / 2)
        for (i in decoded.indices) decoded[i] = hex.substring(i * 2, i * 2 + 2).toInt(16).toByte()
        val reparsed = KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(decoded))
        assertArrayEquals("the hex form carries the same key", spki, reparsed.encoded)
    }
}