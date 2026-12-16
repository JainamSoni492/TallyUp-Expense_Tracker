@file:OptIn(ExperimentalMaterial3Api::class)

package com.example.tallyup.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Category as CategoryIcon
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.HourglassEmpty
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Receipt
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.Savings
import androidx.compose.material.icons.filled.Sell
import androidx.compose.material.icons.filled.ShowChart
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.tallyup.data.Account
import com.example.tallyup.data.Category
import com.example.tallyup.data.Recurring
import com.example.tallyup.data.Txn
import com.example.tallyup.util.Analytics
import com.example.tallyup.util.BudgetMath
import com.example.tallyup.util.GoalMath
import com.example.tallyup.util.LoanMath
import com.example.tallyup.util.NetWorthCalc
import com.example.tallyup.util.DashCard
import com.example.tallyup.util.Fmt
import java.time.LocalDate
import java.time.YearMonth
import java.util.Locale

/** Everything the dashboard cards show, derived once from stored rows (see [Analytics]). */
internal class DashData(
    val today: LocalDate,
    val month: YearMonth,
    val thisMonth: Analytics.MonthSummary,
    val prevMonth: Analytics.MonthSummary,
    val trendLabels: List<String>,
    val trendPrev: List<Double?>?,
    val trendCur: List<Double?>?,
    val trendUpcoming: List<Double?>?,
    val prevMonthLabel: String,
    val week: Analytics.WeekCompare,
    val last30: Analytics.Last30,
    val topCategories: List<Analytics.CategoryTotal>,
    val categoryCount: Int,
    val recurringActive: Int,
    val recurringMonthly: Double,
    val upcoming: List<Analytics.Upcoming>,
    val netWorth: Analytics.NetWorth,
    val heat: Map<LocalDate, Analytics.DayActivity>,
    val places: List<Analytics.PlaceTotal>
)

private fun padTo(list: List<Double?>, len: Int): List<Double?> =
    if (list.size >= len) list.take(len) else list + List(len - list.size) { null }

internal fun buildDashData(
    txns: List<Txn>,
    categories: List<Category>,
    recurring: List<Recurring>,
    balances: Collection<Double>,
    today: LocalDate = LocalDate.now()
): DashData {
    val month = YearMonth.from(today)
    val prev = month.minusMonths(1)
    val len = month.lengthOfMonth()

    fun hasFlow(m: YearMonth): Boolean =
        Analytics.flows(txns, m.atDay(1), m.plusMonths(1).atDay(1)).isNotEmpty()

    val cur = if (hasFlow(month)) Analytics.cumulativeNet(txns, month, today.dayOfMonth) else null
    val prevSeries = if (hasFlow(prev)) padTo(Analytics.cumulativeNet(txns, prev), len) else null
    // The dashed "upcoming" line continues from the last known day; it needs this month's solid line.
    val upSeries = Analytics.upcomingSeries(
        cur ?: List<Double?>(len) { if (it < today.dayOfMonth) 0.0 else null },
        month, recurring, today
    )

    val nowMs = System.currentTimeMillis()
    val horizon = Analytics.startMs(today.plusDays(31))
    val upcoming = Analytics.upcoming(recurring, nowMs, horizon)

    return DashData(
        today = today,
        month = month,
        thisMonth = Analytics.monthSummary(txns, month),
        prevMonth = Analytics.monthSummary(txns, prev),
        trendLabels = (1..len).map { it.toString() },
        trendPrev = prevSeries,
        trendCur = cur,
        trendUpcoming = upSeries,
        prevMonthLabel = prev.month.getDisplayName(java.time.format.TextStyle.SHORT, Locale.ENGLISH),
        week = Analytics.weekCompare(txns, today),
        last30 = Analytics.last30(txns, today),
        topCategories = Analytics.categoryTotals(txns, month.atDay(1), month.plusMonths(1).atDay(1), income = false).take(3),
        categoryCount = categories.size,
        recurringActive = recurring.count { it.active },
        recurringMonthly = Analytics.monthlyRecurringExpense(recurring),
        upcoming = upcoming,
        netWorth = Analytics.netWorth(balances),
        heat = Analytics.activityByDay(txns, month.atDay(1), month.plusMonths(1).atDay(1)),
        places = Analytics.places(txns)
    )
}

