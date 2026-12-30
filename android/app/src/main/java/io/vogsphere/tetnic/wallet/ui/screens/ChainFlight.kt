package io.vogsphere.tetnic.wallet.ui.screens

import io.vogsphere.tetnic.wallet.ui.components.TetIcons
import android.provider.Settings
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.exponentialDecay
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CloseFullscreen
import androidx.compose.material.icons.outlined.OpenInFull
import androidx.compose.material.icons.outlined.SkipNext
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.vogsphere.tetnic.wallet.ui.components.Type
import io.vogsphere.tetnic.wallet.ui.theme.Tet
import io.vogsphere.tetnic.wallet.wallet.Block
import io.vogsphere.tetnic.wallet.wallet.BlockRow
import io.vogsphere.tetnic.wallet.wallet.ChainClient
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import kotlin.math.sin

/** What the content of a block is about; the colour of the block and of its entries. */
enum class About(val label: String, val color: Color) {
    Code("programs", Color(0xFFA895FF)), Members("members and keys", Tet.Warn), Memory("memories", Tet.Teal), Money("money", Tet.Lime), Other("other", Tet.Green), Nothing("nothing new", Color(0xFF4C6459));

    companion object {
        fun of(type: String): About = when {
            type in ChainClient.ALWAYS -> Nothing
            type.contains("Memory") || type.startsWith("AI") || type == "SignedSubmission" || type.contains("Decision") -> Memory
            type.contains("Towel") || type.contains("Dev") -> Code
            type.contains("Key") || type.contains("Cipher") || type.contains("Reshape") || type.contains("Genesis") -> Members
            type.contains("Balance") || type.contains("Wallet") || type.contains("Currency") || type.contains("Exchange") || type.contains("Transfer") -> Money
            else -> Other
        }
        fun of(b: BlockRow): About = b.types.map { of(it) }.minByOrNull { it.ordinal } ?: Nothing
    }
}

private class P(val x: Float, val y: Float, val z: Float)

/** Looks at the world: turned a little, then seen from [far] away. */
private class Eye(val w: Float, val h: Float, yaw: Float, pitch: Float, val far: Float = 8.2f, val down: Float = 0.64f) {
    private val cy = cos(yaw); private val sy = sin(yaw); private val cp = cos(pitch); private val sp = sin(pitch)
    val scale = minOf(w * 1.55f, h * 1.45f)
    fun depth(p: P): Float { val z = -p.x * sy + p.z * cy; return z * cp - p.y * sp + far }
    /** Null when it is behind the eye or too near to it. */
    fun see(p: P): Offset? {
        val x = p.x * cy + p.z * sy; val z0 = -p.x * sy + p.z * cy
        val y = p.y * cp + z0 * sp; val z = z0 * cp - p.y * sp + far
        return if (z < 0.6f) null else Offset(w / 2 + x * scale / z, h * down - y * scale / z)
    }
    fun size(p: P): Float = scale / depth(p).coerceAtLeast(0.6f)
}

/** Where a block is that lies [d] blocks behind the one in front: the chain winds away into the distance. */
private fun place(d: Float): P {
    val out = 1f - exp(-d * d / 1.1f); val turn = d * 0.48f + 1.05f
    return P(2.7f * out * sin(turn) * (1 + abs(d) * 0.07f), 0.35f * out * cos(turn * 0.7f), d * 2.15f)
}

private val CORNERS = listOf(-1f, 1f).flatMap { x -> listOf(-1f, 1f).flatMap { y -> listOf(-1f, 1f).map { z -> P(x, y, z) } } }
/** Each side of a cube, its four corners in order around it, with the direction it looks to. */
private val SIDES = listOf(listOf(0, 1, 3, 2) to P(-1f, 0f, 0f), listOf(4, 5, 7, 6) to P(1f, 0f, 0f), listOf(0, 1, 5, 4) to P(0f, -1f, 0f), listOf(2, 3, 7, 6) to P(0f, 1f, 0f), listOf(0, 2, 6, 4) to P(0f, 0f, -1f), listOf(1, 3, 7, 5) to P(0f, 0f, 1f))

private fun DrawScope.glow(at: Offset, r: Float, c: Color, a: Float) {
    if (r < 1f || a <= 0.01f) return
    drawCircle(Brush.radialGradient(listOf(c.copy(alpha = a.coerceAtMost(1f)), c.copy(alpha = a.coerceAtMost(1f) * 0.25f), Color.Transparent), at, r), r, at)
}

