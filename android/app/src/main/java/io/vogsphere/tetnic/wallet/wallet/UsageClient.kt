package io.vogsphere.tetnic.wallet.wallet

import java.net.HttpURLConnection
import java.net.URL

/**
 * HTTP client for a tetnic token's own usage record (`GET /user/self.json`). Requires
 * `Authorization: Bearer <token>` — the access token the app is using for this tetnic. Mirrors
 * [PlaygroundClient]'s HttpURLConnection pattern; the JSON parsing lives in [UsageJson].
 *
 * The answer is the presenting token's own record and its own meter totals (Claude, usage-1216):
 * `hours` + `series` + `thisHour` + `allTime`, plus the new per-method `methods` list. A tetnic on an
 * older build (pipeline 206 and earlier) has no `methods` field — the graphs still show, the list does not.
 */
class UsageClient(
    private val base: String,
    private val token: String,
    private val timeoutMs: Int = 30_000,
) {
    /** This token's own record and meter totals (`GET /user/self.json`). */
    fun self(): String = request("/user/self.json")

    /** What is left on this key and which plan covers it (`GET /user/balance.json`). */
    fun balance(): String = request("/user/balance.json")

    /** Tokens and calls of this key over time, one point for each bucket that has any (`GET /user/usage/series`). */
    fun series(fromSeconds: Long, toSeconds: Long, points: Int): String = request("/user/usage/series?from=$fromSeconds&to=$toSeconds&points=$points")

    private fun request(path: String): String {
        val conn = URL("$base$path").openConnection() as HttpURLConnection
        conn.requestMethod = "GET"
        conn.connectTimeout = timeoutMs
        conn.readTimeout = timeoutMs
        if (token.isNotBlank()) conn.setRequestProperty("Authorization", "Bearer $token")
        val status = conn.responseCode
        val text = (if (status in 200..299) conn.inputStream else conn.errorStream)
            ?.use { it.readBytes().toString(Charsets.UTF_8) } ?: ""
        conn.disconnect()
        if (status !in 200..299) throw UsageException(status, text)
        return text
    }

    class UsageException(val status: Int, val body: String) : Exception(usageMessage(status))
}

/** Plain-sentence errors for the UI (Claude, usage-1216). A non-2xx body is never put in the message. */
private fun usageMessage(status: Int): String = when (status) {
    401 -> "The access token is missing or not accepted."
    404 -> "The tetnic has no usage record at that address."
    else -> "The request failed (HTTP $status)."
}