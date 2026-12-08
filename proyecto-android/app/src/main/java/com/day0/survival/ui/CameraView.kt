package com.day0.survival.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.foundation.layout.ColumnScope
import androidx.core.content.ContextCompat
import com.day0.survival.core.Perms
import java.util.concurrent.Executors

/** Vista de cámara trasera con análisis de fotogramas. El analizador debe cerrar el ImageProxy. */
@Composable
fun CameraView(modifier: Modifier, torch: Boolean = false, rgba: Boolean = false, analyzer: (ImageProxy) -> Unit) {
    val ctx = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val previewView = remember { PreviewView(ctx) }
    DisposableEffect(torch, rgba) {
        val future = ProcessCameraProvider.getInstance(ctx)
        val executor = Executors.newSingleThreadExecutor()
        future.addListener({
            try {
                val provider = future.get()
                val preview = Preview.Builder().build().also { it.setSurfaceProvider(previewView.surfaceProvider) }
                val builder = ImageAnalysis.Builder().setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                if (rgba) builder.setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
                val analysis = builder.build()
                analysis.setAnalyzer(executor) { img -> analyzer(img) }
                provider.unbindAll()
                val cam: Camera = provider.bindToLifecycle(owner, CameraSelector.DEFAULT_BACK_CAMERA, preview, analysis)
                cam.cameraControl.enableTorch(torch)
            } catch (_: Exception) { }
        }, ContextCompat.getMainExecutor(ctx))
        onDispose {
            try { future.get().unbindAll() } catch (_: Exception) { }
            executor.shutdown()
        }
    }
    AndroidView(factory = { previewView }, modifier = modifier)
}

/** Muestra el contenido solo con permiso de cámara; si no, ofrece pedirlo. */
@Composable
fun ColumnScope.NeedsCamera(content: @Composable () -> Unit) {
    val ctx = LocalContext.current
    var granted by remember { mutableStateOf(Perms.camera(ctx)) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it }
    if (granted) content() else {
        Panel("Permiso de cámara") {
            androidx.compose.material3.Text("Esta función necesita la cámara.")
            Big("Conceder permiso de cámara") { launcher.launch(android.Manifest.permission.CAMERA) }
        }
    }
}