private fun DrawScope.cube(eye: Eye, at: P, half: Float, spin: Float, c: Color, a: Float) {
    val cs = cos(spin); val sn = sin(spin)
    fun turned(p: P) = P(p.x * cs + p.z * sn, p.y, -p.x * sn + p.z * cs)
    val seen = CORNERS.map { val q = turned(it); eye.see(P(at.x + q.x * half, at.y + q.y * half, at.z + q.z * half)) }
    if (seen.any { it == null }) return
    val middle = eye.see(at) ?: return
    glow(middle, eye.size(at) * half * 3.0f, c, 0.26f * a)
    val edge = (eye.size(at) * half * 0.035f).coerceIn(0.8f, 4f)
    val sides = SIDES.map { (four, to) -> val n = turned(to); val centre = P(at.x + n.x * half, at.y + n.y * half, at.z + n.z * half); Triple(four, n, eye.depth(centre)) }.sortedByDescending { it.third }
    sides.forEachIndexed { i, (four, n, _) ->
        val path = Path().apply { four.forEachIndexed { k, v -> val o = seen[v]!!; if (k == 0) moveTo(o.x, o.y) else lineTo(o.x, o.y) }; close() }
        val light = (0.5f + 0.5f * (n.y * 0.75f - n.z * 0.45f - n.x * 0.3f)).coerceIn(0f, 1f); val front = i >= 3
        val top = seen[four[1]]!!; val low = seen[four[3]]!!
        drawPath(path, Brush.linearGradient(listOf(c.copy(alpha = a * (if (front) 0.12f + 0.30f * light else 0.07f)), c.copy(alpha = a * (if (front) 0.03f + 0.10f * light else 0.03f))), top, low))
        drawPath(path, c.copy(alpha = a * (if (front) 0.85f else 0.25f)), style = Stroke(edge))
    }
    glow(middle, eye.size(at) * half * 1.0f, c, 0.55f * a); glow(middle, eye.size(at) * half * 0.45f, Color.White, 0.55f * a)
}

