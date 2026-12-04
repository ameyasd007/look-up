package com.lookup.app.feature.sky

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.sp
import com.lookup.app.core.math.CameraProjection
import com.lookup.app.core.model.DeviceOrientation
import com.lookup.app.core.model.LabelLod
import com.lookup.app.core.model.ProjectedSkyTarget
import com.lookup.app.core.model.SkyCategory
import com.lookup.app.core.model.SkyObject
import com.lookup.app.core.ui.theme.SkyPalette
import kotlin.math.cos
import kotlin.math.sin

/**
 * Full-screen Virtual Sky Dome background (horizon, elevation grid rings, cardinal labels,
 * zenith glow, and subtle stars). Used in VIRTUAL_DOME mode.
 */
@Composable
fun VirtualSkyDomeBackground(
    orientation: DeviceOrientation,
    isLowLight: Boolean,
    nightVision: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val textMeasurer = rememberTextMeasurer()

    Canvas(modifier = modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        val hFov = 72.0
        val vFov = 96.0

        // Deep Adaptive Sky Glass gradient shifting gently with pitch (or crimson in Night Vision)
        val pitchFrac = ((orientation.pitchDeg + 30.0) / 120.0).toFloat().coerceIn(0f, 1f)
        val topColor = when {
            nightVision -> Color(0xFF0A0103)
            isLowLight -> Color(0xFF04070E)
            else -> Color(0xFF071122)
        }
        val midColor = when {
            nightVision -> Color(0xFF1A0408)
            isLowLight -> Color(0xFF0A101E)
            else -> Color(0xFF0E213C)
        }
        val lowColor = if (nightVision) Color(0xFF0F0204) else Color(0xFF080D14)
        drawRect(
            brush = Brush.verticalGradient(
                0f to topColor,
                (0.45f + pitchFrac * 0.3f).coerceIn(0.2f, 0.85f) to midColor,
                1f to lowColor,
            ),
        )

        // Subtle deterministic background starfield for depth above horizon
        for (i in 0 until 45) {
            val starAz = ((i * 53.7) % 360.0)
            val starEl = 6.0 + ((i * 29.3) % 78.0)
            val p = CameraProjection.projectToScreen(starAz, starEl, orientation, hFov, vFov, w, h)
            if (p.isInFront && p.isOnScreen) {
                val alpha = if (isLowLight || nightVision) 0.42f else 0.18f
                val starColor = if (nightVision) SkyPalette.NightVisionRed else Color.White
                drawCircle(
                    color = starColor.copy(alpha = alpha * (0.4f + (i % 3) * 0.3f)),
                    radius = 1.1f + (i % 2) * 0.7f,
                    center = Offset(p.x, p.y),
                )
            }
        }

        // Elevation grid rings (15, 30, 45, 60, 75 deg)
        val baseAccent = if (nightVision) SkyPalette.NightVisionRed else SkyPalette.CyanAccent
        val gridColor = baseAccent.copy(alpha = if (isLowLight) 0.11f else 0.16f)
        for (elDeg in listOf(15.0, 30.0, 45.0, 60.0, 75.0)) {
            drawSkyCircle(elDeg, orientation, hFov, vFov, w, h, gridColor, strokeWidth = 1.2f, dashed = true)
        }

        // Horizon ring (0 deg) — prominent luminous reference line
        drawSkyCircle(
            elevationDeg = 0.0,
            orientation = orientation,
            hFov = hFov,
            vFov = vFov,
            w = w,
            h = h,
            color = baseAccent.copy(alpha = 0.45f),
            strokeWidth = 2.4f,
            dashed = false,
        )

        // Azimuth meridian lines every 45 deg
        for (azDeg in 0 until 360 step 45) {
            drawAzimuthMeridian(azDeg.toDouble(), orientation, hFov, vFov, w, h, gridColor)
        }

        // Cardinal & intercardinal horizon markers
        val cardinals = listOf(
            0.0 to "N", 45.0 to "NE", 90.0 to "E", 135.0 to "SE",
            180.0 to "S", 225.0 to "SW", 270.0 to "W", 315.0 to "NW",
        )
        for ((az, label) in cardinals) {
            val pt = CameraProjection.projectToScreen(az, 0.0, orientation, hFov, vFov, w, h)
            if (pt.isInFront && pt.isOnScreen) {
                val isPrimary = label.length == 1
                drawCardinalLabel(
                    textMeasurer = textMeasurer,
                    label = label,
                    x = pt.x,
                    y = pt.y,
                    isPrimary = isPrimary,
                    nightVision = nightVision,
                )
            }
        }
    }
}

/**
 * Shared HUD Canvas rendered on top of BOTH Virtual Sky Dome and Live CameraX AR:
 * draws 3D trajectory trails, leader lines, category reticles, Optical CV Snap lock, and crosshair.
 */
