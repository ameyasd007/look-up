package com.lookup.app.core.math

import com.lookup.app.core.model.AircraftKind
import com.lookup.app.core.model.DeviceOrientation
import com.lookup.app.core.model.LabelLod
import com.lookup.app.core.model.ProjectedSkyTarget
import com.lookup.app.core.model.SkyCluster
import com.lookup.app.core.model.SkyObject
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.tan

data class ProjectedPoint(
    val x: Float,
    val y: Float,
    val isInFront: Boolean,
    val isOnScreen: Boolean,
)

data class HudLayoutResult(
    val targets: List<ProjectedSkyTarget>,
    val clusters: List<SkyCluster>,
)

private data class BoxRect(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
) {
    fun overlaps(other: BoxRect): Boolean =
        left < other.right && right > other.left && top < other.bottom && bottom > other.top
}

/**
 * 3D tangent-plane pinhole projection engine for both Live CameraX AR (true Camera2 FOV)
 * and Virtual Sky Dome mode, plus fast anti-overlap spring decluttering.
 */
object CameraProjection {

    /**
     * Converts spherical sky direction (azimuth, elevation) into a unit vector in ENU space
     * where X = East, Y = North, Z = Up.
     */
    fun skyDirectionToEnu(azimuthDeg: Double, elevationDeg: Double): Vec3 {
        val az = GeoMath.toRadians(azimuthDeg)
        val el = GeoMath.toRadians(elevationDeg)
        val cosEl = cos(el)
        return Vec3(
            x = cosEl * sin(az), // East
            y = cosEl * cos(az), // North
            z = sin(el),         // Up
        )
    }

    /**
     * Projects a sky direction (az, el) onto screen pixel coordinates [0..width, 0..height]
     * using exact camera orientation (azimuth, pitch, roll) and horizontal/vertical FOV.
     */
    fun projectToScreen(
        targetAzimuthDeg: Double,
        targetElevationDeg: Double,
        orientation: DeviceOrientation,
        horizontalFovDeg: Double,
        verticalFovDeg: Double,
        viewportWidthPx: Float,
        viewportHeightPx: Float,
    ): ProjectedPoint {
        if (viewportWidthPx <= 0f || viewportHeightPx <= 0f) {
            return ProjectedPoint(0f, 0f, isInFront = false, isOnScreen = false)
        }

        val targetVec = skyDirectionToEnu(targetAzimuthDeg, targetElevationDeg)
        val forward = skyDirectionToEnu(orientation.azimuthDeg, orientation.pitchDeg)

        // Base camera Right and Up vectors before device roll (horizon-level frame)
        val azRad = GeoMath.toRadians(orientation.azimuthDeg)
        val pitchRad = GeoMath.toRadians(orientation.pitchDeg)
        val baseRight = Vec3(cos(azRad), -sin(azRad), 0.0)
        val baseUp = Vec3(
            -sin(pitchRad) * sin(azRad),
            -sin(pitchRad) * cos(azRad),
            cos(pitchRad),
        )

        // Apply device roll around camera forward axis
        val rollRad = GeoMath.toRadians(orientation.rollDeg)
        val cosR = cos(rollRad)
        val sinR = sin(rollRad)
        val camRight = (baseRight * cosR) + (baseUp * sinR)
        val camUp = (baseUp * cosR) - (baseRight * sinR)

        val zCam = targetVec.dot(forward)
        val xCam = targetVec.dot(camRight)
        val yCam = targetVec.dot(camUp)

        val halfW = viewportWidthPx * 0.5f
        val halfH = viewportHeightPx * 0.5f

        if (zCam <= 0.05) {
            // Behind the camera hemisphere — project onto an offscreen direction vector for edge arrows
            val angle = atan2(-yCam, xCam)
            val farX = (halfW + cos(angle) * viewportWidthPx * 2.0).toFloat()
            val farY = (halfH + sin(angle) * viewportHeightPx * 2.0).toFloat()
            return ProjectedPoint(farX, farY, isInFront = false, isOnScreen = false)
        }

        val tanHalfHFov = tan(GeoMath.toRadians(horizontalFovDeg * 0.5)).coerceAtLeast(0.05)
        val tanHalfVFov = tan(GeoMath.toRadians(verticalFovDeg * 0.5)).coerceAtLeast(0.05)

        val ndcX = (xCam / zCam) / tanHalfHFov
        val ndcY = (yCam / zCam) / tanHalfVFov

        val px = (halfW + ndcX * halfW).toFloat()
        val py = (halfH - ndcY * halfH).toFloat()

        val margin = 48f
        val onScreen = px in -margin..(viewportWidthPx + margin) && py in -margin..(viewportHeightPx + margin)
        return ProjectedPoint(px, py, isInFront = true, isOnScreen = onScreen)
    }

