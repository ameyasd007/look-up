package com.lookup.app.core.sensors

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.os.Looper
import androidx.core.content.ContextCompat
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.lookup.app.core.model.GeoPoint
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import javax.inject.Inject
import javax.inject.Singleton

data class LocationSnapshot(
    val point: GeoPoint,
    val isLiveGps: Boolean,
)

/**
 * Provides GPS observer location with clean fallback when location permission or GPS fix is unavailable.
 */
@Singleton
class LocationEngine @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val fusedClient = LocationServices.getFusedLocationProviderClient(context)

    fun hasLocationPermission(): Boolean {
        val fine = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION)
        val coarse = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION)
        return fine == PackageManager.PERMISSION_GRANTED || coarse == PackageManager.PERMISSION_GRANTED
    }

    @SuppressLint("MissingPermission")
    fun observeLocation(): Flow<LocationSnapshot> = callbackFlow {
        // Emit default observer anchor immediately so celestial & simulator features work right away
        trySend(LocationSnapshot(DEFAULT_FALLBACK_LOCATION, isLiveGps = false))

        if (!hasLocationPermission()) {
            awaitClose { }
            return@callbackFlow
        }

        fusedClient.lastLocation.addOnSuccessListener { loc ->
            if (loc != null) {
                trySend(
                    LocationSnapshot(
                        point = GeoPoint(loc.latitude, loc.longitude, loc.altitude),
                        isLiveGps = true,
                    ),
                )
            }
        }

        val request = LocationRequest.Builder(Priority.PRIORITY_BALANCED_POWER_ACCURACY, 15_000L)
            .setMinUpdateDistanceMeters(25f)
            .build()

        val callback = object : LocationCallback() {
            override fun onLocationResult(result: LocationResult) {
                val loc = result.lastLocation ?: return
                trySend(
                    LocationSnapshot(
                        point = GeoPoint(loc.latitude, loc.longitude, loc.altitude),
                        isLiveGps = true,
                    ),
                )
            }
        }

        try {
            fusedClient.requestLocationUpdates(request, callback, Looper.getMainLooper())
        } catch (_: SecurityException) {
            // Permission revoked mid-flight; stay on fallback
        }

        awaitClose {
            fusedClient.removeLocationUpdates(callback)
        }
    }

    companion object {
        // Default observer point (San Francisco Bay Area) when GPS is unavailable
        val DEFAULT_FALLBACK_LOCATION = GeoPoint(
            latitudeDeg = 37.6213,
            longitudeDeg = -122.3790,
            altitudeMeters = 15.0,
        )
    }
}
