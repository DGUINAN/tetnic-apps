package android.util

object Base64 {
    const val DEFAULT = 0; const val NO_WRAP = 2
    /** Line ends are allowed, as on Android. */
    fun decode(s: String, flags: Int): ByteArray = java.util.Base64.getDecoder().decode(s.filterNot { it == '\n' || it == '\r' || it == ' ' })
    /** Always in one line: every use in the app asks for NO_WRAP. */
    fun encodeToString(b: ByteArray, flags: Int): String { require(flags and NO_WRAP != 0); return java.util.Base64.getEncoder().encodeToString(b) }
}
