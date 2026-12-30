package androidx.fragment.app

/** The one screen of the app. Asking for Face ID needs no window on the iPhone, so there is nothing in it. */
class FragmentActivity private constructor() : android.app.Activity() { companion object { val one = FragmentActivity() } }
