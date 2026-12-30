package io.vogsphere.tetnic.wallet.data

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.vogsphere.tetnic.wallet.ui.TetnicConnect
import io.vogsphere.tetnic.wallet.wallet.Bootstrap
import io.vogsphere.tetnic.wallet.wallet.AdminClient
import io.vogsphere.tetnic.wallet.wallet.Rights
import io.vogsphere.tetnic.wallet.wallet.TetnicEntry
import io.vogsphere.tetnic.wallet.wallet.TetnicStore
import io.vogsphere.tetnic.wallet.wallet.TokenGrant
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Saved tetnics grouped by the keychain (consensus group) they belong to. */
data class KeychainGroup(val keychainRoot: String, val entries: List<TetnicEntry>)

/**
 * One tetnic address for comparison (Claude, 2026-12-17, repair 2): no trailing slash, host in small
 * letters, so "https://Amd5900.ts.net:10000/" and "https://amd5900.ts.net:10000" are the same tetnic.
 * Pure (unit-testable).
 */
fun normalizedAddress(url: String): String {
    val trimmed = url.trim().trimEnd('/')
    return runCatching {
        val u = java.net.URL(trimmed)
        val port = if (u.port > 0) ":${u.port}" else ""
        "${u.protocol.lowercase()}://${u.host.lowercase()}$port${u.path}"
    }.getOrDefault(trimmed.lowercase())
}

/** Two addresses name the same tetnic (Claude, 2026-12-17, repair 2). Pure (unit-testable). */
fun sameAddress(a: String, b: String): Boolean = normalizedAddress(a) == normalizedAddress(b)

/**
 * The first of a group's machines that answers with the group's own first key generation, or null when none does. A machine that
 * answers with another group's is passed over like one that is away. [rootBytes] fetches and decodes; it may throw. Pure.
 */
fun firstThere(urls: List<String>, root: String, rootBytes: (String) -> ByteArray): String? =
    urls.firstOrNull { url -> runCatching { Bootstrap.verifyKeychainRootHash(url.trimEnd('/'), root, rootBytes) }.getOrDefault(false) }

/** Where the app starts: [root] is the group, [urls] its machines this phone may use, the wanted one first. [anchor]: the built-in group's id, else null. */
data class Home(val root: String, val label: String, val urls: List<String>, val anchor: String?)

/**
 * First the group used last; a phone that was never paired starts with the built-in group, its first machine first, then the next. In a group of their own the phone goes only to machines it has a key for. Pure.
 */
fun homesOf(saved: List<TetnicEntry>, lastUsed: String?, anchors: List<AnchorData.Anchor>): List<Home> {
    val ours = anchors.map { Home(it.keychainRoot, it.label, it.urls, it.id) }
    if (firstRun(saved)) return ours
    val last = saved.firstOrNull { it.id == lastUsed } ?: saved.first()
    if (last.keychainRoot.isBlank()) return emptyList()          // nothing to compare a machine with
    val others = saved.filter { it.id != last.id && it.keychainRoot == last.keychainRoot && it.token.isNotBlank() }
    return listOf(Home(last.keychainRoot, last.tokenLabel.ifBlank { TokenGrant.hostShortName(last.url) }, (listOf(last) + others).map { it.url }.distinct(), anchor = null)) + ours
}

/** The first machine that is there, group after group; null when there is none. Pure like [firstThere]. */
fun firstThere(homes: List<Home>, rootBytes: (String) -> ByteArray): Pair<Home, String>? =
    homes.firstNotNullOfOrNull { h -> firstThere(h.urls, h.root, rootBytes)?.let { h to it } }

/**
 * The warning when another machine than the wanted one stands in; null when that one answers. "the user does absolutely need to know why
 * they may not be seeing their wallets", so a person with a group of their own is told that as well. Pure.
 */
fun standInWarning(homes: List<Home>, found: Pair<Home, String>?): String? {
    val wanted = homes.first()
    if (found != null && found.first == wanted && found.second == wanted.urls.first()) return null
    val own = wanted.anchor == null
    val where = when {
        found == null -> (if (own) "${wanted.label} does not answer, and our machines do not either." else "None of our machines answers right now.") + " Is this phone on the internet?"
        found.first.root == wanted.root -> "${wanted.label} does not answer right now. You are on ${TokenGrant.hostShortName(found.second)}, another machine of the same group."
        else -> "${wanted.label} does not answer right now. You are on ${TokenGrant.hostShortName(found.second)}, in another group."
    }
    return if (own) "$where Your wallets at ${wanted.label} may not show until it answers again." else where
}