@Composable
fun SkyHudVectorOverlay(
    targets: List<ProjectedSkyTarget>,
    lockedTargetId: String?,
    trackedTargetId: String?,
    orientation: DeviceOrientation,
    horizontalFovDeg: Double,
    verticalFovDeg: Double,
    showTrails: Boolean,
    isLowLight: Boolean,
    nightVision: Boolean = false,
    opticalSnapHint: OpticalSnapHint? = null,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height

        // 1. 3D Sky Trajectory Trails (past contrail/orbit arc + predicted future dashed arc)
        if (showTrails) {
            for (target in targets) {
                if (target.trail.size < 2) continue
                val baseColor = SkyPalette.colorFor(target.skyObject.category, isLowLight, nightVision)
                val isHighlighted = target.skyObject.id == lockedTargetId ||
                    target.skyObject.id == trackedTargetId ||
                    target.skyObject is SkyObject.RocketLaunch

                val pastPath = Path()
                val futurePath = Path()
                var pastStarted = false
                var futureStarted = false

                for (pt in target.trail) {
                    val screen = CameraProjection.projectToScreen(
                        targetAzimuthDeg = pt.azimuthDeg,
                        targetElevationDeg = pt.elevationDeg,
                        orientation = orientation,
                        horizontalFovDeg = horizontalFovDeg,
                        verticalFovDeg = verticalFovDeg,
                        viewportWidthPx = w,
                        viewportHeightPx = h,
                    )
                    if (!screen.isInFront) {
                        pastStarted = false
                        futureStarted = false
                        continue
                    }
                    if (!pt.isPredicted) {
                        if (!pastStarted) {
                            pastPath.moveTo(screen.x, screen.y)
                            pastStarted = true
                        } else {
                            pastPath.lineTo(screen.x, screen.y)
                        }
                    } else {
                        if (!futureStarted) {
                            futurePath.moveTo(screen.x, screen.y)
                            futureStarted = true
                        } else {
                            futurePath.lineTo(screen.x, screen.y)
                        }
                    }
                }

                val trailAlpha = if (isHighlighted) 0.82f else 0.38f
                val strokeW = if (isHighlighted) 3.4f else 2.0f

                drawPath(
                    path = pastPath,
                    color = baseColor.copy(alpha = trailAlpha * 0.7f),
                    style = Stroke(width = strokeW, cap = StrokeCap.Round),
                )
                drawPath(
                    path = futurePath,
                    color = baseColor.copy(alpha = trailAlpha),
                    style = Stroke(
                        width = strokeW,
                        cap = StrokeCap.Round,
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(14f, 10f), 0f),
                    ),
                )
            }
        }

        // 2. Leader lines & category reticles for all on-screen sky objects (LOD-aware)
        for (target in targets) {
            if (!target.isOnScreen) continue
            val color = SkyPalette.colorFor(target.skyObject.category, isLowLight, nightVision)
            val isLocked = target.skyObject.id == lockedTargetId
            val isTracked = target.skyObject.id == trackedTargetId
            val anchor = Offset(target.screenX, target.screenY)

            // Clustered targets render as subtle micro-dots under the "+N" cluster pill
            if (target.labelLod == LabelLod.CLUSTERED && !isLocked && !isTracked) {
                drawCircle(
                    color = color.copy(alpha = 0.22f),
                    radius = 7f,
                    center = anchor,
                )
                drawCircle(
                    color = color.copy(alpha = 0.65f),
                    radius = 3.2f,
                    center = anchor,
                )
                continue
            }

            // Draw crisp leader line ONLY for full-card labels when nudged away from true sky pixel
            if (target.labelLod == LabelLod.FULL_CARD) {
                val labelPos = Offset(target.declutteredX, target.declutteredY)
                val dx = labelPos.x - anchor.x
                val dy = labelPos.y - anchor.y
                if (dx * dx + dy * dy > 196f) {
                    drawLine(
                        color = color.copy(alpha = if (isLocked || isTracked) 0.78f else 0.48f),
                        start = anchor,
                        end = labelPos,
                        strokeWidth = if (isLocked || isTracked) 2.2f else 1.6f,
                    )
                }
            }

            val isDotOnly = target.labelLod == LabelLod.DOT_ONLY && !isLocked && !isTracked

            // Target reticle icon at exact sky coordinate
            val radius = when {
                isLocked || isTracked -> 15f
                isDotOnly -> 6.5f
                target.skyObject.category == SkyCategory.CELESTIAL -> 12f
                else -> 9.5f
            }

            // Soft outer halo
            drawCircle(
                color = color.copy(alpha = if (isLocked || isTracked) 0.28f else if (isDotOnly) 0.14f else 0.16f),
                radius = radius * 1.7f,
                center = anchor,
            )

            val reticleColor = if (isDotOnly) color.copy(alpha = 0.8f) else color
            when (target.skyObject.category) {
                SkyCategory.AIRCRAFT -> drawDiamondReticle(anchor, radius, reticleColor, isLocked || isTracked)
                SkyCategory.SATELLITE -> {
                    drawCircle(color = reticleColor, radius = radius, center = anchor, style = Stroke(width = 2.4f))
                    drawCircle(color = reticleColor, radius = 3.5f, center = anchor)
                }
                SkyCategory.ROCKET_LAUNCH -> {
                    drawCircle(color = reticleColor, radius = radius, center = anchor, style = Stroke(width = 2.8f))
                    drawCircle(color = Color.White, radius = 4.2f, center = anchor)
                }
                SkyCategory.DRONE -> drawSquareBracketReticle(anchor, radius, reticleColor)
                SkyCategory.CELESTIAL -> {
                    drawCircle(color = reticleColor, radius = radius * 0.72f, center = anchor)
                    drawCircle(
                        color = reticleColor.copy(alpha = 0.65f),
                        radius = radius * 1.25f,
                        center = anchor,
                        style = Stroke(width = 1.6f),
                    )
                }
            }
        }

        // 3. Optical CV Snap visual lock bracket (AR mode)
        if (opticalSnapHint != null) {
            val snapX = w * (0.5f + opticalSnapHint.normDx)
            val snapY = h * (0.5f + opticalSnapHint.normDy)
            val snapColor = if (nightVision) SkyPalette.NightVisionAmber else SkyPalette.DroneEmerald
            drawSquareBracketReticle(Offset(snapX, snapY), 22f, snapColor.copy(alpha = 0.85f))
        }

        // 4. Center Avionics Aim Crosshair Reticle + Subtle Roll/Bank Arc
        val center = Offset(w * 0.5f, h * 0.5f)
        val hasLock = lockedTargetId != null
        val activeAccent = if (nightVision) SkyPalette.NightVisionRed else SkyPalette.CyanAccent
        val reticleColor = if (hasLock) activeAccent else Color.White.copy(alpha = 0.65f)
        val ringRadius = if (hasLock) 44f else 36f

        // Subtle horizon-stabilized roll bank indicator ticks flanking the center sight
        val rollRad = Math.toRadians(-orientation.rollDeg)
        val cosRoll = cos(rollRad).toFloat()
        val sinRoll = sin(rollRad).toFloat()
        val wingInner = ringRadius + 24f
        val wingOuter = ringRadius + 52f
        val wingColor = activeAccent.copy(alpha = if (hasLock) 0.45f else 0.24f)
        drawLine(
            color = wingColor,
            start = Offset(center.x - cosRoll * wingInner, center.y - sinRoll * wingInner),
            end = Offset(center.x - cosRoll * wingOuter, center.y - sinRoll * wingOuter),
            strokeWidth = 1.8f,
            cap = StrokeCap.Round,
        )
        drawLine(
            color = wingColor,
            start = Offset(center.x + cosRoll * wingInner, center.y + sinRoll * wingInner),
            end = Offset(center.x + cosRoll * wingOuter, center.y + sinRoll * wingOuter),
            strokeWidth = 1.8f,
            cap = StrokeCap.Round,
        )
        // Pitch ladder micro-ticks above and below center sight
        val perpX = -sinRoll
        val perpY = cosRoll
        for (step in listOf(-28f, 28f)) {
            val ladderCenter = Offset(center.x + perpX * step, center.y + perpY * step)
            drawLine(
                color = wingColor.copy(alpha = 0.22f),
                start = Offset(ladderCenter.x - cosRoll * 16f, ladderCenter.y - sinRoll * 16f),
                end = Offset(ladderCenter.x + cosRoll * 16f, ladderCenter.y + sinRoll * 16f),
                strokeWidth = 1.3f,
                cap = StrokeCap.Round,
            )
        }

        drawCircle(
            color = reticleColor.copy(alpha = if (hasLock) 0.55f else 0.28f),
            radius = ringRadius,
            center = center,
            style = Stroke(
                width = if (hasLock) 2.5f else 1.5f,
                pathEffect = if (hasLock) null else PathEffect.dashPathEffect(floatArrayOf(10f, 8f)),
            ),
        )

        // Four precision crosshair ticks
        val innerGap = 11f
        val outerTick = ringRadius + 10f
        for (angleDeg in listOf(0.0, 90.0, 180.0, 270.0)) {
            val rad = Math.toRadians(angleDeg)
            val cosA = cos(rad).toFloat()
            val sinA = sin(rad).toFloat()
            drawLine(
                color = reticleColor,
                start = Offset(center.x + cosA * innerGap, center.y + sinA * innerGap),
                end = Offset(center.x + cosA * outerTick, center.y + sinA * outerTick),
                strokeWidth = 2f,
                cap = StrokeCap.Round,
            )
        }
        drawCircle(color = reticleColor, radius = 2.6f, center = center)
    }
}

