package com.lookup.app.core.math

import com.lookup.app.core.model.GeoPoint
import com.lookup.app.core.model.SkyObject
import com.lookup.app.core.model.TrajectoryPoint

/**
 * 60 FPS kinematic dead-reckoning & 3D sky trajectory builder for aircraft, drones, and rockets.
 */
object DeadReckoning {

    private const val MAX_EXTRAPOLATION_SEC = 45.0

    fun extrapolateAircraft(aircraft: SkyObject.Aircraft, nowMs: Long): SkyObject.Aircraft {
        if (aircraft.onGround || aircraft.groundSpeedMps < 0.5) return aircraft
        val dtSec = ((nowMs - aircraft.timestampMs) / 1000.0).coerceIn(0.0, MAX_EXTRAPOLATION_SEC)
        if (dtSec < 0.05) return aircraft

        val distance = aircraft.groundSpeedMps * dtSec
        val newAlt = (aircraft.position.altitudeMeters + aircraft.verticalRateMps * dtSec).coerceAtLeast(0.0)
        val nextPos = GeoMath.destinationPoint(
            start = aircraft.position,
            bearingDeg = aircraft.headingDeg,
            distanceMeters = distance,
            altitudeMeters = newAlt,
        )
        return aircraft.copy(position = nextPos)
    }

    fun extrapolateDrone(drone: SkyObject.Drone, nowMs: Long): SkyObject.Drone {
        if (drone.groundSpeedMps < 0.2) return drone
        val dtSec = ((nowMs - drone.timestampMs) / 1000.0).coerceIn(0.0, 15.0)
        if (dtSec < 0.05) return drone

        val nextPos = GeoMath.destinationPoint(
            start = drone.position,
            bearingDeg = drone.headingDeg,
            distanceMeters = drone.groundSpeedMps * dtSec,
            altitudeMeters = (drone.position.altitudeMeters + drone.verticalRateMps * dtSec).coerceAtLeast(0.0),
        )
        return drone.copy(position = nextPos)
    }

    /**
     * Generates a smooth 3D sky trail (past contrail arc + predicted forward flight path)
     * in observer horizontal coordinates.
     */
    fun buildAircraftTrail(
        observer: GeoPoint,
        aircraft: SkyObject.Aircraft,
        pastSeconds: Int = 50,
        futureSeconds: Int = 60,
        stepSeconds: Int = 10,
    ): List<TrajectoryPoint> {
        if (aircraft.onGround || aircraft.groundSpeedMps < 5.0) return emptyList()
        val points = mutableListOf<TrajectoryPoint>()

        if (aircraft.trailGeo.size >= 2) {
            aircraft.trailGeo.forEach { geo ->
                val h = GeoMath.toHorizontal(observer, geo)
                points.add(TrajectoryPoint(h.azimuthDeg, h.elevationDeg, isPredicted = false))
            }
        } else {
            val reverseBearing = GeoMath.normalizeAngle360(aircraft.headingDeg + 180.0)
            var t = pastSeconds
            while (t > 0) {
                val geo = GeoMath.destinationPoint(
                    start = aircraft.position,
                    bearingDeg = reverseBearing,
                    distanceMeters = aircraft.groundSpeedMps * t,
                    altitudeMeters = (aircraft.position.altitudeMeters - aircraft.verticalRateMps * t).coerceAtLeast(0.0),
                )
                val h = GeoMath.toHorizontal(observer, geo)
                points.add(TrajectoryPoint(h.azimuthDeg, h.elevationDeg, isPredicted = false))
                t -= stepSeconds
            }
        }

        // Current position anchor
        val nowH = GeoMath.toHorizontal(observer, aircraft.position)
        points.add(TrajectoryPoint(nowH.azimuthDeg, nowH.elevationDeg, isPredicted = false))

        // Forward predicted arc
        var t = stepSeconds
        while (t <= futureSeconds) {
            val geo = GeoMath.destinationPoint(
                start = aircraft.position,
                bearingDeg = aircraft.headingDeg,
                distanceMeters = aircraft.groundSpeedMps * t,
                altitudeMeters = (aircraft.position.altitudeMeters + aircraft.verticalRateMps * t).coerceAtLeast(0.0),
            )
            val h = GeoMath.toHorizontal(observer, geo)
            points.add(TrajectoryPoint(h.azimuthDeg, h.elevationDeg, isPredicted = true))
            t += stepSeconds
        }
        return points
    }

    /**
     * Builds an ascending trajectory plume arc for a rocket launch pad along its launch azimuth.
     */
    fun buildRocketLaunchArc(
        observer: GeoPoint,
        launch: SkyObject.RocketLaunch,
    ): List<TrajectoryPoint> {
        val az = launch.launchAzimuthDeg ?: 90.0
        val points = mutableListOf<TrajectoryPoint>()
        // Sample ascending trajectory from pad up to ~180 km downrange / 140 km altitude
        val stages = listOf(
            0.0 to 0.0,
            4_000.0 to 12_000.0,
            18_000.0 to 38_000.0,
            50_000.0 to 72_000.0,
            100_000.0 to 105_000.0,
            175_000.0 to 145_000.0,
        )
        for ((downrangeM, altM) in stages) {
            val geo = GeoMath.destinationPoint(
                start = launch.position,
                bearingDeg = az,
                distanceMeters = downrangeM,
                altitudeMeters = launch.position.altitudeMeters + altM,
            )
            val h = GeoMath.toHorizontal(observer, geo)
            points.add(TrajectoryPoint(h.azimuthDeg, h.elevationDeg, isPredicted = true))
        }
        return points
    }
}
