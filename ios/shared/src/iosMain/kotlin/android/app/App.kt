package android.app

import android.content.Context

class Application : Context()
open class Activity : Context() { val window = android.view.Window }
