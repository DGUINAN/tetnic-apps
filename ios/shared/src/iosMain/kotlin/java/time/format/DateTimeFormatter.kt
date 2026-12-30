package java.time.format

import java.time.ZonedDateTime
import java.util.Locale
import platform.Foundation.*

class DateTimeFormatter private constructor(private val pattern: String, private val locale: Locale) {
    fun format(t: ZonedDateTime): String = NSDateFormatter().apply {
        locale = NSLocale(if (this@DateTimeFormatter.locale.id == "en_US") "en_US_POSIX" else this@DateTimeFormatter.locale.id); timeZone = t.zone.ns; dateFormat = pattern
    }.stringFromDate(NSDate.dateWithTimeIntervalSince1970(t.toInstant().toEpochMilli() / 1000.0))
    companion object { fun ofPattern(p: String, l: Locale = Locale.getDefault()) = DateTimeFormatter(p, l) }
}
