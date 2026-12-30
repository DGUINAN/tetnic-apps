package android.content

import android.net.Uri

/**
 * The Android `Intent` the app builds for pages and for sharing. On the iPhone an [ACTION_VIEW] intent
 * opens in the browser, and an [ACTION_SEND] intent becomes the share sheet with the text.
 */
class Intent(val action: String = "", val data: Uri? = null) {
    var type: String? = null
        private set
    /** The extras, plus the wrapped intent of a chooser under `EXTRA_INTENT`. */
    internal val extras = HashMap<String, Any?>()

    fun setType(type: String): Intent = apply { this.type = type }
    fun putExtra(name: String, value: CharSequence?): Intent = apply { extras[name] = value?.toString() }
    fun getStringExtra(name: String): String? = extras[name] as? String
    fun addCategory(category: String): Intent = apply { }
    fun addFlags(flags: Int): Intent = apply { }

    companion object {
        const val ACTION_VIEW = "android.intent.action.VIEW"
        const val ACTION_SEND = "android.intent.action.SEND"
        const val ACTION_CHOOSER = "android.intent.action.CHOOSER"
        const val EXTRA_TEXT = "android.intent.extra.TEXT"
        const val EXTRA_INTENT = "android.intent.extra.INTENT"
        const val EXTRA_TITLE = "android.intent.extra.TITLE"
        const val CATEGORY_BROWSABLE = "android.intent.category.BROWSABLE"
        const val FLAG_ACTIVITY_NEW_TASK = 0x10000000
        const val FLAG_ACTIVITY_SINGLE_TOP = 0x20000000

        fun createChooser(target: Intent, title: CharSequence?): Intent =
            Intent(ACTION_CHOOSER).also { it.extras[EXTRA_INTENT] = target }
    }
}
