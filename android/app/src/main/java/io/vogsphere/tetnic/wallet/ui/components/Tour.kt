package io.vogsphere.tetnic.wallet.ui.components

import android.content.Context
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.size
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.alpha
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import io.vogsphere.tetnic.wallet.ui.theme.Tet
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * Jag's guided tour. The texts are memories in the tetnic's
 * blockchain memory ("We should use the blockchain memory system"), one per element, served at
 * /helper/tour.json?page=...; the portal reads the same. The app keeps a copy (assets/tour.json, made from the same
 * memory pack) for when the tetnic cannot be reached. A page marks its elements with [tour], and with what they show
 * right now, so Jag can read the page; [TourHost] draws the overlay over the page.
 */
class TourStep(val id: String, val title: String, val what: String, val why: String, val does: String)

class TourTargets {
    val rects = mutableStateMapOf<String, Rect>()
    val bring = mutableMapOf<String, BringIntoViewRequester>()
    /** What each element shows right now, in words: Jag reads the page through these. */
    val says = mutableMapOf<String, String>()
    /** How far the page is moved up or down (px) while the tour is out, so that the card does not cover the element. */
    var shift by mutableStateOf(0f)
}

/** Where the card goes ([below] the element or above it) and how far the page moves for it ([shift], px, up is negative). */
data class TourPlace(val below: Boolean, val shift: Float)

/**
 * The card must not lie on what it explains. It goes to the side with more room; when the room is too small, the page moves
 * until the element stands beside the card. An element taller than what the card leaves free shows its beginning, with the
 * card over its end. All in px: [host] the height of the page, [card] of the card, [top] and [bottom] of the element.
 */
fun tourPlace(host: Float, card: Float, top: Float, bottom: Float): TourPlace {
    val free = host - card
    if (bottom - top >= free) return TourPlace(true, -top)
    val below = host - bottom >= top
    return if (below) TourPlace(true, minOf(0f, free - bottom)) else TourPlace(false, maxOf(0f, card - top))
}

val LocalTour = compositionLocalOf<TourTargets?> { null }

/**
 * Jag, app-wide: his face sits at the right end of the top bar on every screen. [open] says whether he is out; a page with
 * a tour registers it in [tourPage], and then he opens as the tour of that page, else as a plain card to ask him.
 */
object Jag {
    var open by mutableStateOf(false)
    var tourPage by mutableStateOf<String?>(null)
}

/** Jag's face for the top bar; a tap brings him out or puts him away. */
@Composable
fun JagButton(modifier: Modifier = Modifier) {
    androidx.compose.foundation.Image(androidx.compose.ui.res.painterResource(io.vogsphere.tetnic.wallet.R.drawable.jag_head), contentDescription = "Jag, the helper",
        modifier = modifier.size(40.dp).clip(androidx.compose.foundation.shape.CircleShape).clickable { Jag.open = !Jag.open })
}

/**
 * Every window of Jag's has his face on its bottom-right corner, a little transparent, so the person knows the window
 * is his. One frame for all of them, so it stays consistent.
 */
