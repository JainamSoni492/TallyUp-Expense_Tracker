package com.example.tallyup.ui

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateIntOffsetAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.OpenInFull
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.example.tallyup.util.DashCard
import com.example.tallyup.util.DashEntry
import com.example.tallyup.util.DashboardLayout
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlin.math.ceil
import kotlin.math.roundToInt

/** True while a card is drawn inside [DashboardGrid]: the grid then paints the card frame itself. */
internal val LocalGridHosted = staticCompositionLocalOf { false }

/** Stops a tap from opening a card right after a drag, or while arranging. */
internal class DashClickGuard {
    var editing: Boolean = false
    private var blockedUntil = 0L
    fun hold() { blockedUntil = Long.MAX_VALUE }
    fun release() { blockedUntil = System.currentTimeMillis() + 450 }
    fun ok(): Boolean = !editing && System.currentTimeMillis() >= blockedUntil
}

private enum class TileStyle { FRAMED, OWN, BARE }

private fun styleOf(c: DashCard) = when (c) {
    DashCard.SUMMARY -> TileStyle.OWN   // draws its own surface
    DashCard.RECENT -> TileStyle.BARE   // plain list, edge to edge
    else -> TileStyle.FRAMED
}

private class Slot(val x: Int, val y: Int, val w: Int, val h: Int)

/**
 * The home dashboard. Hold a card to pick it up and drag it anywhere: the others slide out of the way.
 * While a card is selected a handle at its corner resizes it: drag sideways for half/full width, up or
 * down for small/normal/large. A resized card is laid out at its new scale, so text never overlaps.
 */
