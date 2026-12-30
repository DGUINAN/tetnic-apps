package io.vogsphere.tetnic.wallet.payment

import java.math.BigInteger
import java.security.MessageDigest

/**
 * Pure Kotlin module for the payment address URI.
 *
 * Grammar (as decided 2026-11-29, chain-bound addresses):
 *   payment-address = "tetnic:" address [ "?" query ]
 *   address         = [ "b58:" ] 1*BASE58      ; 56 raw bytes: chainId(32) ‖ hash(20) ‖ chk(4)
 *   query           = param *( "&" param )
 *   param           = "amount" "=" 1*DIGIT     ; integer MINOR units, never a decimal point
 *                   | "memo"   "=" pct-encoded ; see P-5
 *
 * The currency segment is gone — the address carries its own chain id. The URI checksum is gone —
 * the address's own 4-byte SHA256d checksum is the only one.
 *
 * The colon trap survived the simplification: the address text carries `b58:`, so `tetnic:<address>`
 * is `tetnic:b58:…` and a parser that splits on `:` still breaks. The implementation rule is:
 * strip the `tetnic:` scheme, then hand the remainder straight to the address parser. Do not split
 * on `:` and do not try to normalise the prefix away.
 *
 * Amounts are never floating point. A bare address now names its own chain — read it with chainIdOf,
 * never guess it.
 */

/** A parsed payment address. */
data class PaymentAddress(
    val address: String,
    val amount: BigInteger?,   // minor units, integer only
    val memo: String?,
)

/** Loud, distinct errors — never "invalid address" for a checksum failure (P-7). */
sealed class PaymentAddressError(message: String) : Exception(message) {
    class Malformed(message: String) : PaymentAddressError(message)
    class UnknownChain(message: String) : PaymentAddressError(message)
    class DuplicateParam(message: String) : PaymentAddressError(message)
    class BadAmount(message: String) : PaymentAddressError(message)
    class BadMemo(message: String) : PaymentAddressError(message)
    class ChecksumMismatch(message: String) : PaymentAddressError(message)
    class WrongLength(message: String) : PaymentAddressError(message)
}

object PaymentAddressParser {

    private const val PREFIX = "tetnic:"
    private const val MAX_MEMO_LEN = 256
    private const val CHAIN_ID_BYTES = 32
    private const val HASH_BYTES = 20
    private const val CHK_BYTES = 4
    private const val WALLET_ADDRESS_BYTES = CHAIN_ID_BYTES + HASH_BYTES + CHK_BYTES  // 56
    private const val WALLET_ADDRESS_NONCE = "TET"

    /** Base58 alphabet (Bitcoin/standard). */
    private const val BASE58_ALPHABET = "123456789ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz"

