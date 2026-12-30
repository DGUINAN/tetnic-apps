package java.time

import platform.Foundation.*

class ZoneId internal constructor(internal val ns: NSTimeZone) {
    internal fun offset(epochSecond: Long): Long = ns.secondsFromGMTForDate(NSDate.dateWithTimeIntervalSince1970(epochSecond.toDouble()))
    override fun toString() = ns.name
    companion object {
        fun systemDefault() = ZoneId(NSTimeZone.localTimeZone)
        fun of(id: String) = ZoneId(NSTimeZone.timeZoneWithName(id) ?: throw IllegalArgumentException("Unknown time zone $id"))
    }
}
object ZoneOffset { val UTC = ZoneId(NSTimeZone.timeZoneForSecondsFromGMT(0)) }

class Instant private constructor(private val ms: Long) : Comparable<Instant> {
    val epochSecond: Long get() = ms.floorDiv(1000L)
    fun toEpochMilli() = ms
    fun atZone(z: ZoneId) = ZonedDateTime(this, z)
    override fun compareTo(other: Instant) = ms.compareTo(other.ms)
    override fun equals(other: Any?) = other is Instant && other.ms == ms
    override fun hashCode() = ms.hashCode()
    override fun toString(): String { val l = LocalDateTime.of(epochSecond); val f = ms.mod(1000L); return "$l".let { if (it.length == 16) "$it:00" else it } + (if (f == 0L) "" else "." + "$f".padStart(3, '0')) + "Z" }
    companion object {
        fun ofEpochMilli(v: Long) = Instant(v)
        fun ofEpochSecond(v: Long) = Instant(v * 1000)
        fun now() = Instant(java.lang.System.currentTimeMillis())
        fun parse(t: String): Instant {
            val m = Regex("(.+T.+?)(?:\\.(\\d{1,9}))?Z").matchEntire(t) ?: throw IllegalArgumentException("Text '$t' could not be parsed")
            return Instant(LocalDateTime.parse(m.groupValues[1]).utcSeconds * 1000 + m.groupValues[2].padEnd(3, '0').take(3).toLong())
        }
    }
}

class LocalDate internal constructor(internal val day: Long) : Comparable<LocalDate> {
    internal val ymd: Triple<Int, Int, Int> get() {                     // days to a date, proleptic Gregorian
        val z = day + 719_468; val era = z.floorDiv(146_097L); val doe = z - era * 146_097
        val yoe = (doe - doe / 1460 + doe / 36_524 - doe / 146_096) / 365; val doy = doe - (365 * yoe + yoe / 4 - yoe / 100)
        val mp = (5 * doy + 2) / 153; val m = (if (mp < 10) mp + 3 else mp - 9).toInt()
        return Triple((yoe + era * 400 + (if (m <= 2) 1 else 0)).toInt(), m, (doy - (153 * mp + 2) / 5 + 1).toInt())
    }
    val year get() = ymd.first
    val monthValue get() = ymd.second
    val dayOfMonth get() = ymd.third
    fun toEpochDay() = day
    override fun compareTo(other: LocalDate) = day.compareTo(other.day)
    override fun equals(other: Any?) = other is LocalDate && other.day == day
    override fun hashCode() = day.hashCode()
    override fun toString() = ymd.let { (y, m, d) -> "${"$y".padStart(4, '0')}-${"$m".padStart(2, '0')}-${"$d".padStart(2, '0')}" }
    companion object {
        fun of(y: Int, m: Int, d: Int): LocalDate {
            val yy = (if (m <= 2) y - 1 else y).toLong(); val era = yy.floorDiv(400L); val yoe = yy - era * 400
            val doy = (153 * (m + (if (m > 2) -3 else 9)) + 2) / 5 + d - 1
            return LocalDate(era * 146_097 + yoe * 365 + yoe / 4 - yoe / 100 + doy - 719_468)
        }
    }
}

class LocalDateTime internal constructor(internal val utcSeconds: Long) {
    val hour get() = (utcSeconds.mod(86_400L) / 3600).toInt()
    val minute get() = (utcSeconds.mod(3600L) / 60).toInt()
    val second get() = utcSeconds.mod(60L).toInt()
    fun toLocalDate() = LocalDate(utcSeconds.floorDiv(86_400L))
    /** Read as the time at this zone; the app only asks for UTC. */
    fun atOffset(z: ZoneId) = ZonedDateTime(Instant.ofEpochSecond(utcSeconds - z.offset(utcSeconds)), z)
    override fun toString() = "${toLocalDate()}T${"$hour".padStart(2, '0')}:${"$minute".padStart(2, '0')}" + (if (second == 0) "" else ":" + "$second".padStart(2, '0'))
    companion object {
        internal fun of(s: Long) = LocalDateTime(s)
        fun parse(t: String): LocalDateTime {
            val m = Regex("(\\d{4})-(\\d\\d)-(\\d\\d)T(\\d\\d):(\\d\\d)(?::(\\d\\d))?").matchEntire(t) ?: throw IllegalArgumentException("Text '$t' could not be parsed")
            val v = m.groupValues.drop(1).map { it.ifEmpty { "0" }.toInt() }
            if (v[1] !in 1..12 || v[2] !in 1..31 || v[3] > 23 || v[4] > 59 || v[5] > 59) throw IllegalArgumentException("Text '$t' could not be parsed")
            return LocalDateTime(LocalDate.of(v[0], v[1], v[2]).day * 86_400 + v[3] * 3600 + v[4] * 60 + v[5])
        }
    }
}

class ZonedDateTime internal constructor(private val at: Instant, internal val zone: ZoneId) {
    private val local get() = LocalDateTime(at.epochSecond + zone.offset(at.epochSecond))
    val hour get() = local.hour
    val minute get() = local.minute
    val year get() = toLocalDate().year
    val dayOfYear get() = (toLocalDate().day - LocalDate.of(year, 1, 1).day + 1).toInt()
    fun toLocalDate() = local.toLocalDate()
    fun toInstant() = at
    fun atZoneSameInstant(z: ZoneId) = ZonedDateTime(at, z)
}
