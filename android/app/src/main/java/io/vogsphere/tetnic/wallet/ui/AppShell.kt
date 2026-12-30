package io.vogsphere.tetnic.wallet.ui

import io.vogsphere.tetnic.wallet.ui.components.JagCard
import io.vogsphere.tetnic.wallet.ui.components.TetIcons
import io.vogsphere.tetnic.wallet.ui.components.TourHost
import androidx.compose.ui.focus.focusProperties
import android.view.ViewTreeObserver
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Forum
import androidx.compose.material.icons.outlined.MailOutline
import io.vogsphere.tetnic.wallet.ui.screens.MessagesScreen
import io.vogsphere.tetnic.wallet.ui.screens.ConversationsScreen
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.Spa
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.ViewInAr
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.AdminPanelSettings
import androidx.compose.material.icons.outlined.Insights
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.MonitorHeart
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material.icons.outlined.QrCodeScanner
import androidx.compose.material.icons.outlined.Route
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.VpnKey
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import io.vogsphere.tetnic.wallet.research.ResearchClient
import io.vogsphere.tetnic.wallet.research.ResearchPart
import io.vogsphere.tetnic.wallet.research.ResearchState
import io.vogsphere.tetnic.wallet.ui.screens.ResearchScreen
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.vogsphere.tetnic.wallet.data.AppState
import io.vogsphere.tetnic.wallet.data.ChatState
import io.vogsphere.tetnic.wallet.data.TetnicsState
import io.vogsphere.tetnic.wallet.data.firstRun
import io.vogsphere.tetnic.wallet.data.rootPrefix
import io.vogsphere.tetnic.wallet.model.CurrencyId
import io.vogsphere.tetnic.wallet.model.Venue
import io.vogsphere.tetnic.wallet.ui.components.GroupEmblem
import io.vogsphere.tetnic.wallet.ui.components.MainButton
import io.vogsphere.tetnic.wallet.ui.components.Page
import io.vogsphere.tetnic.wallet.ui.components.Type
import io.vogsphere.tetnic.wallet.ui.components.listWidth
import io.vogsphere.tetnic.wallet.ui.components.pageLight
import io.vogsphere.tetnic.wallet.ui.screens.AboutScreen
import io.vogsphere.tetnic.wallet.ui.screens.AllKeysScreen
import io.vogsphere.tetnic.wallet.ui.screens.LogScreen
import io.vogsphere.tetnic.wallet.ui.screens.MyKeysScreen
import io.vogsphere.tetnic.wallet.ui.screens.DecisionsScreen
import io.vogsphere.tetnic.wallet.ui.screens.DevKeysScreen
import io.vogsphere.tetnic.wallet.ui.screens.PhonesScreen
import io.vogsphere.tetnic.wallet.ui.screens.RoutesScreen
import io.vogsphere.tetnic.wallet.ui.screens.ExplorerScreen
import io.vogsphere.tetnic.wallet.ui.screens.LiveScreen
import io.vogsphere.tetnic.wallet.ui.screens.TelemetryScreen
import io.vogsphere.tetnic.wallet.ui.screens.UsageHomeScreen
import io.vogsphere.tetnic.wallet.wallet.Rights
import io.vogsphere.tetnic.wallet.ui.screens.BootstrapScreen
import io.vogsphere.tetnic.wallet.ui.screens.ChatScreen
import io.vogsphere.tetnic.wallet.ui.screens.FirstRunScreen
import io.vogsphere.tetnic.wallet.ui.screens.HomeScreen
import io.vogsphere.tetnic.wallet.ui.screens.LoginApproveScreen
import io.vogsphere.tetnic.wallet.ui.screens.ManageScreen
import io.vogsphere.tetnic.wallet.ui.screens.MarketsScreen
import io.vogsphere.tetnic.wallet.ui.screens.MemoriesScreen
import io.vogsphere.tetnic.wallet.ui.screens.PairScreen
import io.vogsphere.tetnic.wallet.ui.screens.PlaygroundScreen
import io.vogsphere.tetnic.wallet.ui.screens.TetnicsScreen
import io.vogsphere.tetnic.wallet.ui.screens.VenuesScreen
import io.vogsphere.tetnic.wallet.ui.screens.WalletScreen
import io.vogsphere.tetnic.wallet.ui.theme.Tet
import kotlinx.coroutines.delay

