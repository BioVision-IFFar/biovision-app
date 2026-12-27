package br.edu.iffar.biovision.util

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Geocoder
import androidx.core.content.ContextCompat
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

class LocationHelper(private val context: Context) {

    private val fusedLocationClient = LocationServices.getFusedLocationProviderClient(context)

    fun hasLocationPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED || ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
    }

    @SuppressLint("MissingPermission")
    suspend fun getCurrentLocationDetails(fresh: Boolean = false): LocationData? {
        if (!hasLocationPermission()) return null

        return try {
            val location = if (fresh) {
                val cancellation = CancellationTokenSource()
                try {
                    withTimeoutOrNull(10_000) {
                        fusedLocationClient.getCurrentLocation(
                            Priority.PRIORITY_BALANCED_POWER_ACCURACY, cancellation.token
                        ).await()
                    }
                } finally {
                    cancellation.cancel()
                }
            } else fusedLocationClient.lastLocation.await() ?: run {
                val cancellation = CancellationTokenSource()
                try {
                    withTimeoutOrNull(10_000) {
                        fusedLocationClient.getCurrentLocation(
                            Priority.PRIORITY_BALANCED_POWER_ACCURACY, cancellation.token
                        ).await()
                    }
                } finally {
                    cancellation.cancel()
                }
            }
            if (location != null) {
                // The legacy geocoder may block on network/Binder, even in a suspend function.
                val addresses = withContext(Dispatchers.IO) {
                    runCatching {
                        val geocoder = Geocoder(context, Locale.getDefault())
                        @Suppress("DEPRECATION")
                        geocoder.getFromLocation(location.latitude, location.longitude, 1)
                    }.getOrNull()
                }
                if (!addresses.isNullOrEmpty()) {
                    val address = addresses[0]
                    LocationData(
                        city = address.locality ?: address.subAdminArea ?: "Desconhecido",
                        state = address.adminArea ?: "",
                        countryCode = address.countryCode ?: ""
                    )
                } else LocationData(
                    city = String.format(Locale.US, "%.5f, %.5f", location.latitude, location.longitude),
                    state = "",
                    countryCode = ""
                )
            } else null
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }

    data class LocationData(
        val city: String,
        val state: String,
        val countryCode: String
    ) {
        fun toFullString(): String {
            val stateInitials = state.substringBefore(" ").uppercase().takeIf { it.length <= 2 } ?: state.uppercase()
            return listOf(city.uppercase(), stateInitials, countryCode.uppercase())
                .filter { it.isNotBlank() }
                .joinToString(", ")
        }
        
        fun toCityOnly(): String = city.uppercase()
    }
}
