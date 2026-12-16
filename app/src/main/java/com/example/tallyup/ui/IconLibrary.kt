package com.example.tallyup.ui

import android.content.Context
import android.util.LruCache
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp
import com.example.tallyup.util.IconEntry
import com.example.tallyup.util.IconKeys
import com.example.tallyup.util.IconParser
import com.example.tallyup.util.LegacyIcons
import java.io.BufferedReader
import java.io.InputStreamReader

/**
 * The bundled Material Design Icons library. Everything is read from the app's own assets
 * (assets/icons/mdi.tsv), so it works offline. Parsing happens once, on a background thread started at app launch
 * ([preload]); a vector is only built when an icon is actually drawn, then cached.
 */
object IconLibrary {
    class Loaded(val entries: List<IconEntry>, val paths: Map<String, String>, val popular: List<String>) {
        val byKey: Map<String, IconEntry> = (LegacyIcons.entries + entries).associateBy { it.key }
    }

    private val lock = Any()
    @Volatile private var loaded: Loaded? = null
    @Volatile private var appContext: Context? = null
    private val vectors = LruCache<String, ImageVector>(600)

    fun install(context: Context) {
        appContext = context.applicationContext
    }

    /** Starts loading in the background so the picker and any saved icon are ready when first needed. */
    fun preload() {
        if (loaded != null) return
        Thread({ try { get() } catch (_: Exception) { } }, "icon-library").start()
    }

    /** The parsed library; blocks (once) if it is still loading. Null if the asset is missing or unreadable. */
    fun get(): Loaded? {
        loaded?.let { return it }
        synchronized(lock) {
            loaded?.let { return it }
            val ctx = appContext ?: return null
            return try {
                val parsed = ctx.assets.open("icons/mdi.tsv").use { s ->
                    BufferedReader(InputStreamReader(s, Charsets.UTF_8)).useLines { IconParser.parse(it) }
                }
                val popular = try {
                    ctx.assets.open("icons/popular.txt").bufferedReader().useLines { seq ->
                        seq.map { it.trim() }.filter { it.isNotEmpty() }.map { IconKeys.mdi(it) }.filter { parsed.paths.containsKey(it) }.toList()
                    }
                } catch (_: Exception) { emptyList() }
                Loaded(parsed.entries, parsed.paths, popular).also { loaded = it }
            } catch (_: Exception) {
                null
            }
        }
    }

    /** The vector for an "mdi:" key, or null when the key is unknown or the library could not be read. */
    fun vector(key: String): ImageVector? {
        if (!IconKeys.isMdi(key)) return null
        vectors.get(key)?.let { return it }
        val d = get()?.paths?.get(key) ?: return null
        return try {
            ImageVector.Builder(
                name = key, defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f
            ).addPath(PathParser().parsePathString(d).toNodes(), fill = SolidColor(Color.Black)).build()
                .also { vectors.put(key, it) }
        } catch (_: Exception) {
            null
        }
    }

    fun label(key: String): String = get()?.byKey?.get(key)?.label
        ?: LegacyIcons.entries.firstOrNull { it.key == key }?.label
        ?: if (IconKeys.isMdi(key)) IconParser.label(IconKeys.mdiName(key)) else "Icon"
}