/** Where a tapped card goes. Tab routes ("accounts", "list", "overview") switch tabs; the rest push a screen. */
internal object DashRoutes {
    const val ACCOUNTS = "accounts"
    const val REPORTS = "overview"
    const val ANALYTICS = "analytics"
    const val RECURRING = "recurring"
    const val PLACES = "places"
    const val ASSETS = "assets"
    const val BUDGETS = "budgets"
    const val LOANS = "loans"
    const val PENDING = "pending"
    const val GOALS = "goals"
    const val BILLS = "bills"
    const val LABELS = "labels"
    const val PEOPLE = "people"
    const val HABITS = "habits"
    fun soon(feature: String) = "soon/$feature"
}

// ------------------------------------------------------------------ frame

@Composable
private fun CardFrame(
    title: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    val inner: @Composable ColumnScope.() -> Unit = {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Text(
                title,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Icon(
                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(Modifier.height(10.dp))
        content()
    }
    val shape = RoundedCornerShape(28.dp)
    if (LocalGridHosted.current) {
        // The dashboard grid draws the frame (so tiles in a row share one height); only content is drawn here.
        Column(modifier.clip(shape).clickable(onClick = onClick).padding(16.dp), content = inner)
    } else {
        Surface(
            onClick = onClick,
            shape = shape,
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = modifier
        ) {
            Column(Modifier.padding(16.dp), content = inner)
        }
    }
}

@Composable
private fun BigNumber(value: String, color: Color = MaterialTheme.colorScheme.onSurface) {
    Text(value, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.ExtraBold, color = color, maxLines = 1)
}

@Composable
private fun Caption(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier
    )
}

/** "+27.1% vs last month" in red when spending rose, green when it fell; plain text when there is no baseline. */
@Composable
private fun SpendChange(current: Double, previous: Double, suffix: String) {
    val pct = Analytics.percentChange(current, previous)
    if (pct == null) {
        Caption(if (current > 0.0) "No earlier data to compare" else "No spending yet")
        return
    }
    val up = pct >= 0
    Text(
        (if (up) "+" else "-") + String.format(Locale.ENGLISH, "%.1f%%", kotlin.math.abs(pct)) + " " + suffix,
        style = MaterialTheme.typography.labelLarge,
        color = if (up) ExpenseColor else IncomeColor,
        maxLines = 1
    )
}

// ------------------------------------------------------------------ cards

@Composable
internal fun TrendCard(d: DashData, symbol: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    CardFrame("Trend", Icons.Filled.ShowChart, onClick, modifier) {
        val any = d.trendCur != null || d.trendPrev != null || d.trendUpcoming != null
        if (!any) {
            Caption("No income or expenses recorded for this or last month yet. The trend appears after your first transaction.")
            return@CardFrame
        }
        val legend = buildList {
            if (d.trendPrev != null) add(d.prevMonthLabel to MaterialTheme.colorScheme.onSurfaceVariant)
            add("This month" to ChartBlue)
            if (d.trendUpcoming != null) add("Upcoming" to ChartLilac)
        }
        ChartLegend(legend)
        Spacer(Modifier.height(6.dp))
        val series = buildList {
            d.trendPrev?.let { add(LineSeries(d.prevMonthLabel, it, MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f), dashed = true)) }
            d.trendCur?.let { add(LineSeries("This month", it, ChartBlue)) }
            d.trendUpcoming?.let { add(LineSeries("Upcoming", it, ChartLilac, dashed = true)) }
        }
        LineChart(series, d.trendLabels, symbol, labelEvery = 5)
        Caption("Running income minus expenses. Transfers are not counted.")
    }
}

@Composable
internal fun WeeklyCard(d: DashData, symbol: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    CardFrame("Weekly", Icons.Filled.CalendarMonth, onClick, modifier) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Column {
                Caption("This week")
                Text(Fmt.money(symbol, d.week.thisTotal), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, maxLines = 1)
            }
            Column(horizontalAlignment = Alignment.End) {
                Caption("Last week")
                Text(Fmt.money(symbol, d.week.lastTotal), style = MaterialTheme.typography.titleSmall, maxLines = 1)
            }
        }
        Spacer(Modifier.height(10.dp))
        if (d.week.thisTotal == 0.0 && d.week.lastTotal == 0.0) {
            Caption("No spending in the last two weeks.")
        } else {
            MiniWeekBars(d.week.thisWeek, d.week.lastWeek, d.week.todayIndex, ChartBlue, Modifier.fillMaxWidth().height(96.dp))
        }
    }
}

