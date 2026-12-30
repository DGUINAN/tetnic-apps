package io.vogsphere.tetnic.wallet.ui.screens

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Gallery downscale sampling (Claude, #3, 2026-12-15): computeInSampleSize picks the largest
 * power-of-two sample that still reaches the target dimension, so a huge gallery photo is not fed
 * to ZXing at full size. Pure JVM (no android.graphics).
 */
class GalleryQrScanTest {

    @Test
    fun samplesLargeImagesDown() {
        assertEquals(2, computeInSampleSize(4000, 3000, 1600))
        assertEquals(2, computeInSampleSize(3200, 2400, 1600))
        assertEquals(4, computeInSampleSize(8000, 6000, 1600))
    }

    @Test
    fun leavesImagesAtOrBelowTargetUnsampled() {
        assertEquals(1, computeInSampleSize(1600, 900, 1600))
        assertEquals(1, computeInSampleSize(1000, 1000, 1600))
    }

    @Test
    fun fallsBackToOneOnInvalidDimensions() {
        assertEquals(1, computeInSampleSize(0, 0, 1600))
        assertEquals(1, computeInSampleSize(-1, 500, 1600))
    }
}