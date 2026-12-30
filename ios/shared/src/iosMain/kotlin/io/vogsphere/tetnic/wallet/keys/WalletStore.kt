@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)
package io.vogsphere.tetnic.wallet.keys

import android.content.Context
import android.content.SharedPreferences
import androidx.fragment.app.FragmentActivity
import io.vogsphere.tetnic.wallet.ui.PhoneUnlock
import io.vogsphere.tetnic.wallet.ui.UnlockDeclinedException
import io.vogsphere.tetnic.wallet.ui.UnlockNotSetupException
import io.vogsphere.tetnic.wallet.wallet.WalletSend
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.lang.Character
import java.util.Base64

/**
 * The phone wallet store — the device facade over the three pure pieces:
 *  - [WalletVault]         the word state machine (create / confirm / restore),
 *  - [WalletSecureStore]   the sealed entropy (Secure Enclave ECIES; the face/code on EVERY open),
 *  - [WalletIndex]         the two persisted lists (sets + wallets), as one JSON in SharedPreferences.
 *
 * This is the only wallet file that touches a device: it reads/writes the index, drives the Face ID / code
 * prompt, and hands the unlocked entropy to [WalletSend] to sign. It holds no key of its own and draws no
 * screen of its own (the pages own the screens; Claude wires them).
 *
 * THE WORDS ARE WRITTEN DOWN ONCE. One sealed 24-word set serves every group root and every wallet number
 * (Claude, 2026-12-17): [begin] makes a fresh set only when the phone has none yet, and a later wallet reuses
 * it with the lowest free number for its root. The address is computed once at creation and stored PLAIN (so a
 * balance can be shown without the finger); the entropy never leaves the seal except inside [sign]/[words],
 * and is zeroed the moment it is used.
 *
 * THE GATE is [WalletVault.isEnabled]; [list], [forget] and [rename] only touch the plain list and always work.
 *
 * iOS, written beside the Android file on Claude's card (dac929eaf6d0, 2026-12-27): same public functions, the
 * index and the rules word for word, only the unlock and the seal different. Android carries a Cipher into a
 * CryptoObject so the prompt unlocks it; on iOS the sealing key asks the chip for itself, so there is no
 * Cipher to pass around — [openEntropy] calls [WalletSecureStore.open] and the prompt appears there. Sealing
 * uses the PUBLIC key and does not ask (Claude's point 3), so the prompt is shown BEFORE it, as Android's
 * finish does. The opened words are held as short as Android does and the bytes are overwritten after use.
 *
 * iOS has no Dispatchers.IO in this coroutines version (internal on native), so the chip work goes on
 * Dispatchers.Default: the same idea, off the main thread.
 *
 * NOT TESTABLE as a whole (the Secure Enclave and the prompt exist only on a device) — the pure half,
 * [chainIdOf], is unit-tested in WalletStoreTest; the rest is exercised on the phone (Claude's build) and by
 * [keysSelfTest].
 */
class WalletStore(private val context: Context) {

    private val prefs: SharedPreferences
        get() = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** See [WalletVault.isEnabled]. */
    val isEnabled: Boolean get() = WalletVault.isEnabled

    // ---- reading -----------------------------------------------------------------------------------------

    /** The wallets on this phone, as stored (plain — address, name, root, number; no key material). */
    fun list(): List<PhoneWallet> = load().wallets

    // ---- creating a wallet -----------------------------------------------------------------------------

    /**
     * Begin creating a wallet for [chainId] (exactly [WalletAddress.CHAIN_ID_BYTES] bytes, else refused). The
     * FIRST wallet on the phone gets a fresh 24-word set — [PendingWallet.Fresh.words], held in memory and shown
     * ONCE, saved only by [finish] after [WalletVault.confirm]. A later wallet REUSES the person's existing set
     * ([PendingWallet.Reuse]) and takes the lowest free number for this root, so the words are written once.
     */
    fun begin(chainId: ByteArray, name: String): PendingWallet {
        requireEnabled()
        require(chainId.size == WalletAddress.CHAIN_ID_BYTES) {
            "the chain id is ${WalletAddress.CHAIN_ID_BYTES} bytes, got ${chainId.size}"
        }
        val index = load()
        return if (index.sets.isEmpty()) {
            PendingWallet.Fresh(WalletVault.create(), chainId, name.trim())
        } else {
            PendingWallet.Reuse(index.sets.first().id, chainId, name.trim())
        }
    }

