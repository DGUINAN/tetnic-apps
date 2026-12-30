package io.vogsphere.tetnic.wallet.wallet

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * POST /auth/bootstrap (plan §3, 2026-12-06). Build 212 answers a claimed admin QR with the submit
 * fields plus `phone_id`, `phone_token` and `tetnic_id` (the tetnic). The `phone_token` is a credential: the app stores it encrypted per tetnic
 * address ([PhoneTokenStore]) and sends it as Bearer on the approvals (GET /auth/approvals/{id}); it
 * is never displayed. The raw answer is never kept — a body that carries the token must not reach the
 * screen (Claude, 2026-12-16).
 */
class BootstrapClient(
    private val base: String,
    private val timeoutMs: Int = 10_000,
    private val transport: (String, JSONObject) -> Pair<Int, String> = { url, body -> httpPost(url, body, timeoutMs) },
) {
    /**
     * The parsed answer. `phoneToken` is null when the server issued none — a tetnic older than build
     * 212 answers `{ok, proof, fingerprint}` and the enrolment is still kept — and `errorMessage`
     * carries the server's `error` text on a refusal or an unreadable answer; it is never the raw body.
     */
    data class Result(
        val status: Int,
        val phoneId: String?,
        val tetnicId: String?,
        val phoneToken: String?,
        val errorMessage: String?,
    )

    /** POST /auth/bootstrap. The answer is parsed here; the raw body is dropped, never returned. */
    fun bootstrap(chain: String, secret: String, pubkeyHex: String, alg: String,
                  created: Long, sig: String, deviceName: String): Result {
        val body = Bootstrap.bootstrapRequest(chain, secret, pubkeyHex, alg, created, sig, deviceName)
        val (status, resp) = transport(base.trimEnd('/') + "/auth/bootstrap", body)
        return parseResult(status, resp)
    }

    companion object {
        /** Parse a /auth/bootstrap answer into [Result]. The raw body is never kept. */
        fun parseResult(status: Int, body: String): Result {
            if (status !in 200..299) {
                val err = runCatching { JSONObject(body).optString("error", "") }.getOrDefault("")
                return Result(status, null, null, null, if (err.isEmpty()) "the server refused the request" else err)
            }
            val o = runCatching { JSONObject(body) }.getOrNull()
                ?: return Result(status, null, null, null, "the answer was not understood")
            return Result(status, field(o, "phone_id"), field(o, "tetnic_id"), field(o, "phone_token"), null)
        }

        private fun field(o: JSONObject, name: String): String? {
            val v = o.optString(name, "")
            return if (v.isEmpty()) null else v
        }

        private fun httpPost(url: String, body: JSONObject, timeoutMs: Int): Pair<Int, String> {
            val conn = URL(url).openConnection() as HttpURLConnection
            conn.requestMethod = "POST"
            conn.connectTimeout = timeoutMs
            conn.readTimeout = timeoutMs
            conn.setRequestProperty("Content-Type", "application/json")
            conn.doOutput = true
            conn.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            val status = conn.responseCode
            val resp = (if (status in 200..299) conn.inputStream else conn.errorStream)?.use { it.readBytes().toString(Charsets.UTF_8) } ?: ""
            conn.disconnect()
            return status to resp
        }
    }
}
