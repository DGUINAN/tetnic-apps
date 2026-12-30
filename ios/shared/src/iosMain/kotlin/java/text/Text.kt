package java.text

import java.math.BigDecimal
import java.util.*
import platform.Foundation.*

class SimpleDateFormat(pattern: String, locale: Locale = Locale.getDefault()) {
    private val f = NSDateFormatter().apply { this.locale = NSLocale(if (locale.id == "en_US") "en_US_POSIX" else locale.id); dateFormat = pattern }
    var timeZone: TimeZone = TimeZone.getDefault(); set(v) { field = v; f.timeZone = v.ns }
    fun format(d: Date): String = f.stringFromDate(d.ns)
}

class NumberFormat private constructor(private val f: NSNumberFormatter) {
    var maximumFractionDigits: Int get() = f.maximumFractionDigits.toInt(); set(v) { f.maximumFractionDigits = v.toULong() }
    var minimumFractionDigits: Int get() = f.minimumFractionDigits.toInt(); set(v) { f.minimumFractionDigits = v.toULong() }
    var isGroupingUsed: Boolean get() = f.usesGroupingSeparator; set(v) { f.usesGroupingSeparator = v }
    var roundingMode: java.math.RoundingMode = java.math.RoundingMode.HALF_EVEN
        set(v) { field = v; f.roundingMode = when (v) { java.math.RoundingMode.HALF_UP -> NSNumberFormatterRoundHalfUp; java.math.RoundingMode.DOWN -> NSNumberFormatterRoundDown
            java.math.RoundingMode.UP -> NSNumberFormatterRoundUp; java.math.RoundingMode.FLOOR -> NSNumberFormatterRoundFloor; java.math.RoundingMode.CEILING -> NSNumberFormatterRoundCeiling
            java.math.RoundingMode.HALF_DOWN -> NSNumberFormatterRoundHalfDown; else -> NSNumberFormatterRoundHalfEven } }
    var currency: Currency? = null; set(v) { field = v; v?.let { f.currencyCode = it.currencyCode } }
    /** By way of the decimal text, so no digit of an amount passes through a Double. */
    fun format(v: Any): String = f.stringFromNumber(NSDecimalNumber(string = if (v is BigDecimal) v.toPlainString() else v.toString(), locale = NSLocale("en_US_POSIX"))) ?: v.toString()
    companion object {
        private fun of(l: Locale, style: NSNumberFormatterStyle) = NumberFormat(NSNumberFormatter().apply { locale = NSLocale(l.id); numberStyle = style })
        fun getCurrencyInstance(l: Locale) = of(l, NSNumberFormatterCurrencyStyle)
        fun getNumberInstance(l: Locale) = of(l, NSNumberFormatterDecimalStyle)
    }
}
