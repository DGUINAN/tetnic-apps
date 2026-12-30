package io.vogsphere.tetnic.wallet.ui.screens

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import io.vogsphere.tetnic.wallet.wallet.QrDecode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Largest dimension kept before ZXing (Claude, #3, 2026-12-15: downscale large images first). */
private const val GALLERY_MAX_DIM = 1600

/**
 * Gallery QR scan (APP-R13; Claude, #3, 2026-12-15). Pick an image from the gallery, downscale it, and
 * decode the QR in a background coroutine. Returns a lambda that opens the picker; call it from a button.
 * [onQr] receives the decoded tetnic-bootstrap URI; [onNoQr] fires when no QR is present — never a silent
 * no-op. The decode itself is [QrDecode] (unit-tested); this file is the Android Bitmap glue.
 */
@Composable
fun GalleryQrScan(onQr: (String) -> Unit, onNoQr: () -> Unit): () -> Unit {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val text = decodeGalleryQr(context, uri)
            if (text != null) onQr(text) else onNoQr()
        }
    }
    return { launcher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
}

/** Load, downscale and decode on background dispatchers. Null when the image holds no decodable QR. */
suspend fun decodeGalleryQr(context: Context, uri: Uri): String? {
    val bitmap = withContext(Dispatchers.IO) { loadDownscaled(context, uri) } ?: return null
    return withContext(Dispatchers.Default) {
        val pixels = IntArray(bitmap.width * bitmap.height)
        bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        QrDecode.decode(pixels, bitmap.width, bitmap.height)
    }
}

/** Decode bounds first, pick an inSampleSize, then cap exactly at [GALLERY_MAX_DIM] (inSampleSize only halves). */
private fun loadDownscaled(context: Context, uri: Uri): Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
    val sample = computeInSampleSize(bounds.outWidth, bounds.outHeight, GALLERY_MAX_DIM)
    val opts = BitmapFactory.Options().apply { inSampleSize = sample }
    val decoded = context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) } ?: return null
    val largest = maxOf(decoded.width, decoded.height)
    if (largest <= GALLERY_MAX_DIM) return decoded
    val scale = GALLERY_MAX_DIM.toFloat() / largest
    val w = (decoded.width * scale).toInt().coerceAtLeast(1)
    val h = (decoded.height * scale).toInt().coerceAtLeast(1)
    val scaled = Bitmap.createScaledBitmap(decoded, w, h, true)
    decoded.recycle()
    return scaled
}

/** Largest power-of-two sample whose result still reaches the target dimension. Internal so the unit test can reach it. */
internal fun computeInSampleSize(width: Int, height: Int, targetDim: Int): Int {
    if (width <= 0 || height <= 0) return 1
    var sample = 1
    val largest = maxOf(width, height)
    while (largest / (sample * 2) >= targetDim) sample *= 2
    return sample
}