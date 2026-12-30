package android.graphics

object Color {
    fun parseColor(s: String): Int {
        val v = s.removePrefix("#").toLongOrNull(16)
        if (!s.startsWith("#") || v == null || s.length != 7 && s.length != 9) throw IllegalArgumentException("Unknown color")
        return (if (s.length == 7) v or 0xFF000000L else v).toInt()
    }
}