    /**
     * Iterative spring-repulsion decluttering so labels in dense skies (e.g. airport approaches)
     * spread cleanly without overlapping while leader lines connect back to true screenX/screenY.
     */
    fun declutterLabels(
        targets: List<ProjectedSkyTarget>,
        minSpacingX: Float = 155f,
        minSpacingY: Float = 66f,
        iterations: Int = 5,
    ): List<ProjectedSkyTarget> {
        val visible = targets.filter { it.isOnScreen }
        if (visible.size <= 1) return targets

        val xPos = FloatArray(targets.size) { targets[it].screenX }
        val yPos = FloatArray(targets.size) { targets[it].screenY }
        val visibleIndices = targets.indices.filter { targets[it].isOnScreen }

        repeat(iterations) {
            for (ii in visibleIndices.indices) {
                val i = visibleIndices[ii]
                for (jj in (ii + 1) until visibleIndices.size) {
                    val j = visibleIndices[jj]
                    val dx = xPos[j] - xPos[i]
                    val dy = yPos[j] - yPos[i]
                    val overlapX = minSpacingX - kotlin.math.abs(dx)
                    val overlapY = minSpacingY - kotlin.math.abs(dy)
                    if (overlapX > 0f && overlapY > 0f) {
                        val pushY = (overlapY * 0.52f).coerceAtMost(36f)
                        val dirY = if (dy >= 0f) 1f else -1f
                        yPos[i] -= dirY * pushY
                        yPos[j] += dirY * pushY

                        val pushX = (overlapX * 0.12f).coerceAtMost(14f)
                        val dirX = if (dx >= 0f) 1f else -1f
                        xPos[i] -= dirX * pushX
                        xPos[j] += dirX * pushX
                    }
                }
            }
        }

        return targets.mapIndexed { idx, target ->
            if (!target.isOnScreen) target
            else {
                // Clamp max drift from true anchor so leader lines stay tidy
                val maxDrift = 140f
                val dx = xPos[idx] - target.screenX
                val dy = yPos[idx] - target.screenY
                val dist = hypot(dx, dy)
                val clampedX = if (dist > maxDrift) target.screenX + dx / dist * maxDrift else xPos[idx]
                val clampedY = if (dist > maxDrift) target.screenY + dy / dist * maxDrift else yPos[idx]
                target.copy(declutteredX = clampedX, declutteredY = clampedY)
            }
        }
    }