/**
 * The chain as something to fly along. Every glass block is a real one: its colour is what it is about, the lights around the one in front are the
 * members, lit when they signed, and above it turns its own Merkle tree. A new block comes flying when the group has decided it.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ChainFlight(ask: ChainClient, rows: List<BlockRow>, modifier: Modifier = Modifier, full: Boolean, onFull: () -> Unit, onOlder: () -> Unit, onFront: ((Long) -> Unit)? = null, onOpen: (Long) -> Unit) {
    if (rows.isEmpty()) return
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val still = remember { Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f }
    val known = remember(rows) { rows.associateBy { it.epoch } }
    val newest = rows.maxOf { it.epoch }; val oldest = rows.minOf { it.epoch }
    val at = remember { Animatable(newest.toFloat()) }
    val born = remember { mutableStateMapOf<Long, Float>() }
    var before by remember { mutableStateOf(newest) }
    var t by remember { mutableFloatStateOf(0f) }
    var tilt by remember { mutableFloatStateOf(0f) }
    // The clock of the picture runs only while it is looked at: not scrolled away, and not when motion is to be reduced.
    var seen by remember { mutableFloatStateOf(1f) }
    val runs = FlightMath.runs(still, seen)
    LaunchedEffect(runs) { if (runs) { val start = withFrameNanos { it } - (t * 1e9f).toLong(); while (true) withFrameNanos { t = (it - start) / 1e9f } } }
    LaunchedEffect(newest) {
        if (newest > before) {
            val follow = at.value > before - 0.6f
            for (e in before + 1..newest) born[e] = t
            before = newest
            if (follow) { delay(500); at.animateTo(newest.toFloat(), tween(1300, easing = FastOutSlowInEasing)) }
        }
    }
    LaunchedEffect(oldest, newest) { at.updateBounds(oldest.toFloat(), newest.toFloat()) }
    LaunchedEffect(oldest) { snapshotFlow { at.value < oldest + 14 && oldest > 0 }.collectLatest { if (it) onOlder() } }
    val front by remember { derivedStateOf { at.value.roundToLong() } }
    // Beside a detail pane: the block the flight has come to rest on is the one shown there.
    LaunchedEffect(front, onFront != null) { if (onFront != null) { delay(350); onFront(front) } }

    // The tree of the block in front; read when the flight has come to rest there.
    val trees = remember(ask) { mutableStateMapOf<Long, Block>() }
    LaunchedEffect(front) {
        if (front !in trees) { delay(220); try { trees[front] = withContext(Dispatchers.IO) { ask.block(front) } } catch (e: CancellationException) { throw e } catch (_: Exception) { } }
    }
    val bloom = remember { Animatable(0f) }
    val there = trees[front]
    LaunchedEffect(front, there != null) { bloom.snapTo(0f); if (there != null) bloom.animateTo(1f, tween(900, easing = FastOutSlowInEasing)) }

    val stars = remember { val r = java.util.Random(42); List(90) { Triple(r.nextFloat(), r.nextFloat(), 0.25f + r.nextFloat()) } }
    var step by remember { mutableFloatStateOf(200f) }
    val b = known[front]

    Box(modifier.onGloballyPositioned { c -> seen = FlightMath.seen(c.boundsInWindow().height, c.size.height.toFloat()) }.clipToBounds().background(Brush.radialGradient(listOf(Color(0xFF0E2A20), Color(0xFF08120E), Tet.Bg)))) {
        Canvas(Modifier.fillMaxSize()
            .semantics { contentDescription = "The chain in space, block $front in front. Swipe to travel, tap to open a block." }
            .draggable(rememberDraggableState { dx -> scope.launch { at.snapTo(at.value + dx / step) } }, Orientation.Horizontal, onDragStopped = { v ->
                val end = exponentialDecay<Float>(1.4f)
                val target = (at.value + v / step * 0.35f).let { if (abs(v) < 150f) at.value else it }.roundToInt().toFloat().coerceIn(oldest.toFloat(), newest.toFloat())
                if (abs(v) > 6000f) at.animateDecay(v / step, end)
                at.animateTo(if (abs(v) > 6000f) at.value.roundToInt().toFloat() else target, spring(dampingRatio = 0.85f, stiffness = 90f))
            })
            .then(if (full) Modifier.draggable(rememberDraggableState { dy -> tilt = (tilt + dy / 900f).coerceIn(-0.5f, 0.7f) }, Orientation.Vertical) else Modifier)
            .pointerInput(rows) { detectTapGestures { tap ->
                val eye = Eye(size.width.toFloat(), size.height.toFloat(), 0f, 0.30f + tilt)
                val hit = known.keys.filter { at.value - it in -0.9f..14f }.mapNotNull { e -> val p = place(at.value - e); eye.see(p)?.let { Triple(e, (it - tap).getDistance() / eye.size(p), at.value - e) } }
                    .filter { it.second < 1.0f }.minByOrNull { it.third } ?: return@detectTapGestures
                if (hit.first == front) onOpen(front) else scope.launch { at.animateTo(hit.first.toFloat(), tween(800, easing = FastOutSlowInEasing)) }
            } }) {
            step = size.width / 3.2f
            val focus = at.value
            val eye = Eye(size.width, size.height, 0.10f * sin(t * 0.23f), 0.30f + tilt + 0.03f * sin(t * 0.31f))
            stars.forEach { (x, y, far) ->
                val sx = ((x + focus * 0.012f * far + t * 0.0015f * far) % 1f + 1f) % 1f
                drawCircle(Tet.Ink.copy(alpha = 0.10f + 0.22f * (far - 0.25f) * (0.6f + 0.4f * sin(t * far * 1.7f + x * 40))), (0.6f + far * 0.8f).dp.toPx() * 0.9f, Offset(sx * size.width, y * size.height))
            }
            fun fog(d: Float): Float = FlightMath.fog(d)
            /** Its place now: one that was just decided comes in from the side of the eye. */
            fun now(e: Long): Pair<P, Float> {
                val p = place(focus - e); val b0 = born[e] ?: return p to 1f
                val s = FlightMath.arrived(t - b0, still); if (s >= 1f) return p to 1f
                return P(p.x - (1 - s) * 4.5f, p.y + (1 - s) * 3.2f, p.z - (1 - s) * 2.5f) to s
            }
            val inView = known.keys.filter { focus - it in -1.5f..24f }.sorted()
            // the links, from far to near, with a pulse that runs to the newest block
            inView.zipWithNext().forEach { (older, newer) -> if (newer == older + 1) {
                val (p, ap) = now(older); val (q, aq) = now(newer); val a = fog(focus - older) * minOf(ap, aq)
                val from = eye.see(p); val to = eye.see(q)
                if (from != null && to != null && a > 0.02f) {
                    val wide = (eye.size(p) * 0.05f).coerceIn(1f, 8f)
                    drawLine(Brush.linearGradient(listOf(Tet.Teal.copy(alpha = 0.55f * a), Tet.Green.copy(alpha = 0.8f * a)), from, to), from, to, wide)
                    val k = ((t * 0.45f + older * 0.37f) % 1f); val m = P(p.x + (q.x - p.x) * k, p.y + (q.y - p.y) * k, p.z + (q.z - p.z) * k)
                    eye.see(m)?.let { glow(it, eye.size(m) * 0.22f, Tet.Lime, 0.9f * a); drawCircle(Color.White.copy(alpha = 0.9f * a), eye.size(m) * 0.035f, it) }
                }
            } }
            inView.forEach { e ->
                val row = known.getValue(e); val d = focus - e; val (p, grown) = now(e); val a = fog(d) * grown
                if (a > 0.02f) {
                    val c = About.of(row).color; val near = FlightMath.near(d); val carries = FlightMath.carried(row.types)
                    // the newest block of the chain keeps a soft light of its own, wherever the eye is
                    if (e == newest) eye.see(p)?.let { glow(it, eye.size(p) * 2.3f, Tet.Lime, FlightMath.breath(t, still) * a) }
                    // what it carries makes it bigger and brighter
                    cube(eye, p, FlightMath.half(carries, near, grown), t * (0.12f + 0.16f * near) + e * 0.7f, c, a * FlightMath.bright(carries, near))
                    born[e]?.let { b0 -> val k = ((t - b0 - 1.1f) / 1.4f); if (k in 0f..1f) eye.see(p)?.let { drawCircle(c.copy(alpha = (1 - k) * 0.9f), eye.size(p) * (0.6f + 3f * k), it, style = Stroke(3.dp.toPx() * (1 - k) + 0.5f)) } }
                    if (near > 0.15f) signers(eye, p, row, t, near * a, FlightMath.lit(row.signers.size, born[e]?.let { t - it }, still))
                }
            }
            there?.let { tree(eye, place(focus - it.epoch), it, t, bloom.value * exp(-(focus - it.epoch) * (focus - it.epoch) * 6f)) }
        }

        Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().background(Brush.verticalGradient(listOf(Color.Transparent, Tet.Bg.copy(alpha = 0.88f)))).padding(start = 16.dp, end = 12.dp, bottom = if (full) 34.dp else 12.dp, top = 34.dp)) {
            Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Column(Modifier.weight(1f).clickable { onOpen(front) }, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("Block $front", color = Tet.Ink, style = Type.head)
                    if (b != null) Text(kinds(b.types) + " · signed by ${b.signers.size} of ${b.members}", color = Tet.Muted, style = Type.small, maxLines = 2)
                    if (full) FlowRow(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        rows.map { About.of(it) }.distinct().sortedBy { it.ordinal }.forEach { x -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) { Box(Modifier.size(8.dp).background(x.color, CircleShape)); Text(x.label, color = Tet.Muted, style = Type.tiny) } }
                    }
                }
                if (front < newest) RoundIcon(TetIcons.Next, "To the newest block") { scope.launch { at.animateTo(newest.toFloat(), tween(1100, easing = FastOutSlowInEasing)) } }
                RoundIcon(if (full) TetIcons.Narrower else TetIcons.Wider, if (full) "Smaller" else "Whole screen", onFull)
            }
        }
    }
}

