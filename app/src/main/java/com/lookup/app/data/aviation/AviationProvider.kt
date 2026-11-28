package com.lookup.app.data.aviation

import com.lookup.app.core.database.CachedAircraftMetaEntity
import com.lookup.app.core.database.SkyCacheDao
import com.lookup.app.core.model.AircraftKind
import com.lookup.app.core.model.GeoPoint
import com.lookup.app.core.model.SkyObject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Pluggable zero-key ADS-B aviation provider.
 * Primary: airplanes.live (v2 point radius API)
 * Fallback 1: adsb.fi (v2 open data API)
 * Fallback 2: OpenSky Network public state vectors
 * Enrichment: HexDB.io (cached in Room)
 */
@Singleton
class AviationProvider @Inject constructor(
    private val okHttpClient: OkHttpClient,
    private val json: Json,
    private val skyCacheDao: SkyCacheDao,
) {
    // Rolling in-memory breadcrumb trails per ICAO24 for smooth contrail ribbons
    private val trailHistory = LinkedHashMap<String, ArrayDeque<GeoPoint>>()

    suspend fun fetchNearbyAircraft(
        observer: GeoPoint,
        radiusNm: Int = 75,
        localAdsbUrl: String = "",
    ): Result<List<SkyObject.Aircraft>> = withContext(Dispatchers.IO) {
        val nowMs = System.currentTimeMillis()

        // Try optional local dump1090/tar1090 SDR receiver -> airplanes.live -> adsb.fi -> OpenSky
        val rawList = (localAdsbUrl.takeIf { it.startsWith("http") }?.let { fetchAdsbV2(it, nowMs) })
            ?: fetchAdsbV2(
                url = "https://api.airplanes.live/v2/point/${observer.latitudeDeg}/${observer.longitudeDeg}/$radiusNm",
                nowMs = nowMs,
            ) ?: fetchAdsbV2(
                url = "https://opendata.adsb.fi/api/v2/lat/${observer.latitudeDeg}/lon/${observer.longitudeDeg}/dist/$radiusNm",
                nowMs = nowMs,
            ) ?: fetchOpenSky(observer, nowMs)

        if (rawList == null) {
            return@withContext Result.failure(IllegalStateException("All ADS-B providers unreachable"))
        }

        // Apply cached Room enrichment & update trails
        val enriched = rawList.map { ac ->
            val meta = skyCacheDao.getAircraftMeta(ac.icao24)
            val trail = updateTrail(ac.icao24, ac.position)
            ac.copy(
                registration = ac.registration ?: meta?.registration,
                aircraftTypeCode = ac.aircraftTypeCode ?: meta?.typeCode,
                aircraftModel = ac.aircraftModel ?: meta?.modelName,
                operatorName = ac.operatorName ?: meta?.operatorName,
                originIata = ac.originIata ?: meta?.originIata,
                destinationIata = ac.destinationIata ?: meta?.destinationIata,
                trailGeo = trail,
            )
        }

        Result.success(enriched)
    }

    /**
     * Lazily enriches a locked/selected aircraft via HexDB.io and caches in Room.
     */
    suspend fun enrichAircraft(aircraft: SkyObject.Aircraft): SkyObject.Aircraft = withContext(Dispatchers.IO) {
        val existing = skyCacheDao.getAircraftMeta(aircraft.icao24)
        val nowMs = System.currentTimeMillis()
        if (existing != null && nowMs - existing.updatedAtMs < 24 * 60 * 60 * 1000L) {
            return@withContext aircraft.copy(
                registration = aircraft.registration ?: existing.registration,
                aircraftTypeCode = aircraft.aircraftTypeCode ?: existing.typeCode,
                aircraftModel = aircraft.aircraftModel ?: existing.modelName,
                operatorName = aircraft.operatorName ?: existing.operatorName,
                originIata = aircraft.originIata ?: existing.originIata,
                destinationIata = aircraft.destinationIata ?: existing.destinationIata,
            )
        }

        var reg = aircraft.registration
        var typeCode = aircraft.aircraftTypeCode
        var model = aircraft.aircraftModel
        var operator = aircraft.operatorName
        var origin = aircraft.originIata
        var dest = aircraft.destinationIata

        runCatching {
            val req = Request.Builder()
                .url("https://hexdb.io/api/v1/aircraft/${aircraft.icao24.uppercase()}")
                .build()
            okHttpClient.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) {
                    val obj = json.parseToJsonElement(resp.body?.string().orEmpty()).jsonObject
                    reg = reg ?: obj.str("Registration")
                    typeCode = typeCode ?: obj.str("ICAOTypeCode")
                    model = model ?: obj.str("Type")
                    operator = operator ?: obj.str("RegisteredOwners")
                }
            }
        }

        val cs = aircraft.callsign?.trim()
        if (!cs.isNullOrBlank() && (origin == null || dest == null)) {
            runCatching {
                val req = Request.Builder()
                    .url("https://hexdb.io/api/v1/route/iata/$cs")
                    .build()
                okHttpClient.newCall(req).execute().use { resp ->
                    if (resp.isSuccessful) {
                        val obj = json.parseToJsonElement(resp.body?.string().orEmpty()).jsonObject
                        val routeStr = obj.str("route") // e.g. "SFO-NRT"
                        val parts = routeStr?.split("-")
                        if (parts != null && parts.size >= 2) {
                            origin = parts.first().trim()
                            dest = parts.last().trim()
                        }
                    }
                }
            }
        }

        skyCacheDao.upsertAircraftMeta(
            CachedAircraftMetaEntity(
                icao24 = aircraft.icao24,
                registration = reg,
                typeCode = typeCode,
                modelName = model,
                operatorName = operator,
                originIata = origin,
                destinationIata = dest,
                updatedAtMs = nowMs,
            ),
        )

        aircraft.copy(
            registration = reg,
            aircraftTypeCode = typeCode,
            aircraftModel = model,
            operatorName = operator,
            originIata = origin,
            destinationIata = dest,
        )
    }

    private fun fetchAdsbV2(url: String, nowMs: Long): List<SkyObject.Aircraft>? {
        return runCatching {
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", "LookUp-Android/1.0")
                .build()
            okHttpClient.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val body = resp.body?.string() ?: return null
                val root = json.parseToJsonElement(body).jsonObject
                val acArray = root["ac"]?.jsonArray ?: root["aircraft"]?.jsonArray ?: return emptyList()
                acArray.mapNotNull { elem -> parseAdsbV2Item(elem.jsonObject, nowMs) }
            }
        }.getOrNull()
    }

    private fun parseAdsbV2Item(obj: JsonObject, nowMs: Long): SkyObject.Aircraft? {
        val hex = obj.str("hex")?.lowercase() ?: return null
        val lat = obj.dbl("lat") ?: return null
        val lon = obj.dbl("lon") ?: return null

        val altBaroPrim = obj["alt_baro"] as? JsonPrimitive
        val onGround = altBaroPrim?.content == "ground"
        val altFeet = obj.dbl("alt_geom") ?: altBaroPrim?.doubleOrNull ?: 0.0
        val altMeters = if (onGround) 0.0 else (altFeet * 0.3048).coerceAtLeast(0.0)

        val gsKnots = obj.dbl("gs") ?: 0.0
        val track = obj.dbl("track") ?: obj.dbl("true_heading") ?: 0.0
        val baroRateFpm = obj.dbl("baro_rate") ?: obj.dbl("geom_rate") ?: 0.0

        val callsign = obj.str("flight")?.trim()?.takeIf { it.isNotEmpty() }
        val registration = obj.str("r")?.trim()?.takeIf { it.isNotEmpty() }
        val typeCode = obj.str("t")?.trim()?.takeIf { it.isNotEmpty() }
        val desc = obj.str("desc")?.trim()?.takeIf { it.isNotEmpty() }
        val operator = obj.str("ownOp")?.trim()?.takeIf { it.isNotEmpty() }
        val squawk = obj.str("squawk")
        val emitterCat = obj.str("category")
        val dbFlags = obj.int("dbFlags") ?: 0
        val isMilitary = (dbFlags and 1) != 0

        val kind = classifyAircraft(emitterCat, typeCode, desc, isMilitary)

        return SkyObject.Aircraft(
            id = "ac_$hex",
            icao24 = hex,
            callsign = callsign,
            registration = registration,
            aircraftTypeCode = typeCode,
            aircraftModel = desc,
            operatorName = operator,
            originIata = null,
            destinationIata = null,
            aircraftKind = kind,
            position = GeoPoint(lat, lon, altMeters),
            groundSpeedMps = gsKnots * 0.514444,
            headingDeg = track,
            verticalRateMps = baroRateFpm * 0.00508,
            squawk = squawk,
            onGround = onGround,
            timestampMs = nowMs,
        )
    }

    private fun fetchOpenSky(observer: GeoPoint, nowMs: Long): List<SkyObject.Aircraft>? {
        return runCatching {
            val degDelta = 1.2
            val lamin = (observer.latitudeDeg - degDelta).coerceIn(-90.0, 90.0)
            val lamax = (observer.latitudeDeg + degDelta).coerceIn(-90.0, 90.0)
            val lomin = (observer.longitudeDeg - degDelta).coerceIn(-180.0, 180.0)
            val lomax = (observer.longitudeDeg + degDelta).coerceIn(-180.0, 180.0)
            val url = "https://opensky-network.org/api/states/all?lamin=$lamin&lomin=$lomin&lamax=$lamax&lomax=$lomax"
            val request = Request.Builder().url(url).build()
            okHttpClient.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val root = json.parseToJsonElement(resp.body?.string().orEmpty()).jsonObject
                val states = root["states"] as? JsonArray ?: return emptyList()
                states.mapNotNull { elem ->
                    val arr = elem as? JsonArray ?: return@mapNotNull null
                    if (arr.size < 14) return@mapNotNull null
                    val hex = (arr[0] as? JsonPrimitive)?.content ?: return@mapNotNull null
                    val callsign = (arr[1] as? JsonPrimitive)?.content?.trim()?.takeIf { it.isNotEmpty() }
                    val lon = (arr[5] as? JsonPrimitive)?.doubleOrNull ?: return@mapNotNull null
                    val lat = (arr[6] as? JsonPrimitive)?.doubleOrNull ?: return@mapNotNull null
                    val baroAlt = (arr[7] as? JsonPrimitive)?.doubleOrNull
                    val onGround = (arr[8] as? JsonPrimitive)?.booleanOrNull ?: false
                    val velocity = (arr[9] as? JsonPrimitive)?.doubleOrNull ?: 0.0
                    val track = (arr[10] as? JsonPrimitive)?.doubleOrNull ?: 0.0
                    val vRate = (arr[11] as? JsonPrimitive)?.doubleOrNull ?: 0.0
                    val geoAlt = (arr[13] as? JsonPrimitive)?.doubleOrNull
                    SkyObject.Aircraft(
                        id = "ac_${hex.lowercase()}",
                        icao24 = hex.lowercase(),
                        callsign = callsign,
                        registration = null,
                        aircraftTypeCode = null,
                        aircraftModel = null,
                        operatorName = null,
                        originIata = null,
                        destinationIata = null,
                        aircraftKind = AircraftKind.JET,
                        position = GeoPoint(lat, lon, (geoAlt ?: baroAlt ?: 0.0).coerceAtLeast(0.0)),
                        groundSpeedMps = velocity,
                        headingDeg = track,
                        verticalRateMps = vRate,
                        onGround = onGround,
                        timestampMs = nowMs,
                    )
                }
            }
        }.getOrNull()
    }

    private fun classifyAircraft(
        emitterCat: String?,
        typeCode: String?,
        desc: String?,
        isMilitary: Boolean,
    ): AircraftKind {
        if (isMilitary) return AircraftKind.MILITARY
        val upperDesc = desc?.uppercase().orEmpty()
        val upperType = typeCode?.uppercase().orEmpty()
        return when {
            emitterCat == "A7" || upperDesc.contains("HELI") || upperType.startsWith("EC") || upperType.startsWith("H1") || upperType.startsWith("B06") || upperType.startsWith("R44") -> AircraftKind.HELICOPTER
            emitterCat == "B1" || upperDesc.contains("GLIDER") -> AircraftKind.GLIDER
            emitterCat == "B2" || upperDesc.contains("BALLOON") -> AircraftKind.BALLOON
            emitterCat == "A5" || upperType in setOf("B744", "B748", "A388", "B77W", "B77L", "A359", "B789", "B78X", "C17", "A124") -> AircraftKind.HEAVY
            emitterCat == "A1" -> AircraftKind.LIGHT
            emitterCat in setOf("A2", "A3", "A4") -> AircraftKind.JET
            else -> AircraftKind.JET
        }
    }

    @Synchronized
    private fun updateTrail(icao24: String, pos: GeoPoint): List<GeoPoint> {
        val queue = trailHistory.getOrPut(icao24) { ArrayDeque() }
        val last = queue.lastOrNull()
        if (last == null || last.latitudeDeg != pos.latitudeDeg || last.longitudeDeg != pos.longitudeDeg) {
            queue.addLast(pos)
            while (queue.size > 16) queue.removeFirst()
        }
        return queue.toList()
    }

    private fun JsonObject.str(key: String): String? =
        (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content

    private fun JsonObject.dbl(key: String): Double? =
        (this[key] as? JsonPrimitive)?.doubleOrNull

    private fun JsonObject.int(key: String): Int? =
        (this[key] as? JsonPrimitive)?.intOrNull
}