@Composable
internal fun Last30Card(d: DashData, symbol: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    CardFrame("Last 30 days", Icons.Filled.Insights, onClick, modifier) {
        BigNumber(Fmt.compact(symbol, d.last30.total))
        SpendChange(d.last30.total, d.last30.previousTotal, "vs previous 30")
        Spacer(Modifier.height(8.dp))
        if (d.last30.total > 0.0) {
            Sparkline(d.last30.running, ExpenseColor, Modifier.fillMaxWidth().height(72.dp))
        } else {
            Caption("No spending in the last 30 days.")
        }
    }
}

@Composable
internal fun CategoriesCard(d: DashData, categories: List<Category>, symbol: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val byId = categories.associateBy { it.id }
    CardFrame("Categories", Icons.Filled.CategoryIcon, onClick, modifier) {
        BigNumber(d.categoryCount.toString())
        Caption(if (d.categoryCount == 1) "category" else "categories")
        Spacer(Modifier.height(8.dp))
        if (d.topCategories.isEmpty()) {
            Caption("No spending this month.")
        } else {
            d.topCategories.forEach { c ->
                val cat = byId[c.categoryId]
                Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        AppIcons.get(cat?.iconKey ?: "more"),
                        contentDescription = null,
                        tint = Color(cat?.color ?: 0xFF64748BL),
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(cat?.name ?: "Uncategorised", style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    Text(Fmt.compact(symbol, c.amount), style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold, maxLines = 1)
                }
            }
        }
    }
}

/** Card for a feature whose data model is not built yet. Honest: shows no numbers, and says so. */
@Composable
internal fun SoonCard(title: String, icon: ImageVector, feature: String, line: String, onNavigate: (String) -> Unit, modifier: Modifier = Modifier) {
    CardFrame(title, icon, { onNavigate(DashRoutes.soon(feature)) }, modifier) {
        Text("Coming soon", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
        Caption(line)
    }
}

@Composable
internal fun RecurringCard(d: DashData, categories: List<Category>, symbol: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    CardFrame("Recurring & upcoming", Icons.Filled.Repeat, onClick, modifier) {
        if (d.recurringActive == 0) {
            Caption("No active recurring transactions. Tap to add a subscription, EMI or salary.")
            return@CardFrame
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Column {
                BigNumber(d.recurringActive.toString())
                Caption("active")
            }
            Column(horizontalAlignment = Alignment.End) {
                BigNumber(Fmt.compact(symbol, d.recurringMonthly))
                Caption("monthly payments")
            }
        }
        Spacer(Modifier.height(8.dp))
        if (d.upcoming.isEmpty()) {
            Caption("Nothing due in the next 30 days.")
        } else {
            Caption("Next 30 days")
            d.upcoming.take(3).forEach { u ->
                Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(u.title, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Caption(Fmt.shortDay(u.due))
                    }
                    Text(
                        (if (u.isIncome) "+" else "-") + Fmt.money(symbol, u.amount),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = if (u.isIncome) IncomeColor else ExpenseColor,
                        maxLines = 1
                    )
                }
            }
            if (d.upcoming.size > 3) Caption("+${d.upcoming.size - 3} more")
        }
    }
}

@Composable
internal fun AccountsCard(accounts: List<Account>, balances: Map<Long, Double>, symbol: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    CardFrame("Accounts", Icons.Filled.AccountBalance, onClick, modifier) {
        if (accounts.isEmpty()) {
            Caption("No accounts yet. Tap to add one.")
            return@CardFrame
        }
        accounts.take(4).forEach { a ->
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconBadge(AppIcons.get(a.iconKey), Color(a.color), size = 36.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(a.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (a.holder.isNotBlank()) Caption(a.holder)
                }
                val b = balances[a.id] ?: a.initialBalance
                Text(
                    Fmt.money(symbol, b),
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = if (b < 0) ExpenseColor else MaterialTheme.colorScheme.onSurface,
                    maxLines = 1
                )
            }
        }
        if (accounts.size > 4) Caption("+${accounts.size - 4} more accounts")
    }
}

