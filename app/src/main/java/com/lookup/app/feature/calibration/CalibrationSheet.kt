package com.lookup.app.feature.calibration

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lookup.app.core.model.CalibrationOffset
import com.lookup.app.core.model.SkyObject
import com.lookup.app.core.ui.theme.SkyPalette
import com.lookup.app.core.ui.theme.TelemetryMonoStyle

/**
 * Layered Compass Calibration Sheet:
 * 1. 1-Tap Celestial Lock (align crosshair to Moon or Sun for <1° true alignment)
 * 2. Precision manual azimuth nudge (-5° / -1° / +1° / +5°)
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CalibrationSheet(
    calibration: CalibrationOffset,
    calibrationTargets: List<SkyObject.CelestialBody>,
    onCalibrateToBody: (SkyObject.CelestialBody) -> Unit,
    onNudgeAzimuth: (Double) -> Unit,
    onReset: () -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = SkyPalette.GlassSurfaceHigh,
        contentColor = SkyPalette.TextPrimary,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(
                text = "Compass & AR Calibration",
                style = MaterialTheme.typography.titleLarge,
            )
            Text(
                text = "True North geomagnetic declination is applied automatically. If phone magnetic interference shifts labels, point at the Moon or Sun and tap Lock, or nudge azimuth manually.",
                style = MaterialTheme.typography.bodyMedium,
                color = SkyPalette.TextSecondary,
            )

            // Current offset status
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0xFF0C1829))
                    .border(1.dp, SkyPalette.GlassBorder, RoundedCornerShape(12.dp))
                    .padding(12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column {
                    Text(
                        text = "ACTIVE OFFSET",
                        style = TelemetryMonoStyle.copy(fontSize = 10.sp, color = SkyPalette.TextMuted),
                    )
                    Text(
                        text = "AZ ${"%+.1f".format(calibration.azimuthOffsetDeg)}°  ·  EL ${"%+.1f".format(calibration.pitchOffsetDeg)}°",
                        style = TelemetryMonoStyle.copy(fontSize = 14.sp, color = SkyPalette.CyanAccent),
                    )
                }
                OutlinedButton(onClick = onReset) {
                    Text("Reset")
                }
            }

            // 1-Tap Celestial Calibration targets currently above horizon
            Text(
                text = "1-TAP CELESTIAL LOCK",
                style = TelemetryMonoStyle.copy(fontSize = 11.sp, color = SkyPalette.CelestialGold),
            )
            if (calibrationTargets.isEmpty()) {
                Text(
                    text = "Neither Sun nor Moon is currently above the horizon. Use manual azimuth nudge below.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = SkyPalette.TextMuted,
                )
            } else {
                for (body in calibrationTargets) {
                    Button(
                        onClick = {
                            onCalibrateToBody(body)
                            onDismiss()
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = SkyPalette.CelestialGold,
                            contentColor = SkyPalette.DeepObsidian,
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = "Lock Crosshair to ${body.name} (Az ${body.directHorizontal.azimuthDeg.toInt()}°, El ${body.directHorizontal.elevationDeg.toInt()}°)",
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }

            // Manual azimuth nudge controls
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = "MANUAL AZIMUTH NUDGE",
                style = TelemetryMonoStyle.copy(fontSize = 11.sp, color = SkyPalette.CyanAccent),
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                listOf(-5.0 to "-5°", -1.0 to "-1°", 1.0 to "+1°", 5.0 to "+5°").forEach { (delta, label) ->
                    OutlinedButton(
                        onClick = { onNudgeAzimuth(delta) },
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(label, style = TelemetryMonoStyle.copy(fontSize = 13.sp))
                    }
                }
            }
            Spacer(modifier = Modifier.width(4.dp))
        }
    }
}
