package android.graphics

import org.jetbrains.skia.Image

/** A picture in memory, as the Android files use it. On the iPhone it holds a decoded Skia image. */
class Bitmap internal constructor(val skia: Image) {
    val width: Int get() = skia.width
    val height: Int get() = skia.height
}

object BitmapFactory {
    fun decodeByteArray(data: ByteArray, start: Int, count: Int): Bitmap? =
        runCatching { Image.makeFromEncoded(data.copyOfRange(start, start + count)) }.getOrNull()?.let { Bitmap(it) }
}
