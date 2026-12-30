package io.vogsphere.tetnic.wallet

import io.vogsphere.tetnic.wallet.keys.PqEnvelopes
import io.vogsphere.tetnic.wallet.keys.RecoveryWords
import io.vogsphere.tetnic.wallet.keys.WalletAddress
import io.vogsphere.tetnic.wallet.keys.WalletKeysNative
import io.vogsphere.tetnic.wallet.keys.WalletSeed
import io.vogsphere.tetnic.wallet.keys.WalletVault
import io.vogsphere.tetnic.wallet.wallet.PqSigning
import io.vogsphere.tetnic.wallet.wallet.T42s
import io.vogsphere.tetnic.wallet.wallet.WalletSend
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.util.Base64

/**
 * M-11/M-13 INTEGRATION — the END VECTOR (Claude's proof) and the SEND path, both checked end to end:
 *
 *   24 words typed (twice) → both seeded keypairs → the 'K' envelope (exactly 2475 bytes) → the 56-byte
 *   address, and on top of that a full signed T42s transfer whose bytes decompose back into the exact
 *   pieces the wire claims and whose signature verifies under liboqs.
 *
 * CHAIN ID USED: the golden fixture's founding chain — the chain of t42s-golden.json's self_address
 * (b58:7Csb35...), id base64 5Rzsuu+35Q1IwDMOV+uBsr5NRhGN5IOHwnFhQumhBk4= (pinned by
 * T42sGoldenTest.addressNamesTheFixtureChain). WORD SET USED: the BIP-39 all-zero-entropy test set
 * ("abandon" x23 + "about"), wallet number 0 — a valid 24-word set, deliberately NOT the fixture key:
 * a wallet derived from the fixture key would look like it holds the fixture's coins. Everything here is
 * deterministic by construction, so every result is reproducible.
 *
 * The chain-side acceptance of the phone's exact bytes (UserSignedArtifact decode + key.verify through
 * liboqs + the tetnic address re-derivation) is pinned on main:
 * reads the files emitted by [sendBytesForMainVerification] below, committed at
 * app/src/test/resources/wallet-send-verify.json. The two proofs meet at that file.
 *
 * These native tests run on the JVM against the HOST builds and are skipped when absent (the
 * WalletKeysNativeTest / PqSigningTest pattern):
 *   app/src/main/cpp/walletkeys/build/host/libtetnicwalletkeys.so  (seeded keygen)
 *   libtetnicpqc.so on java.library.path                            (Falcon sign/verify)
 */
class WalletEndToEndTest {

    private val hostSo = File("src/main/cpp/walletkeys/build/host/libtetnicwalletkeys.so")

    /** The golden fixture's founding chain id. */
    private val fixtureChainId: ByteArray =
        Base64.getDecoder().decode("5Rzsuu+35Q1IwDMOV+uBsr5NRhGN5IOHwnFhQumhBk4=")

    /** The fixture's own self address, bare b58 (a well-formed recipient for the send test). */
    private val fixtureSelfB58 = "7Csb35LbAHAMSCv7hMWUf9YNJNxPoQfEonfTJGS1gJLTh4EN8fXEHcwRyFqoxe6aRbDvnYWPpP4MY"

    /** The fixed test wallet: 32 zero entropy bytes ("abandon" x23 + "about"), wallet number 0. */
    private val wallet = WalletVault.WalletRef(ByteArray(32), walletNumber = 0)

    /** The fixed word set, typed. */
    private val words: List<String> = RecoveryWords.encode(ByteArray(32))

    companion object {
        private var loaded = false

        @JvmStatic
        private fun ensureLibs(): Boolean = synchronized(this) {
            if (!loaded) {
                WalletKeysNative.load()   // System.loadLibrary("tetnicwalletkeys") via java.library.path
                PqSigning.load()          // OqsJNI -> libtetnicpqc.so via java.library.path
                loaded = true
            }
            true
        }
    }

    private fun ensureLoaded() {
        assumeTrue("host libtetnicwalletkeys.so missing - build it: cpp/walletkeys/build.sh (TARGETS=host)",
            hostSo.exists())
        ensureLibs()
    }

    // ---- Deliverable 2: the end vector ----------------------------------------------------------------------

