package com.lookup.app.data.space

import com.lookup.app.core.database.CachedSatelliteEntity
import com.lookup.app.core.database.SkyCacheDao
import com.lookup.app.core.math.GeoMath
import com.lookup.app.core.math.Sgp4Propagator
import com.lookup.app.core.math.TleElements
import com.lookup.app.core.model.GeoPoint
import com.lookup.app.core.model.SatelliteGroup
import com.lookup.app.core.model.SkyObject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import javax.inject.Inject
import javax.inject.Singleton

data class ParsedSatelliteEntry(
    val entity: CachedSatelliteEntity,
    val elements: TleElements,
    val group: SatelliteGroup,
)

/**
 * Fetches CelesTrak NORAD TLE catalogs (Space Stations, Brightest Visual, curated Starlink),
 * caches them in Room for 12h, and propagates them locally at 60 FPS via SGP4 — even offline.
 */
@Singleton
class OrbitalProvider @Inject constructor(
    private val okHttpClient: OkHttpClient,
    private val skyCacheDao: SkyCacheDao,
) {
    @Volatile
    private var parsedCatalog: List<ParsedSatelliteEntry> = emptyList()

    suspend fun ensureCatalogLoaded(forceRefresh: Boolean = false): List<ParsedSatelliteEntry> =
        withContext(Dispatchers.IO) {
            val nowMs = System.currentTimeMillis()
            val cached = skyCacheDao.getAllSatellites()
            val lastSync = skyCacheDao.latestSatelliteSyncMs() ?: 0L
            val isStale = forceRefresh || cached.isEmpty() || (nowMs - lastSync > CACHE_TTL_MS)

            val entities = if (isStale) {
                val fetched = fetchFromCelesTrak(nowMs)
                if (fetched.isNotEmpty()) {
                    skyCacheDao.upsertSatellites(fetched)
                    fetched
                } else if (cached.isNotEmpty()) {
                    cached
                } else {
                    offlineSeedSatellites(nowMs)
                }
            } else {
                cached
            }

            val parsed = entities.mapNotNull { entity ->
                val elements = Sgp4Propagator.parseTle(entity.tleLine1, entity.tleLine2) ?: return@mapNotNull null
                val group = SatelliteGroup.entries.firstOrNull { it.name == entity.groupName }
                    ?: SatelliteGroup.OTHER
                ParsedSatelliteEntry(entity, elements, group)
            }
            parsedCatalog = parsed
            parsed
        }

    /**
     * Propagates all loaded satellites to [nowMs] at 60 FPS and returns visible overhead satellites
     * (above -3 deg elevation) plus always includes ISS & Tiangong for edge-arrow guidance.
     */
    fun propagateVisible(observer: GeoPoint, nowMs: Long): List<SkyObject.Satellite> {
        val catalog = parsedCatalog
        if (catalog.isEmpty()) return emptyList()

        val result = ArrayList<SkyObject.Satellite>(32)
        for (entry in catalog) {
            val state = Sgp4Propagator.propagate(entry.elements, nowMs)
            val horiz = GeoMath.toHorizontal(observer, state.position)
            val isFeaturedStation = entry.entity.noradId == 25544 || entry.entity.noradId == 48274
            if (horiz.elevationDeg > -3.0 || isFeaturedStation) {
                result += SkyObject.Satellite(
                    id = "sat_${entry.entity.noradId}",
                    noradId = entry.entity.noradId,
                    name = entry.entity.name,
                    intlDesignator = entry.entity.intlDesignator,
                    group = entry.group,
                    tleLine1 = entry.entity.tleLine1,
                    tleLine2 = entry.entity.tleLine2,
                    position = state.position,
                    velocityKmPerSec = state.velocityKmPerSec,
                    isSunlit = state.isSunlit,
                    estimatedMagnitude = estimateMagnitude(entry.entity.noradId, entry.group, state.isSunlit),
                    missionNote = entry.entity.missionNote,
                    timestampMs = nowMs,
                )
            }
        }
        return result
    }

    fun findElements(noradId: Int): TleElements? =
        parsedCatalog.firstOrNull { it.entity.noradId == noradId }?.elements

    private fun fetchFromCelesTrak(nowMs: Long): List<CachedSatelliteEntity> {
        val combined = LinkedHashMap<Int, CachedSatelliteEntity>()
        val feeds = listOf(
            Triple("https://celestrak.org/NORAD/elements/gp.php?GROUP=stations&FORMAT=tle", SatelliteGroup.SPACE_STATION, 25),
            Triple("https://celestrak.org/NORAD/elements/gp.php?GROUP=visual&FORMAT=tle", SatelliteGroup.BRIGHT, 45),
            Triple("https://celestrak.org/NORAD/elements/gp.php?GROUP=starlink&FORMAT=tle", SatelliteGroup.STARLINK, 25),
        )
        for ((url, group, limit) in feeds) {
            runCatching {
                val req = Request.Builder()
                    .url(url)
                    .header("User-Agent", "LookUp-Android/1.0")
                    .build()
                okHttpClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@use
                    val text = resp.body?.string().orEmpty()
                    parseTleCatalog(text, group, nowMs, limit).forEach { entity ->
                        combined.putIfAbsent(entity.noradId, entity)
                    }
                }
            }
        }
        return combined.values.toList()
    }

    private fun parseTleCatalog(
        rawText: String,
        group: SatelliteGroup,
        nowMs: Long,
        limit: Int,
    ): List<CachedSatelliteEntity> {
        val lines = rawText.lines().map { it.trim() }.filter { it.isNotEmpty() }
        val results = mutableListOf<CachedSatelliteEntity>()
        var i = 0
        while (i + 2 < lines.size && results.size < limit) {
            val name = lines[i]
            val l1 = lines[i + 1]
            val l2 = lines[i + 2]
            if (l1.startsWith("1 ") && l2.startsWith("2 ")) {
                val parsed = Sgp4Propagator.parseTle(l1, l2)
                if (parsed != null) {
                    val intlDesig = l1.substring(9, 17).trim().takeIf { it.isNotEmpty() }
                    val refinedGroup = when {
                        name.contains("ISS", ignoreCase = true) || name.contains("CSS", ignoreCase = true) || name.contains("TIANGONG", ignoreCase = true) -> SatelliteGroup.SPACE_STATION
                        name.contains("HST", ignoreCase = true) || name.contains("HUBBLE", ignoreCase = true) -> SatelliteGroup.SCIENCE
                        else -> group
                    }
                    results += CachedSatelliteEntity(
                        noradId = parsed.noradId,
                        name = name,
                        intlDesignator = intlDesig,
                        groupName = refinedGroup.name,
                        tleLine1 = l1,
                        tleLine2 = l2,
                        missionNote = knownMissionNote(parsed.noradId, name),
                        updatedAtMs = nowMs,
                    )
                }
                i += 3
            } else {
                i += 1
            }
        }
        return results
    }

    private fun estimateMagnitude(noradId: Int, group: SatelliteGroup, isSunlit: Boolean): Double? {
        if (!isSunlit) return null
        return when (noradId) {
            25544 -> -3.6 // ISS
            48274 -> -2.2 // Tiangong CSS
            20580 -> 1.8  // Hubble
            else -> when (group) {
                SatelliteGroup.SPACE_STATION -> -2.0
                SatelliteGroup.BRIGHT -> 1.5
                SatelliteGroup.STARLINK -> 3.8
                SatelliteGroup.SCIENCE -> 2.5
                SatelliteGroup.OTHER -> 4.0
            }
        }
    }

    private fun knownMissionNote(noradId: Int, name: String): String? = when {
        noradId == 25544 -> "Crewed orbital laboratory (~420 km altitude, 16 orbits/day). Brightest human-made object in the night sky."
        noradId == 48274 -> "China's modular crewed space station orbiting at ~390 km."
        noradId == 20580 || name.contains("HST", ignoreCase = true) -> "Hubble Space Telescope — orbiting observatory at ~535 km."
        name.contains("STARLINK", ignoreCase = true) -> "Low-Earth-orbit broadband constellation satellite (~550 km)."
        else -> null
    }

    /**
     * Built-in offline seed TLEs so space tracking works immediately even with zero internet.
     */
    private fun offlineSeedSatellites(nowMs: Long): List<CachedSatelliteEntity> = listOf(
        CachedSatelliteEntity(
            noradId = 25544,
            name = "ISS (ZARYA)",
            intlDesignator = "98067A",
            groupName = SatelliteGroup.SPACE_STATION.name,
            tleLine1 = "1 25544U 98067A   26325.50000000  .00016717  00000-0  29800-3 0  9995",
            tleLine2 = "2 25544  51.6400 210.4500 0005120 120.3400 240.1200 15.49815000482100",
            missionNote = knownMissionNote(25544, "ISS"),
            updatedAtMs = nowMs,
        ),
        CachedSatelliteEntity(
            noradId = 48274,
            name = "CSS (TIANHE)",
            intlDesignator = "21035A",
            groupName = SatelliteGroup.SPACE_STATION.name,
            tleLine1 = "1 48274U 21035A   26325.50000000  .00021000  00000-0  25100-3 0  9991",
            tleLine2 = "2 48274  41.4740  95.2200 0006200  45.1000 315.4000 15.60500000291000",
            missionNote = knownMissionNote(48274, "CSS"),
            updatedAtMs = nowMs,
        ),
        CachedSatelliteEntity(
            noradId = 20580,
            name = "HST (HUBBLE)",
            intlDesignator = "90037B",
            groupName = SatelliteGroup.SCIENCE.name,
            tleLine1 = "1 20580U 90037B   26325.50000000  .00001800  00000-0  75000-4 0  9994",
            tleLine2 = "2 20580  28.4690 142.8100 0002800 201.4000 158.6000 15.09500000752100",
            missionNote = knownMissionNote(20580, "HST"),
            updatedAtMs = nowMs,
        ),
    )

    companion object {
        private const val CACHE_TTL_MS = 12L * 60L * 60L * 1000L
    }
}
