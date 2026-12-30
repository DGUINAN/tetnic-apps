package io.vogsphere.tetnic.wallet.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.vogsphere.tetnic.wallet.research.ResearchClient
import io.vogsphere.tetnic.wallet.ui.components.Curve
import io.vogsphere.tetnic.wallet.ui.components.GlowCard
import io.vogsphere.tetnic.wallet.ui.components.LiveCard
import io.vogsphere.tetnic.wallet.ui.components.Type
import io.vogsphere.tetnic.wallet.ui.theme.Tet
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

/**
 * The Improbability runner: what the adaptive expert predictor believed, how the turn ran, and what it cost in memory.
 * One JSON document drives the page (lab repo tetnic-runner-lab, docs/telemetry-contract-v0.md, v0.3), read through
 * the tetnic's research door. The page draws what the document says and invents nothing: a field that is null shows
 * "not measured", an empty series says so in words, and the word "replay" from the document's own `source` sits in the
 * header, because until the runner serves this the numbers come from the replay prototype.
 */
data class ImprobabilityView(
    val source: String,
    val runner: String,
    val summary: JSONObject?,
    val strategies: List<Strategy>,
    val prefill: List<Point>,
    val decode: List<Point>,
    val kv: List<Point>,
    val knobs: List<Knob>) {

    data class Strategy(val id: String, val label: String, val kind: String, val hit: Double?, val cover: Double?,
                        val share: Double?, val entries: Double?, val series: List<Pair<Long, Double?>>)
    data class Point(val t: Long, val fields: JSONObject)
    data class Knob(val id: String, val label: String, val value: Boolean, val writable: Boolean,
                    val fenced: Boolean, val limitMetric: String)

    companion object {
        private fun d(o: JSONObject, k: String): Double? = if (o.isNull(k)) null else o.optDouble(k).let { if (it.isNaN()) null else it }

        private fun points(arr: JSONObject?): List<Point> {
            val a = arr?.optJSONArray("series") ?: return emptyList()
            return (0 until a.length()).map { i ->
                val o = a.getJSONObject(i)
                Point(o.optLong("t"), o)
            }
        }

        /** The document as it is; null when there is nothing to show (an error answer, or no runner configured). */
        fun of(body: String): ImprobabilityView? = runCatching {
            val j = JSONObject(body)
            if (j.has("error")) return null
            val s = j.optJSONObject("summary")
            val r = j.optJSONObject("runner")
            val list = j.optJSONObject("prediction")?.optJSONArray("strategies")
            val strategies = (0 until (list?.length() ?: 0)).map { i ->
                val o = list!!.getJSONObject(i)
                val arr = o.optJSONArray("series")
                val series = (0 until (arr?.length() ?: 0)).map { k ->
                    val p = arr!!.getJSONObject(k)
                    p.optLong("t") to d(p, "hit_rate")
                }
                Strategy(o.optString("id"), o.optString("label", o.optString("id")), o.optString("kind"),
                    d(o, "hit_rate"), d(o, "full_cover"), d(o, "share_of_tokens"), d(o, "entries"), series)
            }
            val knobs = (0 until (j.optJSONArray("knobs")?.length() ?: 0)).map { i ->
                val o = j.getJSONArray("knobs").getJSONObject(i)
                val limit = o.optJSONObject("limit")
                Knob(o.optString("id"), o.optString("label", o.optString("id")), o.optBoolean("value"),
                    o.optBoolean("writable"), o.optString("kind") == "fenced" && (limit == null || limit.isNull("min")),
                    limit?.optString("metric") ?: "this setting")
            }
            ImprobabilityView(
                j.optString("source", "unknown"),
                listOf(r?.optString("name"), r?.optString("build"), r?.optString("model"), r?.optString("machine"))
                    .filter { !it.isNullOrBlank() && it != "null" }.joinToString(" · "),
                s, strategies, points(j.optJSONObject("prefill")), points(j.optJSONObject("decode")),
                points(j.optJSONObject("kv")), knobs)
        }.getOrNull()
    }
}

