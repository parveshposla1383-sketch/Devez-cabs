package com.example.data

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Address
import android.location.Geocoder
import android.location.Location
import android.os.Build
import android.os.Looper
import androidx.core.content.ContextCompat
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.tasks.await
import java.util.Locale
import kotlin.coroutines.resume

data class GpsFix(
    val latitude: Double,
    val longitude: Double,
    val bearing: Float = 0f,
    val accuracyMeters: Float = 0f,
    val timestampMs: Long = System.currentTimeMillis()
)

class LocationTracker(private val context: Context) {

    private val client: FusedLocationProviderClient =
        LocationServices.getFusedLocationProviderClient(context.applicationContext)

    fun hasLocationPermission(): Boolean {
        val fine = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        return fine || coarse
    }

    @SuppressLint("MissingPermission")
    suspend fun getLastKnownFix(): GpsFix? {
        if (!hasLocationPermission()) return null
        return try {
            val loc: Location? = client.lastLocation.await()
            loc?.let {
                GpsFix(
                    latitude = it.latitude,
                    longitude = it.longitude,
                    bearing = it.bearing,
                    accuracyMeters = it.accuracy,
                    timestampMs = it.time
                )
            }
        } catch (_: Exception) {
            null
        }
    }

    @SuppressLint("MissingPermission")
    fun observeLocationUpdates(intervalMs: Long = 5000L): Flow<GpsFix> = callbackFlow {
        if (!hasLocationPermission()) {
            close()
            return@callbackFlow
        }
        val request = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, intervalMs)
            .setMinUpdateIntervalMillis(intervalMs / 2)
            .build()
        val callback = object : LocationCallback() {
            override fun onLocationResult(result: LocationResult) {
                val loc = result.lastLocation ?: return
                trySend(
                    GpsFix(
                        latitude = loc.latitude,
                        longitude = loc.longitude,
                        bearing = loc.bearing,
                        accuracyMeters = loc.accuracy,
                        timestampMs = loc.time
                    )
                )
            }
        }
        try {
            client.requestLocationUpdates(request, callback, Looper.getMainLooper())
        } catch (_: SecurityException) {
            close()
        }
        awaitClose { client.removeLocationUpdates(callback) }
    }

    @Suppress("DEPRECATION")
    suspend fun reverseGeocode(lat: Double, lng: Double): String {
        if (!Geocoder.isPresent()) return formatCoords(lat, lng)
        return try {
            val geocoder = Geocoder(context.applicationContext, Locale.getDefault())
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                suspendCancellableCoroutine { cont ->
                    geocoder.getFromLocation(lat, lng, 1, object : Geocoder.GeocodeListener {
                        override fun onGeocode(addresses: MutableList<Address>) {
                            if (cont.isActive) cont.resume(addresses.firstOrNull()?.getAddressLine(0) ?: formatCoords(lat, lng))
                        }
                        override fun onError(errorMessage: String?) {
                            if (cont.isActive) cont.resume(formatCoords(lat, lng))
                        }
                    })
                }
            } else {
                val list = geocoder.getFromLocation(lat, lng, 1)
                list?.firstOrNull()?.getAddressLine(0) ?: formatCoords(lat, lng)
            }
        } catch (_: Exception) {
            formatCoords(lat, lng)
        }
    }

    companion object {
        fun formatCoords(lat: Double, lng: Double): String =
            "${String.format(Locale.UK, "%.4f", lat)}, ${String.format(Locale.UK, "%.4f", lng)}"
    }
}
