package com.lookup.app.feature.sky

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Navigation
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lookup.app.core.model.ProjectedSkyTarget
import com.lookup.app.core.model.SkyObject
import com.lookup.app.core.ui.theme.SkyPalette
import com.lookup.app.core.ui.theme.TelemetryMonoStyle
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Renders directional perimeter edge pills guiding the user to turn/tilt toward important
 * off-screen targets (tracked target, ISS, active rocket launches, or nearest aircraft).
 */
@Composable
fun EdgeArrowsOverlay(
    targets: List<ProjectedSkyTarget>,
    trackedTargetId: String?,
    viewportWidthPx: Float,
    viewportHeightPx: Float,
    isLowLight: Boolean,
    nightVision: Boolean = false,
    onSelectTarget: (ProjectedSkyTarget) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (viewportWidthPx <= 0f || viewportHeightPx <= 0f) return

    // Choose up to 3 high-priority off-screen targets (tracked target always first)
    val offScreenCandidates = targets
        .filter { !it.isOnScreen && it.horizontal.elevationDeg > -12.0 }
        .sortedWith(
            compareByDescending<ProjectedSkyTarget> { it.skyObject.id == trackedTargetId }
                .thenByDescending { it.skyObject is SkyObject.RocketLaunch }
                .thenByDescending {
                    it.skyObject is SkyObject.Satellite && it.skyObject.noradId in setOf(25544, 48274)
                }
                .thenBy { it.angularDistanceFromCenterDeg },
        )
        .take(3)

    if (offScreenCandidates.isEmpty()) return

    val cx = viewportWidthPx * 0.5f
    val cy = viewportHeightPx * 0.5f
    val padX = 110f
    val padTop = 250f
    val padBottom = 320f

    Box(modifier = modifier.fillMaxSize()) {
        for (target in offScreenCandidates) {
            val dx = target.screenX - cx
            val dy = target.screenY - cy
            val angleRad = atan2(dy.toDouble(), dx.toDouble())
            val cosA = cos(angleRad).toFloat()
            val sinA = sin(angleRad).toFloat()

            // Intersect ray from screen center with padded safe inset rectangle
            val maxRx = (cx - padX).coerceAtLeast(40f)
            val maxRyTop = (cy - padTop).coerceAtLeast(40f)
            val maxRyBottom = (cy - padBottom).coerceAtLeast(40f)
            val ry = if (sinA < 0f) maxRyTop else maxRyBottom

            val scaleX = if (kotlin.math.abs(cosA) > 1e-4f) maxRx / kotlin.math.abs(cosA) else Float.MAX_VALUE
            val scaleY = if (kotlin.math.abs(sinA) > 1e-4f) ry / kotlin.math.abs(sinA) else Float.MAX_VALUE
            val scale = minOf(scaleX, scaleY)

            val edgeX = (cx + cosA * scale).coerceIn(padX, viewportWidthPx - padX)
            val edgeY = (cy + sinA * scale).coerceIn(padTop, viewportHeightPx - padBottom)

            val arrowDeg = (Math.toDegrees(angleRad) + 90.0).toFloat()
            val color = SkyPalette.colorFor(target.skyObject.category, isLowLight, nightVision)
            val isTracked = target.skyObject.id == trackedTargetId

            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .offset { IntOffset((edgeX - 105f).roundToInt(), (edgeY - 34f).roundToInt()) }
                    .clip(RoundedCornerShape(18.dp))
                    .background(
                        when {
                            nightVision -> SkyPalette.NightVisionSurface
                            isLowLight -> SkyPalette.NightGlassSurface
                            else -> SkyPalette.GlassSurface
                        },
                    )
                    .border(
                        width = if (isTracked) 1.5.dp else 1.dp,
                        color = color.copy(alpha = if (isTracked) 0.95f else 0.55f),
                        shape = RoundedCornerShape(18.dp),
                    )
                    .clickable { onSelectTarget(target) }
                    .padding(horizontal = 9.dp, vertical = 5.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Navigation,
                    contentDescription = "Direction",
                    tint = color,
                    modifier = Modifier
                        .size(14.dp)
                        .rotate(arrowDeg),
                )
                Spacer(modifier = Modifier.width(5.dp))
                Text(
                    text = "${target.skyObject.displayName.take(12)} ${target.angularDistanceFromCenterDeg.roundToInt()}°",
                    style = TelemetryMonoStyle.copy(
                        fontSize = 10.sp,
                        color = SkyPalette.TextPrimary,
                    ),
                )
            }
        }
    }
}