@Composable
fun ImprobabilityScreen(client: ResearchClient, modifier: Modifier = Modifier) {
    var view by remember { mutableStateOf<ImprobabilityView?>(null) }
    var failed by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(true) }
    LaunchedEffect(client) {
        loading = true
        val r = runCatching { withContext(Dispatchers.IO) { ImprobabilityView.of(client.improbability()) } }
        view = r.getOrNull(); failed = if (r.isSuccess && view == null) "no runner telemetry configured on this tetnic" else r.exceptionOrNull()?.message
        loading = false
    }
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text("Improbability runner", style = Type.page, color = Tet.Ink)
        Text(
            when {
                loading -> "reading the runner…"
                failed != null -> failed!!
                else -> "Source: " + (when (view!!.source) {
                    "runner" -> "live, from the runner"
                    "replay" -> "replay, not live"
                    else -> view!!.source
                } + (if (view!!.runner.isBlank()) "" else " · " + view!!.runner))
            }, color = Tet.Muted, style = Type.small)
        val v = view ?: return@Column
        SummaryCard(v)
        PredictionCard(v)
        PhaseCard("Prefill", v.prefill, "Reading the prompt: tokens per second, and the experts fetched early, late, or wasted.")
        PhaseCard("Decode", v.decode, "Writing the answer: tokens per second, drafts accepted of offered, and the fetches.")
        KvCard(v.kv)
        KnobsCard(v.knobs)
    }
}

@Composable private fun SummaryCard(v: ImprobabilityView) = GlowCard(Modifier.fillMaxWidth()) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("Now", style = Type.head, color = Tet.Ink)
        val s = v.summary
        @Composable fun row(name: String, value: String?) = Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(name, color = Tet.Muted, style = Type.small, modifier = Modifier.weight(1f))
            Text(value ?: "not measured", color = Tet.Ink, style = Type.small)
        }
        row("Phase", s?.optString("phase_now")?.takeIf { it.isNotBlank() && it != "null" })
        row("Seats busy", s?.let { if (it.isNull("seats_busy")) null else it.optInt("seats_busy").toString() })
        row("Reading", s?.let { if (it.isNull("tokens_read_per_s")) null else it.optDouble("tokens_read_per_s").toString() + " tok/s" })
        row("Writing", s?.let { if (it.isNull("tokens_written_per_s")) null else it.optDouble("tokens_written_per_s").toString() + " tok/s" })
        row("Hit rate", s?.let { if (it.isNull("hit_rate")) null else (it.optDouble("hit_rate") * 100).format(1) + "%" })
        row("Baseline hit rate", s?.let { if (it.isNull("baseline_hit_rate")) null else (it.optDouble("baseline_hit_rate") * 100).format(1) + "%" })
        row("Best strategy", s?.optString("best_strategy")?.takeIf { it.isNotBlank() && it != "null" })
        row("Experts dropped", s?.let { if (it.isNull("experts_dropped_share")) null else (it.optDouble("experts_dropped_share") * 100).format(1) + "%" })
    }
}

