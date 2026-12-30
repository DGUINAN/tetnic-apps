package io.vogsphere.tetnic.wallet.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.vogsphere.tetnic.wallet.research.MindView
import io.vogsphere.tetnic.wallet.ui.theme.Tet
import kotlin.math.cos
import kotlin.math.sin

// The head that thinks deeply: the portal's drawing (tetnic-assets/js/deep-head.js), line for line. Every mind has a part of the brain and
// a curve in its colour. A part is as bright as its mind is fast, and the curves are tokens per second as they were measured.

private val MINDS = listOf(0xFFE5484D, 0xFF338CED, 0xFFD28E05, 0xFF00A888, 0xFFA895FF, 0xFFE66EAA, 0xFF78C8F0, 0xFFBED25A).map { Color(it) }

/** The colour of a mind, the same in the head, in the curves and in the log. */
fun mindColour(number: Int): Color = MINDS[(number - 1).coerceAtLeast(0) % MINDS.size]

private fun path(d: String) = PathParser().parsePathString(d).toPath()
private val FACE = path("M126 262C116 290 116 306 124 322C127 332 126 338 121 346C113 364 104 380 97 391C92 400 96 408 107 409C112 411 112 416 108 422C101 427 98 434 108 438C101 443 101 452 111 457C119 463 114 472 112 482C110 500 126 514 148 512C186 508 226 492 258 466C290 440 318 400 326 352C270 352 190 340 126 262Z")
private val SKULL = path("M126 262C132 150 214 88 304 90C404 92 468 166 462 262C458 318 438 352 420 384C392 392 352 376 326 352C262 360 180 338 126 262Z")
private val NECK = path("M206 494C222 520 222 556 196 592L474 592C430 540 414 470 420 384C392 392 352 376 326 352C314 412 270 462 206 494Z")
private val JAW = path("M200 338C206 384 196 420 172 452C160 470 158 490 164 512")
private val CHEEK = path("M203 372C236 384 268 384 300 372")
private val BROW = path("M134 322C146 310 170 310 188 324")
private val EYE = path("M133 350Q148 338 172 354Q150 365 133 350Z")
private val SHUT = path("M134 353C142 359 160 361 174 356")
private val MOUTH = path("M108 438C120 440 130 438 139 433")
private val LIPS = path("M106 424C116 424 128 428 139 433C130 440 122 452 112 455C101 450 101 443 108 438C99 434 101 428 106 424Z")
private val SHINE = path("M158 214C178 146 236 108 300 106")
private val BRAIN = path("M148 322C126 262 160 206 222 200C262 176 330 182 356 210C402 222 424 270 404 318C408 352 372 374 342 362C316 392 254 396 232 366C196 376 156 362 148 322Z")
private val PARTS = listOf("M110 170L262 170L250 236L262 300L214 330L206 420L100 420Z", "M262 170L350 170L352 232L336 292L262 300L250 236Z",
    "M214 330L262 300L336 292L338 340L352 420L206 420Z", "M350 170L450 170L450 420L352 420L338 340L336 292L352 232Z").map(::path)
private val MIDDLE = listOf(Offset(200f, 290f), Offset(300f, 246f), Offset(280f, 346f), Offset(378f, 290f))
private val APART = listOf(Offset(-9f, 0f), Offset(0f, -9f), Offset(0f, 9f), Offset(9f, 0f))
private val FOLDS = Path().apply {
    for (k in 0 until 8) for (x in 124..424 step 4) {
        val y = 196 + k * 27 + sin(x * .052 + k * 2.1).toFloat() * 9 + sin(x * .118 + k * 1.3).toFloat() * 6
        if (x == 124) moveTo(x.toFloat(), y) else lineTo(x.toFloat(), y)
    }
}

/** The height of everything on the scale: the fastest a mind has been, at least 40. */
fun mindsTop(minds: List<MindView>): Double = maxOf(40.0, (minds.maxOfOrNull { m -> m.rates.takeLast(120).maxOrNull() ?: 0.0 } ?: 0.0) * 1.1)