    /**
     * Words -> both keys -> 'K' envelope -> address, on the fixture chain:
     *  (a) the envelope is exactly 2475 bytes ('K' 0x4B | v1 | 1 | 0x11 | u16 897 | pk | 0x55 | u16 1568 | kemPk);
     *  (b) the words typed TWICE decode to the same entropy, the same seeds, the same keypairs, the same
     *      envelope and the same 56-byte address;
     *  (c) the address matches the chain's own derivation for that key + chainId: it re-composes exactly
     *      (RIPEMD160(SHA256(envelope ‖ "TET" ‖ chainId)) ‖ chk4, as WalletAddress documents — the fixture's
     *      real key->address match is pinned by T42sGoldenTest.addressIsTheEnvelopeHash against main's own
     *      the tetnic output, and on main VerifyPhoneSend re-derives THIS test's address through
     *      the tetnic from the committed bytes); base58 round-trips; the address's own checksum validates.
     */
    @Test
    fun endVectorWordsToEnvelopeToAddressOnFixtureChain() {
        ensureLoaded()

        // (b1) the words typed twice decode to the same entropy (decode is checksum-checked)
        val typedSecondTime: List<String> = words.toList()
        val entropy1 = RecoveryWords.decode(words)
        val entropy2 = RecoveryWords.decode(typedSecondTime)
        assertArrayEquals("the words typed twice decode to the same entropy", entropy1, entropy2)
        assertArrayEquals(ByteArray(32), entropy1)   // the fixed zero-entropy set

        val ref1 = WalletVault.WalletRef(entropy1, 0)
        val ref2 = WalletVault.WalletRef(entropy2, 0)

        // (b2) seeds and both keypairs: same twice
        val seed1 = WalletSeed.derive(entropy1, 0)
        val seed2 = WalletSeed.derive(entropy2, 0)
        assertEquals(64, seed1.size)
        assertArrayEquals("the same words give the same Falcon seed", seed1, seed2)
        assertArrayEquals("the same words give the same KEM seed",
            WalletSeed.deriveKem(entropy1, 0), WalletSeed.deriveKem(entropy2, 0))
        val kp1 = WalletKeysNative.sigKeypairSeeded("Falcon-512", seed1)
        val kp2 = WalletKeysNative.sigKeypairSeeded("Falcon-512", seed2)
        assertEquals(897, kp1[0].size)
        assertEquals(1281, kp1[1].size)
        assertArrayEquals("the same seed gives the same Falcon keypair", kp1[0], kp2[0])
        assertArrayEquals(kp1[1], kp2[1])
        val kem1 = WalletKeysNative.kemKeypairSeeded("ML-KEM-1024", WalletSeed.deriveKem(entropy1, 0))
        assertEquals(1568, kem1[0].size)
        assertEquals(3168, kem1[1].size)

        // (a) the 'K' envelope: exactly 2475 bytes, correct tags, identical for the words typed twice
        val env1 = WalletSend.userKeyEnvelope(ref1)
        val env2 = WalletSend.userKeyEnvelope(ref2)
        assertEquals(2475, env1.size)
        assertEquals(PqEnvelopes.SINGLE_ENTRY_KEY_LEN, env1.size)
        assertEquals(0x4B.toByte(), env1[0])                    // 'K'
        assertEquals(0x01.toByte(), env1[1])                    // format version 1
        assertEquals(0x11, env1[4].toInt() and 0xFF)            // Falcon-512 scheme id
        assertEquals(0x55, env1[7 + 897].toInt() and 0xFF)      // ML-KEM-1024 kem id
        assertArrayEquals("the envelope must be identical for the words typed twice", env1, env2)

        // (c) the address on the fixture chain
        val addr1 = WalletSend.deriveAddress(ref1, fixtureChainId)
        val addr2 = WalletSend.deriveAddress(ref2, fixtureChainId)
        assertEquals(56, addr1.size)
        assertArrayEquals("the address from the words typed twice must be the same", addr1, addr2)
        assertArrayEquals("the address embeds its home chain id", fixtureChainId, addr1.copyOfRange(0, 32))
        assertArrayEquals("the address's own checksum must validate (the chain's parse re-derives it)",
            WalletAddress.checksumOf(addr1), addr1.copyOfRange(52, 56))
        assertArrayEquals("WalletAddress.derive on the same envelope gives the same address",
            WalletAddress.derive(fixtureChainId, env1), WalletSend.deriveAddress(ref1, fixtureChainId))

        // the independent composition WalletAddress documents (hash ‖ chk4), recomputed here
        val md = java.security.MessageDigest.getInstance("SHA-256")
        md.update(env1); md.update("TET".toByteArray()); md.update(fixtureChainId)
        val hash = io.vogsphere.tetnic.wallet.keys.Ripemd160.getHash(md.digest())
        val extended = fixtureChainId + hash
        val md2 = java.security.MessageDigest.getInstance("SHA-256")
        md2.update(extended); md2.update("TET".toByteArray())
        val first = md2.digest()
        val chk4 = java.security.MessageDigest.getInstance("SHA-256").digest(first).copyOfRange(0, 4)
        assertArrayEquals("the address is the chain's documented composition over envelope ‖ TET ‖ chainId",
            extended + chk4, addr1)

        // base58 text stability + round trip
        val b58 = WalletSend.base58Encode(addr1)
        assertEquals(b58, WalletSend.base58Encode(WalletAddress.derive(fixtureChainId, WalletSend.userKeyEnvelope(ref2))))
        assertArrayEquals("base58 must round-trip to the same bytes", addr1, WalletSend.decodeAddress(b58))
        assertArrayEquals("the b58: prefixed form decodes to the same bytes", addr1, WalletSend.decodeAddress("b58:$b58"))
    }

