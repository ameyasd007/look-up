package com.lookup.app.core.model

/**
 * Geodetic position on the WGS-84 ellipsoid.
 */
data class GeoPoint(
    val latitudeDeg: Double,
    val longitudeDeg: Double,
    val altitudeMeters: Double = 0.0,
)

/**
 * Local observer-centered spherical sky coordinates.
 *
 * @property azimuthDeg Clockwise from True North in [0, 360).
 * @property elevationDeg Angle above the local geometric horizon in [-90, 90].
 * @property slantRangeMeters Straight-line 3D distance in meters.
 */
data class HorizontalCoordinate(
    val azimuthDeg: Double,
    val elevationDeg: Double,
    val slantRangeMeters: Double,
)

/**
 * Fused phone orientation pointing vector (back camera look axis).
 *
 * @property azimuthDeg Compass bearing of camera optical axis from True North [0, 360).
 * @property pitchDeg Elevation angle of camera optical axis [-90, 90] (0 = horizon, +90 = zenith).
 * @property rollDeg Clockwise roll around the camera optical axis in [-180, 180].
 */
data class DeviceOrientation(
    val azimuthDeg: Double = 0.0,
    val pitchDeg: Double = 25.0,
    val rollDeg: Double = 0.0,
    val compassAccuracy: Int = 3,
    val timestampMs: Long = 0L,
)

enum class UnitSystem(val label: String) {
    AVIATION("Aviation (ft / kts / km)"),
    METRIC("Metric (m / km/h / km)"),
    IMPERIAL("Imperial (ft / mph / mi)"),
}

enum class SkyCategory(val label: String) {
    AIRCRAFT("Flights"),
    SATELLITE("Space"),
    ROCKET_LAUNCH("Rockets"),
    DRONE("Drones"),
    CELESTIAL("Planets & Moon"),
}

enum class SkyViewMode {
    VIRTUAL_DOME,
    AR_CAMERA,
    RADAR_MAP,
}

/**
 * Maximum aircraft display range in AR and Virtual Dome modes (Radar always shows full feed).
 */
enum class ArRangePreset(val label: String, val shortLabel: String, val maxRangeNm: Int?) {
    NEAR("10 nm (Airport Close-In)", "10 nm", 10),
    LOCAL("20 nm (Visual Range)", "20 nm", 20),
    REGIONAL("40 nm (Regional)", "40 nm", 40),
    ALL("All (75 nm)", "ALL", null),
    ;

    val maxRangeMeters: Double?
        get() = maxRangeNm?.let { it * 1852.0 }

    fun next(): ArRangePreset {
        val all = entries
        return all[(ordinal + 1) % all.size]
    }
}

/**
 * Level-of-detail for on-screen HUD labels to prevent airport/horizon clutter.
 */
enum class LabelLod {
    FULL_CARD,
    DOT_ONLY,
    CLUSTERED,
}

data class TrajectoryPoint(
    val azimuthDeg: Double,
    val elevationDeg: Double,
    val isPredicted: Boolean,
)

/**
 * A sky object projected into both observer horizontal coordinates and normalized/pixel HUD space.
 */
data class ProjectedSkyTarget(
    val skyObject: SkyObject,
    val horizontal: HorizontalCoordinate,
    val screenX: Float,
    val screenY: Float,
    val declutteredX: Float = screenX,
    val declutteredY: Float = screenY,
    val isOnScreen: Boolean,
    val angularDistanceFromCenterDeg: Double,
    val trail: List<TrajectoryPoint> = emptyList(),
    val labelLod: LabelLod = LabelLod.FULL_CARD,
)

/**
 * A tight screen-space cluster of 3+ dot-only targets (e.g. airport approach stack)
 * collapsed into a single tappable "+N" pill.
 */
data class SkyCluster(
    val id: String,
    val centerX: Float,
    val centerY: Float,
    val targets: List<ProjectedSkyTarget>,
)

/**
 * Calibration offsets applied on top of geomagnetic declination.
 */
data class CalibrationOffset(
    val azimuthOffsetDeg: Double = 0.0,
    val pitchOffsetDeg: Double = 0.0,
    val calibratedWithBody: String? = null,
    val calibratedAtMs: Long = 0L,
)
