@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.example.tallyup.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Savings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.tallyup.util.BudgetMath
import com.example.tallyup.util.Fmt
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

private fun levelColor(l: BudgetMath.Level, ok: Color): Color = when (l) {
    BudgetMath.Level.OK -> ok
    BudgetMath.Level.NEAR -> Color(0xFFCA8A04)
    BudgetMath.Level.REACHED -> Color(0xFFEA580C)
    BudgetMath.Level.OVER -> ExpenseColor
}

private fun levelText(l: BudgetMath.Level): String? = when (l) {
    BudgetMath.Level.OK -> null
    BudgetMath.Level.NEAR -> "Close to the limit"
    BudgetMath.Level.REACHED -> "Limit reached"
    BudgetMath.Level.OVER -> "Over budget"
}

@Composable
fun BudgetsScreen(vm: MainViewModel, onBack: () -> Unit) {
    val categories by vm.categories.collectAsStateWithLifecycle()
    val txns by vm.transactions.collectAsStateWithLifecycle()
    val tools by vm.tools.collectAsStateWithLifecycle()
    val symbol by vm.currency.collectAsStateWithLifecycle()
    var month by remember { mutableStateOf(YearMonth.now()) }
    var editing by remember { mutableStateOf<Long?>(null) }   // category id being edited / added
    var adding by remember { mutableStateOf(false) }

    val expenseCats = remember(categories) { categories.filter { !it.isIncome } }
    val catById = remember(categories) { categories.associateBy { it.id } }
    val lines = remember(tools.budgets, expenseCats, txns, month) {
        BudgetMath.lines(tools.budgets, expenseCats.map { it.id }, txns, month)
    }
    val totals = remember(lines) { BudgetMath.totals(lines) }
    val unbudgeted = remember(lines, expenseCats) { expenseCats.filter { c -> lines.none { it.categoryId == c.id } } }

    ToolScaffold("Budgets", onBack, onAdd = if (unbudgeted.isNotEmpty()) ({ adding = true }) else null, addLabel = "Add budget") {
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { month = month.minusMonths(1) }) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Previous month") }
            Text(
                month.format(DateTimeFormatter.ofPattern("MMMM yyyy", Locale.ENGLISH)),
                style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f),
                textAlign = androidx.compose.ui.text.style.TextAlign.Center
            )
            IconButton(onClick = { month = month.plusMonths(1) }) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Next month") }
        }
        LazyColumn(
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (lines.isEmpty()) {
                item {
                    EmptyState(
                        Icons.Filled.Savings,
                        "No budgets for this month.\nTap + to set a monthly limit for a category. A limit carries forward to later months until you change it."
                    )
                }
            } else {
                item {
                    ToolCard {
                        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("ALL BUDGETED CATEGORIES", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(
                                Fmt.money(symbol, totals.spent) + " of " + Fmt.money(symbol, totals.limit),
                                style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold
                            )
                            ProgressLine((totals.percent / 100.0).toFloat(), if (totals.spent > totals.limit) ExpenseColor else IncomeColor)
                            Muted(
                                if (totals.remaining >= 0) Fmt.money(symbol, totals.remaining) + " left · " + String.format(Locale.ENGLISH, "%.0f%% used", totals.percent)
                                else Fmt.money(symbol, -totals.remaining) + " over · " + String.format(Locale.ENGLISH, "%.0f%% used", totals.percent)
                            )
                        }
                    }
                }
                items(lines, key = { it.categoryId }) { line ->
                    val cat = catById[line.categoryId]
                    val ok = Color(cat?.color ?: 0xFF16A34AL)
                    val col = levelColor(line.level, ok)
                    ToolCard(onClick = { editing = line.categoryId }) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconBadge(AppIcons.get(cat?.iconKey ?: "more"), Color(cat?.color ?: 0xFF64748BL))
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(cat?.name ?: "Category", style = MaterialTheme.typography.titleMedium)
                                    levelText(line.level)?.let { Text(it, style = MaterialTheme.typography.labelMedium, color = col, fontWeight = FontWeight.SemiBold) }
                                }
                                Text(String.format(Locale.ENGLISH, "%.0f%%", line.percent), fontWeight = FontWeight.Bold, color = col)
                            }
                            ProgressLine((line.percent / 100.0).toFloat(), col)
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Muted("Spent " + Fmt.money(symbol, line.spent))
                                Muted(
                                    if (line.remaining >= 0) Fmt.money(symbol, line.remaining) + " left of " + Fmt.money(symbol, line.limit)
                                    else Fmt.money(symbol, -line.remaining) + " over " + Fmt.money(symbol, line.limit)
                                )
                            }
                        }
                    }
                }
                item { Muted("Transfers, loans, repayments and goal savings are not counted as spending. Changing a limit applies from the month you change it in; earlier months keep theirs.", Modifier.padding(8.dp)) }
            }
        }
    }

    if (adding) {
        BudgetDialog(
            title = "Add budget", categoryChoices = unbudgeted.map { it.id to it.name }, fixedCategory = null,
            initial = "", month = month, canRemove = false, symbol = symbol,
            onDismiss = { adding = false },
            onSave = { cat, amt -> vm.setBudget(cat, month, amt) { ok -> if (ok) adding = false } },
            onRemove = {}
        )
    }
    editing?.let { id ->
        val line = lines.firstOrNull { it.categoryId == id }
        BudgetDialog(
            title = "Edit " + (catById[id]?.name ?: "budget"), categoryChoices = emptyList(), fixedCategory = id,
            initial = line?.let { Fmt.plain(it.limit) }.orEmpty(), month = month, canRemove = true, symbol = symbol,
            onDismiss = { editing = null },
            onSave = { cat, amt -> vm.setBudget(cat, month, amt) { ok -> if (ok) editing = null } },
            onRemove = { vm.setBudget(id, month, 0.0) { ok -> if (ok) editing = null } }
        )
    }
}

@Composable
private fun BudgetDialog(
    title: String,
    categoryChoices: List<Pair<Long, String>>,
    fixedCategory: Long?,
    initial: String,
    month: YearMonth,
    canRemove: Boolean,
    symbol: String,
    onDismiss: () -> Unit,
    onSave: (Long, Double) -> Unit,
    onRemove: () -> Unit
) {
    var cat by remember { mutableStateOf(fixedCategory ?: categoryChoices.firstOrNull()?.first ?: -1L) }
    var text by remember { mutableStateOf(initial) }
    val amount = parseAmount(text)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (fixedCategory == null) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        categoryChoices.forEach { (id, name) -> FilterChip(selected = cat == id, onClick = { cat = id }, label = { Text(name) }) }
                    }
                }
                AmountField(text, { text = it }, "Monthly limit ($symbol)")
                Muted("From " + month.format(DateTimeFormatter.ofPattern("MMMM yyyy", Locale.ENGLISH)) + " onwards. Earlier months keep their own limit.")
                if (canRemove) TextButton(onClick = onRemove) { Text("Remove budget from this month on") }
            }
        },
        confirmButton = { TextButton(enabled = cat > 0 && amount != null && amount > 0.0, onClick = { onSave(cat, amount!!) }) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
