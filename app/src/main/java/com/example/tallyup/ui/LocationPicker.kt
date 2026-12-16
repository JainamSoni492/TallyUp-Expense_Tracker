@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.example.tallyup.ui

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.tallyup.TallyApp
import com.example.tallyup.data.SavedPlace
import com.example.tallyup.data.saveIfNew
import com.example.tallyup.util.AutoPlace
import com.example.tallyup.util.LocationHelper
import com.example.tallyup.util.Place
import com.example.tallyup.util.PlaceFinder
import com.example.tallyup.util.PlaceFinder.Suggestion
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

private fun distLabel(m: Double?): String = when {
    m == null -> ""
    m < 1000 -> "${m.roundToInt()} m"
    else -> String.format(java.util.Locale.ENGLISH, "%.1f km", m / 1000)
}

/**
 * Optional location on a transaction. "Current" names the area you are in and offers the nearest saved
 * places and shops as one-tap choices; a saved place that is clearly the closest is chosen for you.
 * Search finds any place online (OpenStreetMap), and places you pick or save are remembered, offline too.
 * With [auto] (new transactions) the lookup runs on its own when location permission was already given.
 */
@Composable
fun LocationSection(place: Place?, onChange: (Place?) -> Unit, auto: Boolean = false) {
    val context = LocalContext.current
    val db = remember { (context.applicationContext as TallyApp).db }
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var dialogOpen by remember { mutableStateOf(false) }
    var anchor by remember { mutableStateOf<Place?>(null) }
    var suggestions by remember { mutableStateOf<List<Suggestion>>(emptyList()) }

    fun keep(p: Place) {
        if (AutoPlace.isTemporary(p.name)) return
        val lat = p.lat ?: return
        val lon = p.lon ?: return
        scope.launch(Dispatchers.IO) { runCatching { db.savedPlaces().saveIfNew(p.name, lat, lon) } }
    }

    fun fetch(silent: Boolean) {
        if (busy) return
        busy = true
        message = null
        scope.launch {
            when (val fix = LocationHelper.current(context)) {
                is LocationHelper.Fix.Found -> {
                    val here = fix.place
                    val hLat = here.lat!!
                    val hLon = here.lon!!
                    anchor = here
                    val saved = withContext(Dispatchers.IO) { runCatching { db.savedPlaces().all() }.getOrDefault(emptyList()) }
                        .map { Suggestion(Place(it.name, it.lat, it.lon), "My place", PlaceFinder.meters(hLat, hLon, it.lat, it.lon), true, it.id) }
                        .filter { (it.meters ?: Double.MAX_VALUE) <= 200.0 }
                        .sortedBy { it.meters }
                    suggestions = saved.take(3)
                    onChange(PlaceFinder.autoPick(saved)?.place ?: here)
                    val online = PlaceFinder.nearby(hLat, hLon)
                    val have = saved.map { it.place.name.lowercase() }.toSet()
                    suggestions = (saved + online.filter { it.place.name.lowercase() !in have }).take(3)
                }
                LocationHelper.Fix.NoPermission ->
                    if (!silent) message = "Location permission is off. Search or type a place instead."
                LocationHelper.Fix.Unavailable ->
                    if (!silent) message = "Couldn't get your location (is location turned on?). Search or type a place instead."
            }
            busy = false
        }
    }

    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { r ->
        if (r.values.any { it }) fetch(false)
        else message = "Location permission denied. You can still search or type a place."
    }

    // A new transaction gets its place by itself: use it when permission exists, otherwise ask once.
    var askedOnce by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(auto) {
        if (!auto || place != null) return@LaunchedEffect
        if (LocationHelper.hasPermission(context)) fetch(true)
        else if (!askedOnce) {
            askedOnce = true
            permission.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (place != null) {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(Modifier.padding(start = 16.dp, top = 8.dp, bottom = 8.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Place, contentDescription = null)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(place.name, style = MaterialTheme.typography.bodyLarge, maxLines = 2)
                        if (place.lat != null && place.lon != null) {
                            Text(
                                LocationHelper.coordsLabel(place.lat, place.lon),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    IconButton(onClick = { dialogOpen = true }) { Icon(Icons.Filled.Edit, contentDescription = "Edit location") }
                    IconButton(onClick = { onChange(null); message = null }) {
                        Icon(Icons.Filled.Close, contentDescription = "Remove location")
                    }
                }
            }
        }
        if (suggestions.isNotEmpty()) {
            Text("Nearby", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                suggestions.forEach { s ->
                    FilterChip(
                        selected = place?.name == s.place.name,
                        onClick = { onChange(s.place); keep(s.place) },
                        label = {
                            Text(
                                s.place.name + (s.meters?.let { " \u2022 " + distLabel(it) } ?: ""),
                                maxLines = 1, overflow = TextOverflow.Ellipsis
                            )
                        }
                    )
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            OutlinedButton(
                onClick = {
                    if (LocationHelper.hasPermission(context)) fetch(false)
                    else permission.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
                },
                enabled = !busy,
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier.weight(1f)
            ) {
                if (busy) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                else Icon(Icons.Filled.MyLocation, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(if (busy) "Locating…" else "Current", maxLines = 1)
            }
            OutlinedButton(
                onClick = { dialogOpen = true },
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.Filled.Search, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(if (place == null) "Search / add" else "Change", maxLines = 1)
            }
        }
        if (message != null) {
            Text(message!!, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        }
    }

    if (dialogOpen) {
        PlaceDialog(
            initial = place,
            anchor = anchor,
            onDismiss = { dialogOpen = false },
            onConfirm = { p, remember ->
                if (remember) keep(p)
                onChange(p)
                message = null
                dialogOpen = false
            }
        )
    }
}

@Composable
private fun PlaceDialog(initial: Place?, anchor: Place?, onDismiss: () -> Unit, onConfirm: (Place, Boolean) -> Unit) {
    val context = LocalContext.current
    val db = remember { (context.applicationContext as TallyApp).db }
    val scope = rememberCoroutineScope()
    var text by remember { mutableStateOf(initial?.name ?: "") }
    var results by remember { mutableStateOf<List<Suggestion>>(emptyList()) }
    var searching by remember { mutableStateOf(false) }
    var searched by remember { mutableStateOf(false) }
    var saved by remember { mutableStateOf<List<SavedPlace>>(emptyList()) }
    var note by remember { mutableStateOf<String?>(null) }
    val ref = remember { anchor ?: LocationHelper.lastKnown(context) }

    LaunchedEffect(Unit) { saved = runCatching { db.savedPlaces().all() }.getOrDefault(emptyList()) }

    fun asSuggestion(s: SavedPlace) = Suggestion(
        Place(s.name, s.lat, s.lon), "My place",
        if (ref?.lat != null && ref.lon != null) PlaceFinder.meters(ref.lat, ref.lon, s.lat, s.lon) else null, true, s.id
    )

    fun runSearch() {
        val q = text.trim()
        if (q.isEmpty() || searching) return
        searching = true
        note = null
        scope.launch {
            val local = saved.filter { it.name.contains(q, ignoreCase = true) }.map(::asSuggestion)
            var online = PlaceFinder.search(q, ref?.lat, ref?.lon)
            if (online.isEmpty()) online = LocationHelper.search(context, q).map { Suggestion(it, "", null, false) }
            results = local + online.filter { o -> local.none { it.place.name.equals(o.place.name, true) } }
            searched = true
            searching = false
        }
    }

    /** Saves [text] as a place at the current position, then uses it. */
    fun saveHere() {
        val name = text.trim()
        if (name.isEmpty() || searching) return
        searching = true
        note = null
        scope.launch {
            val fix = LocationHelper.current(context)
            val here = (fix as? LocationHelper.Fix.Found)?.place
            if (here?.lat == null || here.lon == null) {
                note = "Turn on location (and allow it) to save a place at your spot."
                searching = false
            } else {
                val p = Place(name, here.lat, here.lon)
                runCatching { db.savedPlaces().saveIfNew(name, here.lat, here.lon) }
                searching = false
                onConfirm(p, false)
            }
        }
    }

    val shown: List<Suggestion> = if (searched || text.isNotBlank() && results.isNotEmpty()) results
    else saved.map(::asSuggestion).sortedBy { it.meters ?: Double.MAX_VALUE }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Location") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = text,
                    onValueChange = { if (it.length <= 120) { text = it; searched = false; results = emptyList() } },
                    label = { Text("Shop, place or address") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { runSearch() }),
                    trailingIcon = {
                        IconButton(onClick = ::runSearch, enabled = text.isNotBlank() && !searching) {
                            Icon(Icons.Filled.Search, contentDescription = "Search")
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )
                if (searching) {
                    Box(Modifier.fillMaxWidth().padding(8.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                    }
                } else if (shown.isNotEmpty()) {
                    if (!searched) Text("My places", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    LazyColumn(Modifier.heightIn(max = 240.dp)) {
                        items(shown) { s ->
                            Row(
                                Modifier.fillMaxWidth().clickable { onConfirm(s.place, !s.saved) }.padding(vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(s.place.name, style = MaterialTheme.typography.bodyMedium, maxLines = 2)
                                    val sub = listOf(if (s.saved) "My place" else s.detail.take(60), distLabel(s.meters)).filter { it.isNotEmpty() }.joinToString(" \u2022 ")
                                    if (sub.isNotEmpty()) Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                if (s.saved && s.savedId != null) {
                                    IconButton(onClick = {
                                        scope.launch {
                                            runCatching { db.savedPlaces().delete(s.savedId) }
                                            saved = runCatching { db.savedPlaces().all() }.getOrDefault(emptyList())
                                            results = results.filter { it.savedId != s.savedId }
                                        }
                                    }) { Icon(Icons.Filled.Delete, contentDescription = "Forget this place") }
                                }
                            }
                            HorizontalDivider()
                        }
                    }
                } else if (searched) {
                    Text(
                        "No matches found. You can use the text as typed, or save it as your own place at your current spot.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    Text(
                        "Search any shop or place, or type a name and save it at your current spot.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (text.isNotBlank()) {
                    OutlinedButton(onClick = ::saveHere, enabled = !searching, modifier = Modifier.fillMaxWidth()) {
                        Text("Save \"${text.trim().take(24)}\" as my place here", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                note?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton(
                enabled = text.isNotBlank(),
                onClick = {
                    val t = text.trim()
                    // Unchanged text keeps the coordinates that came with it.
                    onConfirm(if (initial != null && t == initial.name) initial else Place(t, null, null), false)
                }
            ) { Text("Use as typed") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
