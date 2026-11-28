package com.lookup.app.core.math

import com.lookup.app.core.model.CelestialKind
import com.lookup.app.core.model.GeoPoint
import com.lookup.app.core.model.HorizontalCoordinate
import com.lookup.app.core.model.SkyObject
import java.time.Instant
import java.time.ZoneOffset
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Pure-Kotlin offline astronomical ephemeris (based on Paul Schlyter / Jean Meeus elements)
 * for the Sun, Moon, and the four bright naked-eye planets (Venus, Jupiter, Mars, Saturn).
 *
 * Serves two critical purposes in Look Up:
 * 1. Prevents users from confusing bright planets (especially Venus & Jupiter) with hovering aircraft.
 * 2. Provides precision 1-tap celestial calibration targets (Sun & Moon) to remove phone compass drift.
 */
object CelestialEphemeris {

    private const val AU_METERS = 149_597_870_700.0
    private const val EARTH_RADIUS_M = 6_378_137.0

    fun computeAll(observer: GeoPoint, epochMs: Long): List<SkyObject.CelestialBody> {
        val jd = Sgp4Propagator.epochMsToJulianDay(epochMs)
        val d = jd - 2451543.5 // Days since 2000 Jan 0.0 UT (Schlyter epoch)
        val obliquityRad = GeoMath.toRadians(23.4393 - 3.563e-7 * d)

        val sunHelio = computeSunEcliptic(d)
        val sunRaDec = eclipticToEquatorial(sunHelio.x, sunHelio.y, 0.0, obliquityRad)
        val sunHoriz = equatorialToHorizontal(sunRaDec.first, sunRaDec.second, observer, jd, sunHelio.norm() * AU_METERS)

        val bodies = mutableListOf<SkyObject.CelestialBody>()

        // Sun (Calibration Target)
        bodies += SkyObject.CelestialBody(
            id = "celestial_sun",
            name = "Sun",
            kind = CelestialKind.SUN,
            apparentMagnitude = -26.7,
            note = "Align briefly via shadow/glare edge — never stare directly at the Sun.",
            isCalibrationTarget = true,
            directHorizontal = sunHoriz,
            timestampMs = epochMs,
        )

        // Moon (Calibration Target)
        val moon = computeMoon(d, obliquityRad, observer, jd, sunHelio)
        bodies += SkyObject.CelestialBody(
            id = "celestial_moon",
            name = "Moon",
            kind = CelestialKind.MOON,
            apparentMagnitude = -12.6 * (moon.phaseFraction.coerceAtLeast(0.15)),
            phasePercent = moon.phaseFraction * 100.0,
            note = "Ideal night/twilight compass calibration target (${"%.0f".format(moon.phaseFraction * 100)}% illuminated).",
            isCalibrationTarget = true,
            directHorizontal = moon.horizontal,
            timestampMs = epochMs,
        )

        // Bright Planets: Venus, Mars, Jupiter, Saturn
        val planetSpecs = listOf(
            PlanetSpec(
                id = "celestial_venus",
                name = "Venus",
                mag = -4.1,
                note = "Brightest planet in the sky — frequently mistaken for a landing aircraft or UFO near twilight!",
                n = 76.6799 + 2.46590e-5 * d,
                i = 3.3946 + 2.75e-8 * d,
                w = 54.8910 + 1.38374e-5 * d,
                a = 0.723330,
                e = 0.006773 - 1.302e-9 * d,
                m = 48.0052 + 1.6021302244 * d,
            ),
            PlanetSpec(
                id = "celestial_mars",
                name = "Mars",
                mag = -0.6,
                note = "Distinctive warm amber/red steady glow — unlike planes, it does not blink.",
                n = 49.5574 + 2.11081e-5 * d,
                i = 1.8497 - 1.78e-8 * d,
                w = 286.5016 + 2.92961e-5 * d,
                a = 1.523688,
                e = 0.093405 + 2.516e-9 * d,
                m = 18.6021 + 0.5240207766 * d,
            ),
            PlanetSpec(
                id = "celestial_jupiter",
                name = "Jupiter",
                mag = -2.4,
                note = "Very bright creamy-white steady beacon — visible even from bright cities.",
                n = 100.4542 + 2.76854e-5 * d,
                i = 1.3030 - 1.557e-7 * d,
                w = 273.8777 + 1.64505e-5 * d,
                a = 5.20256,
                e = 0.048498 + 4.469e-9 * d,
                m = 19.8950 + 0.0830853001 * d,
            ),
            PlanetSpec(
                id = "celestial_saturn",
                name = "Saturn",
                mag = 0.5,
                note = "Steady golden-white planet — rings visible through a small telescope.",
                n = 113.6634 + 2.38980e-5 * d,
                i = 2.4886 - 1.081e-7 * d,
                w = 339.3939 + 2.97661e-5 * d,
                a = 9.55475,
                e = 0.055546 - 9.499e-9 * d,
                m = 316.9670 + 0.0334442282 * d,
            ),
        )

        for (spec in planetSpecs) {
            val helio = computePlanetHeliocentric(spec)
            // Geocentric ecliptic = planet heliocentric + sun geocentric (sunHelio is Earth->Sun)
            val geo = Vec3(helio.x + sunHelio.x, helio.y + sunHelio.y, helio.z)
            val (ra, dec) = eclipticToEquatorial(geo.x, geo.y, geo.z, obliquityRad)
            val horiz = equatorialToHorizontal(ra, dec, observer, jd, geo.norm() * AU_METERS)
            bodies += SkyObject.CelestialBody(
                id = spec.id,
                name = spec.name,
                kind = CelestialKind.PLANET,
                apparentMagnitude = spec.mag,
                note = spec.note,
                isCalibrationTarget = false,
                directHorizontal = horiz,
                timestampMs = epochMs,
            )
        }

        // Active Major Meteor Shower Radiants for current calendar date
        bodies += computeActiveMeteorShowers(observer, epochMs, jd)

        return bodies
    }

