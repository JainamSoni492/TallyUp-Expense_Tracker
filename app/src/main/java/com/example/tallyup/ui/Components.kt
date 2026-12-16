@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.example.tallyup.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material3.Surface
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.tallyup.data.Account
import com.example.tallyup.data.Category
import com.example.tallyup.data.Txn
import com.example.tallyup.util.Fmt
import com.example.tallyup.util.Period

@Composable
fun IconBadge(
    icon: ImageVector,
    color: Color,
    modifier: Modifier = Modifier,
    size: Dp = 40.dp
) {
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(color.copy(alpha = 0.16f)),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(size * 0.55f))
    }
}

/** Tinted circular category badge with a coloured glyph. */
@Composable
fun CategoryBadge(
    icon: ImageVector,
    color: Color,
    modifier: Modifier = Modifier,
    size: Dp = 48.dp
) {
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(color.copy(alpha = 0.16f)),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(size * 0.5f))
    }
}

/**
 * One transaction as a soft tile. [showDay] adds Today/Yesterday/date to the subtitle; lists that
 * already sit under a day header pass false and show the time instead.
 *
 * Transfers: [account] is the source and [toAccount] the target. With [viewAccountId] null (global
 * lists) a transfer reads "Cash → Bank" with a neutral amount. With [viewAccountId] set (an account's
 * history) it reads "To Bank" / "From Cash" and the amount carries the sign it has on that account.
 */
/** Pending money linked to a transaction, keyed by transaction id. Provided once at the root. */
val LocalPendingTags = androidx.compose.runtime.compositionLocalOf<Map<Long, com.example.tallyup.data.Pending>> { emptyMap() }

@Composable
fun TxnRow(
    txn: Txn,
    category: Category?,
    account: Account?,
    symbol: String,
    showDay: Boolean = true,
    toAccount: Account? = null,
    viewAccountId: Long? = null,
    onClick: () -> Unit
) {
    val isTransfer = txn.isTransfer
    val outgoing = isTransfer && viewAccountId != null && txn.accountId == viewAccountId
    val incomingTransfer = isTransfer && viewAccountId != null && !outgoing
    val kindLabel = when {
        !isTransfer -> category?.name ?: "Uncategorised"
        outgoing -> "Transfer to " + (toAccount?.name ?: "deleted account")
        incomingTransfer -> "Transfer from " + (account?.name ?: "deleted account")
        else -> (account?.name ?: "?") + " \u2192 " + (toAccount?.name ?: "?")
    }
    val sub = buildList {
        add(kindLabel)
        add(if (showDay) Fmt.shortDay(txn.date) + ", " + Fmt.time(txn.date) else Fmt.time(txn.date))
        // Transfers already name their accounts above.
        if (!isTransfer) account?.name?.let { add(it) }
    }.joinToString("  \u2022  ")
    val amountText: String
    val amountColor: Color
    when {
        !isTransfer -> {
            amountText = (if (txn.isIncome) "+" else "-") + Fmt.money(symbol, txn.amount)
            amountColor = if (txn.isIncome) IncomeColor else ExpenseColor
        }
        outgoing -> {
            amountText = "-" + Fmt.money(symbol, txn.amount)
            amountColor = ExpenseColor
        }
        incomingTransfer -> {
            amountText = "+" + Fmt.money(symbol, txn.amount)
            amountColor = IncomeColor
        }
        else -> {
            amountText = Fmt.money(symbol, txn.amount)
            amountColor = MaterialTheme.colorScheme.onSurface
        }
    }
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 3.dp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (isTransfer) {
                CategoryBadge(
                    icon = Icons.Filled.SwapHoriz,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                CategoryBadge(
                    icon = AppIcons.get(category?.iconKey ?: "more"),
                    color = Color(category?.color ?: 0xFF64748BL)
                )
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    txn.title,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    sub,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                LocalPendingTags.current[txn.id]?.let { pd ->
                    Text(
                        (if (pd.toGive) "To give " else "To get ") + Fmt.money(symbol, pd.amount) + " \u2022 " + pd.name,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (pd.toGive) ExpenseColor else IncomeColor,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Spacer(Modifier.width(8.dp))
            Text(
                amountText,
                style = MaterialTheme.typography.titleMedium,
                color = amountColor,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1
            )
        }
    }
}

/** Section title in the primary colour with an optional outlined pill action on the right. */
@Composable
fun SectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: () -> Unit = {}
) {
    Row(
        modifier.fillMaxWidth().padding(start = 20.dp, end = 16.dp, top = 12.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            title.uppercase(),
            style = MaterialTheme.typography.labelMedium.copy(
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.2.sp
            ),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f)
        )
        if (actionLabel != null) {
            OutlinedButton(
                onClick = onAction,
                shape = CircleShape,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 0.dp),
                modifier = Modifier.height(36.dp)
            ) { Text(actionLabel) }
        }
    }
}