    /**
     * The second half of [begin]. For [PendingWallet.Fresh], [typed] must be the words the user read back —
     * [WalletVault.confirm] refuses a mismatch and only a confirmed set is sealed (the unlock seals it). For
     * [PendingWallet.Reuse] there are no new words: the existing set is opened and the wallet takes the lowest
     * free number for the root. Needs the unlock (the key demands the face/code per use).
     */
    suspend fun finish(activity: FragmentActivity, pending: PendingWallet, typed: List<String>? = null): PhoneWallet {
        requireEnabled()
        return when (pending) {
            is PendingWallet.Fresh -> {
                val ref = WalletVault.confirm(pending.created, typed ?: pending.created.words)
                // The prompt BEFORE the seal: sealing with the public key does not ask by itself (Claude's point 3).
                if (!unlock(activity, "Unlock your wallet", "Face ID or the code to seal your new wallet")) {
                    throw UnlockDeclinedException("The unlock was declined — the wallet was not saved")
                }
                val sealed = withContext(Dispatchers.Default) { WalletSecureStore.seal(ref.entropy) }
                val set = WordSet(WalletIndex.newSetId(), Base64.getEncoder().encodeToString(sealed))
                val root = WalletSend.hex(pending.chainId)
                val number = WalletIndex.lowestFreeNumber(load().wallets, root)
                val address = WalletSend.addressB58(ref, pending.chainId)
                val wallet = PhoneWallet(set.id, root, number, pending.name, address, java.lang.System.currentTimeMillis())
                save(WalletIndex.put(load(), set, wallet))
                ref.entropy.fill(0)
                wallet
            }
            is PendingWallet.Reuse -> {
                val entropy = openEntropy(activity, pending.setId, "Unlock your wallet", "Face ID or the code to add a wallet")
                try {
                    val root = WalletSend.hex(pending.chainId)
                    val number = WalletIndex.lowestFreeNumber(load().wallets, root)
                    val address = WalletSend.addressB58(WalletVault.WalletRef(entropy, number), pending.chainId)
                    val wallet = PhoneWallet(pending.setId, root, number, pending.name, address, java.lang.System.currentTimeMillis())
                    val index = load()
                    save(IndexedWallets(index.sets, WalletIndex.addWallet(index.wallets, wallet)))
                    wallet
                } finally {
                    entropy.fill(0)
                }
            }
        }
    }

    // ---- restoring a wallet from its words --------------------------------------------------------------

    /**
     * Bring a wallet back from its 24 words on this phone: [typed] decodes (checksum-checked), the entropy is
     * sealed under a new set and the wallet saved at [number] on [chainId]. The same words at the same number
     * always give the same keypair, so this is the wallet [begin] made earlier — on a different phone.
     */
    suspend fun restore(activity: FragmentActivity, typed: List<String>, chainId: ByteArray, name: String, number: Int = 0): PhoneWallet {
        requireEnabled()
        require(chainId.size == WalletAddress.CHAIN_ID_BYTES) {
            "the chain id is ${WalletAddress.CHAIN_ID_BYTES} bytes, got ${chainId.size}"
        }
        require(number >= 0) { "the wallet number is not negative" }
        val entropy = RecoveryWords.decode(typed) // checksum-checked; throws on a mistyped or foreign set
        try {
            if (!unlock(activity, "Unlock your wallet", "Face ID or the code to save the restored wallet")) {
                throw UnlockDeclinedException("The unlock was declined — the wallet was not restored")
            }
            val sealed = withContext(Dispatchers.Default) { WalletSecureStore.seal(entropy) }
            val set = WordSet(WalletIndex.newSetId(), Base64.getEncoder().encodeToString(sealed))
            val root = WalletSend.hex(chainId)
            val address = WalletSend.addressB58(WalletVault.WalletRef(entropy, number), chainId)
            val wallet = PhoneWallet(set.id, root, number, name.trim(), address, java.lang.System.currentTimeMillis())
            save(WalletIndex.put(load(), set, wallet))
            return load().wallets.first { it.address == address }
        } finally {
            entropy.fill(0)
        }
    }

    // ---- signing ---------------------------------------------------------------------------------------

