package io.vogsphere.tetnic.wallet

import io.vogsphere.tetnic.wallet.keys.WalletKeysNative
import io.vogsphere.tetnic.wallet.keys.WalletVault
import io.vogsphere.tetnic.wallet.wallet.PqSigning
import io.vogsphere.tetnic.wallet.wallet.TetnicEntry
import io.vogsphere.tetnic.wallet.wallet.WalletClient
import io.vogsphere.tetnic.wallet.wallet.WalletSend
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.security.MessageDigest

/**
 * A payment signed as the phone signs it, against a trial group. Runs only when asked for: WALLET_TRIAL="<url> <file with the
 * access key> <group root> <address to pay>". The wallet is a throwaway one; without coins the test prints its address and stops.
 */
class WalletTrialTest {
    @Test
    fun paysOnceAndOnlyOnce() {
        val how = System.getenv("WALLET_TRIAL").orEmpty().split(" ").filter { it.isNotBlank() }
        assumeTrue("WALLET_TRIAL is not set", how.size == 4)
        WalletKeysNative.load(); PqSigning.load()
        val (url, key, root, to) = how
        val client = WalletClient(TetnicEntry("trial", url, root, "Trial", java.io.File(key).readText().trim()))
        val wallet = WalletVault.WalletRef(MessageDigest.getInstance("SHA-256").digest("a throwaway wallet for trials".toByteArray()), 0)
        val chain = WalletSend.decodeAddress(to).copyOf(32)
        val me = WalletSend.addressB58(wallet, chain)
        val (had, sends) = client.balance(me)
        println("TRIAL wallet $me has $had, counter $sends")
        assumeTrue("no coins yet", had > 0)

        val minor = 12_500_000_000L
        val signed = WalletSend.send(wallet, to, minor, sends, chain).signedWithHeader
        val from = System.nanoTime()
        val paid = client.submit(signed)
        println("TRIAL paid in block ${paid.epoch}, ${(System.nanoTime() - from) / 1_000_000} ms, left ${paid.balance}")
        assertEquals(had - minor, paid.balance)
        assertEquals(had - minor, client.balance(me).first)

        fun refused(what: String, bytes: ByteArray) {
            val r = runCatching { client.submit(bytes) }.exceptionOrNull()
            println("TRIAL $what: $r")
            assertTrue(what, r is WalletClient.Refused)
        }
        refused("the same payment again", signed)
        refused("one byte changed", signed.clone().also { it[it.size - 40] = (it[it.size - 40] + 1).toByte() })
        refused("more than there is", WalletSend.send(wallet, to, had * 2, client.balance(me).second, chain).signedWithHeader)
        assertEquals("nothing more was taken", had - minor, client.balance(me).first)
        println("TRIAL history " + client.history(me).steps.take(3))
    }
}
