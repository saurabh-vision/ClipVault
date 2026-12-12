package com.clipvault.app.features.scan

import android.graphics.Bitmap
import android.graphics.Matrix
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import androidx.camera.core.Camera
import androidx.camera.core.CameraControl
import androidx.camera.core.CameraSelector
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.saurabhvision.clipvault.R
import java.util.concurrent.Executors

/**
 * CameraX live preview with tap-to-focus, guide overlay, and lifecycle-bound analysis.
 */
@Composable
@Suppress("UnusedParameter", "TooGenericExceptionCaught")
fun CameraPreview(
    scanMode: ScanMode,
    isTorchOn: Boolean,
    onHasTorch: (Boolean) -> Unit,
    onQrDetected: (String) -> Unit,
    onFrameCaptured: (Bitmap) -> Unit,
    onError: (String) -> Unit,
    modifier: Modifier = Modifier,
    isScanningActive: Boolean = true,
    captureTrigger: Int = 0,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var cameraControl by remember { mutableStateOf<CameraControl?>(null) }
    var imageCapture by remember { mutableStateOf<ImageCapture?>(null) }
    val cameraExecutor = remember { Executors.newSingleThreadExecutor() }
    val qrThrottle = remember { QrLiveThrottle() }

    DisposableEffect(Unit) {
        onDispose {
            cameraExecutor.shutdown()
        }
    }

    LaunchedEffect(isTorchOn, cameraControl) {
        cameraControl?.enableTorch(isTorchOn)
    }

    LaunchedEffect(captureTrigger) {
        val capture = imageCapture
        if (captureTrigger > 0 && capture != null) {
            captureFrameInMemory(
                imageCapture = capture,
                context = context,
                onSuccess = onFrameCaptured,
                onError = onError,
            )
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        androidx.compose.ui.viewinterop.AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                val previewView = PreviewView(ctx).apply {
                    implementationMode = PreviewView.ImplementationMode.COMPATIBLE
                }

                val cameraProviderFuture = ProcessCameraProvider.getInstance(ctx)
                cameraProviderFuture.addListener({
                    try {
                        val cameraProvider = cameraProviderFuture.get()
                        val preview = Preview.Builder().build().also {
                            it.surfaceProvider = previewView.surfaceProvider
                        }

                        val capture = ImageCapture.Builder()
                            .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                            .build()
                        imageCapture = capture

                        val analysis = ImageAnalysis.Builder()
                            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                            .build()

                        analysis.setAnalyzer(cameraExecutor) { imageProxy ->
                            try {
                                if (scanMode == ScanMode.QR && isScanningActive) {
                                    val now = System.currentTimeMillis()
                                    if (qrThrottle.shouldScan(now)) {
                                        qrThrottle.markScanned(now)
                                        val text = QrDecoder.decodeImageProxy(imageProxy)
                                        if (text != null && qrThrottle.shouldAcceptResult(text, now)) {
                                            onQrDetected(text)
                                        }
                                    }
                                }
                            } finally {
                                imageProxy.close()
                            }
                        }

                        val cameraSelector = CameraSelector.DEFAULT_BACK_CAMERA
                        cameraProvider.unbindAll()

                        val camera = cameraProvider.bindToLifecycle(
                            lifecycleOwner,
                            cameraSelector,
                            preview,
                            capture,
                            analysis,
                        )

                        cameraControl = camera.cameraControl
                        onHasTorch(camera.cameraInfo.hasFlashUnit())

                        setupTouchAndZoom(previewView, camera)
                    } catch (e: Exception) {
                        onError(e.message ?: "Camera binding failed")
                    }
                }, ContextCompat.getMainExecutor(ctx))

                previewView
            },
        )

        // Overlay Guide
        GuideOverlay(
            scanMode = scanMode,
            modifier = Modifier.fillMaxSize(),
        )
    }
}

