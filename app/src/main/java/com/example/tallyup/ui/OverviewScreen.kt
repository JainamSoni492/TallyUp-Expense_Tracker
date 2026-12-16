@file:OptIn(ExperimentalMaterial3Api::class)

package com.example.tallyup.ui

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
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.PieChart
import androidx.compose.material3.Icon
import androidx.compose.material3.TextButton
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.tallyup.data.Category
import com.example.tallyup.util.Fmt

private data class Slice(val category: Category?, val amount: Double)

@Composable
fun OverviewScreen(vm: MainViewModel, onOpenAnalytics: () -> Unit = {}) {
    val period by vm.period.collectAsStateWithLifecycle()
    val offset by vm.offset.collectAsStateWithLifecycle()
    val range by vm.range.collectAsStateWithLifecycle()
    val inRange by vm.inRange.collectAsStateWithLifecycle()
    val categories by vm.categories.collectAsStateWithLifecycle()
    val incomeMode by vm.overviewIncome.collectAsStateWithLifecycle()
    val symbol by vm.currency.collectAsStateWithLifecycle()

    val catMap = remember(categories) { categories.associateBy { it.id } }
    val totalIncome = inRange.filter { it.isIncome }.sumOf { it.amount }
    val totalExpense = inRange.filter { !it.isIncome }.sumOf { it.amount }

    val slices = remember(inRange, incomeMode, catMap) {
        inRange.filter { it.isIncome == incomeMode }
            .groupBy { it.categoryId }
            .map { (id, list) -> Slice(catMap[id], list.sumOf { it.amount }) }
            .sortedByDescending { it.amount }
    }
    val sliceTotal = slices.sumOf { it.amount }
    val colors = slices.map { Color(it.category?.color ?: 0xFF64748BL) }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            ScreenTitle("Reports", Modifier.weight(1f))
            TextButton(onClick = onOpenAnalytics, modifier = Modifier.padding(end = 12.dp)) {
                Icon(Icons.Filled.Insights, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Analytics")
            }
        }
        PeriodBar(
            period = period,
            label = range.label,
            canGoNext = offset < 0,
            onPeriod = { vm.setPeriod(it) },
            onPrev = { vm.offset.value = offset - 1 },
            onNext = { vm.offset.value = offset + 1 }
        )
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            StatBlock("Income", Fmt.money(symbol, totalIncome), IncomeColor)
            StatBlock("Expense", Fmt.money(symbol, totalExpense), ExpenseColor)
            StatBlock(
                "Net",
                Fmt.money(symbol, totalIncome - totalExpense),
                MaterialTheme.colorScheme.onSurface
            )
        }
        Row(
            Modifier.padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilterChip(
                selected = !incomeMode,
                onClick = { vm.overviewIncome.value = false },
                label = { Text("Expense") }
            )
            FilterChip(
                selected = incomeMode,
                onClick = { vm.overviewIncome.value = true },
                label = { Text("Income") }
            )
        }
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 24.dp)
        ) {
            item {
                Box(
                    Modifier.fillMaxWidth().padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    DonutChart(
                        values = slices.map { it.amount.toFloat() },
                        colors = colors,
                        modifier = Modifier.size(220.dp)
                    )
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            if (incomeMode) "Total income" else "Total spent",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            Fmt.money(symbol, sliceTotal),
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
            if (slices.isEmpty()) {
                item { EmptyState(Icons.Filled.PieChart, "No data for this period.") }
            } else {
                items(slices.size) { i ->
                    val s = slices[i]
                    val tint = Color(s.category?.color ?: 0xFF64748BL)
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconBadge(AppIcons.get(s.category?.iconKey ?: "more"), tint)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(s.category?.name ?: "Uncategorised")
                            Spacer(Modifier.height(2.dp))
                            Text(
                                "${(s.amount / sliceTotal * 100).toInt()}%",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Text(Fmt.money(symbol, s.amount), fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}

@Composable
private fun StatBlock(label: String, value: String, tint: Color) {
    Column {
        Text(
            label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(value, color = tint, fontWeight = FontWeight.Bold)
    }
}
