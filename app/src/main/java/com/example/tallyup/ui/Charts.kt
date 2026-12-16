@file:OptIn(ExperimentalTextApi::class)

package com.example.tallyup.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.tallyup.util.Analytics
import com.example.tallyup.util.Fmt
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

/** Accent used by the dashboard charts (a soft blue that reads on both themes). */
val ChartBlue = Color(0xFF8AB4F8)
val ChartLilac = Color(0xFFC3A6E0)

/** One line on a [LineChart]. A null value is a gap (no data), never drawn as zero. */
data class LineSeries(
    val name: String,
    val values: List<Double?>,
    val color: Color,
    val dashed: Boolean = false
)

/** One x position of a [GroupedBarChart] with one value per series. */
data class BarGroup(val label: String, val values: List<Double>)

private data class Axis(val min: Double, val max: Double, val step: Double)

/** Rounds the data range to tidy tick values (1, 2, 5 x 10^n). Always includes 0. */
private fun niceAxis(lo: Double, hi: Double, targetTicks: Int = 4): Axis {
    val minV = min(lo, 0.0)
    val maxV = max(hi, 0.0)
    val span = if (maxV - minV <= 0.0) 1.0 else maxV - minV
    val rough = span / targetTicks
    val mag = 10.0.pow(floor(log10(rough)))
    val norm = rough / mag
    val step = mag * when {
        norm <= 1.0 -> 1.0
        norm <= 2.0 -> 2.0
        norm <= 5.0 -> 5.0
        else -> 10.0
    }
    return Axis(floor(minV / step) * step, kotlin.math.ceil(maxV / step) * step, step)
}

/** Chart readout line shown above a chart while a point or bar is selected. */
@Composable
private fun Readout(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 2,
        modifier = Modifier.fillMaxWidth().height(34.dp)
    )
}

