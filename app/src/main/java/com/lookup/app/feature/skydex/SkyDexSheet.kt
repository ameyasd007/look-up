package com.lookup.app.feature.skydex

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.Share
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
import com.lookup.app.core.database.SightingEntity
import com.lookup.app.core.model.SkyCategory
import com.lookup.app.core.ui.theme.SkyPalette
import com.lookup.app.core.ui.theme.TelemetryMonoStyle
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class SkyBadge(
    val title: String,
    val description: String,
    val unlocked: Boolean,
)

fun computeSkyBadges(sightings: List<SightingEntity>): List<SkyBadge> {
    val cats = sightings.map { it.categoryName }.toSet()
    return listOf(
        SkyBadge("First Contact", "Log your first sky sighting", sightings.isNotEmpty()),
        SkyBadge("Aviation Spotter", "Log an aircraft", SkyCategory.AIRCRAFT.name in cats),
        SkyBadge("Orbital Spotter", "Log a space station or satellite", SkyCategory.SATELLITE.name in cats),
        SkyBadge("Rocket Watcher", "Log a rocket launch", SkyCategory.ROCKET_LAUNCH.name in cats),
        SkyBadge("Drone Hunter", "Log a Remote ID drone", SkyCategory.DRONE.name in cats),
        SkyBadge("Stargazer", "Log a planet or the Moon", SkyCategory.CELESTIAL.name in cats),
        SkyBadge("Night Owl", "Log a sighting in Night Vision mode", sightings.any { it.wasNightMode }),
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SkyDexSheet(
    sightings: List<SightingEntity>,
    nightVision: Boolean,
    onDeleteSighting: (Long) -> Unit,
    onDismiss: () -> Unit,
) {
    val badges = computeSkyBadges(sightings)
    val unlockedCount = badges.count { it.unlocked }
    val uniqueObjects = sightings.map { it.objectId }.distinct().size
    val accent = if (nightVision) SkyPalette.NightVisionRed else SkyPalette.CyanAccent
    val dateFmt = SimpleDateFormat("MMM dd, HH:mm", Locale.US)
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
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = "SkyDex · Sighting Journal",
                style = MaterialTheme.typography.titleLarge,
            )

            // Stats Strip
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                StatChip("SIGHTINGS", "${sightings.size}", accent, Modifier.weight(1f))
                StatChip("UNIQUE", "$uniqueObjects", accent, Modifier.weight(1f))
                StatChip("BADGES", "$unlockedCount/${badges.size}", SkyPalette.CelestialGold, Modifier.weight(1f))
            }

            // Badges carousel
            Text(
                text = "BADGES",
                style = TelemetryMonoStyle.copy(fontSize = 10.sp, color = accent),
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                for (badge in badges) {
                    val badgeColor = if (badge.unlocked) SkyPalette.CelestialGold else SkyPalette.TextMuted
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(badgeColor.copy(alpha = if (badge.unlocked) 0.16f else 0.08f))
                            .border(1.dp, badgeColor.copy(alpha = if (badge.unlocked) 0.6f else 0.25f), RoundedCornerShape(12.dp))
                            .padding(horizontal = 10.dp, vertical = 7.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.EmojiEvents,
                            contentDescription = null,
                            tint = badgeColor,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.size(6.dp))
                        Column {
                            Text(
                                text = badge.title,
                                style = TelemetryMonoStyle.copy(fontSize = 11.sp, fontWeight = FontWeight.Bold, color = badgeColor),
                            )
                            Text(
                                text = badge.description,
                                style = MaterialTheme.typography.bodyMedium,
                                fontSize = 10.sp,
                                color = SkyPalette.TextSecondary,
                            )
                        }
                    }
                }
            }

            // Logged sightings list
            Text(
                text = "RECENT SIGHTINGS",
                style = TelemetryMonoStyle.copy(fontSize = 10.sp, color = accent),
            )

            if (sightings.isEmpty()) {
                Text(
                    text = "No sightings logged yet. Tap any flight, space station, rocket, drone, or planet and tap \"Log to SkyDex\" or \"Save Postcard\"!",
                    style = MaterialTheme.typography.bodyMedium,
                    color = SkyPalette.TextSecondary,
                )
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 320.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(sightings, key = { it.uid }) { item ->
                        val cat = SkyCategory.entries.firstOrNull { it.name == item.categoryName } ?: SkyCategory.AIRCRAFT
                        val catColor = SkyPalette.colorFor(cat, nightVision = nightVision)
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color(0xFF0C1829))
                                .border(1.dp, catColor.copy(alpha = 0.28f), RoundedCornerShape(12.dp))
                                .padding(horizontal = 12.dp, vertical = 9.dp),
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = item.displayName,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontSize = 14.sp,
                                    color = SkyPalette.TextPrimary,
                                )
                                Text(
                                    text = item.subtitle,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontSize = 12.sp,
                                    color = SkyPalette.TextSecondary,
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = "${item.altitudeText} · ${item.bearingText} · ${dateFmt.format(Date(item.loggedAtMs))}",
                                    style = TelemetryMonoStyle.copy(fontSize = 10.sp, color = catColor),
                                )
                            }
                            if (!item.postcardUri.isNullOrBlank()) {
                                IconButton(
                                    onClick = {
                                        val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                            type = "image/png"
                                            putExtra(Intent.EXTRA_STREAM, Uri.parse(item.postcardUri))
                                            putExtra(Intent.EXTRA_TEXT, "Spotted ${item.displayName} (${item.altitudeText}) with Look Up!")
                                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                        }
                                        runCatching {
                                            context.startActivity(Intent.createChooser(shareIntent, "Share Sky Postcard"))
                                        }
                                    },
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Share,
                                        contentDescription = "Share postcard",
                                        tint = catColor,
                                    )
                                }
                            }
                            IconButton(onClick = { onDeleteSighting(item.uid) }) {
                                Icon(
                                    imageVector = Icons.Rounded.DeleteOutline,
                                    contentDescription = "Delete sighting",
                                    tint = SkyPalette.TextMuted,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StatChip(label: String, value: String, accent: Color, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0xFF0C1829))
            .border(1.dp, accent.copy(alpha = 0.28f), RoundedCornerShape(12.dp))
            .padding(horizontal = 10.dp, vertical = 8.dp),
    ) {
        Text(text = label, style = TelemetryMonoStyle.copy(fontSize = 9.sp, color = SkyPalette.TextMuted))
        Text(text = value, style = TelemetryMonoStyle.copy(fontSize = 16.sp, fontWeight = FontWeight.Bold, color = accent))
    }
}
