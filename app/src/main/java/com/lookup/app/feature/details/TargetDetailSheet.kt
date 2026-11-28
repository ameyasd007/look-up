package com.lookup.app.feature.details

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.Flight
import androidx.compose.material.icons.rounded.GpsFixed
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.RocketLaunch
import androidx.compose.material.icons.rounded.SatelliteAlt
import androidx.compose.material.icons.rounded.Toys
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lookup.app.core.math.GeoMath
import com.lookup.app.core.math.UnitFormatter
import com.lookup.app.core.model.ProjectedSkyTarget
import com.lookup.app.core.model.SkyCategory
import com.lookup.app.core.model.SkyObject
import com.lookup.app.core.model.UnitSystem
import com.lookup.app.core.ui.theme.SkyPalette
import com.lookup.app.core.ui.theme.TelemetryMonoStyle
import com.lookup.app.data.space.SpaceCrewMember
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TargetDetailSheet(
    target: ProjectedSkyTarget,
    unitSystem: UnitSystem,
    isTracked: Boolean,
    nightVision: Boolean = false,
    stationCrew: List<SpaceCrewMember> = emptyList(),
    onToggleTrack: () -> Unit,
    onLogSighting: () -> Unit,
    onSavePostcard: () -> Unit,
    onCalibrateToBody: ((SkyObject.CelestialBody) -> Unit)?,
    onDismiss: () -> Unit,
) {
    val obj = target.skyObject
    val accent = SkyPalette.colorFor(obj.category, nightVision = nightVision)
    val context = LocalContext.current

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = if (nightVision) SkyPalette.NightVisionSurface else SkyPalette.GlassSurfaceHigh,
        contentColor = SkyPalette.TextPrimary,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Header row
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(accent.copy(alpha = 0.16f))
                        .border(1.dp, accent.copy(alpha = 0.5f), RoundedCornerShape(12.dp)),
                ) {
                    Icon(
                        imageVector = iconFor(obj.category),
                        contentDescription = obj.category.label,
                        tint = accent,
                        modifier = Modifier.size(24.dp),
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = obj.displayName,
                        style = MaterialTheme.typography.titleLarge,
                        color = SkyPalette.TextPrimary,
                    )
                    Text(
                        text = obj.subtitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = SkyPalette.TextSecondary,
                    )
                }
                CategoryPill(obj.category.label, accent)
            }

            // Observer Sky Coordinates Strip (Azimuth / Elevation / Slant Range)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                TelemetryTile(
                    label = "BEARING",
                    value = "${target.horizontal.azimuthDeg.roundToInt()}° ${GeoMath.cardinalDirection(target.horizontal.azimuthDeg)}",
                    accent = accent,
                    modifier = Modifier.weight(1f),
                )
                TelemetryTile(
                    label = "ELEVATION",
                    value = "${"%+.1f".format(target.horizontal.elevationDeg)}°",
                    accent = accent,
                    modifier = Modifier.weight(1f),
                )
                TelemetryTile(
                    label = "DISTANCE",
                    value = UnitFormatter.formatDistance(target.horizontal.slantRangeMeters, unitSystem),
                    accent = accent,
                    modifier = Modifier.weight(1f),
                )
            }

            // Category-specific rich telemetry & storytelling
            when (obj) {
                is SkyObject.Aircraft -> AircraftDetailsSection(obj, unitSystem, accent)
                is SkyObject.Satellite -> SatelliteDetailsSection(obj, unitSystem, accent, stationCrew)
                is SkyObject.RocketLaunch -> RocketDetailsSection(obj, accent) { url ->
                    runCatching {
                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                    }
                }
                is SkyObject.Drone -> DroneDetailsSection(obj, unitSystem, accent)
                is SkyObject.CelestialBody -> CelestialDetailsSection(obj, accent, onCalibrateToBody)
            }

            // Action rows: Track + Log to SkyDex + Save Sky Postcard
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Button(
                    onClick = onToggleTrack,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (isTracked) SkyPalette.AlertRed else accent,
                        contentColor = SkyPalette.DeepObsidian,
                    ),
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.GpsFixed,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (isTracked) "Untrack" else "Track",
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                OutlinedButton(
                    onClick = onLogSighting,
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(Icons.Rounded.BookmarkAdd, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(5.dp))
                    Text("Log SkyDex")
                }
            }

            OutlinedButton(
                onClick = onSavePostcard,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(Icons.Rounded.PhotoCamera, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Save Telemetry Sky Postcard (PNG)")
            }
        }
    }
}

