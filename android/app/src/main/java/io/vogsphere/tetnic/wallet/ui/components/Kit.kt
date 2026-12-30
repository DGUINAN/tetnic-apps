package io.vogsphere.tetnic.wallet.ui.components

import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.runtime.getValue
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.vogsphere.tetnic.wallet.ui.theme.Manrope
import io.vogsphere.tetnic.wallet.ui.theme.Mono
import io.vogsphere.tetnic.wallet.ui.theme.Tet

/*
 * The parts of the design prototype (kit.css, app.css, kit.js), with its exact sizes: one CSS pixel there is one dp here.
 * Screens are put together from these, so a value is changed in one place only.
 */

/** The prototype's text sizes. Figures keep their width ("tnum"), so a price does not jump while it moves. */
object Type {
    private fun of(size: Float, weight: FontWeight, spacing: Float = 0f, line: Float = 1.35f) = TextStyle(
        fontFamily = Manrope, fontSize = size.sp, fontWeight = weight, letterSpacing = (size * spacing).sp,
        lineHeight = (size * line).sp, fontFeatureSettings = "tnum, liga 0",   // without "liga 0" the font turns (c) into ©
    )
    val hero = of(44f, FontWeight.Bold, -0.04f, 1.05f)
    val big = of(26f, FontWeight.Bold, -0.03f, 1.15f)
    val page = of(22f, FontWeight.Bold, -0.02f, 1.2f)
    val head = of(18f, FontWeight.Bold, -0.01f, 1.3f)
    val h = of(15f, FontWeight.Bold, -0.01f)
    val body = of(15f, FontWeight.Medium, 0f, 1.5f)
    val small = of(13f, FontWeight.Medium)
    val tiny = of(12f, FontWeight.Bold)
    val tab = of(11f, FontWeight.Bold)
    val axis = of(11f, FontWeight.SemiBold)
    val mono = TextStyle(fontFamily = Mono, fontSize = 13.sp, fontWeight = FontWeight.Medium, letterSpacing = (-0.26).sp)
}

// ---- light ------------------------------------------------------------------------------------------------------------

/** One CSS radial-gradient: an ellipse of light around ([cx],[cy]) that is gone at 70 % of its radii. */
private fun DrawScope.light(color: Color, cx: Float, cy: Float, rx: Float, ry: Float) {
    if (rx <= 0f || ry <= 0f) return
    val c = Offset(cx, cy)
    withTransform({ scale(1f, ry / rx, c) }) {
        drawCircle(Brush.radialGradient(0f to color, 0.7f to color.copy(alpha = 0f), center = c, radius = rx), rx, c)
    }
}

/** kit.css --glow: green light from the top right, teal light from the left. */
fun DrawScope.glow(w: Float = size.width, h: Float = size.height) = clipRect(0f, 0f, w, h) {
    light(Tet.GlowA, w * 0.90f, h * -0.05f, w * 0.80f, h * 0.60f)
    light(Tet.GlowB, w * -0.05f, h * 0.20f, w * 0.60f, h * 0.50f)
}

/** The light behind every page (app.css .ph::before): the upper 420 of the screen. */
fun Modifier.pageLight(): Modifier = drawBehind { drawRect(Tet.Bg); glow(h = 420.dp.toPx()) }

// ---- buttons and small parts --------------------------------------------------------------------------------------------

/** The one thing to do on a screen: green to lime, dark letters. */
@Composable
fun MainButton(label: String, modifier: Modifier = Modifier, icon: ImageVector? = null, small: Boolean = false,
               enabled: Boolean = true, onClick: () -> Unit) =
    KitButton(label, modifier.then(if (enabled) Modifier.background(Tet.cta, CircleShape) else Modifier.background(Tet.CardHi, CircleShape)),
              if (enabled) Tet.OnMain else Tet.Faint, icon, small, enabled, onClick)

