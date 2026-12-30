package io.vogsphere.tetnic.wallet.wallet

import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** A block as a list shows it: its number, what kinds of content it has and who signed it. [signers] are the numbers of the members. */
data class BlockRow(val epoch: Long, val root: String, val types: List<String>, val signers: List<Int>, val members: Int, val needed: Int)

/** Something in a block. [leaf] is its place in the Merkle tree: layer (0 is the root) and position. */
data class BlockItem(val type: String, val hash: String, val leaf: Pair<Int, Int>, val proven: Boolean, val json: String?)

/** [verified]: the signature was checked against the keys of its time; null when it could not be. */
data class Block(val epoch: Long, val previous: String?, val root: String, val layers: List<List<String?>>, val items: List<BlockItem>,
                 val signers: List<Int>, val members: Int, val needed: Int, val generation: Long, val verified: Boolean?)

data class BlockPage(val head: Long?, val rows: List<BlockRow>, val next: Long?)
/** [where]: "number", "root", "artifact" or "content". [next]: where the search goes on, null when the whole chain was looked through. */
data class BlockHits(val hits: List<Pair<Long, String>>, val next: Long?)

/** Reads the public chain of a group, through any of its tetnics (`/api/tetnic/chain/…`, from build 213). No access key is needed or sent. */
class ChainClient(private val base: String) {

    fun blocks(before: Long? = null, most: Int = 25): BlockPage = parsePage(ask("blocks?limit=$most" + (before?.let { "&before=$it" } ?: "")))
    fun block(epoch: Long): Block = parseBlock(ask("block?epoch=$epoch"))
    fun find(words: String, before: Long? = null): BlockHits = parseHits(ask("find?q=" + URLEncoder.encode(words.trim(), "UTF-8").replace("+", "%20") + (before?.let { "&before=$it" } ?: "")))

    private fun ask(path: String): String {
        val c = URL(base.trimEnd('/') + "/api/tetnic/chain/" + path).openConnection() as HttpURLConnection
        c.connectTimeout = 10_000; c.readTimeout = 30_000
        c.setRequestProperty("Accept", "application/json")
        try {
            val status = c.responseCode
            if (status !in 200..299) throw AdminClient.Refused(status)
            return c.inputStream.use { it.readBytes().toString(Charsets.UTF_8) }
        } finally { c.disconnect() }
    }

    companion object {
        private fun <T> each(a: JSONArray?, f: (JSONObject) -> T): List<T> = if (a == null) emptyList() else (0 until a.length()).mapNotNull { a.optJSONObject(it) }.map(f)
        private fun JSONObject.long(k: String): Long? = if (isNull(k)) null else optLong(k)
        private fun JSONObject.ints(k: String): List<Int> = optJSONArray(k)?.let { a -> (0 until a.length()).map { a.optInt(it) } } ?: emptyList()
        private fun JSONArray.texts(): List<String?> = (0 until length()).map { if (isNull(it)) null else plain(optString(it)) }

        /** The tetnic writes "b64:…" before bytes. */
        fun plain(hash: String) = hash.substringAfter(':')

        fun parsePage(json: String): BlockPage {
            val o = JSONObject(json)
            return BlockPage(o.long("head"), each(o.optJSONArray("blocks")) {
                BlockRow(it.optLong("epoch"), plain(it.optString("root")), it.optJSONArray("types")?.texts().orEmpty().filterNotNull(), it.ints("signers"), it.optInt("members"), it.optInt("consensus"))
            }, o.long("next"))
        }

        fun parseBlock(json: String): Block {
            val o = JSONObject(json); val s = o.optJSONObject("signature") ?: JSONObject(); val layers = o.optJSONObject("merkle")?.optJSONArray("layers")
            return Block(o.optLong("epoch"), if (o.isNull("previous")) null else plain(o.optString("previous")), plain(o.optString("root")),
                (0 until (layers?.length() ?: 0)).map { layers!!.getJSONArray(it).texts() },
                each(o.optJSONArray("artifacts")) {
                    val leaf = it.optJSONObject("leaf") ?: JSONObject()
                    BlockItem(it.optString("type"), plain(it.optString("hash")), leaf.optInt("layer") to leaf.optInt("position"), it.optJSONObject("ess")?.optBoolean("path_reaches_root") == true,
                        it.opt("json")?.let { j -> if (j is JSONObject) j.toString(2) else j.toString() }?.takeIf { j -> j != "null" })
                }, s.ints("signers"), s.optInt("members"), s.optInt("consensus"), s.optLong("generation"), if (s.isNull("verified")) null else s.optBoolean("verified"))
        }

        fun parseHits(json: String): BlockHits { val o = JSONObject(json); return BlockHits(each(o.optJSONArray("hits")) { it.optLong("epoch") to it.optString("in") }, o.long("next")) }

        /** "BlockchainMemoryArtifact" as a person reads it: "Blockchain memory". */
        fun kind(type: String): String = NAMES[type] ?: type.removeSuffix("Artifact").ifBlank { type }.replace(Regex("(?<=[a-z0-9])(?=[A-Z])"), " ").lowercase().replaceFirstChar { it.uppercase() }

        /** A wallet's new balance as a block writes it down: address, amount, payments sent so far; null for anything else. */
        fun balance(x: BlockItem): Triple<String, java.math.BigDecimal, Long>? = runCatching {
            val o = JSONObject(x.json!!).getJSONObject("VogsBalance")
            Triple(plain(o.getString("binary")), java.math.BigDecimal(o.getLong("uint60")).movePointLeft(9), o.getLong("uint60_1"))
        }.getOrNull()

        private val NAMES = mapOf("Sha256Artifact" to "Block before", "BlockHeader" to "Header", "VogsBalance" to "Balance", "VogsBalanceArtifact" to "Balance", "SignedSubmission" to "Signed entry", "AIIntent" to "Memory proposed", "AICommit" to "Memory decided")
        /** What every block has; a list does not repeat it. */
        val ALWAYS = setOf("Sha256Artifact", "BlockHeader")

        /** The places from a leaf up to the root, the way that proves it: layer and position. */
        fun way(leaf: Pair<Int, Int>): List<Pair<Int, Int>> = generateSequence(leaf) { (l, p) -> if (l <= 0) null else l - 1 to p / 2 }.toList()
    }
}
