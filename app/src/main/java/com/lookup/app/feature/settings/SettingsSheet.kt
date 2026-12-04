package com.lookup.app.feature.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lookup.app.core.model.ArRangePreset
import com.lookup.app.core.model.UnitSystem
import com.lookup.app.core.sensors.UserSettings
import com.lookup.app.core.ui.theme.SkyPalette
import com.lookup.app.core.ui.theme.TelemetryMonoStyle

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsSheet(
    settings: UserSettings,
    onUnitSelected: (UnitSystem) -> Unit,
    onArRangeSelected: (ArRangePreset) -> Unit,
    onHideGroundAircraftToggled: (Boolean) -> Unit,
    onSimulatorToggled: (Boolean) -> Unit,
    onDroneScanToggled: (Boolean) -> Unit,
    onTrailsToggled: (Boolean) -> Unit,
    onEdgeArrowsToggled: (Boolean) -> Unit,
    onNightVisionToggled: (Boolean) -> Unit,
    onOpticalSnapToggled: (Boolean) -> Unit,
    onVoiceSpotterToggled: (Boolean) -> Unit,
    onLocalAdsbUrlChanged: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var adsbUrlDraft by remember(settings.localAdsbUrl) { mutableStateOf(settings.localAdsbUrl) }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = if (settings.nightVisionEnabled) SkyPalette.NightVisionSurface else SkyPalette.GlassSurfaceHigh,
        contentColor = SkyPalette.TextPrimary,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = "Sky Settings",
                style = MaterialTheme.typography.titleLarge,
            )

            // Unit system selector
            Text(
                text = "DISPLAY UNITS",
                style = TelemetryMonoStyle.copy(fontSize = 11.sp, color = SkyPalette.CyanAccent),
            )
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                for (unit in UnitSystem.entries) {
                    val selected = unit == settings.unitSystem
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (selected) SkyPalette.CyanAccent.copy(alpha = 0.16f) else Color(0xFF0C1829))
                            .border(
                                1.dp,
                                if (selected) SkyPalette.CyanAccent else SkyPalette.GlassBorder,
                                RoundedCornerShape(12.dp),
                            )
                            .clickable { onUnitSelected(unit) }
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = unit.label,
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (selected) SkyPalette.TextPrimary else SkyPalette.TextSecondary,
                        )
                        if (selected) {
                            Text(
                                text = "ACTIVE",
                                style = TelemetryMonoStyle.copy(fontSize = 10.sp, color = SkyPalette.CyanAccent),
                            )
                        }
                    }
                }
            }

            // AR & Dome Airport Declutter Controls
            Text(
                text = "AR / DOME FLIGHT RANGE",
                style = TelemetryMonoStyle.copy(fontSize = 11.sp, color = SkyPalette.CyanAccent),
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                for (preset in ArRangePreset.entries) {
                    val selected = preset == settings.arRangePreset
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (selected) SkyPalette.CyanAccent.copy(alpha = 0.2f) else Color(0xFF0C1829))
                            .border(
                                1.dp,
                                if (selected) SkyPalette.CyanAccent else SkyPalette.GlassBorder,
                                RoundedCornerShape(10.dp),
                            )
                            .clickable { onArRangeSelected(preset) }
                            .padding(vertical = 9.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = preset.shortLabel,
                            style = TelemetryMonoStyle.copy(
                                fontSize = 11.sp,
                                color = if (selected) SkyPalette.CyanAccent else SkyPalette.TextSecondary,
                            ),
                        )
                    }
                }
            }
            SettingToggleRow(
                title = "Hide Ground & Taxiing Aircraft",
                subtitle = "Filters parked and runway traffic near airports to keep the horizon clean",
                checked = settings.hideGroundAircraft,
                onCheckedChange = onHideGroundAircraftToggled,
            )

            // Feature toggles
            SettingToggleRow(
                title = "Virtual Sky Simulator",
                subtitle = "Drag-to-aim animated jets, ISS pass, Falcon 9 launch & drone for indoor or emulator testing",
                checked = settings.simulatorEnabled,
                onCheckedChange = onSimulatorToggled,
            )
            SettingToggleRow(
                title = "3D Sky Trajectory Trails",
                subtitle = "Draw contrail history, orbital arcs & rocket ascent cones",
                checked = settings.showTrails,
                onCheckedChange = onTrailsToggled,
            )
            SettingToggleRow(
                title = "Off-Screen Edge Guide Arrows",
                subtitle = "Show perimeter pointers toward tracked targets, ISS & launches",
                checked = settings.showEdgeArrows,
                onCheckedChange = onEdgeArrowsToggled,
            )
            SettingToggleRow(
                title = "Night Vision (Red-Light Mode)",
                subtitle = "Deep crimson astronomy HUD that preserves dark-adapted night vision",
                checked = settings.nightVisionEnabled,
                onCheckedChange = onNightVisionToggled,
            )
            SettingToggleRow(
                title = "Optical CV Snap (AR Assist)",
                subtitle = "Detects bright dots & aircraft silhouettes near reticle in live AR camera",
                checked = settings.opticalSnapEnabled,
                onCheckedChange = onOpticalSnapToggled,
            )
            SettingToggleRow(
                title = "Voice Sky Spotter (TTS)",
                subtitle = "Announces locked flights, ISS, rockets & planets aloud eyes-free",
                checked = settings.voiceSpotterEnabled,
                onCheckedChange = onVoiceSpotterToggled,
            )
            SettingToggleRow(
                title = "Local Drone Remote ID (BLE)",
                subtitle = "Passively scan nearby ASTM F3411 drone broadcasts offline",
                checked = settings.droneScanEnabled,
                onCheckedChange = onDroneScanToggled,
            )

            Text(
                text = "OPTIONAL LOCAL SDR / DUMP1090 RECEIVER",
                style = TelemetryMonoStyle.copy(fontSize = 10.sp, color = SkyPalette.CyanAccent),
            )
            OutlinedTextField(
                value = adsbUrlDraft,
                onValueChange = {
                    adsbUrlDraft = it
                    onLocalAdsbUrlChanged(it)
                },
                singleLine = true,
                placeholder = { Text("http://192.168.1.50/tar1090/data/aircraft.json", fontSize = 12.sp) },
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun SettingToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0xFF0C1829))
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.titleMedium, fontSize = 14.sp)
            Text(text = subtitle, style = MaterialTheme.typography.bodyMedium, fontSize = 12.sp, color = SkyPalette.TextSecondary)
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(checkedTrackColor = SkyPalette.CyanAccent),
        )
    }
}
