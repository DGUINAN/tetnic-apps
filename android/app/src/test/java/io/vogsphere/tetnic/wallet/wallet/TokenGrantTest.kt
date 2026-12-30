package io.vogsphere.tetnic.wallet.wallet

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The pure half of the token-grant chain (Claude, 2026-12-17). The own-request check is the security gate —
 * the phone must only ever sign the approval it just asked for, never a stranger's pending one — so it is
 * pinned here against the exact view shape PhoneRoutes returns (purpose "token-grant", details_json a string
 * carrying the requested name and roles). The entry name (point 5) is pinned too: a tailnet host gives its
 * first label, a bare address keeps host and port so the members of one machine stay distinct.
 */
class TokenGrantTest {

    /** A view exactly as GET /auth/approvals/{id} returns it for the phone's own request. */
    private fun ownView(id: String, name: String, roles: List<String> = TokenGrant.ROLES): JSONObject {
        val details = JSONObject().put("name", name).put("roles", JSONArray(roles)).put("reason", TokenGrant.REASON)
        return JSONObject()
            .put("id", id)
            .put("purpose", "token-grant")
            .put("details_json", details.toString())
    }

    @Test
    fun tokenRequestCarriesNameRolesAndReason() {
        val req = TokenGrant.tokenRequest("Pixel 8")
        assertEquals("Pixel 8", req.optString("name"))
        assertEquals(TokenGrant.ROLES, (0 until req.getJSONArray("roles").length()).map { req.getJSONArray("roles").getString(it) })
        assertEquals(TokenGrant.REASON, req.optString("reason"))
    }

    @Test
    fun ownRequestIsAccepted() {
        assertTrue(TokenGrant.isOwnRequest(ownView("appr-1", "Pixel 8"), "appr-1", "Pixel 8"))
    }

    @Test
    fun aDifferentApprovalIdIsRefused() {
        assertFalse(TokenGrant.isOwnRequest(ownView("appr-1", "Pixel 8"), "appr-2", "Pixel 8"))
    }

    @Test
    fun aLoginPurposeIsRefused() {
        val view = ownView("appr-1", "Pixel 8").put("purpose", "login")
        assertFalse(TokenGrant.isOwnRequest(view, "appr-1", "Pixel 8"))
    }

    @Test
    fun aDifferentNameIsRefused() {
        assertFalse(TokenGrant.isOwnRequest(ownView("appr-1", "Galaxy S24"), "appr-1", "Pixel 8"))
    }

    @Test
    fun differentRolesAreRefused() {
        assertFalse(TokenGrant.isOwnRequest(ownView("appr-1", "Pixel 8", listOf("read")), "appr-1", "Pixel 8"))
    }

    @Test
    fun anExtraRoleIsRefused() {
        assertFalse(TokenGrant.isOwnRequest(ownView("appr-1", "Pixel 8", listOf("exchange", "read")), "appr-1", "Pixel 8"))
    }

    @Test
    fun rolesAreComparedAsASetNotByOrder() {
        // The check must not be brittle about ordering: same roles in a different order is still my request.
        val view = ownView("appr-1", "Pixel 8", listOf("read", "exchange"))
        assertTrue(TokenGrant.isOwnRequest(view, "appr-1", "Pixel 8", listOf("exchange", "read")))
    }

    @Test
    fun aMissingDetailsJsonIsRefused() {
        val view = JSONObject().put("id", "appr-1").put("purpose", "token-grant")
        assertFalse(TokenGrant.isOwnRequest(view, "appr-1", "Pixel 8"))
    }

    @Test
    fun malformedDetailsJsonIsRefused() {
        val view = JSONObject().put("id", "appr-1").put("purpose", "token-grant").put("details_json", "not-json")
        assertFalse(TokenGrant.isOwnRequest(view, "appr-1", "Pixel 8"))
    }

    @Test
    fun hostShortNameUsesTheFirstLabel() {
        assertEquals("amd5900", TokenGrant.hostShortName("https://amd5900.example-net.ts.net:10000"))
        assertEquals("server-1", TokenGrant.hostShortName("https://server-1.example-net.ts.net:10000"))
    }

    @Test
    fun hostShortNameKeepsHostAndPortForABareAddress() {
        // A trial group on one machine: host and port keep the three members distinct.
        assertEquals("127.0.0.1:45001", TokenGrant.hostShortName("http://127.0.0.1:45001"))
        assertEquals("127.0.0.1:45002", TokenGrant.hostShortName("http://127.0.0.1:45002"))
    }

    @Test
    fun hostShortNameFallsBackForAnEmptyUrl() {
        assertEquals("Tetnic", TokenGrant.hostShortName(""))
    }

    @Test
    fun hostShortNameKeepsHostAndPortForAnAddressOfNumbersAndDots() {
        // Claude, 2026-12-17, repair 3: an address made of numbers and dots is an address, not a hostname —
        // the first label would be "10". Host and port together.
        assertEquals("10.0.2.2:45001", TokenGrant.hostShortName("http://10.0.2.2:45001"))
    }

    @Test fun theKeyCarriesThePersonAndAlwaysThePhone() {
        assertEquals("Daniel on HONOR X", TokenGrant.keyName("  Daniel\n", "HONOR X"))
        assertEquals("HONOR X", TokenGrant.keyName("  ", "HONOR X"))
        assertEquals("prax on HONOR X", TokenGrant.keyName("prax", "HONOR X"))
        assertTrue(TokenGrant.keyName("n".repeat(90), "m".repeat(90)).length <= 64)
    }

    @Test fun aChatSaysWhoAndWhen() {
        val utc = java.time.ZoneId.of("UTC"); val now = 1_797_465_600_000L
        fun line(at: Long) = io.vogsphere.tetnic.wallet.data.chatLine(io.vogsphere.tetnic.wallet.data.Conversation("a", "hi", "garkbit", at, emptyList()), now, utc)
        val t = java.time.Instant.ofEpochMilli(now).atZone(utc)
        assertEquals("Garkbit · " + "%02d:%02d".format(t.hour, t.minute), line(now))
        assertTrue(line(now - 86_400_000L).startsWith("Garkbit · yesterday, "))
        assertEquals("Garkbit", line(0L))
    }
}
