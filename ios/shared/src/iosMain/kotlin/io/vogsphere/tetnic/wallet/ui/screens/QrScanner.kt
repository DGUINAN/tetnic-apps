@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class, androidx.compose.ui.ExperimentalComposeUiApi::class)
package io.vogsphere.tetnic.wallet.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.UIKitInteropProperties
import androidx.compose.ui.viewinterop.UIKitView
import io.vogsphere.tetnic.wallet.ui.components.IconChip
import io.vogsphere.tetnic.wallet.ui.components.MainButton
import io.vogsphere.tetnic.wallet.ui.components.SoftButton
import io.vogsphere.tetnic.wallet.ui.components.TetIcons
import io.vogsphere.tetnic.wallet.ui.components.Type
import io.vogsphere.tetnic.wallet.ui.theme.Tet
import kotlinx.cinterop.*
import platform.AVFoundation.*

import platform.QuartzCore.*
import platform.CoreGraphics.CGRectZero
import platform.UIKit.UIInterfaceOrientationLandscapeLeft
import platform.UIKit.UIInterfaceOrientationLandscapeRight
import platform.UIKit.UIInterfaceOrientationPortraitUpsideDown
import platform.UIKit.UIView
import platform.Foundation.NSURL
import platform.UIKit.UIApplicationOpenSettingsURLString
import platform.darwin.NSObject

import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue
import platform.darwin.dispatch_queue_create
import platform.darwin.dispatch_queue_t

/**
 * The camera QR scanner, as on Android but with AVFoundation on the iPhone. The camera reads the QR
 * by itself: the session reports every code it sees, so no picture is decoded by hand here.
 *
 * Two ways to scan: the live camera preview, and the gallery pick ([GalleryQrScan]) — offered both when
 * the camera is refused and over the preview once it is granted. [onScan] fires at most once per distinct
 * QR; a QR the host leaves the scanner open for lets the next scan through, as on Android. The camera
 * stops when this scanner leaves composition.
 */
@Composable
fun QrScanner(
    onScan: (uri: String) -> Unit,
    onError: (message: String) -> Unit = {},
    onPaste: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    var hasPermission by remember { mutableStateOf(false) }
    var accessRefused by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        val status = AVCaptureDevice.authorizationStatusForMediaType(AVMediaTypeVideo)
        hasPermission = status == AVAuthorizationStatusAuthorized
        accessRefused = status == AVAuthorizationStatusDenied || status == AVAuthorizationStatusRestricted
    }
    fun askForCamera() {
        // The answer comes on another thread; state only through the main queue.
        AVCaptureDevice.requestAccessForMediaType(AVMediaTypeVideo) { granted ->
            dispatch_async(dispatch_get_main_queue()) {
                hasPermission = granted
                if (!granted) accessRefused = true
            }
        }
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
            if (accessRefused) {
                MainButton("Open Settings", icon = TetIcons.Gear) {
                    NSURL.URLWithString(UIApplicationOpenSettingsURLString)?.let { io.vogsphere.tetnic.wallet.ui.openOutside(it) }
                }
            } else {
                MainButton("Use the camera", icon = TetIcons.Camera) { askForCamera() }
            }
            SoftButton("Choose a picture", icon = TetIcons.Picture) { scanGallery() }
            onPaste?.let { SoftButton("Paste a code", icon = TetIcons.Paste, onClick = it) }
            scanError?.let { Text(it, color = Tet.Down, style = Type.small) }
        }
        return
    }

    // Camera granted: live preview with the gallery button over it. The session stops when the
    // UIKitView leaves composition (onRelease), so it never stays on after navigating away.
    val camera = remember { CameraPreview(onScan) }
    if (!camera.usable) {
        Column(modifier.fillMaxSize().padding(horizontal = 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterVertically), horizontalAlignment = Alignment.CenterHorizontally) {
            IconChip(TetIcons.Scan)
            Text("Scan a code", color = Tet.Ink, style = Type.big, textAlign = TextAlign.Center)
            Text("This phone has no camera we can use. If you got the code as a picture, choose the picture.", color = Tet.Muted, style = Type.small,
                 textAlign = TextAlign.Center, modifier = Modifier.widthIn(max = 360.dp))
            Spacer(Modifier.height(8.dp))
            SoftButton("Choose a picture", icon = TetIcons.Picture) { scanGallery() }
            onPaste?.let { SoftButton("Paste a code", icon = TetIcons.Paste, onClick = it) }
            scanError?.let { Text(it, color = Tet.Down, style = Type.small) }
        }
        return
    }
    var zoom by remember { mutableStateOf(1f) }
    fun zoomTo(wanted: Float) {
        val most = camera.maxZoom()
        zoom = wanted.coerceIn(1f, most.coerceAtLeast(1f))
        camera.setZoom(zoom)
    }

    // The picture lies ABOVE our page (placedAsOverlay), so it does not depend on what the page paints. Nothing of ours can be drawn over it,
    // so the page's "Back" gets its own room at the top and the buttons stand under the picture.
    // On a page that scrolls (the start page) there is no height to fill. The framework then asks the view for its own size, a camera
    // picture has none, and it became 0 x 0: the camera read the code and nobody saw anything. There the picture gets a height of its own.
    BoxWithConstraints(modifier.fillMaxSize()) {
    val picture = if (constraints.hasBoundedHeight) null else maxWidth.coerceIn(240.dp, 420.dp)
    Column((if (picture == null) Modifier.fillMaxSize() else Modifier.fillMaxWidth()).padding(top = 60.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        UIKitView(
            factory = { camera.view },
            update = { camera.show(it) },
            onRelease = { camera.stop() },
            modifier = if (picture == null) Modifier.fillMaxWidth().weight(1f) else Modifier.fillMaxWidth().height(picture),
            properties = UIKitInteropProperties(interactionMode = null, isNativeAccessibilityEnabled = false, placedAsOverlay = true),
        )
        Text(scanError ?: camera.state, color = if (scanError != null) Tet.Down else Tet.Muted, style = Type.small, textAlign = TextAlign.Center)
        SoftButton(if (zoom < 1.05f) "Closer" else "${tenthsLabel(zoom)}×", small = true) {
            val before = zoom
            zoomTo(zoom * 2f)
            if (zoom < before * 1.05f) zoomTo(1f)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            SoftButton("Choose a picture", icon = TetIcons.Picture, small = true) { scanGallery() }
            onPaste?.let { SoftButton("Paste a code", icon = TetIcons.Paste, small = true, onClick = it) }
        }
    }
    }
}