@Composable
private fun AircraftDetailsSection(
    ac: SkyObject.Aircraft,
    unitSystem: UnitSystem,
    accent: Color,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        TelemetryTile(
            label = "ALTITUDE",
            value = UnitFormatter.formatAltitude(ac.position.altitudeMeters, SkyCategory.AIRCRAFT, unitSystem),
            accent = accent,
            modifier = Modifier.weight(1f),
        )
        TelemetryTile(
            label = "SPEED",
            value = UnitFormatter.formatSpeed(ac.groundSpeedMps, SkyCategory.AIRCRAFT, unitSystem),
            accent = accent,
            modifier = Modifier.weight(1f),
        )
        TelemetryTile(
            label = "VERT RATE",
            value = UnitFormatter.formatVerticalRate(ac.verticalRateMps, unitSystem),
            accent = accent,
            modifier = Modifier.weight(1f),
        )
    }

    val phaseBadge = when {
        ac.onGround -> "ON GROUND ●"
        ac.verticalRateMps > 2.0 -> "CLIMBING ▲"
        ac.verticalRateMps < -2.0 -> "DESCENDING ▼"
        else -> "LEVEL CRUISE ●"
    }
    val contextFact = when {
        ac.position.altitudeMeters > 8848.0 -> "Cruising above the summit of Mt. Everest (29,031 ft)."
        ac.verticalRateMps > 2.5 -> "Actively climbing out toward cruising flight level."
        ac.verticalRateMps < -2.5 -> "Descending on arrival approach."
        else -> "Cruising heading ${ac.headingDeg.roundToInt()}° (${GeoMath.cardinalDirection(ac.headingDeg)})."
    }

    InfoCard(
        title = listOfNotNull(phaseBadge, ac.operatorName, ac.registration, "ICAO ${ac.icao24.uppercase()}")
            .joinToString(" · "),
        body = contextFact + (ac.squawk?.let { "  Squawk $it." }.orEmpty()),
        accent = accent,
    )
}

@Composable
private fun SatelliteDetailsSection(
    sat: SkyObject.Satellite,
    unitSystem: UnitSystem,
    accent: Color,
    stationCrew: List<SpaceCrewMember>,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        TelemetryTile(
            label = "ORBIT ALT",
            value = UnitFormatter.formatAltitude(sat.position.altitudeMeters, SkyCategory.SATELLITE, unitSystem),
            accent = accent,
            modifier = Modifier.weight(1f),
        )
        TelemetryTile(
            label = "VELOCITY",
            value = UnitFormatter.formatSpeed(sat.velocityKmPerSec * 1000.0, SkyCategory.SATELLITE, unitSystem),
            accent = accent,
            modifier = Modifier.weight(1f),
        )
        TelemetryTile(
            label = "VISIBILITY",
            value = if (sat.isSunlit) {
                sat.estimatedMagnitude?.let { "Mag ${"%.1f".format(it)}" } ?: "Sunlit"
            } else {
                "Shadow"
            },
            accent = if (sat.isSunlit) SkyPalette.CelestialGold else SkyPalette.TextMuted,
            modifier = Modifier.weight(1f),
        )
    }

    val machApprox = (sat.velocityKmPerSec * 1000.0 / 343.0).roundToInt()
    val visibilityText = if (sat.isSunlit) {
        "Moving at ~Mach $machApprox! Illuminated by the Sun—appears as a steady, non-blinking star gliding smoothly overhead."
    } else {
        "Moving at ~Mach $machApprox in Earth's shadow—tracked live via on-device SGP4 orbital propagation."
    }
    InfoCard(
        title = "NORAD #${sat.noradId}" + (sat.intlDesignator?.let { " · COSPAR $it" }.orEmpty()),
        body = sat.missionNote ?: visibilityText,
        accent = accent,
    )

    if (stationCrew.isNotEmpty()) {
        InfoCard(
            title = "CREW CURRENTLY ABOARD (${stationCrew.size})",
            body = stationCrew.joinToString(" · ") { it.name },
            accent = SkyPalette.CelestialGold,
        )
    }
}

