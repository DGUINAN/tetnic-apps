package io.vogsphere.tetnic.wallet.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/**
 * The icons of the concept (proto/kit.js, `P`): drawn as lines 1.7 wide with round ends in a square of 24, never filled
 * (kit.css `.ic`). The paths are the concept's own, letter for letter; this file is written from them.
 */
object TetIcons {
    private fun line(name: String, d: String): ImageVector = ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f)
        .addPath(addPathNodes(d), fill = null, stroke = SolidColor(Color.Black), strokeLineWidth = 1.7f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
        .build()

    val Phone: ImageVector by lazy { line("phone", "M8 3h8a1.500 1.500 0 0 1 1.500 1.500v15A1.500 1.500 0 0 1 16 21H8a1.500 1.500 0 0 1-1.500-1.500v-15A1.500 1.500 0 0 1 8 3zm3 15h2") }
    val Home: ImageVector by lazy { line("home", "M4 11 12 4l8 7v8a1 1 0 0 1-1 1h-4v-6H9v6H5a1 1 0 0 1-1-1z") }
    val Market: ImageVector by lazy { line("market", "M4 19V9m5 10V5m5 14v-7m5 7V8") }
    val Wallet: ImageVector by lazy { line("wallet", "M4 7.5A2.5 2.5 0 0 1 6.500 5H17v3M4 7.500V17a2 2 0 0 0 2 2h13a1 1 0 0 0 1-1V9a1 1 0 0 0-1-1H6M16.500 13.500h.01") }
    val Chat: ImageVector by lazy { line("chat", "M5 5h14a1 1 0 0 1 1 1v9a1 1 0 0 1-1 1h-7l-5 4v-4H5a1 1 0 0 1-1-1V6a1 1 0 0 1 1-1z") }
    val Manage: ImageVector by lazy { line("manage", "M5 7h9m4 0h1M5 17h1m4 0h9M16 5v4M8 15v4M5 12h5m4 0h5M12 10v4") }
    val Send: ImageVector by lazy { line("send", "M6 18 18 6m0 0H9m9 0v9") }
    val Receive: ImageVector by lazy { line("receive", "M18 6 6 18m0 0h9m-9 0V9") }
    val Swap: ImageVector by lazy { line("swap", "M7 4 4 7l3 3M4 7h13M17 14l3 3-3 3m3-3H7") }
    val Scan: ImageVector by lazy { line("scan", "M4 8V5a1 1 0 0 1 1-1h3m8 0h3a1 1 0 0 1 1 1v3m0 8v3a1 1 0 0 1-1 1h-3m-8 0H5a1 1 0 0 1-1-1v-3M4 12h16") }
    val Key: ImageVector by lazy { line("key", "M7 16a4 4 0 1 0 0-8 4 4 0 0 0 0 8zM7 12h.01M11 12h10M17.500 12v3M21 12v2.500") }   // not the concept's: that one read as a magnifying glass when small
    val Memory: ImageVector by lazy { line("memory", "M12 4c4.400 0 8 1.300 8 3s-3.600 3-8 3-8-1.300-8-3 3.600-3 8-3zM4 7v5c0 1.700 3.600 3 8 3s8-1.300 8-3V7M4 12v5c0 1.700 3.600 3 8 3s8-1.300 8-3v-5") }
    val Decision: ImageVector by lazy { line("decision", "M12 3.500 14.500 6l3.500-.2.2 3.500L20.500 12l-2.300 2.700-.2 3.500-3.500-.2L12 20.500 9.500 18l-3.500.2-.2-3.500L3.500 12l2.300-2.700L6 5.800 9.500 6zM8.800 12.200l2.200 2.100 4.200-4.500") }
    val Usage: ImageVector by lazy { line("usage", "M4 18c3 0 3.500-9 7-9s3.500 5 9 5") }
    val Play: ImageVector by lazy { line("play", "M8 5.500v13l10.500-6.500z") }
    val Pause: ImageVector by lazy { line("pause", "M8 5v14M16 5v14") }
    val Stop: ImageVector by lazy { line("stop", "M7 7h10v10H7z") }
    val Node: ImageVector by lazy { line("node", "M12 8a3 3 0 1 0 0-6 3 3 0 0 0 0 6zM5 22a3 3 0 1 0 0-6 3 3 0 0 0 0 6zM19 22a3 3 0 1 0 0-6 3 3 0 0 0 0 6zM10.600 7.600 6.400 16.300M13.400 7.600l4.200 8.700M8 19h8") }
    val Route: ImageVector by lazy { line("route", "M6 19a2 2 0 1 0 0-4 2 2 0 0 0 0 4zM18 9a2 2 0 1 0 0-4 2 2 0 0 0 0 4zM8 17h7a3.500 3.500 0 0 0 0-7H9a3 3 0 0 1 0-6h1") }
    val Cloud: ImageVector by lazy { line("cloud", "M7 18a4 4 0 0 1-.5-8A6 6 0 0 1 18 11.500 3.300 3.300 0 0 1 17.500 18z") }
    val Chip: ImageVector by lazy { line("chip", "M8 8h8v8H8zM5 5h14v14H5zM9 2v3m6-3v3M9 19v3m6-3v3M2 9h3m-3 6h3m14-6h3m-3 6h3") }
    val Search: ImageVector by lazy { line("search", "M11 18a7 7 0 1 0 0-14 7 7 0 0 0 0 14zM16 16l4.500 4.500") }
    val Check: ImageVector by lazy { line("check", "m5 12.500 4.500 4.500L19 7.500") }
    val Close: ImageVector by lazy { line("x", "M6 6l12 12M18 6 6 18") }
    val Right: ImageVector by lazy { line("right", "m9 5 7 7-7 7") }
    val Down: ImageVector by lazy { line("down", "m6 9 6 6 6-6") }
    val Back: ImageVector by lazy { line("back", "m15 5-7 7 7 7") }
    val Plus: ImageVector by lazy { line("plus", "M12 5v14M5 12h14") }
    val Star: ImageVector by lazy { line("star", "m12 4 2.400 5 5.600.7-4.100 3.800 1.100 5.500-5-2.800L7 19l1.100-5.500L4 9.700 9.600 9z") }
    val Eye: ImageVector by lazy { line("eye", "M2.500 12S6 5.500 12 5.500 21.500 12 21.500 12 18 18.500 12 18.500 2.500 12 2.500 12zM12 15a3 3 0 1 0 0-6 3 3 0 0 0 0 6z") }
    val Bell: ImageVector by lazy { line("bell", "M6 16V11a6 6 0 0 1 12 0v5l1.500 2h-15zM10 21h4") }
    val Lock: ImageVector by lazy { line("lock", "M6 11h12v9H6zM8.500 11V8a3.500 3.500 0 0 1 7 0v3") }
    val Gear: ImageVector by lazy { line("gear", "M12 15.500a3.500 3.500 0 1 0 0-7 3.500 3.500 0 0 0 0 7zM12 3v2.500m0 13V21m9-9h-2.500m-13 0H3m15.400-6.400-1.800 1.800M7.400 16.600l-1.800 1.800m12.800 0-1.800-1.800M7.400 7.400 5.600 5.600") }
    val People: ImageVector by lazy { line("people", "M9 11a3.500 3.500 0 1 0 0-7 3.500 3.500 0 0 0 0 7zM2.500 20a6.500 6.500 0 0 1 13 0M16 4.300a3.500 3.500 0 0 1 0 6.400M18 14a6.500 6.500 0 0 1 3.500 6") }
    val Link: ImageVector by lazy { line("link", "M10 14a4 4 0 0 0 5.700 0l3-3a4 4 0 0 0-5.700-5.700l-1 1M14 10a4 4 0 0 0-5.700 0l-3 3A4 4 0 0 0 11 18.700l1-1") }
    val Map: ImageVector by lazy { line("map", "M9 4 4 6v14l5-2 6 2 5-2V4l-5 2zM9 4v14m6-12v14") }
    val Info: ImageVector by lazy { line("info", "M12 21a9 9 0 1 0 0-18 9 9 0 0 0 0 18zM12 11v5m0-8.500h.01") }
    val Sun: ImageVector by lazy { line("sun", "M12 16a4 4 0 1 0 0-8 4 4 0 0 0 0 8zM12 2.500v2m0 15v2M2.500 12h2m15 0h2M5.300 5.300l1.400 1.400m10.600 10.600 1.400 1.400m0-13.400-1.400 1.400M6.700 17.300l-1.400 1.400") }

    // Drawn for the app in the same hand, where the concept has none: 24 grid, lines 1.7 wide, round ends, never filled.
    val Finger: ImageVector by lazy { line("finger", "M6 10a6 6 0 0 1 12 0v2M9 11a3 3 0 0 1 6 0v3a6 6 0 0 1-.800 3M12 11v3a8 8 0 0 1-1.500 4.500M6 13.500v1a9 9 0 0 1-.700 3M18 15a11 11 0 0 1-.600 3M9 15a9 9 0 0 1-1.200 4.500") }
    val Copy: ImageVector by lazy { line("copy", "M9 9h10a1 1 0 0 1 1 1v9a1 1 0 0 1-1 1H9a1 1 0 0 1-1-1v-9a1 1 0 0 1 1-1zM15.500 5.500V5a1 1 0 0 0-1-1H5a1 1 0 0 0-1 1v9.500a1 1 0 0 0 1 1h.500") }
    val Paste: ImageVector by lazy { line("paste", "M8 5H6a1 1 0 0 0-1 1v13a1 1 0 0 0 1 1h12a1 1 0 0 0 1-1V6a1 1 0 0 0-1-1h-2M9 3.500h6v3H9zM9 11h6M9 15h4") }
    val Share: ImageVector by lazy { line("share", "M12 15V4m0 0L8 8m4-4 4 4M5 13v5a1 1 0 0 0 1 1h12a1 1 0 0 0 1-1v-5") }
    val Camera: ImageVector by lazy { line("camera", "M4 8.500a1 1 0 0 1 1-1h2.500L9 5h6l1.500 2.500H19a1 1 0 0 1 1 1V18a1 1 0 0 1-1 1H5a1 1 0 0 1-1-1zM12 16a3 3 0 1 0 0-6 3 3 0 0 0 0 6z") }
    val Picture: ImageVector by lazy { line("picture", "M5 5h14a1 1 0 0 1 1 1v12a1 1 0 0 1-1 1H5a1 1 0 0 1-1-1V6a1 1 0 0 1 1-1zM4.500 16.500 9 12l4 4 2.500-2.500 4 4M15.500 9.500h.01") }
    val Chain: ImageVector by lazy { line("chain", "M2.500 9.500h5v5h-5zM9.500 9.500h5v5h-5zM16.500 9.500h5v5h-5zM7.500 12h2M14.500 12h2") }
    val Log: ImageVector by lazy { line("log", "M5 5h14a1 1 0 0 1 1 1v12a1 1 0 0 1-1 1H5a1 1 0 0 1-1-1V6a1 1 0 0 1 1-1zM8 10l2.500 2L8 14M13 14h3") }
    val Pulse: ImageVector by lazy { line("pulse", "M3 12h4l2.500-6 4 12 2.500-6H21") }
    val Gauge: ImageVector by lazy { line("gauge", "M5 17a8 8 0 1 1 14 0M12 13l3.500-4M12 13h.01") }
    val Talks: ImageVector by lazy { line("talks", "M4 5h10a1 1 0 0 1 1 1v6a1 1 0 0 1-1 1H9l-3 2.500V13H4a1 1 0 0 1-1-1V6a1 1 0 0 1 1-1zM18 10h2a1 1 0 0 1 1 1v6a1 1 0 0 1-1 1h-1v2.500L16 18h-5a1 1 0 0 1-1-1v-1") }
    val Mail: ImageVector by lazy { line("mail", "M5 6h14a1 1 0 0 1 1 1v10a1 1 0 0 1-1 1H5a1 1 0 0 1-1-1V7a1 1 0 0 1 1-1zM4.500 7.500 12 13l7.500-5.500") }
    val Coins: ImageVector by lazy { line("coins", "M9 14a5 5 0 1 0 0-10 5 5 0 0 0 0 10zM13.870 10.130a5 5 0 1 1-3.740 3.740") }
    val Plan: ImageVector by lazy { line("plan", "M4 7a1 1 0 0 1 1-1h14a1 1 0 0 1 1 1v10a1 1 0 0 1-1 1H5a1 1 0 0 1-1-1zM4 10h16M7 14.500h4") }
    val Register: ImageVector by lazy { line("register", "M6 11h12l1.500 8h-15zM8 11V6h6v5M10 8.500h2M9 15h.01M12 15h.01M15 15h.01") }
    val Doc: ImageVector by lazy { line("doc", "M6.500 3.500H14l4 4v13H6.500zM14 3.500v4h4M9.500 12h5M9.500 15.500h5") }
    val Done: ImageVector by lazy { line("done", "M12 21a9 9 0 1 0 0-18 9 9 0 0 0 0 18zM8 12.300l2.700 2.700L16 9.500") }
    val Forward: ImageVector by lazy { line("forward", "M5 12h14m0 0-6-6m6 6-6 6") }
    val Open: ImageVector by lazy { line("open", "M13 5h6v6M19 5l-8 8M10 6H6a1 1 0 0 0-1 1v11a1 1 0 0 0 1 1h11a1 1 0 0 0 1-1v-4") }
    val Person: ImageVector by lazy { line("person", "M12 11a3.500 3.500 0 1 0 0-7 3.500 3.500 0 0 0 0 7zM5.500 20a6.500 6.500 0 0 1 13 0") }
    val Again: ImageVector by lazy { line("again", "M19 12a7 7 0 1 1-2.100-5M19 4v4h-4") }
    val Globe: ImageVector by lazy { line("globe", "M12 21a9 9 0 1 0 0-18 9 9 0 0 0 0 18zM3 12h18M12 3c2.500 2.500 3.500 5.500 3.500 9s-1 6.500-3.500 9c-2.500-2.500-3.500-5.500-3.500-9s1-6.500 3.500-9z") }
    val Server: ImageVector by lazy { line("server", "M5 5h14v6H5zM5 13h14v6H5zM8 8h.01M8 16h.01") }
    val Endless: ImageVector by lazy { line("endless", "M8 15.500c-2 0-3.500-1.500-3.500-3.500S6 8.500 8 8.500c3 0 5 7 8 7 2 0 3.500-1.500 3.500-3.500S18 8.500 16 8.500c-3 0-5 7-8 7z") }
    val Up: ImageVector by lazy { line("up", "m6 15 6-6 6 6") }
    val Wider: ImageVector by lazy { line("wider", "M14 5h5v5M19 5l-6 6M10 19H5v-5M5 19l6-6") }
    val Narrower: ImageVector by lazy { line("narrower", "M20 4l-6 6m0-4.500V10h4.500M4 20l6-6m-4.500 0H10v4.500") }
    val Candles: ImageVector by lazy { line("candles", "M7 4v3m0 8v5M17 4v5m0 6v5M5 7h4v8H5zM15 9h4v6h-4z") }
    val Next: ImageVector by lazy { line("next", "M6 5.500v13l9-6.500zM18 5v14") }
    val Book: ImageVector by lazy { line("book", "M12 6.500C10 5 7 4.500 4 5v13c3-.500 6 0 8 1.500 2-1.500 5-2 8-1.500V5c-3-.500-6 0-8 1.500zM12 6.500v13") }
}
