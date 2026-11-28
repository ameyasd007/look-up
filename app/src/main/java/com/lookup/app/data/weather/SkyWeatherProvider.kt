package com.lookup.app.data.weather

import com.lookup.app.core.model.GeoPoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import okhttp3.OkHttpClient
import okhttp3.Request
import javax.inject.Inject
import javax.inject.Singleton

data class SkyWeatherConditions(
    val cloudCoverPercent: Int,
    val visibilityKm: Double,
    val windKmh: Double,
    val isDaylight: Boolean,
    val fetchedAtMs: Long,
) {
    val skyQualityLabel: String
        get() = when {
            cloudCoverPercent <= 20 -> "CLEAR SKY"
            cloudCoverPercent <= 55 -> "PARTLY CLOUDY"
            else -> "OVERCAST"
        }
}

/**
 * Zero-key Open-Meteo sky visibility & cloud-cover provider (cached 15 minutes).
 */
@Singleton
class SkyWeatherProvider @Inject constructor(
    private val okHttpClient: OkHttpClient,
    private val json: Json,
) {
    @Volatile
    private var cached: SkyWeatherConditions? = null

    suspend fun fetchSkyConditions(observer: GeoPoint, force: Boolean = false): SkyWeatherConditions? =
        withContext(Dispatchers.IO) {
            val nowMs = System.currentTimeMillis()
            val existing = cached
            if (!force && existing != null && nowMs - existing.fetchedAtMs < 15L * 60L * 1000L) {
                return@withContext existing
            }

            val url = "https://api.open-meteo.com/v1/forecast" +
                "?latitude=${observer.latitudeDeg}&longitude=${observer.longitudeDeg}" +
                "&current=cloud_cover,visibility,wind_speed_10m,is_day"

            val fetched = runCatching {
                val req = Request.Builder().url(url).build()
                okHttpClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@use null
                    val root = json.parseToJsonElement(resp.body?.string().orEmpty()).jsonObject
                    val cur = root["current"] as? JsonObject ?: return@use null
                    val cloud = (cur["cloud_cover"] as? JsonPrimitive)?.intOrNull ?: 0
                    val visMeters = (cur["visibility"] as? JsonPrimitive)?.doubleOrNull ?: 20_000.0
                    val wind = (cur["wind_speed_10m"] as? JsonPrimitive)?.doubleOrNull ?: 0.0
                    val isDay = ((cur["is_day"] as? JsonPrimitive)?.intOrNull ?: 1) == 1
                    SkyWeatherConditions(
                        cloudCoverPercent = cloud.coerceIn(0, 100),
                        visibilityKm = (visMeters / 1000.0).coerceAtLeast(0.1),
                        windKmh = wind,
                        isDaylight = isDay,
                        fetchedAtMs = nowMs,
                    )
                }
            }.getOrNull()

            if (fetched != null) cached = fetched
            cached
        }
}
