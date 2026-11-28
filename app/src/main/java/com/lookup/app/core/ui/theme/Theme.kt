package com.lookup.app.core.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.lookup.app.core.model.SkyCategory

object SkyPalette {
    val DeepObsidian = Color(0xFF060B13)
    val TwilightZenith = Color(0xFF0A1426)
    val HorizonGlow = Color(0xFF12233D)
    val GroundSlate = Color(0xFF0A0E14)

    val GlassSurface = Color(0xCC0C1524)
    val GlassSurfaceHigh = Color(0xE6101C30)
    val GlassBorder = Color(0x4064B5F6)
    val NightGlassSurface = Color(0xD6120B0D)
    val NightGlassBorder = Color(0x45F59E0B)

    // True Red-Light Astronomy Night Vision palette (preserves dark-adapted eyes)
    val NightVisionRed = Color(0xFFFF4D5A)
    val NightVisionAmber = Color(0xFFFF7A59)
    val NightVisionSurface = Color(0xE6140407)
    val NightVisionBorder = Color(0x66FF4D5A)

    val CyanAccent = Color(0xFF38BDF8)
    val SpaceViolet = Color(0xFFC084FC)
    val RocketAmber = Color(0xFFFB923C)
    val DroneEmerald = Color(0xFF34D399)
    val CelestialGold = Color(0xFFFACC15)
    val AlertRed = Color(0xFFFB7185)

    val TextPrimary = Color(0xFFF1F5F9)
    val TextSecondary = Color(0xFF94A3B8)
    val TextMuted = Color(0xFF64748B)

    fun colorFor(
        category: SkyCategory,
        isLowLight: Boolean = false,
        nightVision: Boolean = false,
    ): Color {
        if (nightVision) {
            return when (category) {
                SkyCategory.AIRCRAFT -> NightVisionRed
                SkyCategory.SATELLITE -> Color(0xFFFF6B7A)
                SkyCategory.ROCKET_LAUNCH -> NightVisionAmber
                SkyCategory.DRONE -> Color(0xFFE11D48)
                SkyCategory.CELESTIAL -> Color(0xFFFF9A76)
            }
        }
        val base = when (category) {
            SkyCategory.AIRCRAFT -> CyanAccent
            SkyCategory.SATELLITE -> SpaceViolet
            SkyCategory.ROCKET_LAUNCH -> RocketAmber
            SkyCategory.DRONE -> DroneEmerald
            SkyCategory.CELESTIAL -> CelestialGold
        }
        return if (isLowLight) base.copy(alpha = 0.88f) else base
    }
}

val TelemetryMonoStyle = TextStyle(
    fontFamily = FontFamily.Monospace,
    fontWeight = FontWeight.Medium,
    letterSpacing = 0.6.sp,
)

private val AdaptiveSkyDarkScheme = darkColorScheme(
    primary = SkyPalette.CyanAccent,
    onPrimary = SkyPalette.DeepObsidian,
    secondary = SkyPalette.SpaceViolet,
    onSecondary = SkyPalette.DeepObsidian,
    tertiary = SkyPalette.RocketAmber,
    background = SkyPalette.DeepObsidian,
    onBackground = SkyPalette.TextPrimary,
    surface = SkyPalette.GlassSurfaceHigh,
    onSurface = SkyPalette.TextPrimary,
    surfaceVariant = Color(0xFF152236),
    onSurfaceVariant = SkyPalette.TextSecondary,
    outline = SkyPalette.GlassBorder,
)

private val LookUpTypography = Typography(
    titleLarge = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 20.sp,
        letterSpacing = 0.2.sp,
    ),
    titleMedium = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        letterSpacing = 0.2.sp,
    ),
    bodyMedium = TextStyle(
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp,
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        letterSpacing = 0.7.sp,
    ),
    labelSmall = TextStyle(
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.Medium,
        fontSize = 10.sp,
        letterSpacing = 0.5.sp,
    ),
)

@Composable
fun LookUpTheme(
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = AdaptiveSkyDarkScheme,
        typography = LookUpTypography,
        content = content,
    )
}
