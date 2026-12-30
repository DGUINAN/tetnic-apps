package io.vogsphere.tetnic.wallet.ui

import platform.UIKit.UIActivityViewController
import platform.UIKit.UIApplication
import platform.UIKit.UIViewController

/** The one screen of the app, for presenting a picker or the share sheet from a Compose button. */
internal fun rootViewController(): UIViewController? {
    val windows = UIApplication.sharedApplication.windows.mapNotNull { it as? platform.UIKit.UIWindow }
    return windows.firstOrNull { it.isKeyWindow() }?.rootViewController ?: windows.firstOrNull()?.rootViewController
}

/** Opens an address outside the app. (The older openURL with one argument does nothing any more on a new iOS.) */
internal fun openOutside(address: platform.Foundation.NSURL) {
    platform.darwin.dispatch_async(platform.darwin.dispatch_get_main_queue()) {
        UIApplication.sharedApplication.openURL(address, options = emptyMap<Any?, Any>(), completionHandler = null)
    }
}

internal fun presentFromRoot(viewController: UIViewController, animated: Boolean = true) {
    platform.darwin.dispatch_async(platform.darwin.dispatch_get_main_queue()) {
        topmost(rootViewController())?.presentViewController(viewController, animated, null)
    }
}

/** The topmost controller in the presented chain, so a sheet opens over a dialog, not under it. */
private fun topmost(controller: UIViewController?): UIViewController? =
    controller?.presentedViewController?.let { topmost(it) } ?: controller

/** The share sheet for one text, the Android `ACTION_SEND` intent's place. */
internal fun shareText(text: String) {
    presentFromRoot(UIActivityViewController(listOf(text), null))
}
