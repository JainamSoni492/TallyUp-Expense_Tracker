@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)

package com.example.tallyup.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.tallyup.TallyApp
import com.example.tallyup.util.IconEntry
import com.example.tallyup.util.IconGroup
import com.example.tallyup.util.IconKeys
import com.example.tallyup.util.IconSearch
import com.example.tallyup.util.IconStyle
import com.example.tallyup.util.LegacyIcons
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * THE icon picker. Every create/edit screen uses this one component, so a new icon added to the library is
 * available everywhere at once. It shows the current icon, the most recent choices, and opens a full browser
 * (search, groups, filled/outline, favourites) on tap. [selected] may be blank or unknown: the default icon
 * is shown and nothing is changed until the user picks one. Saved value = the icon key (see IconKeys).
 */
@Composable
fun IconPicker(selected: String, tint: Color, onSelect: (String) -> Unit) {
    val context = LocalContext.current
    val app = context.applicationContext as TallyApp
    val scope = rememberCoroutineScope()
    val recents by app.settings.iconRecents.collectAsStateWithLifecycle(initialValue = emptyList())
    var open by remember { mutableStateOf(false) }

    fun choose(key: String) {
        onSelect(key)
        scope.launch { app.settings.addRecentIcon(key) }
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).clickable { open = true }.padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(Modifier.size(48.dp).clip(CircleShape).background(tint.copy(alpha = 0.18f)), contentAlignment = Alignment.Center) {
                Icon(AppIcons.get(selected), contentDescription = null, tint = tint, modifier = Modifier.size(26.dp))
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(if (selected.isBlank()) "Choose an icon" else IconLibrary.label(selected), style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("Search thousands of icons", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            TextButton(onClick = { open = true }) { Text("Browse") }
        }
        if (recents.isNotEmpty()) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(recents.take(10), key = { it }) { key ->
                    IconCell(key = key, selected = key == selected, tint = tint, size = 42.dp, favourite = false, onClick = { choose(key) }, onLongClick = null)
                }
            }
        }
    }

    if (open) {
        IconPickerDialog(
            selected = selected.ifBlank { IconKeys.DEFAULT }, tint = tint,
            onDismiss = { open = false },
            onPick = { key -> choose(key); open = false }
        )
    }
}

private sealed class Tab(val label: String) {
    object Popular : Tab("Popular")
    object Favourites : Tab("Favourites")
    object Recent : Tab("Recent")
    class Group(val group: IconGroup) : Tab(group.label)
}

@Composable
fun IconPickerDialog(selected: String, tint: Color, onDismiss: () -> Unit, onPick: (String) -> Unit) {
    val context = LocalContext.current
    val app = context.applicationContext as TallyApp
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val favourites by app.settings.iconFavourites.collectAsStateWithLifecycle(initialValue = emptyList())
    val recents by app.settings.iconRecents.collectAsStateWithLifecycle(initialValue = emptyList())

    var query by remember { mutableStateOf("") }
    var tab by remember { mutableStateOf<Tab>(Tab.Popular) }
    var style by remember { mutableStateOf(IconStyle.ALL) }

    // The library is parsed once per process; this only waits if it has not finished yet.
    val library by produceState<IconLibrary.Loaded?>(initialValue = null) { value = withContext(Dispatchers.IO) { IconLibrary.get() } }
    val lib = library

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
            Column(Modifier.statusBarsPadding().navigationBarsPadding().imePadding()) {
                Row(Modifier.padding(horizontal = 8.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onDismiss) { Icon(Icons.Filled.Close, contentDescription = "Close") }
                    OutlinedTextField(
                        value = query, onValueChange = { query = it.take(40) },
                        placeholder = { Text("Search icons: bank, fuel, rent, salary…") },
                        leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                        trailingIcon = { if (query.isNotEmpty()) IconButton(onClick = { query = "" }) { Icon(Icons.Filled.Close, contentDescription = "Clear search") } },
                        singleLine = true, shape = RoundedCornerShape(28.dp), modifier = Modifier.weight(1f)
                    )
                }
                Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = style == IconStyle.ALL, onClick = { style = IconStyle.ALL }, label = { Text("All styles") })
                    FilterChip(selected = style == IconStyle.FILLED, onClick = { style = IconStyle.FILLED }, label = { Text("Filled") })
                    FilterChip(selected = style == IconStyle.OUTLINE, onClick = { style = IconStyle.OUTLINE }, label = { Text("Outline") })
                }
                if (query.isBlank()) {
                    val tabs = remember { listOf<Tab>(Tab.Popular, Tab.Favourites, Tab.Recent) + IconGroup.values().map { Tab.Group(it) } }
                    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(tabs, key = { it.label }) { t ->
                            FilterChip(selected = tab.label == t.label, onClick = { tab = t }, label = { Text(t.label) })
                        }
                    }
                }

                if (lib == null) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                } else {
                    val shown: List<IconEntry> = remember(lib, query, tab, style, favourites, recents) {
                        if (query.isNotBlank()) {
                            IconSearch.search(LegacyIcons.entries + lib.entries, query, null, style)
                        } else {
                            fun byKeys(keys: List<String>) = keys.mapNotNull { lib.byKey[it] }.filter {
                                style == IconStyle.ALL || (style == IconStyle.OUTLINE) == it.outline
                            }
                            when (val t = tab) {
                                Tab.Popular -> byKeys(LegacyIcons.entries.map { it.key } + lib.popular)
                                Tab.Favourites -> byKeys(favourites)
                                Tab.Recent -> byKeys(recents)
                                is Tab.Group -> IconSearch.search(
                                    if (t.group == IconGroup.OTHER) lib.entries else LegacyIcons.entries + lib.entries, "", t.group, style
                                )
                            }
                        }
                    }
                    Text(
                        when {
                            shown.isEmpty() && query.isNotBlank() -> "No icons match \"$query\". Try a simpler word, like \"car\" or \"food\"."
                            shown.isEmpty() && tab == Tab.Favourites -> "No favourites yet. Long-press any icon to add it."
                            shown.isEmpty() && tab == Tab.Recent -> "Icons you pick will appear here."
                            shown.isEmpty() -> "Nothing in this group for that style."
                            else -> "${shown.size} icons · long-press to favourite"
                        },
                        style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp)
                    )
                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(60.dp),
                        contentPadding = PaddingValues(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        items(shown, key = { it.key }) { e ->
                            IconCell(
                                key = e.key, selected = e.key == selected, tint = tint, size = 56.dp,
                                favourite = e.key in favourites,
                                onClick = { onPick(e.key) },
                                onLongClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    scope.launch { app.settings.toggleFavouriteIcon(e.key) }
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

/** One icon in a grid or row. The selected icon gets a tinted background and ring; favourites carry a small star. */
@Composable
private fun IconCell(
    key: String, selected: Boolean, tint: Color, size: androidx.compose.ui.unit.Dp,
    favourite: Boolean, onClick: () -> Unit, onLongClick: (() -> Unit)?
) {
    val shape = RoundedCornerShape(14.dp)
    Box(
        Modifier.size(size).clip(shape)
            .background(if (selected) tint.copy(alpha = 0.2f) else Color.Transparent)
            .then(if (selected) Modifier.border(2.dp, tint, shape) else Modifier)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            AppIcons.get(key), contentDescription = IconLibrary.label(key),
            tint = if (selected) tint else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(size * 0.5f)
        )
        if (favourite) {
            Icon(Icons.Filled.Star, contentDescription = "Favourite", tint = Color(0xFFCA8A04), modifier = Modifier.align(Alignment.TopEnd).padding(3.dp).size(12.dp))
        }
    }
}
