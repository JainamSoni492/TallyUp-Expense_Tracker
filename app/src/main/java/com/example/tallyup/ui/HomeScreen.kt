@file:OptIn(ExperimentalMaterial3Api::class)

package com.example.tallyup.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Receipt
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.tallyup.data.Account
import com.example.tallyup.data.Category
import com.example.tallyup.data.Txn
import com.example.tallyup.util.Analytics
import com.example.tallyup.util.DashCard
import com.example.tallyup.util.DashEntry
import com.example.tallyup.util.DashboardLayout
import com.example.tallyup.util.Fmt
import com.example.tallyup.util.Money
import java.time.LocalTime

@Composable
fun HomeScreen(
    vm: MainViewModel,
    onOpenTxn: (Long) -> Unit,
    onSeeAll: () -> Unit,
    onSettings: () -> Unit,
    /** Opens a dashboard destination by route (tab routes switch tabs, others push a screen). */
    onNavigate: (String) -> Unit = {}
) {
    val accounts by vm.accounts.collectAsStateWithLifecycle()
    val categories by vm.categories.collectAsStateWithLifecycle()
    val txns by vm.transactions.collectAsStateWithLifecycle()
    val recurring by vm.recurring.collectAsStateWithLifecycle()
    val balances by vm.balances.collectAsStateWithLifecycle()
    val symbol by vm.currency.collectAsStateWithLifecycle()
    val layoutRaw by vm.dashboardLayout.collectAsStateWithLifecycle()
    val tools by vm.tools.collectAsStateWithLifecycle()
    val pendings by vm.pendings.collectAsStateWithLifecycle()

    val catMap = remember(categories) { categories.associateBy { it.id } }
    val accMap = remember(accounts) { accounts.associateBy { it.id } }
    val data = remember(txns, categories, recurring, balances) {
        buildDashData(txns, categories, recurring, balances.values)
    }
    val total = remember(balances) { Money.sum(balances.values) }
    val parsed = remember(layoutRaw) { DashboardLayout.parse(layoutRaw) }
    // While a card is being dragged or resized the new layout lives here; it is saved when the gesture ends.
    var live by remember { mutableStateOf<List<DashEntry>?>(null) }
    LaunchedEffect(layoutRaw) { live = null }
    val layout = live ?: parsed
    var selected by remember { mutableStateOf<DashCard?>(null) }
    var customizing by remember { mutableStateOf(false) }
    val greeting = remember {
        when (LocalTime.now().hour) {
            in 5..11 -> "Good morning"
            in 12..16 -> "Good afternoon"
            else -> "Good evening"
        }
    }
    val guard = remember { DashClickGuard() }
    guard.editing = selected != null
    val nav: (String) -> Unit = { r -> if (guard.ok()) onNavigate(r) }
    val openTxn: (Long) -> Unit = { id -> if (guard.ok()) onOpenTxn(id) }
    val seeAll: () -> Unit = { if (guard.ok()) onSeeAll() }

    if (customizing) {
        CustomizeDialog(
            entries = layout,
            onChange = { vm.setDashboardLayout(DashboardLayout.serialize(it)) },
            onReset = { vm.setDashboardLayout("") },
            onDismiss = { customizing = false }
        )
    }

    val scroll = rememberScrollState()
    var headerH by remember { mutableIntStateOf(0) }
    var viewportH by remember { mutableIntStateOf(0) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .onSizeChanged { viewportH = it.height }
            .verticalScroll(scroll)
    ) {
        Column(
            Modifier
                .onSizeChanged { headerH = it.height }
                .padding(start = 20.dp, end = 12.dp, top = 8.dp, bottom = 16.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "TALLYUP",
                    style = MaterialTheme.typography.titleLarge.copy(
                        fontFamily = Panchang,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.8.sp,
                        fontSize = 16.sp
                    ),
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )
                if (selected != null) {
                    TextButton(onClick = { selected = null }) { Text("Done") }
                }
                IconButton(onClick = { onNavigate("tools") }) {
                    Icon(Icons.Filled.GridView, contentDescription = "Money and tools")
                }
                IconButton(onClick = { customizing = true }) {
                    Icon(Icons.Filled.Tune, contentDescription = "Show or hide cards")
                }
                IconButton(onClick = onSettings) {
                    Icon(Icons.Filled.Settings, contentDescription = "Settings")
                }
            }
            Spacer(Modifier.height(12.dp))
            Text(
                greeting,
                style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.ExtraBold),
                color = MaterialTheme.colorScheme.onSurface
            )
            if (selected != null) {
                Text(
                    "Drag a card to move it. Use the corner handle to resize: sideways for width, up or down for size.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
        }
        if (layout.none { it.visible }) {
            EmptyState(Icons.Filled.Tune, "All dashboard cards are hidden.\nTap the tune icon above to bring some back.")
        } else {
            DashboardGrid(
                entries = layout,
                selected = selected,
                onSelect = { selected = it },
                onChange = { live = it },
                onCommit = { vm.setDashboardLayout(DashboardLayout.serialize(it)) },
                scrollState = scroll,
                gridTopPx = headerH,
                viewportPx = viewportH,
                guard = guard
            ) { card, mod ->
                when (card) {
                    DashCard.SUMMARY -> HeroCard(
                        total = total,
                        thisMonth = data.thisMonth,
                        prevMonth = data.prevMonth,
                        monthLabel = data.month.month.getDisplayName(java.time.format.TextStyle.FULL, java.util.Locale.ENGLISH) + " " + data.month.year,
                        symbol = symbol,
                        onClick = { nav(DashRoutes.REPORTS) },
                        modifier = mod
                    )
                    DashCard.RECENT -> RecentBlock(
                        txns = txns,
                        catMap = catMap,
                        accMap = accMap,
                        symbol = symbol,
                        onSeeAll = seeAll,
                        onOpenTxn = openTxn
                    )
                    else -> DashboardCardBody(card, data, categories, accounts, balances, tools, txns, symbol, nav, mod, pendings)
                }
            }
        }
    }
}

