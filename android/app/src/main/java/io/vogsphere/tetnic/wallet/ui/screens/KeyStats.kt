package io.vogsphere.tetnic.wallet.ui.screens

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import io.vogsphere.tetnic.wallet.ui.components.Curve
import io.vogsphere.tetnic.wallet.ui.components.TimeCard
import io.vogsphere.tetnic.wallet.ui.components.load
import io.vogsphere.tetnic.wallet.ui.components.shortNumber
import io.vogsphere.tetnic.wallet.ui.theme.Tet
import io.vogsphere.tetnic.wallet.wallet.Runners
import io.vogsphere.tetnic.wallet.wallet.Series
import io.vogsphere.tetnic.wallet.wallet.TetnicEntry
import io.vogsphere.tetnic.wallet.wallet.UsageClient

/** Seven days, hour by hour, ending now; the start stands on a full hour. Seconds. */
fun weekBefore(nowMs: Long): Pair<Long, Long> = (nowMs / 1000).let { now -> (now - 7 * 86_400) / 3600 * 3600 to now }

/** The curves of a key's week: tokens read and written. Nothing when the key did nothing, or the tetnic tells nothing. */
fun weekCurves(all: List<Series>, from: Long, to: Long): List<Curve> = listOf("usage/tokens_in" to "read", "usage/tokens_out" to "written")
    .mapIndexedNotNull { i, (name, says) -> all.firstOrNull { it.name == name }?.takeIf { it.sum > 0 }?.let { Curve(says, it.filled(from, to), Tet.chart[i]) } }

/**
 * What the key did over the last week, as the tetnic counted it by the hour. It is tokens, not currency: the tetnic keeps no
 * record of what was taken from a key over time, only what was loaded and what is left.
 */
@Composable
fun KeyWeek(entry: TetnicEntry) {
    val curves = load(entry.id, entry.token) {
        val (from, to) = weekBefore(System.currentTimeMillis())
        weekCurves(Runners.parseSeries(UsageClient(entry.url, entry.token).series(from, to, 168)), from, to)
    }.value
    if (curves.isNullOrEmpty()) return
    TimeCard("Tokens an hour, last 7 days", curves, Modifier.fillMaxWidth(), show = { shortNumber(it) })
}
