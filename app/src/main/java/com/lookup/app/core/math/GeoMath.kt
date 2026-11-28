package com.lookup.app.core.math

import com.lookup.app.core.model.GeoPoint
import com.lookup.app.core.model.HorizontalCoordinate
import kotlin.math.PI
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

data class Vec3(val x: Double, val y: Double, val z: Double) {
    operator fun plus(other: Vec3) = Vec3(x + other.x, y + other.y, z + other.z)
    operator fun minus(other: Vec3) = Vec3(x - other.x, y - other.y, z - other.z)
    operator fun times(scalar: Double) = Vec3(x * scalar, y * scalar, z * scalar)
    fun dot(other: Vec3): Double = x * other.x + y * other.y + z * other.z
    fun norm(): Double = sqrt(x * x + y * y + z * z)
}

/**
 * High-precision WGS-84 geodetic & spherical sky coordinate geometry.
 */
object GeoMath {
    const val WGS84_A = 6378137.0 // Equatorial radius (m)
    const val WGS84_F = 1.0 / 298.257223563
    const val WGS84_B = WGS84_A * (1.0 - WGS84_F)
    const val WGS84_E2 = WGS84_F * (2.0 - WGS84_F)
    const val EARTH_MEAN_RADIUS_M = 6371008.8

    fun toRadians(deg: Double): Double = deg * PI / 180.0
    fun toDegrees(rad: Double): Double = rad * 180.0 / PI

    fun normalizeAngle360(deg: Double): Double {
        val m = deg % 360.0
        return if (m < 0.0) m + 360.0 else m
    }

    fun normalizeAngleSigned180(deg: Double): Double {
        var d = (deg + 180.0) % 360.0
        if (d < 0.0) d += 360.0
        return d - 180.0
    }

    /**
     * Converts WGS-84 geodetic coordinates to Earth-Centered Earth-Fixed (ECEF) meters.
     */
    fun geodeticToEcef(point: GeoPoint): Vec3 {
        val lat = toRadians(point.latitudeDeg)
        val lon = toRadians(point.longitudeDeg)
        val sinLat = sin(lat)
        val cosLat = cos(lat)
        val sinLon = sin(lon)
        val cosLon = cos(lon)

        val n = WGS84_A / sqrt(1.0 - WGS84_E2 * sinLat * sinLat)
        val x = (n + point.altitudeMeters) * cosLat * cosLon
        val y = (n + point.altitudeMeters) * cosLat * sinLon
        val z = (n * (1.0 - WGS84_E2) + point.altitudeMeters) * sinLat
        return Vec3(x, y, z)
    }

    /**
     * Converts ECEF meters back to WGS-84 geodetic coordinates using Bowring's method.
     */
    fun ecefToGeodetic(ecef: Vec3): GeoPoint {
        val p = hypot(ecef.x, ecef.y)
        val lon = atan2(ecef.y, ecef.x)
        if (p < 1e-6) {
            val lat = if (ecef.z >= 0.0) 90.0 else -90.0
            val alt = kotlin.math.abs(ecef.z) - WGS84_B
            return GeoPoint(lat, toDegrees(lon), alt)
        }
        val ep2 = (WGS84_A * WGS84_A - WGS84_B * WGS84_B) / (WGS84_B * WGS84_B)
        val theta = atan2(ecef.z * WGS84_A, p * WGS84_B)
        val sinT = sin(theta)
        val cosT = cos(theta)
        val lat = atan2(
            ecef.z + ep2 * WGS84_B * sinT * sinT * sinT,
            p - WGS84_E2 * WGS84_A * cosT * cosT * cosT,
        )
        val sinLat = sin(lat)
        val n = WGS84_A / sqrt(1.0 - WGS84_E2 * sinLat * sinLat)
        val alt = p / cos(lat) - n
        return GeoPoint(
            latitudeDeg = toDegrees(lat),
            longitudeDeg = toDegrees(lon),
            altitudeMeters = alt,
        )
    }