enum class Dest(val label: String, val icon: ImageVector) {
    // M-33 (Claude, 2026-12-16, correction D): outlined icons as in the prototype.
    Home("Home", TetIcons.Home), Markets("Markets", TetIcons.Market),
    Wallet("Wallet", TetIcons.Wallet), Venues("Exchanges", TetIcons.Node),
    Bootstrap("Add tetnic", TetIcons.Wallet), Chat("Chat", TetIcons.Chat),
    Tetnics("Tetnics", TetIcons.Node),
    Playground("Playground", TetIcons.Play),
    // M-4 fault fix (2026-12-16): the login approval screen existed but no menu opened it. This entry
    // gives it a route. Under M-33 it lives in the Manage tab.
    Login("Approve login", TetIcons.Finger),
    // M-33 (Claude, 2026-12-16): the fifth tab. A hub for the secondary destinations above, which are
    // reached from here and keep Manage highlighted while they are open.
    Manage("Manage", TetIcons.Manage),
    // Version 9 (Claude, 2026-12-16): About under Manage — the bundled fonts' open-source licences.
    About("About", TetIcons.Doc),
    Memories("Memories", TetIcons.Doc),
    Usage("Usage", TetIcons.Usage), Keys("Access keys", TetIcons.Key),
    // The sixth tab and its pages: there when the chosen tetnic says that the key has the admin role.
    Research("Research", TetIcons.Memory),
    Admin("Admin", TetIcons.Gear), Telemetry("Telemetry", TetIcons.Pulse), AllKeys("All access keys", TetIcons.Key),
    Log("Log", TetIcons.Log), Phones("Phones", TetIcons.Phone), Routes("Models and routes", TetIcons.Route), Live("Live", TetIcons.Gauge), DevKeys("Developer keys", TetIcons.Key),
    Chain("Blockchain", TetIcons.Chain), Decisions("Decisions", TetIcons.Check),
    // The conversations of the runners: one's own under Manage, all of the tetnic under Admin.
    Conversations("Conversations", TetIcons.Talks), AllConversations("All conversations", TetIcons.Talks),
    Messages("Messages", TetIcons.Mail)
}

/** The tab that is lit for a page: its own, or that of the menu it was opened from. */
internal fun litTab(page: Dest, tabs: List<Dest>): Dest = when {
    page in tabs -> page
    page.underAdmin() && Dest.Admin in tabs -> Dest.Admin
    else -> Dest.Manage
}

/**
 * The key Jag is asked with on a page that has no tour of its own. The rule is `app/<destination>`; Telemetry is the
 * one page whose tour lives under the admin group in the member's memory pack (`page:app/admin/telemetry`), so
 * asking with the plain name found no memory and Jag answered without the texts the page teaches. Found by Prax,
 * 2026-12-20, the day the tours merged.
 */
internal fun jagPageKey(page: Dest): String =
    if (page == Dest.Telemetry) "app/admin/telemetry" else "app/" + page.name.lowercase()

fun Dest.underAdmin() = this == Dest.Telemetry || this == Dest.AllKeys || this == Dest.Log || this == Dest.Phones || this == Dest.Routes || this == Dest.Live || this == Dest.AllConversations || this == Dest.DevKeys

/** True for the destinations that live under the Manage tab (M-33 five-tab design). */
fun Dest.underManage() =
    this == Dest.Research || this == Dest.Tetnics || this == Dest.Bootstrap || this == Dest.Playground || this == Dest.Login || this == Dest.Venues || this == Dest.About || this == Dest.Memories || this == Dest.Usage || this == Dest.Keys || this == Dest.Chain || this == Dest.Conversations || this == Dest.Messages || this == Dest.Decisions

/** A pair selected in Markets: shown beside the list when wide, on its own page on a phone. */
data class PairRef(val venueUrl: String, val symbol: String)

/** Width at which the app switches to the unfolded layout (APP-R2): rail + two panes. */
val WIDE = 600.dp

/**
 * APP-R2: one pane with a bottom bar on a phone; a navigation rail and two panes when the screen is wide
 * (a foldable opened up). Re-evaluated on every size change, so folding/unfolding switches live.
 *
 * The top bar shows the current tetnic app-wide (Claude, #3 + M-33 correction G): the group picture,
 * the group's name in bold, the arrow for switching — no hash, no saved count. One tetnic selection
 * (TetnicsState) is shared by the top bar, the Tetnics screen and ChatScreen.
 */
