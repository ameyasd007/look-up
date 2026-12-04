package com.lookup.app.feature.sky

import android.content.Context
import android.graphics.Bitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lookup.app.core.database.SightingEntity
import com.lookup.app.core.math.CameraProjection
import com.lookup.app.core.math.GeoMath
import com.lookup.app.core.math.SatellitePass
import com.lookup.app.core.math.UnitFormatter
import com.lookup.app.core.model.ArRangePreset
import com.lookup.app.core.model.CalibrationOffset
import com.lookup.app.core.model.DeviceOrientation
import com.lookup.app.core.model.GeoPoint
import com.lookup.app.core.model.HorizontalCoordinate
import com.lookup.app.core.model.ProjectedSkyTarget
import com.lookup.app.core.model.SkyCategory
import com.lookup.app.core.model.SkyCluster
import com.lookup.app.core.model.SkyObject
import com.lookup.app.core.model.SkyViewMode
import com.lookup.app.core.model.UnitSystem
import com.lookup.app.core.sensors.LocationEngine
import com.lookup.app.core.sensors.OrientationEngine
import com.lookup.app.core.sensors.PreferencesStore
import com.lookup.app.core.sensors.UserSettings
import com.lookup.app.core.sensors.VoiceSpotter
import com.lookup.app.data.SkyRepository
import com.lookup.app.data.space.SpaceCrewMember
import com.lookup.app.data.weather.SkyWeatherConditions
import com.lookup.app.data.weather.SkyWeatherProvider
import com.lookup.app.feature.skydex.SkyPostcardGenerator
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject
import kotlin.math.roundToInt

data class HeadsUpAlert(
    val target: ProjectedSkyTarget,
    val title: String,
)

