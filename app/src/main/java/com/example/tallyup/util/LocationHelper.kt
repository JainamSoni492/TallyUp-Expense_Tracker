package com.example.tallyup.util

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Address
import android.location.Geocoder
import android.location.Location
import android.location.LocationManager
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import androidx.core.os.CancellationSignal
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale
import kotlin.coroutines.resume

/** A place a user can attach to a transaction. Coordinates are absent for typed-in places. */
data class Place(val name: String, val lat: Double?, val lon: Double?)

/**
 * Location without Google Play Services: LocationManager for the fix and the platform Geocoder for
 * names. Every call can fail or return nothing (no permission, GPS off, no geocoder on the device);
 * callers must fall back to manual entry.
 */
object LocationHelper {
    fun hasPermission(c: Context): Boolean =
        ContextCompat.checkSelfPermission(c, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(c, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

    /** Result of asking for the current position. */
    sealed interface Fix {
        data class Found(val place: Place) : Fix
        data object NoPermission : Fix
        data object Unavailable : Fix
    }

    @SuppressLint("MissingPermission")
    suspend fun current(c: Context): Fix {
        if (!hasPermission(c)) return Fix.NoPermission
        val lm = c.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return Fix.Unavailable
        val loc: Location = (try {
            val providers = listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)
                .filter { runCatching { lm.isProviderEnabled(it) }.getOrDefault(false) }
            var found: Location? = null
            for (p in providers) {
                found = withTimeoutOrNull(12_000) { fresh(c, lm, p) }
                if (found != null) break
            }
            found ?: providers.firstNotNullOfOrNull { runCatching { lm.getLastKnownLocation(it) }.getOrNull() }
        } catch (e: SecurityException) {
            return Fix.NoPermission
        } catch (e: Exception) {
            null
        }) ?: return quickFix(c, freshMs = 0)?.let { (lat, lon) ->
            // No live fix (indoors, GPS off): use the last position TallyUp saw a moment ago, named offline if need be.
            Fix.Found(Place(reverse(c, lat, lon) ?: coordsLabel(lat, lon), lat, lon))
        } ?: Fix.Unavailable
        runCatching { (c.applicationContext as? com.example.tallyup.TallyApp)?.settings?.rememberFix(loc.latitude, loc.longitude) }
        val name = reverse(c, loc.latitude, loc.longitude) ?: coordsLabel(loc.latitude, loc.longitude)
        return Fix.Found(Place(name, loc.latitude, loc.longitude))
    }

    /**
     * A position without any UI: a fresh fix if one arrives within [freshMs], else the newest cached one,
     * else the last position TallyUp itself remembered (at most [maxCacheAgeMs] old). Null when there is none.
     */
    @SuppressLint("MissingPermission")
    suspend fun quickFix(c: Context, freshMs: Long, maxCacheAgeMs: Long = 30 * 60_000L): Pair<Double, Double>? {
        if (!hasPermission(c)) return null
        val lm = c.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return null
        val live: Location? = try {
            val providers = listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)
                .filter { runCatching { lm.isProviderEnabled(it) }.getOrDefault(false) }
            var f: Location? = null
            if (freshMs > 0) for (p in providers) {
                f = withTimeoutOrNull(freshMs) { fresh(c, lm, p) }
                if (f != null) break
            }
            f ?: providers.mapNotNull { runCatching { lm.getLastKnownLocation(it) }.getOrNull() }.maxByOrNull { it.time }
        } catch (e: Exception) {
            null
        }
        val app = c.applicationContext as? com.example.tallyup.TallyApp
        if (live != null) {
            runCatching { app?.settings?.rememberFix(live.latitude, live.longitude) }
            return live.latitude to live.longitude
        }
        val cached = runCatching { app?.settings?.lastFix() }.getOrNull() ?: return null
        return if (System.currentTimeMillis() - cached.time <= maxCacheAgeMs) cached.lat to cached.lon else null
    }

    @SuppressLint("MissingPermission")
    private suspend fun fresh(c: Context, lm: LocationManager, provider: String): Location? =
        suspendCancellableCoroutine { cont ->
            val signal = CancellationSignal()
            cont.invokeOnCancellation { signal.cancel() }
            LocationManagerCompat.getCurrentLocation(lm, provider, signal, ContextCompat.getMainExecutor(c)) {
                if (cont.isActive) cont.resume(it)
            }
        }

    fun coordsLabel(lat: Double, lon: Double): String =
        String.format(Locale.ENGLISH, "%.5f, %.5f", lat, lon)

    @Suppress("DEPRECATION")
    internal suspend fun reverse(c: Context, lat: Double, lon: Double): String? {
        PlaceFinder.areaOnline(lat, lon)?.let { return it }
        return withContext(Dispatchers.IO) {
            try {
                if (!Geocoder.isPresent()) return@withContext null
                Geocoder(c, Locale.getDefault()).getFromLocation(lat, lon, 1)?.firstOrNull()?.let { areaLabel(it) }
            } catch (e: Exception) {
                null
            }
        }
    }

    /** "Alkapuri, Vadodara": the neighbourhood and city, not a full street address. */
    private fun areaLabel(a: Address): String? =
        PlaceFinder.cleanArea(
            a.subLocality ?: a.featureName?.takeIf { f -> f.any { it.isLetter() } && f.length > 3 } ?: a.thoroughfare,
            a.locality ?: a.subAdminArea
        )

    /** Quick cached position (no GPS wait) used only to bias searches; null when the device has none. */
    @SuppressLint("MissingPermission")
    fun lastKnown(c: Context): Place? {
        if (!hasPermission(c)) return null
        val lm = c.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return null
        val l = listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)
            .mapNotNull { runCatching { lm.getLastKnownLocation(it) }.getOrNull() }.maxByOrNull { it.time } ?: return null
        return Place("", l.latitude, l.longitude)
    }

    /** Looks a typed query up. Empty on failure or when the device has no geocoder. */
    @Suppress("DEPRECATION")
    suspend fun search(c: Context, query: String): List<Place> = withContext(Dispatchers.IO) {
        try {
            if (!Geocoder.isPresent()) return@withContext emptyList()
            Geocoder(c, Locale.getDefault()).getFromLocationName(query, 5).orEmpty()
                .map { Place(label(it) ?: query, it.latitude, it.longitude) }
        } catch (e: Exception) {
            emptyList()
        }
    }

    private fun label(a: Address): String? {
        val line = (0..a.maxAddressLineIndex).mapNotNull { a.getAddressLine(it) }.joinToString(", ")
        return line.ifBlank { listOfNotNull(a.featureName, a.locality, a.countryName).joinToString(", ") }
            .ifBlank { null }
    }
}