    /**
     * Sign one transfer from [wallet] and hand back the SUBMITTED bytes ([WalletSend.Signed.signedWithHeader]).
     * The unlock opens the sealed entropy, [WalletSend.send] builds and signs the wire, and the entropy is
     * zeroed the moment it is used. [expectedChainId] pins the currency: pass the wallet's OWN root (as a
     * ByteArray) and a recipient on any other group is refused here on the phone (Claude, 2026-12-17).
     * [txnCount] is the wallet's txn_count for this transfer — the wire's `sends` field, which the account
     * state owns; this store never guesses it.
     */
    suspend fun sign(
        activity: FragmentActivity,
        wallet: PhoneWallet,
        recipient: String,
        amount: Long,
        txnCount: Long,
        expectedChainId: ByteArray?,
    ): WalletSend.Signed {
        requireEnabled()
        val entropy = openEntropy(activity, wallet.set, "Unlock your wallet", "Face ID or the code to sign")
        try {
            val ref = WalletVault.WalletRef(entropy, wallet.number)
            return withContext(Dispatchers.Default) { WalletSend.send(ref, recipient, amount, txnCount, expectedChainId) }
        } finally {
            entropy.fill(0)
        }
    }

    /** Signs with [wallet] that it takes one code with coins ([io.vogsphere.tetnic.wallet.wallet.Gift.claim]); the text is built there, never handed in. */
    suspend fun takeCode(activity: FragmentActivity, wallet: PhoneWallet, offer: String, at: Long): String {
        requireEnabled()
        val entropy = openEntropy(activity, wallet.set, "Take the coins", "Face ID or the code to sign that they are for you")
        try {
            return withContext(Dispatchers.Default) { io.vogsphere.tetnic.wallet.wallet.Gift.claim(WalletVault.WalletRef(entropy, wallet.number), wallet.root, offer, wallet.address, at) }
        } finally {
            entropy.fill(0)
        }
    }

    // ---- showing the words ------------------------------------------------------------------------------

    /** The 24 recovery words of [wallet], shown ONLY after the same face/code (the entropy is re-derived). */
    suspend fun words(activity: FragmentActivity, wallet: PhoneWallet): List<String> {
        requireEnabled()
        val entropy = openEntropy(activity, wallet.set, "Your 24 words", "Face ID or the code to show them")
        try {
            return RecoveryWords.encode(entropy)
        } finally {
            entropy.fill(0)
        }
    }

    // ---- forgetting and renaming (plain index only) ----------------------------------------------------

    /**
     * Forget [wallet]: drop it from the index and — when it was the LAST wallet of its set — drop the sealed
     * set too ([WalletIndex.forget]). The Secure Enclave key is NEVER deleted here; only a seal and the entries go.
     */
    fun forget(wallet: PhoneWallet) {
        val index = load()
        save(WalletIndex.forget(index.wallets, index.sets, wallet))
    }

    /** Rename [wallet], keeping set, root, number, address and createdMs. */
    fun rename(wallet: PhoneWallet, name: String) {
        val index = load()
        save(IndexedWallets(index.sets, WalletIndex.rename(index.wallets, wallet, name.trim())))
    }

    // ---- the device plumbing ----------------------------------------------------------------------------

    /**
     * Open a sealed set: the sealed bytes -> the chip, which asks for the face/code itself, -> entropy.
     * The caller zeroes it when done. A declined prompt stays a declined prompt (UnlockDeclinedException),
     * never a keychain failure.
     */
    private suspend fun openEntropy(activity: FragmentActivity, setId: String, title: String, subtitle: String): ByteArray {
        val sealed = sealedBytesFor(setId)
        // The block check first (a phone with nothing set up is told what to set up), as Android's unlock does.
        PhoneUnlock.blockReason(activity)?.let { throw UnlockNotSetupException(it) }
        return try {
            withContext(Dispatchers.Default) { WalletSecureStore.open(sealed) }
        } catch (e: UnlockDeclinedException) {
            throw UnlockDeclinedException("The unlock was declined or failed — nothing was opened")
        }
    }

    /** The prompt for sealing, which cannot ask by itself. True when the person authenticated. */
    private suspend fun unlock(activity: FragmentActivity, title: String, subtitle: String): Boolean {
        PhoneUnlock.blockReason(activity)?.let { throw UnlockNotSetupException(it) }
        return PhoneUnlock.authenticate(activity, title, subtitle)
    }

