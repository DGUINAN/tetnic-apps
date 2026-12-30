package io.vogsphere.tetnic.wallet

import io.vogsphere.tetnic.wallet.keys.RecoveryWords
import io.vogsphere.tetnic.wallet.keys.WalletAddress
import io.vogsphere.tetnic.wallet.keys.WalletKeysNative
import io.vogsphere.tetnic.wallet.keys.WalletVault
import io.vogsphere.tetnic.wallet.wallet.WalletSend
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.util.Base64

/**
 * THE SAME 24 WORDS, THE SAME ADDRESS, ON EVERY PHONE (Prax, 2026-12-27, Claude's card e7904fa0ad34).
 *
 * The iPhone builds its own native key library, so the question the release has to answer is not "does the
 * code look the same" but: does a phone running the iOS library restore the SAME address from the SAME words
 * as a phone running Android's? Three fixed vectors answer that, and they are the last layer of the proof in
 * the layers under them (the 20 Falcon seed→pk vectors, NIST's ML-KEM keygen
 * vectors, the BIP-39 word vectors) are checked by their own tests, so a mismatch here means the derivation
 * path, not a primitive.
 *
 * WORD SET: the BIP-39 all-zero-entropy TEST set ("abandon" x23 + "about") — a published test vector, never a
 * wallet anyone can hold money in. Claude's condition, 2026-12-27: "24 words of the public BIP39 test kind,
 * never real ones".
 * CHAIN: the golden fixture's founding chain, base64 5Rzsuu+35Q1IwDMOV+uBsr5NRhGN5IOHwnFhQumhBk4= — the same
 * chain the end-to-end test and t42s-golden.json use, so the address formula is the one the chain agrees with.
 * WALLETS: numbers 0, 1 and 2 of that one word set — the wallet number is part of the seed, so three words
 * sets are not needed to prove the number is mixed in correctly.
 *
 * The expected strings below were produced on the host build of libtetnicwalletkeys (the split library, after
 * walletkeys_core.inc, sha256 0b77751df2b9780c3063a3d43a008de080c4b8a5126ab95841a9e17a3dedd63e) and are the
 * strings the iOS self-test must print. If the iOS library gives a different string, the library is wrong:
 * nothing here is iOS-specific, and the address code is shared Kotlin.
 *
 * Runs on the JVM against the HOST build, skipped when it is absent (the WalletKeysNativeTest pattern):
 *   app/src/main/cpp/walletkeys/build/host/libtetnicwalletkeys.so
 */
class WalletAddressVectorsTest {

    private val hostSo = File("src/main/cpp/walletkeys/build/host/libtetnicwalletkeys.so")

    private val chainId: ByteArray =
        Base64.getDecoder().decode("5Rzsuu+35Q1IwDMOV+uBsr5NRhGN5IOHwnFhQumhBk4=")

    /** The public BIP-39 test set: 32 zero entropy bytes. Never a real wallet. */
    private val words: List<String> = RecoveryWords.encode(ByteArray(32))

    @Test
    fun threeWalletsFromTheTestWordsHaveFixedAddresses() {
        assumeTrue("the host build of libtetnicwalletkeys is absent", hostSo.exists())
        WalletKeysNative.load()

        assertArrayEquals("the test word set must decode to the zero entropy it is named for",
            ByteArray(32), RecoveryWords.decode(words))

        // Measured on the host build of the SPLIT library (sha256 0b77751d…), 2026-12-27, JDK 21, and pinned
        // here. No address was written down before the library produced it.
        val expected = listOf(
            "7Csb35LbAHAMSCv7hMWUf9YNJNxPoQfEonfTJGS1gJLTqEV99AGrSbyoFAKAKFDy3vgJoye9pabs5",
            "7Csb35LbAHAMSCv7hMWUf9YNJNxPoQfEonfTJGS1gJLTiwHBR58psH1XNxZMAQVrmqKsubJzsmmif",
            "7Csb35LbAHAMSCv7hMWUf9YNJNxPoQfEonfTJGS1gJLTVJJiJ2Mpk3agCpXHnrHxp5WaodJcZA3XU",
        )
        for (n in 0..2) {
            val ref = WalletVault.WalletRef(ByteArray(32), walletNumber = n)
            val envelope = WalletSend.userKeyEnvelope(ref)
            assertEquals("the 'K' envelope is 2475 bytes (Falcon-512 pk + ML-KEM-1024 pk)",
                2475, envelope.size)
            val address = WalletSend.deriveAddress(ref, chainId)
            assertEquals("a member address is 56 bytes", 56, address.size)
            assertArrayEquals("the address's own checksum must validate",
                WalletAddress.checksumOf(address), address.copyOfRange(52, 56))
            assertArrayEquals("the address names its home chain", chainId, address.copyOfRange(0, 32))
            val b58 = WalletSend.base58Encode(address)
            println("WALLET-ADDRESS-VECTOR $n $b58")
            assertEquals("wallet $n of the test words, on the fixture chain", expected[n], b58)
        }
    }
}