    /**
     * The SAME derivation over the FIXTURE's own envelope must reproduce the golden self address — the
     * chain's derivation (the tetnic) for that key + chainId, byte-identical through the
     * phone's code. This is the fixture-address half of deliverable 2(c); the phone-words half is proven
     * deterministically above and on main through VerifyPhoneSend.
     */
    @Test
    fun chainDerivationForFixtureKeyMatchesGoldenAddress() {
        val golden = org.json.JSONObject(javaClass.getResource("/golden/t42s-golden.json")!!.readText())
        val env = Base64.getDecoder().decode(golden.getString("user_key").substringAfterLast(':'))
        assertEquals(PqEnvelopes.SINGLE_ENTRY_KEY_LEN, env.size)
        val selfBytes = WalletSend.decodeAddress(golden.getString("self_address"))
        assertArrayEquals("the golden address names the fixture chain", fixtureChainId, WalletAddress.chainIdOf(selfBytes))
        val self = WalletAddress.derive(WalletAddress.chainIdOf(selfBytes), env)
        val selfB58 = golden.getString("self_address").substringAfterLast(':')
        assertEquals(selfB58, WalletSend.base58Encode(self))
        assertEquals(fixtureSelfB58, WalletSend.base58Encode(self))
    }

    // ---- Deliverable 1: the send function --------------------------------------------------------------------

    /** The fixed send the cross-verify uses (also what [sendBytesForMainVerification] emits). */
    private val sendAmount = 12345L
    private val sendTxnCount = 7L

