package io.vogsphere.tetnic.wallet.wallet

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Admin login approval (plan §3) — JVM unit test. */
class LoginApprovalTest {

    @Test fun parseQrExtractsFields() {
        val uri = "tetnic-approve:v1?u=https%3A%2F%2Fhal.tail1234.ts.net&a=a1b2c3d4e5f60718293a4b5c6d7e8f90&n=ffeeddccbbaa99887766554433221100"
        val qr = LoginApproval.parseQr(uri)
        assertNotNull(qr)
        assertEquals("https://hal.tail1234.ts.net", qr!!.baseUrl)
        assertEquals("a1b2c3d4e5f60718293a4b5c6d7e8f90", qr.approvalId)
        assertEquals("ffeeddccbbaa99887766554433221100", qr.nonce)
    }

    @Test fun parseQrRejectsBadScheme() {
        assertEquals(null, LoginApproval.parseQr("https://hal.tail1234.ts.net/?a=abc"))
        assertEquals(null, LoginApproval.parseQr("tetnic-approve:v1"))
    }

    @Test fun canonicalBytesMatchSpec() {
        val tetnicId = "0123456789abcdef0123456789abcdef"
        val approvalId = "a1b2c3d4e5f60718293a4b5c6d7e8f90"
        val nonce = "ffeeddccbbaa99887766554433221100"
        val purpose = "login"
        val details = "{\"surface\":\"admin\",\"ip\":\"100.64.0.7\",\"browser\":\"Firefox/140\",\"forwarded_for\":null}"
        val decision = "approved"
        val expires = 1796520000000L
        val bytes = LoginApproval.canonicalBytes(tetnicId, approvalId, nonce, purpose, details, decision, expires)
        val sha256 = LoginApproval.sha256Hex(details.toByteArray(Charsets.UTF_8))
        // Server's PhoneApprovals.approvalBytes joins 8 parts with "\n" and appends NOTHING (review point C).
        val expected = "tetnic-approval-v1\n$tetnicId\n$approvalId\n$nonce\n$purpose\n$sha256\n$decision\n$expires"
        assertEquals(expected, bytes)
    }

    @Test fun answerRequestBodyHasAllFields() {
        val body = LoginApproval.answerRequest("phone123", "approved", "ES256", "sigabc", "ffeeddccbbaa99887766554433221100")
        assertEquals("phone123", body.getString("phone_id"))
        assertEquals("approved", body.getString("decision"))
        assertEquals("ES256", body.getString("alg"))
        assertEquals("sigabc", body.getString("sig"))
        assertEquals("ffeeddccbbaa99887766554433221100", body.getString("nonce"))
    }

    @Test fun canonicalBytesMatchSharedVector() {
        // docs/approvals-vectors.json — approval canonical bytes (shared test vector)
        val tetnicId = "0123456789abcdef0123456789abcdef"
        val approvalId = "a1b2c3d4e5f60718293a4b5c6d7e8f90"
        val nonce = "ffeeddccbbaa99887766554433221100"
        val purpose = "login"
        val details = "{\"surface\":\"admin\",\"ip\":\"100.64.0.7\",\"browser\":\"Firefox/140\",\"forwarded_for\":null}"
        val decision = "approved"
        val expires = 1796520000000L
        val bytes = LoginApproval.canonicalBytes(tetnicId, approvalId, nonce, purpose, details, decision, expires)
        // Server form (PhoneApprovals.approvalBytes, review point C): 8 parts joined with "\n", no trailing newline.
        val expected = "tetnic-approval-v1\n0123456789abcdef0123456789abcdef\na1b2c3d4e5f60718293a4b5c6d7e8f90\nffeeddccbbaa99887766554433221100\nlogin\n8799a0a8e9b9385c09746dc69ec25778830da6bb26998beb0fa76ae56413c04b\napproved\n1796520000000"
        assertEquals(expected, bytes)
    }

    @Test
    fun theSecureAddressThisPhoneKnowsIsAskedFirst() {
        val known = setOf("https://a.ts.net:10000", "http://10.0.0.5:40001")
        assertEquals("https://a.ts.net:10000", LoginApproval.addressOf("http://a.ts.net:10000") { it in known })
        assertEquals("http://10.0.0.5:40001", LoginApproval.addressOf("http://10.0.0.5:40001") { it in known })
        assertNull(LoginApproval.addressOf("http://b.ts.net") { it in known })
        // never from secure to open
        assertNull(LoginApproval.addressOf("https://10.0.0.5:40001") { it in known })
    }
}