@Composable
fun AppShell(
    state: AppState = viewModel(),
    tetnicsState: TetnicsState = viewModel(),
    chat: ChatState = viewModel(),
    onScreenChange: ((Dest) -> Unit)? = null,
) {
    val ui by state.ui.collectAsState()
    val tetnicsUi by tetnicsState.ui.collectAsState()
    val context = androidx.compose.ui.platform.LocalContext.current
    var persona by remember { mutableStateOf(Persona.chosen(context)) }
    var asksPersona by rememberSaveable { mutableStateOf(false) }
    var dest by rememberSaveable { mutableStateOf((persona ?: Persona.Everything).start(null)) }
    // An invite to a chat between people that came as a link: the Chat tab takes it from here.
    androidx.compose.runtime.LaunchedEffect(io.vogsphere.tetnic.wallet.ui.screens.PeopleLinks.invite) { if (io.vogsphere.tetnic.wallet.ui.screens.PeopleLinks.invite.isNotBlank()) dest = Dest.Chat }
    var askedMemory by rememberSaveable { mutableStateOf<String?>(null) }
    // A wallet address that was scanned on the page for tetnics, and a block that a payment leads to.
    var askedPay by rememberSaveable { mutableStateOf<String?>(null) }
    var askedBlock by rememberSaveable { mutableStateOf<Long?>(null) }
    var researchPart by rememberSaveable { mutableStateOf(ResearchPart.Deep) }
    // TEST-ONLY: notify the remote-control channel when the screen changes
    androidx.compose.runtime.LaunchedEffect(dest) {
        onScreenChange?.invoke(dest)
    }
    var pairUrl by rememberSaveable { mutableStateOf("") }
    var pairSym by rememberSaveable { mutableStateOf("") }
    val pair: PairRef? = if (pairUrl.isNotEmpty()) PairRef(pairUrl, pairSym) else null
    fun setPair(p: PairRef?) { pairUrl = p?.venueUrl ?: ""; pairSym = p?.symbol ?: "" }

    // A code with coins comes before the welcome and every question: it is what somebody new has in the hand.
    val gift = io.vogsphere.tetnic.wallet.ui.screens.GiftLinks.code
    if (gift.isNotBlank() && (persona == null || (firstRun(tetnicsUi.tetnics) && !tetnicsUi.welcomeSeen))) {
        Box(Modifier.fillMaxSize().pageLight()) { io.vogsphere.tetnic.wallet.ui.screens.GiftScreen(gift) }
        return
    }

    // First-run: no SAVED tetnic yet — show the welcome screen with
    // the pre-seeded anchor set as default. Anchors do not count as saved, so a fresh install lands here.
    // The welcome is dismissed by continuing with the default tetnic (TetnicsState.dismissWelcome), which
    // persists that it was seen; adding a tetnic also clears the gate via the shared selection.
    // The claimed tetnic is saved before its key arrives; the welcome stays until both are there.
    if ((firstRun(tetnicsUi.tetnics) || tetnicsUi.connect?.busy == true) && !tetnicsUi.welcomeSeen) {
        Box(Modifier.fillMaxSize().pageLight()) { FirstRunScreen(tetnicsState, androidx.compose.ui.platform.LocalContext.current) }
        return
    }

    // The one question; asked once, and again from the menu.
    val who = persona
    if (who == null || asksPersona) {
        BackHandler(enabled = asksPersona) { asksPersona = false }
        Box(Modifier.fillMaxSize().pageLight()) {
            io.vogsphere.tetnic.wallet.ui.screens.PersonaScreen(who) { p -> Persona.choose(context, p); persona = p; asksPersona = false; dest = p.start(tetnicsUi.rights[tetnicsUi.selectedTetnicId]) }
        }
        return
    }

    LaunchedEffect(tetnicsUi.handed) { if (tetnicsUi.handed != null) dest = Dest.Bootstrap }
    LaunchedEffect(tetnicsUi.signIn) { if (tetnicsUi.signIn != null) dest = Dest.Login }
    // A code is for one answer: once the page is left it is gone.
    LaunchedEffect(dest) { if (dest != Dest.Login) tetnicsState.signIn(null) }
    val chosen = tetnicsUi.tetnics.firstOrNull { it.id == tetnicsUi.selectedTetnicId }
    // Held here and not by its page: a question goes on while the person looks at something else.
    val researchScope = androidx.compose.runtime.rememberCoroutineScope()
    val research = remember(chosen?.id, chosen?.token) { ResearchState(ResearchClient(chosen?.url ?: "", chosen?.token ?: ""), researchScope) { askedBlock = it; dest = Dest.Chain } }
    LaunchedEffect(chosen?.url, chosen?.tokenLabel) { state.chooseTetnic(chosen?.let { Venue(it.url, currencyOf(it.keychainRoot), it.tokenLabel) }) }
    // Read again whenever the page that shows them opens: a key that was used up in the chat must not still say 50.
    val showsKeys = dest == Dest.Home || dest == Dest.Wallet
    LaunchedEffect(tetnicsUi.tetnics, showsKeys) { if (showsKeys) state.readUsage(tetnicsUi.tetnics) }
    val trouble = io.vogsphere.tetnic.wallet.ui.components.KeyTrouble
    LaunchedEffect(tetnicsUi.tetnics, trouble.count) { tetnicsState.readRights() }
    // Another page, another tetnic or another key: what was refused before does not count any more.
    LaunchedEffect(dest, chosen?.id, chosen?.token) { trouble.lacks = false }
    val rights = tetnicsUi.rights[tetnicsUi.selectedTetnicId]
    // Where am I: the title of the group comes up when the person arrives there, and when they ask.
    var titleAsked by remember { mutableStateOf(0) }
    val place = io.vogsphere.tetnic.wallet.ui.components.groupAt(chosen, titleAsked)
    val tabs = who.tabs(rights)
    val start = who.start(rights)
    val short = who.shortMenu(rights)
    // Another tetnic, or a key without the role: its admin pages are not this person's.
    LaunchedEffect(rights, chosen?.id) { if ((dest == Dest.Admin || dest.underAdmin()) && rights?.admin != true) dest = start }
    val life = LocalLifecycleOwner.current
    // Prices move only while somebody looks at them.
    if (dest == Dest.Home || dest == Dest.Markets) LaunchedEffect(life) {
        life.repeatOnLifecycle(Lifecycle.State.STARTED) { while (true) { delay(10_000); state.freshPrices() } }
    }

    BoxWithConstraints(Modifier.fillMaxSize().pageLight()) {
        // The room is measured here, once; every page is told.
        val size = sizeClassOf(maxWidth.value)
        val wide = railFor(size)
        val open: (PairRef) -> Unit = { setPair(it); dest = Dest.Markets }

        @Composable
        fun content(modifier: Modifier) = Column(modifier) {
            TetnicBar(tetnicsState, place.value?.face, onTitle = { titleAsked++ }, onOpenTetnics = { dest = Dest.Tetnics })
            // Unfolded, the pages under Manage stand beside its list; the memories have a list of their own.
            val inAdmin = dest == Dest.Admin || dest.underAdmin()
            val beside = menuBeside(size, dest) && (dest !in tabs || dest == Dest.Manage || dest == Dest.Admin)
            val page = if (beside && dest == Dest.Manage) Dest.Tetnics else if (beside && dest == Dest.Admin) Dest.Telemetry else dest
            val up: (() -> Unit)? = if (wide || dest in tabs) null else ({ dest = if (inAdmin) Dest.Admin else Dest.Manage })
            if (chosen != null && chosen.token.isNotBlank() && (chosen.id in tetnicsUi.refused || trouble.lacks))
                androidx.compose.runtime.key(chosen.id, chosen.token) {
                    io.vogsphere.tetnic.wallet.ui.screens.OtherKeys(tetnicsState, tetnicsUi.tetnics, chosen, valid = chosen.id !in tetnicsUi.refused, Modifier.padding(bottom = 12.dp)) { dest = Dest.Bootstrap }
                }
            Row(Modifier.fillMaxWidth().weight(1f)) {
                if (beside) {
                    ManageScreen(Modifier.width(listWidth(this@BoxWithConstraints.maxWidth - 92.dp - 36.dp)).fillMaxHeight(), admin = inAdmin, open = page, beside = true, short = short, rights = rights, onPersona = { asksPersona = true }, persona = who, top = { io.vogsphere.tetnic.wallet.ui.screens.AdminHint(tetnicsState, chosen, rights?.admin) }) { dest = it }
                    VerticalDivider(Modifier.padding(horizontal = 18.dp), 1.dp, Tet.Line)
                }
                Box(Modifier.weight(1f).fillMaxHeight()) { when (page) {
                    // Jag's tour of Home: the page marks its elements,
                    // the texts are in assets/tour.json and in the tetnic's memories.
                    Dest.Home -> TourHost("app/home", chosen?.url ?: "", chosen?.token ?: "") {
                        // The home of the app is "my business": an administrator lands on My machines, everybody
                        // else on My money, which is today's Home, unchanged (Views.tex §2). The rule is in
                        // HomeViews so the switch, the landing and the memory of the last view cannot disagree.
                        val adminIds = tetnicsUi.rights.filterValues { it.admin }.keys
                        val views = io.vogsphere.tetnic.wallet.ui.screens.HomeViews.available(adminIds.isNotEmpty())
                        // Only what the person picked is remembered: the rights arrive after the first picture, and the landing
                        // of an administrator would stay on My money for ever if it were fixed before.
                        var picked by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<io.vogsphere.tetnic.wallet.ui.screens.HomeView?>(null) }
                        val view = io.vogsphere.tetnic.wallet.ui.screens.HomeViews.restore(adminIds.isNotEmpty(), picked ?: who.homeView)
                        Column(Modifier.fillMaxSize())
                        {
                            io.vogsphere.tetnic.wallet.ui.screens.HomeViewSwitch(views, view, { picked = it })
                            when (view)
                            {
                                io.vogsphere.tetnic.wallet.ui.screens.HomeView.Machines -> TourHost("app/machines", chosen?.url ?: "", chosen?.token ?: "") {
                                    io.vogsphere.tetnic.wallet.ui.screens.MyMachinesScreen(
                                            tetnicsUi.tetnics, adminIds, { id -> tetnicsState.selectTetnic(id); dest = Dest.Telemetry },
                                            others = io.vogsphere.tetnic.wallet.data.notAdministered(tetnicsUi.tetnics, tetnicsUi.rights, tetnicsUi.refused, tetnicsUi.silent),
                                            rights = tetnicsUi.rights, onOther = { id -> tetnicsState.selectTetnic(id); dest = Dest.Manage }, onAsk = { tetnicsState.readRights() })
                                }
                                io.vogsphere.tetnic.wallet.ui.screens.HomeView.Groups,
                                io.vogsphere.tetnic.wallet.ui.screens.HomeView.Agents ->
                                    io.vogsphere.tetnic.wallet.ui.screens.ViewNeedsAttention("This view is the next step of the design; My money is today's Home.")
                                io.vogsphere.tetnic.wallet.ui.screens.HomeView.Money ->
                                    HomeScreen(ui, tetnicsUi.tetnics, wide, size = size, onGo = { dest = it }, onOpen = open, chosen = tetnicsUi.selectedTetnicId, onChoose = { tetnicsState.selectTetnic(it) })
                            }
                        }
                    }
                    Dest.Markets -> TourHost("app/markets", chosen?.url ?: "", chosen?.token ?: "") { if (wide) Row(Modifier.fillMaxSize()) {
                        // Unfolded: the list on the left, one market on the right; the first one until somebody picks.
                        val shown = pair?.takeIf { p -> ui.markets[p.venueUrl].orEmpty().any { it.pair.symbol == p.symbol } }
                            ?: ui.venues.firstNotNullOfOrNull { v -> ui.markets[v.baseUrl]?.firstOrNull()?.let { PairRef(v.baseUrl, it.pair.symbol) } }
                        MarketsScreen(ui, Modifier.width(listWidth(this@BoxWithConstraints.maxWidth - 92.dp - 36.dp)).fillMaxHeight(), selected = shown, onOpen = open)
                        VerticalDivider(Modifier.padding(horizontal = 18.dp), 1.dp, Tet.Line)
                        if (shown != null) PairScreen(ui, state, shown, Modifier.weight(1f).fillMaxHeight(), onBack = null)
                    } else {
                        val p = pair
                        if (p != null) PairScreen(ui, state, p, Modifier.fillMaxSize(), onBack = { setPair(null) })
                        else MarketsScreen(ui, Modifier.fillMaxSize(), selected = null, onOpen = open)
                    } }
                    Dest.Wallet -> TourHost("app/wallet", chosen?.url ?: "", chosen?.token ?: "") {
                        WalletScreen(ui, tetnicsUi.tetnics, wide, onGo = { dest = it }, scanned = askedPay, onScanned = { askedPay = null }) { e, n -> tetnicsState.selectTetnic(e.id); askedBlock = n; dest = Dest.Chain }
                    }
                    Dest.Manage, Dest.Admin -> TourHost(if (page == Dest.Admin) "app/admin" else "app/manage", chosen?.url ?: "", chosen?.token ?: "") {
                        ManageScreen(admin = page == Dest.Admin, short = short, rights = rights, onPersona = { asksPersona = true }, persona = who, top = { io.vogsphere.tetnic.wallet.ui.screens.AdminHint(tetnicsState, chosen, rights?.admin) }, onGo = { dest = it })
                    }
                    Dest.Usage -> TourHost("app/usage", chosen?.url ?: "", chosen?.token ?: "") {
                        UsageHomeScreen(ui.usage, tetnicsUi.tetnics, up)
                    }
                    Dest.Keys -> TourHost("app/keys", chosen?.url ?: "", chosen?.token ?: "") {
                        WithKey(tetnicsState, chosen, "Access keys", onScan = { dest = Dest.Bootstrap }) { MyKeysScreen(it, rights?.admin == true, up) }
                    }
                    Dest.Telemetry -> WithKey(tetnicsState, chosen, "Telemetry", onScan = { dest = Dest.Bootstrap }) { TelemetryScreen(it, up) }
                    Dest.Live -> TourHost("app/live", chosen?.url ?: "", chosen?.token ?: "") { WithKey(tetnicsState, chosen, "Live", onScan = { dest = Dest.Bootstrap }) { e -> LiveScreen(e, tetnicsUi.tetnics, tetnicsUi.rights.filterValues { it.admin }.keys, up) } }
                    Dest.Chain -> TourHost("app/chain", chosen?.url ?: "", chosen?.token ?: "") { if (chosen != null) androidx.compose.runtime.key(chosen.id) { ExplorerScreen(chosen, if (askedBlock != null) ({ askedBlock = null; dest = Dest.Wallet }) else up, askedBlock, onMemories = { dest = Dest.Memories }, wide = wide) } else TetnicsScreen(tetnicsState, context = androidx.compose.ui.platform.LocalContext.current) }
                    Dest.AllKeys -> TourHost("app/allkeys", chosen?.url ?: "", chosen?.token ?: "") { WithKey(tetnicsState, chosen, "All access keys", onScan = { dest = Dest.Bootstrap }) { AllKeysScreen(it, up) } }
                    Dest.Log -> TourHost("app/log", chosen?.url ?: "", chosen?.token ?: "") { WithKey(tetnicsState, chosen, "Log", onScan = { dest = Dest.Bootstrap }) { LogScreen(it, up) } }
                    Dest.Conversations -> TourHost("app/conversations", chosen?.url ?: "", chosen?.token ?: "") { WithKey(tetnicsState, chosen, "Conversations", onScan = { dest = Dest.Bootstrap }) { ConversationsScreen(it, false, up) } }
                    Dest.AllConversations -> TourHost("app/allconversations", chosen?.url ?: "", chosen?.token ?: "") { WithKey(tetnicsState, chosen, "All conversations", onScan = { dest = Dest.Bootstrap }) { ConversationsScreen(it, true, up) } }
                    Dest.Decisions -> TourHost("app/decisions", chosen?.url ?: "", chosen?.token ?: "") { WithKey(tetnicsState, chosen, "Decisions", onScan = { dest = Dest.Bootstrap }) { e ->
                        DecisionsScreen(e, wide, up, onMemory = { askedMemory = it; dest = Dest.Memories }, onBlock = { askedBlock = it; dest = Dest.Chain }) }
                    }
                    Dest.Messages -> TourHost("app/messages", chosen?.url ?: "", chosen?.token ?: "") { WithKey(tetnicsState, chosen, "Messages", onScan = { dest = Dest.Bootstrap }) { MessagesScreen(it, up) } }
                    Dest.DevKeys -> TourHost("app/devkeys", chosen?.url ?: "", chosen?.token ?: "") { WithKey(tetnicsState, chosen, "Developer keys", onScan = { dest = Dest.Bootstrap }) { DevKeysScreen(it, wide, up) } }
                    Dest.Phones -> TourHost("app/phones", chosen?.url ?: "", chosen?.token ?: "") { WithKey(tetnicsState, chosen, "Phones", onScan = { dest = Dest.Bootstrap }) { PhonesScreen(it, up) } }
                    Dest.Routes -> TourHost("app/routes", chosen?.url ?: "", chosen?.token ?: "") {
                        WithKey(tetnicsState, chosen, "Models and routes", onScan = { dest = Dest.Bootstrap }) { e ->
                            RoutesScreen(e, tetnicsUi.tetnics, rights?.admin == true, chosen = "", onBack = up) { on, model -> tetnicsState.selectTetnic(on.id); chat.selectAgent(model); dest = Dest.Chat }
                        }
                    }
                    Dest.Venues -> TourHost("app/venues", chosen?.url ?: "", chosen?.token ?: "") { VenuesScreen(ui, state) }
                    Dest.Bootstrap -> TourHost("app/bootstrap", chosen?.url ?: "", chosen?.token ?: "") { BootstrapScreen(tetnicsState, onPay = { askedPay = it; dest = Dest.Wallet }, onConnected = { dest = start }) }
                    Dest.Chat -> TourHost("app/chat", chosen?.url ?: "", chosen?.token ?: "") {
                        io.vogsphere.tetnic.wallet.ui.screens.ChatTab(wide = wide, onMemory = { askedMemory = it; dest = Dest.Memories }, onScan = { dest = Dest.Bootstrap })
                    }
                    Dest.Tetnics -> TourHost("app/tetnics", chosen?.url ?: "", chosen?.token ?: "") {
                        TetnicsScreen(tetnicsState, context = androidx.compose.ui.platform.LocalContext.current)
                    }
                    Dest.Research -> TourHost(if (researchPart == ResearchPart.Deep) "app/deepthink" else "app/research", chosen?.url ?: "", chosen?.token ?: "") {
                        WithKey(tetnicsState, chosen, "Research", onScan = { dest = Dest.Bootstrap }) { e ->
                            LaunchedEffect(research) { research.again() }
                            ResearchScreen(research.view, researchPart, { researchPart = it }, research, onBack = up)
                        }
                    }
                    Dest.Playground -> TourHost("app/playground", chosen?.url ?: "", chosen?.token ?: "") { PlaygroundScreen(tetnicsState) }
                    Dest.Login -> TourHost("app/login", chosen?.url ?: "", chosen?.token ?: "") { LoginApproveScreen(context = androidx.compose.ui.platform.LocalContext.current, onClose = { dest = start }, onConnectCode = { tetnicsState.hand(it) }, start = tetnicsUi.signIn) }
                    Dest.About -> TourHost("app/about", chosen?.url ?: "", chosen?.token ?: "") { AboutScreen() }
                    Dest.Memories -> TourHost("app/memories", chosen?.url ?: "", chosen?.token ?: "") {
                        MemoriesScreen(tetnicsUi.tetnics.firstOrNull { it.id == tetnicsUi.selectedTetnicId }, wide, askedMemory, { askedMemory = null }, onScan = { dest = Dest.Bootstrap })
                    }
                }
                    // Jag on a page without a tour of its own (the tour pages draw him themselves).
                    JagCard(jagPageKey(page), chosen?.url ?: "", chosen?.token ?: "")
                }
            }
        }

        fun go(d: Dest) { dest = d; if (d != Dest.Markets) setPair(null) }
        // The way back: from a market to the list, from a page under Manage to Manage, from there to Home.
        BackHandler(enabled = (!wide && pair != null) || dest != start) {
            when { !wide && pair != null -> setPair(null); dest in tabs || dest == Dest.Admin && Dest.Admin in tabs -> dest = start; dest.underAdmin() -> dest = Dest.Admin; else -> dest = Dest.Manage }
        }
        // The page has one place, whatever stands around it: folding the phone must not lose what was typed or opened.
        val typing = rememberImeVisible()
        val room = if (wide || typing) Modifier.safeDrawingPadding() else Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
        Row(Modifier.fillMaxSize().then(room)) {
            if (wide) {
                Column(Modifier.width(92.dp).fillMaxHeight().padding(vertical = 18.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    tabs.forEach { d -> Tab(d, if (d == Dest.Manage && short != null) "Me" else d.label, chosen = litTab(dest, tabs) == d, high = 34.dp, Modifier.width(80.dp)) { go(d) } }
                }
                VerticalDivider(thickness = 1.dp, color = Tet.Line)
            }
            Column(Modifier.weight(1f).fillMaxHeight()) {
                content(Modifier.fillMaxWidth().weight(1f).padding(horizontal = 18.dp))
                // With the keyboard open there is no room for the bar.
                if (!wide && !typing) Column(Modifier.fillMaxWidth().background(Tet.Card.copy(alpha = 0.92f))) {
                    HorizontalDivider(thickness = 1.dp, color = Tet.Line)
                    Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 10.dp, vertical = 8.dp)) {
                        tabs.forEach { d -> Tab(d, if (d == Dest.Manage && short != null) "Me" else d.label, chosen = litTab(dest, tabs) == d, high = 30.dp, Modifier.weight(1f)) { go(d) } }
                    }
                }
            }
        }
        io.vogsphere.tetnic.wallet.ui.components.GroupTitle(chosen, place, titleAsked, Modifier.align(Alignment.TopCenter).safeDrawingPadding().padding(horizontal = 14.dp, vertical = 8.dp))
        // Over the pages and not in place of them: what runs there goes on.
        if (gift.isNotBlank()) Box(Modifier.fillMaxSize().pageLight().pointerInput(Unit) { }) { io.vogsphere.tetnic.wallet.ui.screens.GiftScreen(gift) }
    }
}

