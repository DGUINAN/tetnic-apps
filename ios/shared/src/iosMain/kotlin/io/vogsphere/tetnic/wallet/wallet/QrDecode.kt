@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)
package io.vogsphere.tetnic.wallet.wallet

import kotlinx.cinterop.*
import platform.CoreGraphics.*
import io.vogsphere.tetnic.wallet.util.kCGBitmapByteOrder32Big
import io.vogsphere.tetnic.wallet.util.kCGImageAlphaPremultipliedLast
import platform.CoreImage.*

/**
 * Reading a QR code out of raw pixels, as on Android but with CoreImage's detection on the iPhone.
 * The camera does not use this: AVFoundation reads a QR by itself. The gallery path does. Light-on-dark
 * codes are retried with the pixels inverted, as on Android, so a terminal screenshot is read too.
 * Returns null when no QR is present.
 */
object QrDecode {
    fun decode(pixels: IntArray, width: Int, height: Int): String? {
        detect(imageOf(pixels, width, height))?.let { return it }
        return detect(imageOf(invertPixels(pixels), width, height))
    }

    private fun detect(image: CIImage?): String? {
        if (image == null) return null
        val detector = CIDetector.detectorOfType(CIDetectorTypeQRCode, CIContext(), mapOf(CIDetectorAccuracy to CIDetectorAccuracyHigh)) ?: return null
        for (feature in detector.featuresInImage(image, null)) {
            (feature as? CIQRCodeFeature)?.messageString?.let { return it }
        }
        return null
    }

    private fun imageOf(pixels: IntArray, width: Int, height: Int): CIImage? {
        val rgba = ByteArray(width * height * 4)
        for (i in pixels.indices) {
            val p = pixels[i]
            rgba[i * 4] = ((p shr 16) and 0xFF).toByte()
            rgba[i * 4 + 1] = ((p shr 8) and 0xFF).toByte()
            rgba[i * 4 + 2] = (p and 0xFF).toByte()
            rgba[i * 4 + 3] = ((p ushr 24) and 0xFF).toByte()
        }
        val cgImage = rgba.usePinned { pinned ->
            val space = CGColorSpaceCreateDeviceRGB()
            val context = CGBitmapContextCreate(
                pinned.addressOf(0), width.toULong(), height.toULong(), 8u, (width * 4).toULong(),
                space,
                kCGImageAlphaPremultipliedLast or kCGBitmapByteOrder32Big,
            )
            CGColorSpaceRelease(space)
            val image = if (context == null) null else CGBitmapContextCreateImage(context)
            if (context != null) CGContextRelease(context)
            image
        } ?: return null
        val result = CIImage(cgImage)
        CGImageRelease(cgImage)
        return result
    }

    /** Invert the RGB of every pixel, alpha preserved, so a light-on-dark QR becomes dark-on-light. */
    internal fun invertPixels(pixels: IntArray): IntArray {
        val out = IntArray(pixels.size)
        for (i in pixels.indices) {
            val p = pixels[i]
            val a = p ushr 24
            val r = 255 - ((p shr 16) and 0xFF)
            val g = 255 - ((p shr 8) and 0xFF)
            val b = 255 - (p and 0xFF)
            out[i] = (a shl 24) or (r shl 16) or (g shl 8) or b
        }
        return out
    }
}