    /**
     * Density-aware, priority-ranked HUD layout engine for dense skies (e.g. near airports):
     * 1. Ranks on-screen targets by relevance (tracked/locked -> close/high -> rare -> distant).
     * 2. Places up to [maxFullCards] non-overlapping full cards inside the safe viewport band,
     *    storing each placed card's center in (declutteredX, declutteredY).
     * 3. Demotes overflow or colliding lower-priority targets to [LabelLod.DOT_ONLY].
     * 4. Collapses tight spatial groups of 3+ dot-only targets into tappable [SkyCluster] badges.
     */
    fun layoutHudLabels(
        targets: List<ProjectedSkyTarget>,
        lockedTargetId: String? = null,
        trackedTargetId: String? = null,
        density: Float = 3f,
        viewportWidthPx: Float = 1080f,
        viewportHeightPx: Float = 2200f,
        maxFullCards: Int = 6,
    ): HudLayoutResult {
        if (targets.isEmpty()) return HudLayoutResult(emptyList(), emptyList())

        val d = density.coerceIn(1f, 5f)
        val cardW = 136f * d
        val cardH = 44f * d
        val padX = 10f * d
        val padY = 8f * d

        val minLeft = 10f * d
        val maxRight = (viewportWidthPx - 10f * d).coerceAtLeast(minLeft + cardW)
        val minTop = 136f * d
        val maxBottom = (viewportHeightPx - 168f * d).coerceAtLeast(minTop + cardH)

        val minCenterX = minLeft + cardW * 0.5f
        val maxCenterX = (maxRight - cardW * 0.5f).coerceAtLeast(minCenterX)
        val minCenterY = minTop + cardH * 0.5f
        val maxCenterY = (maxBottom - cardH * 0.5f).coerceAtLeast(minCenterY)

        // Candidate offsets (dx, dy) from true sky pixel to card center
        val slotOffsets = listOf(
            (cardW * 0.5f + 14f * d) to (-cardH * 0.35f),
            (-cardW * 0.5f - 14f * d) to (-cardH * 0.35f),
            0f to (-cardH * 0.9f - 12f * d),
            0f to (cardH * 0.9f + 12f * d),
            (cardW * 0.5f + 14f * d) to (cardH * 0.65f),
            (-cardW * 0.5f - 14f * d) to (cardH * 0.65f),
            0f to (-cardH * 1.9f - 18f * d),
            (cardW * 0.65f) to (-cardH * 1.9f - 18f * d),
            (-cardW * 0.65f) to (-cardH * 1.9f - 18f * d),
            0f to (cardH * 1.9f + 18f * d),
            0f to (-cardH * 2.9f - 24f * d),
            (cardW * 0.65f) to (-cardH * 2.9f - 24f * d),
            (-cardW * 0.65f) to (-cardH * 2.9f - 24f * d),
        )

        val result = targets.toMutableList()
        val onScreenIndices = targets.indices
            .filter { targets[it].isOnScreen }
            .sortedBy { idx -> priorityScore(targets[idx], lockedTargetId, trackedTargetId) }

        val placedRects = mutableListOf<BoxRect>()
        var fullCardCount = 0

        for (idx in onScreenIndices) {
            val t = result[idx]
            val isPinned = t.skyObject.id == lockedTargetId || t.skyObject.id == trackedTargetId
            if (!isPinned && fullCardCount >= maxFullCards) {
                result[idx] = t.copy(
                    declutteredX = t.screenX,
                    declutteredY = t.screenY,
                    labelLod = LabelLod.DOT_ONLY,
                )
                continue
            }

            var chosenCx: Float? = null
            var chosenCy: Float? = null
            var chosenRect: BoxRect? = null

            for ((ox, oy) in slotOffsets) {
                val cx = (t.screenX + ox).coerceIn(minCenterX, maxCenterX)
                val cy = (t.screenY + oy).coerceIn(minCenterY, maxCenterY)
                val rect = BoxRect(
                    left = cx - cardW * 0.5f - padX * 0.5f,
                    top = cy - cardH * 0.5f - padY * 0.5f,
                    right = cx + cardW * 0.5f + padX * 0.5f,
                    bottom = cy + cardH * 0.5f + padY * 0.5f,
                )
                if (placedRects.none { it.overlaps(rect) }) {
                    chosenCx = cx
                    chosenCy = cy
                    chosenRect = rect
                    break
                }
            }

            if (chosenCx != null && chosenCy != null && chosenRect != null) {
                placedRects += chosenRect
                fullCardCount++
                result[idx] = t.copy(
                    declutteredX = chosenCx,
                    declutteredY = chosenCy,
                    labelLod = LabelLod.FULL_CARD,
                )
            } else if (isPinned) {
                // Pinned target always gets a full card even in extreme density
                val cx = (t.screenX + slotOffsets[0].first).coerceIn(minCenterX, maxCenterX)
                val cy = (t.screenY + slotOffsets[0].second).coerceIn(minCenterY, maxCenterY)
                placedRects += BoxRect(
                    left = cx - cardW * 0.5f - padX * 0.5f,
                    top = cy - cardH * 0.5f - padY * 0.5f,
                    right = cx + cardW * 0.5f + padX * 0.5f,
                    bottom = cy + cardH * 0.5f + padY * 0.5f,
                )
                fullCardCount++
                result[idx] = t.copy(
                    declutteredX = cx,
                    declutteredY = cy,
                    labelLod = LabelLod.FULL_CARD,
                )
            } else {
                // Collides with higher-priority cards -> cleanly demote to dot
                result[idx] = t.copy(
                    declutteredX = t.screenX,
                    declutteredY = t.screenY,
                    labelLod = LabelLod.DOT_ONLY,
                )
            }
        }

        // Spatial clustering pass over DOT_ONLY targets (3+ targets within radius -> "+N" cluster pill)
        val dotIndices = onScreenIndices.filter { result[it].labelLod == LabelLod.DOT_ONLY }
        val consumed = BooleanArray(result.size)
        val clusterRadiusPx = 56f * d
        val pillW = 92f * d
        val pillH = 28f * d
        val clusters = mutableListOf<SkyCluster>()

        for (seedIdx in dotIndices) {
            if (consumed[seedIdx]) continue
            val seed = result[seedIdx]
            val group = mutableListOf(seedIdx)
            for (otherIdx in dotIndices) {
                if (otherIdx == seedIdx || consumed[otherIdx]) continue
                val other = result[otherIdx]
                if (hypot(other.screenX - seed.screenX, other.screenY - seed.screenY) <= clusterRadiusPx) {
                    group += otherIdx
                }
            }
            if (group.size >= 3) {
                var sumX = 0f
                var sumY = 0f
                for (gIdx in group) {
                    consumed[gIdx] = true
                    sumX += result[gIdx].screenX
                    sumY += result[gIdx].screenY
                    result[gIdx] = result[gIdx].copy(labelLod = LabelLod.CLUSTERED)
                }
                val baseCx = (sumX / group.size).coerceIn(minLeft + pillW * 0.5f, maxRight - pillW * 0.5f)
                val baseCy = (sumY / group.size).coerceIn(minTop + pillH * 0.5f, maxBottom - pillH * 0.5f)

                var pillCx = baseCx
                var pillCy = baseCy
                val nudgeCandidates = listOf(0f, -34f * d, 34f * d, -68f * d, 68f * d)
                for (ny in nudgeCandidates) {
                    val cy = (baseCy + ny).coerceIn(minTop + pillH * 0.5f, maxBottom - pillH * 0.5f)
                    val rect = BoxRect(
                        left = baseCx - pillW * 0.5f - padX * 0.5f,
                        top = cy - pillH * 0.5f - padY * 0.5f,
                        right = baseCx + pillW * 0.5f + padX * 0.5f,
                        bottom = cy + pillH * 0.5f + padY * 0.5f,
                    )
                    if (placedRects.none { it.overlaps(rect) }) {
                        pillCx = baseCx
                        pillCy = cy
                        placedRects += rect
                        break
                    }
                }

                val members = group
                    .map { result[it] }
                    .sortedBy { it.horizontal.slantRangeMeters }

                clusters += SkyCluster(
                    id = "cluster_${members.first().skyObject.id}",
                    centerX = pillCx,
                    centerY = pillCy,
                    targets = members,
                )
            }
        }

        return HudLayoutResult(targets = result, clusters = clusters)
    }

