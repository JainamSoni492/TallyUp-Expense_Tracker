package com.example.tallyup.util

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Online place data from OpenStreetMap (Overpass for shops around you, Nominatim for search and area names).
 * No account or key is needed. Every call returns empty/null on any failure so callers fall back to saved
 * places and manual entry.
 */
object PlaceFinder {
    /** One pickable place. [meters] is the distance from the reference point when known. */
    data class Suggestion(val place: Place, val detail: String, val meters: Double?, val saved: Boolean, val savedId: Long? = null)

    fun meters(aLat: Double, aLon: Double, bLat: Double, bLon: Double): Double {
        val r = 6_371_000.0
        val dLat = Math.toRadians(bLat - aLat)
        val dLon = Math.toRadians(bLon - aLon)
        val h = sin(dLat / 2) * sin(dLat / 2) + cos(Math.toRadians(aLat)) * cos(Math.toRadians(bLat)) * sin(dLon / 2) * sin(dLon / 2)
        return 2 * r * atan2(sqrt(h), sqrt(1 - h))
    }

    /**
     * The saved place to choose automatically: clearly the closest one within 40 m. When two are close together
     * (a busy market) nothing is chosen and the person taps one.
     */
    fun autoPick(savedNearestFirst: List<Suggestion>): Suggestion? {
        val first = savedNearestFirst.firstOrNull() ?: return null
        val d = first.meters ?: return null
        if (d > 40.0) return null
        val second = savedNearestFirst.getOrNull(1)?.meters
        return if (second == null || second >= d * 2 + 10.0) first else null
    }

    private fun request(url: String, body: String? = null, connectMs: Int = 6_000, readMs: Int = 10_000): String? = try {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = connectMs
        c.readTimeout = readMs
        c.setRequestProperty("User-Agent", "TallyUp-ExpenseTracker/1.0 (personal expense app)")
        c.setRequestProperty("Accept-Language", Locale.getDefault().toLanguageTag())
        if (body != null) {
            c.requestMethod = "POST"
            c.doOutput = true
            c.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
            c.outputStream.use { it.write(body.toByteArray()) }
        }
        if (c.responseCode in 200..299) c.inputStream.bufferedReader().use { it.readText() } else null
    } catch (e: Exception) {
        null
    }

    private val NOISY = setOf("parking", "bench", "waste_basket", "bicycle_parking", "parking_space", "shelter", "toilets", "post_box", "recycling")

    /** Named shops, restaurants and other businesses within [radius] metres, nearest first. */
    suspend fun nearby(lat: Double, lon: Double, radius: Int = 150): List<Suggestion> = withContext(Dispatchers.IO) {
        val around = "(around:$radius,$lat,$lon)"
        val q = "[out:json][timeout:8];(" +
            listOf("shop", "amenity", "tourism", "office", "craft").joinToString("") { "nwr$around[\"name\"][\"$it\"];" } +
            ");out center tags 80;"
        val text = request("https://overpass-api.de/api/interpreter", "data=" + URLEncoder.encode(q, "UTF-8"))
            ?: return@withContext emptyList()
        try {
            val arr = JSONObject(text).optJSONArray("elements") ?: return@withContext emptyList()
            val out = ArrayList<Suggestion>()
            for (i in 0 until arr.length()) {
                val e = arr.getJSONObject(i)
                val tags = e.optJSONObject("tags") ?: continue
                val name = tags.optString("name").trim()
                if (name.isEmpty() || tags.optString("amenity") in NOISY) continue
                val pLat = if (e.has("lat")) e.getDouble("lat") else e.optJSONObject("center")?.optDouble("lat") ?: continue
                val pLon = if (e.has("lon")) e.getDouble("lon") else e.optJSONObject("center")?.optDouble("lon") ?: continue
                if (pLat.isNaN() || pLon.isNaN()) continue
                val kind = listOf("shop", "amenity", "tourism", "office", "craft")
                    .firstNotNullOfOrNull { k -> tags.optString(k).takeIf { it.isNotBlank() } }
                    ?.replace('_', ' ')?.replaceFirstChar { it.uppercase() } ?: ""
                out.add(Suggestion(Place(name, pLat, pLon), kind, meters(lat, lon, pLat, pLon), false))
            }
            out.sortedBy { it.meters }.distinctBy { it.place.name.lowercase() }.take(10)
        } catch (e: Exception) {
            emptyList()
        }
    }

