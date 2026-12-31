package com.hosungna.caloriecalc

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import com.google.mlkit.vision.barcode.BarcodeScanner
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import java.util.concurrent.Executors

/**
 * Full-screen CameraX scanner:
 *  - live ML Kit barcode scanning (EAN-13 / EAN-8 / UPC-A / UPC-E / CODE-128) → onBarcode
 *  - shutter button → ImageCapture frame → ML Kit text recognition happens in the caller → onPhoto
 */
@Composable
fun CameraScreen(
    onClose: () -> Unit,
    onBarcode: (String) -> Unit,
    onPhoto: (Bitmap) -> Unit
) {
    val host = LocalHostContext.current
    BackHandler(onBack = onClose)

    var hasPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(host, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        )
    }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        hasPermission = granted
    }
    LaunchedEffect(Unit) {
        if (!hasPermission) permissionLauncher.launch(Manifest.permission.CAMERA)
    }
    // Re-check when coming back from the system Settings screen.
    val lifecycleOwner = host as? LifecycleOwner
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                hasPermission = ContextCompat.checkSelfPermission(host, Manifest.permission.CAMERA) ==
                    PackageManager.PERMISSION_GRANTED
            }
        }
        lifecycleOwner?.lifecycle?.addObserver(observer)
        onDispose { lifecycleOwner?.lifecycle?.removeObserver(observer) }
    }

    Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
        if (hasPermission) {
            CameraPreview(onClose = onClose, onBarcode = onBarcode, onPhoto = onPhoto)
        } else {
            Column(
                modifier = Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(28.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(str(R.string.cam_denied_title), color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(10.dp))
                Text(
                    str(R.string.cam_denied_body),
                    color = Color(0xFFD9D2CB), fontSize = 14.sp, textAlign = TextAlign.Center, lineHeight = 21.sp
                )
                Spacer(Modifier.height(22.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    PillButton(text = str(R.string.cam_open_settings), filled = true) {
                        try {
                            val i = Intent(
                                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                Uri.parse("package:" + host.packageName)
                            )
                            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            host.startActivity(i)
                        } catch (_: Exception) {
                        }
                    }
                    PillButton(text = str(R.string.cam_back), filled = false, onClick = onClose)
                }
            }
        }
    }
}

@Composable
private fun CameraPreview(
    onClose: () -> Unit,
    onBarcode: (String) -> Unit,
    onPhoto: (Bitmap) -> Unit
) {
    val host = LocalHostContext.current
    val lifecycleOwner = host as LifecycleOwner
    val previewView = remember {
        PreviewView(host).apply { scaleType = PreviewView.ScaleType.FILL_CENTER }
    }
    var imageCapture by remember { mutableStateOf<ImageCapture?>(null) }
    var captured by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var bindingError by remember { mutableStateOf(false) }

    DisposableEffect(Unit) {
        val mainExecutor = ContextCompat.getMainExecutor(host)
        val analysisExecutor = Executors.newSingleThreadExecutor()
        val scanner: BarcodeScanner = BarcodeScanning.getClient(
            BarcodeScannerOptions.Builder()
                .setBarcodeFormats(
                    Barcode.FORMAT_EAN_13, Barcode.FORMAT_EAN_8, Barcode.FORMAT_UPC_A,
                    Barcode.FORMAT_UPC_E, Barcode.FORMAT_CODE_128
                )
                .build()
        )
        val future = ProcessCameraProvider.getInstance(host)
        future.addListener({
            try {
                val provider = future.get()
                val preview = Preview.Builder().build()
                preview.setSurfaceProvider(previewView.surfaceProvider)
                val capture = ImageCapture.Builder()
                    .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                    .build()
                imageCapture = capture
                val analysis = ImageAnalysis.Builder()
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .build()
                analysis.setAnalyzer(analysisExecutor) { proxy: ImageProxy ->
                    if (captured || busy) {
                        proxy.close()
                        return@setAnalyzer
                    }
                    val media = proxy.image
                    if (media == null) {
                        proxy.close()
                        return@setAnalyzer
                    }
                    val input = InputImage.fromMediaImage(media, proxy.imageInfo.rotationDegrees)
                    scanner.process(input)
                        .addOnSuccessListener { codes ->
                            val raw = codes.firstOrNull { !it.rawValue.isNullOrBlank() }?.rawValue
                            if (raw != null && !captured && !busy) {
                                captured = true
                                mainExecutor.execute { onBarcode(raw) }
                            }
                        }
                        .addOnCompleteListener { proxy.close() }
                }
                provider.unbindAll()
                provider.bindToLifecycle(
                    lifecycleOwner, CameraSelector.DEFAULT_BACK_CAMERA, preview, capture, analysis
                )
            } catch (_: Exception) {
                bindingError = true
            }
        }, mainExecutor)
        onDispose {
            try {
                future.get().unbindAll()
            } catch (_: Exception) {
            }
            try {
                scanner.close()
            } catch (_: Exception) {
            }
            analysisExecutor.shutdown()
        }
    }

    fun takePhoto() {
        val capture = imageCapture ?: return
        if (busy || captured) return
        busy = true
        try {
            capture.takePicture(
                ContextCompat.getMainExecutor(host),
                object : ImageCapture.OnImageCapturedCallback() {
                    override fun onCaptureSuccess(image: ImageProxy) {
                        val degrees = image.imageInfo.rotationDegrees
                        val bmp = try {
                            image.toBitmap()
                        } catch (_: Exception) {
                            null
                        }
                        image.close()
                        busy = false
                        if (bmp != null) {
                            captured = true
                            onPhoto(PhotoStore.rotate(bmp, degrees))
                        }
                    }

                    override fun onError(exception: ImageCaptureException) {
                        busy = false
                    }
                }
            )
        } catch (_: Exception) {
            busy = false
        }
    }

    Box(Modifier.fillMaxSize()) {
        AndroidView(factory = { previewView }, modifier = Modifier.fillMaxSize())

        // Top bar
        Row(
            modifier = Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier.size(40.dp).clip(CircleShape)
                    .background(Color(AndroidColor.parseColor("#99000000"))).clickable { onClose() },
                contentAlignment = Alignment.Center
            ) {
                Text("✕", color = Color.White, fontSize = 17.sp)
            }
            Spacer(Modifier.width(12.dp))
            Text(str(R.string.cam_title), color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
        }

        // Bottom controls
        Column(
            modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                .navigationBarsPadding().padding(bottom = 26.dp, start = 24.dp, end = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = if (busy) str(R.string.cam_reading) else str(R.string.cam_hint),
                color = Color.White, fontSize = 13.sp, textAlign = TextAlign.Center, lineHeight = 19.sp
            )
            Spacer(Modifier.height(16.dp))
            Box(
                modifier = Modifier.size(78.dp).clip(CircleShape)
                    .border(4.dp, Color.White, CircleShape)
                    .clickable(enabled = !busy) { takePhoto() },
                contentAlignment = Alignment.Center
            ) {
                Box(
                    Modifier.size(58.dp).clip(CircleShape)
                        .background(if (busy) Color(0x80B93822) else Color(0xFFB93822))
                )
            }
        }

        if (busy) {
            CircularProgressIndicator(color = Color.White, modifier = Modifier.align(Alignment.Center).size(42.dp))
        }
        if (bindingError) {
            Text(
                str(R.string.cam_denied_body), color = Color.White,
                modifier = Modifier.align(Alignment.Center).padding(24.dp), textAlign = TextAlign.Center
            )
        }
    }
}
