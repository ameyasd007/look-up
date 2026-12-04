package com.lookup.app.core.math

import com.lookup.app.core.model.AircraftKind
import com.lookup.app.core.model.ArRangePreset
import com.lookup.app.core.model.DeviceOrientation
import com.lookup.app.core.model.GeoPoint
import com.lookup.app.core.model.HorizontalCoordinate
import com.lookup.app.core.model.LabelLod
import com.lookup.app.core.model.ProjectedSkyTarget
import com.lookup.app.core.model.SkyCategory
import com.lookup.app.core.model.SkyObject
import com.lookup.app.core.model.UnitSystem
import com.lookup.app.feature.sky.SkyRewindBuffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class SkyMathEngineTest {

    private val sfoObserver = GeoPoint(37.6213, -122.3790, 15.0)

    @Test
    fun `geodetic to ECEF and back round-trips within millimeters`() {
        val original = GeoPoint(37.6213, -122.3790, 11_278.0)
        val ecef = GeoMath.geodeticToEcef(original)
        val roundTrip = GeoMath.ecefToGeodetic(ecef)

        assertEquals(original.latitudeDeg, roundTrip.latitudeDeg, 1e-6)
        assertEquals(original.longitudeDeg, roundTrip.longitudeDeg, 1e-6)
        assertEquals(original.altitudeMeters, roundTrip.altitudeMeters, 0.05)
    }

    @Test
    fun `target directly overhead yields 90 degree elevation`() {
        val overhead = sfoObserver.copy(altitudeMeters = 10_015.0)
        val horiz = GeoMath.toHorizontal(sfoObserver, overhead)

        assertEquals(90.0, horiz.elevationDeg, 0.05)
        assertEquals(10_000.0, horiz.slantRangeMeters, 1.0)
    }

    @Test
    fun `target 10km North and 10km up yields North azimuth and ~45 degree elevation`() {
        val northTarget = GeoMath.destinationPoint(sfoObserver, bearingDeg = 0.0, distanceMeters = 10_000.0, altitudeMeters = 10_015.0)
        val horiz = GeoMath.toHorizontal(sfoObserver, northTarget)

        assertTrue("Azimuth should be near 0/360, was ${horiz.azimuthDeg}", horiz.azimuthDeg < 1.0 || horiz.azimuthDeg > 359.0)
        assertEquals(45.0, horiz.elevationDeg, 0.5)
    }

    @Test
    fun `SGP4 parses and propagates realistic ISS orbit`() {
        val l1 = "1 25544U 98067A   26325.50000000  .00016717  00000-0  29800-3 0  9995"
        val l2 = "2 25544  51.6400 210.4500 0005120 120.3400 240.1200 15.49815000482100"
        val elements = Sgp4Propagator.parseTle(l1, l2)
        assertNotNull(elements)

        val epochMs = 1_795_200_000_000L // Nov 2026
        val state = Sgp4Propagator.propagate(elements!!, epochMs)

        // ISS orbital altitude should be roughly 390 - 445 km and speed ~7.66 km/s
        val altKm = state.position.altitudeMeters / 1000.0
        assertTrue("ISS altKm expected 380..450, got $altKm", altKm in 380.0..450.0)
        assertEquals(7.66, state.velocityKmPerSec, 0.15)
        assertTrue("Latitude within inclination +/-52 deg", abs(state.position.latitudeDeg) <= 52.5)
    }

    @Test
    fun `celestial ephemeris returns Sun Moon four bright planets and active meteor showers`() {
        val bodies = CelestialEphemeris.computeAll(sfoObserver, 1_795_200_000_000L) // Nov 21 2026 (Leonids active)
        assertTrue(bodies.size >= 7)

        val names = bodies.map { it.name }.toSet()
        assertTrue(names.containsAll(setOf("Sun", "Moon", "Venus", "Mars", "Jupiter", "Saturn", "Leonids Radiant")))

        for (b in bodies) {
            assertTrue(b.directHorizontal.azimuthDeg in 0.0..360.0)
            assertTrue(b.directHorizontal.elevationDeg in -90.0..90.0)
        }
        val calTargets = bodies.filter { it.isCalibrationTarget }.map { it.name }.toSet()
        assertEquals(setOf("Sun", "Moon"), calTargets)
    }

    @Test
    fun `dead reckoning advances aircraft along heading and builds trail`() {
        val t0 = 1_795_200_000_000L
        val ac = SkyObject.Aircraft(
            id = "ac_test",
            icao24 = "abc123",
            callsign = "UAL1",
            registration = null,
            aircraftTypeCode = "B789",
            aircraftModel = "Boeing 787-9",
            operatorName = "United",
            originIata = "SFO",
            destinationIata = "NRT",
            aircraftKind = AircraftKind.HEAVY,
            position = GeoMath.destinationPoint(sfoObserver, 45.0, 15_000.0, 10_000.0),
            groundSpeedMps = 250.0,
            headingDeg = 0.0,
            verticalRateMps = 5.0,
            timestampMs = t0,
        )

        val after10s = DeadReckoning.extrapolateAircraft(ac, t0 + 10_000L)
        assertTrue(after10s.position.latitudeDeg > ac.position.latitudeDeg)
        assertEquals(10_050.0, after10s.position.altitudeMeters, 0.1)

        val trail = DeadReckoning.buildAircraftTrail(sfoObserver, ac)
        assertTrue(trail.any { !it.isPredicted })
        assertTrue(trail.any { it.isPredicted })
    }

    @Test
    fun `camera pinhole projection centers look target and separates overlapping labels`() {
        val orientation = DeviceOrientation(azimuthDeg = 90.0, pitchDeg = 30.0, rollDeg = 0.0)
        val center = CameraProjection.projectToScreen(
            targetAzimuthDeg = 90.0,
            targetElevationDeg = 30.0,
            orientation = orientation,
            horizontalFovDeg = 60.0,
            verticalFovDeg = 80.0,
            viewportWidthPx = 1000f,
            viewportHeightPx = 2000f,
        )
        assertTrue(center.isInFront)
        assertTrue(center.isOnScreen)
        assertEquals(500f, center.x, 1.0f)
        assertEquals(1000f, center.y, 1.0f)

        val behind = CameraProjection.projectToScreen(
            targetAzimuthDeg = 270.0,
            targetElevationDeg = -20.0,
            orientation = orientation,
            horizontalFovDeg = 60.0,
            verticalFovDeg = 80.0,
            viewportWidthPx = 1000f,
            viewportHeightPx = 2000f,
        )
        assertFalse(behind.isInFront)
        assertFalse(behind.isOnScreen)

        val dummyBody = CelestialEphemeris.computeAll(sfoObserver, 1_795_200_000_000L).first()
        val t1 = ProjectedSkyTarget(dummyBody, HorizontalCoordinate(90.0, 30.0, 1000.0), 500f, 1000f, isOnScreen = true, angularDistanceFromCenterDeg = 0.0)
        val t2 = t1.copy()
        val separated = CameraProjection.declutterLabels(listOf(t1, t2))
        val sepY = abs(separated[0].declutteredY - separated[1].declutteredY)
        assertTrue("Overlapping labels should be pushed apart, sepY=$sepY", sepY >= 40f)
    }

    @Test
    fun `unit formatter respects Aviation Metric and Imperial systems`() {
        assertEquals("32,808 ft", UnitFormatter.formatAltitude(10_000.0, SkyCategory.AIRCRAFT, UnitSystem.AVIATION))
        assertEquals("10.0 km", UnitFormatter.formatAltitude(10_000.0, SkyCategory.AIRCRAFT, UnitSystem.METRIC))
        assertEquals("418 km", UnitFormatter.formatAltitude(418_000.0, SkyCategory.SATELLITE, UnitSystem.AVIATION))
        assertEquals("7.66 km/s", UnitFormatter.formatSpeed(7660.0, SkyCategory.SATELLITE, UnitSystem.AVIATION))
        assertEquals("T-00:05:00", UnitFormatter.formatMissionClock(1_000_300_000L, 1_000_000_000L))
        assertEquals("T+00:01:30", UnitFormatter.formatMissionClock(1_000_000_000L, 1_000_090_000L))
    }

    @Test
    fun `pass predictor finds upcoming ISS overhead passes over 48 hours`() {
        val l1 = "1 25544U 98067A   26325.50000000  .00016717  00000-0  29800-3 0  9995"
        val l2 = "2 25544  51.6400 210.4500 0005120 120.3400 240.1200 15.49815000482100"
        val elements = Sgp4Propagator.parseTle(l1, l2)!!

        val passes = PassPredictor.predictPasses(
            observer = sfoObserver,
            satelliteName = "ISS (ZARYA)",
            elements = elements,
            startEpochMs = 1_795_200_000_000L,
            horizonHours = 48,
            minMaxElevationDeg = 15.0,
            maxResults = 4,
        )
        assertTrue("Expected at least 1 ISS pass in 48h", passes.isNotEmpty())
        assertTrue(passes.all { it.maxElevationDeg >= 15.0 && it.setEpochMs > it.riseEpochMs })
    }

    @Test
    fun `sky rewind buffer records snapshots and retrieves closest historical frame`() {
        val buffer = SkyRewindBuffer(sampleIntervalMs = 5_000L, maxFrames = 10)
        val bodies = CelestialEphemeris.computeAll(sfoObserver, 1_795_200_000_000L)
        buffer.record(10_000L, bodies.take(1))
        buffer.record(12_000L, bodies.take(2)) // within 5s interval -> skipped
        buffer.record(20_000L, bodies.take(3))
        buffer.record(30_000L, bodies.take(4))

        val frame = buffer.frameAtOffsetSeconds(nowMs = 30_000L, offsetSecondsBack = 10)
        assertNotNull(frame)
        assertEquals(20_000L, frame!!.timestampMs)
        assertEquals(3, frame.objects.size)
    }

    @Test
    fun `dense airport horizon caps full cards prevents overlaps and clusters overflow`() {
        val nowMs = 1_795_200_000_000L
        val flights = (1..14).map { idx ->
            val ac = SkyObject.Aircraft(
                id = "ac_$idx",
                icao24 = "hex$idx",
                callsign = "FLT$idx",
                registration = null,
                aircraftTypeCode = "A320",
                aircraftModel = "Airbus A320",
                operatorName = "TestAir",
                originIata = null,
                destinationIata = null,
                aircraftKind = AircraftKind.JET,
                position = GeoPoint(37.62, -122.38, 1_500.0 + idx * 100.0),
                groundSpeedMps = 120.0,
                headingDeg = 280.0,
                verticalRateMps = 0.0,
                timestampMs = nowMs,
            )
            // All 14 flights packed near the airport horizon around (540, 1050)
            ProjectedSkyTarget(
                skyObject = ac,
                horizontal = HorizontalCoordinate(
                    azimuthDeg = 175.0 + idx * 0.4,
                    elevationDeg = 2.0 + (idx % 3) * 0.5,
                    slantRangeMeters = idx * 3_000.0,
                ),
                screenX = 500f + (idx % 5) * 14f,
                screenY = 1040f + (idx / 5) * 12f,
                isOnScreen = true,
                angularDistanceFromCenterDeg = if (idx == 14) 2.0 else 18.0 + idx,
            )
        }

        val layout = CameraProjection.layoutHudLabels(
            targets = flights,
            lockedTargetId = "ac_14",
            trackedTargetId = null,
            density = 3f,
            viewportWidthPx = 1080f,
            viewportHeightPx = 2200f,
            maxFullCards = 6,
        )

        val fullCards = layout.targets.filter { it.labelLod == LabelLod.FULL_CARD }
        assertTrue("Full cards should be capped at <= 6, was ${fullCards.size}", fullCards.size <= 6)
        assertTrue(
            "Crosshair-locked target must remain FULL_CARD even if distant",
            fullCards.any { it.skyObject.id == "ac_14" },
        )

        // Verify no two full cards overlap
        val cardW = 136f * 3f
        val cardH = 44f * 3f
        for (i in fullCards.indices) {
            for (j in (i + 1) until fullCards.size) {
                val dx = abs(fullCards[i].declutteredX - fullCards[j].declutteredX)
                val dy = abs(fullCards[i].declutteredY - fullCards[j].declutteredY)
                assertTrue(
                    "Full cards ${fullCards[i].skyObject.id} and ${fullCards[j].skyObject.id} overlap (dx=$dx, dy=$dy)",
                    dx >= cardW || dy >= cardH,
                )
            }
        }

        // Remaining tightly packed flights should form at least 1 cluster pill
        assertTrue("Expected clustered flights pill for dense airport stack", layout.clusters.isNotEmpty())
        assertTrue(layout.clusters.first().targets.size >= 3)
        assertEquals(ArRangePreset.LOCAL, ArRangePreset.NEAR.next())
    }
}
