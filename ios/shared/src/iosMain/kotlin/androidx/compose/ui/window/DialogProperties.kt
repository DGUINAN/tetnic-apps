package androidx.compose.ui.window

/** decorFitsSystemWindows = false means "use the whole screen"; on the iPhone that is usePlatformInsets = false. */
@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
fun DialogProperties(usePlatformDefaultWidth: Boolean, decorFitsSystemWindows: Boolean) =
    DialogProperties(dismissOnBackPress = true, dismissOnClickOutside = true, usePlatformDefaultWidth = usePlatformDefaultWidth, usePlatformInsets = decorFitsSystemWindows)
