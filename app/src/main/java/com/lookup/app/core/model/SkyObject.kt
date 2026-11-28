package com.lookup.app.core.model

sealed interface SkyObject {
    val id: String
    val displayName: String
    val subtitle: String
    val category: SkyCategory
    val position: GeoPoint?
    val timestampMs: Long

    data class Aircraft(
        override val id: String,
        val icao24: String,
        val callsign: String?,
        val registration: String?,
        val aircraftTypeCode: String?,
        val aircraftModel: String?,
        val operatorName: String?,
        val originIata: String?,
        val destinationIata: String?,
        val aircraftKind: AircraftKind,
        override val position: GeoPoint,
        val groundSpeedMps: Double,
        val headingDeg: Double,
        val verticalRateMps: Double,
        val squawk: String? = null,
        val onGround: Boolean = false,
        val trailGeo: List<GeoPoint> = emptyList(),
        override val timestampMs: Long,
    ) : SkyObject {
        override val category: SkyCategory = SkyCategory.AIRCRAFT

        override val displayName: String
            get() = callsign?.takeIf { it.isNotBlank() }
                ?: registration?.takeIf { it.isNotBlank() }
                ?: icao24.uppercase()

        override val subtitle: String
            get() = buildString {
                if (!originIata.isNullOrBlank() && !destinationIata.isNullOrBlank()) {
                    append("$originIata → $destinationIata")
                } else if (!operatorName.isNullOrBlank()) {
                    append(operatorName)
                } else {
                    append(aircraftKind.label)
                }
                val model = aircraftModel ?: aircraftTypeCode
                if (!model.isNullOrBlank()) {
                    append(" · ")
                    append(model)
                }
            }
    }

    data class Satellite(
        override val id: String,
        val noradId: Int,
        val name: String,
        val intlDesignator: String? = null,
        val group: SatelliteGroup,
        val tleLine1: String,
        val tleLine2: String,
        override val position: GeoPoint,
        val velocityKmPerSec: Double,
        val isSunlit: Boolean,
        val estimatedMagnitude: Double? = null,
        val missionNote: String? = null,
        override val timestampMs: Long,
    ) : SkyObject {
        override val category: SkyCategory = SkyCategory.SATELLITE
        override val displayName: String = name
        override val subtitle: String
            get() = buildString {
                append(group.label)
                append(if (isSunlit) " · Sunlit" else " · In Shadow")
            }
    }

    data class RocketLaunch(
        override val id: String,
        val launchId: String,
        val missionName: String,
        val vehicleName: String,
        val providerName: String,
        val padName: String,
        val padLocation: String,
        override val position: GeoPoint,
        val netEpochMs: Long,
        val statusName: String,
        val statusAbbrev: String,
        val orbitName: String? = null,
        val launchAzimuthDeg: Double? = null,
        val webcastUrl: String? = null,
        val description: String? = null,
        override val timestampMs: Long,
    ) : SkyObject {
        override val category: SkyCategory = SkyCategory.ROCKET_LAUNCH
        override val displayName: String = vehicleName
        override val subtitle: String = "$missionName · $providerName"
    }

    data class Drone(
        override val id: String,
        val droneId: String,
        val uaType: String,
        override val position: GeoPoint,
        val groundSpeedMps: Double,
        val headingDeg: Double,
        val verticalRateMps: Double,
        val operatorLocation: GeoPoint? = null,
        val rssiDbm: Int = -70,
        override val timestampMs: Long,
    ) : SkyObject {
        override val category: SkyCategory = SkyCategory.DRONE
        override val displayName: String = "Drone ${droneId.takeLast(6)}"
        override val subtitle: String = "$uaType · Remote ID"
    }

    data class CelestialBody(
        override val id: String,
        val name: String,
        val kind: CelestialKind,
        val apparentMagnitude: Double,
        val phasePercent: Double? = null,
        val note: String,
        val isCalibrationTarget: Boolean,
        val directHorizontal: HorizontalCoordinate,
        override val timestampMs: Long,
    ) : SkyObject {
        override val category: SkyCategory = SkyCategory.CELESTIAL
        override val position: GeoPoint? = null
        override val displayName: String = name
        override val subtitle: String = "${kind.label} · Mag ${"%.1f".format(apparentMagnitude)}"
    }
}

enum class AircraftKind(val label: String) {
    JET("Airliner"),
    HEAVY("Heavy Jet"),
    HELICOPTER("Helicopter"),
    MILITARY("Military / Gov"),
    LIGHT("General Aviation"),
    GLIDER("Glider"),
    BALLOON("Balloon"),
    UNKNOWN("Aircraft"),
}

enum class SatelliteGroup(val label: String) {
    SPACE_STATION("Space Station"),
    BRIGHT("Bright Satellite"),
    STARLINK("Starlink"),
    SCIENCE("Science / Telescope"),
    OTHER("Orbital Object"),
}

enum class CelestialKind(val label: String) {
    SUN("Star (Calibration)"),
    MOON("Natural Satellite"),
    PLANET("Planet"),
    METEOR_SHOWER("Meteor Shower Radiant"),
}
