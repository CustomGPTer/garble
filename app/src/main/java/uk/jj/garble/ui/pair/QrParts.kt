// SPDX-License-Identifier: GPL-3.0-only
// Garble – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.

package uk.jj.garble.ui.pair

import uk.jj.garble.R
import uk.jj.garble.Str
import android.Manifest
import android.content.pm.PackageManager
import android.util.Size as AndroidSize
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.EncodeHintType
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.common.BitMatrix
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import uk.jj.garble.ui.components.PrimaryButton
import uk.jj.garble.ui.theme.P
import java.util.concurrent.Executors

fun qrMatrix(text: String): BitMatrix = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, 0, 0, mapOf(EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M, EncodeHintType.MARGIN to 0))

/**
 * The pairing QR, drawn with rounded modules and rounded finder eyes on a white card so every
 * scanner reads it easily in any theme.
 */
@Composable
fun GarbleQr(text: String, modifier: Modifier = Modifier) {
    val p = P
    val matrix = remember(text) { qrMatrix(text) }
    Box(
        modifier.aspectRatio(1f).clip(RoundedCornerShape(26.dp)).background(Color.White).padding(18.dp)
            .semantics { contentDescription = Str.t(R.string.your_pairing_qr_code) },
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val n = matrix.width
            val cell = size.minDimension / n
            val ink = Color(0xFF0A1322)
            fun isEye(x: Int, y: Int) = (x < 7 && y < 7) || (x >= n - 7 && y < 7) || (x < 7 && y >= n - 7)
            for (y in 0 until n) for (x in 0 until n) {
                if (!matrix[x, y] || isEye(x, y)) continue
                drawRoundRect(ink, topLeft = Offset(x * cell + cell * 0.08f, y * cell + cell * 0.08f), size = Size(cell * 0.84f, cell * 0.84f), cornerRadius = CornerRadius(cell * 0.32f))
            }
            for ((ex, ey) in listOf(0 to 0, n - 7 to 0, 0 to n - 7)) {
                val o = Offset(ex * cell, ey * cell)
                drawRoundRect(ink, topLeft = o + Offset(cell * 0.5f, cell * 0.5f), size = Size(cell * 6f, cell * 6f), cornerRadius = CornerRadius(cell * 1.9f), style = Stroke(cell))
                drawRoundRect(Brush.linearGradient(listOf(ink, Color(0xFF0B5E66))), topLeft = o + Offset(cell * 2f, cell * 2f), size = Size(cell * 3f, cell * 3f), cornerRadius = CornerRadius(cell * 1f))
            }
        }
    }
}

/** Reads a QR code from one camera frame (the brightness plane only). */
private fun decodeFrame(image: ImageProxy, reader: QRCodeReader): String? {
    val plane = image.planes[0]
    val w = image.width; val h = image.height; val stride = plane.rowStride
    val buf = plane.buffer.apply { rewind() }
    val data = ByteArray(w * h)
    if (stride == w) buf.get(data, 0, minOf(data.size, buf.remaining()))
    else for (row in 0 until h) { buf.position(row * stride); buf.get(data, row * w, w) }
    val hints = mapOf(DecodeHintType.TRY_HARDER to true, DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE))
    return try {
        reader.decode(BinaryBitmap(HybridBinarizer(PlanarYUVLuminanceSource(data, w, h, 0, 0, w, h, false))), hints).text
    } catch (_: Exception) { null } finally { reader.reset() }
}

/** Camera viewfinder with a scanning line. Asks for camera access first. Calls [onCode] once per new code. */
@Composable
fun QrScanner(modifier: Modifier = Modifier, onCode: (String) -> Unit) {
    val p = P
    val context = LocalContext.current
    fun permitted() = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
    var granted by remember { mutableStateOf(permitted()) }
    var asked by remember { mutableStateOf(false) }
    var failure by remember { mutableStateOf<String?>(null) }
    val owner = LocalLifecycleOwner.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it; asked = true }
    DisposableEffect(owner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) granted = permitted()
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(Unit) { if (!granted) launcher.launch(Manifest.permission.CAMERA) }
    Box(modifier.aspectRatio(1f).clip(RoundedCornerShape(26.dp)).background(Color(0xFF02050A)), contentAlignment = Alignment.Center) {
        if (granted && failure == null) {
            CameraFeed(onCode) { failure = Str.t(R.string.camera_unavailable_close_other_camera_apps) }
            ScanOverlay()
        } else Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(Icons.Rounded.CameraAlt, null, tint = p.teal, modifier = Modifier.size(34.dp))
            Spacer(Modifier.height(10.dp))
            Text(failure ?: if (asked) Str.t(R.string.allow_camera_access_to_scan_their) else Str.t(R.string.allow_the_camera_to_scan_their), style = MaterialTheme.typography.bodyMedium, color = Color(0xFFB9C6DA), textAlign = TextAlign.Center)
            Spacer(Modifier.height(12.dp))
            PrimaryButton(if (granted) Str.t(R.string.retry_camera) else Str.t(R.string.allow_camera)) {
                failure = null
                granted = permitted()
                if (!granted) launcher.launch(Manifest.permission.CAMERA)
            }
            if (asked && !granted) androidx.compose.material3.TextButton(onClick = {
                runCatching {
                    context.startActivity(android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.parse("package:" + context.packageName)))
                }.onFailure { failure = Str.t(R.string.open_android_settings_and_allow_garble) }
            }) { Text(Str.t(R.string.open_settings), color = Color.White) }
        }
    }
}