    private fun priorityScore(
        target: ProjectedSkyTarget,
        lockedTargetId: String?,
        trackedTargetId: String?,
    ): Double {
        val obj = target.skyObject
        if (obj.id == trackedTargetId) return -1_000_000.0
        if (obj.id == lockedTargetId) return -500_000.0
        if (obj is SkyObject.RocketLaunch) return -200_000.0
        if (obj is SkyObject.Satellite && obj.noradId in setOf(25544, 48274)) return -150_000.0
        if (target.angularDistanceFromCenterDeg <= 9.0) {
            return -50_000.0 + target.angularDistanceFromCenterDeg * 100.0
        }
        return when (obj) {
            is SkyObject.Drone -> -20_000.0 + target.horizontal.slantRangeMeters * 0.01
            is SkyObject.CelestialBody -> -10_000.0 + obj.apparentMagnitude * 100.0
            is SkyObject.Satellite -> -5_000.0 - target.horizontal.elevationDeg * 20.0
            is SkyObject.Aircraft -> {
                val distKm = target.horizontal.slantRangeMeters / 1000.0
                val kindBonus = when (obj.aircraftKind) {
                    AircraftKind.MILITARY, AircraftKind.HELICOPTER -> -8.0
                    AircraftKind.HEAVY -> -3.0
                    else -> 0.0
                }
                distKm - target.horizontal.elevationDeg * 0.35 + kindBonus
            }
            is SkyObject.RocketLaunch -> -200_000.0
        }
    }
}
