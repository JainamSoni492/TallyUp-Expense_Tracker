package com.example.tallyup.util

import android.Manifest
import android.app.Application
import android.content.Context
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.Network
import androidx.core.content.ContextCompat
import com.example.tallyup.TallyApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex

/**
 * Turns the temporary "lat, lon" places (saved while offline) into real area names once a network is available.
 * Runs when the app starts, when the app is opened, and whenever the phone gets a network again.
 * Only the temporary label is replaced, so a place you typed or edited yourself is never touched.
 */
object PlaceRefiner {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lock = Mutex()

    fun watchNetwork(app: Application) {
        if (ContextCompat.checkSelfPermission(app, Manifest.permission.ACCESS_NETWORK_STATE) != PackageManager.PERMISSION_GRANTED) return
        val cm = app.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
        runCatching {
            cm.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    refineSoon(app)
                }
            })
        }
    }

    fun refineSoon(context: Context) {
        val app = context.applicationContext as? TallyApp ?: return
        scope.launch { runCatching { refine(app) } }
    }

    private suspend fun refine(app: TallyApp) {
        if (!lock.tryLock()) return
        try {
            // Always the real database: the island and quick entries write there whatever the screen shows.
            val dao = app.realDb.txns()
            for (t in dao.withCoordinateLabel()) {
                val lat = t.latitude ?: continue
                val lon = t.longitude ?: continue
                val old = t.locationName ?: continue
                if (!AutoPlace.isTemporary(old)) continue
                val saved = runCatching { app.realDb.savedPlaces().all() }.getOrDefault(emptyList())
                    .filter { PlaceFinder.meters(lat, lon, it.lat, it.lon) <= AutoPlace.SAVED_RADIUS_M }
                    .minByOrNull { PlaceFinder.meters(lat, lon, it.lat, it.lon) }
                val name = saved?.name ?: PlaceFinder.areaOnline(lat, lon) ?: LocationHelper.reverse(app, lat, lon)
                // Still offline (or nothing found): leave the temporary label and try again later.
                if (name.isNullOrBlank() || AutoPlace.isTemporary(name)) continue
                dao.renameLocation(t.id, old, name)
            }
        } finally {
            lock.unlock()
        }
    }
}
