package com.lookup.app.data.drone

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.ParcelUuid
import androidx.core.content.ContextCompat
import com.lookup.app.core.model.GeoPoint
import com.lookup.app.core.model.SkyObject
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Passive local Android Bluetooth LE scanner for ASTM F3411 / OpenDroneID broadcasts
 * (Service UUID 0xFFFA). Works completely offline and gracefully degrades when Bluetooth
 * permission or hardware is unavailable.
 */
@Singleton
class DroneRemoteIdProvider @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val openDroneIdServiceUuid = ParcelUuid(
        UUID.fromString("0000fffa-0000-1000-8000-00805f9b34fb"),
    )

    fun hasBluetoothScanPermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_SCAN) ==
                PackageManager.PERMISSION_GRANTED
        } else {
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
                PackageManager.PERMISSION_GRANTED
        }
    }

    @SuppressLint("MissingPermission")
    fun observeNearbyDrones(enabled: Boolean): Flow<List<SkyObject.Drone>> = callbackFlow {
        if (!enabled || !hasBluetoothScanPermission()) {
            trySend(emptyList())
            awaitClose { }
            return@callbackFlow
        }

        val btManager = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
        val scanner = btManager?.adapter?.takeIf { it.isEnabled }?.bluetoothLeScanner
        if (scanner == null) {
            trySend(emptyList())
            awaitClose { }
            return@callbackFlow
        }

        val detected = LinkedHashMap<String, MutableDroneRecord>()

        val callback = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) {
                val serviceData = result.scanRecord?.getServiceData(openDroneIdServiceUuid) ?: return
                val deviceKey = result.device?.address ?: return
                val nowMs = System.currentTimeMillis()
                val record = detected.getOrPut(deviceKey) { MutableDroneRecord(droneId = deviceKey) }
                record.rssiDbm = result.rssi
                record.lastSeenMs = nowMs

                parseOpenDroneIdPayload(serviceData, record)

                // Prune stale drones (> 30s)
                detected.entries.removeAll { nowMs - it.value.lastSeenMs > 30_000L }

                val drones = detected.values.mapNotNull { it.toSkyObjectOrNull() }
                trySend(drones)
            }
        }

        val filter = ScanFilter.Builder()
            .setServiceUuid(openDroneIdServiceUuid)
            .build()
        val settings = ScanSettings.Builder()
            .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
            .build()

        runCatching {
            scanner.startScan(listOf(filter), settings, callback)
        }.onFailure {
            trySend(emptyList())
        }

        awaitClose {
            runCatching { scanner.stopScan(callback) }
        }
    }

    private fun parseOpenDroneIdPayload(data: ByteArray, record: MutableDroneRecord) {
        // ASTM F3411 BLE advertising payload starts with 1-byte message counter + 25-byte ODID message
        if (data.size < 26) return
        val offset = if (data[0] == 0x0D.toByte() && data.size >= 27) 2 else 1
        if (offset + 25 > data.size) return

        val msgHeader = data[offset].toInt() and 0xFF
        val msgType = (msgHeader ushr 4) and 0x0F

        when (msgType) {
            0x0 -> { // Basic ID
                val uaTypeCode = data[offset + 1].toInt() and 0x0F
                val idBytes = data.copyOfRange(offset + 2, offset + 22)
                val parsedId = idBytes.decodeToString().trim('\u0000', ' ')
                if (parsedId.isNotEmpty()) record.droneId = parsedId
                record.uaType = uaTypeName(uaTypeCode)
            }
            0x1 -> { // Location / Vector
                val buf = ByteBuffer.wrap(data, offset, 25).order(ByteOrder.LITTLE_ENDIAN)
                val flags = buf.get(1).toInt() and 0xFF
                val ewDir = (flags and 0x02) != 0
                val speedMult = (flags and 0x01) != 0

                val rawDir = buf.get(2).toInt() and 0xFF
                val heading = if (ewDir) rawDir + 180.0 else rawDir.toDouble()
                val rawSpeed = buf.get(3).toInt() and 0xFF
                val speedMps = if (speedMult) rawSpeed * 0.75 + 63.75 else rawSpeed * 0.25
                val vertSpeedMps = buf.get(4).toInt() * 0.5

                val lat = buf.getInt(5) * 1e-7
                val lon = buf.getInt(9) * 1e-7
                val geoAlt = (buf.getShort(15).toInt() and 0xFFFF) * 0.5 - 1000.0

                if (lat in -90.0..90.0 && lon in -180.0..180.0 && (lat != 0.0 || lon != 0.0)) {
                    record.position = GeoPoint(lat, lon, geoAlt.coerceAtLeast(0.0))
                    record.headingDeg = heading % 360.0
                    record.groundSpeedMps = speedMps
                    record.verticalRateMps = vertSpeedMps
                }
            }
        }
    }

    private fun uaTypeName(code: Int): String = when (code) {
        1 -> "Fixed-Wing Aeroplane"
        2 -> "Helicopter / Multirotor"
        3 -> "Gyroplane"
        4 -> "VTOL Hybrid"
        6 -> "Glider"
        10 -> "Free Balloon"
        else -> "Unmanned Aircraft"
    }

    private data class MutableDroneRecord(
        var droneId: String,
        var uaType: String = "Multirotor Drone",
        var position: GeoPoint? = null,
        var groundSpeedMps: Double = 0.0,
        var headingDeg: Double = 0.0,
        var verticalRateMps: Double = 0.0,
        var rssiDbm: Int = -70,
        var lastSeenMs: Long = 0L,
    ) {
        fun toSkyObjectOrNull(): SkyObject.Drone? {
            val pos = position ?: return null
            return SkyObject.Drone(
                id = "drone_$droneId",
                droneId = droneId,
                uaType = uaType,
                position = pos,
                groundSpeedMps = groundSpeedMps,
                headingDeg = headingDeg,
                verticalRateMps = verticalRateMps,
                rssiDbm = rssiDbm,
                timestampMs = lastSeenMs,
            )
        }
    }
}
