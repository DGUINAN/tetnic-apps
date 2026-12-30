package io.vogsphere.tetnic.wallet.wallet

import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * The first access key of a person at a tetnic, from the code on its front page. The tetnic is asked first to prove that it belongs to the group of the code;
 * only then does it get the password. Blocking; call it off the main thread.
 */
class SignUp(private val qr: Bootstrap.Qr, private val http: (String, Map<String, String>?, String?) -> Answer = ::ask) {

    data class Answer(val status: Int, val body: String, val cookies: List<String> = emptyList())

    /** Makes the account ([existing]: signs in to the one there is) and answers with a new access key called [label]. */
    fun firstKey(name: String, email: String, password: String, label: String, existing: Boolean): String {
        val base = Bootstrap.singleAddress(qr)
        val proven = try { Bootstrap.verifyKeychainRootHash(base, qr.chain) { Bootstrap.parseChainRootResponse(good(http(it, null, null)).body) } }
            catch (e: IOException) { throw IllegalStateException("The tetnic at $base does not answer. Is this phone in a network that reaches it?", e) }
        check(proven) { "This address belongs to another group than the code says. Nothing was sent." }

        val account = mapOf("email" to email.trim(), "password" to password) + if (existing) emptyMap() else mapOf("name" to name.trim(), "kind" to "human")
        val answer = http("$base/user/api/" + if (existing) "login" else "register", account, null)
        if (answer.status == 409) throw IllegalStateException("There is an account with this email already. Choose \"I have an account\".")
        val cookie = good(answer).cookies.map { it.substringBefore(';') }.firstOrNull { it.startsWith("tetnic_user=") && it.length > 12 }
            ?: throw IllegalStateException("The tetnic did not sign you in.")
        val key = JSONObject(good(http("$base/user/api/tokens/create", mapOf("label" to label), cookie)).body).optString("token")
        check(key.isNotBlank()) { "The tetnic made no access key." }
        // The session was only for this; the phone goes on with its key.
        runCatching { http("$base/user/api/logout", emptyMap(), cookie) }
        return key
    }

    private fun good(a: Answer): Answer {
        if (a.status in 200..299) return a
        val why = runCatching { JSONObject(a.body).optString("error") }.getOrDefault("")
        throw IllegalStateException(if (why.isBlank()) "The tetnic refused (${a.status})." else why.replaceFirstChar { it.uppercase() }.trimEnd('.') + ".")
    }

    companion object {
        private fun ask(url: String, form: Map<String, String>?, cookie: String?): Answer {
            val c = URL(url).openConnection() as HttpURLConnection
            c.connectTimeout = 10_000
            c.readTimeout = 20_000
            c.instanceFollowRedirects = false   // the password goes to the address of the code and nowhere else
            if (cookie != null) c.setRequestProperty("Cookie", cookie)
            try {
                if (form != null) {
                    c.requestMethod = "POST"
                    c.doOutput = true
                    c.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
                    val body = form.entries.joinToString("&") { (k, v) -> k + "=" + URLEncoder.encode(v, "UTF-8") }
                    c.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
                }
                val status = c.responseCode
                val text = (if (status in 200..299) c.inputStream else c.errorStream)?.use { it.readBytes().toString(Charsets.UTF_8) } ?: ""
                val cookies = c.headerFields.filterKeys { it != null && it.equals("Set-Cookie", ignoreCase = true) }.values.flatten()
                return Answer(status, text, cookies)
            } finally { c.disconnect() }
        }
    }
}
