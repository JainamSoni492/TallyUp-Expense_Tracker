package com.example.tallyup.ui

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.example.tallyup.data.Account
import com.example.tallyup.util.Fmt
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlin.math.roundToInt

/** Key of the LazyColumn item that holds [AccountReorderList]; used to find it for edge scrolling. */
internal const val REORDER_ITEM_KEY = "reorder"

/**
 * Accounts stacked vertically. Hold a card and drag it up or down: the others slide aside.
 * The new order is saved when the finger lifts.
 */
@Composable
internal fun AccountReorderList(
    accounts: List<Account>,
    balances: Map<Long, Double>,
    symbol: String,
    listState: LazyListState,
    onOrder: (List<Long>) -> Unit
) {
    val density = LocalDensity.current
    val haptics = LocalHapticFeedback.current
    val itemH = with(density) { 76.dp.roundToPx() }
    val step = itemH + with(density) { 10.dp.roundToPx() }
    val edge = with(density) { 100.dp.roundToPx() }

    val ids = accounts.map { it.id }
    var order by remember(ids) { mutableStateOf(ids) }
    var dragId by remember { mutableStateOf<Long?>(null) }
    var dragY by remember { mutableFloatStateOf(0f) }
    var fingerY by remember { mutableFloatStateOf(0f) }
    var startIndex by remember { mutableIntStateOf(0) }
    val orderNow by rememberUpdatedState(order)

    fun check() {
        val id = dragId ?: return
        val cur = order.indexOf(id)
        if (cur < 0) return
        val center = startIndex * step + dragY + itemH / 2f
        val to = (center / step).toInt().coerceIn(0, order.lastIndex)
        if (to != cur) order = order.toMutableList().also { it.removeAt(cur); it.add(to, id) }
    }
    val checkRef = rememberUpdatedState<() -> Unit>({ check() })

    LaunchedEffect(dragId) {
        if (dragId == null) return@LaunchedEffect
        while (isActive) {
            val info = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == REORDER_ITEM_KEY }
            if (info != null) {
                val finger = info.offset + startIndex * step + dragY + fingerY
                val move = when {
                    finger < listState.layoutInfo.viewportStartOffset + edge -> -20f
                    finger > listState.layoutInfo.viewportEndOffset - edge -> 20f
                    else -> 0f
                }
                if (move != 0f) {
                    val used = listState.scrollBy(move)
                    if (used != 0f) { dragY += used; checkRef.value() }
                }
            }
            delay(16)
        }
    }

    val total = ids.size * step
    Box(Modifier.fillMaxWidth().height(with(density) { total.toDp() }).padding(horizontal = 16.dp)) {
        accounts.forEach { a ->
            key(a.id) {
                val isDrag = dragId == a.id
                val targetY = if (isDrag) (startIndex * step + dragY).roundToInt() else order.indexOf(a.id) * step
                val animY by animateIntAsState(
                    targetY,
                    if (isDrag) snap<Int>() else spring<Int>(stiffness = Spring.StiffnessMediumLow),
                    label = "acc"
                )
                val y = if (isDrag) targetY else animY
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = Color(a.color),
                    modifier = Modifier
                        .offset { IntOffset(0, y) }
                        .fillMaxWidth()
                        .height(76.dp)
                        .zIndex(if (isDrag) 1f else 0f)
                        .graphicsLayer { alpha = if (isDrag) 0.92f else 1f }
                        .pointerInput(a.id) {
                            detectDragGesturesAfterLongPress(
                                onDragStart = { start ->
                                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                    startIndex = orderNow.indexOf(a.id)
                                    dragY = 0f
                                    fingerY = start.y
                                    dragId = a.id
                                },
                                onDrag = { change, amount ->
                                    change.consume()
                                    dragY += amount.y
                                    fingerY = change.position.y
                                    checkRef.value()
                                },
                                onDragEnd = { dragId = null; onOrder(orderNow) },
                                onDragCancel = { dragId = null; onOrder(orderNow) }
                            )
                        }
                ) {
                    Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(AppIcons.get(a.iconKey), contentDescription = null, tint = Color.White, modifier = Modifier.size(28.dp))
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                a.name,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                Fmt.money(symbol, balances[a.id] ?: a.initialBalance),
                                style = MaterialTheme.typography.bodyMedium,
                                color = Color.White.copy(alpha = 0.85f),
                                maxLines = 1
                            )
                        }
                        Icon(Icons.Filled.DragHandle, contentDescription = "Hold and drag", tint = Color.White.copy(alpha = 0.8f))
                    }
                }
            }
        }
    }
}
