package io.vogsphere.tetnic.wallet.wallet

import io.vogsphere.tetnic.wallet.keys.PqEnvelopes
import io.vogsphere.tetnic.wallet.keys.WalletAddress
import io.vogsphere.tetnic.wallet.keys.WalletKeysNative
import io.vogsphere.tetnic.wallet.keys.WalletSeed
import io.vogsphere.tetnic.wallet.keys.WalletVault

/**
 * The phone's send path:
 * the wallet's words + a recipient + an amount -> SIGNED T42s bytes the chain's own decoder accepts.
 *
 * WHY IT LIVES HERE (wallet/, next to [T42s], not under keys/): keys/ builds the wallet's KEY MATERIAL
 * (words, seed, envelopes, address) and knows nothing of a transfer; wallet/ carries the WIRE ([T42s]) and
 * the chain-identical SIGNING ([PqSigning]). Building a transfer is wire work over key material, so it
 * belongs with [T42s] and [PqSigning]. One stateless object, no screens, no storage: Claude's Send/Receive
 * pages call [send] and submit [Signed.signedWithHeader] (or show [Signed.txId]).
 *
 * HOW "CURRENCY" AND "CHAIN ID" ENTER THE WIRE — read out of T42s.kt and its golden vectors, invented
 * fields: none.
 *  - The T42s unsigned wire is
 *        bin('K' envelope) ‖ vlong(sends) ‖ vlong(count) ‖ { bin(address 56 B) ‖ vlong(amount) }*
 *    There is NO currency field and NO sender-chain field in it. The wire is PER-CURRENCY BY ADDRESS: the
 *    recipient address embeds its home chain id (first 32 bytes, [T42s.chainIdOf]), so a "currency" is a
 *    chain the UI resolves to a recipient address before calling [send]; the address carries the currency.
 *    [send] therefore takes no currency string, but does take [expectedRecipientChainId] optionally — the
 *    currency the caller believes it is sending on — and refuses an address from a different chain
 *    (the same "never guess the chain" rule as PaymentAddressParser's knownChainIds).
 *  - The SENDER's chain id (TetnicEntry.keychainRoot) is not a wire field either: consensus attributes the
 *    transfer to the sender's chain at submit time. It enters through the wallet's ADDRESS instead — the
 *    vault knows which chain the wallet lives on, and the envelope+chainId pair is what [deriveAddress]
 *    renders into that address.
 *  - A payment is tied to the home chain of its recipient: a group accepts only recipients of its own chain.
 *  - amount = integer minor units, vlong-encoded, positive (no decimal point exists on the wire).
 *
 * SIGNING is the chain's DETERMINISTIC scheme, byte-identical with it (vog-pqc PQCryptoContext.sign):
 *   seed = SHA-512("TETNIC-PQ-DETERMINISTIC-SIGN-v1" ‖ encodedSecretKey ‖ message)
 *   signature = Falcon-512 sign(secretKey, message, seed)
 * where `message` is SHA-256(unsignedWire), NOT the raw wire: the chain's sign path hashes the artifact's
 * wire bytes first (ClientContext.createWalletTransferBalance -> keyPair.signAsUser(wireFormat()) ->
 * PQCryptoContext.sign signs hash.message(), and BLSPublicKeyParameters.verify re-hashes with
 * bytes.sha256() before PQCryptoContext.verifySignature — measured against the golden vectors, whose
 * signatures verify over SHA-256(unsignedWire) and FAIL over the raw wire). encodedSecretKey is the
 * chain's PQSecretKey 'F' v2 encoding — carrying the wallet's Falcon sk AND its ML-KEM pk/sk, which is
 * why [send] derives BOTH keypairs from the words and packs the 'F' form ([encodedSecretKey], pure
 * composition of constants PqEnvelopes already mirrors). A fixed (sk, message) gives a fixed signature on
 * this phone exactly as on main. The signature rides the 'S' envelope ([PqEnvelopes]) inside the T42s
 * body; bodies and txId are [T42s]'s own functions.
 *
 * Native libraries: [WalletKeysNative] (libtetnicwalletkeys.so — deterministic keygen, no system
 * randomness) for the keypairs; [PqSigning] (libtetnicpqc.so) for sign. The same split the app already
 * makes: seeded derivation never meets signing randomness (Claude, 2026-12-17).
 */