    /**
     * Computes exact local observer Azimuth, Elevation, and Slant Range to a 3D target,
     * naturally accounting for Earth curvature via WGS-84 ECEF -> ENU transformation.
     */
    fun toHorizontal(
        observer: GeoPoint,
        target: GeoPoint,
        applyAtmosphericRefraction: Boolean = false,
    ): HorizontalCoordinate {
        val obsEcef = geodeticToEcef(observer)
        val tgtEcef = geodeticToEcef(target)
        val d = tgtEcef - obsEcef

        val lat = toRadians(observer.latitudeDeg)
        val lon = toRadians(observer.longitudeDeg)
        val sinLat = sin(lat)
        val cosLat = cos(lat)
        val sinLon = sin(lon)
        val cosLon = cos(lon)

        val east = -sinLon * d.x + cosLon * d.y
        val north = -sinLat * cosLon * d.x - sinLat * sinLon * d.y + cosLat * d.z
        val up = cosLat * cosLon * d.x + cosLat * sinLon * d.y + sinLat * d.z

        val horizontalDist = hypot(east, north)
        val slantRange = d.norm()
        val azimuthDeg = normalizeAngle360(toDegrees(atan2(east, north)))
        var elevationDeg = toDegrees(atan2(up, horizontalDist))

        if (applyAtmosphericRefraction && elevationDeg > -1.0) {
            // Bennett's formula for standard atmospheric refraction (arcminutes -> degrees)
            val rArcMin = 1.02 / tan(toRadians(elevationDeg + 10.3 / (elevationDeg + 5.11)))
            elevationDeg += rArcMin / 60.0
        }

        return HorizontalCoordinate(
            azimuthDeg = azimuthDeg,
            elevationDeg = elevationDeg.coerceIn(-90.0, 90.0),
            slantRangeMeters = slantRange,
        )
    }

    /**
     * Exact great-circle angular separation (in degrees) between two sky directions.
     */
    fun angularSeparationDeg(
        az1Deg: Double,
        el1Deg: Double,
        az2Deg: Double,
        el2Deg: Double,
    ): Double {
        val el1 = toRadians(el1Deg)
        val el2 = toRadians(el2Deg)
        val dAz = toRadians(normalizeAngleSigned180(az2Deg - az1Deg))
        val cosAngle = (sin(el1) * sin(el2) + cos(el1) * cos(el2) * cos(dAz)).coerceIn(-1.0, 1.0)
        return toDegrees(kotlin.math.acos(cosAngle))
    }

    /**
     * Spherical great-circle destination point from a start GeoPoint, bearing, and ground distance.
     */
    fun destinationPoint(
        start: GeoPoint,
        bearingDeg: Double,
        distanceMeters: Double,
        altitudeMeters: Double = start.altitudeMeters,
    ): GeoPoint {
        val angularDist = distanceMeters / (EARTH_MEAN_RADIUS_M + altitudeMeters.coerceAtLeast(0.0))
        val lat1 = toRadians(start.latitudeDeg)
        val lon1 = toRadians(start.longitudeDeg)
        val brng = toRadians(bearingDeg)

        val sinLat2 = sin(lat1) * cos(angularDist) + cos(lat1) * sin(angularDist) * cos(brng)
        val lat2 = asin(sinLat2.coerceIn(-1.0, 1.0))
        val lon2 = lon1 + atan2(
            sin(brng) * sin(angularDist) * cos(lat1),
            cos(angularDist) - sin(lat1) * sin(lat2),
        )
        return GeoPoint(
            latitudeDeg = toDegrees(lat2),
            longitudeDeg = normalizeAngleSigned180(toDegrees(lon2)),
            altitudeMeters = altitudeMeters,
        )
    }

    /**
     * Great-circle surface distance in meters between two geodetic points (Haversine).
     */
    fun surfaceDistanceMeters(a: GeoPoint, b: GeoPoint): Double {
        val dLat = toRadians(b.latitudeDeg - a.latitudeDeg)
        val dLon = toRadians(b.longitudeDeg - a.longitudeDeg)
        val lat1 = toRadians(a.latitudeDeg)
        val lat2 = toRadians(b.latitudeDeg)
        val h = sin(dLat / 2.0) * sin(dLat / 2.0) +
            cos(lat1) * cos(lat2) * sin(dLon / 2.0) * sin(dLon / 2.0)
        return 2.0 * EARTH_MEAN_RADIUS_M * asin(sqrt(h.coerceIn(0.0, 1.0)))
    }

    fun cardinalDirection(azimuthDeg: Double): String {
        val dirs = arrayOf("N", "NNE", "NE", "ENE", "E", "ESE", "SE", "SSE", "S", "SSW", "SW", "WSW", "W", "WNW", "NW", "NNW")
        val index = (((normalizeAngle360(azimuthDeg) + 11.25) / 22.5).toInt()) % 16
        return dirs[index]
    }
}
