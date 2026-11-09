package com.elotmanik.driverbreak.merchant.scan

import android.os.Handler
import android.os.Looper
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.lifecycle.awaitInstance
import androidx.camera.view.PreviewView
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

/**
 * Shows the back camera and reports each frame's QR text, or null when the
 * frame has none. The picture is not stored. A missing camera calls
 * [onUnavailable] and leaves the screen up.
 */
@Composable
fun QrCameraPreview(
    onCode: (String?) -> Unit,
    onUnavailable: () -> Unit,
    modifier: Modifier = Modifier,
    bindAttempt: Int = 0,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val onCodeState by rememberUpdatedState(onCode)
    val onUnavailableState by rememberUpdatedState(onUnavailable)
    val scope = rememberCoroutineScope()
    val previewView = remember {
        PreviewView(context).apply {
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
            scaleType = PreviewView.ScaleType.FILL_CENTER
        }
    }
    AndroidView(factory = { previewView }, modifier = modifier)
    DisposableEffect(lifecycleOwner, bindAttempt) {
        val running = AtomicBoolean(true)
        val executor = Executors.newSingleThreadExecutor()
        val bound = AtomicReference<ProcessCameraProvider>(null)
        val job = scope.launch {
            val provider = try {
                ProcessCameraProvider.awaitInstance(context)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (running.get()) onUnavailableState()
                return@launch
            }
            if (!running.get()) return@launch
            bound.set(provider)
            try {
                val preview = Preview.Builder().build().also { it.surfaceProvider = previewView.surfaceProvider }
                val analysis = ImageAnalysis.Builder()
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .build()
                analysis.setAnalyzer(executor, QrImageAnalyzer { text ->
                    if (running.get()) onCodeState(text)
                })
                provider.unbindAll()
                val selector = when {
                    provider.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA) -> CameraSelector.DEFAULT_BACK_CAMERA
                    provider.hasCamera(CameraSelector.DEFAULT_FRONT_CAMERA) -> CameraSelector.DEFAULT_FRONT_CAMERA
                    else -> {
                        onUnavailableState()
                        return@launch
                    }
                }
                provider.bindToLifecycle(lifecycleOwner, selector, preview, analysis)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (running.get()) onUnavailableState()
            }
        }
        onDispose {
            running.set(false)
            job.cancel()
            executor.shutdown()
            bound.get()?.unbindAll()
        }
    }
}

private class QrImageAnalyzer(
    private val onCode: (String?) -> Unit,
) : ImageAnalysis.Analyzer {

    private val mainHandler = Handler(Looper.getMainLooper())

    override fun analyze(image: ImageProxy) {
        val text = try {
            decode(image)
        } finally {
            image.close()
        }
        mainHandler.post { onCode(text) }
    }

    private fun decode(image: ImageProxy): String? {
        val plane = image.planes.firstOrNull() ?: return null
        val buffer = plane.buffer.duplicate()
        buffer.rewind()
        val raw = ByteArray(buffer.remaining())
        buffer.get(raw)
        return QrFrameDecoder.decodeYPlane(
            raw = raw,
            width = image.width,
            height = image.height,
            rowStride = plane.rowStride,
            pixelStride = plane.pixelStride,
        )
    }
}
