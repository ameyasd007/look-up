package com.lookup.app.core.sensors

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.lookup.app.core.model.ArRangePreset
import com.lookup.app.core.model.CalibrationOffset
import com.lookup.app.core.model.SkyCategory
import com.lookup.app.core.model.UnitSystem
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

private val Context.lookUpDataStore: DataStore<Preferences> by preferencesDataStore(name = "lookup_prefs")

data class UserSettings(
    val unitSystem: UnitSystem = UnitSystem.AVIATION,
    val enabledCategories: Set<SkyCategory> = SkyCategory.entries.toSet(),
    val arRangePreset: ArRangePreset = ArRangePreset.LOCAL,
    val hideGroundAircraft: Boolean = true,
    val simulatorEnabled: Boolean = false,
    val droneScanEnabled: Boolean = false,
    val showTrails: Boolean = true,
    val showEdgeArrows: Boolean = true,
    val nightVisionEnabled: Boolean = false,
    val opticalSnapEnabled: Boolean = true,
    val voiceSpotterEnabled: Boolean = false,
    val localAdsbUrl: String = "",
    val calibration: CalibrationOffset = CalibrationOffset(),
)

@Singleton
class PreferencesStore @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private object Keys {
        val UNIT_SYSTEM = stringPreferencesKey("unit_system")
        val ENABLED_CATEGORIES = stringSetPreferencesKey("enabled_categories")
        val AR_RANGE_PRESET = stringPreferencesKey("ar_range_preset")
        val HIDE_GROUND_AIRCRAFT = booleanPreferencesKey("hide_ground_aircraft")
        val SIMULATOR_ENABLED = booleanPreferencesKey("simulator_enabled")
        val DRONE_SCAN_ENABLED = booleanPreferencesKey("drone_scan_enabled")
        val SHOW_TRAILS = booleanPreferencesKey("show_trails")
        val SHOW_EDGE_ARROWS = booleanPreferencesKey("show_edge_arrows")
        val NIGHT_VISION = booleanPreferencesKey("night_vision")
        val OPTICAL_SNAP = booleanPreferencesKey("optical_snap")
        val VOICE_SPOTTER = booleanPreferencesKey("voice_spotter")
        val LOCAL_ADSB_URL = stringPreferencesKey("local_adsb_url")
        val CAL_AZ_OFFSET = doublePreferencesKey("cal_az_offset")
        val CAL_PITCH_OFFSET = doublePreferencesKey("cal_pitch_offset")
        val CAL_BODY = stringPreferencesKey("cal_body")
        val CAL_TIME = longPreferencesKey("cal_time")
    }

    val settingsFlow: Flow<UserSettings> = context.lookUpDataStore.data.map { prefs ->
        val unitName = prefs[Keys.UNIT_SYSTEM]
        val unitSystem = UnitSystem.entries.firstOrNull { it.name == unitName } ?: UnitSystem.AVIATION
        val rangeName = prefs[Keys.AR_RANGE_PRESET]
        val arRangePreset = ArRangePreset.entries.firstOrNull { it.name == rangeName } ?: ArRangePreset.LOCAL
        val catNames = prefs[Keys.ENABLED_CATEGORIES]
        val categories = if (catNames == null) {
            SkyCategory.entries.toSet()
        } else {
            catNames.mapNotNull { n -> SkyCategory.entries.firstOrNull { it.name == n } }.toSet()
        }
        UserSettings(
            unitSystem = unitSystem,
            enabledCategories = categories,
            arRangePreset = arRangePreset,
            hideGroundAircraft = prefs[Keys.HIDE_GROUND_AIRCRAFT] ?: true,
            simulatorEnabled = prefs[Keys.SIMULATOR_ENABLED] ?: false,
            droneScanEnabled = prefs[Keys.DRONE_SCAN_ENABLED] ?: false,
            showTrails = prefs[Keys.SHOW_TRAILS] ?: true,
            showEdgeArrows = prefs[Keys.SHOW_EDGE_ARROWS] ?: true,
            nightVisionEnabled = prefs[Keys.NIGHT_VISION] ?: false,
            opticalSnapEnabled = prefs[Keys.OPTICAL_SNAP] ?: true,
            voiceSpotterEnabled = prefs[Keys.VOICE_SPOTTER] ?: false,
            localAdsbUrl = prefs[Keys.LOCAL_ADSB_URL] ?: "",
            calibration = CalibrationOffset(
                azimuthOffsetDeg = prefs[Keys.CAL_AZ_OFFSET] ?: 0.0,
                pitchOffsetDeg = prefs[Keys.CAL_PITCH_OFFSET] ?: 0.0,
                calibratedWithBody = prefs[Keys.CAL_BODY],
                calibratedAtMs = prefs[Keys.CAL_TIME] ?: 0L,
            ),
        )
    }

    suspend fun setUnitSystem(unitSystem: UnitSystem) {
        context.lookUpDataStore.edit { it[Keys.UNIT_SYSTEM] = unitSystem.name }
    }

    suspend fun setArRangePreset(preset: ArRangePreset) {
        context.lookUpDataStore.edit { it[Keys.AR_RANGE_PRESET] = preset.name }
    }

    suspend fun setHideGroundAircraft(hide: Boolean) {
        context.lookUpDataStore.edit { it[Keys.HIDE_GROUND_AIRCRAFT] = hide }
    }

    suspend fun toggleCategory(category: SkyCategory) {
        context.lookUpDataStore.edit { prefs ->
            val current = prefs[Keys.ENABLED_CATEGORIES]
                ?.mapNotNull { n -> SkyCategory.entries.firstOrNull { it.name == n } }
                ?.toMutableSet()
                ?: SkyCategory.entries.toMutableSet()
            if (category in current) current.remove(category) else current.add(category)
            prefs[Keys.ENABLED_CATEGORIES] = current.map { it.name }.toSet()
        }
    }

    suspend fun setSimulatorEnabled(enabled: Boolean) {
        context.lookUpDataStore.edit { it[Keys.SIMULATOR_ENABLED] = enabled }
    }

    suspend fun setDroneScanEnabled(enabled: Boolean) {
        context.lookUpDataStore.edit { it[Keys.DRONE_SCAN_ENABLED] = enabled }
    }

    suspend fun setShowTrails(show: Boolean) {
        context.lookUpDataStore.edit { it[Keys.SHOW_TRAILS] = show }
    }

    suspend fun setShowEdgeArrows(show: Boolean) {
        context.lookUpDataStore.edit { it[Keys.SHOW_EDGE_ARROWS] = show }
    }

    suspend fun setNightVisionEnabled(enabled: Boolean) {
        context.lookUpDataStore.edit { it[Keys.NIGHT_VISION] = enabled }
    }

    suspend fun setOpticalSnapEnabled(enabled: Boolean) {
        context.lookUpDataStore.edit { it[Keys.OPTICAL_SNAP] = enabled }
    }

    suspend fun setVoiceSpotterEnabled(enabled: Boolean) {
        context.lookUpDataStore.edit { it[Keys.VOICE_SPOTTER] = enabled }
    }

    suspend fun setLocalAdsbUrl(url: String) {
        context.lookUpDataStore.edit { it[Keys.LOCAL_ADSB_URL] = url.trim() }
    }

    suspend fun updateCalibration(offset: CalibrationOffset) {
        context.lookUpDataStore.edit { prefs ->
            prefs[Keys.CAL_AZ_OFFSET] = offset.azimuthOffsetDeg
            prefs[Keys.CAL_PITCH_OFFSET] = offset.pitchOffsetDeg
            if (offset.calibratedWithBody != null) {
                prefs[Keys.CAL_BODY] = offset.calibratedWithBody
            } else {
                prefs.remove(Keys.CAL_BODY)
            }
            prefs[Keys.CAL_TIME] = offset.calibratedAtMs
        }
    }
}
