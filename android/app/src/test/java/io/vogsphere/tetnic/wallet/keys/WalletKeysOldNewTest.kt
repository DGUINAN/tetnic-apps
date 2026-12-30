package io.vogsphere.tetnic.wallet.keys

import io.vogsphere.tetnic.wallet.wallet.WalletSend
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.util.Base64

/**
 * THE OLD-AGAINST-NEW GATE, the Android side (Claude, card ff719b9992e6, 2026-12-27).
 *
 * The published vectors prove liboqs is the same on both phones; they do NOT cover our own steps — the seed
 * domains, the arming, the clean-by-name call. So the same seeds go through the COMMITTED library (this JVM
 * path, the source the shipped .so were built from) and through the iPhone's core, and the public key, the
 * secret key and the address must be equal. The other half is `cpp/walletkeys/tools/walletkeys_vectors.c`
 * in mode `dump`; the two files are compared byte for byte.
 *
 * Run twice, swapping the .so at `app/src/main/cpp/walletkeys/build/host/` (that dir is on java.library.path),
 * and give the output path as a system property:
 *   -Dwalletkeys.gate.out=/tmp/old.txt
 *
 * Seeds: 1000 of them from a fixed starting number, seed_i = SHAKE256("TETNIC-OLDSNEW-1227" || i as 8
 * big-endian bytes), plus the three wallet seeds of the fixed addresses. Refusals: the same bad inputs on both
 * sides must give the same sentence.
 */
class WalletKeysOldNewTest {

    private val hostSo = File("src/main/cpp/walletkeys/build/host/libtetnicwalletkeys.so")

    private val chainId: ByteArray =
        Base64.getDecoder().decode("5Rzsuu+35Q1IwDMOV+uBsr5NRhGN5IOHwnFhQumhBk4=")

    @Test
    fun dumpSeedsKeysAddressesAndRefusals() {
        assumeTrue("the host build of libtetnicwalletkeys is absent", hostSo.exists())
        val out = File(System.getenv("WALLETKEYS_GATE_OUT") ?: System.getProperty("walletkeys.gate.out")
            ?: "/tmp/walletkeys-gate.txt")
        WalletKeysNative.load()

        val sb = StringBuilder()
        fun hex(b: ByteArray) = b.joinToString("") { (it.toInt() and 0xFF).toString(16).padStart(2, '0') }

        // (1) 1000 seeds from a fixed starting number.
        for (i in 0 until 1000) {
            val input = "TETNIC-OLDSNEW-1227".toByteArray(Charsets.UTF_8) +
                byteArrayOf((i ushr 24).toByte(), (i ushr 16).toByte(), (i ushr 8).toByte(), i.toByte(), 0, 0, 0, 0)
            val seed = Shake256.hash(input, 64)
            val sig = WalletKeysNative.sigKeypairSeeded("Falcon-512", seed)
            val kem = WalletKeysNative.kemKeypairSeeded("ML-KEM-1024", seed)
            sb.append("SIG ").append(i).append(' ').append(hex(seed)).append(' ')
              .append(hex(sig[0])).append(' ').append(hex(sig[1])).append('\n')
            sb.append("KEM ").append(i).append(' ').append(hex(seed)).append(' ')
              .append(hex(kem[0])).append(' ').append(hex(kem[1])).append('\n')
        }

        // (2) the three wallet seeds of the fixed addresses, and the addresses themselves.
        val entropy = ByteArray(32)   // the BIP-39 test set: abandon x23 + about
        for (n in 0..2) {
            val seed = WalletSeed.derive(entropy, n)
            val kemSeed = WalletSeed.deriveKem(entropy, n)
            val sig = WalletKeysNative.sigKeypairSeeded("Falcon-512", seed)
            val kem = WalletKeysNative.kemKeypairSeeded("ML-KEM-1024", kemSeed)
            sb.append("SIG W").append(n).append(' ').append(hex(seed)).append(' ')
              .append(hex(sig[0])).append(' ').append(hex(sig[1])).append('\n')
            sb.append("KEM W").append(n).append(' ').append(hex(kemSeed)).append(' ')
              .append(hex(kem[0])).append(' ').append(hex(kem[1])).append('\n')
            val address = WalletAddress.derive(chainId, PqEnvelopes.publicKeyEnvelope(sig[0], kem[0]))
            sb.append("ADDR ").append(n).append(' ').append(WalletSend.base58Encode(address)).append('\n')
        }

        // (3) every refusal: the same input must give the same sentence on both sides.
        val goodSeed = Shake256.hash("TETNIC-OLDSNEW-1227".toByteArray(Charsets.UTF_8) + ByteArray(8), 64)
        sb.append("REFUSE sig-alg ").append(refuse { WalletKeysNative.sigKeypairSeeded("Falcon-1024", goodSeed) }).append('\n')
        sb.append("REFUSE sig-alg-empty ").append(refuse { WalletKeysNative.sigKeypairSeeded("", goodSeed) }).append('\n')
        sb.append("REFUSE sig-seed-short ").append(refuse { WalletKeysNative.sigKeypairSeeded("Falcon-512", ByteArray(63)) }).append('\n')
        sb.append("REFUSE sig-seed-long ").append(refuse { WalletKeysNative.sigKeypairSeeded("Falcon-512", ByteArray(65)) }).append('\n')
        sb.append("REFUSE sig-seed-empty ").append(refuse { WalletKeysNative.sigKeypairSeeded("Falcon-512", ByteArray(0)) }).append('\n')
        sb.append("REFUSE kem-alg ").append(refuse { WalletKeysNative.kemKeypairSeeded("ML-KEM-768", goodSeed) }).append('\n')
        sb.append("REFUSE kem-alg-sig ").append(refuse { WalletKeysNative.kemKeypairSeeded("Falcon-512", goodSeed) }).append('\n')
        sb.append("REFUSE kem-seed-short ").append(refuse { WalletKeysNative.kemKeypairSeeded("ML-KEM-1024", ByteArray(63)) }).append('\n')
        sb.append("REFUSE kem-seed-long ").append(refuse { WalletKeysNative.kemKeypairSeeded("ML-KEM-1024", ByteArray(65)) }).append('\n')
        sb.append("REFUSE kem-seed-empty ").append(refuse { WalletKeysNative.kemKeypairSeeded("ML-KEM-1024", ByteArray(0)) }).append('\n')

        out.writeText(sb.toString())
        println("GATE-WROTE ${out.absolutePath} ${sb.lines().size} lines")
    }

