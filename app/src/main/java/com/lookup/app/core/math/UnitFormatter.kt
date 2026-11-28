package com.lookup.app.core.math

import com.lookup.app.core.model.SkyCategory
import com.lookup.app.core.model.UnitSystem
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Formats altitude, distance, speed, vertical rate, and mission countdowns
 * respecting the user's Aviation / Metric / Imperial preference.
 */
object UnitFormatter {
    private const val METERS_TO_FEET = 3.2808399
    private const val MPS_TO_KNOTS = 1.9438445
    private const val MPS_TO_KMH = 3.6
    private const val MPS_TO_MPH = 2.2369363
    private const val METERS_TO_MILES = 0.0006213712
    private const val METERS_TO_NM = 0.0005399568

    fun formatAltitude(meters: Double, category: SkyCategory, unitSystem: UnitSystem): String {
        if (category == SkyCategory.SATELLITE || category == SkyCategory.ROCKET_LAUNCH) {
            return when (unitSystem) {
                UnitSystem.IMPERIAL -> "${"%.0f".format(meters * METERS_TO_MILES)} mi"
                UnitSystem.AVIATION, UnitSystem.METRIC -> "${"%.0f".format(meters / 1000.0)} km"
            }
        }
        return when (unitSystem) {
            UnitSystem.AVIATION, UnitSystem.IMPERIAL -> {
                val ft = (meters * METERS_TO_FEET).roundToInt()
                "%,d ft".format(ft)
            }
            UnitSystem.METRIC -> {
                if (meters >= 10_000.0) "${"%.1f".format(meters / 1000.0)} km"
                else "%,d m".format(meters.roundToInt())
            }
        }
    }

    fun formatSpeed(mps: Double, category: SkyCategory, unitSystem: UnitSystem): String {
        if (category == SkyCategory.SATELLITE) {
            val kmps = mps / 1000.0
            return when (unitSystem) {
                UnitSystem.IMPERIAL -> "${"%,.0f".format(mps * MPS_TO_MPH)} mph"
                UnitSystem.AVIATION, UnitSystem.METRIC -> "${"%.2f".format(kmps)} km/s"
            }
        }
        return when (unitSystem) {
            UnitSystem.AVIATION -> "${(mps * MPS_TO_KNOTS).roundToInt()} kts"
            UnitSystem.METRIC -> "${(mps * MPS_TO_KMH).roundToInt()} km/h"
            UnitSystem.IMPERIAL -> "${(mps * MPS_TO_MPH).roundToInt()} mph"
        }
    }

    fun formatDistance(meters: Double, unitSystem: UnitSystem): String {
        if (meters > 1_000_000_000.0) {
            val millionKm = meters / 1_000_000_000.0
            return "${"%.1f".format(millionKm)}M km"
        }
        return when (unitSystem) {
            UnitSystem.AVIATION -> {
                if (meters < 1852.0) "${meters.roundToInt()} m"
                else "${"%.1f".format(meters * METERS_TO_NM)} nm"
            }
            UnitSystem.METRIC -> {
                if (meters < 1000.0) "${meters.roundToInt()} m"
                else "${"%.1f".format(meters / 1000.0)} km"
            }
            UnitSystem.IMPERIAL -> {
                if (meters < 500.0) "${(meters * METERS_TO_FEET).roundToInt()} ft"
                else "${"%.1f".format(meters * METERS_TO_MILES)} mi"
            }
        }
    }

    fun formatVerticalRate(mps: Double, unitSystem: UnitSystem): String {
        val sign = when {
            mps > 0.3 -> "+"
            mps < -0.3 -> "-"
            else -> ""
        }
        return when (unitSystem) {
            UnitSystem.AVIATION, UnitSystem.IMPERIAL -> {
                val fpm = (abs(mps) * METERS_TO_FEET * 60.0).roundToInt()
                "$sign%,d fpm".format(fpm)
            }
            UnitSystem.METRIC -> "$sign${"%.1f".format(abs(mps))} m/s"
        }
    }

    fun formatMissionClock(netEpochMs: Long, nowMs: Long): String {
        val diffSec = (netEpochMs - nowMs) / 1000L
        val prefix = if (diffSec >= 0) "T-" else "T+"
        val total = abs(diffSec)
        val days = total / 86400
        val hours = (total % 86400) / 3600
        val mins = (total % 3600) / 60
        val secs = total % 60
        return if (days > 0) {
            "${prefix}${days}d ${"%02d".format(hours)}h ${"%02d".format(mins)}m"
        } else {
            "${prefix}${"%02d".format(hours)}:${"%02d".format(mins)}:${"%02d".format(secs)}"
        }
    }
}