    /** Free-text place search (any shop, restaurant, landmark or address), biased towards [nearLat]/[nearLon] when given. */
    suspend fun search(query: String, nearLat: Double?, nearLon: Double?): List<Suggestion> = withContext(Dispatchers.IO) {
        var url = "https://nominatim.openstreetmap.org/search?q=" + URLEncoder.encode(query, "UTF-8") +
            "&format=jsonv2&limit=8&addressdetails=1"
        if (nearLat != null && nearLon != null) {
            url += "&viewbox=${nearLon - 0.25},${nearLat + 0.25},${nearLon + 0.25},${nearLat - 0.25}"
        }
        val text = request(url) ?: return@withContext emptyList()
        try {
            val arr = JSONArray(text)
            val out = ArrayList<Suggestion>()
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val pLat = o.optString("lat").toDoubleOrNull() ?: continue
                val pLon = o.optString("lon").toDoubleOrNull() ?: continue
                val display = o.optString("display_name")
                val name = o.optString("name").trim()
                val area = o.optJSONObject("address")?.let { areaFrom(it) }
                val label = if (name.isNotEmpty()) listOfNotNull(name, area).distinct().joinToString(", ")
                else display.split(",").take(3).joinToString(",").trim()
                if (label.isEmpty()) continue
                val dist = if (nearLat != null && nearLon != null) meters(nearLat, nearLon, pLat, pLon) else null
                out.add(Suggestion(Place(label, pLat, pLon), display, dist, false))
            }
            out
        } catch (e: Exception) {
            emptyList()
        }
    }

    private val LOCAL_RANK = listOf("suburb", "quarter", "neighbourhood", "locality", "village", "hamlet")

    /**
     * Area and city for a position, e.g. "Ghatlodiya, Ahmedabad". Looks up the named suburb/neighbourhood that
     * contains the point (Overpass), and fills any gap from Nominatim's address. Null when offline.
     */
    suspend fun areaOnline(lat: Double, lon: Double, quick: Boolean = false): String? = withContext(Dispatchers.IO) {
        var local: String? = null
        var city: String? = null
        // quick: one short Nominatim call only, for places where the caller cannot wait (the island save).
        val q = "[out:json][timeout:8];is_in($lat,$lon)->.a;area.a[\"place\"][\"name\"];out tags;"
        if (!quick) request("https://overpass-api.de/api/interpreter", "data=" + URLEncoder.encode(q, "UTF-8"))?.let { text ->
            try {
                val arr = JSONObject(text).optJSONArray("elements")
                val byPlace = HashMap<String, String>()
                if (arr != null) for (i in 0 until arr.length()) {
                    val t = arr.getJSONObject(i).optJSONObject("tags") ?: continue
                    val n = t.optString("name:en").ifBlank { t.optString("name") }.trim()
                    if (n.isNotEmpty()) byPlace.putIfAbsent(t.optString("place"), n)
                }
                local = LOCAL_RANK.firstNotNullOfOrNull { byPlace[it] }
                city = byPlace["city"] ?: byPlace["town"]
            } catch (e: Exception) {
            }
        }
        if (local == null || city == null) {
            request(
                "https://nominatim.openstreetmap.org/reverse?format=jsonv2&zoom=18&addressdetails=1&lat=$lat&lon=$lon",
                connectMs = if (quick) 2_000 else 6_000, readMs = if (quick) 3_000 else 10_000
            )?.let { text ->
                try {
                    JSONObject(text).optJSONObject("address")?.let { a ->
                        if (local == null) local = firstOf(a, "suburb", "quarter", "neighbourhood", "residential", "city_district", "village", "hamlet", "road")
                        if (city == null) city = firstOf(a, "city", "town", "municipality", "state_district", "county")
                    }
                } catch (e: Exception) {
                }
            }
        }
        cleanArea(local, city)
    }

    private fun firstOf(a: JSONObject, vararg keys: String): String? =
        keys.firstNotNullOfOrNull { k -> a.optString(k).trim().takeIf { it.isNotEmpty() } }

    /** "Area, City" without repeating the same name twice (e.g. "Ahmedabad, Ahmedabad" becomes "Ahmedabad"). */
    fun cleanArea(local: String?, city: String?): String? {
        val l = local?.trim().orEmpty()
        val c = city?.trim().orEmpty()
        return when {
            l.isEmpty() -> c.ifEmpty { null }
            c.isEmpty() || l.equals(c, true) || l.contains(c, true) || c.contains(l, true) -> l
            else -> "$l, $c"
        }
    }

    private fun areaFrom(a: JSONObject): String? = cleanArea(
        firstOf(a, "suburb", "quarter", "neighbourhood", "residential", "city_district", "village", "hamlet", "road"),
        firstOf(a, "city", "town", "municipality", "state_district", "county")
    )
}