/** "1.5" for a zoom of 1.5, without a locale. */
private fun tenthsLabel(value: Float): String {
    val tenths = kotlin.math.round(value * 10f).toInt()
    return "${tenths / 10}.${tenths % 10}"
}

/** The camera session and its preview. It reads QR codes by itself and hands each new one on. */
private class CameraPreview(val onCode: (String) -> Unit) : NSObject(), AVCaptureMetadataOutputObjectsDelegateProtocol {
    /** The view gets its size after it is shown, and another one when the device is turned: the picture follows it there, not only at the start. */
    val view: UIView = object : UIView(CGRectZero.readValue()) {
        override fun layoutSubviews() {
            super.layoutSubviews()
            CATransaction.begin()
            CATransaction.setDisableActions(true)
            fit()
            CATransaction.commit()
            tell()
        }
    }
    private val session = AVCaptureSession()
    private val previewLayer: AVCaptureVideoPreviewLayer
    private var lastUri: String? = null
    /** One line under the picture: whether the camera runs and how large the picture is. If somebody sees no picture, this says why. */
    var state by mutableStateOf("Starting the camera…")
        private set
    /** Start and stop run on one own serial queue, never on the main queue. */
    private val sessionQueue: dispatch_queue_t? = dispatch_queue_create("io.vogsphere.camera", null)
    /** Only true when a device exists and offers QR codes; the simulator has neither. */
    val usable: Boolean

    init {
        session.sessionPreset = AVCaptureSessionPresetHigh
        val device = AVCaptureDevice.defaultDeviceWithMediaType(AVMediaTypeVideo)
        val input = device?.let { AVCaptureDeviceInput(it, null) }?.takeIf { session.canAddInput(it) }
        val output = AVCaptureMetadataOutput()
        if (input != null) session.addInput(input)
        val connected = input != null && session.canAddOutput(output)
        if (connected) session.addOutput(output)
        // The list of what can be read is empty until the output is connected to a camera, so it is asked after that; asking the output
        // for a type that is not in the list throws.
        usable = connected && output.availableMetadataObjectTypes.contains(AVMetadataObjectTypeQRCode)
        if (usable) {
            output.metadataObjectTypes = listOf(AVMetadataObjectTypeQRCode)
            output.setMetadataObjectsDelegate(this, dispatch_get_main_queue())
        }
        previewLayer = AVCaptureVideoPreviewLayer(session = session)
        previewLayer.videoGravity = AVLayerVideoGravityResizeAspectFill
    }

    fun show(inView: UIView) {
        if (previewLayer.superlayer == null) inView.layer.addSublayer(previewLayer)
        fit()
        if (usable) dispatch_async(sessionQueue ?: dispatch_get_main_queue()) { session.startRunning(); dispatch_async(dispatch_get_main_queue()) { tell() } }
    }

    private fun tell() {
        val (w, h) = previewLayer.frame.useContents { size.width.toInt() to size.height.toInt() }
        state = (if (session.running) "Point the camera at the code" else "The camera is not running") + " · $w × $h"
    }

    private fun fit() {
        previewLayer.frame = view.bounds
        // An iPad is often held across: the picture has to stand the way the screen does.
        val turn = when (view.window?.windowScene?.interfaceOrientation) {
            UIInterfaceOrientationLandscapeRight -> 0.0
            UIInterfaceOrientationLandscapeLeft -> 180.0
            UIInterfaceOrientationPortraitUpsideDown -> 270.0
            else -> 90.0
        }
        previewLayer.connection?.let { if (it.isVideoRotationAngleSupported(turn)) it.videoRotationAngle = turn }
    }

    fun stop() {
        dispatch_async(sessionQueue ?: dispatch_get_main_queue()) { session.stopRunning() }
        previewLayer.removeFromSuperlayer()
    }

    fun maxZoom(): Float {
        val input = session.inputs.firstOrNull() as? AVCaptureDeviceInput ?: return 1f
        return input.device.maxAvailableVideoZoomFactor.toFloat()
    }

    fun setZoom(factor: Float) {
        val input = session.inputs.firstOrNull() as? AVCaptureDeviceInput ?: return
        val device = input.device
        if (device.lockForConfiguration(null)) {
            device.setVideoZoomFactor(factor.toDouble().coerceIn(device.minAvailableVideoZoomFactor, device.maxAvailableVideoZoomFactor))
            device.unlockForConfiguration()
        }
    }

    override fun captureOutput(output: AVCaptureOutput, didOutputMetadataObjects: List<*>, fromConnection: AVCaptureConnection) {
        val first = didOutputMetadataObjects.firstOrNull() as? AVMetadataMachineReadableCodeObject ?: return
        val text = first.stringValue ?: return
        if (text != lastUri) {
            lastUri = text
            dispatch_async(dispatch_get_main_queue()) { onCode(text) }
        }
    }
}