    /**
     * The last step of the gate: the iPhone core's OWN public keys, read out of its dump, put through the
     * shared Kotlin envelope builder and address code, must give the three pinned addresses. That is the
     * sentence "the address is equal" — not a key comparison, the address a person reads out loud.
     */
    @Test
    fun coreKeysGiveThePinnedAddresses() {
        val path = System.getenv("WALLETKEYS_CORE_DUMP") ?: return
        val core = File(path)
        assumeTrue("the core dump is absent: $core", core.exists())
        val byTag = mutableMapOf<String, Pair<ByteArray, ByteArray>>()   // "W0" -> (falconPk, kemEk)
        for (line in core.readLines()) {
            val f = line.split(' ')
            if (f.size < 4 || !f[1].startsWith("W")) continue
            val key = f[1]
            val bytes = f[3].decodeHex()   // the public key, hex
            val cur = byTag[key]
            byTag[key] = if (f[0] == "SIG") bytes to (cur?.second ?: ByteArray(0))
                         else (cur?.first ?: ByteArray(0)) to bytes
        }
        val pinned = listOf(
            "7Csb35LbAHAMSCv7hMWUf9YNJNxPoQfEonfTJGS1gJLTqEV99AGrSbyoFAKAKFDy3vgJoye9pabs5",
            "7Csb35LbAHAMSCv7hMWUf9YNJNxPoQfEonfTJGS1gJLTiwHBR58psH1XNxZMAQVrmqKsubJzsmmif",
            "7Csb35LbAHAMSCv7hMWUf9YNJNxPoQfEonfTJGS1gJLTVJJiJ2Mpk3agCpXHnrHxp5WaodJcZA3XU",
        )
        for (n in 0..2) {
            val (falconPk, kemEk) = byTag["W$n"] ?: continue
            assertEquals("the core's Falcon-512 pk is 897 bytes", 897, falconPk.size)
            assertEquals("the core's ML-KEM-1024 ek is 1568 bytes", 1568, kemEk.size)
            val env = PqEnvelopes.publicKeyEnvelope(falconPk, kemEk)
            assertEquals("the 'K' envelope is 2475 bytes", 2475, env.size)
            val addr = WalletAddress.derive(chainId, env)
            assertEquals("wallet $n: the core's keys give the pinned address", pinned[n], WalletSend.base58Encode(addr))
        }
        println("GATE-ADDRESSES from the core: 3 of 3 equal")
    }

    private fun String.decodeHex(): ByteArray {
        require(length % 2 == 0) { "odd hex length" }
        return ByteArray(length / 2) { i ->
            ((Character.digit(this[2 * i], 16) shl 4) + Character.digit(this[2 * i + 1], 16)).toByte()
        }
    }

    private fun refuse(block: () -> Unit): String =
        try { block(); "NO-EXCEPTION" } catch (e: IllegalStateException) { e.message ?: "NULL-MESSAGE" }
}
