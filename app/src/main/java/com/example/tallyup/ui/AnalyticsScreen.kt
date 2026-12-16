@file:OptIn(ExperimentalMaterial3Api::class)

package com.example.tallyup.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DateRangePicker
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDateRangePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.tallyup.util.Analytics
import com.example.tallyup.util.Fmt
import com.example.tallyup.util.Ledger
import com.example.tallyup.util.Money
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

private enum class RangePreset(val label: String) {
    D7("7 days"), D30("30 days"), D90("90 days"), M12("12 months"), YEAR("This year"), CUSTOM("Custom")
}

/** [from] inclusive, [toExclusive] exclusive. */
private data class Span(val from: LocalDate, val toExclusive: LocalDate) {
    val days: Long get() = ChronoUnit.DAYS.between(from, toExclusive)
    val label: String
        get() {
            val f = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH)
            return from.format(f) + " \u2013 " + toExclusive.minusDays(1).format(f)
        }
}

private fun spanFor(p: RangePreset, today: LocalDate, custom: Span?): Span {
    val end = today.plusDays(1)
    return when (p) {
        RangePreset.D7 -> Span(today.minusDays(6), end)
        RangePreset.D30 -> Span(today.minusDays(29), end)
        RangePreset.D90 -> Span(today.minusDays(89), end)
        RangePreset.M12 -> Span(today.minusMonths(11).withDayOfMonth(1), end)
        RangePreset.YEAR -> Span(today.withDayOfYear(1), end)
        RangePreset.CUSTOM -> custom ?: Span(today.minusDays(29), end)
    }
}

/** Back arrow plus title, used by the pushed tool screens. */
@Composable
fun SubScreenHeader(title: String, onBack: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        IconButton(onClick = onBack, modifier = Modifier.padding(start = 8.dp)) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
        }
        ScreenTitle(title, Modifier.padding(start = 0.dp))
    }
}

@Composable
private fun ChartCard(title: String, subtitle: String? = null, content: @Composable () -> Unit) {
    GroupCard(Modifier.padding(vertical = 6.dp)) {
        Column(Modifier.padding(16.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            if (subtitle != null) {
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.height(10.dp))
            content()
        }
    }
}

@Composable
private fun EmptyNote(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp)
    )
}