    /**
     * Parse a payment address URI. Throws [PaymentAddressError] on any refusal.
     *
     * @param knownChainIds set of chain ids the caller accepts (e.g. from the currency registry).
     *                       If null, unknown chain ids are NOT refused (caller's choice).
     */
    fun parse(
        input: String,
        knownChainIds: Set<String>? = null,
    ): PaymentAddress {
        if (input.isBlank()) throw PaymentAddressError.Malformed("empty input")

        // Strip prefix
        if (!input.startsWith(PREFIX)) {
            throw PaymentAddressError.Malformed("missing 'tetnic:' prefix")
        }
        val rest = input.substring(PREFIX.length)

        // Split address from query at first '?'
        val queryIdx = rest.indexOf('?')
        val address = if (queryIdx < 0) rest else rest.substring(0, queryIdx)
        val query = if (queryIdx < 0) null else rest.substring(queryIdx + 1)

        // Validate address: strip optional b58: prefix, decode base58, check length and checksum
        val addressBody = if (address.startsWith("b58:")) address.substring(4) else address
        val raw = decodeBase58(addressBody)
        if (raw.size != WALLET_ADDRESS_BYTES) {
            throw PaymentAddressError.WrongLength("a wallet address is $WALLET_ADDRESS_BYTES bytes (chain id, key hash, checksum); this is ${raw.size} bytes")
        }

        // Checksum: chk4 = SHA256d(chainId || hash || "TET")[0..4]
        val extended = raw.copyOfRange(0, CHAIN_ID_BYTES + HASH_BYTES)
        val nonce = WALLET_ADDRESS_NONCE.toByteArray(Charsets.UTF_8)
        val extendedWithNonce = extended + nonce
        val sha256 = MessageDigest.getInstance("SHA-256")
        val first = sha256.digest(extendedWithNonce)
        val second = sha256.digest(first)
        val expectedChk = second.copyOfRange(0, CHK_BYTES)
        val actualChk = raw.copyOfRange(CHAIN_ID_BYTES + HASH_BYTES, WALLET_ADDRESS_BYTES)
        if (!expectedChk.contentEquals(actualChk)) {
            throw PaymentAddressError.ChecksumMismatch("the checksum on the wallet address failed (mistyped?): $address")
        }

        // Unknown chain (P-3) — only if knownChainIds is provided
        if (knownChainIds != null) {
            val chainId = raw.copyOfRange(0, CHAIN_ID_BYTES)
            val chainIdHex = chainId.joinToString("") { "%02x".format(it) }
            if (chainIdHex !in knownChainIds) {
                throw PaymentAddressError.UnknownChain("the wallet address belongs to chain $chainIdHex, not one of the known chains")
            }
        }

        // Parse query params
        var amount: BigInteger? = null
        var memo: String? = null
        if (query != null) {
            val params = query.split('&')
            val seen = mutableSetOf<String>()
            for (param in params) {
                if (param.isEmpty()) throw PaymentAddressError.Malformed("empty query param")
                val eqIdx = param.indexOf('=')
                if (eqIdx < 0) throw PaymentAddressError.Malformed("query param missing '=': $param")
                val key = param.substring(0, eqIdx)
                val value = param.substring(eqIdx + 1)
                if (key in seen) throw PaymentAddressError.DuplicateParam("duplicate query param: $key")
                seen.add(key)
                when (key) {
                    "amount" -> amount = parseAmount(value)
                    "memo" -> memo = parseMemo(value)
                    else -> throw PaymentAddressError.Malformed("unknown query param: $key")
                }
            }
        }

        return PaymentAddress(address, amount, memo)
    }

    /**
     * Format a payment address URI.
     *
     * @param address the base58 address (with or without b58: prefix)
     * @param amount minor units (integer), or null
     * @param memo memo text, or null (will be percent-encoded)
     */
    fun format(
        address: String,
        amount: BigInteger? = null,
        memo: String? = null,
    ): String {
        // Validate address: strip optional b58: prefix, decode base58, check length and checksum
        val addressBody = if (address.startsWith("b58:")) address.substring(4) else address
        val raw = decodeBase58(addressBody)
        if (raw.size != WALLET_ADDRESS_BYTES) {
            throw PaymentAddressError.WrongLength("a wallet address is $WALLET_ADDRESS_BYTES bytes (chain id, key hash, checksum); this is ${raw.size} bytes")
        }
        val extended = raw.copyOfRange(0, CHAIN_ID_BYTES + HASH_BYTES)
        val nonce = WALLET_ADDRESS_NONCE.toByteArray(Charsets.UTF_8)
        val extendedWithNonce = extended + nonce
        val sha256 = MessageDigest.getInstance("SHA-256")
        val first = sha256.digest(extendedWithNonce)
        val second = sha256.digest(first)
        val expectedChk = second.copyOfRange(0, CHK_BYTES)
        val actualChk = raw.copyOfRange(CHAIN_ID_BYTES + HASH_BYTES, WALLET_ADDRESS_BYTES)
        if (!expectedChk.contentEquals(actualChk)) {
            throw PaymentAddressError.ChecksumMismatch("the checksum on the wallet address failed (mistyped?): $address")
        }

        val queryParts = mutableListOf<String>()
        if (amount != null) {
            if (amount < BigInteger.ZERO) throw PaymentAddressError.BadAmount("amount must be non-negative")
            queryParts.add("amount=$amount")
        }
        if (memo != null) {
            if (memo.length > MAX_MEMO_LEN) throw PaymentAddressError.BadMemo("memo exceeds $MAX_MEMO_LEN chars")
            queryParts.add("memo=${percentEncode(memo)}")
        }
        val query = if (queryParts.isEmpty()) "" else "?" + queryParts.joinToString("&")
        return "$PREFIX$address$query"
    }