/** A page that needs an access key of the chosen tetnic; without one it says how to get it. */
@Composable
private fun WithKey(state: TetnicsState, entry: io.vogsphere.tetnic.wallet.wallet.TetnicEntry?, title: String, onScan: () -> Unit, page: @Composable (io.vogsphere.tetnic.wallet.wallet.TetnicEntry) -> Unit) {
    if (entry != null && entry.token.isNotBlank()) { androidx.compose.runtime.key(entry.id, entry.token) { page(entry) }; return }
    Page(title) {
        if (entry != null) { io.vogsphere.tetnic.wallet.ui.screens.OtherKeys(state, state.ui.collectAsState().value.tetnics, entry, valid = false, onScan = onScan); return@Page }
        Text("This phone has no access key for a tetnic yet.", color = Tet.Muted, style = Type.small)
        MainButton("Scan a code", icon = TetIcons.Scan, onClick = onScan)
    }
}

/** One of the tabs: the picture in a pill, its name below (app.css .nav and .rail). */
@Composable
private fun Tab(d: Dest, name: String, chosen: Boolean, high: Dp, modifier: Modifier, onClick: () -> Unit) =
    Column(modifier.clip(RoundedCornerShape(16.dp)).semantics { selected = chosen }.clickable(role = Role.Tab, onClick = onClick).padding(vertical = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Box(Modifier.size(56.dp, high).background(if (chosen) Tet.AccentSoft else Color.Transparent, CircleShape), contentAlignment = Alignment.Center) {
            Icon(d.icon, null, tint = if (chosen) Tet.Green else Tet.Faint, modifier = Modifier.size(22.dp))
        }
        Text(name, color = if (chosen) Tet.Ink else Tet.Faint, style = Type.tab, maxLines = 1)
    }

/**
 * App-wide tetnic chooser: the current tetnic sits at the top of every
 * screen; tapping it opens a dropdown of the saved tetnics to switch selection, plus "Manage tetnics…" for
 * the full screen. One shared selection (TetnicsState) drives the top bar, the Tetnics screen and ChatScreen.
 */
@Composable
private fun TetnicBar(tetnicsState: TetnicsState, face: io.vogsphere.tetnic.wallet.wallet.GroupFace?, onTitle: () -> Unit, onOpenTetnics: () -> Unit) {
    val ui by tetnicsState.ui.collectAsState()
    val current = ui.tetnics.firstOrNull { it.id == ui.selectedTetnicId }
    // The name of the access key in use, as the tetnic itself tells it; nothing while it is not known.
    val keyName = io.vogsphere.tetnic.wallet.ui.components.load(current?.id, current?.token) { current?.takeIf { it.token.isNotBlank() }?.let { t -> io.vogsphere.tetnic.wallet.wallet.AdminClient(t.url, t.token).myKeys().firstOrNull { it.self }?.label } }.value
    var expanded by remember { mutableStateOf(false) }
    // M-33 (Claude, 2026-12-16, correction G): the group picture, the group's name in bold, the arrow
    // for switching. No hash, no "N saved" — what the app has no real answer for is left out. The
    // dropdown keeps the root hash to tell same-named tetnics apart (APP-R3).
    Row(Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(Modifier.weight(1f)) {
            // A key of a keyboard never lands here: what is typed with no field chosen must not open the list and choose another tetnic.
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).focusProperties { canFocus = false }.clickable(role = Role.Button) { expanded = true },
                horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                // The place itself: the logo and the name the group registered, once the tetnic has proved that it belongs to it.
                if (face != null) io.vogsphere.tetnic.wallet.ui.components.GroupLogo(face, 38) else GroupEmblem()
                Column(Modifier.weight(1f)) {
                    val own = current?.tokenLabel?.ifBlank { null }
                    Text(face?.name ?: own ?: "Choose a tetnic", color = Tet.Ink, style = Type.h, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    ui.standIn?.let { Text(it, color = Tet.Warn, style = Type.small) }
                    if (current != null && current.token.isBlank()) Text("no access key yet", color = Tet.Warn, style = Type.small, maxLines = 1)
                    else listOfNotNull(own?.takeIf { face != null && it != face.name }, keyName?.ifBlank { null }).distinct().joinToString(" \u00b7 ").ifBlank { null }?.let { Text(it, color = Tet.Muted, style = Type.small, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                }
                Icon(TetIcons.Down, contentDescription = "Choose a tetnic", tint = Tet.Ink, modifier = Modifier.size(20.dp))
            }
            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }, shape = RoundedCornerShape(18.dp), containerColor = Tet.CardHi, border = BorderStroke(1.dp, Tet.Line)) {
                ui.tetnics.forEach { entry ->
                    // Several tetnics can carry the same name of their own; the group is what tells the places apart.
                    val there = io.vogsphere.tetnic.wallet.ui.components.groupAt(entry, 0).value?.face
                    val own = entry.tokenLabel.ifBlank { "Tetnic" }
                    DropdownMenuItem(
                        onClick = { tetnicsState.selectTetnic(entry.id); expanded = false },
                        leadingIcon = { if (there != null) io.vogsphere.tetnic.wallet.ui.components.GroupLogo(there, 32) else GroupEmblem(Modifier.size(32.dp)) },
                        trailingIcon = { if (entry.id == ui.selectedTetnicId) Icon(TetIcons.Check, "chosen", tint = Tet.Green, modifier = Modifier.size(18.dp)) },
                        text = {
                            Column(Modifier.padding(vertical = 6.dp)) {
                                Text(there?.name ?: own, color = Tet.Ink, style = Type.h)
                                Text((if (there != null && there.name != own) "$own \u00b7 " else "") + "group ${rootPrefix(entry.keychainRoot)}", color = Tet.Muted, style = Type.small)
                                if (entry.token.isBlank()) Text("no access key yet", color = Tet.Warn, style = Type.small)
                            }
                        },
                    )
                }
                HorizontalDivider(thickness = 1.dp, color = Tet.Line)
                if (current != null) DropdownMenuItem(onClick = { expanded = false; onTitle() }, text = { Text("Where am I?", color = Tet.Muted, style = Type.h) })
                DropdownMenuItem(onClick = { expanded = false; onOpenTetnics() }, text = { Text("My tetnics", color = Tet.Muted, style = Type.h) })
            }
        }
        // Jag, the helper: in the same place on every screen.
        io.vogsphere.tetnic.wallet.ui.components.JagButton()
    }
}