    private fun sealedBytesFor(setId: String): ByteArray {
        val set = load().sets.firstOrNull { it.id == setId }
            ?: throw IllegalStateException("the word set for this wallet is missing (id $setId)")
        return runCatching { Base64.getDecoder().decode(set.sealed) }
            .getOrElse { throw IllegalStateException("the sealed wallet blob is corrupted (set $setId)") }
    }

    /** Throws when the list is damaged: taking it as empty would write over the sealed words with the next change. */
    private fun load(): IndexedWallets =
        prefs.getString(KEY_INDEX, null)?.let { WalletIndex.fromJsonWhole(it) } ?: IndexedWallets(emptyList(), emptyList())

    /** Returns only when it is on the disk. A wallet that is shown to the person, and paid into, must be there after a crash. */
    private fun save(index: IndexedWallets) =
        check(prefs.edit().putString(KEY_INDEX, WalletIndex.toJson(index.sets, index.wallets)).commit()) { "The wallet could not be saved on this phone. Is it full?" }

    private fun requireEnabled() {
        check(isEnabled) { "The keys on the phone are not switched on yet." }
    }

    companion object {
        private const val PREFS = "phone_wallets"
        private const val KEY_INDEX = "index"
    }
}

/**
 * The words of a wallet being created, held in memory between [WalletStore.begin] and [WalletStore.finish].
 * Nothing here is persisted — the entropy lives only until [finish] seals it (or is dropped).
 */
sealed class PendingWallet {
    abstract val chainId: ByteArray
    abstract val name: String

    /** The first wallet on the phone: a fresh 24-word set, shown ONCE, confirmed and sealed by finish. */
    data class Fresh(val created: WalletVault.Created, override val chainId: ByteArray, override val name: String) : PendingWallet() {
        /** The 24 words to show the user exactly once. */
        val words: List<String> get() = created.words
    }

    /** A later wallet: the person's existing set is reused (no new words); the lowest free number is taken. */
    data class Reuse(val setId: String, override val chainId: ByteArray, override val name: String) : PendingWallet()
}

/**
 * The chain id (32 bytes) from whatever form the group root arrives in: 64 hex characters — what the scanned QR
 * code and TetnicEntry.keychainRoot carry — or a "b58:"-prefixed / plain base58 of exactly 32 bytes, what the
 * tetnic answers as "chain". Anything else throws (Claude, answer card d0efe87432aa, 2026-12-17). Pure; no key,
 * no chain format, JVM-testable.
 */
fun chainIdOf(root: String): ByteArray {
    val s = root.trim()
    require(s.isNotEmpty()) { "the chain id is empty" }
    if (s.length == HEX_CHAIN_ID_LEN && s.all { it in HEX_DIGITS }) {
        return ByteArray(WalletAddress.CHAIN_ID_BYTES) { i ->
            ((Character.digit(s[2 * i], 16) shl 4) + Character.digit(s[2 * i + 1], 16)).toByte()
        }
    }
    val bytes = base58Decode(s.removePrefix("b58:"))
    require(bytes.size == WalletAddress.CHAIN_ID_BYTES) {
        "the chain id is ${WalletAddress.CHAIN_ID_BYTES} bytes; this decodes to ${bytes.size}"
    }
    return bytes
}

private const val HEX_CHAIN_ID_LEN = 64
private const val HEX_DIGITS = "0123456789abcdefABCDEF"
private const val B58_ALPHABET = "123456789ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz"

/** Base58 decode (Bitcoin alphabet), the same algorithm [WalletSend] uses for addresses. */
private fun base58Decode(s: String): ByteArray {
    var zeros = 0
    while (zeros < s.length && s[zeros] == '1') zeros++
    var num = java.math.BigInteger.ZERO
    for (c in s) {
        val idx = B58_ALPHABET.indexOf(c)
        require(idx >= 0) { "invalid base58 character: '$c'" }
        num = num.multiply(java.math.BigInteger.valueOf(58)).add(java.math.BigInteger.valueOf(idx.toLong()))
    }
    val bytes = num.toByteArray().let { if (it.size > 1 && it[0] == 0.toByte()) it.copyOfRange(1, it.size) else it }
    return ByteArray(zeros) + bytes
}
