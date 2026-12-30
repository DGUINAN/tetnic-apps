package io.vogsphere.tetnic.wallet.wallet

import org.json.JSONObject

/**
 * The machine a tetnic runs on, as it tells its administrator (`GET /api/admin/hardware/read`). Every field may be missing:
 * the tetnic leaves out what it could not read, and null here means "not told", never zero.
 */
data class Hardware(
    val cpus: Int?, val load1: Double?, val load5: Double?, val load15: Double?,
    val memoryTotal: Long?, val memoryUsed: Long?,
    val ownMemory: Long?, val threads: Long?, val heapUsed: Long?, val heapLimit: Long?, val ownUptime: Long?,
    val diskTotal: Long?, val diskFree: Long?, val uptime: Long?, val cards: List<Card>) {
    /** A graphics card: its name if told, and its numbers under the names the tetnic gives them. */
    data class Card(val name: String, val numbers: List<Pair<String, Double>>)

    /** How busy the processors are, 0..1: the load of the last minute over their count. Above 1 it is waiting work; shown as full. */
    val cpuPart: Float? get() = if (load1 == null || cpus == null || cpus <= 0) null else (load1 / cpus).toFloat().coerceIn(0f, 1f)
    val memoryPart: Float? get() = part(memoryUsed, memoryTotal)
    val diskPart: Float? get() = part(diskTotal?.let { t -> diskFree?.let { f -> (t - f).coerceAtLeast(0) } }, diskTotal)
    val heapPart: Float? get() = part(heapUsed, heapLimit)

    companion object {
        fun part(used: Long?, total: Long?): Float? = if (used == null || total == null || total <= 0 || used < 0) null else (used.toDouble() / total).toFloat().coerceIn(0f, 1f)

        fun parse(json: String): Hardware {
            val o = JSONObject(json)
            fun JSONObject?.long(k: String): Long? = if (this == null || isNull(k) || !has(k)) null else optLong(k, -1).takeIf { it >= 0 }
            fun JSONObject?.real(k: String): Double? = if (this == null || isNull(k) || !has(k)) null else optDouble(k).takeIf { !it.isNaN() && it >= 0 }
            val cpu = o.optJSONObject("cpu"); val memory = o.optJSONObject("memory"); val own = o.optJSONObject("process"); val disk = o.optJSONObject("disk")
            val cards = o.optJSONArray("graphics_cards")?.let { a -> (0 until a.length()).mapNotNull { a.optJSONObject(it) } }.orEmpty().map { c ->
                val names = c.keys().asSequence().toList()
                Card(listOf("name", "model").firstNotNullOfOrNull { k -> if (c.isNull(k)) null else c.optString(k).ifBlank { null } } ?: "",
                    names.filter { it != "name" && it != "model" }.sorted().mapNotNull { k -> (c.opt(k) as? Number)?.let { k to it.toDouble() } })   // by name: the same order at every read
            }
            return Hardware(cpu.long("count")?.toInt(), cpu.real("load_1min"), cpu.real("load_5min"), cpu.real("load_15min"),
                memory.long("total_bytes"), memory.long("used_bytes"),
                own.long("memory_bytes"), own.long("threads"), own.long("heap_used_bytes"), own.long("heap_limit_bytes"), own.long("uptime_seconds"),
                disk.long("total_bytes"), disk.long("free_bytes"), o.long("uptime_seconds"), cards)
        }

        /** "3 days", "5 h", "12 min": how long something has run. */
        fun ranFor(seconds: Long): String = when {
            seconds >= 2 * 86_400 -> "${seconds / 86_400} days"
            seconds >= 86_400 -> "1 day"
            seconds >= 3_600 -> "${seconds / 3_600} h"
            seconds >= 60 -> "${seconds / 60} min"
            else -> "just started"
        }

        /** A whole percent of a part 0..1. */
        fun percent(part: Float): String = "${Math.round(part * 100)}%"

        /** A number of a graphics card with the name the tetnic gave it: "memory_used_mb" 9000 -> "memory used 9,000 MB". */
        fun cardNumber(key: String, value: Double): String {
            val unit = when { key.endsWith("_percent") -> "%"; key.endsWith("_mb") -> " MB"; key.endsWith("_gb") -> " GB"; key.endsWith("_c") || key.endsWith("_celsius") -> " °C"; key.endsWith("_watts") || key.endsWith("_w") -> " W"; else -> "" }
            val name = key.removeSuffix("_percent").removeSuffix("_mb").removeSuffix("_gb").removeSuffix("_celsius").removeSuffix("_c").removeSuffix("_watts").removeSuffix("_w").replace('_', ' ')
            val n = if (value == Math.floor(value) && value < 1e15) String.format(java.util.Locale.US, "%,d", value.toLong()) else String.format(java.util.Locale.US, "%.1f", value)
            return "$name $n$unit".trim()
        }
    }
}
