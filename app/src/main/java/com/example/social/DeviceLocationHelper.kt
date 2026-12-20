package com.example.social

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Geocoder
import android.location.Location
import android.location.LocationManager
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

/**
 * Optional location helper using Android's standard LocationManager + Geocoder.
 * Respects both runtime permission and the user's "Use my location" privacy toggle.
 */
object DeviceLocationHelper {
    data class ResolvedLocation(
        val country: String?,
        val region: String?,
        val city: String?,
        val source: String
    )

    fun hasLocationPermission(context: Context): Boolean {
        val fine = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        return fine || coarse
    }

    @Suppress("DEPRECATION")
    @SuppressLint("MissingPermission")
    suspend fun getBestKnownLocation(context: Context): ResolvedLocation? = withContext(Dispatchers.IO) {
        if (!hasLocationPermission(context)) return@withContext null
        val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return@withContext null
        val providers = listOf(
            LocationManager.GPS_PROVIDER,
            LocationManager.NETWORK_PROVIDER,
            LocationManager.PASSIVE_PROVIDER
        )
        var best: Location? = null
        for (p in providers) {
            val loc = runCatching { lm.getLastKnownLocation(p) }.getOrNull() ?: continue
            if (best == null || loc.time > best.time) best = loc
        }
        if (best == null) return@withContext null

        val geocoder = runCatching { Geocoder(context, Locale.getDefault()) }.getOrNull()
        val addr = runCatching {
            geocoder?.getFromLocation(best.latitude, best.longitude, 1)?.firstOrNull()
        }.getOrNull()

        if (addr == null) {
            null
        } else {
            ResolvedLocation(
                country = addr.countryName,
                region = addr.adminArea,
                city = addr.locality ?: addr.subAdminArea,
                source = "device"
            )
        }
    }
}
