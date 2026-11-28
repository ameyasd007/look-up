package com.lookup.app.feature.skydex

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.os.Environment
import android.provider.MediaStore
import com.lookup.app.core.math.GeoMath
import com.lookup.app.core.math.UnitFormatter
import com.lookup.app.core.model.ProjectedSkyTarget
import com.lookup.app.core.model.SkyObject
import com.lookup.app.core.model.UnitSystem
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Generates a stylized, shareable "Sky Postcard" PNG with telemetry watermark
 * and saves it cleanly into Android MediaStore (Pictures/LookUp).
 */
object SkyPostcardGenerator {

    fun savePostcard(
        context: Context,
        target: ProjectedSkyTarget,
        unitSystem: UnitSystem,
        nightVision: Boolean,
        backgroundPhoto: Bitmap? = null,
    ): String? {
        val width = 1080
        val height = 1350
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)

        val bgTop = if (nightVision) Color.parseColor("#0D0204") else Color.parseColor("#060E1E")
        val bgBot = if (nightVision) Color.parseColor("#24050B") else Color.parseColor("#112645")
        val accent = if (nightVision) Color.parseColor("#FF4D5A") else Color.parseColor("#38BDF8")

        if (backgroundPhoto != null && !backgroundPhoto.isRecycled) {
            // Center-crop real live AR camera snapshot to 1080x1350
            val srcW = backgroundPhoto.width.toFloat()
            val srcH = backgroundPhoto.height.toFloat()
            val scale = maxOf(width / srcW, height / srcH)
            val drawW = srcW * scale
            val drawH = srcH * scale
            val left = (width - drawW) * 0.5f
            val top = (height - drawH) * 0.5f
            canvas.drawBitmap(backgroundPhoto, null, RectF(left, top, left + drawW, top + drawH), null)
            // Subtle top/bottom gradient scrim so avionics text stays crystal legible
            val scrimPaint = Paint().apply {
                shader = LinearGradient(
                    0f,
                    0f,
                    0f,
                    height.toFloat(),
                    intArrayOf(Color.parseColor("#88040A14"), Color.TRANSPARENT, Color.parseColor("#AA040A14")),
                    floatArrayOf(0f, 0.45f, 1f),
                    Shader.TileMode.CLAMP,
                )
            }
            canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), scrimPaint)
        } else {
            val bgPaint = Paint().apply {
                shader = LinearGradient(0f, 0f, 0f, height.toFloat(), bgTop, bgBot, Shader.TileMode.CLAMP)
            }
            canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), bgPaint)
        }

        // Subtle orbital radar rings
        val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = accent
            alpha = 48
            strokeWidth = 3f
        }
        val cx = width * 0.5f
        val cy = height * 0.42f
        for (r in listOf(140f, 260f, 380f)) {
            canvas.drawCircle(cx, cy, r, ringPaint)
        }

        // Target reticle emblem in center
        val reticlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = accent
            strokeWidth = 6f
        }
        canvas.drawCircle(cx, cy, 74f, reticlePaint)
        val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = accent }
        canvas.drawCircle(cx, cy, 14f, dotPaint)

        // Header badge
        val monoPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.MONOSPACE
            color = accent
            textSize = 30f
            letterSpacing = 0.12f
        }
        canvas.drawText("LOOK UP · SKY POSTCARD", 64f, 96f, monoPaint)

        val dateStr = SimpleDateFormat("yyyy-MM-dd  HH:mm", Locale.US).format(Date())
        val mutedPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.MONOSPACE
            color = Color.parseColor("#94A3B8")
            textSize = 26f
        }
        canvas.drawText(dateStr, 64f, 138f, mutedPaint)

        // Bottom frosted telemetry card
        val cardRect = RectF(56f, 840f, width - 56f, height - 64f)
        val cardPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#D90A1322")
        }
        canvas.drawRoundRect(cardRect, 36f, 36f, cardPaint)
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = accent
            alpha = 140
            strokeWidth = 3f
        }
        canvas.drawRoundRect(cardRect, 36f, 36f, borderPaint)

        val obj = target.skyObject
        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            color = Color.WHITE
            textSize = 58f
        }
        canvas.drawText(obj.displayName.take(22), 96f, 940f, titlePaint)

        val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#CBD5E1")
            textSize = 32f
        }
        canvas.drawText(obj.subtitle.take(40), 96f, 996f, subPaint)

        val altText = obj.position?.let {
            UnitFormatter.formatAltitude(it.altitudeMeters, obj.category, unitSystem)
        } ?: "Celestial"
        val distText = UnitFormatter.formatDistance(target.horizontal.slantRangeMeters, unitSystem)
        val bearingText = "${target.horizontal.azimuthDeg.roundToInt()}° ${GeoMath.cardinalDirection(target.horizontal.azimuthDeg)}  ·  EL ${"%+.1f".format(target.horizontal.elevationDeg)}°"

        val telemetryPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.MONOSPACE
            color = accent
            textSize = 32f
        }
        canvas.drawText("ALT  $altText    DIST  $distText", 96f, 1090f, telemetryPaint)
        canvas.drawText("AIM  $bearingText", 96f, 1146f, telemetryPaint)

        val extraLine = when (obj) {
            is SkyObject.Aircraft -> "SPD  ${UnitFormatter.formatSpeed(obj.groundSpeedMps, obj.category, unitSystem)}"
            is SkyObject.Satellite -> "VEL  ${UnitFormatter.formatSpeed(obj.velocityKmPerSec * 1000.0, obj.category, unitSystem)}  ·  ${if (obj.isSunlit) "SUNLIT" else "SHADOW"}"
            is SkyObject.RocketLaunch -> "CLK  ${UnitFormatter.formatMissionClock(obj.netEpochMs, System.currentTimeMillis())}"
            is SkyObject.Drone -> "BLE  ${obj.rssiDbm} dBm  ·  REMOTE ID"
            is SkyObject.CelestialBody -> "MAG  ${"%.1f".format(obj.apparentMagnitude)}"
        }
        canvas.drawText(extraLine, 96f, 1202f, mutedPaint)

        val fileName = "LookUp_${obj.displayName.replace(Regex("[^A-Za-z0-9]"), "_")}_${System.currentTimeMillis()}.png"
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
            put(MediaStore.Images.Media.MIME_TYPE, "image/png")
            put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/LookUp")
        }

        val resolver = context.contentResolver
        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return null
        return runCatching {
            resolver.openOutputStream(uri)?.use { out ->
                bmp.compress(Bitmap.CompressFormat.PNG, 95, out)
            }
            bmp.recycle()
            uri.toString()
        }.getOrNull()
    }
}
