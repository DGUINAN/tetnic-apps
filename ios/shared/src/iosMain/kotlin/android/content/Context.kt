@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)
package android.content

import android.net.Uri
import java.io.File
import org.json.JSONObject
import platform.Foundation.*
import platform.UIKit.UIApplication
import io.vogsphere.tetnic.wallet.ui.shareText

/** The app itself. On the iPhone there is one of it; the Android files hand it around, so it exists here too. */
open class Context {
    val filesDir: File get() = Storage.dir
    val applicationContext: Context get() = this
    val assets = Assets
    val resources = Resources
    val contentResolver: Any? = null
    fun getSharedPreferences(name: String, mode: Int): SharedPreferences = SharedPreferences.of(name)
    fun getSystemService(name: String): Any? = if (name == CLIPBOARD_SERVICE) ClipboardManager.shared else null

    /** An [Intent.ACTION_VIEW] opens the address in the browser; an [Intent.ACTION_SEND] offers the share sheet. */
    fun startActivity(intent: Intent) {
        val target = intent.extras[Intent.EXTRA_INTENT] as? Intent ?: intent
        when (target.action) {
            Intent.ACTION_VIEW -> target.data?.let { open(it.value) }
            Intent.ACTION_SEND -> target.getStringExtra(Intent.EXTRA_TEXT)?.let { shareText(it) }
        }
    }

    private fun open(url: String) {
        val address = NSURL(string = url) ?: return
        platform.darwin.dispatch_async(platform.darwin.dispatch_get_main_queue()) {
            io.vogsphere.tetnic.wallet.ui.openOutside(address)
        }
    }
    companion object {
        const val MODE_PRIVATE = 0
        const val CLIPBOARD_SERVICE = "clipboard"
    }
}
open class ContextWrapper(val baseContext: Context) : Context()

/** Files that come with the app. */
class Bundled(val file: String) {
    fun bytes(): ByteArray = File((NSBundle.mainBundle.resourcePath ?: throw java.io.IOException("The app has no files")) + "/" + file).readBytes()
}
object Assets { fun open(name: String): java.io.InputStream = java.io.ByteArrayInputStream(Bundled(name).bytes()) }
object Resources { fun openRawResource(f: Bundled): java.io.InputStream = java.io.ByteArrayInputStream(f.bytes()) }

/** The app's own folder: never in a backup (as `allowBackup="false"` on Android). */
internal object Storage {
    val dir: File by lazy {
        val base = NSSearchPathForDirectoriesInDomains(NSApplicationSupportDirectory, NSUserDomainMask, true).first() as String
        File("$base/tetnic").also {
            if (!it.exists() && !it.mkdirs()) throw java.io.IOException("The folder of the app cannot be made")
            NSURL.fileURLWithPath(it.path, true).setResourceValue(true, NSURLIsExcludedFromBackupKey, null)
        }
    }
}

/**
 * One file for each name, written whole or not at all and unreadable while the phone is locked (UserDefaults would be neither).
 * A file that is there and cannot be read is an error, never "empty": else the next write would lose what is in it.
 */
class SharedPreferences private constructor(name: String) {
    private val file = File(Storage.dir, "$name.json")
    private val lock = NSRecursiveLock()
    private var kept: LinkedHashMap<String, Any>? = null
    private fun <T> locked(work: () -> T): T { lock.lock(); try { return work() } finally { lock.unlock() } }
    private fun all(): LinkedHashMap<String, Any> = kept ?: LinkedHashMap<String, Any>().also { m ->
        if (file.exists()) JSONObject(file.readText()).let { o -> for (k in o.keys()) m[k] = o.get(k) }
        kept = m
    }
    fun contains(k: String) = locked { k in all() }
    fun getString(k: String, or: String?): String? = locked { all()[k] as? String ?: or }
    fun getBoolean(k: String, or: Boolean) = locked { all()[k] as? Boolean ?: or }
    fun getInt(k: String, or: Int) = locked { (all()[k] as? Number)?.toInt() ?: or }
    fun getLong(k: String, or: Long) = locked { (all()[k] as? Number)?.toLong() ?: or }
    fun edit() = Editor()

    inner class Editor {
        private val changes = ArrayList<(LinkedHashMap<String, Any>) -> Unit>()
        private fun put(k: String, v: Any?): Editor { changes.add { if (v == null) it.remove(k) else it[k] = v }; return this }
        fun putString(k: String, v: String?) = put(k, v)
        fun putBoolean(k: String, v: Boolean) = put(k, v)
        fun putInt(k: String, v: Int) = put(k, v)
        fun putLong(k: String, v: Long) = put(k, v)
        fun remove(k: String) = put(k, null)
        fun clear(): Editor { changes.add { it.clear() }; return this }
        /** True when it is on the disk. When not, the old file is untouched and the app goes on with the new values. */
        fun commit(): Boolean = locked { val m = all(); changes.forEach { it(m) }; runCatching { file.writeText(JSONObject(m).toString()) }.isSuccess }
        fun apply() { commit() }
    }
    companion object {
        private val lock = NSRecursiveLock()
        private val open = HashMap<String, SharedPreferences>()
        fun of(name: String): SharedPreferences { lock.lock(); try { return open.getOrPut(name) { SharedPreferences(name) } } finally { lock.unlock() } }
    }
}
