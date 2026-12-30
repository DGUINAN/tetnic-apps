package io.vogsphere.tetnic.wallet.ui

import android.content.Context
import androidx.fragment.app.FragmentActivity
import io.vogsphere.tetnic.wallet.keys.PendingWallet
import io.vogsphere.tetnic.wallet.keys.PhoneWallet
import io.vogsphere.tetnic.wallet.keys.WalletStore
import io.vogsphere.tetnic.wallet.keys.chainIdOf
import io.vogsphere.tetnic.wallet.ui.screens.PhoneSigner
import io.vogsphere.tetnic.wallet.wallet.Gift
import io.vogsphere.tetnic.wallet.wallet.KeptBy
import io.vogsphere.tetnic.wallet.wallet.Purse
import io.vogsphere.tetnic.wallet.wallet.TetnicEntry
import io.vogsphere.tetnic.wallet.wallet.WalletClient
import io.vogsphere.tetnic.wallet.wallet.WalletSend
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The wallets whose key is on this phone, for the pages: what is in them (asked from a tetnic of their group), new ones, and signing. */
class PhoneWallets(context: Context) {
    private val store = WalletStore(context.applicationContext)
    val on get() = store.isEnabled

    private fun rootOf(e: TetnicEntry) = WalletSend.hex(chainIdOf(e.keychainRoot))
    private fun find(p: Purse) = store.list().firstOrNull { it.address == p.address } ?: throw IllegalStateException("This wallet is not on this phone.")

    /** Those of the group of [e]. */
    fun of(e: TetnicEntry): List<Purse> {
        if (!on) return emptyList()
        val root = rootOf(e)
        return store.list().filter { it.root == root }.map { w ->
            val (balance, sends) = WalletClient(e).balance(w.address)
            Purse(KeptBy.Phone, w.address, w.name, e.id, balance, sends)
        }
    }

    /** The same wallets without asking anybody. A wallet of this phone never vanishes from the page because a line is down (2026-12-28). */
    fun offline(e: TetnicEntry): List<Purse> {
        if (!on) return emptyList()
        val root = rootOf(e)
        return store.list().filter { it.root == root }.map { w -> Purse(KeptBy.Phone, w.address, w.name, e.id, 0, 0, known = false) }
    }

    fun begin(e: TetnicEntry, name: String): PendingWallet = store.begin(chainIdOf(e.keychainRoot), name)
    suspend fun finish(a: FragmentActivity, e: TetnicEntry, p: PendingWallet) = checked(e, store.finish(a, p))
    suspend fun bringBack(a: FragmentActivity, e: TetnicEntry, words: List<String>, name: String) = checked(e, store.restore(a, words, chainIdOf(e.keychainRoot), name))

    /**
     * Before an address is shown to anybody, the tetnic must know it as one of its own chain: coins sent to an address that was made
     * for another chain are lost. If it says no, the wallet goes; if it does not answer, it stays, and is read again later.
     */
    private suspend fun checked(e: TetnicEntry, w: PhoneWallet): Purse = withContext(Dispatchers.IO) {
        val (balance, sends) = try { WalletClient(e).balance(w.address) }
            catch (no: WalletClient.Refused) { if (no.status == 400) store.forget(w); throw no }
        Purse(KeptBy.Phone, w.address, w.name, e.id, balance, sends)
    }

    /** The finger or the PIN, then the bytes of the payment. An address of another group is refused here, on the phone. */
    fun signer(a: FragmentActivity): PhoneSigner? = if (!on) null else object : PhoneSigner {
        override suspend fun sign(from: Purse, to: String, minor: Long): ByteArray {
            val w = find(from)
            return store.sign(a, w, to, minor, from.sends, chainIdOf(w.root)).signedWithHeader
        }
    }

    // ---- a code with coins: its group may be one this phone has never seen, so there is no tetnic entry to ask ----

    /** The name of a wallet of this phone in the group with this id (hex), or null: then one is made when the coins are taken. */
    fun nameIn(group: String): String? = if (!on) null else store.list().firstOrNull { it.root == group }?.name

    /**
     * The signed text that takes the code for a wallet of this phone, made now if there is none. [key]: the gift's own key, which signs
     * for a personal gift; without it the wallet signs, after the finger or the PIN. [group] was reckoned from the group's first keys.
     */
    suspend fun take(a: FragmentActivity, group: String, code: Gift.Code, at: Long): String {
        val w = store.list().firstOrNull { it.root == group } ?: store.finish(a, store.begin(chainIdOf(group), "My wallet"))
        val seed = code.seed ?: return store.takeCode(a, w, code.offer, at)
        return withContext(Dispatchers.IO) { Gift.claim(Gift.keyOf(seed), group, code.offer, w.address, at) }
    }

    suspend fun words(a: FragmentActivity, p: Purse): List<String> = store.words(a, find(p))
}
