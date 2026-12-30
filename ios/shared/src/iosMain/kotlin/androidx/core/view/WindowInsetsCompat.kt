package androidx.core.view

import android.view.WindowInsets

class WindowInsetsCompat private constructor(private val of: WindowInsets) {
    fun isVisible(type: Int) = type == Type.ime() && of.keyboard
    object Type { fun ime() = 8 }
    companion object { fun toWindowInsetsCompat(w: WindowInsets) = WindowInsetsCompat(w) }
}