/** Income / Expense / Net in one rounded strip, as compact amounts. */
@Composable
fun SummaryStrip(income: Double, expense: Double, symbol: String, modifier: Modifier = Modifier) {
    val divider = MaterialTheme.colorScheme.outlineVariant
    @Composable
    fun cell(label: String, value: Double, color: Color, m: Modifier) {
        Column(m, horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                label.uppercase(),
                style = MaterialTheme.typography.labelSmall.copy(
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.2.sp
                ),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(4.dp))
            Text(
                Fmt.compact(symbol, value),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = color,
                maxLines = 1
            )
        }
    }
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp)
    ) {
        Row(Modifier.padding(vertical = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            cell("Income", income, IncomeColor, Modifier.weight(1f))
            Box(Modifier.width(1.dp).height(36.dp).background(divider))
            cell("Expense", expense, ExpenseColor, Modifier.weight(1f))
            Box(Modifier.width(1.dp).height(36.dp).background(divider))
            cell("Net", income - expense, MaterialTheme.colorScheme.onSurface, Modifier.weight(1f))
        }
    }
}

/** Arrow plus percentage change versus a previous value. Draws nothing without a baseline. */
@Composable
fun ChangeChip(current: Double, previous: Double, higherIsGood: Boolean, modifier: Modifier = Modifier) {
    if (previous <= 0.0) return
    val pct = (current - previous) / previous * 100.0
    val up = pct >= 0
    val good = (up == higherIsGood)
    val tint = if (good) IncomeColor else ExpenseColor
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Icon(
            if (up) Icons.Filled.ArrowUpward else Icons.Filled.ArrowDownward,
            contentDescription = if (up) "Up" else "Down",
            tint = tint,
            modifier = Modifier.size(16.dp)
        )
        Text(
            String.format(java.util.Locale.ENGLISH, "%.0f%%", kotlin.math.abs(pct)),
            style = MaterialTheme.typography.labelLarge,
            color = tint
        )
    }
}

/** Icon-over-label tile for picking a category or account. */
@Composable
fun SelectableTile(
    label: String,
    icon: ImageVector,
    color: Color,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(20.dp),
        color = if (selected) scheme.primaryContainer else scheme.surfaceVariant.copy(alpha = 0.35f),
        border = BorderStroke(if (selected) 2.dp else 1.dp, if (selected) scheme.primary else scheme.outlineVariant),
        modifier = modifier.width(84.dp)
    ) {
        Column(
            Modifier.padding(horizontal = 6.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            CategoryBadge(icon, color, size = 44.dp)
            Spacer(Modifier.height(6.dp))
            Text(
                label,
                style = MaterialTheme.typography.labelMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = if (selected) scheme.onPrimaryContainer else scheme.onSurface
            )
        }
    }
}

@Composable
fun PeriodBar(
    period: Period,
    label: String,
    canGoNext: Boolean,
    onPeriod: (Period) -> Unit,
    onPrev: () -> Unit,
    onNext: () -> Unit
) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            Period.entries.forEachIndexed { index, p ->
                SegmentedButton(
                    selected = p == period,
                    onClick = { onPeriod(p) },
                    shape = SegmentedButtonDefaults.itemShape(index, Period.entries.size),
                    colors = SegmentedButtonDefaults.colors(
                        activeContainerColor = MaterialTheme.colorScheme.primary,
                        activeContentColor = MaterialTheme.colorScheme.onPrimary,
                        inactiveContainerColor = Color.Transparent,
                        activeBorderColor = MaterialTheme.colorScheme.primary,
                        inactiveBorderColor = MaterialTheme.colorScheme.outlineVariant
                    ),
                    icon = {}
                ) {
                    Text(p.label)
                }
            }
        }
        Row(
            Modifier.fillMaxWidth().padding(top = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onPrev) {
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "Previous")
            }
            Text(
                label,
                modifier = Modifier.weight(1f),
                textAlign = TextAlign.Center,
                style = MaterialTheme.typography.titleMedium
            )
            IconButton(onClick = onNext, enabled = canGoNext) {
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "Next")
            }
        }
    }
}

