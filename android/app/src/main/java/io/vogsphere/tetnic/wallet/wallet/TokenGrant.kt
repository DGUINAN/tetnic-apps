package io.vogsphere.tetnic.wallet.wallet

import org.json.JSONArray
import org.json.JSONObject
import java.net.URL

/**
 * The token-grant chain (Claude, 2026-12-17): a phone that has claimed an admin QR asks the tetnic for an
 * ordinary access key without anyone typing one — "one scan, done". Four endpoints on PhoneRoutes (build 212):
 *
 *   POST /auth/approvals/token        {name, roles, reason}                    -> {id, poll_secret, expires}
 *   GET  /auth/approvals/{id}         Bearer <phone_token>                     -> {id, purpose, details_json, nonce, expires, tetnic_id, ...}
 *   POST /auth/approvals/{id}/answer  {phone_id, decision, alg, sig, nonce}
 *   GET  /auth/approvals/{id}/token   X-Approval-Secret: <poll_secret>         -> {state, token, name, roles}
 *
 * The pure parts — the request body, the own-request check and the entry name — live here so a test pins them;
 * the HTTP is [TokenGrantClient]. A token, the phone_token and the poll secret are never returned to a screen
 * as text (Claude, 2026-12-17): this object only builds requests and checks answers.
 */
object TokenGrant {

    /** The roles a phone asks for on its own access key (Claude, 2026-12-17: roles ["exchange"]). */
    val ROLES: List<String> = listOf("exchange", "inference")

    /** What the phone's own key asks for: the exchange, the models, and the administration only when the person wants it. */
    fun phoneRoles(admin: Boolean): List<String> = if (admin) ROLES + "admin" else ROLES

    /** The reason sent with a phone's own token request. */
    const val REASON = "the app on this phone"

    /**
     * The name an access key gets, and by which the agents know who speaks: the person and the phone. The phone stays in it:
     * the tetnic makes the identity from this name, and a person called like an agent must not become that agent.
     */
    fun keyName(person: String, phone: String): String {
        val who = person.filter { !it.isISOControl() }.trim().take(30).trim()
        return (if (who.isEmpty()) phone else "$who on $phone").take(64).trim()
    }

    /** POST /auth/approvals/token body. `name` is the phone's model; the principal defaults to admin server-side. */
    fun tokenRequest(name: String, roles: List<String> = ROLES, reason: String = REASON): JSONObject =
        JSONObject().apply {
            put("name", name)
            put("roles", JSONArray(roles))
            put("reason", reason)
        }

    /**
     * The own-request check (Claude, 2026-12-17): the approval the phone is about to sign must be the one it
     * just asked for — same id, purpose `token-grant`, and the details carry the same name and the same roles.
     * Anything else is refused: a stranger's pending approval must never be signed. The roles are compared as
     * a set so order does not matter, but the count must match (an extra or missing role is not my request).
     */
    fun isOwnRequest(view: JSONObject, expectedId: String, expectedName: String, expectedRoles: List<String> = ROLES): Boolean {
        if (view.optString("id", "") != expectedId) return false
        if (view.optString("purpose", "") != "token-grant") return false
        val details = runCatching { JSONObject(view.optString("details_json", "")) }.getOrNull() ?: return false
        if (details.optString("name", "") != expectedName) return false
        val got = details.optJSONArray("roles") ?: return false
        val gotList = (0 until got.length()).map { got.optString(it) }
        return gotList.size == expectedRoles.size && gotList.toSet() == expectedRoles.toSet()
    }

    /**
     * The entry name from a tetnic address (Claude, 2026-12-17, point 5): the host's short name — the first
     * label of a tailnet hostname (amd5900.example-net.ts.net -> amd5900). A bare address (an IP, as in a trial
     * group) carries no hostname, so host and port together keep the members of one machine distinct; the
     * person can rename any entry afterwards.
     */
    fun hostShortName(url: String): String {
        val host = runCatching { URL(url).host }.getOrDefault("")
        if (host.isEmpty()) return "Tetnic"
        // Digits and dots only: an address, not a hostname — keep host and port so members of one machine stay
        // distinct (a trial group on 127.0.0.1:45001-3). A hostname gives its first label.
        if (host.none { it.isLetter() }) {
            val port = runCatching { URL(url).port }.getOrDefault(-1)
            return if (port > 0) "$host:$port" else host
        }
        return host.substringBefore('.')
    }
}