/** Any other button. [color] for one that takes something away. */
@Composable
fun SoftButton(label: String, modifier: Modifier = Modifier, icon: ImageVector? = null, small: Boolean = false,
               color: Color = Tet.Ink, fill: Color = Tet.CardHi, enabled: Boolean = true, onClick: () -> Unit) =
    KitButton(label, modifier.background(fill, CircleShape).border(1.dp, if (fill == Tet.CardHi) Tet.Line else Color.Transparent, CircleShape),
              if (enabled) color else Tet.Faint, icon, small, enabled, onClick)

@Composable
private fun KitButton(label: String, look: Modifier, color: Color, icon: ImageVector?, small: Boolean, enabled: Boolean, onClick: () -> Unit) =
    Row(
        Modifier.defaultMinSize(minHeight = if (small) 34.dp else 44.dp).then(look).clip(CircleShape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick).padding(horizontal = if (small) 14.dp else 20.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) Icon(icon, null, tint = color, modifier = Modifier.size(17.dp))
        Text(label, color = color, style = if (small) Type.small.copy(fontWeight = FontWeight.Bold) else Type.h, maxLines = 1)
    }

enum class PillKind(val ink: Color, val fill: Color) {
    Quiet(Tet.Muted, Tet.CardHi), Ok(Tet.Green, Tet.AccentSoft), Warn(Tet.Warn, Tet.WarnSoft), Bad(Tet.Down, Tet.BadSoft)
}

