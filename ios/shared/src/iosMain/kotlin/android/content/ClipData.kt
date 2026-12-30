package android.content

/** The Android `ClipData` the app hands to the clipboard; on the iPhone it becomes one text on the pasteboard. */
class ClipData private constructor(val label: CharSequence?, items: List<Item>) {
    val description = ClipDescription(label?.toString() ?: "")
    private val items = items
    val itemCount: Int get() = items.size
    fun getItemAt(index: Int): Item = items[index]

    class Item(private val text: CharSequence?) {
        fun coerceToText(source: Context?): CharSequence? = text
    }

    companion object {
        fun newPlainText(label: CharSequence?, text: CharSequence?): ClipData =
            ClipData(label, listOf(Item(text)))
    }
}

class ClipDescription(val label: String) {
    var extras: android.os.PersistableBundle? = null
}
