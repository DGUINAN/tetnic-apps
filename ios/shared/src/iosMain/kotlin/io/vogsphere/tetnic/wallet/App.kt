package io.vogsphere.tetnic.wallet

import android.content.Bundled
import android.content.Context
import platform.Foundation.NSBundle

object R {
    object font { val manrope = Bundled("manrope.ttf"); val jetbrains_mono = Bundled("jetbrains_mono.ttf") }
    object drawable { val jag_head = Bundled("jag_head.png") }
    object raw { val font_licenses = Bundled("font_licenses.txt") }
}

object BuildConfig {
    private fun info(k: String) = NSBundle.mainBundle.objectForInfoDictionaryKey(k) as? String ?: ""
    val VERSION_NAME: String get() = info("CFBundleShortVersionString")
    val VERSION_CODE: Int get() = info("CFBundleVersion").toIntOrNull() ?: 0
    const val FLAVOR = "prod"
    const val DEBUG = false
}

/** Android keeps the app awake while an answer is written. The iPhone gives a short time for it after the app is left, and says when it ends. */
object AnswerService {
    private var task = platform.UIKit.UIBackgroundTaskInvalid
    fun begin(context: Context, who: String) = onMain { if (task == platform.UIKit.UIBackgroundTaskInvalid) task = platform.UIKit.UIApplication.sharedApplication.beginBackgroundTaskWithExpirationHandler { stop() } }
    fun end(context: Context) = onMain { stop() }
    private fun stop() { if (task != platform.UIKit.UIBackgroundTaskInvalid) { platform.UIKit.UIApplication.sharedApplication.endBackgroundTask(task); task = platform.UIKit.UIBackgroundTaskInvalid } }
    private fun onMain(work: () -> Unit) = platform.darwin.dispatch_async(platform.darwin.dispatch_get_main_queue()) { work() }
}
