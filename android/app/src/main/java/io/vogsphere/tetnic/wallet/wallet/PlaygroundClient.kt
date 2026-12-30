package io.vogsphere.tetnic.wallet.wallet

import java.net.HttpURLConnection
import java.net.URL

/**
 * HTTP client for the bearer-door playground (the `/v1/playground/` door). Requires
 * `Authorization: Bearer <token>`; all three calls are query parameters with no JSON body
 * (confirmed with Prax, 2026-12-15). Mirrors [ChatClient]'s HttpURLConnection pattern; the JSON
 * parsing lives in [PlaygroundJson].
 *
 * Status semantics the UI maps (Prax, measured live):
 *  - 401 no or invalid bearer -> the playground needs a usable access token.
 *  - 404 a session that is not yours, byte-identical to a session that does not exist (no probing).
 *  - 409 same token already has a RUNNING resident on that model.
 *  - 503 the member has no playground welded.
 */
class PlaygroundClient(
    private val base: String,
    private val token: String,
    private val timeoutMs: Int = 30_000,
) {
    /** Residents this token has parked (GET /v1/playground/list). */
    fun list(): List<PlaygroundResident> = PlaygroundJson.residents(request("GET", PlaygroundPaths.LIST))

    /** Park a new resident for [model], labelled [name] (POST /v1/playground/park). */
    fun park(model: String, name: String): ParkedResident =
        PlaygroundJson.parked(request("POST", PlaygroundPaths.park(model, name)))

    /** End a resident's life (POST /v1/playground/unpark). */
    fun unpark(session: String): UnparkResult =
        PlaygroundJson.unparked(request("POST", PlaygroundPaths.unpark(session)))

    private fun request(method: String, path: String): String {
        val conn = URL("$base$path").openConnection() as HttpURLConnection
        conn.requestMethod = method
        conn.connectTimeout = timeoutMs
        conn.readTimeout = timeoutMs
        if (token.isNotBlank()) conn.setRequestProperty("Authorization", "Bearer $token")
        if (method == "POST") {
            // park/unpark carry no body — query parameters only — but a POST still opens the output stream.
            conn.doOutput = true
            conn.outputStream.use { it.write(ByteArray(0)) }
        }
        val status = conn.responseCode
        val text = (if (status in 200..299) conn.inputStream else conn.errorStream)
            ?.use { it.readBytes().toString(Charsets.UTF_8) } ?: ""
        conn.disconnect()
        if (status !in 200..299) throw PlaygroundException(status, text)
        return text
    }

    class PlaygroundException(val status: Int, val body: String) : Exception(playgroundMessage(status))
}

/**
 * Plain-sentence errors for the UI (Claude, 2026-12-15). A 404 from this door is an HTML page, so the raw
 * body is never put in the message — the status carries the meaning (see the class doc above).
 */
private fun playgroundMessage(status: Int): String = when (status) {
    401 -> "The access token is missing or not accepted."
    404 -> "Nothing answers this door at the tetnic's address."
    409 -> "A resident is already running on that model for this token."
    503 -> "The tetnic has no playground welded."
    else -> "The request failed (HTTP $status)."
}