/** Small colour key for chart series. */
@Composable
fun ChartLegend(items: List<Pair<String, Color>>, modifier: Modifier = Modifier) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
        items.forEach { (name, color) ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(10.dp).clip(RoundedCornerShape(3.dp)).background(color))
                Spacer(Modifier.width(6.dp))
                Text(name, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/**
 * Multi-series line chart. Touch or drag along the chart to read the exact values for that x position
 * in the line above it. [xLabels] has one entry per x position; every [labelEvery]-th one is drawn.
 */
@Composable
fun LineChart(
    series: List<LineSeries>,
    xLabels: List<String>,
    symbol: String,
    modifier: Modifier = Modifier,
    chartHeight: Dp = 180.dp,
    labelEvery: Int = 5,
    hint: String = "Touch the chart for exact values"
) {
    val n = xLabels.size
    val scheme = MaterialTheme.colorScheme
    val grid = scheme.outlineVariant
    val labelColor = scheme.onSurfaceVariant
    val measurer = rememberTextMeasurer()
    var selected by remember(n) { mutableIntStateOf(-1) }

    val all = series.flatMap { it.values }.filterNotNull()
    val axis = niceAxis(all.minOrNull() ?: 0.0, all.maxOrNull() ?: 0.0)

    Column(modifier) {
        Readout(
            if (selected in 0 until n) {
                xLabels[selected] + "   " + series.mapNotNull { s ->
                    s.values.getOrNull(selected)?.let { s.name + " " + Fmt.money(symbol, it) }
                }.joinToString("  \u2022  ")
            } else hint
        )
        Canvas(
            Modifier
                .fillMaxWidth()
                .height(chartHeight)
                .pointerInput(n) {
                    detectTapGestures { p ->
                        selected = indexAt(p.x, size.width.toFloat(), n, 44.dp.toPx())
                    }
                }
                .pointerInput(n) {
                    detectHorizontalDragGestures { change, _ ->
                        selected = indexAt(change.position.x, size.width.toFloat(), n, 44.dp.toPx())
                    }
                }
        ) {
            val left = 44.dp.toPx()
            val bottom = 20.dp.toPx()
            val plotW = size.width - left
            val plotH = size.height - bottom
            val range = (axis.max - axis.min).let { if (it <= 0.0) 1.0 else it }
            fun y(v: Double): Float = (plotH * (1.0 - (v - axis.min) / range)).toFloat()
            fun x(i: Int): Float = if (n <= 1) left + plotW / 2f else left + plotW * i / (n - 1)

            val tickStyle = TextStyle(fontSize = 10.sp, color = labelColor)
            var t = axis.min
            var guard = 0
            while (t <= axis.max + axis.step * 0.001 && guard < 12) {
                val yy = y(t)
                drawLine(grid, Offset(left, yy), Offset(size.width, yy), strokeWidth = 1.dp.toPx())
                val txt = Fmt.compact(symbol, t)
                val m = measurer.measure(txt, tickStyle)
                drawText(m, topLeft = Offset(0f, yy - m.size.height / 2f))
                t += axis.step
                guard++
            }
            for (i in 0 until n) {
                if (i % max(1, labelEvery) == 0 || i == n - 1) {
                    val m = measurer.measure(xLabels[i], tickStyle)
                    val xx = (x(i) - m.size.width / 2f).coerceIn(left, size.width - m.size.width)
                    drawText(m, topLeft = Offset(xx, plotH + 4.dp.toPx()))
                }
            }
            if (selected in 0 until n) {
                drawLine(labelColor.copy(alpha = 0.5f), Offset(x(selected), 0f), Offset(x(selected), plotH), strokeWidth = 1.dp.toPx())
            }
            series.forEach { s ->
                val path = Path()
                var open = false
                s.values.forEachIndexed { i, v ->
                    if (v == null) {
                        open = false
                    } else {
                        if (!open) { path.moveTo(x(i), y(v)); open = true } else path.lineTo(x(i), y(v))
                    }
                }
                drawPath(
                    path,
                    color = s.color,
                    style = Stroke(
                        width = 2.5.dp.toPx(),
                        cap = StrokeCap.Round,
                        pathEffect = if (s.dashed) PathEffect.dashPathEffect(floatArrayOf(14f, 10f)) else null
                    )
                )
                if (selected in 0 until n) {
                    s.values.getOrNull(selected)?.let { v -> drawCircle(s.color, 4.5.dp.toPx(), Offset(x(selected), y(v))) }
                }
            }
        }
    }
}

private fun indexAt(px: Float, width: Float, n: Int, left: Float): Int {
    if (n <= 0) return -1
    if (n == 1) return 0
    val plotW = width - left
    val frac = ((px - left) / plotW).coerceIn(0f, 1f)
    return (frac * (n - 1)).roundToInt().coerceIn(0, n - 1)
}

/**
 * Grouped bar chart (e.g. income next to expense per bucket). Tap a group to read exact values.
 * Bars start at zero; [colors] and [seriesNames] have one entry per value in a group.
 */
@Composable
fun GroupedBarChart(
    groups: List<BarGroup>,
    colors: List<Color>,
    seriesNames: List<String>,
    symbol: String,
    modifier: Modifier = Modifier,
    chartHeight: Dp = 180.dp,
    labelEvery: Int = 1,
    hint: String = "Tap a bar for exact values"
) {
    val n = groups.size
    val scheme = MaterialTheme.colorScheme
    val measurer = rememberTextMeasurer()
    var selected by remember(n) { mutableIntStateOf(-1) }
    val all = groups.flatMap { it.values }
    val axis = niceAxis(0.0, all.maxOrNull() ?: 0.0)

    Column(modifier) {
        Readout(
            if (selected in 0 until n) {
                groups[selected].label + "   " + groups[selected].values.mapIndexed { i, v ->
                    seriesNames.getOrElse(i) { "" } + " " + Fmt.money(symbol, v)
                }.joinToString("  \u2022  ")
            } else hint
        )
        Canvas(
            Modifier
                .fillMaxWidth()
                .height(chartHeight)
                .pointerInput(n) {
                    detectTapGestures { p ->
                        val left = 44.dp.toPx()
                        val slot = (size.width - left) / max(1, n)
                        val i = ((p.x - left) / slot).toInt()
                        selected = if (i in 0 until n) i else -1
                    }
                }
        ) {
            val left = 44.dp.toPx()
            val bottom = 20.dp.toPx()
            val plotW = size.width - left
            val plotH = size.height - bottom
            val range = (axis.max - axis.min).let { if (it <= 0.0) 1.0 else it }
            fun y(v: Double): Float = (plotH * (1.0 - (v - axis.min) / range)).toFloat()
            val tickStyle = TextStyle(fontSize = 10.sp, color = scheme.onSurfaceVariant)

            var t = axis.min
            var guard = 0
            while (t <= axis.max + axis.step * 0.001 && guard < 12) {
                val yy = y(t)
                drawLine(scheme.outlineVariant, Offset(left, yy), Offset(size.width, yy), strokeWidth = 1.dp.toPx())
                val m = measurer.measure(Fmt.compact(symbol, t), tickStyle)
                drawText(m, topLeft = Offset(0f, yy - m.size.height / 2f))
                t += axis.step
                guard++
            }
            if (n == 0) return@Canvas
            val slot = plotW / n
            val seriesCount = max(1, groups.maxOf { it.values.size })
            val barW = (slot * 0.78f / seriesCount).coerceAtMost(28.dp.toPx())
            val groupW = barW * seriesCount
            val zeroY = y(0.0)
            groups.forEachIndexed { gi, g ->
                val gx = left + slot * gi + (slot - groupW) / 2f
                if (gi == selected) {
                    drawRoundRect(
                        scheme.onSurface.copy(alpha = 0.07f),
                        topLeft = Offset(left + slot * gi, 0f),
                        size = Size(slot, plotH),
                        cornerRadius = CornerRadius(6.dp.toPx())
                    )
                }
                g.values.forEachIndexed { si, v ->
                    val top = y(v)
                    val h = abs(zeroY - top)
                    if (h > 0f) {
                        drawRoundRect(
                            colors.getOrElse(si) { ChartBlue },
                            topLeft = Offset(gx + barW * si, min(top, zeroY)),
                            size = Size(max(1f, barW - 2.dp.toPx()), h),
                            cornerRadius = CornerRadius(3.dp.toPx())
                        )
                    }
                }
                if (gi % max(1, labelEvery) == 0) {
                    val m = measurer.measure(g.label, tickStyle)
                    val cx = left + slot * gi + slot / 2f
                    val xx = (cx - m.size.width / 2f).coerceIn(left, size.width - m.size.width)
                    drawText(m, topLeft = Offset(xx, plotH + 4.dp.toPx()))
                }
            }
        }
    }
}

/** Tiny filled line with no axes, for cards. Needs at least two values to draw anything. */
@Composable
fun Sparkline(values: List<Double>, color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        if (values.size < 2) return@Canvas
        val lo = min(0.0, values.min())
        val hi = max(values.max(), lo + 1.0)
        val pad = 4.dp.toPx()
        fun px(i: Int) = pad + (size.width - 2 * pad) * i / (values.size - 1)
        fun py(v: Double) = (size.height - pad - (size.height - 2 * pad) * ((v - lo) / (hi - lo))).toFloat()
        val line = Path()
        values.forEachIndexed { i, v -> if (i == 0) line.moveTo(px(i), py(v)) else line.lineTo(px(i), py(v)) }
        val fill = Path().apply {
            addPath(line)
            lineTo(px(values.size - 1), size.height)
            lineTo(px(0), size.height)
            close()
        }
        drawPath(fill, color.copy(alpha = 0.22f))
        drawPath(line, color, style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round))
        drawCircle(color, 3.5.dp.toPx(), Offset(px(values.size - 1), py(values.last())))
    }
}