    // ---- internals ------------------------------------------------------------------------------------------------

    internal fun isBase58(s: String): Boolean {
        if (s.isEmpty()) return false
        for (c in s) if (c !in BASE58_ALPHABET) return false
        return true
    }

    internal fun decodeBase58(s: String): ByteArray {
        if (s.isEmpty()) throw PaymentAddressError.Malformed("empty base58 string")
        // Count leading '1's (which represent leading zero bytes)
        var leadingZeros = 0
        for (c in s) {
            if (c == '1') leadingZeros++ else break
        }
        // Convert to BigInteger
        var num = BigInteger.ZERO
        for (c in s) {
            val idx = BASE58_ALPHABET.indexOf(c)
            if (idx < 0) throw PaymentAddressError.Malformed("invalid base58 character: $c")
            num = num.multiply(BigInteger.valueOf(58)).add(BigInteger.valueOf(idx.toLong()))
        }
        // Convert BigInteger to bytes
        val bytes = num.toByteArray()
        // Remove leading zero byte if present (BigInteger adds one for sign)
        val trimmed = if (bytes.isNotEmpty() && bytes[0] == 0.toByte()) bytes.copyOfRange(1, bytes.size) else bytes
        // Add leading zero bytes
        val result = ByteArray(leadingZeros + trimmed.size)
        System.arraycopy(trimmed, 0, result, leadingZeros, trimmed.size)
        return result
    }

    internal fun parseAmount(s: String): BigInteger {
        // P-4: integer only; any '.', exponent, leading '+', or leading zero is refused
        if (s.isEmpty()) throw PaymentAddressError.BadAmount("empty amount")
        if (s.length > 1 && s.startsWith("0")) throw PaymentAddressError.BadAmount("leading zero in amount: $s")
        if (s.startsWith("+")) throw PaymentAddressError.BadAmount("leading '+' in amount: $s")
        if (s.any { it == '.' || it == 'e' || it == 'E' || it == '-' }) throw PaymentAddressError.BadAmount("non-integer amount: $s")
        if (!s.all { it.isDigit() }) throw PaymentAddressError.BadAmount("non-digit amount: $s")
        return try {
            BigInteger(s)
        } catch (e: NumberFormatException) {
            throw PaymentAddressError.BadAmount("invalid amount: $s")
        }
    }

    internal fun parseMemo(s: String): String {
        // P-5: length-capped, percent-decoded, never rendered as markup
        val decoded = percentDecode(s)
        if (decoded.length > MAX_MEMO_LEN) throw PaymentAddressError.BadMemo("memo exceeds $MAX_MEMO_LEN chars")
        return decoded
    }

    private fun percentEncode(s: String): String {
        val sb = StringBuilder()
        for (b in s.toByteArray(Charsets.UTF_8)) {
            val c = b.toInt() and 0xFF
            if (c in 0x21..0x7E && c != '%'.code && c != '&'.code && c != '='.code && c != '?'.code && c != '/'.code) {
                sb.append(c.toChar())
            } else {
                sb.append(String.format("%%%02X", c))
            }
        }
        return sb.toString()
    }

    private fun percentDecode(s: String): String {
        val bytes = mutableListOf<Byte>()
        var i = 0
        while (i < s.length) {
            if (s[i] == '%' && i + 2 < s.length) {
                val hex = s.substring(i + 1, i + 3)
                try {
                    bytes.add(hex.toInt(16).toByte())
                    i += 3
                    continue
                } catch (e: NumberFormatException) {
                    throw PaymentAddressError.BadMemo("invalid percent-encoding: $s")
                }
            }
            // Non-percent char: encode as UTF-8 bytes
            val ch = s[i]
            val utf8 = ch.toString().toByteArray(Charsets.UTF_8)
            bytes.addAll(utf8.toList())
            i++
        }
        return String(bytes.toByteArray(), Charsets.UTF_8)
    }
}