@Composable
fun BoxScope.JagWindow(alignment: Alignment, modifier: Modifier = Modifier, content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
    androidx.activity.compose.BackHandler { Jag.open = false }
    Box(modifier.align(alignment).padding(start = 12.dp, top = 12.dp, end = 20.dp, bottom = 24.dp).widthIn(max = 560.dp).fillMaxWidth()) {
        // The band at the bottom is left empty on purpose: it is where Jag's face sits, so the face marks the window
        // without lying on the buttons (Claude, app 31, 2026-12-20: "Jag's face lies over the panel: make both visible").
        Column(Modifier.fillMaxWidth().background(Tet.Card, RoundedCornerShape(22.dp))
            .border(1.dp, Tet.Green.copy(alpha = 0.35f), RoundedCornerShape(22.dp))
            .heightIn(max = 420.dp).verticalScroll(rememberScrollState())
            .padding(16.dp).padding(end = 18.dp).padding(bottom = FACE_IN_Dp),
            verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
        androidx.compose.foundation.Image(androidx.compose.ui.res.painterResource(io.vogsphere.tetnic.wallet.R.drawable.jag_head), contentDescription = null,
            modifier = Modifier.align(Alignment.BottomEnd).offset(x = FACE_OUT_X.dp, y = FACE_OUT_Y.dp).size(FACE_Dp.dp)
                .clip(androidx.compose.foundation.shape.CircleShape).alpha(0.85f))
    }
}

/** Jag's face in the corner of his window: [FACE_Dp] wide, hanging [FACE_OUT_X] right and [FACE_OUT_Y] below the card,
 *  so it lies [FACE_IN_Dp] into the card — exactly the band the card leaves empty at its foot. */
private const val FACE_Dp = 46
private const val FACE_OUT_X = 14f
private const val FACE_OUT_Y = 22f
private val FACE_IN_Dp = (FACE_Dp - FACE_OUT_Y).dp

/** Jag on a page without a tour: a card to ask him, over the whole screen's bottom. */
@Composable
fun BoxScope.JagCard(page: String, baseUrl: String, token: String) {
    if (!Jag.open || Jag.tourPage != null) return
    JagAsk(page, baseUrl, token, "This page has no tour yet. Ask me about it, or about anything in this tetnic.")
}

/** The card to ask Jag about [page], with [hello] until he has answered. */
@Composable
private fun BoxScope.JagAsk(page: String, baseUrl: String, token: String, hello: String) {
    var question by remember { mutableStateOf("") }
    var answer by remember(page) { mutableStateOf<String?>(null) }
    var asking by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    JagWindow(Alignment.BottomCenter) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Jag", color = Tet.Ink, style = Type.head, modifier = Modifier.weight(1f))
            Text("✕", color = Tet.Muted, style = Type.h, modifier = Modifier.clickable { Jag.open = false }.padding(horizontal = 8.dp))
        }
        Text(answer ?: hello, color = if (answer != null) Tet.Green else Tet.Muted, style = Type.small)
        TetField(question, "Ask Jag") { question = it }
        MainButton(if (asking) "Asking…" else "Ask Jag", small = true, enabled = !asking && question.isNotBlank() && token.isNotBlank()) {
            val q = question.trim(); asking = true
            scope.launch {
                try { answer = withContext(Dispatchers.IO) { askJagText(baseUrl, token, page, q) }; question = "" }
                catch (e: CancellationException) { throw e }
                catch (e: Exception) { answer = "Jag could not be reached (${e.message})." }
                finally { asking = false }
            }
        }
    }
}

/**
 * Marks this element as step [id] of the page's tour: the overlay can find it, scroll to it and light it up.
 * [says] is what it shows right now, in words ("73 °C, 40 % busy"), so Jag can read it when asked.
 */
fun Modifier.tour(id: String, says: String? = null): Modifier = composed {
    val t = LocalTour.current ?: return@composed this
    val r = remember { BringIntoViewRequester() }
    DisposableEffect(id) { t.bring[id] = r; onDispose { t.bring.remove(id); t.rects.remove(id); t.says.remove(id) } }
    if (says != null) t.says[id] = says else t.says.remove(id)
    this.bringIntoViewRequester(r).onGloballyPositioned {
        // A list that is empty right now has no height: nothing to show, so no step. (Its own size, not the visible part: that
        // is also nothing for an element that is only scrolled away.)
        if (it.size.height < 2 || it.size.width < 2) t.rects.remove(id) else t.rects[id] = it.boundsInRoot()
    }
}

/** The steps of [page]: from the tetnic's answer ({page, steps}), or from the app's copy ({pages: {page: {steps}}}). */
fun tourSteps(json: String, page: String): List<TourStep> = runCatching {
    val o = JSONObject(json)
    val steps = if (o.has("steps")) o.getJSONArray("steps") else o.getJSONObject("pages").getJSONObject(page).getJSONArray("steps")
    (0 until steps.length()).map { i -> steps.getJSONObject(i).let { s ->
        TourStep(s.getString("id"), s.optString("title"), s.optString("what"), s.optString("why"), s.optString("does")) } }
}.getOrDefault(emptyList())

private fun bundled(context: Context): String = runCatching { context.assets.open("tour.json").bufferedReader().use { it.readText() } }.getOrDefault("{}")

private fun fetchText(url: String): String? = runCatching {
    val c = URL(url).openConnection() as HttpURLConnection
    c.connectTimeout = 5_000; c.readTimeout = 5_000
    if (c.responseCode in 200..299) c.inputStream.use { it.readBytes().toString(Charsets.UTF_8) } else null
}.getOrNull()

/** Ask Jag on a page without a tour. */
private fun askJagText(baseUrl: String, token: String, page: String, question: String): String =
    post(baseUrl, token, JSONObject().put("text", question).put("page", page)).first

