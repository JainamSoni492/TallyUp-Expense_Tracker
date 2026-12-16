package com.example.tallyup.util

import android.content.Context
import com.example.tallyup.TallyApp
import com.example.tallyup.data.saveIfNew
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Picks a place for a transaction without asking anyone: used when the person did not add one and for
 * entries made from the dynamic island or the notification, which have no location screen.
 *
 * Order of preference for the NAME of where you are:
 *  1. a place you saved yourself within [SAVED_RADIUS_M] (works offline);
 *  2. the area name from OpenStreetMap, when there is internet;
 *  3. a temporary "lat, lon" label. [PlaceRefiner] replaces it with the real name as soon as a network is back,
 *     so nothing is lost when you are offline.
 * Null only when there is no position at all (no permission, location off, nothing cached).
 */
object AutoPlace {
    const val SAVED_RADIUS_M = 100.0

    /** [fast]: for callers that cannot wait long (island save). Short GPS wait, one short name lookup. */
    suspend fun resolve(context: Context, fast: Boolean): Place? {
        val (lat, lon) = LocationHelper.quickFix(context, freshMs = if (fast) 3_000 else 8_000) ?: return null
        val app = context.applicationContext as TallyApp
        // Always your real saved places: they are only used to NAME where you are.
        val saved = withContext(Dispatchers.IO) { runCatching { app.realDb.savedPlaces().all() }.getOrDefault(emptyList()) }
            .map { it to PlaceFinder.meters(lat, lon, it.lat, it.lon) }
            .filter { it.second <= SAVED_RADIUS_M }
            .sortedBy { it.second }
        saved.firstOrNull()?.let { return Place(it.first.name, lat, lon) }
        val name = PlaceFinder.areaOnline(lat, lon, quick = fast)
            ?: if (fast) null else LocationHelper.reverse(context, lat, lon)
        return Place(name ?: LocationHelper.coordsLabel(lat, lon), lat, lon)
    }

    /** True for the temporary label made by [LocationHelper.coordsLabel]. */
    fun isTemporary(name: String?): Boolean = name != null && COORDS.matches(name.trim())

    private val COORDS = Regex("""-?\d{1,3}\.\d{5}, -?\d{1,3}\.\d{5}""")

    /** Remembers a real (named) place so the next visit is recognised even offline. */
    suspend fun remember(context: Context, p: Place) {
        val lat = p.lat ?: return
        val lon = p.lon ?: return
        if (isTemporary(p.name)) return
        runCatching { (context.applicationContext as TallyApp).realDb.savedPlaces().saveIfNew(p.name, lat, lon) }
    }
}