    /**
     * The send path end to end under liboqs: the signed bytes are produced by the app's own code
     * ([WalletSend.send]), decompose back into the exact pieces the wire claims, and the Falcon signature
     * verifies with liboqs over the wire's own bytes (what main verifies: art.wireFormat() == the unsigned
     * wire). The chain-side acceptance of the SAME bytes on main is pinned by wallet-send-verify.json +
     * VerifyPhoneSend (below), so this test and the main-side run are two halves of one proof.
     */
    @Test
    fun sendProducesSelfValidSignedBytes() {
        ensureLoaded()

        val signed = WalletSend.send(wallet, fixtureSelfB58, sendAmount, sendTxnCount, fixtureChainId)

        // the pieces
        assertEquals(2475, signed.userKeyEnvelope.size)
        assertArrayEquals("txId = SHA-256(signedWithHeader)", T42s.txId(signed.signedWithHeader), signed.txId)
        assertArrayEquals(fixtureChainId, signed.recipientChainId)
        assertEquals(fixtureSelfB58, signed.recipientAddressB58)

        // the withHeader bytes must decompose: prefix ‖ unsignedWire ‖ 01 ‖ bin('S' envelope), and the
        // unsigned wire must sit right after the header. The prefix is 28 bytes:
        //   PRESENT(1) ‖ DOMAIN_TET(8) ‖ utf("USERSIGART")(11) ‖ PRESENT(1) ‖ SAME_DOMAIN(1) ‖ utf("T42s")(6)
        // — recomposed here from T42s' own primitives so a format drift fails in this test, not in consensus.
        val md = java.security.MessageDigest.getInstance("SHA-256")
        fun vlong(n: Long): ByteArray {
            require(n >= 0)
            return when {
                n < (1L shl 7) -> byteArrayOf(n.toByte())
                n < (1L shl 14) -> byteArrayOf(((n ushr 8) or 0x80).toByte(), n.toByte())
                else -> error("test amounts must be small")
            }
        }
        fun bin(b: ByteArray) = vlong(b.size.toLong()) + b
        fun utf(s: String) = bin(s.toByteArray(Charsets.UTF_8))
        val domainTet = byteArrayOf(0x01) + utf("TET") + byteArrayOf(0, 0, 0, 1)
        val headerLen = (byteArrayOf(0x01) + domainTet + utf("USERSIGART") +
            byteArrayOf(0x01, 0x00) + utf("T42s")).size
        assertEquals(28, headerLen)
        assertTrue(signed.signedWithHeader.size > headerLen + signed.unsignedWire.size)
        assertTrue("the unsigned wire must sit inside the header",
            signed.signedWithHeader.copyOfRange(headerLen, headerLen + signed.unsignedWire.size)
                .contentEquals(signed.unsignedWire))
        assertEquals(0x01.toByte(), signed.signedWithHeader[headerLen + signed.unsignedWire.size])
        assertEquals(0x53.toByte(), signed.signatureEnvelope[0])   // the 'S' envelope tag
        // txId = SHA-256 over the submitted bytes; SHA-256 is one-shot here so the digest is cross-checked
        val mdCheck = java.security.MessageDigest.getInstance("SHA-256")
        assertArrayEquals("txId is the SHA-256 of the submitted bytes",
            mdCheck.digest(signed.signedWithHeader), signed.txId)

        // the signature verifies with liboqs over SHA-256(unsignedWire) — the message the chain signs
        // (BLSKeyPair.sign hashes first; measured against the golden vectors: the golden signature
        // verifies over SHA-256(wire) and fails over the raw wire).
        val (falconPk, _) = WalletKeysNative.sigKeypairSeeded("Falcon-512", WalletSeed.derive(wallet.entropy, 0))
        val rawSig = signed.signatureEnvelope.copyOfRange(23, signed.signatureEnvelope.size)
        val signedMessage = java.security.MessageDigest.getInstance("SHA-256").digest(signed.unsignedWire)
        assertTrue("the signature must verify with liboqs over SHA-256(the wire)",
            PqSigning.verify("Falcon-512", falconPk, signedMessage, rawSig))

        // determinism of the WHOLE send: same wallet+recipient+amount+txnCount -> identical signed bytes
        val again = WalletSend.send(wallet, "b58:$fixtureSelfB58", sendAmount, sendTxnCount, fixtureChainId)
        assertArrayEquals("the same send twice gives the same signed bytes", signed.signedWithHeader, again.signedWithHeader)
        assertArrayEquals(signed.signatureEnvelope, again.signatureEnvelope)
        assertArrayEquals(signed.txId, again.txId)

        // a different amount changes the bytes (the amount is signed); a different txn count changes them too
        val otherAmount = WalletSend.send(wallet, fixtureSelfB58, sendAmount + 1, sendTxnCount, fixtureChainId)
        val otherCount = WalletSend.send(wallet, fixtureSelfB58, sendAmount, sendTxnCount + 1, fixtureChainId)
        assertFalse(signed.signedWithHeader.contentEquals(otherAmount.signedWithHeader))
        assertFalse(signed.signedWithHeader.contentEquals(otherCount.signedWithHeader))
    }

    /** Refusals the send path must make before anything is signed. */
    @Test
    fun sendRefusesBadInputs() {
        ensureLoaded()
        fun refusals(what: String, block: () -> Any?) {
            var refused = false
            try { block() } catch (expected: IllegalArgumentException) { refused = true }
            assertTrue("$what must be refused", refused)
        }
        refusals("a non-base58 target") { WalletSend.send(wallet, "not-base58-0OIl", 1L, 0L) }
        refusals("a zero amount") { WalletSend.send(wallet, fixtureSelfB58, 0L, 0L) }
        refusals("a negative amount") { WalletSend.send(wallet, fixtureSelfB58, -5L, 0L) }
        refusals("a mistyped address") { WalletSend.send(wallet, fixtureSelfB58.dropLast(1), 1L, 0L) }
        refusals("a payment URI with a query") { WalletSend.send(wallet, "tetnic:$fixtureSelfB58?amount=9", 1L, 0L) }
        refusals("an address from another chain when a currency chain is expected") {
            WalletSend.send(wallet, fixtureSelfB58, 1L, 0L, ByteArray(32) { 9 })
        }
        refusals("a negative wallet number") {
            WalletSend.send(WalletVault.WalletRef(ByteArray(32), -1), fixtureSelfB58, 1L, 0L)
        }
    }