object WalletSend {

    /** One send, ready to submit: the signed bytes and the ids to report back. */
    data class Signed(
        /** The `signed_with_header` bytes — exactly what `submit` carries ([T42s.signedWithHeader]). */
        val signedWithHeader: ByteArray,
        /** SHA-256(signedWithHeader): the `/tx/<id>` the member reports back. */
        val txId: ByteArray,
        /** The inner `signed_body` bytes (the artifact without the outer USERSIGART header). */
        val signedBody: ByteArray,
        /** The bytes that were signed: the unsigned wire ([T42s.unsignedWire]), retained for display/verify. */
        val unsignedWire: ByteArray,
        /** The 'S' PQSignature-set envelope the wire carries (for parsers that want the raw pieces). */
        val signatureEnvelope: ByteArray,
        /** The 'K' PQPublicKey-set envelope the wire carries as its user key (hash of the address). */
        val userKeyEnvelope: ByteArray,
        /** The home chain id of the recipient address (first 32 bytes of the address, read unverified). */
        val recipientChainId: ByteArray,
        /** The recipient address text, canonicalised: bare base58, no scheme prefix, no query. */
        val recipientAddressB58: String,
    ) {
        override fun equals(other: Any?) = other is Signed &&
            signedWithHeader.contentEquals(other.signedWithHeader) &&
            txId.contentEquals(other.txId) &&
            signatureEnvelope.contentEquals(other.signatureEnvelope)
        override fun hashCode() = 31 * (31 * signedWithHeader.contentHashCode() + txId.contentHashCode()) +
            signatureEnvelope.contentHashCode()
    }

