@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)
package android.view

import platform.Foundation.NSNotificationCenter
import platform.Foundation.NSOperationQueue
import platform.UIKit.*
import platform.darwin.NSObjectProtocol

/** Only what the app asks its view: is the keyboard there, and has that changed. */
object View {
    val viewTreeObserver = ViewTreeObserver
    val rootWindowInsets: WindowInsets? get() = WindowInsets
}
object WindowInsets { internal var keyboard = false }
object ViewTreeObserver {
    fun interface OnGlobalLayoutListener { fun onGlobalLayout() }
    private val watched = HashMap<OnGlobalLayoutListener, List<NSObjectProtocol>>()
    fun addOnGlobalLayoutListener(l: OnGlobalLayoutListener) {
        fun on(name: String?, there: Boolean) = NSNotificationCenter.defaultCenter.addObserverForName(name, null, NSOperationQueue.mainQueue) { WindowInsets.keyboard = there; l.onGlobalLayout() }
        watched[l] = listOf(on(UIKeyboardWillShowNotification, true), on(UIKeyboardWillHideNotification, false))
    }
    fun removeOnGlobalLayoutListener(l: OnGlobalLayoutListener) { watched.remove(l)?.forEach { NSNotificationCenter.defaultCenter.removeObserver(it) } }
}

object WindowManager { object LayoutParams { const val FLAG_SECURE = 0x2000 } }

/**
 * FLAG_SECURE: the list of open apps shows an empty picture. An app cannot forbid screenshots on the iPhone, so a page that asks for this
 * flag is covered as soon as the app is left.
 */
object Window {
    private var watching: List<NSObjectProtocol> = emptyList()
    private var cover: UIView? = null
    fun addFlags(f: Int) {
        if (f and WindowManager.LayoutParams.FLAG_SECURE == 0 || watching.isNotEmpty()) return
        val c = NSNotificationCenter.defaultCenter
        watching = listOf(
            c.addObserverForName(UIApplicationWillResignActiveNotification, null, NSOperationQueue.mainQueue) { hide() },
            c.addObserverForName(UIApplicationDidBecomeActiveNotification, null, NSOperationQueue.mainQueue) { show() })
    }
    fun clearFlags(f: Int) { if (f and WindowManager.LayoutParams.FLAG_SECURE != 0) { watching.forEach { NSNotificationCenter.defaultCenter.removeObserver(it) }; watching = emptyList(); show() } }
    private fun hide() {
        val w = UIApplication.sharedApplication.connectedScenes.mapNotNull { it as? UIWindowScene }.flatMap { it.windows }.mapNotNull { it as? UIWindow }.firstOrNull { it.isKeyWindow() } ?: return
        if (cover == null) cover = UIView(frame = w.bounds).also { it.backgroundColor = UIColor.blackColor; w.addSubview(it) }
    }
    private fun show() { cover?.removeFromSuperview(); cover = null }
}