@Composable
fun AnalyticsScreen(vm: MainViewModel, onBack: () -> Unit, onOpenRecurring: () -> Unit) {
    val txns by vm.transactions.collectAsStateWithLifecycle()
    val moves by vm.moves.collectAsStateWithLifecycle()
    val accounts by vm.accounts.collectAsStateWithLifecycle()
    val categories by vm.categories.collectAsStateWithLifecycle()
    val recurring by vm.recurring.collectAsStateWithLifecycle()
    val symbol by vm.currency.collectAsStateWithLifecycle()

    val today = remember { LocalDate.now() }
    var preset by remember { mutableStateOf(RangePreset.D30) }
    var custom by remember { mutableStateOf<Span?>(null) }
    var pickRange by remember { mutableStateOf(false) }
    var gran by remember { mutableStateOf<Analytics.Granularity?>(null) }
    var incomeMode by remember { mutableStateOf(false) }
    var selectedCat by remember { mutableStateOf(-1) }
    var accountPick by remember { mutableStateOf(0L) }
    var heatMonth by remember { mutableStateOf(YearMonth.from(today)) }
    var heatDay by remember { mutableStateOf<LocalDate?>(null) }

    val span = spanFor(preset, today, custom)
    val prevSpan = Span(span.from.minusDays(span.days), span.from)
    val catMap = remember(categories) { categories.associateBy { it.id } }

    val inRange = remember(txns, span) { Analytics.flows(txns, span.from, span.toExclusive) }
    val prevRange = remember(txns, prevSpan) { Analytics.flows(txns, prevSpan.from, prevSpan.toExclusive) }
    val income = Ledger.income(inRange)
    val expense = Ledger.expense(inRange)
    val prevIncome = Ledger.income(prevRange)
    val prevExpense = Ledger.expense(prevRange)

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 32.dp)) {
        item { SubScreenHeader("Analytics", onBack) }

        // ---- range filter
        item {
            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(RangePreset.entries.toList()) { p ->
                    FilterChip(
                        selected = preset == p,
                        onClick = {
                            if (p == RangePreset.CUSTOM) pickRange = true else {
                                preset = p
                                selectedCat = -1
                            }
                        },
                        label = { Text(p.label) }
                    )
                }
            }
            Text(
                span.label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)
            )
        }

        // ---- totals for the range
        item {
            ChartCard("Summary", "Compared with the ${span.days} days before") {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    SummaryFigure("Income", income, prevIncome, true, symbol)
                    SummaryFigure("Expense", expense, prevExpense, false, symbol)
                    Column(horizontalAlignment = Alignment.End) {
                        Text("Net", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(Fmt.compact(symbol, Money.round(income - expense)), fontWeight = FontWeight.Bold, maxLines = 1)
                    }
                }
                Text(
                    "Transfers between your accounts are not counted.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 8.dp)
                )
            }
        }

        // ---- income vs expenses
        item {
            val chosen = gran ?: Analytics.autoGranularity(span.days)
            var g = chosen
            var buckets = Analytics.incomeVsExpense(txns, span.from, span.toExclusive, g)
            while (buckets.size > 60 && g != Analytics.Granularity.YEAR) {
                g = Analytics.Granularity.entries[g.ordinal + 1]
                buckets = Analytics.incomeVsExpense(txns, span.from, span.toExclusive, g)
            }
            ChartCard("Income vs expenses") {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    item {
                        FilterChip(selected = gran == null, onClick = { gran = null }, label = { Text("Auto") })
                    }
                    items(Analytics.Granularity.entries.toList()) { x ->
                        FilterChip(selected = gran == x, onClick = { gran = x }, label = { Text(x.label) })
                    }
                }
                if (g != chosen) {
                    Text(
                        "Showing ${g.label.lowercase()} totals because ${chosen.label.lowercase()} bars would be too crowded.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 6.dp)
                    )
                }
                Spacer(Modifier.height(8.dp))
                if (inRange.isEmpty()) {
                    EmptyNote("No income or expenses in this range.")
                } else {
                    ChartLegend(listOf("Income" to IncomeColor, "Expense" to ExpenseColor))
                    Spacer(Modifier.height(6.dp))
                    GroupedBarChart(
                        groups = buckets.map { BarGroup(it.label, listOf(it.income, it.expense)) },
                        colors = listOf(IncomeColor, ExpenseColor),
                        seriesNames = listOf("Income", "Expense"),
                        symbol = symbol,
                        labelEvery = kotlin.math.max(1, buckets.size / 6)
                    )
                }
            }
        }

        // ---- spending trend
        item {
            ChartCard("Spending trend", "Running total of expenses; dashed = the period before") {
                if (expense == 0.0 && prevExpense == 0.0) {
                    EmptyNote("No spending in this or the previous period.")
                } else {
                    val cur = Analytics.runningExpense(txns, span.from, span.toExclusive)
                    val prev = Analytics.runningExpense(txns, prevSpan.from, prevSpan.toExclusive)
                    val labels = (0 until cur.size).map { span.from.plusDays(it.toLong()).format(DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH)) }
                    val series = buildList {
                        if (prevExpense > 0.0) add(LineSeries("Previous", prev.map<Double, Double?> { it }, MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f), dashed = true))
                        add(LineSeries("This period", cur.map<Double, Double?> { it }, ChartBlue))
                    }
                    ChartLegend(series.map { it.name to it.color })
                    Spacer(Modifier.height(6.dp))
                    LineChart(series, labels, symbol, labelEvery = kotlin.math.max(1, labels.size / 5))
                }
            }
        }

        // ---- category distribution
        item {
            val totals = Analytics.categoryTotals(txns, span.from, span.toExclusive, incomeMode)
            val sum = Money.sum(totals.map { it.amount })
            val colors = totals.map { Color(catMap[it.categoryId]?.color ?: 0xFF64748BL) }
            val sel = selectedCat.takeIf { it in totals.indices }
            ChartCard("Category distribution") {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = !incomeMode, onClick = { incomeMode = false; selectedCat = -1 }, label = { Text("Expense") })
                    FilterChip(selected = incomeMode, onClick = { incomeMode = true; selectedCat = -1 }, label = { Text("Income") })
                }
                Spacer(Modifier.height(8.dp))
                if (totals.isEmpty()) {
                    EmptyNote("No ${if (incomeMode) "income" else "spending"} in this range.")
                } else {
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        DonutChart(
                            values = totals.map { it.amount.toFloat() },
                            colors = colors,
                            modifier = Modifier.size(200.dp)
                        )
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                if (sel != null) (catMap[totals[sel].categoryId]?.name ?: "Uncategorised") else if (incomeMode) "Total income" else "Total spent",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                Fmt.money(symbol, if (sel != null) totals[sel].amount else sum),
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1
                            )
                            if (sel != null && sum > 0) {
                                Text(
                                    String.format(Locale.ENGLISH, "%.1f%%", totals[sel].amount / sum * 100),
                                    style = MaterialTheme.typography.labelMedium
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Text("Tap a category to highlight it", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    totals.forEachIndexed { i, t ->
                        val cat = catMap[t.categoryId]
                        Row(
                            Modifier.fillMaxWidth().clickable { selectedCat = if (selectedCat == i) -1 else i }.padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconBadge(AppIcons.get(cat?.iconKey ?: "more"), colors[i], size = 34.dp)
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(cat?.name ?: "Uncategorised", fontWeight = if (sel == i) FontWeight.Bold else FontWeight.Normal, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    String.format(Locale.ENGLISH, "%.1f%%", if (sum > 0) t.amount / sum * 100 else 0.0),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Text(Fmt.money(symbol, t.amount), fontWeight = FontWeight.SemiBold, maxLines = 1)
                        }
                    }
                }
            }
        }

        // ---- weekly vs previous week
        item {
            val w = remember(txns) { Analytics.weekCompare(txns, today) }
            ChartCard("Weekly spending", "This week vs last week (Monday to Sunday)") {
                if (w.thisTotal == 0.0 && w.lastTotal == 0.0) {
                    EmptyNote("No spending this week or last week.")
                } else {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Column {
                            Text("This week", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(Fmt.money(symbol, w.thisTotal), fontWeight = FontWeight.Bold)
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text("Last week", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(Fmt.money(symbol, w.lastTotal))
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    ChartLegend(listOf("Last week" to ChartLilac, "This week" to ChartBlue))
                    Spacer(Modifier.height(6.dp))
                    val days = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")
                    GroupedBarChart(
                        groups = days.mapIndexed { i, d ->
                            // Days that have not happened yet show no bar for this week.
                            BarGroup(d, listOf(w.lastWeek[i], if (i <= w.todayIndex) w.thisWeek[i] else 0.0))
                        },
                        colors = listOf(ChartLilac, ChartBlue),
                        seriesNames = listOf("Last week", "This week"),
                        symbol = symbol
                    )
                }
            }
        }

        // ---- last 30 days vs previous 30
        item {
            val l = remember(txns) { Analytics.last30(txns, today) }
            ChartCard("Last 30 days", "Running spend vs the 30 days before") {
                if (l.total == 0.0 && l.previousTotal == 0.0) {
                    EmptyNote("No spending in the last 60 days.")
                } else {
                    val pct = l.change
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(Fmt.money(symbol, l.total), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.width(10.dp))
                        if (pct != null) {
                            Text(
                                (if (pct >= 0) "+" else "-") + String.format(Locale.ENGLISH, "%.1f%%", kotlin.math.abs(pct)),
                                color = if (pct >= 0) ExpenseColor else IncomeColor,
                                style = MaterialTheme.typography.labelLarge
                            )
                        }
                    }
                    Text(
                        "Previous 30 days: " + Fmt.money(symbol, l.previousTotal),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(6.dp))
                    ChartLegend(listOf("Previous 30" to ChartLilac, "Last 30" to ChartBlue))
                    Spacer(Modifier.height(6.dp))
                    val labels = (0 until 30).map { today.minusDays(29L - it).format(DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH)) }
                    LineChart(
                        series = listOf(
                            LineSeries("Previous 30", l.previousRunning.map<Double, Double?> { it }, ChartLilac, dashed = true),
                            LineSeries("Last 30", l.running.map<Double, Double?> { it }, ChartBlue)
                        ),
                        xLabels = labels,
                        symbol = symbol,
                        labelEvery = 6
                    )
                }
            }
        }

        // ---- budget vs actual
        item {
            ChartCard("Budget vs actual") {
                EmptyNote("Budgets are not set up yet, so there is nothing to compare spending against. This chart will appear once budgets are added in a later phase.")
            }
        }

        // ---- account balance history
        item {
            ChartCard("Account balance history", "Starting balance plus every stored transaction, day by day") {
                if (accounts.isEmpty()) {
                    EmptyNote("No accounts yet.")
                } else {
                    val acc = accounts.firstOrNull { it.id == accountPick } ?: accounts.first()
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(accounts, key = { it.id }) { a ->
                            FilterChip(selected = a.id == acc.id, onClick = { accountPick = a.id }, label = { Text(a.name) })
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    val hist = remember(acc, txns, moves, span) { Analytics.balanceHistory(acc, txns, span.from, span.toExclusive, moves) }
                    if (hist.isEmpty()) {
                        EmptyNote("Nothing to show for this range.")
                    } else {
                        val labels = hist.map { it.day.format(DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH)) }
                        LineChart(
                            series = listOf(LineSeries(acc.name, hist.map<Analytics.BalancePoint, Double?> { it.balance }, Color(acc.color))),
                            xLabels = labels,
                            symbol = symbol,
                            labelEvery = kotlin.math.max(1, labels.size / 5)
                        )
                    }
                }
            }
        }

        // ---- calendar heatmap
        item {
            val activity = remember(txns, heatMonth) {
                Analytics.activityByDay(txns, heatMonth.atDay(1), heatMonth.plusMonths(1).atDay(1))
            }
            ChartCard("Calendar heatmap", "Darker days have more income/expense transactions") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { heatMonth = heatMonth.minusMonths(1); heatDay = null }) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "Previous month")
                    }
                    Text(
                        heatMonth.month.getDisplayName(java.time.format.TextStyle.FULL, Locale.ENGLISH) + " " + heatMonth.year,
                        modifier = Modifier.weight(1f),
                        textAlign = TextAlign.Center,
                        style = MaterialTheme.typography.titleSmall
                    )
                    IconButton(
                        onClick = { heatMonth = heatMonth.plusMonths(1); heatDay = null },
                        enabled = heatMonth.isBefore(YearMonth.from(today))
                    ) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "Next month")
                    }
                }
                HeatmapMonth(heatMonth, activity, heatDay, today, { heatDay = it })
                Spacer(Modifier.height(8.dp))
                val d = heatDay
                val a = d?.let { activity[it] }
                Text(
                    when {
                        d == null -> if (activity.isEmpty()) "No transactions this month." else "Tap a day for details."
                        a == null -> Fmt.dayHeader(d) + ": no transactions"
                        else -> Fmt.dayHeader(d) + ": " + a.count + (if (a.count == 1) " transaction" else " transactions") +
                            ", spent " + Fmt.money(symbol, a.expense) + ", earned " + Fmt.money(symbol, a.income)
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // ---- upcoming recurring payments
        item {
            val up = remember(recurring) {
                Analytics.upcoming(recurring, System.currentTimeMillis(), Analytics.startMs(today.plusDays(61)))
            }
            ChartCard("Upcoming recurring payments", "Next 60 days") {
                if (up.isEmpty()) {
                    EmptyNote(if (recurring.none { it.active }) "No active recurring transactions." else "Nothing due in the next 60 days.")
                } else {
                    up.take(12).forEach { u ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                            val cat = catMap[u.categoryId]
                            IconBadge(AppIcons.get(cat?.iconKey ?: "more"), Color(cat?.color ?: 0xFF64748BL), size = 34.dp)
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(u.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(Fmt.date(u.due), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Text(
                                (if (u.isIncome) "+" else "-") + Fmt.money(symbol, u.amount),
                                color = if (u.isIncome) IncomeColor else ExpenseColor,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1
                            )
                        }
                    }
                    if (up.size > 12) {
                        Text("+${up.size - 12} more", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                TextButton(onClick = onOpenRecurring) { Text("Manage recurring") }
            }
        }
    }

    if (pickRange) {
        val state = rememberDateRangePickerState()
        DatePickerDialog(
            onDismissRequest = { pickRange = false },
            confirmButton = {
                TextButton(
                    enabled = state.selectedStartDateMillis != null,
                    onClick = {
                        val s = state.selectedStartDateMillis
                        if (s != null) {
                            val r = Fmt.rangeFromPicker(s, state.selectedEndDateMillis ?: s)
                            custom = Span(Analytics.day(r.start), Analytics.day(r.end))
                            preset = RangePreset.CUSTOM
                            selectedCat = -1
                        }
                        pickRange = false
                    }
                ) { Text("Apply") }
            },
            dismissButton = { TextButton(onClick = { pickRange = false }) { Text("Cancel") } }
        ) {
            DateRangePicker(state = state, modifier = Modifier.height(500.dp))
        }
    }
}

@Composable
private fun SummaryFigure(label: String, value: Double, previous: Double, higherIsGood: Boolean, symbol: String) {
    Column {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(Fmt.compact(symbol, value), fontWeight = FontWeight.Bold, maxLines = 1)
        ChangeChip(value, previous, higherIsGood)
    }
}