    /**
     * Build and sign one transfer, returning the SUBMITTED bytes ([Signed.signedWithHeader]) and its
     * txId. Every check the phone can make locally happens here; the chain re-checks all of it at consensus.
     *
     * @param wallet        the wallet's (entropy bytes, wallet number) pair — the same [WalletVault.WalletRef]
     *                      the vault restores from. The words themselves are never stored by this object.
     * @param recipientB58  the recipient's 56-byte address: a bare base58 string, a `b58:`-prefixed one, or a
     *                      `tetnic:` payment URI WITHOUT a query (the query amount is [amount], never read
     *                      twice — PaymentAddressParser owns URI parsing). Validated here: base58 alphabet,
     *                      exactly 56 bytes, and the address's OWN 4-byte SHA256d checksum, so a mistyped
     *                      address fails loudly on the phone, not at consensus.
     * @param amount        integer minor units, positive (the wire's vlong amount).
     * @param txnCount      the wallet's txn_count for this transfer — the wire's `sends` field, the value
     *                      consensus checks against the sender's history. The vault/account state owns it;
     *                      this object never guesses it.
     * @param expectedRecipientChainId
     *                      the CURRENCY being sent on: the chain id its address must name (first 32 bytes
     *                      match the address's home chain). Null = accept any well-formed address (the
     *                      address names its own chain; the UI resolves currency -> address before calling).
     *
     * Refusals (IllegalArgumentException): non-positive amount; unknown/mistyped/wrong-size recipient
     * address; recipient from an unexpected chain; negative wallet number (via [WalletSeed]). [PqEnvelopes]
     * and [T42s] add their own format checks (key sizes, envelope tags).
     */
    fun send(
        wallet: WalletVault.WalletRef,
        recipientB58: String,
        amount: Long,
        txnCount: Long,
        expectedRecipientChainId: ByteArray? = null,
    ): Signed {
        require(amount > 0) { "amount must be positive minor units, got $amount" }
        WalletKeysNative.load()

        // 1. words -> seeds -> BOTH keypairs. The address hashes the WHOLE 'K' envelope, so the KEM half
        //    must come from the same words or coins would be lost with the phone (Claude, M-11/M-13);
        //    the 'F' secret-key encoding for the deterministic seed needs both halves anyway.
        val seed = WalletSeed.derive(wallet.entropy, wallet.walletNumber)
        val kemSeed = WalletSeed.deriveKem(wallet.entropy, wallet.walletNumber)
        val (falconPk, falconSk) = WalletKeysNative.sigKeypairSeeded("Falcon-512", seed)
        val (kemEk, kemSk) = WalletKeysNative.kemKeypairSeeded("ML-KEM-1024", kemSeed)

        // 2. the 'K' PQPublicKey-set envelope: the exact bytes the wire carries and the address hashes.
        val envelope = PqEnvelopes.publicKeyEnvelope(falconPk, kemEk)
        require(envelope.size == PqEnvelopes.SINGLE_ENTRY_KEY_LEN) {
            "the 'K' envelope must be ${PqEnvelopes.SINGLE_ENTRY_KEY_LEN} bytes, got ${envelope.size}"
        }

        // 3. the recipient address: decode, check length and the address's own checksum, pin the currency.
        val recipient = decodeAddress(recipientB58)
        val recipientChainId = WalletAddress.chainIdOf(recipient)
        if (expectedRecipientChainId != null) {
            require(expectedRecipientChainId.contentEquals(recipientChainId)) {
                "the recipient address names chain ${WalletSend.hex(recipientChainId)}, not the " +
                    "currency's chain ${WalletSend.hex(expectedRecipientChainId)}"
            }
        }

        // 4. the unsigned wire; the SIGNED message is SHA-256 of it (the chain hashes before signing —
        //    BLSKeyPair.sign = signHash(message.sha256()); measured against the golden vectors, whose
        //    signatures verify over SHA-256(unsignedWire) and fail over the raw wire). Deterministic
        //    signature per the chain scheme (see the class doc).
        val unsigned = T42s.unsignedWire(envelope, txnCount, listOf(T42s.Transfer(recipient, amount)))
        val signedMessage = java.security.MessageDigest.getInstance("SHA-256").digest(unsigned)
        val sig = PqSigning.sign(
            "Falcon-512",
            falconSk,
            signedMessage,
            PqSigning.deterministicSeed(encodedSecretKey(falconSk, falconPk, kemEk, kemSk), signedMessage),
        )

        // 5. the 'S' envelope, then the two bodies the wire formats build from it.
        // Checked here before it goes out: a payment never leaves the phone with a signature that its own key does not accept.
        check(PqSigning.verify("Falcon-512", falconPk, signedMessage, sig)) { "The payment could not be signed on this phone. Nothing was sent." }

        val sigEnvelope = PqEnvelopes.signatureEnvelope(falconPk, sig)
        val signedBody = T42s.signedBody(unsigned, sigEnvelope)
        val withHeader = T42s.signedWithHeader(unsigned, sigEnvelope)
        return Signed(
            signedWithHeader = withHeader,
            txId = T42s.txId(withHeader),
            signedBody = signedBody,
            unsignedWire = unsigned,
            signatureEnvelope = sigEnvelope,
            userKeyEnvelope = envelope,
            recipientChainId = recipientChainId,
            recipientAddressB58 = recipientB58.canonical(),
        )
    }

    /**
     * Everything the same words at the same wallet number decide, WITHOUT any signing library — the
     * address half of [send] alone: words -> seeds -> both keypairs -> 'K' envelope -> the 56-byte address
     * on [chainId] (the SENDER's chain; its first bytes land in the address — on a real wallet that is
     * TetnicEntry.keychainRoot). Deterministic end to end: [WalletSeed] is SHAKE256 and both keypairs are
     * seeded derivations, so the same words typed twice give the same address; the same envelope on a
     * different chainId gives a different address by design.
     *
     * ADDRESS vs SIGNING are separate concerns (Claude, 2026-12-17): [deriveAddress]/[addressB58] load ONLY
     * [WalletKeysNative] (libtetnicwalletkeys.so, the seeded keygen) and never touch [PqSigning]/
     * libtetnicpqc.so, so a Receive screen that just shows the wallet's address needs no signing library.
     * [send] is the signing path (it loads both). Measured on the x86 host (see the session report): the
     * Falcon keygen dominates (~8 ms), the ML-KEM keygen is negligible (~0.03 ms), so the address half and
     * the full send cost about the same; signing itself adds only ~0.2 ms.
     */
    fun deriveAddress(wallet: WalletVault.WalletRef, chainId: ByteArray): ByteArray {
        WalletKeysNative.load()
        val envelope = userKeyEnvelope(wallet)
        return WalletAddress.derive(chainId, envelope)
    }

