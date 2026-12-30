package io.vogsphere.tetnic.wallet.keys

import java.security.SecureRandom
import org.json.JSONArray
import org.json.JSONObject

/**
 * The wallet-key vault: create, confirm and restore the recovery-word flow WITHOUT a page (Claude, M-11). This is the pure state machine over [RecoveryWords] and
 * [WalletSeed]; it holds no key, opens no Keystore, draws no screen and starts no key derivation.
 *
 * The seed derivation is fixed for ever with the first real wallet: a change later needs a new wallet number or a migration.
 *
 * Flow:
 *  - create(): 32 fresh entropy bytes -> 24 words (shown ONCE). Nothing is saved here; saving is the vault's job
 *    once the user has confirmed.
 *  - confirm(typed): the user retypes the words; this checks they decode and equal the created set. Only a confirmed
 *    set may be saved.
 *  - restore(typed, walletNumber): words -> entropy (checksum-checked) -> seed -> the same keypair the create made.
 */
object WalletVault {

    /** The single gate, on in every build. The derivation is fixed for every wallet made with it; a change later needs a new wallet number or a migration. */
    val isEnabled = true

    private val random = SecureRandom()

    /**
     * A wallet is one (word set, wallet number) pair; the same words at different numbers are different wallets.
     * The wallet number ranges 0 .. 2^31-1 (the whole range of a Kotlin Int); a negative number is refused (Garkbit,
     * via Claude, 2026-12-17).
     */
    data class WalletRef(val entropy: ByteArray, val walletNumber: Int) {
        override fun equals(other: Any?) = other is WalletRef && walletNumber == other.walletNumber &&
            entropy.contentEquals(other.entropy)

        override fun hashCode() = 31 * entropy.contentHashCode() + walletNumber
    }

    /** Result of create(): the words to show the user exactly once, plus the ref needed to confirm/restore. */
    data class Created(val words: List<String>, val ref: WalletRef)

    /** Generate a fresh 24-word set. Pure: no storage, no key. */
    fun create(): Created {
        val entropy = ByteArray(RecoveryWords.ENTROPY_BYTES).also(random::nextBytes)
        return Created(RecoveryWords.encode(entropy), WalletRef(entropy, walletNumber = 0))
    }

    /**
     * Confirm step: [typed] must be the words the user read back. Returns the confirmed ref, or throws if the typed
     * words do not decode or do not match [created]. Callers save only after this succeeds.
     */
    fun confirm(created: Created, typed: List<String>): WalletRef {
        val typedEntropy = RecoveryWords.decode(typed)
        require(typedEntropy.contentEquals(created.ref.entropy)) { "the typed words do not match the ones shown" }
        return created.ref
    }

    /**
     * Restore: typed words -> entropy -> seed for [walletNumber] (0 .. 2^31-1). Returns the seed the native Falcon
     * keygen consumes; the same words at the same wallet number always give the same seed, so the same keypair.
     */
    fun restore(typed: List<String>, walletNumber: Int = 0): ByteArray {
        val entropy = RecoveryWords.decode(typed)
        return WalletSeed.derive(entropy, walletNumber)
    }

    /** The seed for a known ref (used by the vault once it is enabled), without re-typing. */
    fun seedFor(ref: WalletRef, seedBytes: Int = WalletSeed.DEFAULT_SEED_BYTES): ByteArray =
        WalletSeed.derive(ref.entropy, ref.walletNumber, seedBytes)
}

/**
 * One sealed 24-word set: a random id and the sealed entropy. [sealed] is base64 of the blob
 * [WalletSecureStore.sealWith] produced (IV || AES-GCM ciphertext). One word set serves every group root and
 * every wallet number, so the person writes the words down ONCE (Claude, 2026-12-17).
 */
data class WordSet(val id: String, val sealed: String)

/**
 * One wallet on the phone: which [WordSet] it belongs to ([set]), which group root it lives on ([root], the
 * 64 hex characters of TetnicEntry.keychainRoot), its wallet [number], the person's [name], its [address] (base58, stored in
 * the PLAIN so balances can be shown without the finger), and [createdMs]. Pure data — no Keystore, no screen.
 */
data class PhoneWallet(
    val set: String,
    val root: String,
    val number: Int,
    val name: String,
    val address: String,
    val createdMs: Long,
)

/** The two lists together, as decoded from the persisted JSON. */
data class IndexedWallets(val sets: List<WordSet>, val wallets: List<PhoneWallet>)

/**
 * The pure phone-wallet index: the two lists (sets + wallets), add/remove, the lowest free wallet number per
 * group root, and the JSON both ways. NO Keystore, NO SharedPreferences, NO screen — this is the part Claude
 * asked to be JVM-tested (2026-12-17). Persistence (reading/writing the JSON string in SharedPreferences
 * "phone_wallets") and the fingerprint gate live in the device facade, not here.
 */
object WalletIndex {

    private val random = SecureRandom()

    /** A fresh set id: 8 random hex characters (4 bytes). */
    fun newSetId(): String = ByteArray(4).also(random::nextBytes).joinToString("") { "%02x".format(it) }

