package com.lookup.app.feature.sky

import android.graphics.Bitmap
import android.hardware.camera2.CameraCharacteristics
import androidx.annotation.OptIn
import androidx.camera.camera2.interop.Camera2CameraInfo
import androidx.camera.camera2.interop.ExperimentalCamera2Interop
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.lookup.app.core.math.GeoMath
import com.lookup.app.core.ui.theme.SkyPalette
import com.lookup.app.core.ui.theme.TelemetryMonoStyle
import java.util.concurrent.Executors
import kotlin.math.atan
import kotlin.math.tan

/**
 * Full-screen CameraX Live AR viewfinder ("Sky Glass") with:
 * - Exact Camera2 focal-length/sensor FOV extraction
 * - Pinch-to-zoom FOV scaling
 * - Optional lightweight Optical CV Snap ImageAnalysis (~6 Hz)
 * - Optional Red-Light Night Vision optical tint
 */
@OptIn(ExperimentalCamera2Interop::class)
@Composable
fun SkyArCameraView(
    opticalSnapEnabled: Boolean,
    nightVision: Boolean,
    onFovChanged: (hFovDeg: Double, vFovDeg: Double) -> Unit,
    onOpticalSnapHint: (OpticalSnapHint?) -> Unit,
    onRegisterSnapshotProvider: ((() -> Bitmap?)?) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var boundCamera by remember { mutableStateOf<Camera?>(null) }
    var baseHFovDeg by remember { mutableStateOf(54.0) }
    var baseVFovDeg by remember { mutableStateOf(70.0) }
    var zoomRatio by remember { mutableFloatStateOf(1.0f) }

    val analysisExecutor = remember { Executors.newSingleThreadExecutor() }

    val previewView = remember {
        PreviewView(context).apply {
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
            scaleType = PreviewView.ScaleType.FILL_CENTER
        }
    }

    DisposableEffect(lifecycleOwner, opticalSnapEnabled) {
        val providerFuture = ProcessCameraProvider.getInstance(context)
        val executor = ContextCompat.getMainExecutor(context)

        providerFuture.addListener(
            {
                runCatching {
                    val cameraProvider = providerFuture.get()
                    val preview = Preview.Builder().build().also {
                        it.surfaceProvider = previewView.surfaceProvider
                    }
                    cameraProvider.unbindAll()

                    val camera = if (opticalSnapEnabled) {
                        val analysis = ImageAnalysis.Builder()
                            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                            .build()
                            .also {
                                it.setAnalyzer(analysisExecutor, OpticalCvSnapAnalyzer(onOpticalSnapHint))
                            }
                        cameraProvider.bindToLifecycle(
                            lifecycleOwner,
                            CameraSelector.DEFAULT_BACK_CAMERA,
                            preview,
                            analysis,
                        )
                    } else {
                        onOpticalSnapHint(null)
                        cameraProvider.bindToLifecycle(
                            lifecycleOwner,
                            CameraSelector.DEFAULT_BACK_CAMERA,
                            preview,
                        )
                    }

                    boundCamera = camera

                    // Extract real back-camera sensor FOV intrinsics (portrait orientation)
                    val cam2Info = Camera2CameraInfo.from(camera.cameraInfo)
                    val focalLengths = cam2Info.getCameraCharacteristic(
                        CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS,
                    )
                    val sensorSize = cam2Info.getCameraCharacteristic(
                        CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE,
                    )
                    if (focalLengths != null && focalLengths.isNotEmpty() && sensorSize != null) {
                        val f = focalLengths[0].toDouble()
                        val hFov = GeoMath.toDegrees(2.0 * atan(sensorSize.height / (2.0 * f)))
                        val vFov = GeoMath.toDegrees(2.0 * atan(sensorSize.width / (2.0 * f)))
                        baseHFovDeg = hFov.coerceIn(25.0, 95.0)
                        baseVFovDeg = vFov.coerceIn(35.0, 115.0)
                        onFovChanged(baseHFovDeg, baseVFovDeg)
                    }
                }
            },
            executor,
        )

        onDispose {
            runCatching { providerFuture.get().unbindAll() }
            onOpticalSnapHint(null)
        }
    }

    DisposableEffect(Unit) {
        onRegisterSnapshotProvider { previewView.bitmap }
        onDispose {
            onRegisterSnapshotProvider(null)
            analysisExecutor.shutdown()
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .pointerInput(boundCamera) {
                detectTransformGestures { _, _, zoom, _ ->
                    val cam = boundCamera ?: return@detectTransformGestures
                    val zoomState = cam.cameraInfo.zoomState.value ?: return@detectTransformGestures
                    val nextZoom = (zoomRatio * zoom).coerceIn(
                        zoomState.minZoomRatio,
                        zoomState.maxZoomRatio.coerceAtMost(6.0f),
                    )
                    zoomRatio = nextZoom
                    cam.cameraControl.setZoomRatio(nextZoom)

                    val effH = GeoMath.toDegrees(
                        2.0 * atan(tan(GeoMath.toRadians(baseHFovDeg * 0.5)) / nextZoom),
                    )
                    val effV = GeoMath.toDegrees(
                        2.0 * atan(tan(GeoMath.toRadians(baseVFovDeg * 0.5)) / nextZoom),
                    )
                    onFovChanged(effH, effV)
                }
            },
    ) {
        AndroidView(
            factory = { previewView },
            modifier = Modifier.fillMaxSize(),
        )

        // Adaptive HUD contrast scrim (or crimson astronomy filter in Night Vision mode)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    if (nightVision) Color(0x552B0006) else Color.Black.copy(alpha = 0.14f),
                ),
        )

        if (zoomRatio > 1.05f) {
            Text(
                text = "${"%.1f".format(zoomRatio)}× ZOOM",
                style = TelemetryMonoStyle.copy(
                    fontSize = 11.sp,
                    color = if (nightVision) SkyPalette.NightVisionRed else SkyPalette.CyanAccent,
                ),
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 16.dp, bottom = 152.dp)
                    .background(
                        if (nightVision) SkyPalette.NightVisionSurface else SkyPalette.GlassSurface,
                        RoundedCornerShape(10.dp),
                    )
                    .padding(horizontal = 10.dp, vertical = 5.dp),
            )
        }
    }
}