    /**
     * The wallet's address as display text (bare base58) — the single call a Receive screen uses. Same
     * derivation as [deriveAddress] (no signing library); [chainId] is the SENDER's chain.
     */
    fun addressB58(wallet: WalletVault.WalletRef, chainId: ByteArray): String =
        base58Encode(deriveAddress(wallet, chainId))

    /** The wallet's 'K' PQPublicKey-set envelope (2475 bytes): both keypairs from the words, framed. */
    fun userKeyEnvelope(wallet: WalletVault.WalletRef): ByteArray {
        WalletKeysNative.load()
        val (falconPk, _) = WalletKeysNative.sigKeypairSeeded("Falcon-512", WalletSeed.derive(wallet.entropy, wallet.walletNumber))
        val (kemEk, _) = WalletKeysNative.kemKeypairSeeded("ML-KEM-1024", WalletSeed.deriveKem(wallet.entropy, wallet.walletNumber))
        return PqEnvelopes.publicKeyEnvelope(falconPk, kemEk)
    }

    /**
     * The 'S' envelope over [message], signed as [send] signs a payment. Only for texts this app builds itself ([Gift.claim]): a
     * payment begins with the length of a key, an object of data with 0x0C, so neither can be taken for the other.
     */
    internal fun signatureOver(by: WalletVault.WalletRef, message: ByteArray): ByteArray {
        require(message.isNotEmpty() && message[0] == 0x0C.toByte()) { "this is not a text to be signed here" }
        WalletKeysNative.load()
        val (falconPk, falconSk) = WalletKeysNative.sigKeypairSeeded("Falcon-512", WalletSeed.derive(by.entropy, by.walletNumber))
        val (kemEk, kemSk) = WalletKeysNative.kemKeypairSeeded("ML-KEM-1024", WalletSeed.deriveKem(by.entropy, by.walletNumber))
        val hash = java.security.MessageDigest.getInstance("SHA-256").digest(message)
        val sig = PqSigning.sign("Falcon-512", falconSk, hash, PqSigning.deterministicSeed(encodedSecretKey(falconSk, falconPk, kemEk, kemSk), hash))
        check(PqSigning.verify("Falcon-512", falconPk, hash, sig)) { "This could not be signed on this phone. Nothing was sent." }
        return PqEnvelopes.signatureEnvelope(falconPk, sig)
    }

    // ---- the 'F' PQSecretKey encoding behind the chain's deterministic seed ----------------------------

    /**
     * The chain's PQSecretKey encoding the deterministic seed is taken over (vog-pqc PQSecretKey ctor +
     * the tetnic, all integers big-endian):
     *
     *   'F' 0x46 | version 2 | schemeId | u16 pkLen | pk | u16 skLen | sk | kemId | u16 kemPkLen | kemPk | u16 kemSkLen | kemSk
     *
     * with schemeId 0x11 (Falcon-512) and kemId 0x55 (ML-KEM-1024). Pure composition of constants
     * [PqEnvelopes] already mirrors; nothing here introduces a format. Sizes are the key libraries' own
     * (Falcon-512 sk 1281 bytes; ML-KEM-1024 ek 1568 / dk 3168, FIPS 203). The seed domain string itself
     * stays in [PqSigning.deterministicSeed] — the phone does not re-declare it.
     */
    fun encodedSecretKey(
        falconSk: ByteArray,
        falconPk: ByteArray,
        kemEk: ByteArray,
        kemSk: ByteArray,
    ): ByteArray {
        val out = java.io.ByteArrayOutputStream(12000)
        fun u16(v: Int) {
            require(v in 0..0xFFFF) { "length out of u16 range: $v" }
            out.write((v ushr 8) and 0xFF); out.write(v and 0xFF)
        }
        out.write(0x46)                                   // 'F' (PQSecretKey.TAG)
        out.write(0x02)                                   // PQSecretKey format version 2
        out.write(PqEnvelopes.FALCON_SCHEME_ID.toInt())  // 0x11 Falcon-512
        u16(falconPk.size); out.write(falconPk)
        u16(falconSk.size); out.write(falconSk)
        out.write(PqEnvelopes.ML_KEM_1024_ID.toInt())    // 0x55 ML-KEM-1024
        u16(kemEk.size); out.write(kemEk)
        u16(kemSk.size); out.write(kemSk)
        return out.toByteArray()
    }

