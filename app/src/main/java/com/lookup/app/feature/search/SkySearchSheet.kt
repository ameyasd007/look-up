package com.lookup.app.feature.search

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.GpsFixed
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lookup.app.core.math.GeoMath
import com.lookup.app.core.math.UnitFormatter
import com.lookup.app.core.model.ProjectedSkyTarget
import com.lookup.app.core.model.UnitSystem
import com.lookup.app.core.ui.theme.SkyPalette
import com.lookup.app.core.ui.theme.TelemetryMonoStyle
import kotlin.math.roundToInt

/**
 * Instant Sky Search & Quick-Locate Sheet:
 * Search any live flight, airline, route, space station, rocket, drone, or planet
 * and immediately lock Edge Guide Arrows onto it.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SkySearchSheet(
    targets: List<ProjectedSkyTarget>,
    unitSystem: UnitSystem,
    trackedTargetId: String?,
    nightVision: Boolean,
    onSelectAndInspect: (ProjectedSkyTarget) -> Unit,
    onTrackAndLocate: (ProjectedSkyTarget) -> Unit,
    onDismiss: () -> Unit,
) {
    var query by remember { mutableStateOf("") }
    val accent = if (nightVision) SkyPalette.NightVisionRed else SkyPalette.CyanAccent

    val filtered = remember(targets, query) {
        val q = query.trim().lowercase()
        val list = if (q.isEmpty()) {
            targets
        } else {
            targets.filter { t ->
                val o = t.skyObject
                o.displayName.lowercase().contains(q) ||
                    o.subtitle.lowercase().contains(q) ||
                    o.category.label.lowercase().contains(q)
            }
        }
        list.sortedByDescending { it.horizontal.elevationDeg }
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
                text = "Search Sky (${filtered.size} in range)",
                style = MaterialTheme.typography.titleLarge,
            )

            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                singleLine = true,
                placeholder = { Text("Search callsign, ISS, Falcon 9, Venus, drone…") },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, tint = accent) },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = accent,
                    unfocusedBorderColor = SkyPalette.GlassBorder,
                    focusedTextColor = SkyPalette.TextPrimary,
                    unfocusedTextColor = SkyPalette.TextPrimary,
                ),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth(),
            )

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 380.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(filtered, key = { it.skyObject.id }) { target ->
                    val obj = target.skyObject
                    val catColor = SkyPalette.colorFor(obj.category, nightVision = nightVision)
                    val isTracked = obj.id == trackedTargetId
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0xFF0C1829))
                            .border(
                                1.dp,
                                catColor.copy(alpha = if (isTracked) 0.9f else 0.28f),
                                RoundedCornerShape(12.dp),
                            )
                            .clickable {
                                onDismiss()
                                onSelectAndInspect(target)
                            }
                            .padding(horizontal = 12.dp, vertical = 9.dp),
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = obj.displayName,
                                style = MaterialTheme.typography.titleMedium,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = SkyPalette.TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = obj.subtitle,
                                style = MaterialTheme.typography.bodyMedium,
                                fontSize = 12.sp,
                                color = SkyPalette.TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = "${target.horizontal.azimuthDeg.roundToInt()}° ${GeoMath.cardinalDirection(target.horizontal.azimuthDeg)} · El ${"%+.0f".format(target.horizontal.elevationDeg)}° · ${UnitFormatter.formatDistance(target.horizontal.slantRangeMeters, unitSystem)}",
                                style = TelemetryMonoStyle.copy(fontSize = 10.sp, color = catColor),
                            )
                        }
                        Spacer(modifier = Modifier.width(6.dp))
                        IconButton(
                            onClick = {
                                onTrackAndLocate(target)
                                onDismiss()
                            },
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.GpsFixed,
                                contentDescription = "Track & Locate",
                                tint = if (isTracked) SkyPalette.AlertRed else catColor,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}
