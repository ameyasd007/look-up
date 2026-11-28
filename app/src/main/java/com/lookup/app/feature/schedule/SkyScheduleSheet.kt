package com.lookup.app.feature.schedule

import android.content.Intent
import android.provider.CalendarContract
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lookup.app.core.math.GeoMath
import com.lookup.app.core.math.SatellitePass
import com.lookup.app.core.math.UnitFormatter
import com.lookup.app.core.model.SkyObject
import com.lookup.app.core.ui.theme.SkyPalette
import com.lookup.app.core.ui.theme.TelemetryMonoStyle
import com.lookup.app.data.weather.SkyWeatherConditions
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

/**
 * "Heads Up!" Sky Schedule Sheet showing on-device SGP4-predicted ISS & Tiangong overhead passes
 * over the next 48 hours + upcoming global Rocket Launches with 1-tap Calendar Reminder export.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SkyScheduleSheet(
    passes: List<SatellitePass>,
    launches: List<SkyObject.RocketLaunch>,
    skyWeather: SkyWeatherConditions? = null,
    nightVision: Boolean,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val accent = if (nightVision) SkyPalette.NightVisionRed else SkyPalette.SpaceViolet
    val rocketAccent = if (nightVision) SkyPalette.NightVisionRed else SkyPalette.RocketAmber
    val timeFmt = SimpleDateFormat("EEE HH:mm", Locale.US)

    fun launchReminder(title: String, description: String, startMs: Long, endMs: Long) {
        val intent = Intent(Intent.ACTION_INSERT).apply {
            data = CalendarContract.Events.CONTENT_URI
            putExtra(CalendarContract.Events.TITLE, title)
            putExtra(CalendarContract.Events.DESCRIPTION, description)
            putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, startMs)
            putExtra(CalendarContract.EXTRA_EVENT_END_TIME, endMs)
        }
        runCatching { context.startActivity(intent) }
    }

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
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = "Heads Up · Upcoming Sky Events",
                style = MaterialTheme.typography.titleLarge,
            )

            if (skyWeather != null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xFF0C1829))
                        .border(1.dp, accent.copy(alpha = 0.3f), RoundedCornerShape(12.dp))
                        .padding(horizontal = 12.dp, vertical = 9.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "${skyWeather.skyQualityLabel} · ${skyWeather.cloudCoverPercent}% CLOUDS",
                        style = TelemetryMonoStyle.copy(fontSize = 11.sp, fontWeight = FontWeight.Bold, color = accent),
                    )
                    Text(
                        text = "VIS ${"%.0f".format(skyWeather.visibilityKm)} km · WIND ${skyWeather.windKmh.roundToInt()} km/h",
                        style = TelemetryMonoStyle.copy(fontSize = 10.sp, color = SkyPalette.TextSecondary),
                    )
                }
            }

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 460.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                item {
                    Text(
                        text = "SPACE STATION PASSES (NEXT 48H · ON-DEVICE SGP4)",
                        style = TelemetryMonoStyle.copy(fontSize = 10.sp, color = accent),
                    )
                }

                if (passes.isEmpty()) {
                    item {
                        Text(
                            text = "No high-elevation ISS/Tiangong passes above 15° in the next 48 hours from your coordinates.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = SkyPalette.TextSecondary,
                        )
                    }
                } else {
                    items(passes) { pass ->
                        val cardAccent = if (pass.isNakedEyeVisible) SkyPalette.CelestialGold else accent
                        val durationMin = ((pass.setEpochMs - pass.riseEpochMs) / 60_000L).coerceAtLeast(1L)
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color(0xFF0C1829))
                                .border(1.dp, cardAccent.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = pass.satelliteName + if (pass.isNakedEyeVisible) " ★ VISIBLE" else "",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (pass.isNakedEyeVisible) SkyPalette.CelestialGold else SkyPalette.TextPrimary,
                                )
                                Text(
                                    text = "${timeFmt.format(Date(pass.riseEpochMs))} · Max El ${pass.maxElevationDeg.roundToInt()}° · ${durationMin}m pass",
                                    style = TelemetryMonoStyle.copy(fontSize = 11.sp, color = SkyPalette.TextPrimary),
                                )
                                Text(
                                    text = "Rise ${GeoMath.cardinalDirection(pass.riseAzimuthDeg)} → Set ${GeoMath.cardinalDirection(pass.setAzimuthDeg)}",
                                    style = TelemetryMonoStyle.copy(fontSize = 10.sp, color = SkyPalette.TextSecondary),
                                )
                            }
                            IconButton(
                                onClick = {
                                    launchReminder(
                                        title = "Look Up: ${pass.satelliteName} Pass (${pass.maxElevationDeg.roundToInt()}°)",
                                        description = "Rise ${GeoMath.cardinalDirection(pass.riseAzimuthDeg)} -> Set ${GeoMath.cardinalDirection(pass.setAzimuthDeg)}. Open Look Up to track live!",
                                        startMs = pass.riseEpochMs,
                                        endMs = pass.setEpochMs,
                                    )
                                },
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.NotificationsActive,
                                    contentDescription = "Set Reminder",
                                    tint = cardAccent,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                    }
                }

                item {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "UPCOMING ROCKET LAUNCHES",
                        style = TelemetryMonoStyle.copy(fontSize = 10.sp, color = rocketAccent),
                    )
                }

                if (launches.isEmpty()) {
                    item {
                        Text(
                            text = "No upcoming launch data loaded yet (connect online or enable Simulator).",
                            style = MaterialTheme.typography.bodyMedium,
                            color = SkyPalette.TextSecondary,
                        )
                    }
                } else {
                    items(launches.take(6)) { launch ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color(0xFF0C1829))
                                .border(1.dp, rocketAccent.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "${launch.vehicleName} · ${launch.missionName}",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontSize = 14.sp,
                                    color = SkyPalette.TextPrimary,
                                )
                                Text(
                                    text = "${UnitFormatter.formatMissionClock(launch.netEpochMs, System.currentTimeMillis())} · ${launch.statusAbbrev}",
                                    style = TelemetryMonoStyle.copy(fontSize = 11.sp, color = rocketAccent),
                                )
                                Text(
                                    text = "${launch.providerName} · ${launch.padLocation}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontSize = 11.sp,
                                    color = SkyPalette.TextSecondary,
                                )
                            }
                            IconButton(
                                onClick = {
                                    launchReminder(
                                        title = "Look Up Launch: ${launch.vehicleName}",
                                        description = "${launch.missionName} from ${launch.padLocation}",
                                        startMs = launch.netEpochMs,
                                        endMs = launch.netEpochMs + 15 * 60_000L,
                                    )
                                },
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.NotificationsActive,
                                    contentDescription = "Set Launch Reminder",
                                    tint = rocketAccent,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