data class SkyUiState(
    val viewMode: SkyViewMode = SkyViewMode.VIRTUAL_DOME,
    val observer: GeoPoint = LocationEngine.DEFAULT_FALLBACK_LOCATION,
    val isLiveGps: Boolean = false,
    val orientation: DeviceOrientation = DeviceOrientation(azimuthDeg = 35.0, pitchDeg = 28.0),
    val projectedTargets: List<ProjectedSkyTarget> = emptyList(),
    val hudClusters: List<SkyCluster> = emptyList(),
    val selectedClusterTargetIds: List<String> = emptyList(),
    val lockedTarget: ProjectedSkyTarget? = null,
    val headsUpAlert: HeadsUpAlert? = null,
    val skyWeather: SkyWeatherConditions? = null,
    val trackedTargetId: String? = null,
    val selectedTargetId: String? = null,
    val selectedStationCrew: List<SpaceCrewMember> = emptyList(),
    val countsByCategory: Map<SkyCategory, Int> = emptyMap(),
    val calibrationTargets: List<SkyObject.CelestialBody> = emptyList(),
    val sightings: List<SightingEntity> = emptyList(),
    val upcomingPasses: List<SatellitePass> = emptyList(),
    val upcomingLaunches: List<SkyObject.RocketLaunch> = emptyList(),
    val opticalSnapHint: OpticalSnapHint? = null,
    val showRewindBar: Boolean = false,
    val rewindOffsetSeconds: Int = 0,
    val statusBanner: String? = null,
    val lastSavedPostcardUri: String? = null,
    val isOffline: Boolean = false,
    val isLowLightSky: Boolean = false,
    val isLoadingFeed: Boolean = true,
    val hasOrientationSensors: Boolean = true,
    val settings: UserSettings = UserSettings(),
    val showCalibrationSheet: Boolean = false,
    val showSettingsSheet: Boolean = false,
    val showSkyDexSheet: Boolean = false,
    val showScheduleSheet: Boolean = false,
    val showSearchSheet: Boolean = false,
) {
    val selectedTarget: ProjectedSkyTarget?
        get() = selectedTargetId?.let { id -> projectedTargets.firstOrNull { it.skyObject.id == id } }

    val selectedClusterTargets: List<ProjectedSkyTarget>
        get() = if (selectedClusterTargetIds.isEmpty()) {
            emptyList()
        } else {
            val idSet = selectedClusterTargetIds.toSet()
            projectedTargets
                .filter { it.skyObject.id in idSet }
                .sortedBy { it.horizontal.slantRangeMeters }
        }
}

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class SkyViewModel @Inject constructor(
    @ApplicationContext private val appContext: Context,
    private val repository: SkyRepository,
    private val orientationEngine: OrientationEngine,
    private val locationEngine: LocationEngine,
    private val preferencesStore: PreferencesStore,
    private val voiceSpotter: VoiceSpotter,
    private val skyWeatherProvider: SkyWeatherProvider,
) : ViewModel() {

    private val dismissedAlertIds = mutableSetOf<String>()

    private val _uiState = MutableStateFlow(
        SkyUiState(hasOrientationSensors = orientationEngine.hasOrientationSensors()),
    )
    val uiState: StateFlow<SkyUiState> = _uiState.asStateFlow()

    private val rewindBuffer = SkyRewindBuffer()

    @Volatile
    private var viewportWidthPx: Float = 1080f

    @Volatile
    private var viewportHeightPx: Float = 2200f

    @Volatile
    private var screenDensity: Float = 3f

    @Volatile
    private var arHorizontalFovDeg: Double = 56.0

    @Volatile
    private var arVerticalFovDeg: Double = 72.0

    @Volatile
    private var hardwareOrientation: DeviceOrientation = DeviceOrientation(azimuthDeg = 35.0, pitchDeg = 28.0)

    @Volatile
    private var virtualOrientation: DeviceOrientation = DeviceOrientation(azimuthDeg = 35.0, pitchDeg = 28.0)

    @Volatile
    private var liveAircraft: List<SkyObject.Aircraft> = emptyList()

    @Volatile
    private var liveLaunches: List<SkyObject.RocketLaunch> = emptyList()

    @Volatile
    private var liveDrones: List<SkyObject.Drone> = emptyList()

    init {
        // 1. Observe persisted settings
        viewModelScope.launch {
            preferencesStore.settingsFlow.collect { settings ->
                _uiState.update { it.copy(settings = settings) }
            }
        }

        // 2. Observe SkyDex sightings
        viewModelScope.launch {
            repository.observeSightings().collect { sightings ->
                _uiState.update { it.copy(sightings = sightings) }
            }
        }

        // 3. Observe GPS observer location
        viewModelScope.launch {
            locationEngine.observeLocation().collect { snap ->
                _uiState.update {
                    it.copy(observer = snap.point, isLiveGps = snap.isLiveGps)
                }
            }
        }

        // 4. Observe fused hardware orientation
        viewModelScope.launch {
            orientationEngine.observeOrientation(
                locationProvider = { _uiState.value.observer },
                calibrationProvider = { _uiState.value.settings.calibration },
            ).collect { orient ->
                hardwareOrientation = orient
            }
        }

        // 5. Observe optional local BLE Drone Remote ID scanner
        viewModelScope.launch {
            preferencesStore.settingsFlow
                .map { it.droneScanEnabled }
                .distinctUntilChanged()
                .flatMapLatest { enabled -> repository.observeDrones(enabled) }
                .collect { drones ->
                    liveDrones = drones
                }
        }

        // 6. Initial space catalog, rocket launches, weather & 48h station pass predictions
        viewModelScope.launch {
            repository.syncOrbitalCatalog()
            liveLaunches = repository.fetchLaunches()
            val obs = _uiState.value.observer
            val passes = repository.predictStationPasses(obs, System.currentTimeMillis())
            val weather = skyWeatherProvider.fetchSkyConditions(obs)
            _uiState.update {
                it.copy(
                    upcomingPasses = passes,
                    upcomingLaunches = liveLaunches,
                    skyWeather = weather,
                )
            }
        }

        // 7. Periodic live ADS-B aviation polling (every 8 seconds)
        viewModelScope.launch {
            while (isActive) {
                val state = _uiState.value
                if (!state.settings.simulatorEnabled) {
                    val result = repository.fetchAviation(state.observer, state.settings.localAdsbUrl)
                    if (result.isSuccess) {
                        liveAircraft = result.getOrDefault(emptyList())
                        _uiState.update { it.copy(isOffline = false, isLoadingFeed = false) }
                    } else {
                        _uiState.update { it.copy(isOffline = true, isLoadingFeed = false) }
                    }
                } else {
                    _uiState.update { it.copy(isOffline = false, isLoadingFeed = false) }
                }
                delay(8_000L)
            }
        }

        // 8. 30 FPS real-time spatial projection loop + Sky Rewind recording
        viewModelScope.launch {
            while (isActive) {
                computeAndPublishFrame()
                delay(33L)
            }
        }
    }

    private fun computeAndPublishFrame() {
        val current = _uiState.value
        val realNowMs = System.currentTimeMillis()
        val settings = current.settings
        val useVirtualOrientation = settings.simulatorEnabled || !current.hasOrientationSensors
        val activeOrientation = if (useVirtualOrientation) virtualOrientation else hardwareOrientation

        val isRewinding = current.showRewindBar && current.rewindOffsetSeconds > 0
        val effectiveNowMs = if (isRewinding) {
            realNowMs - current.rewindOffsetSeconds * 1000L
        } else {
            realNowMs
        }

        val liveObjects = repository.assembleFrameObjects(
            observer = current.observer,
            nowMs = realNowMs,
            simulatorEnabled = settings.simulatorEnabled,
            liveAircraft = liveAircraft,
            liveLaunches = liveLaunches,
            liveDrones = liveDrones,
        )

        // Always record live sky snapshots into 15-minute Sky Rewind ring buffer
        if (!settings.simulatorEnabled) {
            rewindBuffer.record(realNowMs, liveObjects)
        }

        val allObjects = when {
            !isRewinding -> liveObjects
            settings.simulatorEnabled -> repository.assembleFrameObjects(
                observer = current.observer,
                nowMs = effectiveNowMs,
                simulatorEnabled = true,
                liveAircraft = emptyList(),
                liveLaunches = emptyList(),
                liveDrones = emptyList(),
            )
            else -> rewindBuffer.frameAtOffsetSeconds(realNowMs, current.rewindOffsetSeconds)?.objects
                ?: liveObjects
        }

        val sunElevation = allObjects
            .filterIsInstance<SkyObject.CelestialBody>()
            .firstOrNull { it.id == "celestial_sun" }
            ?.directHorizontal?.elevationDeg ?: 15.0
        val isLowLight = sunElevation < -4.0

        val calibrationBodies = allObjects
            .filterIsInstance<SkyObject.CelestialBody>()
            .filter { it.isCalibrationTarget && it.directHorizontal.elevationDeg > 2.0 }

        val counts = mutableMapOf<SkyCategory, Int>()
        val hFov = if (current.viewMode == SkyViewMode.AR_CAMERA) arHorizontalFovDeg else 72.0
        val vFov = if (current.viewMode == SkyViewMode.AR_CAMERA) arVerticalFovDeg else 96.0

        val rawProjected = ArrayList<ProjectedSkyTarget>(allObjects.size)
        val isSpatialView = current.viewMode != SkyViewMode.RADAR_MAP
        val maxAircraftRangeMeters = if (isSpatialView) settings.arRangePreset.maxRangeMeters else null

        for (obj in allObjects) {
            val isTracked = obj.id == current.trackedTargetId

            // Filter parked / taxiing airport ground traffic when enabled
            if (obj is SkyObject.Aircraft && settings.hideGroundAircraft && !isTracked) {
                val isGroundLike = obj.onGround ||
                    (obj.position.altitudeMeters < 45.0 && obj.groundSpeedMps < 20.0)
                if (isGroundLike) continue
            }

            val horiz = computeHorizontal(current.observer, obj) ?: continue

            // Apply AR / Dome distance cap to aircraft (Radar mode keeps full 75 nm sweep)
            if (obj is SkyObject.Aircraft && maxAircraftRangeMeters != null && !isTracked) {
                if (horiz.slantRangeMeters > maxAircraftRangeMeters) continue
            }

            val minEl = when (obj) {
                is SkyObject.RocketLaunch -> -15.0
                is SkyObject.Satellite -> -5.0
                is SkyObject.Aircraft -> if (isSpatialView && settings.hideGroundAircraft) 0.0 else -2.0
                else -> -2.0
            }
            if (horiz.elevationDeg < minEl && !isTracked) continue

            counts[obj.category] = (counts[obj.category] ?: 0) + 1
            if (obj.category !in settings.enabledCategories && !isTracked) continue

            val proj = CameraProjection.projectToScreen(
                targetAzimuthDeg = horiz.azimuthDeg,
                targetElevationDeg = horiz.elevationDeg,
                orientation = activeOrientation,
                horizontalFovDeg = hFov,
                verticalFovDeg = vFov,
                viewportWidthPx = viewportWidthPx,
                viewportHeightPx = viewportHeightPx,
            )

            val angularDist = GeoMath.angularSeparationDeg(
                az1Deg = activeOrientation.azimuthDeg,
                el1Deg = activeOrientation.pitchDeg,
                az2Deg = horiz.azimuthDeg,
                el2Deg = horiz.elevationDeg,
            )

            rawProjected += ProjectedSkyTarget(
                skyObject = obj,
                horizontal = horiz,
                screenX = proj.x,
                screenY = proj.y,
                isOnScreen = proj.isOnScreen,
                angularDistanceFromCenterDeg = angularDist,
            )
        }

        val autoLocked = rawProjected
            .filter { it.isOnScreen && it.angularDistanceFromCenterDeg <= 14.0 }
            .minByOrNull { it.angularDistanceFromCenterDeg }

        val withTrails = if (settings.showTrails) {
            rawProjected.map { target ->
                val shouldDrawTrail = target.skyObject.id == autoLocked?.skyObject?.id ||
                    target.skyObject.id == current.trackedTargetId ||
                    target.skyObject.id == current.selectedTargetId ||
                    target.skyObject is SkyObject.RocketLaunch ||
                    (target.skyObject is SkyObject.Satellite && target.isOnScreen &&
                        target.skyObject.noradId in setOf(25544, 48274))
                if (shouldDrawTrail) {
                    target.copy(trail = repository.buildTrailFor(current.observer, target.skyObject, effectiveNowMs))
                } else {
                    target
                }
            }
        } else {
            rawProjected
        }

        val layout = CameraProjection.layoutHudLabels(
            targets = withTrails,
            lockedTargetId = autoLocked?.skyObject?.id,
            trackedTargetId = current.trackedTargetId,
            density = screenDensity,
            viewportWidthPx = viewportWidthPx,
            viewportHeightPx = viewportHeightPx,
            maxFullCards = 6,
        )
        val decluttered = layout.targets
        val finalLocked = autoLocked?.let { locked ->
            decluttered.firstOrNull { it.skyObject.id == locked.skyObject.id }
        }

        if (finalLocked != null && settings.voiceSpotterEnabled) {
            voiceSpotter.announceIfNew(finalLocked, settings.unitSystem)
        }

        // Expire stale optical CV hints (> 600ms)
        val validSnap = current.opticalSnapHint?.takeIf { realNowMs - it.timestampMs < 600L }

        val headsUp = detectHeadsUpAlert(decluttered, realNowMs, current.trackedTargetId)

        _uiState.update {
            it.copy(
                orientation = activeOrientation,
                projectedTargets = decluttered,
                hudClusters = layout.clusters,
                lockedTarget = finalLocked,
                headsUpAlert = headsUp,
                countsByCategory = counts,
                calibrationTargets = calibrationBodies,
                isLowLightSky = isLowLight,
                opticalSnapHint = validSnap,
            )
        }
    }

    private fun detectHeadsUpAlert(
        targets: List<ProjectedSkyTarget>,
        nowMs: Long,
        trackedId: String?,
    ): HeadsUpAlert? {
        for (t in targets) {
            val obj = t.skyObject
            if (obj.id == trackedId || obj.id in dismissedAlertIds) continue
            when (obj) {
                is SkyObject.RocketLaunch -> {
                    val deltaMs = obj.netEpochMs - nowMs
                    if (deltaMs in -900_000L..300_000L) {
                        return HeadsUpAlert(t, "HEADS UP · ${obj.vehicleName} LAUNCHING · TAP TO TRACK")
                    }
                }
                is SkyObject.Satellite -> {
                    if (obj.noradId in setOf(25544, 48274) && t.horizontal.elevationDeg >= 10.0) {
                        return HeadsUpAlert(
                            t,
                            "HEADS UP · ${obj.displayName} OVERHEAD (EL ${t.horizontal.elevationDeg.roundToInt()}°) · TRACK",
                        )
                    }
                }
                is SkyObject.Aircraft -> {
                    val isRare = obj.aircraftKind == com.lookup.app.core.model.AircraftKind.MILITARY ||
                        obj.aircraftKind == com.lookup.app.core.model.AircraftKind.HELICOPTER
                    if (isRare && t.horizontal.slantRangeMeters < 5_000.0 && t.horizontal.elevationDeg > 5.0) {
                        return HeadsUpAlert(
                            t,
                            "HEADS UP · ${obj.displayName} (${obj.aircraftKind.label}) NEARBY · TRACK",
                        )
                    }
                }
                else -> Unit
            }
        }
        return null
    }

    fun dismissHeadsUpAlert(targetId: String) {
        dismissedAlertIds += targetId
        _uiState.update { it.copy(headsUpAlert = null) }
    }

    private fun computeHorizontal(observer: GeoPoint, obj: SkyObject): HorizontalCoordinate? = when (obj) {
        is SkyObject.CelestialBody -> obj.directHorizontal
        else -> obj.position?.let { GeoMath.toHorizontal(observer, it, applyAtmosphericRefraction = true) }
    }

    fun setViewMode(mode: SkyViewMode) {
        _uiState.update { it.copy(viewMode = mode) }
    }

    fun updateViewport(widthPx: Float, heightPx: Float, density: Float = screenDensity) {
        if (widthPx > 0f && heightPx > 0f) {
            viewportWidthPx = widthPx
            viewportHeightPx = heightPx
        }
        if (density > 0f) {
            screenDensity = density
        }
    }

    fun selectCluster(cluster: SkyCluster) {
        _uiState.update {
            it.copy(selectedClusterTargetIds = cluster.targets.map { t -> t.skyObject.id })
        }
    }

    fun dismissClusterSheet() {
        _uiState.update { it.copy(selectedClusterTargetIds = emptyList()) }
    }

    fun updateCameraFov(hFovDeg: Double, vFovDeg: Double) {
        arHorizontalFovDeg = hFovDeg.coerceIn(12.0, 110.0)
        arVerticalFovDeg = vFovDeg.coerceIn(16.0, 125.0)
    }

    fun updateOpticalSnapHint(hint: OpticalSnapHint?) {
        _uiState.update { it.copy(opticalSnapHint = hint) }
    }

    fun panVirtualOrientation(deltaAzDeg: Double, deltaPitchDeg: Double) {
        val current = virtualOrientation
        virtualOrientation = current.copy(
            azimuthDeg = GeoMath.normalizeAngle360(current.azimuthDeg + deltaAzDeg),
            pitchDeg = (current.pitchDeg + deltaPitchDeg).coerceIn(-25.0, 88.0),
            timestampMs = System.currentTimeMillis(),
        )
    }

    fun selectTarget(target: ProjectedSkyTarget) {
        _uiState.update { it.copy(selectedTargetId = target.skyObject.id, selectedStationCrew = emptyList()) }
        val obj = target.skyObject
        if (obj is SkyObject.Aircraft && !_uiState.value.settings.simulatorEnabled) {
            viewModelScope.launch {
                val enriched = repository.enrichAircraft(obj)
                liveAircraft = liveAircraft.map { if (it.id == enriched.id) enriched else it }
            }
        } else if (obj is SkyObject.Satellite) {
            viewModelScope.launch {
                val crew = repository.getStationCrew(obj.name)
                _uiState.update { it.copy(selectedStationCrew = crew) }
            }
        }
    }

    fun dismissTargetSheet() {
        _uiState.update { it.copy(selectedTargetId = null, selectedStationCrew = emptyList()) }
    }

    fun toggleTrackTarget(targetId: String) {
        _uiState.update {
            it.copy(trackedTargetId = if (it.trackedTargetId == targetId) null else targetId)
        }
    }

    fun logSighting(target: ProjectedSkyTarget, postcardUri: String? = null) {
        val state = _uiState.value
        val obj = target.skyObject
        val altText = obj.position?.let {
            UnitFormatter.formatAltitude(it.altitudeMeters, obj.category, state.settings.unitSystem)
        } ?: "Celestial"
        val spdText = when (obj) {
            is SkyObject.Aircraft -> UnitFormatter.formatSpeed(obj.groundSpeedMps, obj.category, state.settings.unitSystem)
            is SkyObject.Satellite -> UnitFormatter.formatSpeed(obj.velocityKmPerSec * 1000.0, obj.category, state.settings.unitSystem)
            is SkyObject.Drone -> UnitFormatter.formatSpeed(obj.groundSpeedMps, obj.category, state.settings.unitSystem)
            else -> ""
        }
        val bearingText = "${target.horizontal.azimuthDeg.roundToInt()}° ${GeoMath.cardinalDirection(target.horizontal.azimuthDeg)}"

        viewModelScope.launch {
            repository.logSighting(
                SightingEntity(
                    objectId = obj.id,
                    displayName = obj.displayName,
                    subtitle = obj.subtitle,
                    categoryName = obj.category.name,
                    altitudeText = altText,
                    speedText = spdText,
                    bearingText = bearingText,
                    elevationDeg = target.horizontal.elevationDeg,
                    wasNightMode = state.settings.nightVisionEnabled,
                    postcardUri = postcardUri,
                    loggedAtMs = System.currentTimeMillis(),
                ),
            )
            showBanner(
                message = if (postcardUri != null) "Saved Sky Postcard · ${obj.displayName}" else "Logged ${obj.displayName} to SkyDex!",
                postcardUri = postcardUri,
            )
        }
    }

    fun savePostcard(target: ProjectedSkyTarget, backgroundPhoto: Bitmap? = null) {
        val state = _uiState.value
        viewModelScope.launch {
            val uri = withContext(Dispatchers.IO) {
                SkyPostcardGenerator.savePostcard(
                    context = appContext,
                    target = target,
                    unitSystem = state.settings.unitSystem,
                    nightVision = state.settings.nightVisionEnabled,
                    backgroundPhoto = backgroundPhoto,
                )
            }
            if (uri != null) {
                logSighting(target, postcardUri = uri)
            } else {
                showBanner("Could not save postcard image")
            }
        }
    }

    fun openSearchSheet(show: Boolean) {
        _uiState.update { it.copy(showSearchSheet = show) }
    }

    fun trackAndLocate(target: ProjectedSkyTarget) {
        _uiState.update {
            it.copy(
                trackedTargetId = target.skyObject.id,
                viewMode = if (it.viewMode == SkyViewMode.RADAR_MAP) SkyViewMode.VIRTUAL_DOME else it.viewMode,
            )
        }
        showBanner("Tracking ${target.skyObject.displayName} — follow edge arrow")
    }

    /**
     * Cycles smoothly through the highest-elevation / highest-priority sky objects overhead
     * and locks Off-Screen Edge Guide Arrows onto the next target.
     */
    fun cycleNextOverheadTarget() {
        val current = _uiState.value
        val candidates = current.projectedTargets
            .filter { it.horizontal.elevationDeg > 2.0 }
            .sortedWith(
                compareByDescending<ProjectedSkyTarget> { it.skyObject is SkyObject.RocketLaunch }
                    .thenByDescending {
                        it.skyObject is SkyObject.Satellite && it.skyObject.noradId in setOf(25544, 48274)
                    }
                    .thenByDescending { it.horizontal.elevationDeg },
            )
        if (candidates.isEmpty()) {
            showBanner("No sky targets above horizon yet")
            return
        }
        val currentIdx = candidates.indexOfFirst { it.skyObject.id == current.trackedTargetId }
        val next = candidates[(currentIdx + 1) % candidates.size]
        trackAndLocate(next)
    }

    fun deleteSighting(uid: Long) {
        viewModelScope.launch { repository.deleteSighting(uid) }
    }

    fun toggleRewindBar() {
        _uiState.update {
            val next = !it.showRewindBar
            it.copy(showRewindBar = next, rewindOffsetSeconds = if (next) it.rewindOffsetSeconds else 0)
        }
    }

    fun setRewindOffsetSeconds(seconds: Int) {
        _uiState.update { it.copy(rewindOffsetSeconds = seconds.coerceIn(0, 900)) }
    }

    fun openCalibrationSheet(show: Boolean) {
        _uiState.update { it.copy(showCalibrationSheet = show) }
    }

    fun openSettingsSheet(show: Boolean) {
        _uiState.update { it.copy(showSettingsSheet = show) }
    }

    fun openSkyDexSheet(show: Boolean) {
        _uiState.update { it.copy(showSkyDexSheet = show) }
    }

    fun openScheduleSheet(show: Boolean) {
        _uiState.update { it.copy(showScheduleSheet = show) }
        if (show) {
            viewModelScope.launch {
                val passes = repository.predictStationPasses(_uiState.value.observer, System.currentTimeMillis())
                _uiState.update { it.copy(upcomingPasses = passes, upcomingLaunches = liveLaunches) }
            }
        }
    }

    fun calibrateToCelestialBody(body: SkyObject.CelestialBody) {
        val current = _uiState.value
        val existing = current.settings.calibration
        val rawAz = GeoMath.normalizeAngle360(current.orientation.azimuthDeg - existing.azimuthOffsetDeg)
        val rawPitch = current.orientation.pitchDeg - existing.pitchOffsetDeg

        val newAzOffset = GeoMath.normalizeAngleSigned180(body.directHorizontal.azimuthDeg - rawAz)
        val newPitchOffset = (body.directHorizontal.elevationDeg - rawPitch).coerceIn(-30.0, 30.0)

        viewModelScope.launch {
            preferencesStore.updateCalibration(
                CalibrationOffset(
                    azimuthOffsetDeg = newAzOffset,
                    pitchOffsetDeg = newPitchOffset,
                    calibratedWithBody = body.name,
                    calibratedAtMs = System.currentTimeMillis(),
                ),
            )
            showBanner("Compass locked to ${body.name}!")
        }
    }

    fun nudgeAzimuth(deltaDeg: Double) {
        val existing = _uiState.value.settings.calibration
        val updated = existing.copy(
            azimuthOffsetDeg = GeoMath.normalizeAngleSigned180(existing.azimuthOffsetDeg + deltaDeg),
            calibratedWithBody = "Manual Nudge",
            calibratedAtMs = System.currentTimeMillis(),
        )
        viewModelScope.launch { preferencesStore.updateCalibration(updated) }
    }

    fun resetCalibration() {
        viewModelScope.launch { preferencesStore.updateCalibration(CalibrationOffset()) }
    }

    fun toggleCategory(category: SkyCategory) {
        viewModelScope.launch { preferencesStore.toggleCategory(category) }
    }

    fun setUnitSystem(unitSystem: UnitSystem) {
        viewModelScope.launch { preferencesStore.setUnitSystem(unitSystem) }
    }

    fun setArRangePreset(preset: ArRangePreset) {
        viewModelScope.launch { preferencesStore.setArRangePreset(preset) }
    }

    fun cycleArRangePreset() {
        val next = _uiState.value.settings.arRangePreset.next()
        viewModelScope.launch { preferencesStore.setArRangePreset(next) }
        showBanner("AR Range: ${next.label}")
    }

    fun setHideGroundAircraft(hide: Boolean) {
        viewModelScope.launch { preferencesStore.setHideGroundAircraft(hide) }
    }

    fun setSimulatorEnabled(enabled: Boolean) {
        viewModelScope.launch { preferencesStore.setSimulatorEnabled(enabled) }
    }

    fun setDroneScanEnabled(enabled: Boolean) {
        viewModelScope.launch { preferencesStore.setDroneScanEnabled(enabled) }
    }

    fun setShowTrails(show: Boolean) {
        viewModelScope.launch { preferencesStore.setShowTrails(show) }
    }

    fun setShowEdgeArrows(show: Boolean) {
        viewModelScope.launch { preferencesStore.setShowEdgeArrows(show) }
    }

    fun setNightVisionEnabled(enabled: Boolean) {
        viewModelScope.launch { preferencesStore.setNightVisionEnabled(enabled) }
    }

    fun setOpticalSnapEnabled(enabled: Boolean) {
        viewModelScope.launch { preferencesStore.setOpticalSnapEnabled(enabled) }
    }

    fun setVoiceSpotterEnabled(enabled: Boolean) {
        if (!enabled) voiceSpotter.stop()
        viewModelScope.launch { preferencesStore.setVoiceSpotterEnabled(enabled) }
    }

    fun setLocalAdsbUrl(url: String) {
        viewModelScope.launch { preferencesStore.setLocalAdsbUrl(url) }
    }

    fun refreshFeeds() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingFeed = true) }
            repository.syncOrbitalCatalog(force = true)
            liveLaunches = repository.fetchLaunches(force = true)
            val passes = repository.predictStationPasses(_uiState.value.observer, System.currentTimeMillis())
            val res = repository.fetchAviation(_uiState.value.observer, _uiState.value.settings.localAdsbUrl)
            if (res.isSuccess) {
                liveAircraft = res.getOrDefault(emptyList())
                _uiState.update {
                    it.copy(
                        isOffline = false,
                        isLoadingFeed = false,
                        upcomingPasses = passes,
                        upcomingLaunches = liveLaunches,
                    )
                }
            } else {
                _uiState.update {
                    it.copy(
                        isOffline = true,
                        isLoadingFeed = false,
                        upcomingPasses = passes,
                        upcomingLaunches = liveLaunches,
                    )
                }
            }
        }
    }

    private fun showBanner(message: String, postcardUri: String? = null) {
        viewModelScope.launch {
            _uiState.update { it.copy(statusBanner = message, lastSavedPostcardUri = postcardUri) }
            delay(if (postcardUri != null) 5_000L else 2_600L)
            _uiState.update {
                if (it.statusBanner == message) it.copy(statusBanner = null, lastSavedPostcardUri = null) else it
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        voiceSpotter.shutdown()
    }

    fun hasLocationPermission(): Boolean = locationEngine.hasLocationPermission()
    fun hasBluetoothScanPermission(): Boolean = repository.hasBluetoothScanPermission()
}