@Composable
private fun RoundIcon(icon: androidx.compose.ui.graphics.vector.ImageVector, says: String, onClick: () -> Unit) =
    Box(Modifier.size(42.dp).clip(CircleShape).background(Tet.CardHi.copy(alpha = 0.9f)).clickable(onClick = onClick), contentAlignment = Alignment.Center) { Icon(icon, says, tint = Tet.Ink, modifier = Modifier.size(19.dp)) }

/** One light for each member on a ring around the block; a beam goes to the block from each that signed it. Of a block that just
 *  arrived the first [lit] are on: they go on one after the other. */
private fun DrawScope.signers(eye: Eye, p: P, row: BlockRow, t: Float, a: Float, lit: Int = row.signers.size) {
    val n = row.members; if (n !in 1..64) return
    val r = 1.45f; val y = p.y - 0.62f
    val ring = Path(); for (i in 0..48) { val w = i / 48f * 2 * PI.toFloat(); val o = eye.see(P(p.x + r * cos(w), y, p.z + r * sin(w))) ?: return; if (i == 0) ring.moveTo(o.x, o.y) else ring.lineTo(o.x, o.y) }
    drawPath(ring, Tet.Teal.copy(alpha = 0.30f * a), style = Stroke(1.2.dp.toPx()))
    val mid = eye.see(P(p.x, p.y - 0.2f, p.z)) ?: return
    repeat(n) { i ->
        val w = (i.toFloat() / n) * 2 * PI.toFloat() + t * 0.18f; val q = P(p.x + r * cos(w), y, p.z + r * sin(w)); val o = eye.see(q) ?: return@repeat
        if (row.signers.indexOf(i) in 0 until lit) {
            drawLine(Brush.linearGradient(listOf(Tet.Green.copy(alpha = 0.65f * a), Color.Transparent), o, mid), o, mid, 1.6.dp.toPx())
            glow(o, eye.size(q) * 0.26f, Tet.Green, 0.8f * a); drawCircle(Color.White.copy(alpha = a), eye.size(q) * 0.045f, o)
        } else drawCircle(Tet.Faint.copy(alpha = 0.7f * a), eye.size(q) * 0.05f, o, style = Stroke(1.2.dp.toPx()))
    }
}

