package com.lookup.app.core.math

import com.lookup.app.core.model.DeviceOrientation
import com.lookup.app.core.model.ProjectedSkyTarget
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
}