@Composable
private fun RecentBlock(
    txns: List<Txn>,
    catMap: Map<Long, Category>,
    accMap: Map<Long, Account>,
    symbol: String,
    onSeeAll: () -> Unit,
    onOpenTxn: (Long) -> Unit
) {
    Column {
        SectionHeader("Recent transactions", actionLabel = "See all", onAction = onSeeAll)
        if (txns.isEmpty()) {
            EmptyState(Icons.Filled.Receipt, "No transactions yet.\nTap + to add your first one.")
        } else {
            txns.take(6).forEach { t ->
                TxnRow(
                    txn = t,
                    category = catMap[t.categoryId],
                    account = accMap[t.accountId],
                    symbol = symbol,
                    toAccount = t.transferAccountId?.let { accMap[it] }
                ) { onOpenTxn(t.id) }
            }
        }
    }
}

/** Reorder (arrows) and show/hide (checkbox) the dashboard cards. Changes save immediately. */
@Composable
private fun CustomizeDialog(
    entries: List<DashEntry>,
    onChange: (List<DashEntry>) -> Unit,
    onReset: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Customize dashboard") },
        text = {
            Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                entries.forEachIndexed { i, e ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = e.visible, onCheckedChange = { onChange(DashboardLayout.toggle(entries, i)) })
                        Text(e.card.title, modifier = Modifier.weight(1f), maxLines = 1)
                        IconButton(onClick = { onChange(DashboardLayout.move(entries, i, -1)) }, enabled = i > 0) {
                            Icon(Icons.Filled.ArrowUpward, contentDescription = "Move up")
                        }
                        IconButton(onClick = { onChange(DashboardLayout.move(entries, i, 1)) }, enabled = i < entries.lastIndex) {
                            Icon(Icons.Filled.ArrowDownward, contentDescription = "Move down")
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Done") } },
        dismissButton = { TextButton(onClick = onReset) { Text("Reset") } }
    )
}

/** Prominent balance card: total up top, this month's income, expense and savings with change vs last month. */
@Composable
private fun HeroCard(
    total: Double,
    thisMonth: Analytics.MonthSummary,
    prevMonth: Analytics.MonthSummary,
    monthLabel: String,
    symbol: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val onHero = MaterialTheme.colorScheme.onSurface
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(32.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
        contentColor = onHero,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(24.dp)) {
            Text(
                "TOTAL BALANCE",
                style = MaterialTheme.typography.labelMedium.copy(
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.5.sp
                ),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(4.dp))
            Text(
                Fmt.money(symbol, total),
                style = MaterialTheme.typography.displaySmall,
                fontWeight = FontWeight.ExtraBold,
                maxLines = 1
            )
            Spacer(Modifier.height(24.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                HeroFigure("Income", thisMonth.income, prevMonth.income, true, symbol, Modifier.weight(1f))
                HeroFigure("Expense", thisMonth.expense, prevMonth.expense, false, symbol, Modifier.weight(1f))
            }
            Spacer(Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                HeroFigure("Savings", thisMonth.savings, prevMonth.savings, true, symbol, Modifier.weight(1f))
                Column(Modifier.weight(1f)) {
                    Text(
                        "SAVINGS RATE",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(2.dp))
                    val rate = thisMonth.savingsRate
                    Text(
                        if (rate == null) "\u2014" else String.format(java.util.Locale.ENGLISH, "%.0f%%", rate),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                    if (rate == null) {
                        Text(
                            "No income yet",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            Text(
                monthLabel,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun HeroFigure(
    label: String,
    value: Double,
    previous: Double,
    higherIsGood: Boolean,
    symbol: String,
    modifier: Modifier
) {
    Column(modifier) {
        Text(
            label.uppercase(),
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp),
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(2.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                Fmt.money(symbol, value),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                modifier = Modifier.weight(1f, fill = false)
            )
            Spacer(Modifier.width(6.dp))
            ChangeChip(value, previous, higherIsGood)
        }
        if (previous > 0.0) {
            Text(
                "Last month ${Fmt.money(symbol, previous)}",
                style = MaterialTheme.typography.bodySmall,
                color = LocalContentColorAlpha(),
                maxLines = 1
            )
        }
    }
}

@Composable
private fun LocalContentColorAlpha(): Color =
    MaterialTheme.colorScheme.onSurfaceVariant
