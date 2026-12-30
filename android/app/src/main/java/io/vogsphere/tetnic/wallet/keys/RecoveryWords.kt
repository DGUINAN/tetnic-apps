package io.vogsphere.tetnic.wallet.keys

import java.security.MessageDigest

/**
 * BIP-39 recovery words for a tetnic wallet (Claude, M-11 answer card 0d7d4a37e842, 2026-12-17): 24 words of the
 * standard English word list carry 256 random bits plus an 8-bit checksum, so one word set can hold several wallets
 * (the wallet number rides in the seed derivation, not in the words). The word list is the canonical 2048-word
 * English list bundled at app/src/main/resources/bip39_english.txt (sha256 2f5eed53...b24dbda); it is never edited.
 *
 * Encoding (BIP-39): 32 entropy bytes -> 256 bits; the checksum is the first 8 bits of SHA-256(entropy); 264 bits
 * are cut into 24 eleven-bit groups, each indexing the word list. Decoding reverses it and rejects a bad checksum.
 * This is pure and JVM-testable; it touches no chain format and no key material.
 */
object RecoveryWords {

    const val WORD_COUNT = 24
    const val ENTROPY_BYTES = 32
    private const val CHECKSUM_BITS = 8 // 256 / 32
    private const val TOTAL_BITS = WORD_COUNT * 11 // 264 = 256 entropy + 8 checksum

    /** entropy -> the 24 recovery words. [entropy] must be exactly [ENTROPY_BYTES] bytes. */
    fun encode(entropy: ByteArray): List<String> {
        require(entropy.size == ENTROPY_BYTES) { "entropy must be $ENTROPY_BYTES bytes, got ${entropy.size}" }
        val checksum = MessageDigest.getInstance("SHA-256").digest(entropy)
        val bits = StringBuilder(ENTROPY_BYTES * 8 + CHECKSUM_BITS)
        for (i in 0 until ENTROPY_BYTES) bits.append(pad(Integer.toBinaryString(entropy[i].toInt() and 0xFF), 8))
        for (i in 0 until CHECKSUM_BITS) {
            bits.append((checksum[i / 8].toInt() shr (7 - (i % 8))) and 1)
        }
        require(bits.length == TOTAL_BITS) { "bit layout broken: ${bits.length}" }
        return (0 until WORD_COUNT).map { WORDS[Integer.parseInt(bits.substring(it * 11, it * 11 + 11), 2)] }
    }

    /**
     * The 24 recovery words -> the 32 entropy bytes. Normalises case and whitespace, rejects a wrong word count, an
     * unknown word, and a checksum that does not match the entropy (a typo or a foreign word set).
     */
    fun decode(words: List<String>): ByteArray {
        val normalized = words.map { it.trim().lowercase() }
        require(normalized.size == WORD_COUNT) { "expected $WORD_COUNT words, got ${normalized.size}" }
        val bits = StringBuilder(TOTAL_BITS)
        for (w in normalized) {
            val idx = WORD_INDEX[w] ?: throw IllegalArgumentException("not in the English word list: '$w'")
            bits.append(pad(Integer.toBinaryString(idx), 11))
        }
        require(bits.length == TOTAL_BITS) { "bit layout broken: ${bits.length}" }
        val entropyBits = TOTAL_BITS - CHECKSUM_BITS
        val entropy = ByteArray(ENTROPY_BYTES)
        for (i in 0 until ENTROPY_BYTES) entropy[i] = Integer.parseInt(bits.substring(i * 8, i * 8 + 8), 2).toByte()
        val checksum = MessageDigest.getInstance("SHA-256").digest(entropy)
        for (i in 0 until CHECKSUM_BITS) {
            val want = (checksum[i / 8].toInt() shr (7 - (i % 8))) and 1
            val got = bits[entropyBits + i] - '0'
            require(want == got) { "checksum mismatch — the words are mistyped or not a tetnic wallet word set" }
        }
        return entropy
    }

    /** Render words as a single space-separated line (what the user reads back / types in). */
    fun toPhrase(words: List<String>): String = words.joinToString(" ")

    /** Left-pad a binary string to [width] with zeros (Integer.toBinaryString drops leading zeros). */
    private fun pad(binary: String, width: Int): String =
        if (binary.length >= width) binary else "0".repeat(width - binary.length) + binary

    // The canonical English word list, one copy on the classpath (app/src/main/resources). Its sha256 is
    // checked on every load (Garkbit, via Claude, 2026-12-17): a swapped list would silently restore a
    // DIFFERENT wallet, because the same 24 words would index different positions, so it is refused.
    private const val WORDLIST_SHA256 = "2f5eed53a4727b4bf8880d8f3f199efc90e58503646d9ff8eff3a2ed3b24dbda"

    val WORDS: List<String> by lazy { loadWordList() }
    private val WORD_INDEX: Map<String, Int> by lazy { WORDS.withIndex().associate { (i, w) -> w to i } }

    private fun loadWordList(): List<String> {
        // ONE copy on the classpath: app/src/main/resources/bip39_english.txt. On a phone the Android build
        // packages it at the apk root; the JVM tests read the same file. res/raw is NOT a classpath resource,
        // so the old "/raw/..." read threw on a phone (Claude, fault card 5f8d3a379766, 2026-12-17).
        val stream = RecoveryWords::class.java.getResourceAsStream("/bip39_english.txt")
            ?: throw IllegalStateException("bip39_english.txt missing from the classpath (app/src/main/resources)")
        val bytes = stream.use { it.readBytes() }
        val hex = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
        require(hex == WORDLIST_SHA256) {
            "the English word list does not match the canonical one (sha256 $hex) — refusing to restore a wallet from a different list"
        }
        val words = bytes.toString(Charsets.UTF_8).lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toList()
        require(words.size == 2048) { "English word list must have 2048 words, got ${words.size}" }
        require(words.toSet().size == 2048) { "English word list has duplicates" }
        return words
    }
}