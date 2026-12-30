package io.vogsphere.tetnic.wallet.wallet

import org.json.JSONObject
import java.util.Base64

/** What a tetnic says of its group to anybody who asks (/landing-host.json): the registered name, ticker, description and logo, and how many must agree. */
class GroupFace(val name: String, val ticker: String, val members: Int, val consensus: Int, val logo: ByteArray? = null, val description: String = "") {
    val numbers: String get() = listOfNotNull(ticker.ifBlank { null }, if (members > 0) "$members machines, $consensus must agree" else null).joinToString(" · ")

    companion object {
        fun of(json: String): GroupFace = JSONObject(json).let {
            GroupFace(it.optString("name").trim().take(60).ifBlank { "A group without a name yet" }, it.optString("ticker").trim().take(12), it.optInt("members"), it.optInt("consensus"), picture(it.optString("logo")), words(it.optString("description"))) }

        /** Free text of the group: one paragraph, no line breaks or control characters, not longer than a title can carry. */
        fun words(text: String): String = text.map { if (it.isISOControl()) ' ' else it }.joinToString("").replace(Regex(" +"), " ").trim().let { if (it.length > 200) it.take(199).trimEnd() + "\u2026" else it }

        /** The logo of the group: a PNG of at most 32 KB and 512 pixels a side, the rule of the registration. Anything else is left out. */
        fun picture(data: String): ByteArray? {
            if (!data.startsWith(PNG) || data.length > 44_000) return null
            val b = try { Base64.getDecoder().decode(data.substring(PNG.length)) } catch (e: IllegalArgumentException) { return null }
            fun side(at: Int) = (0..3).fold(0L) { n, i -> n * 256 + (b[at + i].toInt() and 255) }
            return b.takeIf { b.size in 33..32_768 && b[0] == 0x89.toByte() && String(b, 1, 3, Charsets.US_ASCII) == "PNG" && side(16) in 1..512 && side(20) in 1..512 }
        }
        private const val PNG = "data:image/png;base64,"

        /**
         * The face of the group [root] at [url]. The machine must first prove that it belongs to that group, or it could show any name:
         * null when it does not. [get] fetches a page as text; it may throw.
         */
        fun at(url: String, root: String, get: (String) -> String): GroupFace? {
            val base = url.trimEnd('/')
            if (root.isBlank() || !Bootstrap.verifyKeychainRootHash(base, root) { Bootstrap.parseChainRootResponse(get(it)) }) return null
            return of(get("$base/landing-host.json"))
        }
    }
}