    private data class MeteorShowerSpec(
        val id: String,
        val name: String,
        val raDeg: Double,
        val decDeg: Double,
        val zhr: Int,
        val startDayOfYear: Int,
        val endDayOfYear: Int,
        val peakHint: String,
    )

    private fun computeActiveMeteorShowers(
        observer: GeoPoint,
        epochMs: Long,
        jd: Double,
    ): List<SkyObject.CelestialBody> {
        val dayOfYear = Instant.ofEpochMilli(epochMs).atZone(ZoneOffset.UTC).dayOfYear
        val showers = listOf(
            MeteorShowerSpec("shower_quadrantids", "Quadrantids Radiant", 230.0, 49.0, 80, 1, 12, "Peak Jan 3–4"),
            MeteorShowerSpec("shower_lyrids", "Lyrids Radiant", 271.0, 34.0, 18, 105, 118, "Peak Apr 22"),
            MeteorShowerSpec("shower_eta_aquariids", "Eta Aquariids Radiant", 338.0, -1.0, 50, 110, 148, "Peak May 5–6"),
            MeteorShowerSpec("shower_perseids", "Perseids Radiant", 48.0, 58.0, 100, 198, 236, "Peak Aug 12–13"),
            MeteorShowerSpec("shower_orionids", "Orionids Radiant", 95.0, 16.0, 20, 275, 311, "Peak Oct 21"),
            MeteorShowerSpec("shower_leonids", "Leonids Radiant", 152.0, 22.0, 15, 310, 334, "Peak Nov 17–18"),
            MeteorShowerSpec("shower_geminids", "Geminids Radiant", 112.0, 33.0, 120, 338, 355, "Peak Dec 13–14"),
            MeteorShowerSpec("shower_ursids", "Ursids Radiant", 217.0, 76.0, 10, 351, 361, "Peak Dec 22"),
        )
        return showers
            .filter { dayOfYear in it.startDayOfYear..it.endDayOfYear }
            .map { s ->
                val horiz = equatorialToHorizontal(
                    raRad = GeoMath.toRadians(s.raDeg),
                    decRad = GeoMath.toRadians(s.decDeg),
                    observer = observer,
                    jd = jd,
                    distanceMeters = 100_000.0, // Mesosphere burn-up altitude (~100 km)
                )
                SkyObject.CelestialBody(
                    id = s.id,
                    name = s.name,
                    kind = CelestialKind.METEOR_SHOWER,
                    apparentMagnitude = 0.0,
                    note = "Active meteor shower (${s.peakHint}, ~${s.zhr} meteors/hr at peak). Look ~30° away from this radiant in a dark sky for the longest streaks!",
                    isCalibrationTarget = false,
                    directHorizontal = horiz,
                    timestampMs = epochMs,
                )
            }
    }