/** Reads the bytes of a first key generation from [url], the page /auth/chain-root.json. Blocking; throws when it does not answer. */
fun chainRootBytes(url: String): ByteArray = Bootstrap.parseChainRootResponse(publicPage(url))

/** A page anybody may read, as text. No key goes with it. Blocking; throws when nothing answers. */
fun publicPage(url: String): String {
    val c = java.net.URI(url).toURL().openConnection() as java.net.HttpURLConnection
    c.connectTimeout = 5_000; c.readTimeout = 5_000; c.instanceFollowRedirects = false
    return try { c.inputStream.use { it.readBytes().toString(Charsets.UTF_8) } } finally { c.disconnect() }
}

/**
 * The built-in groups that stay visible: those of which the person has no entry of their own, whichever of the group's machines it is
 * for. So the list shows one tetnic, their own with its key, and not the built-in one beside it saying "no access key yet". Pure.
 */
fun withoutOwnEntry(anchors: List<AnchorData.Anchor>, saved: List<TetnicEntry>): List<AnchorData.Anchor> =
    anchors.filter { a -> saved.none { s -> a.urls.any { sameAddress(it, s.url) } } }

/**
 * The entry id a claimed address's key is set on (Claude, 2026-12-17, repair 2): an entry the person
 * already saved for that address keeps its id — and with it its name — and only its key is replaced; a
 * fresh id is used when nothing is saved yet. Built-in anchors never count. Pure (unit-testable).
 */
fun claimedEntryId(tetnics: List<TetnicEntry>, address: String, freshId: String): String {
    val existing = tetnics.firstOrNull { !it.isAnchor && sameAddress(it.url, address) }
    return existing?.id ?: freshId
}

/**
 * The own entry a built-in row's "Get an access key" saves (Claude, 2026-12-17, repair 2): a built-in
 * entry is not editable, so the fetched key goes into the person's own entry for the same address — same
 * keychain, the host's short name as the label. Pure (unit-testable); [id] is injected so a test is stable.
 */
fun ownEntryForBuiltIn(builtIn: TetnicEntry, token: String, id: String): TetnicEntry = TetnicEntry(
    id = id,
    url = builtIn.url,
    keychainRoot = builtIn.keychainRoot,
    tokenLabel = TokenGrant.hostShortName(builtIn.url),
    token = token,
)

/** Group entries by keychainRoot, preserving first-seen order. Pure (unit-testable). */
fun groupTetnics(entries: List<TetnicEntry>): List<KeychainGroup> {
    val byRoot = LinkedHashMap<String, MutableList<TetnicEntry>>()
    for (e in entries) byRoot.getOrPut(e.keychainRoot) { mutableListOf() }.add(e)
    return byRoot.map { (root, list) -> KeychainGroup(root, list) }
}

/** A key this phone holds: [token] for the tetnic of [entry]. */
data class KeyChoice(val entry: TetnicEntry, val token: String)

/**
 * The keys of this phone that could stand in for the one [of] uses: the others for the same tetnic first, then those for the
 * other tetnics of its group. Each goes only to the tetnic it was made for: a key is a secret between the two. Pure.
 */
fun keyChoices(tetnics: List<TetnicEntry>, of: TetnicEntry): List<KeyChoice> {
    val same = tetnics.filter { it.id == of.id || sameAddress(it.url, of.url) }
    val group = if (of.keychainRoot.isBlank()) emptyList() else tetnics.filter { it.keychainRoot == of.keychainRoot && it !in same }
    return (same.flatMap { e -> (listOf(e.token) + e.others.reversed()).map { KeyChoice(e, it) } } + group.map { KeyChoice(it, it.token) })
        .filter { it.token.isNotBlank() && it.token != of.token }.distinctBy { it.token }
}

/** What this phone's key is at one tetnic. */
enum class KeyState { Admin, Ordinary, Refused, Silent, Asking, NoKey }

