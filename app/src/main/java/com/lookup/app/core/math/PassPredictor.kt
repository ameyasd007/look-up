package com.lookup.app.core.math

import com.lookup.app.core.model.GeoPoint

data class SatellitePass(
    val satelliteName: String,
    val noradId: Int,
    val riseEpochMs: Long,
    val maxEpochMs: Long,
    val setEpochMs: Long,
    val riseAzimuthDeg: Double,
    val maxElevationDeg: Double,
    val setAzimuthDeg: Double,
    val isNakedEyeVisible: Boolean,
)

/**
 * Pure-Kotlin on-device pass predictor using SGP4 + offline solar twilight calculation.
 * Finds upcoming overhead passes (default next 48 hours) for space stations (ISS, Tiangong)
 * and bright satellites without needing any external pass-prediction API.
 */
object PassPredictor {

    fun predictPasses(
        observer: GeoPoint,
        satelliteName: String,
        elements: TleElements,
        startEpochMs: Long,
        horizonHours: Int = 48,
        minMaxElevationDeg: Double = 15.0,
        maxResults: Int = 6,
    ): List<SatellitePass> {
        val passes = mutableListOf<SatellitePass>()
        val stepMs = 30_000L // 30s coarse scan
        val endMs = startEpochMs + horizonHours * 3_600_000L

        var t = startEpochMs
        var inPass = false
        var riseMs = 0L
        var riseAz = 0.0
        var peakMs = 0L
        var peakEl = -90.0
        var lastAz = 0.0
        var anySunlit = false

        while (t <= endMs && passes.size < maxResults) {
            val state = Sgp4Propagator.propagate(elements, t)
            val horiz = GeoMath.toHorizontal(observer, state.position)
            val above = horiz.elevationDeg >= 10.0

            if (above && !inPass) {
                inPass = true
                riseMs = t
                riseAz = horiz.azimuthDeg
                peakMs = t
                peakEl = horiz.elevationDeg
                lastAz = horiz.azimuthDeg
                anySunlit = state.isSunlit
            } else if (above && inPass) {
                if (horiz.elevationDeg > peakEl) {
                    peakEl = horiz.elevationDeg
                    peakMs = t
                }
                if (state.isSunlit) anySunlit = true
                lastAz = horiz.azimuthDeg
            } else if (!above && inPass) {
                inPass = false
                if (peakEl >= minMaxElevationDeg) {
                    // Check if observer sky is dark (Sun below -5 deg) at peak pass time
                    val sunEl = CelestialEphemeris.computeAll(observer, peakMs)
                        .firstOrNull { it.id == "celestial_sun" }
                        ?.directHorizontal?.elevationDeg ?: 0.0
                    passes += SatellitePass(
                        satelliteName = satelliteName,
                        noradId = elements.noradId,
                        riseEpochMs = riseMs,
                        maxEpochMs = peakMs,
                        setEpochMs = t,
                        riseAzimuthDeg = riseAz,
                        maxElevationDeg = peakEl,
                        setAzimuthDeg = lastAz,
                        isNakedEyeVisible = anySunlit && sunEl < -5.0,
                    )
                }
            }
            t += stepMs
        }
        return passes
    }
}