    // ---- address text handling ---------------------------------------------------------------------------

    /**
     * Decode address text to its 56 bytes and validate it. Accepts a bare base58 string, a `b58:`-prefixed
     * one, or a full `tetnic:` payment URI WITHOUT its query (the query amount is the caller's [amount]
     * parameter, never parsed twice). Checks: base58 alphabet, exactly 56 bytes, and the address's own
     * 4-byte SHA256d checksum — the same checksum the chain's parse side re-derives.
     */
    fun decodeAddress(text: String): ByteArray {
        val body = text.trim().removePrefix("tetnic:b58:").removePrefix("tetnic:").removePrefix("b58:")
        require(body.isNotEmpty() && body.none { it == '?' || it == '&' }) {
            "a send target must be an address, not a payment URI with a query (read the amount from the form)"
        }
        val raw = base58Decode(body)
        require(raw.size == WalletAddress.ADDRESS_BYTES) {
            "a wallet address is ${WalletAddress.ADDRESS_BYTES} bytes; this decodes to ${raw.size}"
        }
        val expected = WalletAddress.checksumOf(raw)
        val actual = raw.copyOfRange(WalletAddress.ADDRESS_BYTES - 4, WalletAddress.ADDRESS_BYTES)
        require(expected.contentEquals(actual)) {
            "the checksum on the wallet address failed (mistyped?): $text"
        }
        return raw
    }

    private const val B58_ALPHABET = "123456789ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz"

    /** Base58 decode (Bitcoin alphabet), same algorithm as PaymentAddressParser's internals. */
    internal fun base58Decode(s: String): ByteArray {
        var zeros = 0
        while (zeros < s.length && s[zeros] == '1') zeros++
        var num = java.math.BigInteger.ZERO
        for (c in s) {
            val idx = B58_ALPHABET.indexOf(c)
            require(idx >= 0) { "invalid base58 character: '$c'" }
            num = num.multiply(java.math.BigInteger.valueOf(58)).add(java.math.BigInteger.valueOf(idx.toLong()))
        }
        val bytes = num.toByteArray().let {
            if (it.size > 1 && it[0] == 0.toByte()) it.copyOfRange(1, it.size) else it
        }
        return ByteArray(zeros) + bytes
    }

    /** Base58 encode raw bytes back to display text (inverse of [base58Decode]). */
    fun base58Encode(raw: ByteArray): String {
        var num = java.math.BigInteger(1, byteArrayOf(0) + raw)
        val sb = StringBuilder()
        while (num.signum() > 0) {
            val (q, r) = num.divideAndRemainder(java.math.BigInteger.valueOf(58))
            sb.append(B58_ALPHABET[r.toInt()])
            num = q
        }
        for (b in raw) { if (b == 0.toByte()) sb.append('1') else break }   // turned round with the rest: they lead
        return sb.reverse().toString()
    }

    /** Keep only the address body for display: strip scheme prefixes and any query. */
    private fun String.canonical(): String =
        trim().substringBefore('?').removePrefix("tetnic:b58:").removePrefix("tetnic:").removePrefix("b58:")

    internal fun hex(b: ByteArray): String = b.joinToString("") { "%02x".format(it.toInt() and 0xFF) }
}