    /**
     * Claude (2026-12-17): "add one test where the same wallet signs for a recipient of another chain with
     * expectedRecipientChainId set, so that this check stays." The wallet lives on the fixture chain; the
     * recipient is a WELL-FORMED address on a DIFFERENT chain (so it passes base58/length/checksum and only
     * the currency check can catch it). The refusal must name BOTH chains, with the recipient's ACTUAL chain
     * first — pinning the corrected message (the two were previously swapped in the error text).
     */
    @Test
    fun crossChainRecipientIsRefusedWithBothChainsNamed() {
        ensureLoaded()
        fun hex(b: ByteArray) = b.joinToString("") { "%02x".format(it.toInt() and 0xFF) }

        val otherChainId = ByteArray(32) { ((it * 7 + 3) and 0xFF).toByte() }
        // a well-formed recipient address that names a DIFFERENT chain (derived, so its checksum is valid)
        val otherRecipientB58 = WalletSend.base58Encode(
            WalletAddress.derive(otherChainId, WalletSend.userKeyEnvelope(wallet))
        )
        assertArrayEquals("the test recipient must really name the other chain",
            otherChainId, WalletAddress.chainIdOf(WalletSend.decodeAddress(otherRecipientB58)))

        var message: String? = null
        try {
            WalletSend.send(wallet, otherRecipientB58, sendAmount, sendTxnCount, fixtureChainId)
        } catch (e: IllegalArgumentException) {
            message = e.message
        }
        assertTrue("a recipient from another chain must be refused when a currency chain is expected",
            message != null)
        val msg = message!!
        assertTrue("the error must name the recipient's ACTUAL chain", msg.contains(hex(otherChainId)))
        assertTrue("the error must name the expected currency chain", msg.contains(hex(fixtureChainId)))
        // the corrected order: the recipient's chain is named as the recipient's, BEFORE the currency's chain
        val recipientIdx = msg.indexOf(hex(otherChainId))
        val expectedIdx = msg.indexOf(hex(fixtureChainId))
        assertTrue("the recipient's chain must be named as the recipient's (before the currency's chain)",
            recipientIdx in 0 until expectedIdx)
    }

    /**
     * Emits the phone's signed bytes for main's VerifyPhoneSend (deterministic: same words, same recipient,
     * same amount, same txn count every run). Run via the Gradle JVM test task with
     *   -Dwallet.send.emit=true
     * which writes app/src/test/resources/wallet-send-verify.json (committed) containing the wallet's
     * words-independent pieces (chainId, recipient, amount, txnCount) plus the signed_with_header hex, the
     * unsigned_wire hex, the user_key hex and the expected phone address b58 — everything main needs to
     * decode, verify and re-derive the address without touching the words.
     */
    @Test
    fun emitBytesForMainVerification() {
        assumeTrue("set -Dwallet.send.emit=true to emit wallet-send-verify.json",
            System.getProperty("wallet.send.emit") == "true")
        ensureLoaded()

        val signed = WalletSend.send(wallet, fixtureSelfB58, sendAmount, sendTxnCount, fixtureChainId)
        val phoneAddressB58 = WalletSend.base58Encode(
            WalletSend.deriveAddress(wallet, fixtureChainId)
        )
        val sigEnv = signed.signatureEnvelope
        val json = org.json.JSONObject()
            .put("generator", "WalletEndToEndTest/WalletSend (tetnic-wallets android, M-11/M-13 integration)")
            .put("chain_id_b64", Base64.getEncoder().encodeToString(fixtureChainId))
            .put("recipient_b58", fixtureSelfB58)
            .put("amount", sendAmount)
            .put("txn_count", sendTxnCount)
            .put("wallet_number", wallet.walletNumber)
            .put("words_sha256", java.security.MessageDigest.getInstance("SHA-256")
                .digest(RecoveryWords.toPhrase(words).toByteArray())
                .joinToString("") { "%02x".format(it) })
            .put("phone_user_key_hex", signed.userKeyEnvelope.joinToString("") { "%02x".format(it.toInt() and 0xFF) })
            .put("phone_address_b58", phoneAddressB58)
            .put("unsigned_wire_hex", signed.unsignedWire.joinToString("") { "%02x".format(it.toInt() and 0xFF) })
            .put("signature_envelope_hex", sigEnv.joinToString("") { "%02x".format(it.toInt() and 0xFF) })
            .put("signature_raw_hex", sigEnv.copyOfRange(23, sigEnv.size).joinToString("") { "%02x".format(it.toInt() and 0xFF) })
            .put("signed_with_header_hex", signed.signedWithHeader.joinToString("") { "%02x".format(it.toInt() and 0xFF) })
            .put("tx_id_hex", signed.txId.joinToString("") { "%02x".format(it.toInt() and 0xFF) })
        val out = File("src/test/resources/wallet-send-verify.json")
        out.writeText(json.toString(2) + "\n")
        assertTrue("the emitted file must be non-empty", out.length() > 0)
        println("EMITTED ${out.absolutePath} (${out.length()} bytes); phone_address_b58=$phoneAddressB58")
    }
}