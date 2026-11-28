package com.lookup.app.data.simulator

import com.lookup.app.core.math.CelestialEphemeris
import com.lookup.app.core.math.GeoMath
import com.lookup.app.core.model.AircraftKind
import com.lookup.app.core.model.GeoPoint
import com.lookup.app.core.model.SatelliteGroup
import com.lookup.app.core.model.SkyObject
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.cos
import kotlin.math.sin

/**
 * Generates an animated, realistic multi-category sky relative to any observer location so every
 * feature (Aircraft, ISS, Starlink, Rocket Launch plume, Drone Remote ID, and Planets) can be
 * experienced and tested indoors or on an Android Emulator.
 */
@Singleton
class VirtualSkySimulator @Inject constructor() {

    private val launchStartMs = System.currentTimeMillis()

    fun generateSky(observer: GeoPoint, nowMs: Long): List<SkyObject> {
        val elapsedSec = ((nowMs - launchStartMs) / 1000.0)
        val objects = mutableListOf<SkyObject>()

        // 1. Commercial Airliner cruising NE -> SW high across the sky
        val jetLoopSec = (elapsedSec % 180.0) - 90.0
        val jetAnchor = GeoMath.destinationPoint(observer, 22.0, 14_000.0, 11_278.0) // 37,000 ft
        val jetPos = GeoMath.destinationPoint(jetAnchor, 115.0, jetLoopSec * 245.0, 11_278.0)
        objects += SkyObject.Aircraft(
            id = "sim_ual892",
            icao24 = "a9c8f1",
            callsign = "UAL892",
            registration = "N29971",
            aircraftTypeCode = "B789",
            aircraftModel = "Boeing 787-9 Dreamliner",
            operatorName = "United Airlines",
            originIata = "SFO",
            destinationIata = "NRT",
            aircraftKind = AircraftKind.HEAVY,
            position = jetPos,
            groundSpeedMps = 245.0,
            headingDeg = 115.0,
            verticalRateMps = 0.0,
            squawk = "2412",
            timestampMs = nowMs,
        )

        // 2. Heavy Cargo Jumbo climbing W -> E
        val cargoLoopSec = ((elapsedSec + 40.0) % 200.0) - 100.0
        val cargoAnchor = GeoMath.destinationPoint(observer, 310.0, 19_000.0, 7_620.0)
        val cargoAlt = (7_620.0 + cargoLoopSec * 8.5).coerceIn(4_500.0, 11_500.0)
        val cargoPos = GeoMath.destinationPoint(cargoAnchor, 62.0, cargoLoopSec * 225.0, cargoAlt)
        objects += SkyObject.Aircraft(
            id = "sim_dlh8410",
            icao24 = "3c6742",
            callsign = "GEC8410",
            registration = "D-ALFA",
            aircraftTypeCode = "B77L",
            aircraftModel = "Boeing 777F Cargo",
            operatorName = "Lufthansa Cargo",
            originIata = "FRA",
            destinationIata = "ORD",
            aircraftKind = AircraftKind.HEAVY,
            position = cargoPos,
            groundSpeedMps = 225.0,
            headingDeg = 62.0,
            verticalRateMps = 8.5,
            squawk = "5104",
            timestampMs = nowMs,
        )

        // 3. Medevac Helicopter orbiting low in the NW
        val orbitAngle = (elapsedSec * 4.5) % 360.0
        val heliCenter = GeoMath.destinationPoint(observer, 335.0, 2_800.0, 480.0)
        val heliPos = GeoMath.destinationPoint(heliCenter, orbitAngle, 950.0, 480.0)
        objects += SkyObject.Aircraft(
            id = "sim_medevac1",
            icao24 = "a41b9e",
            callsign = "LIFEF1",
            registration = "N145LF",
            aircraftTypeCode = "EC45",
            aircraftModel = "Airbus H145 Medevac",
            operatorName = "Regional Air Rescue",
            originIata = null,
            destinationIata = null,
            aircraftKind = AircraftKind.HELICOPTER,
            position = heliPos,
            groundSpeedMps = 56.0,
            headingDeg = GeoMath.normalizeAngle360(orbitAngle + 90.0),
            verticalRateMps = 0.4,
            squawk = "1200",
            timestampMs = nowMs,
        )

        // 4. Military Transport in the South
        val milLoopSec = ((elapsedSec + 20.0) % 220.0) - 110.0
        val milAnchor = GeoMath.destinationPoint(observer, 195.0, 24_000.0, 8_800.0)
        val milPos = GeoMath.destinationPoint(milAnchor, 278.0, milLoopSec * 210.0, 8_800.0)
        objects += SkyObject.Aircraft(
            id = "sim_rch401",
            icao24 = "ae1234",
            callsign = "RCH401",
            registration = "06-6162",
            aircraftTypeCode = "C17",
            aircraftModel = "Boeing C-17 Globemaster III",
            operatorName = "Air Mobility Command",
            originIata = null,
            destinationIata = null,
            aircraftKind = AircraftKind.MILITARY,
            position = milPos,
            groundSpeedMps = 210.0,
            headingDeg = 278.0,
            verticalRateMps = -2.0,
            timestampMs = nowMs,
        )

        // 5. ISS (ZARYA) passing overhead along a glowing NW -> SE orbital arc!
        val issPhase = ((elapsedSec % 160.0) - 80.0) // seconds from zenith closest approach
        val issSubpoint = GeoMath.destinationPoint(
            start = GeoMath.destinationPoint(observer, 40.0, 210_000.0, 418_000.0),
            bearingDeg = 132.0,
            distanceMeters = issPhase * 7_660.0,
            altitudeMeters = 418_000.0,
        )
        objects += SkyObject.Satellite(
            id = "sim_iss",
            noradId = 25544,
            name = "ISS (ZARYA)",
            intlDesignator = "98067A",
            group = SatelliteGroup.SPACE_STATION,
            tleLine1 = "",
            tleLine2 = "",
            position = issSubpoint,
            velocityKmPerSec = 7.66,
            isSunlit = true,
            estimatedMagnitude = -3.6,
            missionNote = "Simulated overhead pass! Currently sunlit at 418 km — bright steady beacon moving NW → SE.",
            timestampMs = nowMs,
        )

        // 6. Starlink satellite gliding across the high East sky
        val slPhase = (((elapsedSec + 55.0) % 150.0) - 75.0)
        val slPos = GeoMath.destinationPoint(
            start = GeoMath.destinationPoint(observer, 88.0, 340_000.0, 548_000.0),
            bearingDeg = 38.0,
            distanceMeters = slPhase * 7_580.0,
            altitudeMeters = 548_000.0,
        )
        objects += SkyObject.Satellite(
            id = "sim_starlink",
            noradId = 59412,
            name = "STARLINK-31415",
            intlDesignator = "24068A",
            group = SatelliteGroup.STARLINK,
            tleLine1 = "",
            tleLine2 = "",
            position = slPos,
            velocityKmPerSec = 7.58,
            isSunlit = true,
            estimatedMagnitude = 3.2,
            missionNote = "Low-Earth-orbit Starlink broadband satellite cruising at 548 km.",
            timestampMs = nowMs,
        )

        // 7. Active Rocket Launch climbing from the East-Southeast horizon!
        val rocketClimbPhase = (elapsedSec % 120.0)
        val padGeo = GeoMath.destinationPoint(observer, 118.0, 68_000.0, 12.0)
        val rocketGeo = GeoMath.destinationPoint(
            start = padGeo,
            bearingDeg = 92.0,
            distanceMeters = rocketClimbPhase * 420.0,
            altitudeMeters = (rocketClimbPhase * rocketClimbPhase * 6.5).coerceAtMost(95_000.0),
        )
        objects += SkyObject.RocketLaunch(
            id = "sim_falcon9",
            launchId = "sim-f9-01",
            missionName = "Starlink Group 12-4",
            vehicleName = "Falcon 9 Block 5",
            providerName = "SpaceX",
            padName = "SLC-4E (Simulated)",
            padLocation = "Horizon Launch Corridor",
            position = rocketGeo,
            netEpochMs = nowMs - (rocketClimbPhase * 1000L).toLong(),
            statusName = "In Flight — Max-Q / Booster Ascent",
            statusAbbrev = "In Flight",
            orbitName = "Low Earth Orbit",
            launchAzimuthDeg = 92.0,
            webcastUrl = "https://www.spacex.com/launches/",
            description = "Simulated active orbital ascent! Look along the amber plume arc to track the upper stage.",
            timestampMs = nowMs,
        )

        // 8. Nearby Drone broadcasting ASTM F3411 Remote ID (210m away, gently hovering)
        val droneDrift = sin(elapsedSec * 0.4) * 18.0
        val droneAlt = 78.0 + cos(elapsedSec * 0.6) * 6.0
        val dronePos = GeoMath.destinationPoint(observer, 16.0 + droneDrift * 0.25, 210.0, droneAlt)
        objects += SkyObject.Drone(
            id = "sim_drone_mavic",
            droneId = "1581F5FJD2304A9",
            uaType = "Multirotor (DJI Mavic 3 Pro)",
            position = dronePos,
            groundSpeedMps = 4.2,
            headingDeg = GeoMath.normalizeAngle360(90.0 + elapsedSec * 12.0),
            verticalRateMps = 0.2,
            rssiDbm = -64,
            timestampMs = nowMs,
        )

        // 9. Real astronomical Sun, Moon, and bright planets (always exact for observer & clock!)
        objects += CelestialEphemeris.computeAll(observer, nowMs)

        return objects
    }
}
