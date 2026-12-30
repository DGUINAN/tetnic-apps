@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)
package com.google.zxing.qrcode

import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.common.BitMatrix
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import kotlinx.cinterop.*
import platform.CoreGraphics.*
import platform.CoreImage.*
import platform.Foundation.*
import io.vogsphere.tetnic.wallet.util.kCGBitmapByteOrder32Big
import io.vogsphere.tetnic.wallet.util.kCGImageAlphaPremultipliedLast

/**
 * The QR code writer, drawn by CoreImage's `CIQRCodeGenerator` on the iPhone. The width and height the
 * Android writer takes are left alone: the picture is drawn by its squares, so the size does not matter.
 * The grid is measured from the squares themselves: the seven squares of the finder pattern at the
 * corner give the size of one square, and every square is then read in the middle of its own square.
 */
class QRCodeWriter {
    fun encode(contents: String, format: BarcodeFormat, width: Int, height: Int, hints: Map<EncodeHintType, Any>? = null): BitMatrix {
        require(format == BarcodeFormat.QR_CODE) { "only QR codes are drawn" }
        val filter = CIFilter.filterWithName("CIQRCodeGenerator") ?: throw IllegalArgumentException("no QR code generator")
        val bytes = contents.encodeToByteArray()
        bytes.usePinned { pinned ->
            filter.setValue(NSData.create(bytes = pinned.addressOf(0), length = bytes.size.toULong()), forKey = "inputMessage")
        }
        val level = hints?.get(EncodeHintType.ERROR_CORRECTION) as? ErrorCorrectionLevel
        filter.setValue(level?.name ?: "M", forKey = "inputCorrectionLevel")
        val image = filter.outputImage ?: throw IllegalArgumentException("the code could not be drawn")
        return sample(image)
    }

    private fun sample(image: CIImage): BitMatrix {
        val scale = 16.0
        val rasterWidth: Int
        val rasterHeight: Int
        val cgImage: CGImageRef
        image.extent.useContents {
            rasterWidth = (size.width * scale).toInt().coerceAtLeast(8)
            rasterHeight = (size.height * scale).toInt().coerceAtLeast(8)
            cgImage = CIContext().createCGImage(image, fromRect = CGRectMake(origin.x, origin.y, size.width, size.height))
                ?: throw IllegalArgumentException("the code could not be drawn")
        }
        val buffer = ByteArray(rasterWidth * rasterHeight * 4)
        val grid = buffer.usePinned { pinned ->
            val space = CGColorSpaceCreateDeviceRGB()
            val context = CGBitmapContextCreate(
                pinned.addressOf(0), rasterWidth.toULong(), rasterHeight.toULong(), 8u, rasterWidth.toULong() * 4u,
                space,
                kCGImageAlphaPremultipliedLast or kCGBitmapByteOrder32Big,
            ) ?: run { CGColorSpaceRelease(space); throw IllegalArgumentException("the code could not be drawn") }
            CGContextDrawImage(context, CGRectMake(0.0, 0.0, rasterWidth.toDouble(), rasterHeight.toDouble()), cgImage)
            CGContextRelease(context)
            CGColorSpaceRelease(space)
            buffer
        }
        CGImageRelease(cgImage)
        fun dark(x: Int, y: Int): Boolean {
            val i = (y * rasterWidth + x) * 4
            return (grid[i].toInt() and 0xFF) + (grid[i + 1].toInt() and 0xFF) + (grid[i + 2].toInt() and 0xFF) < 384
        }
        // The first row with a dark square is the top of the code; its first dark run is the finder pattern.
        var top = -1
        for (y in 0 until rasterHeight) { if ((0 until rasterWidth).any { dark(it, y) }) { top = y; break } }
        if (top < 0) throw IllegalArgumentException("the code could not be drawn")
        var first = -1; var run = 0
        for (x in 0 until rasterWidth) {
            if (dark(x, top)) { if (first < 0) first = x; run++ }
            else if (run > 0) break
        }
        val pitch = run / 7.0
        if (pitch < 1.0) throw IllegalArgumentException("the code could not be drawn")
        var lastDark = first
        while (lastDark + 1 < rasterWidth && dark(lastDark + 1, top)) lastDark++
        val modulesWide = kotlin.math.round((lastDark - first + 1) / pitch).toInt()
        val modulesHigh = kotlin.math.round((rasterHeight - top) / pitch).toInt().coerceAtLeast(modulesWide)
        val matrix = BitMatrix(modulesWide, modulesHigh)
        for (my in 0 until modulesHigh) {
            for (mx in 0 until modulesWide) {
                val x = (first + (mx + 0.5) * pitch).toInt()
                val y = (top + (my + 0.5) * pitch).toInt()
                if (x in 0 until rasterWidth && y in 0 until rasterHeight && dark(x, y)) matrix.set(mx, my)
            }
        }
        return matrix
    }
}