fun keyState(e: TetnicEntry, rights: Map<String, io.vogsphere.tetnic.wallet.wallet.Rights>, refused: Set<String>, silent: Set<String>): KeyState = when {
    e.token.isBlank() -> KeyState.NoKey
    e.id in refused -> KeyState.Refused
    e.id in silent -> KeyState.Silent
    rights[e.id]?.admin == true -> KeyState.Admin
    e.id in rights -> KeyState.Ordinary
    else -> KeyState.Asking
}

/** The tetnics whose machine cannot be shown, one row for each address, with the reason. An address with an administrator key is not among them. */
fun notAdministered(tetnics: List<TetnicEntry>, rights: Map<String, io.vogsphere.tetnic.wallet.wallet.Rights>, refused: Set<String>, silent: Set<String>): List<Pair<TetnicEntry, KeyState>> {
    val all = tetnics.map { it to keyState(it, rights, refused, silent) }
    // A tetnic that was an administrator's and is silent now keeps its machine row, marked there.
    val shown = all.filter { (e, s) -> s == KeyState.Admin || rights[e.id]?.admin == true }.map { normalizedAddress(it.first.url) }.toSet()
    return all.filter { normalizedAddress(it.first.url) !in shown }.sortedBy { it.second }.distinctBy { normalizedAddress(it.first.url) }
}

/** The default selection: the last-used entry, else the first. Pure (unit-testable). */
fun defaultSelection(entries: List<TetnicEntry>, lastUsedId: String?): TetnicEntry? =
    entries.firstOrNull { it.id == lastUsedId } ?: entries.firstOrNull()

/**
 * Fresh-install welcome gate: true when the user has saved no tetnic of their own.
 * Pre-seeded anchors do NOT count as saved — a fresh install lands on the welcome screen with the anchor
 * set as default. Pure (unit-testable).
 */
fun firstRun(entries: List<TetnicEntry>): Boolean = entries.none { !it.isAnchor }

/** Short display prefix of a keychain root hash (APP-R3). Pure (unit-testable). */
fun rootPrefix(root: String, len: Int = 8): String =
    if (root.length <= len) root else root.take(len) + "\u2026"

/**
 * App-wide tetnic selection (Claude, #3, 2026-12-15): the saved tetnics (provider keychain + access
 * token) and the current selection. ONE state shared by the top bar, the Tetnics screen and
 * ChatScreen — not a copy. The default is the last-used pair (TetnicStore.setLastUsed); changing it
 * may change the app's powers (server-side, per token). Bundled keychain+token, no migration.
 */
class TetnicsState(app: Application) : AndroidViewModel(app) {

    private val store = TetnicStore(app)

    data class Ui(
        val tetnics: List<TetnicEntry> = emptyList(),
        val selectedTetnicId: String? = null,
        val welcomeSeen: Boolean = false,
        /** What to tell the person when another machine stands in for the one they would start with. */
        val standIn: String? = null,
        val connect: Connect? = null,
        val myName: String = "",
        /** What each key may do, by entry id; nothing for a tetnic that has not answered yet. */
        val rights: Map<String, Rights> = emptyMap(),
        /** The entries whose key the tetnic has refused. */
        val refused: Set<String> = emptySet(),
        /** The entries whose tetnic did not answer when it was asked what its key may do. */
        val silent: Set<String> = emptySet(),
        /** A code that another app handed over (shared picture, shared text, opened link); "" when there was none in it. */
        val handed: String? = null,
        /** The code of a sign-in page that was scanned on another page: the sign-in page takes it. */
        val signIn: String? = null,
    )

    /** A connection being made, or how the last one ended. It lives here and not on a page, so that leaving the page cannot cut it off. */
    data class Connect(val busy: Boolean, val line: String, val failed: Boolean = false)

