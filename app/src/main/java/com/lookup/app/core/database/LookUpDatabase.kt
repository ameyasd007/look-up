package com.lookup.app.core.database

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "cached_satellites")
data class CachedSatelliteEntity(
    @PrimaryKey val noradId: Int,
    val name: String,
    val intlDesignator: String?,
    val groupName: String,
    val tleLine1: String,
    val tleLine2: String,
    val missionNote: String?,
    val updatedAtMs: Long,
)

@Entity(tableName = "cached_aircraft_meta")
data class CachedAircraftMetaEntity(
    @PrimaryKey val icao24: String,
    val registration: String?,
    val typeCode: String?,
    val modelName: String?,
    val operatorName: String?,
    val originIata: String?,
    val destinationIata: String?,
    val updatedAtMs: Long,
)

@Entity(tableName = "skydex_sightings")
data class SightingEntity(
    @PrimaryKey(autoGenerate = true) val uid: Long = 0,
    val objectId: String,
    val displayName: String,
    val subtitle: String,
    val categoryName: String,
    val altitudeText: String,
    val speedText: String,
    val bearingText: String,
    val elevationDeg: Double,
    val wasNightMode: Boolean,
    val postcardUri: String? = null,
    val loggedAtMs: Long,
)

@Dao
interface SkyCacheDao {
    @Query("SELECT * FROM cached_satellites")
    suspend fun getAllSatellites(): List<CachedSatelliteEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSatellites(items: List<CachedSatelliteEntity>)

    @Query("SELECT MAX(updatedAtMs) FROM cached_satellites")
    suspend fun latestSatelliteSyncMs(): Long?

    @Query("SELECT * FROM cached_aircraft_meta WHERE icao24 = :icao24")
    suspend fun getAircraftMeta(icao24: String): CachedAircraftMetaEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAircraftMeta(meta: CachedAircraftMetaEntity)

    @Query("SELECT * FROM skydex_sightings ORDER BY loggedAtMs DESC")
    fun observeSightings(): Flow<List<SightingEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSighting(sighting: SightingEntity): Long

    @Query("DELETE FROM skydex_sightings WHERE uid = :uid")
    suspend fun deleteSighting(uid: Long)
}

@Database(
    entities = [
        CachedSatelliteEntity::class,
        CachedAircraftMetaEntity::class,
        SightingEntity::class,
    ],
    version = 2,
    exportSchema = false,
)
abstract class LookUpDatabase : RoomDatabase() {
    abstract fun skyCacheDao(): SkyCacheDao
}
