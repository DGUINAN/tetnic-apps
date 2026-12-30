package android.content

import platform.Foundation.*
import platform.UIKit.*

/** The clipboard, over the iPhone's one pasteboard. A clip marked sensitive is not synced to the other
 *  devices of this person and is given an expiration: the key is copied for one use, not kept around. */
class ClipboardManager {
    fun setPrimaryClip(clip: ClipData) {
        val text = clip.getItemAt(0)?.coerceToText(null)?.toString().orEmpty()
        val pasteboard = UIPasteboard.generalPasteboard
        if (clip.description.extras?.getBoolean("android.content.extra.IS_SENSITIVE") == true) {
            // Sensitive (an access key): one call, marked local only so it is not synced to the
            // other devices of this person, and given an expiration of five minutes, so the key
            // never sits on the pasteboard without its limits.
            pasteboard.setItems(
                listOf(mapOf("public.utf8-plain-text" to text)),
                options = mapOf(
                    UIPasteboardOptionLocalOnly to true,
                    UIPasteboardOptionExpirationDate to NSDate.dateWithTimeIntervalSinceNow(5.0 * 60.0),
                ),
            )
        } else {
            pasteboard.string = text
        }
    }

    val primaryClip: ClipData?
        get() = UIPasteboard.generalPasteboard.string?.let { ClipData.newPlainText("", it) }

    companion object {
        val shared = ClipboardManager()
    }
}
