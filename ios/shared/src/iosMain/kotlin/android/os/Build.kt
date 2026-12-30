package android.os

object Build { const val MANUFACTURER = "Apple"; val MODEL: String get() = platform.UIKit.UIDevice.currentDevice.model }
