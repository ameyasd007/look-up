package com.lookup.app.feature.sky

import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import kotlin.math.abs

/**
 * Result of lightweight on-device sky-contrast detection around the camera center reticle.
 *
 * @property normDx Horizontal offset from screen center in [-0.15, +0.15] (positive = right).
 * @property normDy Vertical offset from screen center in [-0.15, +0.15] (positive = down).
 * @property contrastScore Signal-to-background luminance contrast ratio (0..1).
 */
data class OpticalSnapHint(
    val normDx: Float,
    val normDy: Float,
    val contrastScore: Float,
    val timestampMs: Long,
)

/**
 * Lightweight CameraX ImageAnalysis analyzer (~6 Hz, Y-plane only, zero allocations per pixel)
 * that finds a strong bright point (night satellite/landing light) or dark silhouette (daytime jet)
 * within the central sky reticle region to visually assist AR lock-on against compass drift.
 */
class OpticalCvSnapAnalyzer(
    private val onHint: (OpticalSnapHint?) -> Unit,
) : ImageAnalysis.Analyzer {

    private var lastAnalyzedMs = 0L

    override fun analyze(image: ImageProxy) {
        val nowMs = System.currentTimeMillis()
        if (nowMs - lastAnalyzedMs < 160L) {
            image.close()
            return
        }
        lastAnalyzedMs = nowMs

        try {
            val yPlane = image.planes.firstOrNull() ?: return
            val buffer = yPlane.buffer
            val rowStride = yPlane.rowStride
            val pixelStride = yPlane.pixelStride
            val w = image.width
            val h = image.height
            if (w < 64 || h < 64) return

            // Central 30% ROI sampled on a 4px stride for ultra-low CPU overhead
            val xStart = (w * 0.35f).toInt()
            val xEnd = (w * 0.65f).toInt()
            val yStart = (h * 0.35f).toInt()
            val yEnd = (h * 0.65f).toInt()
            val stride = 4

            var sumLuma = 0L
            var count = 0
            var y = yStart
            while (y < yEnd) {
                var x = xStart
                val rowBase = y * rowStride
                while (x < xEnd) {
                    val luma = buffer.get(rowBase + x * pixelStride).toInt() and 0xFF
                    sumLuma += luma
                    count++
                    x += stride
                }
                y += stride
            }
            if (count == 0) {
                onHint(null)
                return
            }
            val meanLuma = sumLuma.toFloat() / count

            // Find strongest isolated luminance outlier (bright dot at night OR dark aircraft against bright sky)
            var bestScore = 0f
            var bestX = w / 2
            var bestY = h / 2

            y = yStart + stride
            while (y < yEnd - stride) {
                var x = xStart + stride
                val rowBase = y * rowStride
                while (x < xEnd - stride) {
                    val luma = (buffer.get(rowBase + x * pixelStride).toInt() and 0xFF).toFloat()
                    val diff = abs(luma - meanLuma)
                    if (diff > bestScore) {
                        bestScore = diff
                        bestX = x
                        bestY = y
                    }
                    x += stride
                }
                y += stride
            }

            // Require clear visual separation from sky background (>= 46 / 255 luma delta)
            if (bestScore >= 46f) {
                // Account for portrait sensor rotation (90 deg on most back cameras)
                val rot = image.imageInfo.rotationDegrees
                val rawNx = (bestX.toFloat() / w) - 0.5f
                val rawNy = (bestY.toFloat() / h) - 0.5f
                val (screenDx, screenDy) = when (rot) {
                    90 -> -rawNy to rawNx
                    270 -> rawNy to -rawNx
                    180 -> -rawNx to -rawNy
                    else -> rawNx to rawNy
                }
                onHint(
                    OpticalSnapHint(
                        normDx = screenDx.coerceIn(-0.15f, 0.15f),
                        normDy = screenDy.coerceIn(-0.15f, 0.15f),
                        contrastScore = (bestScore / 255f).coerceIn(0f, 1f),
                        timestampMs = nowMs,
                    ),
                )
            } else {
                onHint(null)
            }
        } finally {
            image.close()
        }
    }
}