/** The head. [open]: the minds are apart; the brain then falls into its parts, one for each mind. */
@Composable
fun DeepHead(minds: List<MindView>, open: Boolean, modifier: Modifier = Modifier) {
    val write = rememberTextMeasurer()
    val apart by animateFloatAsState(if (open) 1f else 0f, tween(700), label = "apart")
    val top = mindsTop(minds)
    val bright = (0 until 8).map { i ->
        val m = minds.getOrNull(i)
        animateFloatAsState(if (m != null && m.writing) ((m.rates.lastOrNull() ?: 0.0) / (top * .7)).toFloat().coerceIn(0f, 1f) else 0f, tween(500), label = "mind").value
    }
    val says = if (!open) "One mind" else minds.joinToString(prefix = "${minds.size} minds: ") { "mind ${it.number} " + if (it.state == "done") "is done" else if (it.state == "failed") "failed" else if (it.number == 1) "waits" else "thinks" }
    Canvas(modifier.semantics { contentDescription = says }) {
        val k = minOf(size.width / 420f, size.height / 520f)
        withTransform({ translate((size.width - 420f * k) / 2 - 78f * k, (size.height - 520f * k) / 2 - 74f * k); scale(k, k, Offset.Zero) }) {
            head(apart, bright[0])
            brainPlace { parts(minds, bright, apart) }
            glass(bright[0])
            brainPlace { numbers(minds, apart, write) }
            if (apart > .6f) others(minds, bright, write)
        }
    }
}

private inline fun DrawScope.brainPlace(crossinline draw: DrawScope.() -> Unit) =
    withTransform({ translate(296f, 238f); scale(.86f, .86f, Offset.Zero); translate(-272f, -290f) }) { draw() }

private fun line(w: Float) = Stroke(w, cap = StrokeCap.Round, join = StrokeJoin.Round)

/** A line that shines: three wide faint ones under it. */
private fun DrawScope.shining(p: Path, c: Color, w: Float, glow: Color = c) {
    for ((more, a) in listOf(12f to .07f, 7f to .12f, 3f to .2f)) drawPath(p, glow.copy(alpha = glow.alpha * a), style = line(w + more))
    drawPath(p, c, style = line(w))
}
private fun DrawScope.shining(at: Offset, r: Float, c: Color, part: Float = 1f) {
    drawCircle(Brush.radialGradient(0f to c.copy(alpha = .55f * part), 1f to c.copy(alpha = 0f), center = at, radius = r * 2.8f), r * 2.8f, at)
    drawCircle(c.copy(alpha = part), r, at)
}
private fun DrawScope.spot(at: Offset, r: Float, c: Color) = drawCircle(Brush.radialGradient(0f to c, 1f to c.copy(alpha = 0f), center = at, radius = r), r, at)
private fun DrawScope.seam(p: Path, w: Float = 1.6f) {
    drawPath(p, Color(0xBF050C09), style = line(w + 1.4f))
    withTransform({ translate(-1f, -1f) }) { drawPath(p, Color(0x38D6F0E2), style = line(.8f)) }
}