private fun DrawScope.drawSkyCircle(
    elevationDeg: Double,
    orientation: DeviceOrientation,
    hFov: Double,
    vFov: Double,
    w: Float,
    h: Float,
    color: Color,
    strokeWidth: Float,
    dashed: Boolean,
) {
    val path = Path()
    var started = false
    for (az in 0..360 step 5) {
        val p = CameraProjection.projectToScreen(az.toDouble(), elevationDeg, orientation, hFov, vFov, w, h)
        if (p.isInFront && p.x in (-w * 0.5f)..(w * 1.5f) && p.y in (-h * 0.5f)..(h * 1.5f)) {
            if (!started) {
                path.moveTo(p.x, p.y)
                started = true
            } else {
                path.lineTo(p.x, p.y)
            }
        } else {
            started = false
        }
    }
    drawPath(
        path = path,
        color = color,
        style = Stroke(
            width = strokeWidth,
            pathEffect = if (dashed) PathEffect.dashPathEffect(floatArrayOf(8f, 12f)) else null,
        ),
    )
}

private fun DrawScope.drawAzimuthMeridian(
    azDeg: Double,
    orientation: DeviceOrientation,
    hFov: Double,
    vFov: Double,
    w: Float,
    h: Float,
    color: Color,
) {
    val path = Path()
    var started = false
    for (el in 0..85 step 5) {
        val p = CameraProjection.projectToScreen(azDeg, el.toDouble(), orientation, hFov, vFov, w, h)
        if (p.isInFront && p.x in (-w * 0.5f)..(w * 1.5f) && p.y in (-h * 0.5f)..(h * 1.5f)) {
            if (!started) {
                path.moveTo(p.x, p.y)
                started = true
            } else {
                path.lineTo(p.x, p.y)
            }
        } else {
            started = false
        }
    }
    drawPath(path = path, color = color, style = Stroke(width = 1.1f))
}