    private data class PlanetSpec(
        val id: String,
        val name: String,
        val mag: Double,
        val note: String,
        val n: Double,
        val i: Double,
        val w: Double,
        val a: Double,
        val e: Double,
        val m: Double,
    )

    private data class MoonResult(
        val horizontal: HorizontalCoordinate,
        val phaseFraction: Double,
    )

    /**
     * Geocentric ecliptic vector from Earth to Sun (in AU).
     */
    private fun computeSunEcliptic(d: Double): Vec3 {
        val w = 282.9404 + 4.70935e-5 * d
        val e = 0.016709 - 1.151e-9 * d
        val mDeg = GeoMath.normalizeAngle360(356.0470 + 0.9856002585 * d)
        val mRad = GeoMath.toRadians(mDeg)
        val eccAnom = mRad + e * sin(mRad) * (1.0 + e * cos(mRad))
        val xv = cos(eccAnom) - e
        val yv = sqrt(1.0 - e * e) * sin(eccAnom)
        val v = GeoMath.toDegrees(atan2(yv, xv))
        val r = hypot(xv, yv)
        val lonRad = GeoMath.toRadians(GeoMath.normalizeAngle360(v + w))
        return Vec3(r * cos(lonRad), r * sin(lonRad), 0.0)
    }

    private fun computePlanetHeliocentric(spec: PlanetSpec): Vec3 {
        val mRad = GeoMath.toRadians(GeoMath.normalizeAngle360(spec.m))
        var eAnom = mRad + spec.e * sin(mRad) * (1.0 + spec.e * cos(mRad))
        repeat(5) {
            eAnom -= (eAnom - spec.e * sin(eAnom) - mRad) / (1.0 - spec.e * cos(eAnom))
        }
        val xv = spec.a * (cos(eAnom) - spec.e)
        val yv = spec.a * sqrt(1.0 - spec.e * spec.e) * sin(eAnom)
        val v = atan2(yv, xv)
        val r = hypot(xv, yv)

        val nRad = GeoMath.toRadians(GeoMath.normalizeAngle360(spec.n))
        val iRad = GeoMath.toRadians(spec.i)
        val vw = v + GeoMath.toRadians(GeoMath.normalizeAngle360(spec.w))

        val xh = r * (cos(nRad) * cos(vw) - sin(nRad) * sin(vw) * cos(iRad))
        val yh = r * (sin(nRad) * cos(vw) + cos(nRad) * sin(vw) * cos(iRad))
        val zh = r * (sin(vw) * sin(iRad))
        return Vec3(xh, yh, zh)
    }

