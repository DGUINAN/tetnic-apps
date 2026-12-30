package io.vogsphere.tetnic.wallet.wallet

import com.google.zxing.BinaryBitmap
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader

/**
 * Shared QR decode core (Claude, #3, 2026-12-15). Decodes raw ARGB pixels with ZXing core — no
 * android.graphics.Bitmap, so it is unit-testable on the JVM. The camera path ([io.vogsphere.tetnic.wallet.ui.screens.QrScanner])
 * and the gallery path both convert their image to pixels and call [decode]; the result feeds
 * [Bootstrap.parseQr]. Returns null when no QR is present, so the gallery can show "no QR found"
 * rather than a silent no-op.
 *
 * Light-on-dark QRs (e.g. a terminal screenshot) fail the first pass and are retried with the
 * pixels inverted (Claude, 5816d5f idea — ZXing 3.5.3 has no invert on RGBLuminanceSource, so the
 * retry inverts the ARGB itself, alpha preserved).
 */
object QrDecode {
    fun decode(pixels: IntArray, width: Int, height: Int): String? {
        decodeWith(RGBLuminanceSource(width, height, pixels))?.let { return it }
        return decodeWith(RGBLuminanceSource(width, height, invertPixels(pixels)))
    }

    private fun decodeWith(source: RGBLuminanceSource): String? = try {
        QRCodeReader().decode(BinaryBitmap(HybridBinarizer(source))).text
    } catch (e: Exception) {
        null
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