@Composable
private fun RocketDetailsSection(
    rocket: SkyObject.RocketLaunch,
    accent: Color,
    onOpenWebcast: (String) -> Unit,
) {
    val clock = UnitFormatter.formatMissionClock(rocket.netEpochMs, System.currentTimeMillis())
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        TelemetryTile(
            label = "MISSION CLOCK",
            value = clock,
            accent = accent,
            modifier = Modifier.weight(1f),
        )
        TelemetryTile(
            label = "STATUS",
            value = rocket.statusAbbrev,
            accent = accent,
            modifier = Modifier.weight(1f),
        )
        TelemetryTile(
            label = "ORBIT",
            value = rocket.orbitName?.take(12) ?: "Orbital",
            accent = accent,
            modifier = Modifier.weight(1f),
        )
    }

    InfoCard(
        title = "${rocket.padName} · ${rocket.padLocation}",
        body = rocket.description ?: "${rocket.providerName} ${rocket.vehicleName} launching ${rocket.missionName}.",
        accent = accent,
    )

    if (!rocket.webcastUrl.isNullOrBlank()) {
        OutlinedButton(
            onClick = { onOpenWebcast(rocket.webcastUrl) },
            modifier = Modifier.fillMaxWidth(),
        ) {
            Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("Watch Live Launch Webcast")
        }
    }
}

@Composable
private fun DroneDetailsSection(
    drone: SkyObject.Drone,
    unitSystem: UnitSystem,
    accent: Color,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        TelemetryTile(
            label = "ALTITUDE",
            value = UnitFormatter.formatAltitude(drone.position.altitudeMeters, SkyCategory.DRONE, unitSystem),
            accent = accent,
            modifier = Modifier.weight(1f),
        )
        TelemetryTile(
            label = "SPEED",
            value = UnitFormatter.formatSpeed(drone.groundSpeedMps, SkyCategory.DRONE, unitSystem),
            accent = accent,
            modifier = Modifier.weight(1f),
        )
        TelemetryTile(
            label = "BLE SIGNAL",
            value = "${drone.rssiDbm} dBm",
            accent = accent,
            modifier = Modifier.weight(1f),
        )
    }

    InfoCard(
        title = "ASTM F3411 Remote ID · ${drone.droneId}",
        body = "Detected directly via local Bluetooth Low Energy broadcast — zero internet required.",
        accent = accent,
    )
}

@Composable
private fun CelestialDetailsSection(
    body: SkyObject.CelestialBody,
    accent: Color,
    onCalibrateToBody: ((SkyObject.CelestialBody) -> Unit)?,
) {
    InfoCard(
        title = body.kind.label + (body.phasePercent?.let { " · ${it.roundToInt()}% Illuminated" }.orEmpty()),
        body = body.note,
        accent = accent,
    )

    if (body.isCalibrationTarget && onCalibrateToBody != null) {
        OutlinedButton(
            onClick = { onCalibrateToBody(body) },
            modifier = Modifier.fillMaxWidth(),
        ) {
            Icon(Icons.Rounded.MyLocation, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("1-Tap Calibrate Compass to ${body.name}")
        }
    }
}

@Composable
private fun TelemetryTile(
    label: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0xFF0C1829))
            .border(1.dp, accent.copy(alpha = 0.25f), RoundedCornerShape(12.dp))
            .padding(horizontal = 10.dp, vertical = 8.dp),
    ) {
        Text(
            text = label,
            style = TelemetryMonoStyle.copy(fontSize = 9.sp, color = SkyPalette.TextMuted),
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = value,
            style = TelemetryMonoStyle.copy(
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = SkyPalette.TextPrimary,
            ),
            maxLines = 1,
        )
    }
}

@Composable
private fun InfoCard(
    title: String,
    body: String,
    accent: Color,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(Color(0xFF0C1829))
            .border(1.dp, accent.copy(alpha = 0.22f), RoundedCornerShape(14.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            text = title,
            style = TelemetryMonoStyle.copy(fontSize = 11.sp, color = accent),
        )
        Text(
            text = body,
            style = MaterialTheme.typography.bodyMedium,
            color = SkyPalette.TextSecondary,
        )
    }
}

@Composable
private fun CategoryPill(text: String, accent: Color) {
    Text(
        text = text.uppercase(),
        style = TelemetryMonoStyle.copy(fontSize = 10.sp, color = accent),
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(accent.copy(alpha = 0.14f))
            .border(1.dp, accent.copy(alpha = 0.4f), RoundedCornerShape(10.dp))
            .padding(horizontal = 8.dp, vertical = 4.dp),
    )
}

private fun iconFor(category: SkyCategory): ImageVector = when (category) {
    SkyCategory.AIRCRAFT -> Icons.Rounded.Flight
    SkyCategory.SATELLITE -> Icons.Rounded.SatelliteAlt
    SkyCategory.ROCKET_LAUNCH -> Icons.Rounded.RocketLaunch
    SkyCategory.DRONE -> Icons.Rounded.Toys
    SkyCategory.CELESTIAL -> Icons.Rounded.Public
}