/**
 * Seven small bars (Mon..Sun) for the weekly card: this week in colour over last week in a faint
 * track. Days after [todayIndex] have not happened yet and draw no bar.
 */
@Composable
fun MiniWeekBars(
    thisWeek: List<Double>,
    lastWeek: List<Double>,
    todayIndex: Int,
    color: Color,
    modifier: Modifier = Modifier
) {
    val scheme = MaterialTheme.colorScheme
    val letters = listOf("M", "T", "W", "T", "F", "S", "S")
    val peak = max(1.0, max(thisWeek.maxOrNull() ?: 0.0, lastWeek.maxOrNull() ?: 0.0))
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.Bottom) {
        for (i in 0 until 7) {
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Canvas(Modifier.fillMaxWidth().weight(1f)) {
                    val w = size.width
                    val r = CornerRadius(w / 2f)
                    val lastH = (size.height * (lastWeek.getOrElse(i) { 0.0 } / peak)).toFloat()
                    if (lastH > 0f) {
                        drawRoundRect(scheme.surfaceVariant, Offset(0f, size.height - lastH), Size(w, lastH), r)
                    }
                    if (i <= todayIndex) {
                        val h = (size.height * (thisWeek.getOrElse(i) { 0.0 } / peak)).toFloat()
                        val drawH = max(h, w) // keeps a visible dot for a zero day
                        drawRoundRect(
                            if (h > 0f) color else color.copy(alpha = 0.35f),
                            Offset(0f, size.height - drawH), Size(w, drawH), r
                        )
                    }
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    letters[i],
                    style = MaterialTheme.typography.labelSmall,
                    color = if (i == todayIndex) scheme.onSurface else scheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

/**
 * One calendar month as a grid (Mon..Sun columns). Shade = number of income/expense transactions that
 * day. Tapping a day reports it through [onDay]; days outside the month are blank.
 */
@Composable
fun HeatmapMonth(
    month: java.time.YearMonth,
    activity: Map<java.time.LocalDate, Analytics.DayActivity>,
    selected: java.time.LocalDate?,
    today: java.time.LocalDate,
    onDay: (java.time.LocalDate) -> Unit,
    modifier: Modifier = Modifier
) {
    val scheme = MaterialTheme.colorScheme
    val maxCount = activity.values.maxOfOrNull { it.count } ?: 0
    val first = month.atDay(1)
    val lead = first.dayOfWeek.value - 1
    val cells = lead + month.lengthOfMonth()
    val rows = (cells + 6) / 7
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            listOf("M", "T", "W", "T", "F", "S", "S").forEach {
                Text(
                    it,
                    modifier = Modifier.weight(1f),
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.labelSmall,
                    color = scheme.onSurfaceVariant
                )
            }
        }
        for (r in 0 until rows) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                for (c in 0 until 7) {
                    val dayNum = r * 7 + c - lead + 1
                    if (dayNum < 1 || dayNum > month.lengthOfMonth()) {
                        Spacer(Modifier.weight(1f).aspectRatio(1f))
                    } else {
                        val date = month.atDay(dayNum)
                        val level = Analytics.heatLevel(activity[date]?.count ?: 0, maxCount)
                        val fill = if (level == 0) scheme.surfaceVariant.copy(alpha = 0.6f)
                        else ChartBlue.copy(alpha = 0.25f + 0.2f * level)
                        val isFuture = date.isAfter(today)
                        Box(
                            Modifier
                                .weight(1f)
                                .aspectRatio(1f)
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (isFuture) scheme.surfaceVariant.copy(alpha = 0.25f) else fill)
                                .then(
                                    if (date == selected) Modifier.background(scheme.onSurface.copy(alpha = 0.18f)) else Modifier
                                )
                                .clickable { onDay(date) },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                dayNum.toString(),
                                style = MaterialTheme.typography.labelSmall,
                                color = if (level >= 3) Color.Black else scheme.onSurface.copy(alpha = if (isFuture) 0.4f else 1f)
                            )
                        }
                    }
                }
            }
        }
    }
}