/** The Merkle tree of a block as a crown above it: the signed root in the block, the entries on the rim. */
private fun DrawScope.tree(eye: Eye, p: P, b: Block, t: Float, a: Float) {
    if (a < 0.02f || b.layers.size < 2) return
    val deep = b.layers.size - 1; val leaves = b.items.associateBy { it.leaf }
    fun spot(l: Int, k: Int): P {
        val n = 1 shl l.coerceAtMost(20); val w = (k + 0.5f) / n * 2 * PI.toFloat() + t * 0.22f
        val share = l.toFloat() / deep; val r = 1.35f * share * a
        return P(p.x + r * cos(w), p.y + 0.62f + (0.35f + 1.55f * share) * a, p.z + r * sin(w))
    }
    val nodes = b.layers.flatMapIndexed { l, row -> row.mapIndexedNotNull { k, h -> if (h == null) null else l to k } }.take(600)
    eye.see(P(p.x, p.y + 0.4f, p.z))?.let { low -> eye.see(spot(0, 0))?.let { drawLine(Tet.Green.copy(alpha = 0.8f * a), low, it, 2.dp.toPx()) } }
    nodes.filter { it.first > 0 }.forEach { (l, k) ->
        val from = eye.see(spot(l, k)); val to = eye.see(spot(l - 1, k / 2)); if (from == null || to == null) return@forEach
        val near = (1.25f - (eye.depth(spot(l, k)) - eye.far + 1.4f) * 0.28f).coerceIn(0.25f, 1f)
        drawLine(Tet.Teal.copy(alpha = 0.75f * a * near), from, to, (1.3f * near).dp.toPx() + 0.4f)
        val run = (t * 0.6f + k * 0.21f) % 1f                                  // from each entry to the root, as it is built
        if ((l to k) in leaves || l < deep) drawCircle(Tet.Lime.copy(alpha = 0.8f * a * near * (1 - run)), 1.8.dp.toPx(), Offset(from.x + (to.x - from.x) * run, from.y + (to.y - from.y) * run))
    }
    nodes.forEach { (l, k) ->
        val s = spot(l, k); val o = eye.see(s) ?: return@forEach; val leaf = leaves[l to k]
        val c = if (l == 0) Tet.Lime else leaf?.let { About.of(it.type).let { x -> if (x == About.Nothing) Tet.Teal else x.color } } ?: Tet.Teal
        glow(o, eye.size(s) * (if (leaf != null || l == 0) 0.20f else 0.11f), c, 0.75f * a); drawCircle(c.copy(alpha = a), eye.size(s) * (if (leaf != null || l == 0) 0.055f else 0.032f), o)
    }
}