private fun DrawScope.head(shut: Float, lead: Float) {
    drawPath(NECK, Brush.horizontalGradient(0f to Color(0xFF6E8179), .35f to Color(0xFF3B4A43), 1f to Color(0xFF141D19), startX = 190f, endX = 470f))
    clipPath(NECK) {
        withTransform({ translate(262f, 470f); rotate(-28.6f, Offset.Zero); scale(1f, .42f, Offset.Zero) }) { spot(Offset.Zero, 150f, Color(0xBF040907)) }
        for (n in 0 until 4) seam(Path().apply { moveTo(214f - n * 2, 520f + n * 19); cubicTo(270f, 540f + n * 19, 350f, 520f + n * 18, 426f + n * 8, 478f + n * 22) }, 2f)
        drawRect(Brush.verticalGradient(0f to Color(0x00070B09), 1f to Tet.Card, startY = 470f, endY = 592f), Offset(150f, 460f), Size(360f, 140f))
    }
    drawPath(FACE, Brush.radialGradient(0f to Color(0xFFF2F8F4), .38f to Color(0xFFC9D6CF), .74f to Color(0xFF7C8F86), 1f to Color(0xFF37453E), center = Offset(176f, 378f), radius = 214f))
    clipPath(FACE) {
        drawRect(Brush.verticalGradient(0f to Color(0x000A140F), 1f to Color(0x8C0A140F), startY = 440f, endY = 516f), Offset(90f, 430f), Size(250f, 90f))
        spot(Offset(168f, 352f), 52f, Color(0x6B14221B)); spot(Offset(176f, 412f), 46f, Color(0x57FFFFFF))
        seam(JAW); seam(CHEEK)
    }
    drawPath(BROW, Color(0xCC26382F), style = line(3f))
    if (shut < 1f) clipPath(EYE) {
        val a = 1f - shut
        drawPath(EYE, Color(0xFF0C1712), a); drawCircle(Tet.Green.copy(alpha = a), 7.5f, Offset(145f, 352f)); drawCircle(Color(0xFF04140B).copy(alpha = a), 3f, Offset(144f, 352f))
    }
    val o = 1f - shut
    drawPath(Path().apply { moveTo(132f, 351f); cubicTo(142f, 351 - 13 * o + 7 * shut, 160f, 352 - 9 * o + 8 * shut, 176f, 355f) }, Color(0xFF1C2C24), style = line(2.8f))
    if (shut > .02f) shining(SHUT, Tet.Green.copy(alpha = shut * (.5f + .4f * lead)), 1.3f)
    drawPath(MOUTH, Color(0xD934282A), style = line(2f)); drawPath(LIPS, Color(0x4DC47876)); drawCircle(Color(0x99141E19), 2.6f, Offset(107f, 403f))
    clipPath(FACE) { shining(FACE, Color(0xBFFFFFFF), 3f, Color(0xFFCFFFE4)) }
    drawPath(SKULL, Color(0x9E070E0B))
    drawPath(SKULL, Brush.radialGradient(0f to Color(0x2BBEFFDE), .62f to Color(0x0F2BC4B4), 1f to Color(0x2978E6BE), center = Offset(285f, 226f), radius = 210f))
}

private fun DrawScope.glass(lead: Float) {
    shining(SKULL, Color(0xB8C6F0DC), 2.2f, Tet.Green)
    clipPath(SKULL) { drawPath(SHINE, Color(0x4DFFFFFF), style = line(7f)); drawCircle(Color(0x52FFFFFF), 3.4f, Offset(150f, 238f)) }
    val ear = Offset(338f, 372f)
    for ((r, fill, edge) in listOf(Triple(30f, Color(0xFF1B2822), Color(0xA6C8EBDA)), Triple(20f, Color(0xFF0C1410), Color(0x9978A08E)))) { drawCircle(fill, r, ear); drawCircle(edge, r, ear, style = line(2f)) }
    shining(ear, 8f + 3f * lead, Tet.Green, .55f + .45f * lead)
}

private fun DrawScope.parts(minds: List<MindView>, bright: List<Float>, apart: Float) {
    for (i in 0 until 4) {
        val m = minds.getOrNull(i); val there = m != null && m.writing
        val c = mix(mindColour(i + 1), mindColour(1), apart)
        val empty = if (there) 0f else apart
        val b = bright[0] * (1 - apart) + bright[i] * apart
        withTransform({ translate(APART[i].x * apart, APART[i].y * apart) }) {
            clipPath(PARTS[i]) {
                drawPath(BRAIN, Color(0xFF0B120F)); drawPath(BRAIN, c.copy(alpha = (1 - empty) * (.22f + .63f * b)))
                if (b > .6f && there) drawPath(BRAIN, Color.White.copy(alpha = (b - .6f) * .35f))
                clipPath(BRAIN) { drawPath(FOLDS, Tet.Bg.copy(alpha = .55f * (1 - empty)), style = line(2.6f)) }
                drawPath(BRAIN, if (empty > .5f) Color(0xFF4B6358) else c.copy(alpha = .95f),
                    style = Stroke(3.2f, join = StrokeJoin.Round, pathEffect = if (empty > .5f) PathEffect.dashPathEffect(floatArrayOf(7f, 6f)) else null))
            }
        }
    }
}

