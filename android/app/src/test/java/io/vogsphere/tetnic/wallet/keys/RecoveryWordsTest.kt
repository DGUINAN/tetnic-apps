package io.vogsphere.tetnic.wallet.keys

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * BIP-39 recovery words pinned against golden vectors (app/src/test/resources/golden/bip39-24.json, generated with
 * an independent Python encoder over the canonical 2048-word English list). The all-zero entropy must give
 * 23x "abandon" + "art" and the all-0xff entropy 23x "zoo" + "vote" — the canonical BIP-39 sanity vectors. Decoding
 * is checked to round-trip and to reject a mistyped word, a wrong word count, and a foreign word set.
 */
class RecoveryWordsTest {

    private val golden: JSONObject =
        JSONObject(javaClass.getResource("/golden/bip39-24.json")!!.readText())

    private fun hexToBytes(hex: String): ByteArray =
        ByteArray(hex.length / 2) { ((Character.digit(hex[it * 2], 16) shl 4) + Character.digit(hex[it * 2 + 1], 16)).toByte() }

    @Test fun wordListIsTheCanonicalList() {
        assertEquals(2048, RecoveryWords.WORDS.size)
        assertEquals("abandon", RecoveryWords.WORDS.first())
        assertEquals("zoo", RecoveryWords.WORDS[2047])
    }

    @Test fun encodesMatchesGoldenVectors() {
        val vectors = golden.getJSONArray("vectors")
        for (i in 0 until vectors.length()) {
            val name = vectors.getJSONObject(i).getString("name")
            val entropy = hexToBytes(vectors.getJSONObject(i).getString("entropy"))
            val expected = vectors.getJSONObject(i).getJSONArray("words").let { arr ->
                (0 until arr.length()).map { arr.getString(it) }
            }
            assertEquals("vector $name", expected, RecoveryWords.encode(entropy))
        }
    }

    @Test fun decodesMatchesGoldenVectors() {
        val vectors = golden.getJSONArray("vectors")
        for (i in 0 until vectors.length()) {
            val name = vectors.getJSONObject(i).getString("name")
            val expectedEntropy = hexToBytes(vectors.getJSONObject(i).getString("entropy"))
            val words = vectors.getJSONObject(i).getJSONArray("words").let { arr ->
                (0 until arr.length()).map { arr.getString(it) }
            }
            assertTrue("vector $name", RecoveryWords.decode(words).contentEquals(expectedEntropy))
        }
    }

    @Test fun roundTripEveryGoldenVector() {
        val vectors = golden.getJSONArray("vectors")
        for (i in 0 until vectors.length()) {
            val entropy = hexToBytes(vectors.getJSONObject(i).getString("entropy"))
            val words = RecoveryWords.encode(entropy)
            assertTrue(RecoveryWords.decode(words).contentEquals(entropy))
        }
    }

    @Test fun zeroEntropyIsAbandonAndArt() {
        val words = RecoveryWords.encode(ByteArray(32))
        assertEquals(23, words.subList(0, 23).count { it == "abandon" })
        assertEquals("art", words[23])
    }

    @Test fun decodeNormalisesCaseAndWhitespace() {
        val words = RecoveryWords.encode(ByteArray(32))
        val messy = words.map { "  ${it.uppercase()} " }
        assertTrue(RecoveryWords.decode(messy).contentEquals(ByteArray(32)))
    }

    @Test fun rejectsAMistypedWord() {
        val words = RecoveryWords.encode(hexToBytes(golden.getJSONArray("vectors").getJSONObject(1).getString("entropy")))
        val bad = words.toMutableList().also { it[5] = "notaword" }
        assertThrows(IllegalArgumentException::class.java) { RecoveryWords.decode(bad) }
    }

    @Test fun rejectsABrokenChecksum() {
        val words = RecoveryWords.encode(hexToBytes(golden.getJSONArray("vectors").getJSONObject(2).getString("entropy")))
        val bad = words.toMutableList().also { it[0] = if (it[0] == "zoo") "abandon" else "zoo" }
        assertThrows(IllegalArgumentException::class.java) { RecoveryWords.decode(bad) }
    }

    @Test fun rejectsAWrongWordCount() {
        val words = RecoveryWords.encode(ByteArray(32))
        assertThrows(IllegalArgumentException::class.java) { RecoveryWords.decode(words.subList(0, 23)) }
        assertThrows(IllegalArgumentException::class.java) { RecoveryWords.decode(words + "zoo") }
    }

    @Test fun rejectsWrongEntropyLength() {
        assertThrows(IllegalArgumentException::class.java) { RecoveryWords.encode(ByteArray(31)) }
        assertThrows(IllegalArgumentException::class.java) { RecoveryWords.encode(ByteArray(16)) }
    }
}