@Composable
private fun CameraFeed(onCode: (String) -> Unit, onError: () -> Unit) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val callback by rememberUpdatedState(onCode)
    val error by rememberUpdatedState(onError)
    val view = remember(context) { PreviewView(context).apply { scaleType = PreviewView.ScaleType.FILL_CENTER; implementationMode = PreviewView.ImplementationMode.COMPATIBLE } }
    DisposableEffect(owner, view) {
        val executor = Executors.newSingleThreadExecutor()
        val main = ContextCompat.getMainExecutor(context)
        var active = true
        var release: (() -> Unit)? = null
        val reader = QRCodeReader()
        var last: String? = null
        val observer = androidx.lifecycle.Observer<androidx.camera.core.CameraState> { state ->
            if (active && state?.error != null) error()
        }
        runCatching {
            val future = ProcessCameraProvider.getInstance(context)
            future.addListener({
                if (active) runCatching {
                    val provider = future.get()
                    val preview = Preview.Builder().build().also { it.surfaceProvider = view.surfaceProvider }
                    val analysis = ImageAnalysis.Builder()
                        .setResolutionSelector(ResolutionSelector.Builder().setResolutionStrategy(ResolutionStrategy(AndroidSize(1280, 720), ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER)).build())
                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST).build()
                    val selector = if (provider.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA)) CameraSelector.DEFAULT_BACK_CAMERA else CameraSelector.DEFAULT_FRONT_CAMERA
                    val camera = provider.bindToLifecycle(owner, selector, preview, analysis)
                    release = {
                        camera.cameraInfo.cameraState.removeObserver(observer)
                        analysis.clearAnalyzer()
                        provider.unbind(preview, analysis)
                    }
                    camera.cameraInfo.cameraState.observe(owner, observer)
                    analysis.setAnalyzer(executor) { img ->
                        val text = try { decodeFrame(img, reader) } catch (_: Exception) { null } finally { img.close() }
                        if (text != null && text != last) {
                            last = text
                            main.execute {
                                if (active && owner.lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED)) callback(text)
                            }
                        }
                    }
                }.onFailure { if (active) error() }
            }, main)
        }.onFailure { if (active) error() }
        onDispose {
            active = false
            runCatching { release?.invoke() }
            executor.shutdown()
        }
    }
    AndroidView({ view }, Modifier.fillMaxSize())
}

/** Corner brackets and a sweeping teal line over the viewfinder. */
@Composable
private fun ScanOverlay() {
    val p = P
    val t = rememberInfiniteTransition(label = "scan")
    val y by t.animateFloat(0.12f, 0.88f, infiniteRepeatable(tween(1600, easing = LinearEasing), RepeatMode.Reverse), label = "line")
    Canvas(Modifier.fillMaxSize()) {
        val inset = size.minDimension * 0.12f
        val len = size.minDimension * 0.12f
        val sw = 4.dp.toPx()
        val l = inset; val tp = inset; val r = size.width - inset; val b = size.height - inset
        for ((cx, cy, dx, dy) in listOf(listOf(l, tp, 1f, 1f), listOf(r, tp, -1f, 1f), listOf(l, b, 1f, -1f), listOf(r, b, -1f, -1f))) {
            drawLine(p.teal, Offset(cx, cy), Offset(cx + len * dx, cy), sw, StrokeCap.Round)
            drawLine(p.teal, Offset(cx, cy), Offset(cx, cy + len * dy), sw, StrokeCap.Round)
        }
        val ly = size.height * y
        drawRect(Brush.verticalGradient(listOf(Color.Transparent, p.teal.copy(alpha = 0.28f)), startY = ly - 60.dp.toPx(), endY = ly), topLeft = Offset(l, ly - 60.dp.toPx()), size = Size(r - l, 60.dp.toPx()))
        drawLine(p.teal, Offset(l, ly), Offset(r, ly), 2.dp.toPx(), StrokeCap.Round)
    }
}
