package com.lookup.app.data.space

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import okhttp3.OkHttpClient
import okhttp3.Request
import javax.inject.Inject
import javax.inject.Singleton

data class SpaceCrewMember(
    val name: String,
    val craft: String,
)

/**
 * Fetches live human spaceflight crew rosters (ISS & Tiangong) from Open Notify
 * with an offline fallback so storytelling cards always work gracefully.
 */
@Singleton
class SpaceCrewProvider @Inject constructor(
    private val okHttpClient: OkHttpClient,
    private val json: Json,
) {
    @Volatile
    private var cachedCrew: List<SpaceCrewMember> = emptyList()

    @Volatile
    private var lastFetchMs: Long = 0L

    suspend fun getCrewForStation(stationName: String): List<SpaceCrewMember> =
        withContext(Dispatchers.IO) {
            val nowMs = System.currentTimeMillis()
            if (cachedCrew.isEmpty() || nowMs - lastFetchMs > 6L * 60L * 60L * 1000L) {
                val fetched = runCatching {
                    val req = Request.Builder()
                        .url("http://api.open-notify.org/astros.json")
                        .build()
                    okHttpClient.newCall(req).execute().use { resp ->
                        if (!resp.isSuccessful) return@use emptyList()
                        val root = json.parseToJsonElement(resp.body?.string().orEmpty()).jsonObject
                        val people = root["people"]?.jsonArray ?: return@use emptyList()
                        people.mapNotNull { elem ->
                            val obj = elem as? JsonObject ?: return@mapNotNull null
                            val name = (obj["name"] as? JsonPrimitive)?.content ?: return@mapNotNull null
                            val craft = (obj["craft"] as? JsonPrimitive)?.content ?: return@mapNotNull null
                            SpaceCrewMember(name = name, craft = craft)
                        }
                    }
                }.getOrDefault(emptyList())

                if (fetched.isNotEmpty()) {
                    cachedCrew = fetched
                    lastFetchMs = nowMs
                }
            }

            val upper = stationName.uppercase()
            val craftKey = when {
                upper.contains("ISS") || upper.contains("ZARYA") -> "ISS"
                upper.contains("CSS") || upper.contains("TIANGONG") || upper.contains("TIANHE") -> "Tiangong"
                else -> return@withContext emptyList()
            }
            cachedCrew.filter { it.craft.equals(craftKey, ignoreCase = true) }
        }
}
