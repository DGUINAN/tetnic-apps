@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)
package io.vogsphere.tetnic.wallet.ui.screens

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import io.vogsphere.tetnic.wallet.ui.presentFromRoot
import io.vogsphere.tetnic.wallet.wallet.QrDecode
import kotlinx.cinterop.*
import platform.CoreGraphics.*
import platform.PhotosUI.*
import platform.darwin.NSObject
import io.vogsphere.tetnic.wallet.util.kCGBitmapByteOrder32Big
import io.vogsphere.tetnic.wallet.util.kCGImageAlphaPremultipliedLast
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue
import platform.UIKit.*

/** Largest dimension kept before detection, as on Android. */
private const val GALLERY_MAX_DIM = 1600

/**
 * Gallery QR scan, as on Android: pick a picture, downscale it, read the QR. On the iPhone the picker is
 * the photo picker of the system, so the app never asks for all the photos. Returns a lambda that opens
 * the picker; call it from a button. [onQr] receives the code; [onNoQr] fires when no code is present,
 * never a silent no-op. A pick that is dismissed calls neither.
 */
@Composable
fun GalleryQrScan(onQr: (String) -> Unit, onNoQr: () -> Unit): () -> Unit {
    val delegate = remember { PickerDelegate(onQr, onNoQr) }
    return {
        val configuration = PHPickerConfiguration()
        configuration.selectionLimit = 1
        configuration.filter = PHPickerFilter.imagesFilter
        val picker = PHPickerViewController(configuration = configuration)
        picker.delegate = delegate
        presentFromRoot(picker)
    }
}

private class PickerDelegate(val onQr: (String) -> Unit, val onNoQr: () -> Unit) :
    NSObject(), PHPickerViewControllerDelegateProtocol {
    override fun picker(picker: PHPickerViewController, didFinishPicking: List<*>) {
        picker.dismissViewControllerAnimated(true, null)
        val result = didFinishPicking.firstOrNull() as? PHPickerResult ?: return
        result.itemProvider.loadDataRepresentationForTypeIdentifier("public.image") { data, _ ->
            // The answer comes on another thread: decode off the main thread, but hand
            // onQr/onNoQr over only through the main queue.
            val text = data?.let { UIImage(data = it) }?.let { runCatching { decodePicked(it) }.getOrNull() }
            dispatch_async(dispatch_get_main_queue()) { if (text != null) onQr(text) else onNoQr() }
        }
    }
}

/** Downscale to [GALLERY_MAX_DIM] and read the QR. Null when the picture holds no decodable QR. */
private fun decodePicked(image: UIImage): String? {
    val source = image.CGImage ?: return null
    val longest = maxOf(CGImageGetWidth(source).toDouble(), CGImageGetHeight(source).toDouble())
    val scale = if (longest > GALLERY_MAX_DIM) GALLERY_MAX_DIM / longest else 1.0
    val w = (CGImageGetWidth(source).toDouble() * scale).toInt().coerceAtLeast(1)
    val h = (CGImageGetHeight(source).toDouble() * scale).toInt().coerceAtLeast(1)
    val buffer = ByteArray(w * h * 4)
    buffer.usePinned { pinned ->
        val space = CGColorSpaceCreateDeviceRGB()
        val context = CGBitmapContextCreate(
            pinned.addressOf(0), w.toULong(), h.toULong(), 8u, (w * 4).toULong(),
            space,
            kCGImageAlphaPremultipliedLast or kCGBitmapByteOrder32Big,
        )
        CGColorSpaceRelease(space)
        if (context == null) return null
        CGContextDrawImage(context, CGRectMake(0.0, 0.0, w.toDouble(), h.toDouble()), source)
        CGContextRelease(context)
    }
    val pixels = IntArray(w * h)
    for (i in pixels.indices) {
        val r = buffer[i * 4].toInt() and 0xFF
        val g = buffer[i * 4 + 1].toInt() and 0xFF
        val b = buffer[i * 4 + 2].toInt() and 0xFF
        val a = buffer[i * 4 + 3].toInt() and 0xFF
        pixels[i] = (a shl 24) or (r shl 16) or (g shl 8) or b
    }
    return QrDecode.decode(pixels, w, h)
}