/** Text in the middle of a point, in the units of the drawing. */
private fun DrawScope.word(write: TextMeasurer, text: String, at: Offset, size: Float, color: Color) {
    val laid = write.measure(text, TextStyle(fontFamily = Type.tiny.fontFamily, fontWeight = Type.tiny.fontWeight, fontSize = (size / fontScale / density).sp, color = color))
    drawText(laid, topLeft = Offset(at.x - laid.size.width / 2f, at.y - laid.size.height / 2f))
}

private fun DrawScope.numbers(minds: List<MindView>, apart: Float, write: TextMeasurer) {
    if (apart < .6f) return
    for (i in 0 until 4) {
        val m = minds.getOrNull(i); val at = MIDDLE[i] + APART[i]
        drawCircle(Color(0xB8070B09), 17f, at)
        word(write, m?.number?.toString() ?: "–", at, if (m == null) 16f else 20f, if (m != null && m.writing) Color.White else Tet.Muted)
    }
}

/** More minds than the brain has parts: lights around the skull. */
private fun DrawScope.others(minds: List<MindView>, bright: List<Float>, write: TextMeasurer) {
    for (i in 4 until minds.size) {
        val a = -2.5f + (i - 4) * .34f; val at = Offset(300 + 196 * cos(a), 250 + 176 * sin(a)); val m = minds[i]; val c = mindColour(m.number)
        drawCircle(if (m.writing) mix(c, Tet.Card, .35f + .6f * (bright.getOrNull(i) ?: 0f)) else Tet.Card, 13f, at)
        drawCircle(if (m.writing) c else Color(0xFF4B6358), 13f, at, style = line(2f))
        word(write, m.number.toString(), at, 12f, Tet.Ink)
    }
}

/** Tokens per second, one line for each mind, all on one scale. A point is the mean of three looks; a mind that wrote nothing has no line. */
@Composable
fun MindCurves(minds: List<MindView>, modifier: Modifier = Modifier) {
    val write = rememberTextMeasurer()
    Canvas(modifier.semantics { contentDescription = "Tokens per second of each mind" }) {
        val top = mindsTop(minds); val len = minds.maxOfOrNull { it.rates.size } ?: 0
        val n = if (len <= 30) 30 else if (len <= 60) 60 else 120
        val small = Type.axis.copy(color = Tet.Muted)
        val left = write.measure(Math.round(top).toString(), small).size.width + 8.dp.toPx(); val line = write.measure("0", small).size.height.toFloat()
        val box = Rect(left, line * 1.7f, size.width - 2.dp.toPx(), size.height - line * 1.5f)
        fun put(s: String, x: Float, y: Float, part: Float) { val t = write.measure(s, small); drawText(t, topLeft = Offset(x - t.size.width * part, y)) }
        put("tokens per second", 0f, 0f, 0f)
        for (g in 0..2) { val y = box.bottom - box.height * g / 2; drawLine(Tet.Line, Offset(box.left, y), Offset(box.right, y), 1.dp.toPx()); put(Math.round(top * g / 2).toString(), left - 8.dp.toPx(), y - line / 2, 1f) }
        put(if (n == 30) "30 seconds ago" else if (n == 60) "1 minute ago" else "2 minutes ago", box.left, box.bottom + line * .35f, 0f); put("now", box.right, box.bottom + line * .35f, 1f)
        for (m in minds) {
            if (m.rates.size < 2 || m.rates.none { it > 0 }) continue
            val mean = m.rates.indices.map { i -> m.rates.subList(maxOf(0, i - 2), i + 1).average() }.takeLast(n)
            val p = Path(); mean.forEachIndexed { i, v ->
                val x = box.right - (mean.size - 1 - i) * box.width / (n - 1); val y = box.bottom - box.height * (v / top).toFloat().coerceIn(0f, 1f)
                if (i == 0) p.moveTo(x, y) else p.lineTo(x, y)
            }
            val c = mindColour(m.number)
            if (m.writing) drawPath(p, c.copy(alpha = .22f), style = line(6.dp.toPx()))
            drawPath(p, c.copy(alpha = if (m.writing) 1f else .45f), style = line(2.dp.toPx()))
        }
    }
}