@Composable
fun Pill(text: String, modifier: Modifier = Modifier, icon: ImageVector? = null, kind: PillKind = PillKind.Quiet) =
    Row(modifier.height(26.dp).background(kind.fill, CircleShape).padding(horizontal = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        if (icon != null) Icon(icon, null, tint = kind.ink, modifier = Modifier.size(14.dp))
        Text(text, color = kind.ink, style = Type.tiny, maxLines = 1)
    }

/** A choice of a few words in one row. */
@Composable
fun Segments(options: List<String>, chosen: Int, modifier: Modifier = Modifier, onChoose: (Int) -> Unit) =
    Row(modifier.background(Tet.CardHi, CircleShape).padding(3.dp)) {
        options.forEachIndexed { i, t ->
            SegmentBox(i == chosen, 13.dp, { onChoose(i) }) { on -> Text(t, color = if (on) Tet.Ink else Tet.Muted, style = Type.small.copy(fontWeight = FontWeight.Bold)) }
        }
    }

/** The same with pictures; [options] are picture and what it means, for people who hear the screen. */
@Composable
fun IconSegments(options: List<Pair<ImageVector, String>>, chosen: Int, modifier: Modifier = Modifier, onChoose: (Int) -> Unit) =
    Row(modifier.background(Tet.CardHi, CircleShape).padding(3.dp)) {
        options.forEachIndexed { i, (icon, name) ->
            SegmentBox(i == chosen, 9.dp, { onChoose(i) }) { on -> Icon(icon, name, tint = if (on) Tet.Ink else Tet.Muted, modifier = Modifier.size(17.dp)) }
        }
    }

@Composable
private fun SegmentBox(on: Boolean, side: Dp, onClick: () -> Unit, content: @Composable (Boolean) -> Unit) =
    Box(Modifier.clip(CircleShape).background(if (on) Tet.Card else Color.Transparent).semantics { selected = on }
        .clickable(role = Role.Tab, onClick = onClick).height(32.dp).padding(horizontal = side), contentAlignment = Alignment.Center) { content(on) }

/** How much of something is used: 0 to 1. */
@Composable
fun Meter(part: Float, modifier: Modifier = Modifier, color: Color = Tet.chart[0]) = Canvas(modifier.height(8.dp)) {
    val r = androidx.compose.ui.geometry.CornerRadius(size.height / 2)
    drawRoundRect(mix(color, Tet.Card, 0.22f), cornerRadius = r)
    val w = size.width * part.coerceIn(0f, 1f)
    if (w > 0f) drawRoundRect(color, size = Size(maxOf(w, size.height), size.height), cornerRadius = r)
}

/** The line at the top of a page that was opened from another one. */
@Composable
fun PageHead(title: String, below: String = "", onBack: (() -> Unit)? = null, right: @Composable RowScope.() -> Unit = {}) =
    Row(Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        // app.css .back: a place of 40 to touch that reaches 10 to the left, so that the arrow itself stands on the edge of the page.
        if (onBack != null) Box(Modifier.size(30.dp, 40.dp)) {
            Box(Modifier.requiredSize(40.dp).offset(x = (-5).dp).clip(CircleShape).clickable(role = Role.Button, onClick = onBack), contentAlignment = Alignment.Center) {
                Icon(TetIcons.Back, "Back", tint = Tet.Ink, modifier = Modifier.size(22.dp))
            }
        }
        Column(Modifier.weight(1f).padding(start = if (onBack != null) 4.dp else 0.dp)) {
            Text(title, color = Tet.Ink, style = Type.head, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (below.isNotBlank()) Text(below, color = Tet.Muted, style = Type.small, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        right()
    }

/** A card that leads somewhere: picture, what it is, what is in it, arrow. */
@Composable
fun DoorCard(icon: ImageVector, title: String, below: String, modifier: Modifier = Modifier, right: (@Composable () -> Unit)? = null, onClick: () -> Unit) =
    Row(modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(Tet.Card).border(1.dp, Tet.Line, RoundedCornerShape(22.dp))
        .clickable(role = Role.Button, onClick = onClick).padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        IconChip(icon)
        Column(Modifier.weight(1f)) {
            Text(title, color = Tet.Ink, style = Type.h)
            if (below.isNotBlank()) Text(below, color = Tet.Muted, style = Type.small)
        }
        right?.invoke()
        Icon(TetIcons.Right, null, tint = Tet.Muted, modifier = Modifier.size(20.dp))
    }

/** The chip of a coin, with a picture in it. */
@Composable
fun IconChip(icon: ImageVector, color: Color = Tet.Green) =
    Box(Modifier.size(42.dp).background(mix(color, Tet.Card, 0.18f), RoundedCornerShape(13.dp)), contentAlignment = Alignment.Center) {
        Icon(icon, null, tint = mix(color, Tet.Ink, 0.70f), modifier = Modifier.size(21.dp))
    }

/** Rows that belong together: one card, a thin line between them. */
@Composable
fun <T> RowsCard(items: List<T>, modifier: Modifier = Modifier, row: @Composable (T) -> Unit) =
    QuietCard(modifier.fillMaxWidth(), Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
        items.forEachIndexed { i, x -> if (i > 0) HorizontalDivider(thickness = 1.dp, color = Tet.Line); row(x) }
    }

// ---- small curve --------------------------------------------------------------------------------------------------------

/** The course of a value in one row of a list, with a dot on the last one. Nothing is drawn for fewer than two values. */
@Composable
fun Spark(values: List<Double>, color: Color, modifier: Modifier = Modifier.width(84.dp).height(32.dp)) = Canvas(modifier) {
    if (values.size < 2) return@Canvas
    val lo = values.min(); val span = (values.max() - lo).takeIf { it > 0 } ?: 1.0
    val left = 2.dp.toPx(); val right = 4.dp.toPx(); val pad = 4.dp.toPx()
    fun at(i: Int) = Offset(left + i * (size.width - left - right) / (values.size - 1),
                            size.height - pad - ((values[i] - lo) / span).toFloat() * (size.height - 2 * pad))
    val path = Path().apply { values.indices.forEach { val p = at(it); if (it == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y) } }
    drawPath(path, color, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
    drawCircle(color, 3.dp.toPx(), at(values.lastIndex))
}

// ---- the card of an access token ----------------------------------------------------------------------------------------

/**
 * A user access token, the same wherever it appears (kit.css .token, kit.js art): arcs of a group's ring, drawn from the
 * group's chain id, so that the card of one group is always the same and never that of another.
 */
@Composable
fun TokenCard(group: String, chain: String, pill: String?, caption: String, value: String, below: String, foot: String, modifier: Modifier = Modifier) =
    Box(modifier.fillMaxWidth().aspectRatio(1.62f).clip(RoundedCornerShape(24.dp)).background(TOKEN_BASE)) {
        Canvas(Modifier.fillMaxSize()) { art(chain) }
        Column(Modifier.fillMaxSize().padding(20.dp), verticalArrangement = Arrangement.SpaceBetween) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(group, color = Tet.Ink, style = Type.h, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (pill != null) Text(pill, color = Tet.Ink, style = Type.tiny, modifier = Modifier.background(Color(0x1FFFFFFF), CircleShape).padding(horizontal = 10.dp, vertical = 5.dp))
            }
            Column {
                Text(caption, color = Tet.Ink.copy(alpha = 0.7f), style = Type.small)
                Text(value, color = Tet.Ink, style = Type.hero.copy(fontSize = 36.sp, letterSpacing = (-1.4).sp, lineHeight = 40.sp), maxLines = 1)
                if (below.isNotBlank()) Text(below, color = Tet.Ink.copy(alpha = 0.7f), style = Type.small, maxLines = 2)
            }
            Row(Modifier.fillMaxWidth()) {
                Text(chain.take(8), color = Tet.Ink, style = Type.mono, modifier = Modifier.weight(1f))
                Text(foot, color = Tet.Ink, style = Type.small, maxLines = 1)
            }
        }
    }

private val TOKEN_BASE = Color(0xFF0A120E)
private val ART = listOf(Tet.Green, Tet.Lime, Tet.Teal, Color(0xFF1A5A40), Color(0xFF0F3A36))

private fun DrawScope.art(chain: String) {
    var s = chain.fold(4242L) { a, c -> (a * 31 + c.code) % 2147483646L } + 1
    fun r(): Float { s = s * 16807 % 2147483647L; return s / 2147483647f }
    val k = size.width / 390f
    repeat(6) { i ->
        val c = Offset((40 + r() * 320) * k, (10 + r() * 220) * k)
        val radius = (30 + r() * 90) * k
        val color = ART[(r() * 5).toInt().coerceIn(0, 4)]
        if (r() > 0.45f || i < 3) {   // three arcs at least: the ring of a group, seen close up
            val width = (6 + r() * 26) * k; val sweep = (1.5f + r() * 3f) * 57.29578f; val from = r() * 360f
            drawArc(color.copy(alpha = 0.28f + r() * 0.42f), from, sweep, false, c - Offset(radius, radius), Size(radius * 2, radius * 2), style = Stroke(width))
        } else drawCircle(color.copy(alpha = 0.1f + r() * 0.2f), radius * 0.6f, c)
    }
    drawRect(Brush.horizontalGradient(0f to TOKEN_BASE, 0.55f to TOKEN_BASE.copy(alpha = 0.55f), 1f to TOKEN_BASE.copy(alpha = 0f)))
}

/**
 * One line to type in (kit.css .field). [words]: several lines, and a keyboard that neither corrects nor learns what is typed.
 * [focus]: the field takes what is typed as soon as it is there, and the keyboard comes up.
 */
@Composable
fun TetField(value: String, hint: String, modifier: Modifier = Modifier, secret: Boolean = false, words: Boolean = false, focus: Boolean = false, onChange: (String) -> Unit) {
    val asked = androidx.compose.runtime.remember { FocusRequester() }
    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    if (focus) androidx.compose.runtime.LaunchedEffect(Unit) { runCatching { asked.requestFocus() }; keyboard?.show() }
    Box(modifier.fillMaxWidth().background(Tet.CardHi, RoundedCornerShape(12.dp)).border(1.dp, Tet.Line, RoundedCornerShape(12.dp)).defaultMinSize(minHeight = 46.dp).padding(horizontal = 14.dp, vertical = 10.dp),
        contentAlignment = Alignment.CenterStart) {
        BasicTextField(value, onChange, Modifier.fillMaxWidth().focusRequester(asked).semantics { contentDescription = hint }, singleLine = !words, textStyle = Type.body.copy(color = Tet.Ink), cursorBrush = SolidColor(Tet.Green),
            visualTransformation = if (secret) PasswordVisualTransformation() else VisualTransformation.None,
            keyboardOptions = if (secret || words) KeyboardOptions(keyboardType = KeyboardType.Password) else KeyboardOptions.Default,
            decorationBox = { field -> if (value.isEmpty()) Text(hint, color = Tet.Faint, style = Type.body); field() })
    }
}

/** A field as one row (app.css .ask): what it is on the left, what is typed on the right. */
@Composable
fun FieldRow(label: String, value: String, hint: String, modifier: Modifier = Modifier, number: Boolean = false, onChange: (String) -> Unit) =
    Row(modifier.fillMaxWidth().background(Tet.CardHi, RoundedCornerShape(12.dp)).border(1.dp, Tet.Line, RoundedCornerShape(12.dp)).defaultMinSize(minHeight = 48.dp).padding(horizontal = 14.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = Tet.Muted, style = Type.body, maxLines = 1)
        BasicTextField(value, onChange, Modifier.weight(1f).semantics { contentDescription = label }, singleLine = true,
            textStyle = Type.h.copy(color = Tet.Ink, textAlign = androidx.compose.ui.text.style.TextAlign.End), cursorBrush = SolidColor(Tet.Green),
            keyboardOptions = if (number) KeyboardOptions(keyboardType = KeyboardType.Decimal) else KeyboardOptions.Default,
            decorationBox = { field -> Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) { if (value.isEmpty()) Text(hint, color = Tet.Faint, style = Type.body, maxLines = 1); field() } })
    }

/** How wide a list stands beside the thing it opens: about a third, on every unfolded phone and tablet. */
fun listWidth(page: androidx.compose.ui.unit.Dp): androidx.compose.ui.unit.Dp = (page * 0.37f).coerceIn(215.dp, 320.dp)

// ---- small parts of a page ----------------------------------------------------------------------------------------------

/** A calm sign of life while an answer is on its way: three dots, one after the other a little brighter. */
@Composable
fun Dots(modifier: Modifier = Modifier, color: Color = Tet.Green) {
    val t by rememberInfiniteTransition(label = "dots").animateFloat(0f, 3f, infiniteRepeatable(tween(1500, easing = LinearEasing)), label = "dots")
    Row(modifier.height(22.dp).semantics { contentDescription = "Thinking" }, horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
        repeat(3) { i ->
            val far = kotlin.math.abs(t - i - 0.5f).let { minOf(it, 3f - it) }.coerceAtMost(1f)
            Box(Modifier.size(7.dp).background(color.copy(alpha = 1f - 0.75f * far), CircleShape))
        }
    }
}

/** The name of a part of a page, with room for one small thing on the right. */
@Composable
fun Section(title: String, modifier: Modifier = Modifier, right: @Composable RowScope.() -> Unit = {}) =
    Row(modifier.fillMaxWidth().padding(top = 8.dp, start = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, color = Tet.Muted, style = Type.small, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        right()
    }

/** A row that leads somewhere, for a [RowsCard]: picture, what it is, what is in it, arrow. */
@Composable
fun DoorRow(icon: ImageVector, title: String, below: String, color: Color = Tet.Green, onClick: () -> Unit) =
    Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).defaultMinSize(minHeight = 56.dp).padding(vertical = 11.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        IconChip(icon, color)
        Column(Modifier.weight(1f)) {
            Text(title, color = Tet.Ink, style = Type.h, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (below.isNotBlank()) Text(below, color = Tet.Muted, style = Type.small, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        Icon(TetIcons.Right, null, tint = Tet.Faint, modifier = Modifier.size(20.dp))
    }