    /**
     * The lowest wallet number not already used on [root] (numbers start at 0 in every group). A new wallet for
     * an existing root takes the first free number, so the same words grow 0, 1, 2, ... per group.
     */
    fun lowestFreeNumber(wallets: List<PhoneWallet>, root: String): Int {
        val used = wallets.asSequence().filter { it.root == root }.map { it.number }.toSet()
        var n = 0
        while (used.contains(n)) n++
        return n
    }

    /**
     * Puts [set] and its [wallet] into [old]. When the phone has this wallet already (the same words typed again, or after the
     * screen lock was taken away), nothing is doubled: all wallets of the old set move to the new seal of the same words.
     */
    fun put(old: IndexedWallets, set: WordSet, wallet: PhoneWallet): IndexedWallets {
        val same = old.wallets.firstOrNull { it.address == wallet.address } ?: return IndexedWallets(old.sets + set, old.wallets + wallet)
        return IndexedWallets(old.sets.filterNot { it.id == same.set } + set, old.wallets.map { if (it.set == same.set) it.copy(set = set.id) else it })
    }

    /** Like [fromJson], but nothing may be left out: what is not read would be gone with the next change. */
    fun fromJsonWhole(json: String): IndexedWallets {
        val o = JSONObject(json); val got = fromJson(json)
        check(got.sets.size == o.getJSONArray("sets").length() && got.wallets.size == o.getJSONArray("wallets").length()) { "the list of wallets on this phone is damaged" }
        return got
    }

    fun addSet(sets: List<WordSet>, set: WordSet): List<WordSet> = sets + set

    fun addWallet(wallets: List<PhoneWallet>, wallet: PhoneWallet): List<PhoneWallet> = wallets + wallet

    /**
     * Forget [wallet]: drop it from the wallet list, and — when it was the LAST wallet of its set — drop the
     * sealed set too (Claude: "when it was the last wallet of its set it also removes the sealed blob"). The
     * Keystore key is NEVER touched here; only the seal and the index entries. Returns the two new lists.
     */
    fun forget(wallets: List<PhoneWallet>, sets: List<WordSet>, wallet: PhoneWallet): IndexedWallets {
        val remainingWallets = wallets.filterNot { it == wallet }
        val stillUsed = remainingWallets.any { it.set == wallet.set }
        val remainingSets = if (stillUsed) sets else sets.filterNot { it.id == wallet.set }
        return IndexedWallets(remainingSets, remainingWallets)
    }

    /** Rename [wallet] to [name], keeping everything else (set, root, number, address, createdMs). */
    fun rename(wallets: List<PhoneWallet>, wallet: PhoneWallet, name: String): List<PhoneWallet> =
        wallets.map { if (it == wallet) it.copy(name = name) else it }

    /** The two lists as one JSON object: {"sets":[{id,sealed}], "wallets":[{set,root,number,name,address,createdMs}]}. */
    fun toJson(sets: List<WordSet>, wallets: List<PhoneWallet>): String {
        val setArr = JSONArray()
        sets.forEach { s -> setArr.put(JSONObject().put("id", s.id).put("sealed", s.sealed)) }
        val walletArr = JSONArray()
        wallets.forEach { w ->
            walletArr.put(
                JSONObject()
                    .put("set", w.set)
                    .put("root", w.root)
                    .put("number", w.number)
                    .put("name", w.name)
                    .put("address", w.address)
                    .put("createdMs", w.createdMs),
            )
        }
        return JSONObject().put("sets", setArr).put("wallets", walletArr).toString()
    }

    /** Decode [json] back into the two lists. A missing or malformed list decodes as empty; a wallet missing a
     *  required field is skipped rather than crashing the whole index (the app must still start). */
    fun fromJson(json: String): IndexedWallets {
        val root = JSONObject(json)
        val sets = mutableListOf<WordSet>()
        val setArr = root.optJSONArray("sets") ?: JSONArray()
        for (i in 0 until setArr.length()) {
            val o = setArr.optJSONObject(i) ?: continue
            val id = o.optString("id", "")
            val sealed = o.optString("sealed", "")
            if (id.isNotEmpty() && sealed.isNotEmpty()) sets.add(WordSet(id, sealed))
        }
        val wallets = mutableListOf<PhoneWallet>()
        val walletArr = root.optJSONArray("wallets") ?: JSONArray()
        for (i in 0 until walletArr.length()) {
            val o = walletArr.optJSONObject(i) ?: continue
            if (!o.has("set") || !o.has("root") || !o.has("number") || !o.has("name") || !o.has("address") || !o.has("createdMs")) continue
            wallets.add(
                PhoneWallet(
                    set = o.getString("set"),
                    root = o.getString("root"),
                    number = o.getInt("number"),
                    name = o.getString("name"),
                    address = o.getString("address"),
                    createdMs = o.getLong("createdMs"),
                ),
            )
        }
        return IndexedWallets(sets, wallets)
    }
}