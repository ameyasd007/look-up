package com.lookup.app.feature.sky

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.hardware.SensorManager
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Event
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.NightlightRound
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lookup.app.core.math.GeoMath
import com.lookup.app.core.math.UnitFormatter
import com.lookup.app.core.model.LabelLod
import com.lookup.app.core.model.ProjectedSkyTarget
import com.lookup.app.core.model.SkyCategory
import com.lookup.app.core.model.SkyCluster
import com.lookup.app.core.model.SkyObject
import com.lookup.app.core.model.SkyViewMode
import com.lookup.app.core.model.UnitSystem
import com.lookup.app.core.ui.theme.SkyPalette
import com.lookup.app.core.ui.theme.TelemetryMonoStyle
import com.lookup.app.feature.calibration.CalibrationSheet
import com.lookup.app.feature.details.TargetDetailSheet
import com.lookup.app.feature.schedule.SkyScheduleSheet
import com.lookup.app.feature.search.SkySearchSheet
import com.lookup.app.feature.settings.SettingsSheet
import com.lookup.app.feature.skydex.SkyDexSheet
import kotlin.math.roundToInt

@Composable
fun SkyScreen(
    viewModel: SkyViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val density = LocalDensity.current.density
    val haptic = LocalHapticFeedback.current

    var viewportWidthPx by remember { mutableFloatStateOf(1080f) }
    var viewportHeightPx by remember { mutableFloatStateOf(2200f) }
    var arHFovDeg by remember { mutableStateOf(56.0) }
    var arVFovDeg by remember { mutableStateOf(72.0) }
    var arSnapshotProvider by remember { mutableStateOf<(() -> Bitmap?)?>(null) }

    // Subtle tactile tick whenever the center reticle locks onto a new flying object
    val lockedId = state.lockedTarget?.skyObject?.id
    LaunchedEffect(lockedId) {
        if (lockedId != null) {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
    }

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED,
        )
    }

    val locationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions(),
    ) {
        viewModel.refreshFeeds()
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        hasCameraPermission = granted
        if (granted) {
            viewModel.setViewMode(SkyViewMode.AR_CAMERA)
        }
    }

    val btPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        viewModel.setDroneScanEnabled(granted)
    }

    LaunchedEffect(Unit) {
        if (!viewModel.hasLocationPermission()) {
            locationPermissionLauncher.launch(
                arrayOf(
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION,
                ),
            )
        }
    }

    val nightVision = state.settings.nightVisionEnabled
    val isManualPanMode = state.settings.simulatorEnabled || !state.hasOrientationSensors
    val activeHFov = if (state.viewMode == SkyViewMode.AR_CAMERA) arHFovDeg else 72.0
    val activeVFov = if (state.viewMode == SkyViewMode.AR_CAMERA) arVFovDeg else 96.0
    val primaryAccent = if (nightVision) SkyPalette.NightVisionRed else SkyPalette.CyanAccent
    val glassBg = when {
        nightVision -> SkyPalette.NightVisionSurface
        state.isLowLightSky -> SkyPalette.NightGlassSurface
        else -> SkyPalette.GlassSurface
    }
    val glassBorder = when {
        nightVision -> SkyPalette.NightVisionBorder
        state.isLowLightSky -> SkyPalette.NightGlassBorder
        else -> SkyPalette.GlassBorder
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(SkyPalette.DeepObsidian)
            .onSizeChanged { size ->
                viewportWidthPx = size.width.toFloat()
                viewportHeightPx = size.height.toFloat()
                viewModel.updateViewport(viewportWidthPx, viewportHeightPx, density)
            }
            .pointerInput(isManualPanMode) {
                if (isManualPanMode) {
                    detectDragGestures { change, dragAmount ->
                        change.consume()
                        val dAz = -dragAmount.x * 0.14
                        val dPitch = dragAmount.y * 0.12
                        viewModel.panVirtualOrientation(dAz, dPitch)
                    }
                }
            },
    ) {
        // 1. Background Layer: Virtual Sky Dome, Live CameraX AR, OR 360° Polar Radar Scope
        when (state.viewMode) {
            SkyViewMode.VIRTUAL_DOME -> {
                VirtualSkyDomeBackground(
                    orientation = state.orientation,
                    isLowLight = state.isLowLightSky,
                    nightVision = nightVision,
                )
            }
            SkyViewMode.AR_CAMERA -> {
                if (hasCameraPermission) {
                    SkyArCameraView(
                        opticalSnapEnabled = state.settings.opticalSnapEnabled,
                        nightVision = nightVision,
                        onFovChanged = { hFov, vFov ->
                            arHFovDeg = hFov
                            arVFovDeg = vFov
                            viewModel.updateCameraFov(hFov, vFov)
                        },
                        onOpticalSnapHint = viewModel::updateOpticalSnapHint,
                        onRegisterSnapshotProvider = { arSnapshotProvider = it },
                    )
                } else {
                    CameraPermissionFallback(
                        onGrantCamera = { cameraPermissionLauncher.launch(Manifest.permission.CAMERA) },
                        onReturnToDome = { viewModel.setViewMode(SkyViewMode.VIRTUAL_DOME) },
                    )
                }
            }
            SkyViewMode.RADAR_MAP -> {
                SkyRadarScope(
                    targets = state.projectedTargets,
                    orientation = state.orientation,
                    trackedTargetId = state.trackedTargetId,
                    nightVision = nightVision,
                    onSelectTarget = viewModel::selectTarget,
                )
            }
        }

        // 2-4. Dome & AR Spatial HUD layers (hidden in top-down Radar mode)
        if (state.viewMode != SkyViewMode.RADAR_MAP) {
            SkyHudVectorOverlay(
                targets = state.projectedTargets,
                lockedTargetId = state.lockedTarget?.skyObject?.id,
                trackedTargetId = state.trackedTargetId,
                orientation = state.orientation,
                horizontalFovDeg = activeHFov,
                verticalFovDeg = activeVFov,
                showTrails = state.settings.showTrails,
                isLowLight = state.isLowLightSky,
                nightVision = nightVision,
                opticalSnapHint = if (state.viewMode == SkyViewMode.AR_CAMERA) state.opticalSnapHint else null,
            )

            FloatingSkyTagsLayer(
                targets = state.projectedTargets,
                clusters = state.hudClusters,
                lockedTargetId = state.lockedTarget?.skyObject?.id,
                trackedTargetId = state.trackedTargetId,
                unitSystem = state.settings.unitSystem,
                isLowLight = state.isLowLightSky,
                nightVision = nightVision,
                onSelectTarget = viewModel::selectTarget,
                onSelectCluster = viewModel::selectCluster,
            )

            if (state.settings.showEdgeArrows) {
                EdgeArrowsOverlay(
                    targets = state.projectedTargets,
                    trackedTargetId = state.trackedTargetId,
                    viewportWidthPx = viewportWidthPx,
                    viewportHeightPx = viewportHeightPx,
                    isLowLight = state.isLowLightSky,
                    nightVision = nightVision,
                    onSelectTarget = viewModel::selectTarget,
                )
            }
        }

        // 5. Top Adaptive Sky Glass Telemetry & Mode Switcher Bar
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // Heading & Status Glass Pill
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .clip(RoundedCornerShape(16.dp))
                        .background(glassBg)
                        .border(1.dp, glassBorder, RoundedCornerShape(16.dp))
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                ) {
                    val statusColor = when {
                        nightVision -> SkyPalette.NightVisionRed
                        state.rewindOffsetSeconds > 0 -> SkyPalette.RocketAmber
                        state.settings.simulatorEnabled -> SkyPalette.RocketAmber
                        state.isOffline -> SkyPalette.AlertRed
                        else -> SkyPalette.DroneEmerald
                    }
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(statusColor),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Column {
                        Text(
                            text = "${"%03d".format(state.orientation.azimuthDeg.roundToInt())}° ${GeoMath.cardinalDirection(state.orientation.azimuthDeg)}  ·  EL ${"%+.0f".format(state.orientation.pitchDeg)}°",
                            style = TelemetryMonoStyle.copy(
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = SkyPalette.TextPrimary,
                            ),
                        )
                        val modeSubtitle = when {
                            state.rewindOffsetSeconds > 0 -> "REWIND -${formatRewindOffset(state.rewindOffsetSeconds)}"
                            nightVision -> "NIGHT VISION · RED ASTRONOMY"
                            state.settings.simulatorEnabled -> "VIRTUAL SKY SIM · DRAG TO AIM"
                            state.isOffline -> "OFFLINE · SPACE & LOCAL MODE"
                            state.isLiveGps -> "LIVE SKY · TRUE NORTH"
                            else -> "ESTIMATED LOC · LIVE SKY"
                        }
                        Text(
                            text = modeSubtitle,
                            style = TelemetryMonoStyle.copy(fontSize = 9.sp, color = SkyPalette.TextSecondary),
                        )
                    }
                }

                // Right Controls: 3-Way Mode Toggle (Dome / AR / Radar) + Night Vision + Calibrate + Settings
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    TriModeTogglePill(
                        viewMode = state.viewMode,
                        primaryAccent = primaryAccent,
                        glassBg = glassBg,
                        glassBorder = glassBorder,
                        onSelectDome = { viewModel.setViewMode(SkyViewMode.VIRTUAL_DOME) },
                        onSelectAr = {
                            if (hasCameraPermission) {
                                viewModel.setViewMode(SkyViewMode.AR_CAMERA)
                            } else {
                                cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                            }
                        },
                        onSelectRadar = { viewModel.setViewMode(SkyViewMode.RADAR_MAP) },
                    )
                    GlassIconButton(
                        icon = Icons.Rounded.NightlightRound,
                        contentDescription = "Night Vision",
                        tint = if (nightVision) SkyPalette.NightVisionRed else SkyPalette.TextPrimary,
                        glassBg = glassBg,
                        glassBorder = if (nightVision) SkyPalette.NightVisionRed else glassBorder,
                        onClick = { viewModel.setNightVisionEnabled(!nightVision) },
                    )
                    GlassIconButton(
                        icon = Icons.Rounded.MyLocation,
                        contentDescription = "Calibrate Compass",
                        tint = SkyPalette.TextPrimary,
                        glassBg = glassBg,
                        glassBorder = glassBorder,
                        onClick = { viewModel.openCalibrationSheet(true) },
                    )
                    GlassIconButton(
                        icon = Icons.Rounded.Settings,
                        contentDescription = "Settings",
                        tint = SkyPalette.TextPrimary,
                        glassBg = glassBg,
                        glassBorder = glassBorder,
                        onClick = { viewModel.openSettingsSheet(true) },
                    )
                }
            }

            // Category Filter Chips with live counts + 1-tap AR Range declutter chip
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (state.viewMode != SkyViewMode.RADAR_MAP) {
                    val rangePreset = state.settings.arRangePreset
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .clip(RoundedCornerShape(14.dp))
                            .background(primaryAccent.copy(alpha = 0.16f))
                            .border(1.dp, primaryAccent.copy(alpha = 0.7f), RoundedCornerShape(14.dp))
                            .clickable { viewModel.cycleArRangePreset() }
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                    ) {
                        Text(
                            text = "RANGE ${rangePreset.shortLabel}",
                            style = TelemetryMonoStyle.copy(
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = primaryAccent,
                            ),
                        )
                    }
                }
                for (cat in SkyCategory.entries) {
                    val enabled = cat in state.settings.enabledCategories
                    val count = state.countsByCategory[cat] ?: 0
                    val accent = SkyPalette.colorFor(cat, state.isLowLightSky, nightVision)
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (enabled) accent.copy(alpha = 0.2f) else glassBg)
                            .border(
                                width = 1.dp,
                                color = if (enabled) accent.copy(alpha = 0.75f) else glassBorder,
                                shape = RoundedCornerShape(14.dp),
                            )
                            .clickable { viewModel.toggleCategory(cat) }
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(if (enabled) accent else SkyPalette.TextMuted),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "${cat.label} $count",
                            style = TelemetryMonoStyle.copy(
                                fontSize = 10.sp,
                                color = if (enabled) SkyPalette.TextPrimary else SkyPalette.TextMuted,
                            ),
                        )
                    }
                }
            }

            // Magnetic interference warning chip (real hardware compass low accuracy)
            val lowCompass = !state.settings.simulatorEnabled &&
                state.hasOrientationSensors &&
                state.orientation.compassAccuracy <= SensorManager.SENSOR_STATUS_ACCURACY_LOW
            AnimatedVisibility(visible = lowCompass) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(SkyPalette.RocketAmber.copy(alpha = 0.2f))
                        .border(1.dp, SkyPalette.RocketAmber.copy(alpha = 0.75f), RoundedCornerShape(12.dp))
                        .clickable { viewModel.openCalibrationSheet(true) }
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.WarningAmber,
                        contentDescription = null,
                        tint = SkyPalette.RocketAmber,
                        modifier = Modifier.size(14.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "COMPASS INTERFERENCE · FIGURE-8 OR TAP TO CALIBRATE",
                        style = TelemetryMonoStyle.copy(fontSize = 9.sp, color = SkyPalette.RocketAmber),
                    )
                }
            }

            // Live "HEADS UP!" proximity alert (ISS overhead, rocket launching, rare nearby aircraft)
            val alert = state.headsUpAlert
            AnimatedVisibility(visible = alert != null) {
                if (alert != null) {
                    val alertColor = if (nightVision) SkyPalette.NightVisionAmber else SkyPalette.CelestialGold
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(alertColor.copy(alpha = 0.18f))
                            .border(1.dp, alertColor.copy(alpha = 0.78f), RoundedCornerShape(12.dp))
                            .clickable { viewModel.trackAndLocate(alert.target) }
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.NotificationsActive,
                            contentDescription = null,
                            tint = alertColor,
                            modifier = Modifier.size(14.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = alert.title,
                            style = TelemetryMonoStyle.copy(
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = alertColor,
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Dismiss alert",
                            tint = SkyPalette.TextSecondary,
                            modifier = Modifier
                                .size(16.dp)
                                .clickable { viewModel.dismissHeadsUpAlert(alert.target.skyObject.id) },
                        )
                    }
                }
            }

            // Transient feedback banner (Sighting logged / Postcard saved + 1-tap Share / Calibrated)
            AnimatedVisibility(visible = state.statusBanner != null) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(glassBg)
                        .border(1.dp, primaryAccent.copy(alpha = 0.7f), RoundedCornerShape(12.dp))
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                ) {
                    Text(
                        text = state.statusBanner.orEmpty(),
                        style = TelemetryMonoStyle.copy(
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = primaryAccent,
                        ),
                    )
                    val shareUri = state.lastSavedPostcardUri
                    if (!shareUri.isNullOrBlank()) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(primaryAccent)
                                .clickable {
                                    val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                        type = "image/png"
                                        putExtra(Intent.EXTRA_STREAM, Uri.parse(shareUri))
                                        putExtra(Intent.EXTRA_TEXT, "Captured with Look Up!")
                                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                    }
                                    runCatching {
                                        context.startActivity(Intent.createChooser(shareIntent, "Share Sky Postcard"))
                                    }
                                }
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Share,
                                contentDescription = "Share",
                                tint = SkyPalette.DeepObsidian,
                                modifier = Modifier.size(12.dp),
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "SHARE",
                                style = TelemetryMonoStyle.copy(
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = SkyPalette.DeepObsidian,
                                ),
                            )
                        }
                    }
                }
            }
        }

        // 6. Bottom Controls: Phase 2 Action Pills + Optional Sky Rewind Scrubber + Auto-Lock Card
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            // Quick-access action strip (Search, SkyDex, Passes, Rewind, AR Photo Snap, CV Lock)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(7.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ActionChipPill(
                    icon = Icons.Rounded.Search,
                    label = "SEARCH",
                    accent = primaryAccent,
                    glassBg = glassBg,
                    glassBorder = glassBorder,
                    onClick = { viewModel.openSearchSheet(true) },
                )
                ActionChipPill(
                    icon = Icons.Rounded.SkipNext,
                    label = "NEXT",
                    accent = primaryAccent,
                    glassBg = glassBg,
                    glassBorder = glassBorder,
                    onClick = viewModel::cycleNextOverheadTarget,
                )
                ActionChipPill(
                    icon = Icons.Rounded.AutoStories,
                    label = "SKYDEX ${state.sightings.size}",
                    accent = primaryAccent,
                    glassBg = glassBg,
                    glassBorder = glassBorder,
                    onClick = { viewModel.openSkyDexSheet(true) },
                )
                ActionChipPill(
                    icon = Icons.Rounded.Event,
                    label = "PASSES",
                    accent = if (nightVision) SkyPalette.NightVisionRed else SkyPalette.SpaceViolet,
                    glassBg = glassBg,
                    glassBorder = glassBorder,
                    onClick = { viewModel.openScheduleSheet(true) },
                )
                ActionChipPill(
                    icon = Icons.Rounded.History,
                    label = if (state.rewindOffsetSeconds > 0) "-${formatRewindOffset(state.rewindOffsetSeconds)}" else "REWIND",
                    accent = if (state.showRewindBar) SkyPalette.RocketAmber else primaryAccent,
                    glassBg = glassBg,
                    glassBorder = if (state.showRewindBar) SkyPalette.RocketAmber else glassBorder,
                    onClick = viewModel::toggleRewindBar,
                )
                ActionChipPill(
                    icon = Icons.Rounded.RecordVoiceOver,
                    label = if (state.settings.voiceSpotterEnabled) "VOICE ON" else "VOICE",
                    accent = if (state.settings.voiceSpotterEnabled) SkyPalette.DroneEmerald else primaryAccent,
                    glassBg = glassBg,
                    glassBorder = if (state.settings.voiceSpotterEnabled) SkyPalette.DroneEmerald else glassBorder,
                    onClick = { viewModel.setVoiceSpotterEnabled(!state.settings.voiceSpotterEnabled) },
                )
                val snapTarget = state.lockedTarget ?: state.projectedTargets.firstOrNull { it.isOnScreen }
                if (state.viewMode == SkyViewMode.AR_CAMERA && hasCameraPermission && snapTarget != null) {
                    ActionChipPill(
                        icon = Icons.Rounded.PhotoCamera,
                        label = "SNAP AR",
                        accent = SkyPalette.CelestialGold,
                        glassBg = glassBg,
                        glassBorder = SkyPalette.CelestialGold.copy(alpha = 0.7f),
                        onClick = {
                            val liveBmp = arSnapshotProvider?.invoke()
                            viewModel.savePostcard(snapTarget, liveBmp)
                        },
                    )
                }
                if (state.viewMode == SkyViewMode.AR_CAMERA && state.opticalSnapHint != null) {
                    Text(
                        text = "CV LOCK",
                        style = TelemetryMonoStyle.copy(
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold,
                            color = SkyPalette.DroneEmerald,
                        ),
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(SkyPalette.DroneEmerald.copy(alpha = 0.16f))
                            .border(1.dp, SkyPalette.DroneEmerald.copy(alpha = 0.7f), RoundedCornerShape(10.dp))
                            .padding(horizontal = 8.dp, vertical = 5.dp),
                    )
                }
            }

            // Interactive 15-minute Sky Rewind Scrubber
            AnimatedVisibility(visible = state.showRewindBar) {
                SkyRewindScrubberCard(
                    offsetSeconds = state.rewindOffsetSeconds,
                    accent = if (nightVision) SkyPalette.NightVisionRed else SkyPalette.RocketAmber,
                    glassBg = glassBg,
                    glassBorder = glassBorder,
                    onOffsetChanged = viewModel::setRewindOffsetSeconds,
                    onJumpLive = { viewModel.setRewindOffsetSeconds(0) },
                )
            }

            val locked = state.lockedTarget
            if (locked != null) {
                AutoLockTelemetryCard(
                    target = locked,
                    unitSystem = state.settings.unitSystem,
                    isLowLight = state.isLowLightSky,
                    nightVision = nightVision,
                    onClick = { viewModel.selectTarget(locked) },
                )
            } else {
                IdleSkyStatusBar(
                    totalObjects = state.projectedTargets.size,
                    simulatorEnabled = state.settings.simulatorEnabled,
                    isOffline = state.isOffline,
                    primaryAccent = primaryAccent,
                    glassBg = glassBg,
                    glassBorder = glassBorder,
                    onToggleSimulator = { viewModel.setSimulatorEnabled(!state.settings.simulatorEnabled) },
                    onRefresh = viewModel::refreshFeeds,
                )
            }
        }

        // 7. Modal Bottom Sheets: Target Details, Calibration, Settings, SkyDex, Schedule
        val selected = state.selectedTarget
        if (selected != null) {
            TargetDetailSheet(
                target = selected,
                unitSystem = state.settings.unitSystem,
                isTracked = state.trackedTargetId == selected.skyObject.id,
                nightVision = nightVision,
                stationCrew = state.selectedStationCrew,
                onToggleTrack = { viewModel.toggleTrackTarget(selected.skyObject.id) },
                onLogSighting = { viewModel.logSighting(selected) },
                onSavePostcard = {
                    val liveBmp = if (state.viewMode == SkyViewMode.AR_CAMERA) arSnapshotProvider?.invoke() else null
                    viewModel.savePostcard(selected, liveBmp)
                },
                onCalibrateToBody = { body ->
                    viewModel.calibrateToCelestialBody(body)
                    viewModel.dismissTargetSheet()
                },
                onDismiss = viewModel::dismissTargetSheet,
            )
        }

        if (state.showCalibrationSheet) {
            CalibrationSheet(
                calibration = state.settings.calibration,
                calibrationTargets = state.calibrationTargets,
                onCalibrateToBody = viewModel::calibrateToCelestialBody,
                onNudgeAzimuth = viewModel::nudgeAzimuth,
                onReset = viewModel::resetCalibration,
                onDismiss = { viewModel.openCalibrationSheet(false) },
            )
        }

        if (state.showSettingsSheet) {
            SettingsSheet(
                settings = state.settings,
                onUnitSelected = viewModel::setUnitSystem,
                onArRangeSelected = viewModel::setArRangePreset,
                onHideGroundAircraftToggled = viewModel::setHideGroundAircraft,
                onSimulatorToggled = viewModel::setSimulatorEnabled,
                onDroneScanToggled = { enable ->
                    if (enable && !viewModel.hasBluetoothScanPermission()) {
                        val perm = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                            Manifest.permission.BLUETOOTH_SCAN
                        } else {
                            Manifest.permission.ACCESS_FINE_LOCATION
                        }
                        btPermissionLauncher.launch(perm)
                    } else {
                        viewModel.setDroneScanEnabled(enable)
                    }
                },
                onTrailsToggled = viewModel::setShowTrails,
                onEdgeArrowsToggled = viewModel::setShowEdgeArrows,
                onNightVisionToggled = viewModel::setNightVisionEnabled,
                onOpticalSnapToggled = viewModel::setOpticalSnapEnabled,
                onVoiceSpotterToggled = viewModel::setVoiceSpotterEnabled,
                onLocalAdsbUrlChanged = viewModel::setLocalAdsbUrl,
                onDismiss = { viewModel.openSettingsSheet(false) },
            )
        }

        if (state.showSkyDexSheet) {
            SkyDexSheet(
                sightings = state.sightings,
                nightVision = nightVision,
                onDeleteSighting = viewModel::deleteSighting,
                onDismiss = { viewModel.openSkyDexSheet(false) },
            )
        }

        if (state.showScheduleSheet) {
            SkyScheduleSheet(
                passes = state.upcomingPasses,
                launches = state.upcomingLaunches,
                skyWeather = state.skyWeather,
                nightVision = nightVision,
                onDismiss = { viewModel.openScheduleSheet(false) },
            )
        }

        if (state.showSearchSheet) {
            SkySearchSheet(
                targets = state.projectedTargets,
                unitSystem = state.settings.unitSystem,
                trackedTargetId = state.trackedTargetId,
                nightVision = nightVision,
                onSelectAndInspect = viewModel::selectTarget,
                onTrackAndLocate = viewModel::trackAndLocate,
                onDismiss = { viewModel.openSearchSheet(false) },
            )
        }

        val clusterTargets = state.selectedClusterTargets
        if (clusterTargets.isNotEmpty()) {
            ClusterPickerSheet(
                targets = clusterTargets,
                unitSystem = state.settings.unitSystem,
                isLowLight = state.isLowLightSky,
                nightVision = nightVision,
                onSelectTarget = { target ->
                    viewModel.dismissClusterSheet()
                    viewModel.selectTarget(target)
                },
                onDismiss = viewModel::dismissClusterSheet,
            )
        }
    }
}