@Composable
internal fun DashboardGrid(
    entries: List<DashEntry>,
    selected: DashCard?,
    onSelect: (DashCard?) -> Unit,
    onChange: (List<DashEntry>) -> Unit,
    onCommit: (List<DashEntry>) -> Unit,
    scrollState: ScrollState,
    gridTopPx: Int,
    viewportPx: Int,
    guard: DashClickGuard,
    content: @Composable (DashCard, Modifier) -> Unit
) {
    val density = LocalDensity.current
    val haptics = LocalHapticFeedback.current
    val margin = with(density) { 16.dp.roundToPx() }
    val gap = with(density) { 12.dp.roundToPx() }
    val bottomPad = with(density) { 96.dp.roundToPx() }
    val fallbackH = with(density) { 160.dp.roundToPx() }
    val edge = with(density) { 110.dp.roundToPx() }
    val widthThr = with(density) { 56.dp.toPx() }
    val heightStep = with(density) { 80.dp.toPx() }

    var widthPx by remember { mutableIntStateOf(0) }
    val heights = remember { mutableStateMapOf<DashCard, Int>() }
    var settled by remember { mutableStateOf(false) }

    var dragCard by remember { mutableStateOf<DashCard?>(null) }
    var dragDx by remember { mutableFloatStateOf(0f) }
    var dragDy by remember { mutableFloatStateOf(0f) }
    var fingerY by remember { mutableFloatStateOf(0f) }
    var dragBase by remember { mutableStateOf(IntOffset.Zero) }
    var lastSwap by remember { mutableLongStateOf(0L) }

    // ---- slot positions, computed from the order, sizes and each card's measured height
    val rows = DashboardLayout.pack(entries)
    val slots = HashMap<DashCard, Slot>()
    var allKnown = widthPx > 0
    var y = 0
    for (row in rows) {
        val bare = row.size == 1 && styleOf(row[0].card) == TileStyle.BARE
        val m = if (bare) 0 else margin
        val avail = widthPx - 2 * m
        val half = (avail - gap) / 2
        var rowH = 0
        for (e in row) {
            val h = heights[e.card]
            if (h == null) allKnown = false
            rowH = maxOf(rowH, h ?: fallbackH)
        }
        row.forEachIndexed { i, e ->
            slots[e.card] = Slot(m + i * (half + gap), y, if (e.full) avail else half, rowH)
        }
        y += rowH + gap
    }
    val totalH = if (rows.isEmpty()) 0 else y - gap + bottomPad

    val entriesNow by rememberUpdatedState(entries)
    val slotsNow by rememberUpdatedState(slots)

    LaunchedEffect(allKnown) { if (allKnown) settled = true }

    fun swapCheck() {
        val c = dragCard ?: return
        val me = slots[c] ?: return
        val now = System.currentTimeMillis()
        if (now - lastSwap < 220) return
        val cx = dragBase.x + dragDx + me.w / 2f
        val cy = dragBase.y + dragDy + me.h / 2f
        val hit = slots.entries.firstOrNull { en ->
            val s = en.value
            en.key != c && cx >= s.x && cx <= s.x + s.w && cy >= s.y && cy <= s.y + s.h
        }?.key ?: return
        lastSwap = now
        onChange(DashboardLayout.moveTo(entries, c, hit))
    }
    val swapRef = rememberUpdatedState<() -> Unit>({ swapCheck() })

    // Scroll the page while a card is held near the top or bottom edge.
    LaunchedEffect(dragCard) {
        if (dragCard == null) return@LaunchedEffect
        while (isActive) {
            val finger = gridTopPx + dragBase.y + dragDy + fingerY - scrollState.value
            val step = when {
                finger < edge -> -22f
                finger > viewportPx - edge -> 22f
                else -> 0f
            }
            if (step != 0f) {
                val used = scrollState.scrollBy(step)
                if (used != 0f) {
                    dragDy += used
                    swapRef.value()
                }
            }
            delay(16)
        }
    }

    val shape = RoundedCornerShape(28.dp)
    Box(
        Modifier
            .fillMaxWidth()
            .height(with(density) { totalH.toDp() })
            .onSizeChanged { widthPx = it.width }
    ) {
        for (card in DashCard.entries) {
            val e = entries.firstOrNull { it.card == card && it.visible } ?: continue
            val slot = slots[card] ?: continue
            key(card) {
                val isDrag = dragCard == card
                val target = if (isDrag) IntOffset((dragBase.x + dragDx).roundToInt(), (dragBase.y + dragDy).roundToInt())
                else IntOffset(slot.x, slot.y)
                val animated by animateIntOffsetAsState(
                    target,
                    if (settled && !isDrag) spring<IntOffset>(stiffness = Spring.StiffnessMediumLow) else snap<IntOffset>(),
                    label = "tile"
                )
                val pos = if (isDrag) target else animated
                val style = styleOf(card)
                val known = heights[card] != null && widthPx > 0

                Box(
                    Modifier
                        .offset { pos }
                        .width(with(density) { slot.w.toDp() })
                        .height(with(density) { slot.h.toDp() })
                        .zIndex(if (isDrag) 10f else 0f)
                        .graphicsLayer { alpha = if (!known) 0f else if (isDrag) 0.92f else 1f }
                        .pointerInput(card) {
                            detectDragGesturesAfterLongPress(
                                onDragStart = { start ->
                                    val s = slotsNow[card]
                                    if (s != null) {
                                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                        guard.hold()
                                        dragBase = IntOffset(s.x, s.y)
                                        dragDx = 0f
                                        dragDy = 0f
                                        fingerY = start.y
                                        lastSwap = 0L
                                        dragCard = card
                                        onSelect(card)
                                    }
                                },
                                onDrag = { change, amount ->
                                    change.consume()
                                    dragDx += amount.x
                                    dragDy += amount.y
                                    fingerY = change.position.y
                                    swapRef.value()
                                },
                                onDragEnd = {
                                    dragCard = null
                                    guard.release()
                                    onCommit(entriesNow)
                                },
                                onDragCancel = {
                                    dragCard = null
                                    guard.release()
                                    onCommit(entriesNow)
                                }
                            )
                        }
                ) {
                    if (style == TileStyle.FRAMED) {
                        Surface(
                            shape = shape,
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.fillMaxSize()
                        ) {}
                    }
                    ScaledContent(
                        scale = e.scale,
                        onHeight = { h -> if (heights[card] != h) heights[card] = h }
                    ) {
                        CompositionLocalProvider(LocalGridHosted provides (style == TileStyle.FRAMED)) {
                            content(card, Modifier.fillMaxWidth())
                        }
                    }
                    if (selected == card) {
                        Box(Modifier.fillMaxSize().border(2.dp, MaterialTheme.colorScheme.primary, shape))
                    }
                    if (selected == card && !isDrag) {
                        Box(
                            Modifier
                                .align(Alignment.BottomEnd)
                                .padding(8.dp)
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primary)
                                .pointerInput(card) {
                                    var startFull = false
                                    var startZoom = DashboardLayout.DEFAULT_ZOOM
                                    var ax = 0f
                                    var ay = 0f
                                    detectDragGestures(
                                        onDragStart = {
                                            val cur = entriesNow.firstOrNull { it.card == card }
                                            startFull = cur?.full ?: false
                                            startZoom = cur?.zoom ?: DashboardLayout.DEFAULT_ZOOM
                                            ax = 0f
                                            ay = 0f
                                            guard.hold()
                                        },
                                        onDrag = { change, amount ->
                                            change.consume()
                                            ax += amount.x
                                            ay += amount.y
                                            val full = if (!card.half) true else when {
                                                ax > widthThr -> true
                                                ax < -widthThr -> false
                                                else -> startFull
                                            }
                                            val zoom = (startZoom + (ay / heightStep).roundToInt())
                                                .coerceIn(0, DashboardLayout.ZOOMS.lastIndex)
                                            val cur = entriesNow.firstOrNull { it.card == card }
                                            if (cur != null && (cur.full != full || cur.zoom != zoom)) {
                                                onChange(DashboardLayout.resize(entriesNow, card, full, zoom))
                                            }
                                        },
                                        onDragEnd = { guard.release(); onCommit(entriesNow) },
                                        onDragCancel = { guard.release(); onCommit(entriesNow) }
                                    )
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Filled.OpenInFull,
                                contentDescription = "Resize",
                                tint = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Lays [content] out at width / [scale] and draws it scaled by [scale], so the tile is [scale] times as
 * large with everything (text, charts, padding) in proportion. Reports the scaled height through [onHeight].
 */
@Composable
private fun ScaledContent(scale: Float, onHeight: (Int) -> Unit, content: @Composable () -> Unit) {
    Layout(
        content = {
            Box(
                Modifier.graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                    transformOrigin = TransformOrigin(0f, 0f)
                }
            ) { content() }
        }
    ) { measurables, constraints ->
        val w = constraints.maxWidth
        val innerW = (w / scale).roundToInt().coerceAtLeast(1)
        val p = measurables.first().measure(Constraints(minWidth = innerW, maxWidth = innerW))
        val h = ceil(p.height * scale).toInt()
        onHeight(h)
        layout(w, h.coerceAtMost(constraints.maxHeight)) { p.place(0, 0) }
    }
}
