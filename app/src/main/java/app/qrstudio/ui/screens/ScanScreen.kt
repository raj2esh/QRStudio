package app.qrstudio.ui.screens

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.*
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import app.qrstudio.core.BarcodeAnalyzer
import app.qrstudio.core.ScanFormats
import app.qrstudio.core.ScanHit
import app.qrstudio.ui.ScanViewModel
import app.qrstudio.ui.components.*
import app.qrstudio.ui.theme.LocalExtras
import app.qrstudio.ui.theme.Palette
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

@Composable
fun ScanScreen(vm: ScanViewModel, hapticsOn: Boolean, onCreateFrom: (ScanViewModel.Result) -> Unit, say: (String) -> Unit) {
    val ctx = LocalContext.current
    var granted by remember { mutableStateOf(ContextCompat.checkSelfPermission(ctx, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) }
    var asked by remember { mutableStateOf(false) }
    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it; asked = true }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { it?.let(vm::scanImage) }
    val result by vm.result.collectAsState(); val note by vm.note.collectAsState()
    val haptic = LocalHapticFeedback.current
    LaunchedEffect(Unit) { if (!granted) permLauncher.launch(Manifest.permission.CAMERA) } // asked only because the user opened Scan
    LaunchedEffect(note) { note?.let { say(it); vm.clearNote() } }
    LaunchedEffect(result) { if (result != null && hapticsOn) haptic.performHapticFeedback(HapticFeedbackType.LongPress) }

    Box(Modifier.fillMaxSize()) {
        if (granted) {
            CameraScanner(paused = result != null, onHit = vm::onHit, onPickImage = { pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) })
        } else {
            Column(Modifier.fillMaxSize().statusBarsPadding().padding(28.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                IconBadge(Icons.Filled.CameraAlt, size = 72); Spacer(Modifier.height(16.dp))
                Text("Camera access needed", style = MaterialTheme.typography.headlineSmall)
                Spacer(Modifier.height(8.dp))
                Text("QR Studio uses the camera only while this screen is open, entirely on your phone. Nothing is recorded or uploaded.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(20.dp))
                if (!asked) GradientButton("Allow camera", { permLauncher.launch(Manifest.permission.CAMERA) }, Modifier.fillMaxWidth(), Icons.Filled.CameraAlt)
                else GradientButton("Open app settings", { ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", ctx.packageName, null))) }, Modifier.fillMaxWidth(), Icons.Filled.Settings)
                Spacer(Modifier.height(10.dp))
                OutlinedButton({ pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }, Modifier.fillMaxWidth()) { Icon(Icons.Filled.Image, null); Spacer(Modifier.width(8.dp)); Text("Scan from an image instead") }
            }
        }
    }
    result?.let { r -> ResultSheet(r, onDismiss = vm::dismiss, onCreate = { onCreateFrom(r); vm.dismiss() }, say = say) }
}

@Composable
private fun CameraScanner(paused: Boolean, onHit: (ScanHit) -> Unit, onPickImage: () -> Unit) {
    val ctx = LocalContext.current; val owner = LocalLifecycleOwner.current
    val pausedFlag = remember { AtomicBoolean(false) }
    SideEffect { pausedFlag.set(paused) }
    val executor = remember { Executors.newSingleThreadExecutor() }
    val analyzer = remember { BarcodeAnalyzer(pausedFlag) { hit -> android.os.Handler(android.os.Looper.getMainLooper()).post { onHit(hit) } } }
    var camera by remember { mutableStateOf<Camera?>(null) }
    var useFront by remember { mutableStateOf(false) }
    var hasFront by remember { mutableStateOf(false) }; var hasBack by remember { mutableStateOf(true) }
    var torchOn by remember { mutableStateOf(false) }
    var cameraError by remember { mutableStateOf<String?>(null) }
    val previewView = remember { PreviewView(ctx).apply { scaleType = PreviewView.ScaleType.FILL_CENTER; implementationMode = PreviewView.ImplementationMode.COMPATIBLE } }

    DisposableEffect(owner, useFront) {
        val future = ProcessCameraProvider.getInstance(ctx)
        val listener = Runnable {
            try {
                val provider = future.get()
                hasFront = provider.hasCamera(CameraSelector.DEFAULT_FRONT_CAMERA); hasBack = provider.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA)
                val sel = if (useFront && hasFront) CameraSelector.DEFAULT_FRONT_CAMERA else if (hasBack) CameraSelector.DEFAULT_BACK_CAMERA else CameraSelector.DEFAULT_FRONT_CAMERA
                val preview = Preview.Builder().build().also { it.surfaceProvider = previewView.surfaceProvider }
                val analysis = ImageAnalysis.Builder().setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST).build().also { it.setAnalyzer(executor, analyzer) }
                provider.unbindAll()
                camera = provider.bindToLifecycle(owner, sel, preview, analysis); cameraError = null
            } catch (e: Exception) { cameraError = "Camera could not start: ${e.message}" }
        }
        future.addListener(listener, ContextCompat.getMainExecutor(ctx))
        onDispose { runCatching { future.get().unbindAll() }; camera = null; torchOn = false }
    }
    DisposableEffect(Unit) { onDispose { analyzer.close(); executor.shutdown() } }
    val hasFlash = camera?.cameraInfo?.hasFlashUnit() == true
    LaunchedEffect(torchOn, camera) { if (hasFlash) camera?.cameraControl?.enableTorch(torchOn) }

    Box(Modifier.fillMaxSize()) {
        AndroidView({ previewView }, Modifier.fillMaxSize())
        ScanOverlay(active = !paused)
        Row(Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (hasFlash) FilledTonalIconToggleButton(torchOn, { torchOn = it }) { Icon(if (torchOn) Icons.Filled.FlashOn else Icons.Filled.FlashOff, "Torch") }
            if (hasFront && hasBack) FilledTonalIconButton({ useFront = !useFront }) { Icon(Icons.Filled.FlipCameraAndroid, "Switch camera") }
            FilledTonalIconButton(onPickImage) { Icon(Icons.Filled.Image, "Scan from image") }
        }
        Text(cameraError ?: "Point the camera at a QR code or barcode", Modifier.align(Alignment.BottomCenter).padding(bottom = 110.dp), color = Color.White, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun ScanOverlay(active: Boolean) {
    val reduce = LocalExtras.current.reduceMotion
    val t = rememberInfiniteTransition(label = "scan")
    val prog by t.animateFloat(0f, 1f, infiniteRepeatable(tween(2200, easing = LinearEasing), RepeatMode.Reverse), label = "line")
    Canvas(Modifier.fillMaxSize()) {
        val side = minOf(size.width, size.height) * 0.68f
        val left = (size.width - side) / 2; val top = (size.height - side) / 2 - 40f
        val frame = androidx.compose.ui.graphics.Path().apply { addRoundRect(androidx.compose.ui.geometry.RoundRect(left, top, left + side, top + side, CornerRadius(36f))) }
        val full = androidx.compose.ui.graphics.Path().apply { addRect(androidx.compose.ui.geometry.Rect(0f, 0f, size.width, size.height)) }
        drawPath(androidx.compose.ui.graphics.Path.combine(PathOperation.Difference, full, frame), Color(0x99000000))
        val c = Palette.Cyan; val arm = side * 0.14f; val sw = 8f
        fun corner(x: Float, y: Float, dx: Float, dy: Float) {
            drawLine(c, Offset(x, y + dy * 0f), Offset(x + dx * arm, y), sw, StrokeCap.Round); drawLine(c, Offset(x, y), Offset(x, y + dy * arm), sw, StrokeCap.Round)
        }
        corner(left, top, 1f, 1f); corner(left + side, top, -1f, 1f); corner(left, top + side, 1f, -1f); corner(left + side, top + side, -1f, -1f)
        if (active) {
            val y = top + 16f + (side - 32f) * (if (reduce) 0.5f else prog)
            drawLine(Brush.horizontalGradient(listOf(Color.Transparent, c, Color.Transparent), left, left + side), Offset(left + 12f, y), Offset(left + side - 12f, y), 6f, StrokeCap.Round)
        }
    }
}
