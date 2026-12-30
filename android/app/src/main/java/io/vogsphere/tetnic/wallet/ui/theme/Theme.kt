package io.vogsphere.tetnic.wallet.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import io.vogsphere.tetnic.wallet.R

/**
 * APP-R7: near-black, green→lime gradients, glowing rounded cards.
 * M-33 (Claude, 2026-12-16, correction I + the token answer): the dark-theme values are the
 * prototype's kit.css dark tokens, exactly — bg, surface, surface-2, line, ink, ink-2, ink-3,
 * accent, accent-soft, lime, teal2, ok, warn, bad and the chart palette.
 */
object Tet {
    val Bg = Color(0xFF070B09)          // --bg
    val Card = Color(0xFF0F1713)        // --surface
    val CardHi = Color(0xFF17231D)      // --surface-2: raised surface, the ring's track
    val Line = Color(0xFF1F2E27)        // --line
    val Ink = Color(0xFFEAF3EE)         // --ink
    val Muted = Color(0xFFA9BAB1)       // --ink-2 (correction I: the prototype's muted colour, readable)
    val Faint = Color(0xFF84978D)       // --ink-3: the faintest text, as in the prototype's nav
    val Green = Color(0xFF3FE38C)       // --accent, == --ok
    val Lime = Color(0xFFD7F55A)        // --lime
    val Teal = Color(0xFF2BC4B4)        // --teal2
    val AccentSoft = Color(0xFF113524)  // --accent-soft, == --ok-soft: the active tab's pill
    val Up = Color(0xFF3FE38C)          // --ok
    val Down = Color(0xFFFF7B7B)        // --bad
    val Warn = Color(0xFFF2C94C)        // --warn
    val WarnSoft = Color(0xFF352A0C)    // --warn-soft
    val BadSoft = Color(0xFF3A1719)     // --bad-soft
    val OnMain = Color(0xFF04140B)      // --cta-ink: letters on the bright main button
    val ring = Brush.sweepGradient(listOf(Teal, Green, Lime, Warn, Teal))
    val cta = Brush.horizontalGradient(listOf(Green, Lime))

    // M-33 (Claude, 2026-12-16, fix 2): the prototype's .card.lit is dark with light only in the
    // corners — kit.css dark --glow, two radial lights at the top-right and the left — NOT a green
    // wash over the whole card. Plus --rim, the lit card's 1.5px gradient edge.
    val GlowA = Color(0xFF12402B)       // kit.css --glow radial 1, at 90% -5%
    val GlowB = Color(0xFF0B3A38)       // kit.css --glow radial 2, at -5% 20%
    val Rim = Brush.linearGradient(     // kit.css --rim (140deg): accent → lime → clear → teal2
        listOf(Color(0x663FE38C), Color(0x22D7F55A), Color(0x00000000), Color(0x1F2BC4B4)),
    )

    /** M-33: the prototype's chart palette (dark theme), for the wallet ring's parts and the charts. */
    val chart = listOf(
        Color(0xFF1FAE6A), Color(0xFF9870F3), Color(0xFFF0AF01), Color(0xFF6FC1FA), Color(0xFFB93D69),
    )
}

/**
 * M-33 (Claude, 2026-12-16, correction A): manrope.ttf and JetBrainsMono are variable fonts, and
 * without a variation setting Android renders their thinnest weight. One Font entry per weight the
 * kit uses — 400/500/600/700 — each pinned with FontVariation.Settings(FontVariation.weight(n)).
 */
@OptIn(ExperimentalTextApi::class)
private fun manropeAt(weight: FontWeight, w: Int) =
    Font(R.font.manrope, weight, variationSettings = FontVariation.Settings(FontVariation.weight(w)))

@OptIn(ExperimentalTextApi::class)
private fun monoAt(weight: FontWeight, w: Int) =
    Font(R.font.jetbrains_mono, weight, variationSettings = FontVariation.Settings(FontVariation.weight(w)))

val Manrope = FontFamily(
    manropeAt(FontWeight.Normal, 400), manropeAt(FontWeight.Medium, 500),
    manropeAt(FontWeight.SemiBold, 600), manropeAt(FontWeight.Bold, 700),
)
val Mono = FontFamily(
    monoAt(FontWeight.Normal, 400), monoAt(FontWeight.Medium, 500),
    monoAt(FontWeight.SemiBold, 600), monoAt(FontWeight.Bold, 700),
)

private val scheme = darkColorScheme(
    primary = Tet.Green, onPrimary = Color(0xFF04140B), secondary = Tet.Lime, tertiary = Tet.Teal,
    background = Tet.Bg, onBackground = Tet.Ink, surface = Tet.Card, onSurface = Tet.Ink,
    surfaceVariant = Tet.CardHi, onSurfaceVariant = Tet.Muted, outline = Tet.Line, error = Tet.Down,
    surfaceContainer = Tet.CardHi, surfaceContainerHigh = Tet.CardHi, surfaceContainerHighest = Tet.CardHi, surfaceTint = Tet.CardHi,
)

/** Weights as in kit.css: body 500, headings and buttons 700; every style carries Manrope. */
private val type = Typography(
    displaySmall = TextStyle(fontSize = 34.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.5).sp, fontFamily = Manrope),
    titleLarge = TextStyle(fontSize = 20.sp, fontWeight = FontWeight.Bold, fontFamily = Manrope),
    titleMedium = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.Bold, fontFamily = Manrope),
    titleSmall = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.Medium, fontFamily = Manrope),
    bodyLarge = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.Medium, fontFamily = Manrope),
    bodyMedium = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.Medium, fontFamily = Manrope),
    bodySmall = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Medium, fontFamily = Manrope),
    labelLarge = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.Medium, fontFamily = Manrope),
    labelMedium = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Medium, fontFamily = Manrope),
    labelSmall = TextStyle(fontSize = 11.sp, letterSpacing = 0.6.sp, fontWeight = FontWeight.Medium, fontFamily = Manrope),
)

@Composable
fun TetTheme(content: @Composable () -> Unit) = MaterialTheme(colorScheme = scheme, typography = type) {
    // A text that names no colour is ink, not black on our black (found on the test phone, 2026-12-20).
    androidx.compose.runtime.CompositionLocalProvider(androidx.compose.material3.LocalContentColor provides Tet.Ink, content = content)
}