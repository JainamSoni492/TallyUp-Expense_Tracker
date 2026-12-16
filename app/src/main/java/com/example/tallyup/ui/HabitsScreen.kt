@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.example.tallyup.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.tallyup.util.Fmt
import com.example.tallyup.util.Habits
import java.time.LocalDate
import java.util.Locale

@Composable
fun HabitsScreen(vm: MainViewModel, onBack: () -> Unit) {
    val txns by vm.transactions.collectAsStateWithLifecycle()
    val symbol by vm.currency.collectAsStateWithLifecycle()
    var days by remember { mutableStateOf(90) }
    val today = remember { LocalDate.now() }
    val r = remember(txns, days) { Habits.analyse(txns, today.minusDays((days - 1).toLong()), today) }

    ToolScaffold("Spending Habits", onBack) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(30 to "30 days", 90 to "90 days", 365 to "1 year").forEach { (d, label) ->
                    FilterChip(selected = days == d, onClick = { days = d }, label = { Text(label) })
                }
            }
            if (r.count == 0) {
                EmptyState(Icons.Filled.Psychology, "No spending in the last $days days yet.\nHabits appear once you have expenses to look at.")
                return@Column
            }
            ToolCard {
                Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    LabelValueRow("Total spent", Fmt.money(symbol, r.total))
                    LabelValueRow("Average per day", Fmt.money(symbol, r.avgPerDay))
                    LabelValueRow("Average per purchase", Fmt.money(symbol, r.avgPerTxn))
                    LabelValueRow("Purchases", r.count.toString())
                    r.largest?.let { LabelValueRow("Largest", Fmt.money(symbol, it.amount) + " · " + it.title.take(24)) }
                }
            }
            ToolCard {
                Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Average spend by weekday", style = MaterialTheme.typography.titleMedium)
                    val names = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")
                    val max = (r.weekdayAvg.maxOrNull() ?: 0.0).coerceAtLeast(0.01)
                    r.weekdayAvg.forEachIndexed { i, v ->
                        Bar(names[i], (v / max).toFloat(), Fmt.compact(symbol, v), if (i >= 5) ChartLilac else ChartBlue)
                    }
                    Muted(String.format(Locale.ENGLISH, "%.0f%% of your spending happens on weekends.", r.weekendShare * 100))
                }
            }
            ToolCard {
                Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Through the month", style = MaterialTheme.typography.titleMedium)
                    val labels = listOf("Days 1-10", "Days 11-20", "Day 21 to end")
                    r.monthPhaseShare.forEachIndexed { i, v ->
                        Bar(labels[i], v.toFloat(), String.format(Locale.ENGLISH, "%.0f%%", v * 100), ChartBlue)
                    }
                }
            }
            ToolCard {
                Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("No-spend days", style = MaterialTheme.typography.titleMedium)
                    LabelValueRow("No-spend days", "${r.noSpendDays} of ${r.days}")
                    LabelValueRow("Longest streak", "${r.longestNoSpendStreak} day" + if (r.longestNoSpendStreak == 1) "" else "s")
                }
            }
            if (r.repeated.isNotEmpty()) {
                ToolCard {
                    Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Repeat purchases", style = MaterialTheme.typography.titleMedium)
                        r.repeated.forEach { LabelValueRow(it.title.take(22) + " ×" + it.count, Fmt.money(symbol, it.total)) }
                    }
                }
            }
            Muted("Based on income and expense transactions only. Transfers, loans, repayments, goal savings and settlements are not spending.", Modifier.padding(8.dp))
            androidx.compose.foundation.layout.Spacer(Modifier.padding(bottom = 24.dp))
        }
    }
}

@Composable
private fun Bar(label: String, fraction: Float, value: String, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Text(label, style = MaterialTheme.typography.bodySmall, modifier = Modifier.width(96.dp))
        Box(Modifier.weight(1f).height(10.dp).clip(RoundedCornerShape(5.dp)).background(color.copy(alpha = 0.15f))) {
            Box(Modifier.fillMaxHeight().fillMaxWidth(fraction.coerceIn(0f, 1f)).clip(RoundedCornerShape(5.dp)).background(color))
        }
        Text(value, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold, modifier = Modifier.width(64.dp).padding(start = 8.dp))
    }
}
