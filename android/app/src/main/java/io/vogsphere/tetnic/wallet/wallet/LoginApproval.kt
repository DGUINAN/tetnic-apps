package io.vogsphere.tetnic.wallet.wallet

import org.json.JSONObject
import java.net.URLDecoder
import java.security.MessageDigest

/**
 * Admin login approval (plan §3, 2026-12-06). The phone signs a LOGIN approval ONLY when it came from a QR
 * the operator scanned on the screen (approval id + nonce from the tetnic-approve:v1 QR). Never offer approve
 * for a login that merely appears in a pending list; strangers on the funnel can create those.
 *
 * Canonical bytes (UTF-8, newline separated, NO trailing newline — review point C, Claude 2026-12-16):
 *   tetnic-approval-v1\n<tetnic id>\n<approval id>\n<nonce>\n<purpose>\n<sha256 hex of details JSON>\n<approved|denied>\n<expires epoch ms>
 * The server's PhoneApprovals.approvalBytes joins exactly these 8 parts with "\n" and appends nothing;
 * a trailing newline here made every signature be refused. details_json is signed EXACTLY as the GET
 * served it (never re-serialised); it is parsed only for showing.
 */
object LoginApproval {

    /** A parsed tetnic-approve:v1 QR. */
    data class Qr(val baseUrl: String, val approvalId: String, val nonce: String)

    /**
     * The address to answer the page at: the one this phone holds a pass for. A page behind a secure port said http in its code
     * (2026-12-20), and the phone never reached it; so the secure form of the same address is tried first, never the other way.
     */
    fun addressOf(codeUrl: String, knows: (String) -> Boolean): String? =
        (if (codeUrl.startsWith("http://")) listOf("https://" + codeUrl.removePrefix("http://"), codeUrl) else listOf(codeUrl)).firstOrNull(knows)

    /** Parse a tetnic-approve:v1 URI. Returns null if the scheme or required fields are missing. */
    fun parseQr(uri: String): Qr? {
        if (!uri.startsWith("tetnic-approve:v1?")) return null
        val q = uri.substringAfter('?', "")
        if (q.isEmpty()) return null
        val params = q.split('&').mapNotNull {
            val eq = it.indexOf('=')
            if (eq < 0) null else it.substring(0, eq) to it.substring(eq + 1)
        }.toMap()
        val baseUrl = params["u"]?.let { URLDecoder.decode(it, "UTF-8") } ?: return null
        val approvalId = params["a"]?.let { URLDecoder.decode(it, "UTF-8") } ?: return null
        val nonce = params["n"]?.let { URLDecoder.decode(it, "UTF-8") } ?: return null
        if (baseUrl.isEmpty() || approvalId.isEmpty() || nonce.isEmpty()) return null
        return Qr(baseUrl, approvalId, nonce)
    }

    /** Canonical bytes the phone signs. Exactly tetnic-approval-v1 (8 parts, no trailing newline). */
    fun canonicalBytes(tetnicId: String, approvalId: String, nonce: String, purpose: String,
                       detailsJson: String, decision: String, expiresEpochMs: Long): String =
        "tetnic-approval-v1\n$tetnicId\n$approvalId\n$nonce\n$purpose\n${sha256Hex(detailsJson.toByteArray(Charsets.UTF_8))}\n$decision\n$expiresEpochMs"

    /** sha256 hex of [bytes]. */
    fun sha256Hex(bytes: ByteArray): String {
        val d = MessageDigest.getInstance("SHA-256").digest(bytes)
        return d.joinToString("") { "%02x".format(it) }
    }

    /** POST /auth/approvals/<id>/answer body. */
    fun answerRequest(phoneId: String, decision: String, alg: String, sig: String, nonce: String): JSONObject =
        JSONObject().apply {
            put("phone_id", phoneId)
            put("decision", decision)
            put("alg", alg)
            put("sig", sig)
            put("nonce", nonce)
        }
}
