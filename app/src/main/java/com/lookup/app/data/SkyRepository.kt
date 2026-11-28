package com.lookup.app.data

import com.lookup.app.core.database.SightingEntity
import com.lookup.app.core.database.SkyCacheDao
import com.lookup.app.core.math.CelestialEphemeris
import com.lookup.app.core.math.DeadReckoning
import com.lookup.app.core.math.GeoMath
import com.lookup.app.core.math.PassPredictor
import com.lookup.app.core.math.SatellitePass
import com.lookup.app.core.math.Sgp4Propagator
import com.lookup.app.core.model.GeoPoint
import com.lookup.app.core.model.SkyObject
import com.lookup.app.core.model.TrajectoryPoint
import com.lookup.app.data.aviation.AviationProvider
import com.lookup.app.data.drone.DroneRemoteIdProvider
import com.lookup.app.data.simulator.VirtualSkySimulator
import com.lookup.app.data.space.LaunchProvider
import com.lookup.app.data.space.OrbitalProvider
import com.lookup.app.data.space.SpaceCrewMember
import com.lookup.app.data.space.SpaceCrewProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Unified repository coordinating all 5 sky categories (Aviation, Satellites, Rockets, Drones,
 * Celestial Bodies), Virtual Sky Simulator, 3D trajectory trails, SkyDex sightings,
 * live space station crew rosters, and on-device 48h pass predictions.
 */
@Singleton
class SkyRepository @Inject constructor(
    private val aviationProvider: AviationProvider,
    private val orbitalProvider: OrbitalProvider,
    private val launchProvider: LaunchProvider,
    private val crewProvider: SpaceCrewProvider,
    private val droneProvider: DroneRemoteIdProvider,
    private val simulator: VirtualSkySimulator,
    private val skyCacheDao: SkyCacheDao,
) {
    suspend fun syncOrbitalCatalog(force: Boolean = false) {
        orbitalProvider.ensureCatalogLoaded(force)
    }

    suspend fun fetchAviation(observer: GeoPoint, localAdsbUrl: String = ""): Result<List<SkyObject.Aircraft>> =
        aviationProvider.fetchNearbyAircraft(observer, localAdsbUrl = localAdsbUrl)

    suspend fun enrichAircraft(aircraft: SkyObject.Aircraft): SkyObject.Aircraft =
        aviationProvider.enrichAircraft(aircraft)

    suspend fun fetchLaunches(force: Boolean = false): List<SkyObject.RocketLaunch> =
        launchProvider.fetchUpcomingLaunches(force)

    suspend fun getStationCrew(stationName: String): List<SpaceCrewMember> =
        crewProvider.getCrewForStation(stationName)

    fun observeDrones(enabled: Boolean): Flow<List<SkyObject.Drone>> =
        droneProvider.observeNearbyDrones(enabled)

    fun hasBluetoothScanPermission(): Boolean = droneProvider.hasBluetoothScanPermission()

    // SkyDex Sighting Journal
    fun observeSightings(): Flow<List<SightingEntity>> = skyCacheDao.observeSightings()

    suspend fun logSighting(sighting: SightingEntity): Long = skyCacheDao.insertSighting(sighting)

    suspend fun deleteSighting(uid: Long) = skyCacheDao.deleteSighting(uid)

    /**
     * Computes upcoming ISS & Tiangong overhead passes over the next 48 hours on-device via SGP4.
     */
    suspend fun predictStationPasses(observer: GeoPoint, nowMs: Long): List<SatellitePass> =
        withContext(Dispatchers.Default) {
            val stations = listOf(25544 to "ISS (ZARYA)", 48274 to "CSS (TIANHE)")
            val passes = mutableListOf<SatellitePass>()
            for ((noradId, fallbackName) in stations) {
                val elements = orbitalProvider.findElements(noradId) ?: continue
                passes += PassPredictor.predictPasses(
                    observer = observer,
                    satelliteName = fallbackName,
                    elements = elements,
                    startEpochMs = nowMs,
                    horizonHours = 48,
                    minMaxElevationDeg = 15.0,
                    maxResults = 4,
                )
            }
            passes.sortedBy { it.riseEpochMs }
        }

    /**
     * Produces the unified real-time list of all sky objects at [nowMs] for 60 FPS projection.
     */
    fun assembleFrameObjects(
        observer: GeoPoint,
        nowMs: Long,
        simulatorEnabled: Boolean,
        liveAircraft: List<SkyObject.Aircraft>,
        liveLaunches: List<SkyObject.RocketLaunch>,
        liveDrones: List<SkyObject.Drone>,
    ): List<SkyObject> {
        if (simulatorEnabled) {
            return simulator.generateSky(observer, nowMs)
        }

        val combined = ArrayList<SkyObject>(liveAircraft.size + 48)
        for (ac in liveAircraft) {
            combined += DeadReckoning.extrapolateAircraft(ac, nowMs)
        }
        combined += orbitalProvider.propagateVisible(observer, nowMs)
        combined += liveLaunches
        for (drone in liveDrones) {
            combined += DeadReckoning.extrapolateDrone(drone, nowMs)
        }
        combined += CelestialEphemeris.computeAll(observer, nowMs)
        return combined
    }

    /**
     * Builds a 3D sky trajectory arc for any tracked or prominent target.
     */
    fun buildTrailFor(
        observer: GeoPoint,
        skyObject: SkyObject,
        nowMs: Long,
    ): List<TrajectoryPoint> = when (skyObject) {
        is SkyObject.Aircraft -> DeadReckoning.buildAircraftTrail(observer, skyObject)
        is SkyObject.RocketLaunch -> DeadReckoning.buildRocketLaunchArc(observer, skyObject)
        is SkyObject.Satellite -> {
            val elements = orbitalProvider.findElements(skyObject.noradId)
            if (elements != null) {
                Sgp4Propagator.buildOrbitalTrail(observer, elements, nowMs)
            } else {
                buildSimulatedSatelliteArc(observer, skyObject)
            }
        }
        else -> emptyList()
    }

    private fun buildSimulatedSatelliteArc(
        observer: GeoPoint,
        sat: SkyObject.Satellite,
    ): List<TrajectoryPoint> {
        val bearing = if (sat.id == "sim_iss") 132.0 else 38.0
        val revBearing = (bearing + 180.0) % 360.0
        val pts = mutableListOf<TrajectoryPoint>()
        for (step in -6..8) {
            val dist = kotlin.math.abs(step) * 7_600.0 * 10.0
            val brng = if (step < 0) revBearing else bearing
            val geo = if (step == 0) sat.position else GeoMath.destinationPoint(
                start = sat.position,
                bearingDeg = brng,
                distanceMeters = dist,
                altitudeMeters = sat.position.altitudeMeters,
            )
            val h = GeoMath.toHorizontal(observer, geo)
            if (h.elevationDeg > -8.0) {
                pts += TrajectoryPoint(h.azimuthDeg, h.elevationDeg, isPredicted = step > 0)
            }
        }
        return pts
    }
}