/** POST to Jag; his last answer and, if he pointed at an element, its id. */
private fun post(baseUrl: String, token: String, body: JSONObject): Pair<String, String?> {
    val c = URL("$baseUrl/helper/message.json").openConnection() as HttpURLConnection
    c.connectTimeout = 10_000; c.readTimeout = 90_000; c.requestMethod = "POST"; c.doOutput = true
    c.setRequestProperty("Content-Type", "application/json"); c.setRequestProperty("Authorization", "Bearer $token")
    c.outputStream.use { it.write(body.toString().toByteArray()) }
    val code = c.responseCode
    val text = (if (code in 200..299) c.inputStream else c.errorStream)?.use { it.readBytes().toString(Charsets.UTF_8) } ?: ""
    if (code !in 200..299) return ("Jag could not answer (${runCatching { JSONObject(text).optString("error") }.getOrNull() ?: code})." to null)
    val turns = runCatching { JSONArray(text) }.getOrElse { JSONObject(text).optJSONArray("turns") ?: JSONArray() }
    for (i in turns.length() - 1 downTo 0) {
        val t = turns.getJSONObject(i)
        if (t.optString("role") == "assistant") {
            val show = t.optJSONArray("actions")?.let { a -> (0 until a.length()).map { a.getJSONObject(it) }.firstOrNull { it.optString("kind") == "show" }?.optString("target") }
            return t.optString("text").trim() to show
        }
    }
    return "Jag did not answer." to null
}

/**
 * Ask Jag about the lit-up element. The page goes with the question: every element of the tour with what it shows
 * now (so he can read the page), the lit-up one marked "tour" (the member adds its memory). He may answer SHOW: id.
 */
private fun askJag(baseUrl: String, token: String, page: String, step: TourStep, steps: List<TourStep>, says: Map<String, String>, question: String): Pair<String, String?> {
    val fields = JSONArray()
    steps.forEach { s -> fields.put(JSONObject().put("id", s.id).put("label", s.title).put("type", if (s.id == step.id) "tour" else "shown").put("value", says[s.id] ?: "")) }
    return post(baseUrl, token, JSONObject().put("text", question).put("page", page).put("fields", fields))
}

/**
 * The page with its tour: [content] is the page; [open] says whether the tour is showing; [onClose] ends it.
 * Steps whose element is not on the page right now are left out, so the tour never points at nothing.
 */
@Composable
fun TourHost(page: String, baseUrl: String, token: String, content: @Composable BoxScope.() -> Unit) {
    val targets = remember { TourTargets() }
    // A flow inside a page (Send inside the Wallet) nests its own tour: the page it came from is given back on leaving.
    DisposableEffect(page) { val outer = Jag.tourPage; Jag.tourPage = page; onDispose { if (Jag.tourPage == page) Jag.tourPage = outer } }
    val context = LocalContext.current
    val json by produceState<String?>(null, baseUrl) {
        value = withContext(Dispatchers.IO) { fetchText("$baseUrl/helper/tour.json?page=" + java.net.URLEncoder.encode(page, "UTF-8"))?.takeIf { tourSteps(it, page).isNotEmpty() } ?: bundled(context) }
    }
    CompositionLocalProvider(LocalTour provides targets) {
        var origin by remember { mutableStateOf(Offset.Zero) }
        val moved = Jag.open && targets.shift != 0f
        Box(if (moved) Modifier.fillMaxSize().clipToBounds() else Modifier.fillMaxSize()) {
            // The origin is the moved page's, so the places of the elements do not change when the page moves.
            Box(Modifier.fillMaxSize().offset { IntOffset(0, if (Jag.open) targets.shift.roundToInt() else 0) }
                .onGloballyPositioned { origin = it.positionInRoot() }, content = content)
            if (Jag.open && Jag.tourPage == page && json != null) {
                val steps = remember(json, targets.rects.keys.toSet()) { tourSteps(json ?: "{}", page).filter { it.id in targets.rects } }
                // Nothing of the tour is on the page right now (an empty list, a tetnic that does not answer): he still comes.
                if (steps.isEmpty()) JagAsk(page, baseUrl, token, "There is nothing to show you on this page right now. Ask me about it, or about anything in this tetnic.")
                else TourOverlay(steps, targets, origin, page, baseUrl, token) { Jag.open = false }
            }
        }
    }
}

