package io.vogsphere.tetnic.wallet.wallet

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * The HTTP side of the token-grant chain (Claude, 2026-12-17). One client per tetnic address, mirroring
 * [BootstrapClient]. Endpoints are on PhoneRoutes (build 212):
 *
 *   POST /auth/approvals/token        {name, roles, reason}                 -> {id, poll_secret, expires}
 *   GET  /auth/approvals/{id}         Bearer <phone_token>                  -> the approval view the phone signs
 *   POST /auth/approvals/{id}/answer  {phone_id, decision, alg, sig, nonce} -> {id, state}
 *   GET  /auth/approvals/{id}/token   X-Approval-Secret: <poll_secret>      -> {state, token, name, roles}
 *
 * A refusal's error text is surfaced; the raw body never is. The minted token and the poll secret are returned
 * to the caller (which stores the token encrypted and uses the secret only as a header) — never to a screen.
 */
class TokenGrantClient(
    private val base: String,
    private val timeoutMs: Int = 10_000,
) {
    private fun url(path: String): String = base.trimEnd('/') + path

    /** POST /auth/approvals/token. `error` is the server's text on a refusal, never the raw body. */
    fun createTokenGrant(name: String, roles: List<String> = TokenGrant.ROLES, reason: String = TokenGrant.REASON): Grant {
        val (status, body) = post(url("/auth/approvals/token"), TokenGrant.tokenRequest(name, roles, reason))
        if (status !in 200..299) return Grant(null, null, 0L, errorText(status, body))
        val o = runCatching { JSONObject(body) }.getOrNull() ?: return Grant(null, null, 0L, "the answer was not understood")
        return Grant(o.optString("id", "").ifBlank { null }, o.optString("poll_secret", "").ifBlank { null },
            o.optLong("expires", 0L), null)
    }

    /** GET /auth/approvals/{id} with the phone's token as Bearer. The view is what the phone shows and signs. */
    fun fetchApproval(id: String, phoneToken: String): Approval {
        val (status, body) = get(url("/auth/approvals/$id"), mapOf("Authorization" to "Bearer $phoneToken"))
        if (status !in 200..299) return Approval(null, errorText(status, body))
        val o = runCatching { JSONObject(body) }.getOrNull() ?: return Approval(null, "the answer was not understood")
        return Approval(o, null)
    }

    /** POST /auth/approvals/{id}/answer. Returns the status and, on a refusal, the server's error text. */
    fun answer(id: String, phoneId: String, decision: String, alg: String, sig: String, nonce: String): Pair<Int, String?> {
        val body = LoginApproval.answerRequest(phoneId, decision, alg, sig, nonce)
        val (status, resp) = post(url("/auth/approvals/$id/answer"), body)
        return status to if (status in 200..299) null else errorText(status, resp)
    }

    /** GET /auth/approvals/{id}/token with the poll secret. `token` is null until the approval is answered. */
    /** @param phoneToken given only for the key of this very phone: the tetnic then knows that it is the phone's own. */
    fun redeemToken(id: String, pollSecret: String, phoneToken: String? = null): Redeemed {
        val (status, body) = get(url("/auth/approvals/$id/token"),
            mapOf("X-Approval-Secret" to pollSecret) + if (phoneToken == null) emptyMap() else mapOf("Authorization" to "Bearer $phoneToken"))
        if (status !in 200..299) return Redeemed(null, null, errorText(status, body))
        val o = runCatching { JSONObject(body) }.getOrNull() ?: return Redeemed(null, null, "the answer was not understood")
        return Redeemed(o.optString("token", "").ifBlank { null }, o.optString("state", "").ifBlank { null }, null)
    }

    data class Grant(val id: String?, val pollSecret: String?, val expires: Long, val error: String?)
    data class Approval(val view: JSONObject?, val error: String?)
    data class Redeemed(val token: String?, val state: String?, val error: String?)

    private fun errorText(status: Int, body: String): String {
        val err = runCatching { JSONObject(body).optString("error", "") }.getOrDefault("")
        return if (err.isEmpty()) "the server refused the request ($status)" else "$status: $err"
    }

    private fun post(target: String, body: JSONObject): Pair<Int, String> {
        val conn = open(target)
        conn.requestMethod = "POST"
        conn.setRequestProperty("Content-Type", "application/json")
        conn.doOutput = true
        conn.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
        return finish(conn)
    }

    private fun get(target: String, headers: Map<String, String>): Pair<Int, String> {
        val conn = open(target)
        conn.requestMethod = "GET"
        headers.forEach { (k, v) -> conn.setRequestProperty(k, v) }
        return finish(conn)
    }

    private fun open(target: String): HttpURLConnection =
        (URL(target).openConnection() as HttpURLConnection).apply {
            connectTimeout = timeoutMs
            readTimeout = timeoutMs
        }

    private fun finish(conn: HttpURLConnection): Pair<Int, String> {
        val status = conn.responseCode
        val body = (if (status in 200..299) conn.inputStream else conn.errorStream)
            ?.use { it.readBytes().toString(Charsets.UTF_8) } ?: ""
        conn.disconnect()
        return status to body
    }
}