@Composable
internal fun NetWorthCard(d: DashData, symbol: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    CardFrame("Net worth", Icons.Filled.Savings, onClick, modifier) {
        Caption("Net worth")
        BigNumber(Fmt.compact(symbol, d.netWorth.net), if (d.netWorth.net < 0) ExpenseColor else MaterialTheme.colorScheme.onSurface)
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Caption("Assets")
            Text(Fmt.compact(symbol, d.netWorth.assets), style = MaterialTheme.typography.bodySmall, color = IncomeColor, maxLines = 1)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Caption("Liabilities")
            Text(Fmt.compact(symbol, d.netWorth.liabilities), style = MaterialTheme.typography.bodySmall, color = ExpenseColor, maxLines = 1)
        }
    }
}

@Composable
internal fun HeatmapCard(d: DashData, symbol: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    var picked by remember { mutableStateOf<LocalDate?>(null) }
    CardFrame("Calendar heatmap", Icons.Filled.CalendarMonth, onClick, modifier) {
        Text(
            d.month.month.getDisplayName(java.time.format.TextStyle.FULL, Locale.ENGLISH) + " " + d.month.year,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(8.dp))
        HeatmapMonth(d.month, d.heat, picked, d.today, { picked = it })
        Spacer(Modifier.height(8.dp))
        val p = picked
        val a = p?.let { d.heat[it] }
        Caption(
            when {
                p == null -> if (d.heat.isEmpty()) "No transactions this month yet. Darker days have more transactions." else "Tap a day for details. Darker days have more transactions."
                a == null -> Fmt.dayHeader(p) + ": no transactions"
                else -> Fmt.dayHeader(p) + ": " + a.count + (if (a.count == 1) " transaction" else " transactions") +
                    ", spent " + Fmt.money(symbol, a.expense) + ", earned " + Fmt.money(symbol, a.income)
            }
        )
    }
}