/**
 * Claude, 2026-12-17: whether the soft keyboard is open. This Compose version has no `isImeVisible`, so
 * the window insets are read through [WindowInsetsCompat], whose `ime()` type is backported to every API
 * level the app supports. A global-layout listener is ADDED to the view tree — it never replaces Compose's
 * own insets handling — and fires on the relayout the keyboard causes (the manifest is adjustResize).
 */
@Composable
private fun rememberImeVisible(): Boolean {
    val view = LocalView.current
    var visible by remember { mutableStateOf(false) }
    DisposableEffect(view) {
        val observer = view.viewTreeObserver
        val listener = ViewTreeObserver.OnGlobalLayoutListener {
            val insets = view.rootWindowInsets
            if (insets != null) {
                val imeVisible = WindowInsetsCompat.toWindowInsetsCompat(insets)
                    .isVisible(WindowInsetsCompat.Type.ime())
                if (imeVisible != visible) visible = imeVisible
            }
        }
        observer.addOnGlobalLayoutListener(listener)
        onDispose { observer.removeOnGlobalLayoutListener(listener) }
    }
    return visible
}

/** The group a tetnic belongs to is also the one whose coin its exchange trades; nothing for an entry without a hash. */
private fun currencyOf(root: String): CurrencyId? = runCatching { CurrencyId(root) }.getOrNull()