    /** Claims a scanned administrator code and fetches the access key; [Ui.connect] says how far it is. */
    fun connect(activity: androidx.fragment.app.FragmentActivity?, qr: Bootstrap.Qr, admin: Boolean = false) {
        if (_ui.value.connect?.busy == true) return
        if (activity == null) { _ui.update { it.copy(connect = Connect(false, "Please close the app, open it again and scan once more.", failed = true)) }; return }
        _ui.update { it.copy(connect = Connect(true, "Connecting…")) }
        viewModelScope.launch {
            val end = try {
                val line = TetnicConnect.connectAdminQr(getApplication(), activity, qr, this@TetnicsState, admin) { l -> _ui.update { it.copy(connect = Connect(true, l)) } }
                dismissWelcome()
                Connect(false, line)
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { Connect(false, e.message ?: "It did not work. Try again.", failed = true) }
            _ui.update { it.copy(connect = end) }
        }
    }

    /** Makes the person's first access key at the tetnic of a code to share, or another one with [existing] account, and opens that tetnic from now on. */
    fun signUp(qr: Bootstrap.Qr, name: String, email: String, password: String, existing: Boolean) {
        if (_ui.value.connect?.busy == true) return
        _ui.update { it.copy(connect = Connect(true, "Getting your access key…")) }
        if (!existing) setMyName(name)
        viewModelScope.launch {
            val end = try {
                val address = Bootstrap.singleAddress(qr)
                val label = TokenGrant.keyName(store.myName(), listOf(android.os.Build.MANUFACTURER, android.os.Build.MODEL).joinToString(" "))
                val key = withContext(Dispatchers.IO) { io.vogsphere.tetnic.wallet.wallet.SignUp(qr).firstKey(name, email, password, label, existing) }
                val fresh = Bootstrap.pairTetnicEntry(qr, key, TokenGrant.hostShortName(address))
                val id = claimedEntryId(_ui.value.tetnics, address, fresh.id)
                if (id == fresh.id) add(fresh) else { setToken(id, key); selectTetnic(id) }
                dismissWelcome()
                readRights()
                Connect(false, "Connected to ${TokenGrant.hostShortName(address)}. The app opens it from now on.")
            } catch (e: CancellationException) { throw e }
            catch (e: IllegalStateException) { Connect(false, e.message ?: "It did not work. Try again.", failed = true) }
            catch (e: Exception) { Connect(false, "It did not work: ${e.message ?: e.javaClass.simpleName}", failed = true) }
            _ui.update { it.copy(connect = end) }
        }
    }

    fun signIn(code: String?) = _ui.update { it.copy(signIn = code) }
    fun hand(code: String?) = _ui.update { it.copy(handed = code) }

    fun setMyName(name: String) { store.setMyName(name); _ui.update { it.copy(myName = name.trim()) } }

    fun connectSeen() = _ui.update { it.copy(connect = null) }

    private val _ui = MutableStateFlow(Ui())
    val ui: StateFlow<Ui> = _ui.asStateFlow()

    /** Which machine stands in for a built-in group whose first one is away, by anchor id. For this run of the app only. */
    private var answering: Map<String, String> = emptyMap()
    /** The entry that stands in for the one used last, until the person chooses or adds one. */
    private var standingIn: String? = null

    init { refresh(); startAtHome() }

    /** See [homesOf]. A machine that stands in is chosen for this run only; the one the person used last stays remembered. */
    private fun startAtHome() {
        val homes = homesOf(store.all(), store.lastUsedId(), AnchorData.anchors)
        if (homes.sumOf { it.urls.size } < 2) return          // nothing could stand in
        val before = _ui.value.selectedTetnicId
        viewModelScope.launch {
            val found = withContext(Dispatchers.IO) { firstThere(homes, ::chainRootBytes) }
            if (_ui.value.selectedTetnicId != before || firstRun(store.all()) != (homes.first().anchor != null)) return@launch   // the person has chosen meanwhile
            val group = found?.first?.anchor
            if (group != null) { answering = mapOf(group to found.second); refresh() }
            val at = group ?: found?.let { f -> _ui.value.tetnics.firstOrNull { !it.isAnchor && it.url == f.second && it.token.isNotBlank() }?.id }
            val warning = standInWarning(homes, found)
            if (warning != null) standingIn = at
            _ui.update { it.copy(standIn = warning, selectedTetnicId = at ?: it.selectedTetnicId) }
        }
    }

    /** Asks every tetnic what its key may do. The pages that are shown depend on it. */
    fun readRights() {
        val keys = _ui.value.tetnics.filter { it.token.isNotBlank() }
        _ui.update { u -> u.copy(rights = u.rights.filterKeys { id -> keys.any { it.id == id } }, refused = u.refused.filterTo(HashSet()) { id -> keys.any { it.id == id } }, silent = u.silent.filterTo(HashSet()) { id -> keys.any { it.id == id } }) }
        keys.forEach { k ->
            viewModelScope.launch {
                try {
                    val may = withContext(Dispatchers.IO) { AdminClient(k.url, k.token, 10_000).rights() }
                    // A key fetched meanwhile has its own answer coming.
                    if (_ui.value.tetnics.any { it.id == k.id && it.token == k.token }) _ui.update { it.copy(rights = it.rights + (k.id to may), refused = it.refused - k.id, silent = it.silent - k.id) }
                } catch (e: CancellationException) { throw e }
                catch (e: AdminClient.Refused) {
                    if (e.status == 401 && _ui.value.tetnics.any { it.id == k.id && it.token == k.token }) _ui.update { it.copy(refused = it.refused + k.id, rights = it.rights - k.id, silent = it.silent - k.id) }
                }
                catch (e: Exception) { _ui.update { it.copy(silent = it.silent + k.id) } }   // the pages stay as they are
            }
        }
    }

    fun refresh() {
        // Anchors first (pre-seeded, token-free), then the user's saved tetnics. Anchors are part of the
        // shared list so the top-bar chooser shows them and the selection resolves to them (amd5900 is the
        // fresh-install default via defaultSelection). They are never written to the store.
        // A built-in anchor whose address the person has saved of their own is hidden (Claude, 2026-12-17,
        // repair 2): after scanning amd5900 the list must show one amd5900 — their own, with the key —
        // not the built-in one beside it saying "no access key yet".
        val saved = store.all()
        val open = withoutOwnEntry(AnchorData.anchors, saved)
        val tetnics = AnchorData.entries(answering, AnchorData.anchors.filter { it in open || it.id in answering }) + saved
        _ui.update {
            it.copy(
                tetnics = tetnics,
                selectedTetnicId = defaultSelection(tetnics, standingIn ?: store.lastUsedId())?.id,
                welcomeSeen = store.welcomeSeen(),
                myName = store.myName(),
            )
        }
    }

    /**
     * Dismiss the first-run welcome: the welcome is a one-time intro. Continuing with the
     * default anchor tetnic enters the app; this persists that it was seen so a cold start does not re-show it.
     */
    fun dismissWelcome() {
        store.setWelcomeSeen()
        _ui.update { it.copy(welcomeSeen = true) }
    }

    fun selectTetnic(id: String) {
        store.setLastUsed(id); standingIn = null
        _ui.update { it.copy(selectedTetnicId = id, standIn = null) }
    }

    fun addTetnic(url: String, keychainRoot: String, tokenLabel: String, token: String) {
        val id = "tetnic-${System.currentTimeMillis()}"
        store.add(TetnicEntry(id, url.trimEnd('/'), keychainRoot, tokenLabel, token))
        store.setLastUsed(id); standingIn = null; answering = emptyMap()
        refresh()
    }

    /** Add a prepared entry (e.g. a PAIR QR via Bootstrap.pairTetnicEntry) and make it current. */
    fun add(entry: TetnicEntry) {
        store.add(entry)
        store.setLastUsed(entry.id); standingIn = null; answering = emptyMap()
        refresh()
    }

    fun removeTetnic(id: String) {
        if (AnchorData.anchors.any { it.id == id }) return  // built-in anchors are not removable
        store.remove(id)
        refresh()
    }

    /** Set a saved tetnic's access token (Claude, 2026-12-17: "Get an access key"). Anchors are not editable. */
    fun setToken(id: String, token: String) {
        if (AnchorData.anchors.any { it.id == id }) return
        store.setToken(id, token)
        refresh()
    }

    /** Goes on with another key: the same tetnic with that key, or another tetnic of the group. */
    fun use(choice: KeyChoice) {
        if (choice.entry.token != choice.token) setToken(choice.entry.id, choice.token)
        if (_ui.value.selectedTetnicId != choice.entry.id) selectTetnic(choice.entry.id)
    }

    /** Rename a saved tetnic (Claude, 2026-12-17, point 5). Anchors are not editable. */
    fun rename(id: String, label: String) {
        if (AnchorData.anchors.any { it.id == id }) return
        store.rename(id, label)
        refresh()
    }
}