package com.lookup.app.feature.sky

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.sp
import com.lookup.app.core.math.GeoMath
import com.lookup.app.core.model.DeviceOrientation
import com.lookup.app.core.model.ProjectedSkyTarget
import com.lookup.app.core.model.SkyObject
import com.lookup.app.core.ui.theme.SkyPalette
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin

/**
 * 360-degree top-down Polar Sky Radar (PPI Avionics Scope):
 * - Center = Zenith (+90°), Outer Ring = Horizon (0°)
 * - Displays live rotating phone FOV cone, animated radar sweep, category blips,
 *   aircraft heading vectors, and tap-to-inspect any object on the scope.
 */
@Composable
fun SkyRadarScope(
    targets: List<ProjectedSkyTarget>,
    orientation: DeviceOrientation,
    trackedTargetId: String?,
    nightVision: Boolean,
    onSelectTarget: (ProjectedSkyTarget) -> Unit,
    modifier: Modifier = Modifier,
) {
    val textMeasurer = rememberTextMeasurer()
    val infinite = rememberInfiniteTransition(label = "radarSweep")
    val sweepAngle by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 4800, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "sweepAngle",
    )

    val primaryAccent = if (nightVision) SkyPalette.NightVisionRed else SkyPalette.CyanAccent

    Canvas(
        modifier = modifier
            .fillMaxSize()
            .pointerInput(targets) {
                detectTapGestures { tapOffset ->
                    val w = size.width.toFloat()
                    val h = size.height.toFloat()
                    val center = Offset(w * 0.5f, h * 0.5f)
                    val maxRadius = min(w, h) * 0.42f

                    var closest: ProjectedSkyTarget? = null
                    var bestDist = 56f
                    for (t in targets) {
                        if (t.horizontal.elevationDeg < -10.0) continue
                        val pos = polarPosition(t.horizontal.azimuthDeg, t.horizontal.elevationDeg, center, maxRadius)
                        val d = hypot(tapOffset.x - pos.x, tapOffset.y - pos.y)
                        if (d < bestDist) {
                            bestDist = d
                            closest = t
                        }
                    }
                    closest?.let(onSelectTarget)
                }
            },
    ) {
        val w = size.width
        val h = size.height
        val center = Offset(w * 0.5f, h * 0.5f)
        val maxRadius = min(w, h) * 0.42f

        // Deep background radial gradient
        drawRect(
            brush = Brush.radialGradient(
                colors = listOf(
                    if (nightVision) Color(0xFF1A0408) else Color(0xFF0C1C30),
                    if (nightVision) Color(0xFF090103) else Color(0xFF050A12),
                ),
                center = center,
                radius = maxRadius * 1.45f,
            ),
        )

        // Rotating live phone Field-of-View cone (~65 deg wide)
        val fovStartDeg = (orientation.azimuthDeg - 90.0 - 32.5).toFloat()
        drawArc(
            color = primaryAccent.copy(alpha = 0.14f),
            startAngle = fovStartDeg,
            sweepAngle = 65f,
            useCenter = true,
            topLeft = Offset(center.x - maxRadius, center.y - maxRadius),
            size = Size(maxRadius * 2f, maxRadius * 2f),
        )

        // Animated radar sweep wedge
        drawArc(
            brush = Brush.sweepGradient(
                0f to Color.Transparent,
                0.85f to Color.Transparent,
                1f to primaryAccent.copy(alpha = 0.22f),
                center = center,
            ),
            startAngle = sweepAngle - 90f,
            sweepAngle = 360f,
            useCenter = true,
            topLeft = Offset(center.x - maxRadius, center.y - maxRadius),
            size = Size(maxRadius * 2f, maxRadius * 2f),
        )

        // Concentric elevation rings: 60° (inner), 30° (mid), 0° Horizon (outer)
        val ringSpecs = listOf(
            (1f / 3f) to "60°",
            (2f / 3f) to "30°",
            1f to "0°",
        )
        for ((frac, label) in ringSpecs) {
            val r = maxRadius * frac
            val isHorizon = frac == 1f
            drawCircle(
                color = primaryAccent.copy(alpha = if (isHorizon) 0.55f else 0.22f),
                radius = r,
                center = center,
                style = Stroke(
                    width = if (isHorizon) 2.2f else 1.2f,
                    pathEffect = if (isHorizon) null else PathEffect.dashPathEffect(floatArrayOf(8f, 10f)),
                ),
            )
            val m = textMeasurer.measure(
                label,
                TextStyle(
                    color = primaryAccent.copy(alpha = 0.55f),
                    fontSize = 9.sp,
                    fontFamily = FontFamily.Monospace,
                ),
            )
            drawText(m, topLeft = Offset(center.x + 4f, center.y - r + 4f))
        }

        // Crosshair axes (N-S, E-W)
        drawLine(
            color = primaryAccent.copy(alpha = 0.16f),
            start = Offset(center.x, center.y - maxRadius),
            end = Offset(center.x, center.y + maxRadius),
            strokeWidth = 1.2f,
        )
        drawLine(
            color = primaryAccent.copy(alpha = 0.16f),
            start = Offset(center.x - maxRadius, center.y),
            end = Offset(center.x + maxRadius, center.y),
            strokeWidth = 1.2f,
        )

        // Cardinal compass labels around outer perimeter
        val cardinals = listOf(0.0 to "N", 90.0 to "E", 180.0 to "S", 270.0 to "W")
        for ((az, lbl) in cardinals) {
            val rad = GeoMath.toRadians(az)
            val lx = center.x + (sin(rad) * (maxRadius + 24f)).toFloat()
            val ly = center.y - (cos(rad) * (maxRadius + 24f)).toFloat()
            val m = textMeasurer.measure(
                lbl,
                TextStyle(
                    color = primaryAccent,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace,
                ),
            )
            drawText(m, topLeft = Offset(lx - m.size.width * 0.5f, ly - m.size.height * 0.5f))
        }

        // Observer center dot
        drawCircle(color = primaryAccent, radius = 4.5f, center = center)

        // Draw sky targets as luminous radar blips + heading vectors + compact labels
        for (target in targets) {
            if (target.horizontal.elevationDeg < -10.0) continue
            val pos = polarPosition(target.horizontal.azimuthDeg, target.horizontal.elevationDeg, center, maxRadius)
            val color = SkyPalette.colorFor(target.skyObject.category, nightVision = nightVision)
            val isTracked = target.skyObject.id == trackedTargetId

            // Aircraft heading vector tail
            val obj = target.skyObject
            if (obj is SkyObject.Aircraft && !obj.onGround) {
                val hRad = GeoMath.toRadians(obj.headingDeg)
                val end = Offset(
                    pos.x + (sin(hRad) * 20f).toFloat(),
                    pos.y - (cos(hRad) * 20f).toFloat(),
                )
                drawLine(
                    color = color.copy(alpha = 0.8f),
                    start = pos,
                    end = end,
                    strokeWidth = 2.2f,
                    cap = StrokeCap.Round,
                )
            }

            // Outer glow
            drawCircle(
                color = color.copy(alpha = if (isTracked) 0.35f else 0.18f),
                radius = if (isTracked) 16f else 10f,
                center = pos,
            )
            drawCircle(
                color = color,
                radius = if (isTracked) 6.5f else 4.8f,
                center = pos,
            )
            if (isTracked) {
                drawCircle(
                    color = color,
                    radius = 12f,
                    center = pos,
                    style = Stroke(width = 1.8f),
                )
            }

            val label = textMeasurer.measure(
                obj.displayName.take(10),
                TextStyle(
                    color = if (isTracked) color else SkyPalette.TextPrimary.copy(alpha = 0.88f),
                    fontSize = 9.sp,
                    fontWeight = if (isTracked) FontWeight.Bold else FontWeight.Medium,
                    fontFamily = FontFamily.Monospace,
                ),
            )
            drawText(label, topLeft = Offset(pos.x + 8f, pos.y - label.size.height * 0.5f))
        }
    }
}

private fun polarPosition(
    azimuthDeg: Double,
    elevationDeg: Double,
    center: Offset,
    maxRadius: Float,
): Offset {
    // 90° zenith -> r = 0; 0° horizon -> r = maxRadius; slightly below horizon clamped to 1.04
    val normR = ((90.0 - elevationDeg.coerceIn(-8.0, 90.0)) / 90.0).toFloat()
    val r = normR * maxRadius
    val rad = GeoMath.toRadians(azimuthDeg)
    return Offset(
        x = center.x + (sin(rad) * r).toFloat(),
        y = center.y - (cos(rad) * r).toFloat(),
    )
}
