package io.vogsphere.tetnic.wallet.ui.screens

import io.vogsphere.tetnic.wallet.ui.components.TetIcons
import android.Manifest
import android.util.Size
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.outlined.QrCodeScanner
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.LocalLifecycleOwner
import io.vogsphere.tetnic.wallet.ui.components.IconChip
import io.vogsphere.tetnic.wallet.ui.components.MainButton
import io.vogsphere.tetnic.wallet.ui.components.SoftButton
import io.vogsphere.tetnic.wallet.ui.components.Type
import io.vogsphere.tetnic.wallet.ui.theme.Tet
import io.vogsphere.tetnic.wallet.wallet.QrDecode
import java.util.concurrent.Executors

/**
 * CameraX + ZXing core QR scanner (NOT ML Kit). Captures frames via CameraX and decodes with ZXing core.
 *
 * Two ways to scan: the live camera preview, and the gallery pick ([GalleryQrScan]) — offered both when the camera
 * is refused and over the preview once it is granted.
 *
 * The camera is released when this scanner leaves composition. bindToLifecycle used the activity, so the camera
 * stayed on after navigating away (Claude, 2026-12-15); a DisposableEffect now unbinds it and stops the analyzer.
 * [onScan] fires at most once per distinct QR; a QR the host leaves the scanner open for (e.g. AddTetnic
 * rejecting a non-tetnic QR) lets the next scan through (Claude, 2026-12-16).
 */
@Composable
fun QrScanner(
    onScan: (uri: String) -> Unit,
    onError: (message: String) -> Unit = {},
    onPaste: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var hasPermission by remember { mutableStateOf(false) }

    val permissionLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestPermission()
    ) { granted -> hasPermission = granted }

    LaunchedEffect(Unit) {
        hasPermission = androidx.core.content.ContextCompat.checkSelfPermission(
            context, Manifest.permission.CAMERA
        ) == android.content.pm.PackageManager.PERMISSION_GRANTED
    }

    var scanError by remember { mutableStateOf<String?>(null) }
    val scanGallery = GalleryQrScan(
        onQr = { uri -> onScan(uri) },
        onNoQr = { scanError = "No QR found in that image" },
    )

    if (!hasPermission) {
        Column(modifier.fillMaxSize().padding(horizontal = 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterVertically), horizontalAlignment = Alignment.CenterHorizontally) {
            IconChip(TetIcons.Scan)
            Text("Scan a code", color = Tet.Ink, style = Type.big, textAlign = TextAlign.Center)
            Text("The camera is used only to read the code. If you got the code as a picture, choose the picture.", color = Tet.Muted, style = Type.small,
                 textAlign = TextAlign.Center, modifier = Modifier.widthIn(max = 360.dp))
            Spacer(Modifier.height(8.dp))
            MainButton("Use the camera", icon = TetIcons.Camera) { permissionLauncher.launch(Manifest.permission.CAMERA) }
            SoftButton("Choose a picture", icon = TetIcons.Picture) { scanGallery() }
            onPaste?.let { SoftButton("Paste a code", icon = TetIcons.Paste, onClick = it) }
            scanError?.let { Text(it, color = Tet.Down, style = Type.small) }
        }
        return
    }

    // Camera granted: live preview with the gallery button over it. The release action is stored so the
    // DisposableEffect below can unbind the camera and stop the analyzer when this screen is left.
    val releaseCamera = remember { arrayOfNulls<Runnable>(1) }
    // A code on a screen across the desk is small: two fingers or the button bring it closer.
    val camera = remember { arrayOfNulls<androidx.camera.core.Camera>(1) }
    var zoom by remember { mutableStateOf(1f) }
    fun zoomTo(wanted: Float) {
        val c = camera[0] ?: return
        val most = c.cameraInfo.zoomState.value?.maxZoomRatio ?: 1f
        zoom = wanted.coerceIn(1f, most.coerceAtLeast(1f))      // as far as the camera goes: a monitor can be across the room
        c.cameraControl.setZoomRatio(zoom)
    }
    DisposableEffect(lifecycleOwner) {
        onDispose { releaseCamera[0]?.run() }
    }

    Box(modifier.fillMaxSize()) {
        AndroidView(
            factory = { ctx ->
                PreviewView(ctx).also { pv ->
                    val cameraProvider = ProcessCameraProvider.getInstance(ctx).get()
                    val preview = Preview.Builder().build().also { it.setSurfaceProvider(pv.surfaceProvider) }
                    val imageCapture = ImageCapture.Builder().build()
                    val imageAnalysis = ImageAnalysis.Builder()
                        // A sign-in code has about 70 modules a side; at 640 x 480 it was readable only right at the monitor.
                        .setTargetResolution(Size(1920, 1080))
                        .build()
                    val analyzer = Executors.newSingleThreadExecutor()
                    var lastUri: String? = null
                    imageAnalysis.setAnalyzer(analyzer) { image ->
                        // CameraX's own default ImageProxy.toBitmap(). A bad frame (a toBitmap()/decode throw) must not kill the
                        // analyzer thread or end the app — catch it and go on to the next picture (Claude, 2026-12-16). close() in a
                        // finally so the image is never leaked and the camera never stalls.
                        try {
                            val bitmap = image.toBitmap()
                            val uri = decodeQr(bitmap)
                            if (uri != null && uri != lastUri) {
                                lastUri = uri
                                onScan(uri)
                            }
                        } catch (_: Exception) {
                            // skip this frame; the analyzer thread lives on
                        } finally {
                            image.close()
                        }
                    }
                    camera[0] = cameraProvider.bindToLifecycle(
                        lifecycleOwner, CameraSelector.DEFAULT_BACK_CAMERA, preview, imageCapture, imageAnalysis
                    )
                    releaseCamera[0] = Runnable {
                        camera[0] = null
                        cameraProvider.unbindAll()
                        analyzer.shutdown()
                    }
                }
            },
            modifier = Modifier.fillMaxSize(),
        )
        Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTransformGestures { _, _, by, _ -> if (by != 1f) zoomTo(zoom * by) } })
        SoftButton(if (zoom < 1.05f) "Closer" else String.format(java.util.Locale.US, "%.1f×", zoom), Modifier.align(Alignment.CenterEnd).padding(end = 12.dp), small = true) {
            val before = zoom
            zoomTo(zoom * 2f)
            if (zoom < before * 1.05f) zoomTo(1f)               // at the camera's end the next touch goes back to the start
        }
        Row(Modifier.align(Alignment.BottomCenter).padding(bottom = 18.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            SoftButton("Choose a picture", icon = TetIcons.Picture, small = true) { scanGallery() }
            onPaste?.let { SoftButton("Paste a code", icon = TetIcons.Paste, small = true, onClick = it) }
        }
        scanError?.let {
            Text(
                it,
                color = Tet.Down,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.align(Alignment.TopCenter).padding(16.dp),
            )
        }
    }
}

private fun decodeQr(bitmap: android.graphics.Bitmap): String? {
    val pixels = IntArray(bitmap.width * bitmap.height)
    bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
    return QrDecode.decode(pixels, bitmap.width, bitmap.height)
}