@Composable
private fun ActionChipPill(
    icon: ImageVector,
    label: String,
    accent: Color,
    glassBg: Color,
    glassBorder: Color,
    onClick: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .clip(RoundedCornerShape(14.dp))
            .background(glassBg)
            .border(1.dp, glassBorder, RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
    ) {
        Icon(imageVector = icon, contentDescription = label, tint = accent, modifier = Modifier.size(14.dp))
        Spacer(modifier = Modifier.width(5.dp))
        Text(
            text = label,
            style = TelemetryMonoStyle.copy(fontSize = 10.sp, fontWeight = FontWeight.Bold, color = SkyPalette.TextPrimary),
        )
    }
}

@Composable
private fun SkyRewindScrubberCard(
    offsetSeconds: Int,
    accent: Color,
    glassBg: Color,
    glassBorder: Color,
    onOffsetChanged: (Int) -> Unit,
    onJumpLive: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(glassBg)
            .border(1.dp, glassBorder, RoundedCornerShape(16.dp))
            .padding(horizontal = 14.dp, vertical = 8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = if (offsetSeconds == 0) "SKY REWIND · LIVE" else "SKY REWIND · -${formatRewindOffset(offsetSeconds)}",
                style = TelemetryMonoStyle.copy(fontSize = 10.sp, fontWeight = FontWeight.Bold, color = accent),
            )
            Text(
                text = "JUMP LIVE",
                style = TelemetryMonoStyle.copy(fontSize = 10.sp, color = SkyPalette.TextPrimary),
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(accent.copy(alpha = 0.2f))
                    .clickable(onClick = onJumpLive)
                    .padding(horizontal = 8.dp, vertical = 3.dp),
            )
        }
        // Slider runs from 900s ago (left) to 0s LIVE (right)
        Slider(
            value = (900 - offsetSeconds).toFloat(),
            onValueChange = { value -> onOffsetChanged((900f - value).roundToInt()) },
            valueRange = 0f..900f,
            colors = SliderDefaults.colors(
                thumbColor = accent,
                activeTrackColor = accent,
                inactiveTrackColor = accent.copy(alpha = 0.25f),
            ),
        )
    }
}

