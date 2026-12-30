package io.vogsphere.tetnic.wallet.wallet

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Base64

class HybridApprovalTest {

    @Test
    fun canonicalBytesMatchLoginApproval() {
        val tetnicId = "tetnic-test"
        val approvalId = "approval-123"
        val nonce = "nonce-abc"
        val purpose = "login"
        val detailsJson = "{\"action\":\"login\"}"
        val decision = "approved"
        val expires = 1796532000000L

        val hybrid = HybridApproval.canonicalBytes(tetnicId, approvalId, nonce, purpose, detailsJson, decision, expires)
        val login = LoginApproval.canonicalBytes(tetnicId, approvalId, nonce, purpose, detailsJson, decision, expires)
        assertEquals(login, hybrid)
    }

    @Test
    fun hybridAnswerRequestHasBothSignatures() {
        val es256Sig = "ES256-DER-SIG-B64"
        val falconSig = "FALCON-SIG-B64"
        val nonce = "nonce-xyz"

        val req = HybridApproval.hybridAnswerRequest("phone-1", "approved", es256Sig, falconSig, nonce)
        assertTrue(req is JSONObject)
        assertEquals("phone-1", req.getString("phone_id"))
        assertEquals("approved", req.getString("decision"))
        assertEquals("ES256+Falcon-512", req.getString("alg"))
        assertEquals(es256Sig, req.getString("sig"))
        assertEquals(falconSig, req.getString("sig_falcon"))
        assertEquals(nonce, req.getString("nonce"))
    }

    @Test
    fun falconSigB64EncodesRawBytes() {
        val raw = byteArrayOf(0x01, 0x02, 0x03, 0x04)
        val b64 = HybridApproval.falconSigB64(raw)
        val decoded = Base64.getDecoder().decode(b64)
        assertTrue(decoded.contentEquals(raw))
    }

    @Test
    fun sha256HexMatchesLoginApproval() {
        val bytes = "test details".toByteArray(Charsets.UTF_8)
        val hybrid = HybridApproval.sha256Hex(bytes)
        val login = LoginApproval.sha256Hex(bytes)
        assertEquals(login, hybrid)
    }
}