@Composable
private fun BoxScope.TourOverlay(steps: List<TourStep>, targets: TourTargets, origin: Offset, page: String, baseUrl: String, token: String, onClose: () -> Unit) {
    if (steps.isEmpty()) return
    var at by remember { mutableStateOf(0) }
    val step = steps[at.coerceIn(0, steps.size - 1)]
    var question by remember { mutableStateOf("") }
    var answer by remember(step.id) { mutableStateOf<String?>(null) }
    var asking by remember { mutableStateOf(false) }
    var small by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    var host by remember { mutableStateOf(IntSize.Zero) }
    var card by remember { mutableStateOf(IntSize.Zero) }
    var below by remember { mutableStateOf(true) }
    val rect = targets.rects[step.id]?.translate(-origin.x, -origin.y)
    val here by rememberUpdatedState(rect)
    // First the page as it is, scrolled to the element; then, knowing where that is, the card's side and the page's move.
    LaunchedEffect(step.id, host, card) {
        targets.shift = 0f
        runCatching { targets.bring[step.id]?.bringIntoView() }
        repeat(2) { withFrameNanos { } }
        val e = here ?: return@LaunchedEffect
        if (host.height == 0 || card.height == 0) return@LaunchedEffect
        val left = (host.width - card.width) / 2f
        val beside = e.right <= left || e.left >= left + card.width      // a wide screen: the card stands next to it
        val place = tourPlace(host.height.toFloat(), card.height.toFloat(), e.top, e.bottom)
        below = place.below; targets.shift = if (beside) 0f else place.shift
    }
    DisposableEffect(Unit) { onDispose { targets.shift = 0f } }
    val pad = 6f
    // Minimized: no dimming, the page works as usual; Jag waits in a corner with the step he is on, a tap brings him back.
    if (small) {
        targets.shift = 0f
        Row(Modifier.align(Alignment.BottomEnd).padding(16.dp).background(Tet.Card, RoundedCornerShape(28.dp))
            .clickable { small = false }.padding(start = 6.dp, end = 16.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            androidx.compose.foundation.Image(androidx.compose.ui.res.painterResource(io.vogsphere.tetnic.wallet.R.drawable.jag_head), contentDescription = null,
                modifier = Modifier.size(32.dp).clip(androidx.compose.foundation.shape.CircleShape).alpha(0.9f))
            androidx.compose.foundation.layout.Spacer(Modifier.size(8.dp))
            Text("${step.title} · ${at + 1} of ${steps.size}", color = Tet.Green, style = Type.small)
        }
        return
    }
    // Dim everything but the element; a tap on the dim does nothing (the card has the buttons).
    Canvas(Modifier.fillMaxSize().onSizeChanged { host = it }.graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
        .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { }) {
        // Light enough that the page behind is still readable (Claude, app 31, 2026-12-20: "the tour panel covers the
        // page it explains"). The element is lit by the hole; the rest is dimmed, not hidden.
        drawRect(Color.Black.copy(alpha = 0.45f))
        if (rect != null) {
            // The frame stays inside the page: an element as wide as the page would lose its left and right side.
            val y = targets.shift
            val tl = Offset(maxOf(2f, rect.left - pad), maxOf(2f, rect.top + y - pad))
            val sz = Size(minOf(size.width - 2f, rect.right + pad) - tl.x, minOf(size.height - 2f, rect.bottom + y + pad) - tl.y)
            drawRoundRect(Color.Transparent, tl, sz, CornerRadius(22f, 22f), blendMode = BlendMode.Clear)
            drawRoundRect(Tet.Green, tl, sz, CornerRadius(22f, 22f), style = Stroke(width = 4f))
        }
    }
    JagWindow(if (below) Alignment.BottomCenter else Alignment.TopCenter, Modifier.onSizeChanged { card = it }) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(step.title, color = Tet.Ink, style = Type.head, modifier = Modifier.weight(1f))
            Text("${at + 1} of ${steps.size}", color = Tet.Muted, style = Type.small)
            Text("—", color = Tet.Muted, style = Type.h, modifier = Modifier.clickable { small = true }.padding(horizontal = 10.dp))
            Text("✕", color = Tet.Muted, style = Type.h, modifier = Modifier.clickable { onClose() }.padding(start = 4.dp))
        }
        Text(step.what, color = Tet.Ink, style = Type.small)
        if (step.why.isNotBlank()) Text("Why: ${step.why}", color = Tet.Muted, style = Type.small)
        if (step.does.isNotBlank()) Text("What it does: ${step.does}", color = Tet.Muted, style = Type.small)
        answer?.let { Text("Jag: $it", color = Tet.Green, style = Type.small) }
        TetField(question, "Ask Jag about ${step.title.lowercase()}") { question = it }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            SoftButton("Previous", small = true, enabled = at > 0) { at--; question = "" }
            SoftButton("Next", small = true, enabled = at < steps.size - 1) { at++; question = "" }
            MainButton(if (asking) "Asking…" else "Ask Jag", small = true, enabled = !asking && question.isNotBlank() && token.isNotBlank()) {
                val q = question.trim(); asking = true
                scope.launch {
                    try {
                        val (text, show) = withContext(Dispatchers.IO) { askJag(baseUrl, token, page, step, steps, targets.says.toMap(), q) }
                        answer = text; question = ""
                        // Jag may point at another element of the page: go there.
                        show?.let { id -> steps.indexOfFirst { it.id == id }.takeIf { it >= 0 && it != at }?.let { at = it } }
                    } catch (e: CancellationException) { throw e }
                    catch (e: Exception) { answer = "Jag could not be reached (${e.message})." }
                    finally { asking = false }
                }
            }
        }
    }
}
