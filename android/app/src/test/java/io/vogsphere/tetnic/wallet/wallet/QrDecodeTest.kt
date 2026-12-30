package io.vogsphere.tetnic.wallet.wallet

import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * QrDecode round-trip (Claude, #3, 2026-12-15): encode a tetnic-bootstrap QR with ZXing, then decode
 * it back through the shared core the camera and gallery paths use. Pure JVM (no android.graphics).
 */
class QrDecodeTest {

    private class Pixels(val argb: IntArray, val width: Int, val height: Int)

    private fun encodeQr(text: String): Pixels {
        // 0,0 yields the QR at its natural module size (1px/module) — too low-res for the
        // HybridBinarizer, so scale each module up to SCALE x SCALE pixels.
        val scale = 4
        val matrix = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, 0, 0)
        val w = matrix.width * scale
        val h = matrix.height * scale
        val argb = IntArray(w * h)
        for (y in 0 until h) {
            for (x in 0 until w) {
                val black = matrix.get(x / scale, y / scale)
                argb[y * w + x] = if (black) 0xFF000000.toInt() else 0xFFFFFFFF.toInt()
            }
        }
        return Pixels(argb, w, h)
    }

    private val chain = "e874ed9fe7b807a7ad24e6e351681bc5c9aba324c360f5d8d00b38becabcc0d4"

    @Test
    fun decodesPairBootstrapQr() {
        val uri = "tetnic-bootstrap://v1?chain=$chain&k=https%3A%2F%2Fhal.tail1234.ts.net&u=https%3A%2F%2Fhal.tail1234.ts.net"
        val p = encodeQr(uri)
        assertEquals(uri, QrDecode.decode(p.argb, p.width, p.height))
    }

    @Test
    fun decodesLightOnDarkQrViaInvertedRetry() {
        val uri = "tetnic-bootstrap://v1?chain=$chain&k=https%3A%2F%2Fhal.tail1234.ts.net&u=https%3A%2F%2Fhal.tail1234.ts.net"
        val p = encodeQr(uri)
        // Light-on-dark (e.g. a terminal screenshot): the normal pass fails, the inverted retry decodes it.
        val lightOnDark = QrDecode.invertPixels(p.argb)
        assertEquals(uri, QrDecode.decode(lightOnDark, p.width, p.height))
    }

    @Test
    fun returnsNullWhenNoQrPresent() {
        val argb = IntArray(64 * 64) { 0xFFFFFFFF.toInt() }
        assertNull(QrDecode.decode(argb, 64, 64))
    }
}