private fun DrawScope.drawCardinalLabel(
    textMeasurer: TextMeasurer,
    label: String,
    x: Float,
    y: Float,
    isPrimary: Boolean,
    nightVision: Boolean = false,
) {
    val primaryColor = if (nightVision) SkyPalette.NightVisionRed else SkyPalette.CyanAccent
    val style = TextStyle(
        color = if (isPrimary) primaryColor else SkyPalette.TextSecondary,
        fontSize = if (isPrimary) 13.sp else 10.sp,
        fontWeight = if (isPrimary) FontWeight.Bold else FontWeight.Medium,
        fontFamily = FontFamily.Monospace,
    )
    val measured = textMeasurer.measure(label, style)
    drawText(
        textLayoutResult = measured,
        topLeft = Offset(x - measured.size.width * 0.5f, y + 6f),
    )
}

private fun DrawScope.drawDiamondReticle(
    center: Offset,
    radius: Float,
    color: Color,
    filledCenter: Boolean,
) {
    val path = Path().apply {
        moveTo(center.x, center.y - radius)
        lineTo(center.x + radius, center.y)
        lineTo(center.x, center.y + radius)
        lineTo(center.x - radius, center.y)
        close()
    }
    drawPath(path = path, color = color, style = Stroke(width = 2.4f))
    if (filledCenter) {
        drawCircle(color = color, radius = 3.5f, center = center)
    }
}

private fun DrawScope.drawSquareBracketReticle(
    center: Offset,
    radius: Float,
    color: Color,
) {
    val r = radius
    val b = radius * 0.45f
    // Four corner brackets
    drawLine(color, Offset(center.x - r, center.y - r), Offset(center.x - r + b, center.y - r), 2.4f)
    drawLine(color, Offset(center.x - r, center.y - r), Offset(center.x - r, center.y - r + b), 2.4f)
    drawLine(color, Offset(center.x + r, center.y - r), Offset(center.x + r - b, center.y - r), 2.4f)
    drawLine(color, Offset(center.x + r, center.y - r), Offset(center.x + r, center.y - r + b), 2.4f)
    drawLine(color, Offset(center.x - r, center.y + r), Offset(center.x - r + b, center.y + r), 2.4f)
    drawLine(color, Offset(center.x - r, center.y + r), Offset(center.x - r, center.y + r - b), 2.4f)
    drawLine(color, Offset(center.x + r, center.y + r), Offset(center.x + r - b, center.y + r), 2.4f)
    drawLine(color, Offset(center.x + r, center.y + r), Offset(center.x + r, center.y + r - b), 2.4f)
    drawCircle(color = color, radius = 3f, center = center)
}