@Composable private fun PredictionCard(v: ImprobabilityView) = GlowCard(Modifier.fillMaxWidth()) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Expert prediction", style = Type.head, color = Tet.Ink)
        Text("Which experts the runner believed a token would need, scored against what the router chose for real. " +
                "Controls are the same measurement with a weaker rule; the baseline is what a runner with no learning does.",
            color = Tet.Muted, style = Type.small)
        val ranked = v.strategies.sortedByDescending { it.hit ?: -1.0 }
        val shown = ranked.filter { it.kind == "candidate" }.take(5) + ranked.filter { it.kind != "candidate" }
        if (shown.isEmpty() || shown.all { it.series.isEmpty() })
            Text("not measured — the document carries no prediction series", color = Tet.Muted, style = Type.small)
        else LiveCard("Hit rate by strategy",
            shown.mapIndexed { i, s -> Curve(s.id, s.series, Tet.chart[i % Tet.chart.size]) },
            System.currentTimeMillis(), true, Modifier.fillMaxWidth().height(220.dp), "", null, { (it * 100).format(0) + "%" })
        Text("The strategies, named", style = Type.head, color = Tet.Ink)
        Row(Modifier.fillMaxWidth()) {
            Text("Strategy", color = Tet.Muted, style = Type.small, modifier = Modifier.weight(2.4f))
            Text("Kind", color = Tet.Muted, style = Type.small, modifier = Modifier.weight(1f))
            Text("Hit", color = Tet.Muted, style = Type.small, modifier = Modifier.weight(.8f))
            Text("Cover", color = Tet.Muted, style = Type.small, modifier = Modifier.weight(.8f))
        }
        ranked.forEach { s ->
            Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
                Text(s.label, color = Tet.Ink, style = Type.small, modifier = Modifier.weight(2.4f))
                Text(s.kind, color = Tet.Muted, style = Type.small, modifier = Modifier.weight(1f))
                Text(s.hit?.let { (it * 100).format(1) + "%" } ?: "not measured", color = Tet.Ink, style = Type.small, modifier = Modifier.weight(.8f))
                Text(s.cover?.let { (it * 100).format(1) + "%" } ?: "not measured", color = Tet.Ink, style = Type.small, modifier = Modifier.weight(.8f))
            }
        }
    }
}

@Composable private fun PhaseCard(title: String, points: List<ImprobabilityView.Point>, note: String) =
    GlowCard(Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = Type.head, color = Tet.Ink)
            Text(note, color = Tet.Muted, style = Type.small)
            if (points.isEmpty()) Text("not measured — this document has no " + title.lowercase() + " samples",
                color = Tet.Muted, style = Type.small)
            else LiveCard(title,
                listOf(Curve("tokens per second", points.map { it.t to it.fields.optDouble("tokens_per_s").let { d -> if (d.isNaN()) null else d } }, Tet.chart[0])),
                System.currentTimeMillis(), true, Modifier.fillMaxWidth().height(180.dp), " tok/s")
        }
    }

@Composable private fun KvCard(points: List<ImprobabilityView.Point>) = GlowCard(Modifier.fillMaxWidth()) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("KV size", style = Type.head, color = Tet.Ink)
        Text("The key-value memory the model carries, in bytes, against the same context kept entirely at 8 bit.",
            color = Tet.Muted, style = Type.small)
        if (points.isEmpty()) Text("not measured — this document has no kv samples", color = Tet.Muted, style = Type.small)
        else LiveCard("bytes", listOf(
            Curve("bytes", points.map { it.t to it.fields.optDouble("bytes").let { d -> if (d.isNaN()) null else d } }, Tet.chart[0]),
            Curve("if all 8 bit", points.map { it.t to it.fields.optDouble("bytes_if_all_8bit").let { d -> if (d.isNaN()) null else d } }, Tet.chart[1])),
            System.currentTimeMillis(), true, Modifier.fillMaxWidth().height(180.dp), " B")
    }
}

@Composable private fun KnobsCard(knobs: List<ImprobabilityView.Knob>) = GlowCard(Modifier.fillMaxWidth()) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Settings", style = Type.head, color = Tet.Ink)
        if (knobs.isEmpty()) Text("the runner offers no settings", color = Tet.Muted, style = Type.small)
        knobs.forEach { k ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(k.label, color = Tet.Ink, style = Type.small, modifier = Modifier.weight(1f))
                if (k.writable && !k.fenced) TetSwitch(k.value) { } else Text(if (k.value) "on" else "off",
                    color = Tet.Muted, style = Type.small)
            }
            if (k.fenced) Text("experimental, off — the limit for ${k.limitMetric} is not set, so the runner refuses it.",
                color = Tet.Muted, style = Type.small)
        }
    }
}

private fun Double.format(digits: Int): String = String.format("%.${digits}f", this)