@Composable
internal fun PlacesCard(d: DashData, symbol: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    CardFrame("Places", Icons.Filled.Place, onClick, modifier) {
        BigNumber(d.places.size.toString())
        Caption(if (d.places.size == 1) "place" else "places")
        Spacer(Modifier.height(6.dp))
        val top = d.places.firstOrNull()
        if (top == null) {
            Caption("No locations saved. Add one when creating a transaction.")
        } else {
            Text(top.name, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Caption("${top.count} transactions, ${Fmt.compact(symbol, top.expense)} spent")
        }
    }
}

@Composable
internal fun AnalyticsCard(d: DashData, symbol: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    CardFrame("Analytics", Icons.Filled.Insights, onClick, modifier) {
        Caption("This month spending")
        BigNumber(Fmt.compact(symbol, d.thisMonth.expense), ChartBlue)
        SpendChange(d.thisMonth.expense, d.prevMonth.expense, "vs last month")
        Spacer(Modifier.height(6.dp))
        val rate = d.thisMonth.savingsRate
        Caption(
            if (rate == null) "Savings rate needs income this month."
            else "Saved " + String.format(Locale.ENGLISH, "%.0f%%", rate) + " of income"
        )
    }
}

/** Icons used by the Money & Tools list and stub cards. */
internal object ToolIcons {
    val budgets = Icons.Filled.Savings
    val loans = Icons.Filled.Payments
    val pending = Icons.Filled.HourglassEmpty
    val goals = Icons.Filled.Flag
    val people = Icons.Filled.Person
    val labels = Icons.Filled.Sell
    val split = Icons.Filled.Groups
    val bills = Icons.Filled.Receipt
}

// ------------------------------------------------------------------ Money & Tools cards

@Composable
internal fun BudgetsCard(tools: ToolsData, categories: List<Category>, txns: List<Txn>, symbol: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val month = remember { java.time.YearMonth.now() }
    val lines = remember(tools.budgets, categories, txns) {
        BudgetMath.lines(tools.budgets, categories.filter { !it.isIncome }.map { it.id }, txns, month)
    }
    CardFrame("Budgets", ToolIcons.budgets, onClick, modifier) {
        if (lines.isEmpty()) {
            Caption("No budgets this month. Tap to set a monthly limit per category.")
            return@CardFrame
        }
        val t = BudgetMath.totals(lines)
        BigNumber(String.format(Locale.ENGLISH, "%.0f%%", t.percent), if (t.spent > t.limit) ExpenseColor else MaterialTheme.colorScheme.onSurface)
        Caption(Fmt.compact(symbol, t.spent) + " of " + Fmt.compact(symbol, t.limit))
        val over = lines.count { it.level == BudgetMath.Level.OVER }
        val near = lines.count { it.level == BudgetMath.Level.NEAR || it.level == BudgetMath.Level.REACHED }
        if (over > 0) Text("$over over budget", style = MaterialTheme.typography.bodySmall, color = ExpenseColor, fontWeight = FontWeight.SemiBold)
        else if (near > 0) Text("$near close to the limit", style = MaterialTheme.typography.bodySmall, color = Color(0xFFCA8A04), fontWeight = FontWeight.SemiBold)
    }
}

@Composable
internal fun LoansCard(tools: ToolsData, symbol: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val s = remember(tools.loans, tools.payments) { LoanMath.summary(LoanMath.views(tools.loans, tools.payments, LocalDate.now())) }
    CardFrame("Loans", ToolIcons.loans, onClick, modifier) {
        if (tools.loans.isEmpty()) {
            Caption("Track money you lent or borrowed. Tap to add one.")
            return@CardFrame
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Caption("Owed to you")
            Text(Fmt.compact(symbol, s.owedToMe), style = MaterialTheme.typography.bodySmall, color = IncomeColor, fontWeight = FontWeight.SemiBold, maxLines = 1)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Caption("You owe")
            Text(Fmt.compact(symbol, s.iOwe), style = MaterialTheme.typography.bodySmall, color = ExpenseColor, fontWeight = FontWeight.SemiBold, maxLines = 1)
        }
        if (s.overdue.isNotEmpty()) Text("${s.overdue.size} overdue", style = MaterialTheme.typography.bodySmall, color = ExpenseColor, fontWeight = FontWeight.SemiBold)
        else if (s.dueSoon.isNotEmpty()) Caption("${s.dueSoon.size} due this week")
    }
}

@Composable
internal fun PendingCard(pendings: List<com.example.tallyup.data.Pending>, symbol: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val give = remember(pendings) { pendings.filter { it.toGive }.sumOf { it.amount } }
    val get = remember(pendings) { pendings.filter { !it.toGive }.sumOf { it.amount } }
    CardFrame("Pending", ToolIcons.pending, onClick, modifier) {
        if (pendings.isEmpty()) {
            Caption("Money to give or get. Tap to add or settle.")
            return@CardFrame
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Caption("To get")
            Text(Fmt.compact(symbol, get), style = MaterialTheme.typography.bodySmall, color = IncomeColor, fontWeight = FontWeight.SemiBold, maxLines = 1)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Caption("To give")
            Text(Fmt.compact(symbol, give), style = MaterialTheme.typography.bodySmall, color = ExpenseColor, fontWeight = FontWeight.SemiBold, maxLines = 1)
        }
        Caption("${pendings.size} pending")
    }
}

@Composable
internal fun GoalsCard(tools: ToolsData, symbol: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val views = remember(tools.goals, tools.goalEntries) { tools.goals.map { GoalMath.view(it, tools.goalEntries, LocalDate.now()) } }
    CardFrame("Goals", ToolIcons.goals, onClick, modifier) {
        if (views.isEmpty()) {
            Caption("Save towards something. Tap to create a goal.")
            return@CardFrame
        }
        views.take(2).forEach { v ->
            Text(v.goal.name, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            ProgressLine((v.percent / 100.0).toFloat(), Color(v.goal.color))
            Caption(Fmt.compact(symbol, v.saved) + " of " + Fmt.compact(symbol, v.goal.target))
        }
        if (views.size > 2) Caption("+${views.size - 2} more")
    }
}

@Composable
internal fun PeopleCard(tools: ToolsData, symbol: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val n = tools.people.count { !it.isSelf }
    CardFrame("People", ToolIcons.people, onClick, modifier) {
        if (n == 0) Caption("People from loans and split bills appear here.")
        else {
            BigNumber(n.toString())
            Caption(if (n == 1) "person" else "people")
        }
    }
}

@Composable
internal fun LabelsCard(tools: ToolsData, onClick: () -> Unit, modifier: Modifier = Modifier) {
    CardFrame("Labels", ToolIcons.labels, onClick, modifier) {
        if (tools.labels.isEmpty()) Caption("Tag transactions with your own labels. Tap to create one.")
        else {
            BigNumber(tools.labels.size.toString())
            Caption(if (tools.labels.size == 1) "label" else "labels")
        }
    }
}

@Composable
internal fun NetWorthToolsCard(nw: NetWorthCalc.Result, symbol: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    CardFrame("Net worth", Icons.Filled.Savings, onClick, modifier) {
        Caption("Net worth")
        BigNumber(Fmt.compact(symbol, nw.net), if (nw.net < 0) ExpenseColor else MaterialTheme.colorScheme.onSurface)
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Caption("Assets")
            Text(Fmt.compact(symbol, nw.totalAssets), style = MaterialTheme.typography.bodySmall, color = IncomeColor, maxLines = 1)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Caption("Liabilities")
            Text(Fmt.compact(symbol, nw.totalLiabilities), style = MaterialTheme.typography.bodySmall, color = ExpenseColor, maxLines = 1)
        }
    }
}

/** Draws one dashboard card by id. [full] cards get the full width, half cards fill their slot. */
@Composable
internal fun DashboardCardBody(
    card: DashCard,
    d: DashData,
    categories: List<Category>,
    accounts: List<Account>,
    balances: Map<Long, Double>,
    tools: ToolsData,
    txns: List<Txn>,
    symbol: String,
    onNavigate: (String) -> Unit,
    modifier: Modifier,
    pendings: List<com.example.tallyup.data.Pending> = emptyList()
) {
    when (card) {
        DashCard.PENDING -> PendingCard(pendings, symbol, { onNavigate(DashRoutes.PENDING) }, modifier)
        DashCard.TREND -> TrendCard(d, symbol, { onNavigate(DashRoutes.ANALYTICS) }, modifier)
        DashCard.WEEKLY -> WeeklyCard(d, symbol, { onNavigate(DashRoutes.ANALYTICS) }, modifier)
        DashCard.LAST30 -> Last30Card(d, symbol, { onNavigate(DashRoutes.ANALYTICS) }, modifier)
        DashCard.CATEGORIES -> CategoriesCard(d, categories, symbol, { onNavigate(DashRoutes.REPORTS) }, modifier)
        DashCard.BUDGETS -> BudgetsCard(tools, categories, txns, symbol, { onNavigate(DashRoutes.BUDGETS) }, modifier)
        DashCard.RECURRING -> RecurringCard(d, categories, symbol, { onNavigate(DashRoutes.RECURRING) }, modifier)
        DashCard.ACCOUNTS -> AccountsCard(accounts, balances, symbol, { onNavigate(DashRoutes.ACCOUNTS) }, modifier)
        DashCard.NET_WORTH -> {
            val nw = remember(balances, tools.assets, tools.assetValues, tools.loans, tools.payments) {
                NetWorthCalc.compute(balances.values, tools.assets, tools.assetValues, LoanMath.views(tools.loans, tools.payments, LocalDate.now()))
            }
            NetWorthToolsCard(nw, symbol, { onNavigate(DashRoutes.ASSETS) }, modifier)
        }
        DashCard.LOANS -> LoansCard(tools, symbol, { onNavigate(DashRoutes.LOANS) }, modifier)
        DashCard.GOALS -> GoalsCard(tools, symbol, { onNavigate(DashRoutes.GOALS) }, modifier)
        DashCard.HEATMAP -> HeatmapCard(d, symbol, { onNavigate(DashRoutes.ANALYTICS) }, modifier)
        DashCard.PLACES -> PlacesCard(d, symbol, { onNavigate(DashRoutes.PLACES) }, modifier)
        DashCard.PEOPLE -> PeopleCard(tools, symbol, { onNavigate(DashRoutes.PEOPLE) }, modifier)
        DashCard.LABELS -> LabelsCard(tools, { onNavigate(DashRoutes.LABELS) }, modifier)
        DashCard.ANALYTICS -> AnalyticsCard(d, symbol, { onNavigate(DashRoutes.ANALYTICS) }, modifier)
        // SUMMARY and RECENT are drawn by HomeScreen itself (they reuse the existing hero card and transaction rows).
        DashCard.SUMMARY, DashCard.RECENT -> Unit
    }
}
