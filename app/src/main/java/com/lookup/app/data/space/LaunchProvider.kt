package com.lookup.app.data.space

import com.lookup.app.core.model.GeoPoint
import com.lookup.app.core.model.SkyObject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import okhttp3.OkHttpClient
import okhttp3.Request
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Fetches upcoming & active global rocket launches from The Space Devs Launch Library 2
 * (zero-key public tier, cached 15 min to stay well within free rate limits).
 */
@Singleton
class LaunchProvider @Inject constructor(
    private val okHttpClient: OkHttpClient,
    private val json: Json,
) {
    @Volatile
    private var cachedLaunches: List<SkyObject.RocketLaunch> = emptyList()

    @Volatile
    private var lastFetchMs: Long = 0L

    suspend fun fetchUpcomingLaunches(forceRefresh: Boolean = false): List<SkyObject.RocketLaunch> =
        withContext(Dispatchers.IO) {
            val nowMs = System.currentTimeMillis()
            if (!forceRefresh && cachedLaunches.isNotEmpty() && nowMs - lastFetchMs < CACHE_TTL_MS) {
                return@withContext cachedLaunches
            }

            val fetched = runCatching {
                val request = Request.Builder()
                    .url("https://ll.thespacedevs.com/2.2.0/launch/upcoming/?limit=8&mode=detailed")
                    .header("User-Agent", "LookUp-Android/1.0")
                    .build()
                okHttpClient.newCall(request).execute().use { resp ->
                    if (!resp.isSuccessful) return@use emptyList()
                    val root = json.parseToJsonElement(resp.body?.string().orEmpty()).jsonObject
                    val results = root["results"]?.jsonArray ?: return@use emptyList()
                    results.mapNotNull { elem -> parseLaunch(elem.jsonObject, nowMs) }
                }
            }.getOrDefault(emptyList())

            if (fetched.isNotEmpty()) {
                cachedLaunches = fetched
                lastFetchMs = nowMs
            }
            cachedLaunches
        }

    private fun parseLaunch(obj: JsonObject, nowMs: Long): SkyObject.RocketLaunch? {
        val id = obj.str("id") ?: return null
        val fullName = obj.str("name") ?: "Orbital Launch"
        val netIso = obj.str("net") ?: return null
        val netEpochMs = runCatching { Instant.parse(netIso).toEpochMilli() }.getOrElse { return null }

        val statusObj = obj["status"] as? JsonObject
        val statusName = statusObj?.str("name") ?: "Scheduled"
        val statusAbbrev = statusObj?.str("abbrev") ?: "TBD"

        val providerName = (obj["launch_service_provider"] as? JsonObject)?.str("name") ?: "Space Agency"
        val rocketObj = obj["rocket"] as? JsonObject
        val configObj = rocketObj?.get("configuration") as? JsonObject
        val vehicleName = configObj?.str("full_name") ?: fullName.substringBefore("|").trim()

        val missionObj = obj["mission"] as? JsonObject
        val missionName = missionObj?.str("name") ?: fullName.substringAfter("|", fullName).trim()
        val missionDesc = missionObj?.str("description")
        val orbitName = (missionObj?.get("orbit") as? JsonObject)?.str("name")

        val padObj = obj["pad"] as? JsonObject
        val padName = padObj?.str("name") ?: "Launch Pad"
        val padLocation = (padObj?.get("location") as? JsonObject)?.str("name") ?: "Launch Site"
        val lat = padObj?.str("latitude")?.toDoubleOrNull()
            ?: (padObj?.get("latitude") as? JsonPrimitive)?.doubleOrNull
            ?: return null
        val lon = padObj?.str("longitude")?.toDoubleOrNull()
            ?: (padObj?.get("longitude") as? JsonPrimitive)?.doubleOrNull
            ?: return null

        val vidUrls = obj["vidURLs"]?.jsonArray
        val webcastUrl = (vidUrls?.firstOrNull() as? JsonObject)?.str("url")

        // Estimate nominal launch azimuth from orbit inclination (Eastward prograde default, polar South)
        val launchAzimuth = when {
            orbitName?.contains("SSO", ignoreCase = true) == true ||
                orbitName?.contains("Polar", ignoreCase = true) == true -> 185.0
            orbitName?.contains("ISS", ignoreCase = true) == true -> 44.0
            else -> 92.0
        }

        // If launch is currently in flight, elevate virtual marker above pad along ascent
        val altMeters = if (statusAbbrev.equals("In Flight", ignoreCase = true) ||
            (nowMs >= netEpochMs && nowMs - netEpochMs < 15 * 60 * 1000L)
        ) {
            val elapsedSec = ((nowMs - netEpochMs) / 1000.0).coerceIn(0.0, 600.0)
            (elapsedSec * 240.0).coerceAtMost(140_000.0)
        } else {
            150.0
        }

        return SkyObject.RocketLaunch(
            id = "rocket_$id",
            launchId = id,
            missionName = missionName,
            vehicleName = vehicleName,
            providerName = providerName,
            padName = padName,
            padLocation = padLocation,
            position = GeoPoint(lat, lon, altMeters),
            netEpochMs = netEpochMs,
            statusName = statusName,
            statusAbbrev = statusAbbrev,
            orbitName = orbitName,
            launchAzimuthDeg = launchAzimuth,
            webcastUrl = webcastUrl,
            description = missionDesc,
            timestampMs = nowMs,
        )
    }

    private fun JsonObject.str(key: String): String? =
        (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content

    companion object {
        private const val CACHE_TTL_MS = 15L * 60L * 1000L
    }
}