@Composable
fun EmptyState(icon: ImageVector, text: String, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.fillMaxWidth().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(
            icon,
            contentDescription = null,
            modifier = Modifier.size(48.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
        )
        Text(
            text,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text.uppercase(),
        style = MaterialTheme.typography.labelMedium.copy(
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.2.sp
        ),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.padding(horizontal = 20.dp, vertical = 8.dp)
    )
}

@Composable
fun ConfirmDialog(
    title: String,
    text: String,
    confirm: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(text) },
        confirmButton = { TextButton(onClick = onConfirm) { Text(confirm) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
fun ColorPicker(selected: Long, onSelect: (Long) -> Unit) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Palette.colors.forEach { c ->
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(Color(c))
                    .clickable { onSelect(c) },
                contentAlignment = Alignment.Center
            ) {
                if (c == selected) {
                    Icon(
                        Icons.Filled.Check,
                        contentDescription = "Selected",
                        tint = Color.White,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

@Composable
fun DateField(millis: Long, onChange: (Long) -> Unit, modifier: Modifier = Modifier) {
    var open by remember { mutableStateOf(false) }
    OutlinedButton(onClick = { open = true }, modifier = modifier) {
        Icon(Icons.Filled.CalendarMonth, contentDescription = null)
        Spacer(Modifier.width(8.dp))
        Text(Fmt.date(millis))
    }
    if (open) {
        val state = rememberDatePickerState(initialSelectedDateMillis = Fmt.toPickerMillis(millis))
        DatePickerDialog(
            onDismissRequest = { open = false },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let { onChange(Fmt.fromPickerMillis(it)) }
                    open = false
                }) { Text("OK") }
            },
            dismissButton = { TextButton(onClick = { open = false }) { Text("Cancel") } }
        ) {
            DatePicker(state = state)
        }
    }
}

/** Date and time buttons that edit one timestamp. Picking a date keeps the time, and vice versa. */
@Composable
fun DateTimeFields(millis: Long, onChange: (Long) -> Unit, modifier: Modifier = Modifier) {
    var dateOpen by remember { mutableStateOf(false) }
    var timeOpen by remember { mutableStateOf(false) }
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(
            onClick = { dateOpen = true },
            shape = RoundedCornerShape(20.dp),
            modifier = Modifier.weight(1.4f)
        ) {
            Icon(Icons.Filled.CalendarMonth, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text(Fmt.date(millis), maxLines = 1)
        }
        OutlinedButton(
            onClick = { timeOpen = true },
            shape = RoundedCornerShape(20.dp),
            modifier = Modifier.weight(1f)
        ) {
            Icon(Icons.Filled.Schedule, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text(Fmt.time(millis), maxLines = 1)
        }
    }
    if (dateOpen) {
        val state = rememberDatePickerState(initialSelectedDateMillis = Fmt.toPickerMillis(millis))
        DatePickerDialog(
            onDismissRequest = { dateOpen = false },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let { onChange(Fmt.withDate(millis, it)) }
                    dateOpen = false
                }) { Text("OK") }
            },
            dismissButton = { TextButton(onClick = { dateOpen = false }) { Text("Cancel") } }
        ) { DatePicker(state = state) }
    }
    if (timeOpen) {
        val state = rememberTimePickerState(
            initialHour = Fmt.hour(millis),
            initialMinute = Fmt.minute(millis),
            is24Hour = false
        )
        AlertDialog(
            onDismissRequest = { timeOpen = false },
            confirmButton = {
                TextButton(onClick = {
                    onChange(Fmt.withTime(millis, state.hour, state.minute))
                    timeOpen = false
                }) { Text("OK") }
            },
            dismissButton = { TextButton(onClick = { timeOpen = false }) { Text("Cancel") } },
            text = { TimePicker(state = state) }
        )
    }
}

@Composable
fun DonutChart(
    values: List<Float>,
    colors: List<Color>,
    modifier: Modifier = Modifier,
    strokeWidth: Dp = 26.dp
) {
    val total = values.sum()
    val track = MaterialTheme.colorScheme.surfaceVariant
    Canvas(modifier) {
        val sw = strokeWidth.toPx()
        val diameter = size.minDimension - sw
        val topLeft = Offset((size.width - diameter) / 2f, (size.height - diameter) / 2f)
        val arcSize = Size(diameter, diameter)
        if (total <= 0f) {
            drawArc(
                color = track,
                startAngle = 0f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = sw)
            )
            return@Canvas
        }
        var start = -90f
        values.forEachIndexed { i, v ->
            val sweep = v / total * 360f
            drawArc(
                color = colors[i],
                startAngle = start,
                sweepAngle = (sweep - 1.5f).coerceAtLeast(0.5f),
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = sw, cap = StrokeCap.Butt)
            )
            start += sweep
        }
    }
}

/** Screen title in the Panchang wordmark face (Kanri style). */
@Composable
fun ScreenTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text.uppercase(),
        style = MaterialTheme.typography.titleLarge.copy(
            fontFamily = Panchang,
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.8.sp,
            fontSize = 18.sp
        ),
        color = MaterialTheme.colorScheme.onSurface,
        modifier = modifier.padding(horizontal = 20.dp, vertical = 16.dp)
    )
}

/** Bordered rounded container used for grouped content (Kanri card look). */
@Composable
fun GroupCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp)
    ) {
        Column(content = content)
    }
}
