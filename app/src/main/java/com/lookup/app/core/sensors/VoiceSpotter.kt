package com.lookup.app.core.sensors

import android.content.Context
import android.speech.tts.TextToSpeech
import com.lookup.app.core.math.UnitFormatter
import com.lookup.app.core.model.ProjectedSkyTarget
import com.lookup.app.core.model.SkyObject
import com.lookup.app.core.model.UnitSystem
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Eyes-free Android TextToSpeech Sky Spotter.
 * Announces newly locked aircraft, space stations, rocket launches, drones, and planets aloud
 * with smart per-target cooldown so sweeping the sky feels calm and informative.
 */
@Singleton
class VoiceSpotter @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private var tts: TextToSpeech? = null

    @Volatile
    private var isReady: Boolean = false

    private var lastSpokenId: String? = null
    private var lastSpokenMs: Long = 0L

    private fun ensureInitialized() {
        if (tts != null) return
        tts = TextToSpeech(context) { status ->
            if (status == TextToSpeech.SUCCESS) {
                tts?.language = Locale.US
                tts?.setSpeechRate(1.04f)
                isReady = true
            }
        }
    }

    fun announceIfNew(target: ProjectedSkyTarget, unitSystem: UnitSystem) {
        ensureInitialized()
        if (!isReady) return

        val nowMs = System.currentTimeMillis()
        val id = target.skyObject.id
        if (id == lastSpokenId && nowMs - lastSpokenMs < 25_000L) return
        if (nowMs - lastSpokenMs < 2_500L) return

        lastSpokenId = id
        lastSpokenMs = nowMs

        val phrase = buildPhrase(target, unitSystem)
        tts?.speak(phrase, TextToSpeech.QUEUE_FLUSH, null, id)
    }

    fun stop() {
        tts?.stop()
    }

    fun shutdown() {
        tts?.stop()
        tts?.shutdown()
        tts = null
        isReady = false
    }

    private fun buildPhrase(target: ProjectedSkyTarget, unitSystem: UnitSystem): String {
        val dist = UnitFormatter.formatDistance(target.horizontal.slantRangeMeters, unitSystem)
        return when (val obj = target.skyObject) {
            is SkyObject.Aircraft -> {
                val alt = UnitFormatter.formatAltitude(obj.position.altitudeMeters, obj.category, unitSystem)
                val modelPart = obj.aircraftModel?.let { ", $it" }.orEmpty()
                val routePart = if (!obj.originIata.isNullOrBlank() && !obj.destinationIata.isNullOrBlank()) {
                    ", from ${obj.originIata} to ${obj.destinationIata}"
                } else {
                    ""
                }
                "${obj.displayName}$modelPart$routePart, altitude $alt, distance $dist."
            }
            is SkyObject.Satellite -> {
                val alt = UnitFormatter.formatAltitude(obj.position.altitudeMeters, obj.category, unitSystem)
                val vis = if (obj.isSunlit) "sunlit and visible" else "in Earth's shadow"
                "${obj.displayName}, $alt high, $vis."
            }
            is SkyObject.RocketLaunch -> {
                val clk = UnitFormatter.formatMissionClock(obj.netEpochMs, System.currentTimeMillis())
                "${obj.providerName} ${obj.vehicleName} launch, ${obj.missionName}, $clk."
            }
            is SkyObject.Drone -> {
                "Drone Remote ID detected, ${obj.uaType}, $dist away."
            }
            is SkyObject.CelestialBody -> {
                if (obj.name == "Moon" || obj.name == "Sun") {
                    "The ${obj.name}."
                } else {
                    "${obj.name}, bright planet, not an aircraft."
                }
            }
        }
    }
}
