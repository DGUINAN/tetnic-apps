package android.net

/** The address of a page or a code, as the Android files read it. Only what the app looks at is kept. */
class Uri private constructor(val value: String) {
    val scheme: String get() = value.substringBefore(':', "")

    val authority: String?
        get() {
            val rest = value.substringAfter("${scheme}://", "")
            return if (rest.isEmpty()) null else rest.substringBefore('/')
        }

    val path: String?
        get() {
            val after = value.substringAfter("${scheme}://", value)
            val slash = after.indexOf('/')
            if (slash < 0) return null
            return after.substring(slash).substringBefore('?').substringBefore('#')
        }

    override fun toString(): String = value

    companion object {
        fun parse(uriString: String): Uri = Uri(uriString)
        const val EMPTY = ""
    }
}