    private fun computeMoon(
        d: Double,
        obliquityRad: Double,
        observer: GeoPoint,
        jd: Double,
        sunGeoEcl: Vec3,
    ): MoonResult {
        val nRad = GeoMath.toRadians(GeoMath.normalizeAngle360(125.1228 - 0.0529538083 * d))
        val iRad = GeoMath.toRadians(5.1454)
        val wRad = GeoMath.toRadians(GeoMath.normalizeAngle360(318.0634 + 0.1643573223 * d))
        val a = 60.2666 // Earth radii
        val e = 0.054900
        val mRad = GeoMath.toRadians(GeoMath.normalizeAngle360(115.3654 + 13.0649929509 * d))

        var eAnom = mRad + e * sin(mRad) * (1.0 + e * cos(mRad))
        repeat(5) {
            eAnom -= (eAnom - e * sin(eAnom) - mRad) / (1.0 - e * cos(eAnom))
        }
        val xv = a * (cos(eAnom) - e)
        val yv = a * sqrt(1.0 - e * e) * sin(eAnom)
        val v = atan2(yv, xv)
        val r = hypot(xv, yv)
        val vw = v + wRad

        val xg = r * (cos(nRad) * cos(vw) - sin(nRad) * sin(vw) * cos(iRad))
        val yg = r * (sin(nRad) * cos(vw) + cos(nRad) * sin(vw) * cos(iRad))
        val zg = r * (sin(vw) * sin(iRad))

        val (ra, dec) = eclipticToEquatorial(xg, yg, zg, obliquityRad)
        val distanceMeters = r * EARTH_RADIUS_M
        var horiz = equatorialToHorizontal(ra, dec, observer, jd, distanceMeters)

        // Topocentric parallax correction (~up to 1° for the Moon)
        val mparRad = asin((1.0 / r).coerceIn(-1.0, 1.0))
        val correctedEl = horiz.elevationDeg - GeoMath.toDegrees(mparRad * cos(GeoMath.toRadians(horiz.elevationDeg)))
        horiz = horiz.copy(elevationDeg = correctedEl.coerceIn(-90.0, 90.0))

        // Phase angle from Moon-Sun elongation
        val moonLon = atan2(yg, xg)
        val sunLon = atan2(sunGeoEcl.y, sunGeoEcl.x)
        val elongation = moonLon - sunLon
        val phaseFraction = ((1.0 - cos(elongation)) / 2.0).coerceIn(0.0, 1.0)

        return MoonResult(horizontal = horiz, phaseFraction = phaseFraction)
    }

    private fun eclipticToEquatorial(x: Double, y: Double, z: Double, oblRad: Double): Pair<Double, Double> {
        val xEq = x
        val yEq = y * cos(oblRad) - z * sin(oblRad)
        val zEq = y * sin(oblRad) + z * cos(oblRad)
        val ra = atan2(yEq, xEq)
        val dec = atan2(zEq, hypot(xEq, yEq))
        return ra to dec
    }

    private fun equatorialToHorizontal(
        raRad: Double,
        decRad: Double,
        observer: GeoPoint,
        jd: Double,
        distanceMeters: Double,
    ): HorizontalCoordinate {
        val gmstRad = Sgp4Propagator.gmstRadians(jd)
        val lstRad = gmstRad + GeoMath.toRadians(observer.longitudeDeg)
        val haRad = lstRad - raRad

        val latRad = GeoMath.toRadians(observer.latitudeDeg)
        val sinAlt = (sin(decRad) * sin(latRad) + cos(decRad) * cos(latRad) * cos(haRad)).coerceIn(-1.0, 1.0)
        val altRad = asin(sinAlt)

        val yAz = -cos(decRad) * sin(haRad)
        val xAz = sin(decRad) * cos(latRad) - cos(decRad) * sin(latRad) * cos(haRad)
        val azDeg = GeoMath.normalizeAngle360(GeoMath.toDegrees(atan2(yAz, xAz)))

        return HorizontalCoordinate(
            azimuthDeg = azDeg,
            elevationDeg = GeoMath.toDegrees(altRad),
            slantRangeMeters = distanceMeters,
        )
    }
}
