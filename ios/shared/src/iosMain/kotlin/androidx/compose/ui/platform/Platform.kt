package androidx.compose.ui.platform

import android.content.Context
import androidx.compose.runtime.staticCompositionLocalOf


val LocalContext = staticCompositionLocalOf<Context> { androidx.fragment.app.FragmentActivity.one }
val LocalView = staticCompositionLocalOf<android.view.View> { android.view.View }
