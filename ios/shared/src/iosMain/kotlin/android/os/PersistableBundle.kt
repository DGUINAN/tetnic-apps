package android.os

/** The note Android puts on a clip; on the iPhone only the boolean the app itself sets is kept. */
class PersistableBundle {
    private val booleans = HashMap<String, Boolean>()
    fun putBoolean(key: String, value: Boolean) { booleans[key] = value }
    fun getBoolean(key: String): Boolean = booleans[key] ?: false
}