@Composable
private fun FloatingSkyTagsLayer(
    targets: List<ProjectedSkyTarget>,
    clusters: List<SkyCluster>,
    lockedTargetId: String?,
    trackedTargetId: String?,
    unitSystem: UnitSystem,
    isLowLight: Boolean,
    nightVision: Boolean,
    onSelectTarget: (ProjectedSkyTarget) -> Unit,
    onSelectCluster: (SkyCluster) -> Unit,
) {
    val density = LocalDensity.current.density
    val halfCardW = 68f * density
    val halfCardH = 22f * density
    val halfDotHit = 18f * density
    val halfClusterW = 46f * density
    val halfClusterH = 14f * density

    val cardBg = when {
        nightVision -> SkyPalette.NightVisionSurface
        isLowLight -> SkyPalette.NightGlassSurface
        else -> SkyPalette.GlassSurface
    }

    Box(modifier = Modifier.fillMaxSize()) {
        // 1. Invisible touch hit-targets for DOT_ONLY sky objects so every dot stays tappable
        for (target in targets) {
            if (!target.isOnScreen || target.labelLod != LabelLod.DOT_ONLY) continue
            Box(
                modifier = Modifier
                    .offset {
                        IntOffset(
                            (target.screenX - halfDotHit).roundToInt(),
                            (target.screenY - halfDotHit).roundToInt(),
                        )
                    }
                    .size(36.dp)
                    .clickable { onSelectTarget(target) },
            )
        }

        // 2. Horizon / airport cluster badges ("+8 flights")
        for (cluster in clusters) {
            val primaryCat = cluster.targets.firstOrNull()?.skyObject?.category ?: SkyCategory.AIRCRAFT
            val allAircraft = cluster.targets.all { it.skyObject.category == SkyCategory.AIRCRAFT }
            val accent = SkyPalette.colorFor(primaryCat, isLowLight, nightVision)
            val label = if (allAircraft) "+${cluster.targets.size} flights" else "+${cluster.targets.size} nearby"

            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .offset {
                        IntOffset(
                            (cluster.centerX - halfClusterW).roundToInt(),
                            (cluster.centerY - halfClusterH).roundToInt(),
                        )
                    }
                    .clip(RoundedCornerShape(14.dp))
                    .background(cardBg)
                    .border(1.2.dp, accent.copy(alpha = 0.8f), RoundedCornerShape(14.dp))
                    .clickable { onSelectCluster(cluster) }
                    .padding(horizontal = 10.dp, vertical = 5.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(accent),
                )
                Spacer(modifier = Modifier.width(5.dp))
                Text(
                    text = label,
                    style = TelemetryMonoStyle.copy(
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = accent,
                    ),
                    maxLines = 1,
                )
            }
        }

        // 3. Full 2-line glass cards for top-priority / non-overlapping targets
        for (target in targets) {
            if (!target.isOnScreen || target.labelLod != LabelLod.FULL_CARD) continue
            val obj = target.skyObject
            val accent = SkyPalette.colorFor(obj.category, isLowLight, nightVision)
            val isFocused = obj.id == lockedTargetId || obj.id == trackedTargetId
            val compactMetric = compactTagMetric(target, unitSystem)

            Column(
                modifier = Modifier
                    .offset {
                        IntOffset(
                            (target.declutteredX - halfCardW).roundToInt(),
                            (target.declutteredY - halfCardH).roundToInt(),
                        )
                    }
                    .widthIn(min = 104.dp, max = 136.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(cardBg)
                    .border(
                        width = if (isFocused) 1.5.dp else 1.dp,
                        color = accent.copy(alpha = if (isFocused) 0.95f else 0.45f),
                        shape = RoundedCornerShape(10.dp),
                    )
                    .clickable { onSelectTarget(target) }
                    .padding(horizontal = 8.dp, vertical = 4.dp),
            ) {
                Text(
                    text = obj.displayName,
                    style = TelemetryMonoStyle.copy(
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (isFocused) accent else SkyPalette.TextPrimary,
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = compactMetric,
                    style = TelemetryMonoStyle.copy(fontSize = 9.sp, color = SkyPalette.TextSecondary),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ClusterPickerSheet(
    targets: List<ProjectedSkyTarget>,
    unitSystem: UnitSystem,
    isLowLight: Boolean,
    nightVision: Boolean,
    onSelectTarget: (ProjectedSkyTarget) -> Unit,
    onDismiss: () -> Unit,
) {
    val containerColor = if (nightVision) SkyPalette.NightVisionSurface else SkyPalette.GlassSurfaceHigh
    val accentColor = if (nightVision) SkyPalette.NightVisionRed else SkyPalette.CyanAccent

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = containerColor,
        contentColor = SkyPalette.TextPrimary,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp)
                .padding(bottom = 26.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = "CLUSTERED SKY TRAFFIC (${targets.size})",
                style = TelemetryMonoStyle.copy(
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = accentColor,
                ),
            )
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                items(targets, key = { it.skyObject.id }) { target ->
                    val obj = target.skyObject
                    val catAccent = SkyPalette.colorFor(obj.category, isLowLight, nightVision)
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0xFF0C1829))
                            .border(1.dp, catAccent.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
                            .clickable { onSelectTarget(target) }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = obj.displayName,
                                style = TelemetryMonoStyle.copy(
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = SkyPalette.TextPrimary,
                                ),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = obj.subtitle,
                                style = MaterialTheme.typography.bodyMedium,
                                fontSize = 11.sp,
                                color = SkyPalette.TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                text = compactTagMetric(target, unitSystem),
                                style = TelemetryMonoStyle.copy(
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = catAccent,
                                ),
                            )
                            Text(
                                text = "EL ${target.horizontal.elevationDeg.roundToInt()}° · ${target.horizontal.azimuthDeg.roundToInt()}°",
                                style = TelemetryMonoStyle.copy(fontSize = 9.sp, color = SkyPalette.TextMuted),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AutoLockTelemetryCard(
    target: ProjectedSkyTarget,
    unitSystem: UnitSystem,
    isLowLight: Boolean,
    nightVision: Boolean,
    onClick: () -> Unit,
) {
    val obj = target.skyObject
    val accent = SkyPalette.colorFor(obj.category, isLowLight, nightVision)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(
                when {
                    nightVision -> SkyPalette.NightVisionSurface
                    isLowLight -> SkyPalette.NightGlassSurface
                    else -> SkyPalette.GlassSurfaceHigh
                },
            )
            .border(1.5.dp, accent.copy(alpha = 0.85f), RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "LOCKED · ${obj.category.label.uppercase()}",
                style = TelemetryMonoStyle.copy(fontSize = 10.sp, color = accent),
            )
            Text(
                text = obj.displayName,
                style = MaterialTheme.typography.titleMedium,
                color = SkyPalette.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = obj.subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = SkyPalette.TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column(horizontalAlignment = Alignment.End) {
            Text(
                text = compactTagMetric(target, unitSystem),
                style = TelemetryMonoStyle.copy(
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = accent,
                ),
            )
            Text(
                text = "TAP FOR DETAILS →",
                style = TelemetryMonoStyle.copy(fontSize = 9.sp, color = SkyPalette.TextMuted),
            )
        }
    }
}

@Composable
private fun IdleSkyStatusBar(
    totalObjects: Int,
    simulatorEnabled: Boolean,
    isOffline: Boolean,
    primaryAccent: Color,
    glassBg: Color,
    glassBorder: Color,
    onToggleSimulator: () -> Unit,
    onRefresh: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(glassBg)
            .border(1.dp, glassBorder, RoundedCornerShape(16.dp))
            .padding(horizontal = 14.dp, vertical = 10.dp),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "POINT AT THE SKY · $totalObjects OBJECTS IN RANGE",
                style = TelemetryMonoStyle.copy(fontSize = 10.sp, color = primaryAccent),
            )
            Text(
                text = if (simulatorEnabled) {
                    "Drag anywhere to pan across simulated flights, ISS, rocket & drone"
                } else if (isOffline) {
                    "Offline: SGP4 satellites & planets active · Tap Sim for demo sky"
                } else {
                    "Center crosshair on any flying object or tap a tag to inspect"
                },
                style = MaterialTheme.typography.bodyMedium,
                fontSize = 12.sp,
                color = SkyPalette.TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(modifier = Modifier.width(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = if (simulatorEnabled) "LIVE" else "SIM",
                style = TelemetryMonoStyle.copy(
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (simulatorEnabled) SkyPalette.RocketAmber else primaryAccent,
                ),
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(primaryAccent.copy(alpha = 0.14f))
                    .clickable(onClick = onToggleSimulator)
                    .padding(horizontal = 9.dp, vertical = 6.dp),
            )
            AnimatedVisibility(visible = !simulatorEnabled) {
                IconButton(onClick = onRefresh, modifier = Modifier.size(30.dp)) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = "Refresh",
                        tint = SkyPalette.TextSecondary,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun TriModeTogglePill(
    viewMode: SkyViewMode,
    primaryAccent: Color,
    glassBg: Color,
    glassBorder: Color,
    onSelectDome: () -> Unit,
    onSelectAr: () -> Unit,
    onSelectRadar: () -> Unit,
) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(16.dp))
            .background(glassBg)
            .border(1.dp, glassBorder, RoundedCornerShape(16.dp))
            .padding(2.dp),
    ) {
        ModeChip(
            icon = Icons.Rounded.Explore,
            label = "DOME",
            active = viewMode == SkyViewMode.VIRTUAL_DOME,
            accent = primaryAccent,
            onClick = onSelectDome,
        )
        ModeChip(
            icon = Icons.Rounded.CameraAlt,
            label = "AR",
            active = viewMode == SkyViewMode.AR_CAMERA,
            accent = primaryAccent,
            onClick = onSelectAr,
        )
        ModeChip(
            icon = Icons.Rounded.Radar,
            label = "RADAR",
            active = viewMode == SkyViewMode.RADAR_MAP,
            accent = primaryAccent,
            onClick = onSelectRadar,
        )
    }
}

@Composable
private fun ModeChip(
    icon: ImageVector,
    label: String,
    active: Boolean,
    accent: Color,
    onClick: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .clip(RoundedCornerShape(13.dp))
            .background(if (active) accent else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 7.dp, vertical = 6.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = if (active) SkyPalette.DeepObsidian else SkyPalette.TextSecondary,
            modifier = Modifier.size(13.dp),
        )
        Spacer(modifier = Modifier.width(3.dp))
        Text(
            text = label,
            style = TelemetryMonoStyle.copy(
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                color = if (active) SkyPalette.DeepObsidian else SkyPalette.TextSecondary,
            ),
        )
    }
}

@Composable
private fun GlassIconButton(
    icon: ImageVector,
    contentDescription: String,
    tint: Color,
    glassBg: Color,
    glassBorder: Color,
    onClick: () -> Unit,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(34.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(glassBg)
            .border(1.dp, glassBorder, RoundedCornerShape(12.dp))
            .clickable(onClick = onClick),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.size(17.dp),
        )
    }
}

@Composable
private fun CameraPermissionFallback(
    onGrantCamera: () -> Unit,
    onReturnToDome: () -> Unit,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .fillMaxSize()
            .background(SkyPalette.DeepObsidian)
            .padding(32.dp),
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .clip(RoundedCornerShape(20.dp))
                .background(SkyPalette.GlassSurfaceHigh)
                .border(1.dp, SkyPalette.GlassBorder, RoundedCornerShape(20.dp))
                .padding(24.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.Tune,
                contentDescription = null,
                tint = SkyPalette.CyanAccent,
                modifier = Modifier.size(36.dp),
            )
            Text(
                text = "Camera Needed for Sky Glass AR",
                style = MaterialTheme.typography.titleMedium,
                color = SkyPalette.TextPrimary,
            )
            Text(
                text = "Grant Camera permission to overlay live flight, space station, and rocket tags onto the real sky—or keep using Virtual Sky Dome without camera access.",
                style = MaterialTheme.typography.bodyMedium,
                color = SkyPalette.TextSecondary,
            )
            Spacer(modifier = Modifier.height(4.dp))
            Button(
                onClick = onGrantCamera,
                colors = ButtonDefaults.buttonColors(
                    containerColor = SkyPalette.CyanAccent,
                    contentColor = SkyPalette.DeepObsidian,
                ),
            ) {
                Text("Enable Camera AR", fontWeight = FontWeight.SemiBold)
            }
            Text(
                text = "Return to Virtual Sky Dome",
                style = TelemetryMonoStyle.copy(fontSize = 11.sp, color = SkyPalette.TextSecondary),
                modifier = Modifier
                    .clickable(onClick = onReturnToDome)
                    .padding(8.dp),
            )
        }
    }
}

private fun formatRewindOffset(seconds: Int): String {
    val m = seconds / 60
    val s = seconds % 60
    return if (m > 0) "${m}m ${"%02d".format(s)}s" else "${s}s"
}

private fun compactTagMetric(target: ProjectedSkyTarget, unitSystem: UnitSystem): String {
    return when (val obj = target.skyObject) {
        is SkyObject.Aircraft -> {
            val alt = UnitFormatter.formatAltitude(obj.position.altitudeMeters, SkyCategory.AIRCRAFT, unitSystem)
            val dist = UnitFormatter.formatDistance(target.horizontal.slantRangeMeters, unitSystem)
            "$alt · $dist"
        }
        is SkyObject.Satellite -> {
            val alt = UnitFormatter.formatAltitude(obj.position.altitudeMeters, SkyCategory.SATELLITE, unitSystem)
            val vis = if (obj.isSunlit) "Sunlit" else "Shadow"
            "$alt · $vis"
        }
        is SkyObject.RocketLaunch -> {
            UnitFormatter.formatMissionClock(obj.netEpochMs, System.currentTimeMillis())
        }
        is SkyObject.Drone -> {
            val alt = UnitFormatter.formatAltitude(obj.position.altitudeMeters, SkyCategory.DRONE, unitSystem)
            val dist = UnitFormatter.formatDistance(target.horizontal.slantRangeMeters, unitSystem)
            "$alt · $dist"
        }
        is SkyObject.CelestialBody -> {
            "Mag ${"%.1f".format(obj.apparentMagnitude)} · El ${target.horizontal.elevationDeg.roundToInt()}°"
        }
    }
}
