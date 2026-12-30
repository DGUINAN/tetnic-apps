package android.provider

object Settings { object Global {
    const val ANIMATOR_DURATION_SCALE = "animator_duration_scale"
    /** 0 = the person has asked for less movement. */
    fun getFloat(from: Any?, name: String, or: Float): Float = if (platform.UIKit.UIAccessibilityIsReduceMotionEnabled()) 0f else or
} }
