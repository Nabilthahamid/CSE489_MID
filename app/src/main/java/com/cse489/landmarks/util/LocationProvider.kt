package com.cse489.landmarks.util

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.LocationManager
import androidx.core.content.ContextCompat
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import com.google.android.gms.tasks.Task
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

sealed interface LocationResult {
    data class Success(val lat: Double, val lon: Double) : LocationResult
    data object PermissionDenied : LocationResult
    data object GpsDisabled : LocationResult
    data object Unavailable : LocationResult
}

fun LocationResult.errorMessage(): String? = when (this) {
    is LocationResult.Success -> null
    LocationResult.PermissionDenied -> "Location permission is required to use your current position."
    LocationResult.GpsDisabled -> "Location services are turned off. Enable GPS and try again."
    LocationResult.Unavailable -> "Couldn't get a GPS fix. Move somewhere with a clearer sky and try again."
}

class LocationProvider(context: Context) {
    private val appContext = context.applicationContext
    private val client = LocationServices.getFusedLocationProviderClient(appContext)

    fun hasPermission(): Boolean =
        ContextCompat.checkSelfPermission(appContext, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(appContext, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

    private fun isLocationEnabled(): Boolean {
        val lm = appContext.getSystemService(LocationManager::class.java) ?: return true
        return androidx.core.location.LocationManagerCompat.isLocationEnabled(lm)
    }

    /** Fresh fix first (getCurrentLocation), then falls back to the last known location. */
    @SuppressLint("MissingPermission")
    suspend fun current(): LocationResult {
        if (!hasPermission()) return LocationResult.PermissionDenied
        if (!isLocationEnabled()) return LocationResult.GpsDisabled
        val fresh = runCatching {
            val cts = CancellationTokenSource()
            client.getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, cts.token).awaitOrNull { cts.cancel() }
        }.getOrNull()
        val loc = fresh ?: runCatching { client.lastLocation.awaitOrNull() }.getOrNull()
        return if (loc != null) LocationResult.Success(loc.latitude, loc.longitude) else LocationResult.Unavailable
    }
}

private suspend fun <T> Task<T>.awaitOrNull(onCancel: () -> Unit = {}): T? =
    suspendCancellableCoroutine { cont ->
        addOnSuccessListener { if (cont.isActive) cont.resume(it) }
        addOnFailureListener { if (cont.isActive) cont.resume(null) }
        addOnCanceledListener { if (cont.isActive) cont.resume(null) }
        cont.invokeOnCancellation { onCancel() }
    }