private fun setupTouchAndZoom(previewView: PreviewView, camera: Camera) {
    val scaleDetector = ScaleGestureDetector(
        previewView.context,
        object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScale(detector: ScaleGestureDetector): Boolean {
                val zoomState = camera.cameraInfo.zoomState.value ?: return false
                val nextRatio = (zoomState.zoomRatio * detector.scaleFactor)
                    .coerceIn(zoomState.minZoomRatio, zoomState.maxZoomRatio)
                camera.cameraControl.setZoomRatio(nextRatio)
                return true
            }
        },
    )
    previewView.setOnTouchListener { _, event ->
        scaleDetector.onTouchEvent(event)
        if (!scaleDetector.isInProgress && event.action == MotionEvent.ACTION_UP) {
            val factory = previewView.meteringPointFactory
            val point = factory.createPoint(event.x, event.y)
            val action = FocusMeteringAction.Builder(point).build()
            camera.cameraControl.startFocusAndMetering(action)
        }
        true
    }
}

/**
 * Guide frame overlay with theme styling and guide instructions.
 */
@Composable
fun GuideOverlay(
    scanMode: ScanMode,
    modifier: Modifier = Modifier,
) {
    val primaryColor = MaterialTheme.colorScheme.primary
    val guideLabel = if (scanMode == ScanMode.TEXT) {
        stringResource(R.string.scan_guide_text)
    } else {
        stringResource(R.string.scan_guide_qr)
    }

    Box(modifier = modifier) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val width = size.width
            val height = size.height

            val guideWidth = if (scanMode == ScanMode.TEXT) width * 0.85f else width * 0.75f
            val guideHeight = if (scanMode == ScanMode.TEXT) height * 0.45f else width * 0.75f

            val left = (width - guideWidth) / 2f
            val top = (height - guideHeight) / 2.2f
            val rect = Rect(Offset(left, top), Size(guideWidth, guideHeight))

            val path = Path().apply {
                addRoundRect(RoundRect(rect, CornerRadius(16.dp.toPx(), 16.dp.toPx())))
            }

            clipPath(path, clipOp = ClipOp.Difference) {
                drawRect(Color(0x99000000))
            }

            // Draw guide border
            drawRoundRect(
                color = primaryColor,
                topLeft = Offset(left, top),
                size = Size(guideWidth, guideHeight),
                cornerRadius = CornerRadius(16.dp.toPx(), 16.dp.toPx()),
                style = Stroke(width = 3.dp.toPx()),
            )
        }

        Text(
            text = guideLabel,
            style = MaterialTheme.typography.bodyMedium,
            color = Color.White,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 120.dp)
                .background(Color(0x88000000), shape = MaterialTheme.shapes.small)
                .padding(horizontal = 16.dp, vertical = 8.dp),
        )
    }
}

/**
 * Captures an in-memory bitmap from the active [ImageCapture] use case without writing to disk.
 */
@Suppress("TooGenericExceptionCaught")
fun captureFrameInMemory(
    imageCapture: ImageCapture?,
    context: android.content.Context,
    onSuccess: (Bitmap) -> Unit,
    onError: (String) -> Unit,
) {
    if (imageCapture == null) {
        onError("Camera is not ready")
        return
    }

    imageCapture.takePicture(
        ContextCompat.getMainExecutor(context),
        object : ImageCapture.OnImageCapturedCallback() {
            override fun onCaptureSuccess(image: ImageProxy) {
                try {
                    val bitmap = image.toBitmap()
                    val rotationDegrees = image.imageInfo.rotationDegrees.toFloat()
                    val rotated = ImagePrep.rotateBitmap(bitmap, rotationDegrees)
                    val cropped = ImagePrep.cropToGuide(rotated)
                    onSuccess(cropped)
                } catch (e: Exception) {
                    onError(e.message ?: "Frame conversion failed")
                } finally {
                    image.close()
                }
            }

            override fun onError(exception: ImageCaptureException) {
                onError(exception.message ?: "Image capture failed")
            }
        },
    )
}

