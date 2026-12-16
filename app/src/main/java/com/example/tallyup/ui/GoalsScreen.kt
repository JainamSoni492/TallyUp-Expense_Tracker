@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.example.tallyup.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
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
import com.example.tallyup.data.Account
import com.example.tallyup.data.Goal
import com.example.tallyup.util.Fmt
import com.example.tallyup.util.GoalMath
import java.time.LocalDate
import java.util.Locale

private fun goalStatus(v: GoalMath.View): String = when (v.status) {
    GoalMath.Status.DONE -> "Goal reached"
    GoalMath.Status.OVERDUE -> "Target date passed"
    GoalMath.Status.ACTIVE -> when (val d = v.daysLeft) {
        null -> "No target date"
        0L -> "Due today"
        1L -> "1 day left"
        else -> "$d days left"
    }
}

@Composable
fun GoalsScreen(vm: MainViewModel, onBack: () -> Unit, onOpen: (Long) -> Unit) {
    val tools by vm.tools.collectAsStateWithLifecycle()
    val accounts by vm.accounts.collectAsStateWithLifecycle()
    val symbol by vm.currency.collectAsStateWithLifecycle()
    var creating by remember { mutableStateOf(false) }
    val views = remember(tools.goals, tools.goalEntries) { tools.goals.map { GoalMath.view(it, tools.goalEntries, LocalDate.now()) } }

    ToolScaffold("Goals", onBack, onAdd = { creating = true }, addLabel = "Add goal") {
        LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 96.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (views.isEmpty()) {
                item { EmptyState(Icons.Filled.Flag, "No goals yet.\nTap + to save towards something. Money you set aside stays in your accounts; it is not an expense.") }
            }
            items(views, key = { it.goal.id }) { v ->
                val col = Color(v.goal.color)
                ToolCard(onClick = { onOpen(v.goal.id) }) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconBadge(AppIcons.get(v.goal.iconKey), col)
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(v.goal.name, style = MaterialTheme.typography.titleMedium)
                                Muted(goalStatus(v))
                            }
                            Text(String.format(Locale.ENGLISH, "%.0f%%", v.percent), fontWeight = FontWeight.Bold, color = col)
                        }
                        ProgressLine((v.percent / 100.0).toFloat(), col)
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Muted(Fmt.money(symbol, v.saved) + " saved")
                            Muted(if (v.remaining > 0) Fmt.money(symbol, v.remaining) + " to go" else "of " + Fmt.money(symbol, v.goal.target))
                        }
                    }
                }
            }
        }
    }

    if (creating) {
        GoalDialog(
            initial = null, accounts = accounts,
            onDismiss = { creating = false },
            onSave = { g -> vm.saveGoal(g) { ok -> if (ok) creating = false } }
        )
    }
}

@Composable
internal fun GoalDialog(initial: Goal?, accounts: List<Account>, onDismiss: () -> Unit, onSave: (Goal) -> Unit) {
    var name by remember { mutableStateOf(initial?.name ?: "") }
    var targetText by remember { mutableStateOf(initial?.let { Fmt.plain(it.target) } ?: "") }
    var hasDate by remember { mutableStateOf(initial?.targetDate != null) }
    var date by remember { mutableStateOf(initial?.targetDate ?: (System.currentTimeMillis() + 180L * 86_400_000L)) }
    var accountId by remember { mutableStateOf(initial?.accountId) }
    var color by remember { mutableStateOf(initial?.color ?: Palette.colors.first()) }
    var icon by remember { mutableStateOf(initial?.iconKey ?: "savings") }
    var note by remember { mutableStateOf(initial?.note ?: "") }
    val target = parseAmount(targetText)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "New goal" else "Edit goal") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(value = name, onValueChange = { name = it.take(60) }, label = { Text("Name") }, singleLine = true)
                AmountField(targetText, { targetText = it }, "Target amount")
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Target date", style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
                    Switch(checked = hasDate, onCheckedChange = { hasDate = it })
                }
                if (hasDate) DateField(date, { date = it })
                Text("Linked account (optional)", style = MaterialTheme.typography.labelLarge)
                AccountChips(accounts, accountId, allowNone = true) { accountId = it }
                Muted("A linked account only limits how much you can set aside: money that is already set aside for other goals can't be counted again.")
                Text("Colour", style = MaterialTheme.typography.labelLarge)
                ColorPicker(color) { color = it }
                Text("Icon", style = MaterialTheme.typography.labelLarge)
                IconPicker(icon, Color(color)) { icon = it }
                OutlinedTextField(value = note, onValueChange = { note = it.take(200) }, label = { Text("Note (optional)") })
            }
        },
        confirmButton = {
            TextButton(
                enabled = name.isNotBlank() && target != null && target > 0.0,
                onClick = {
                    onSave(
                        Goal(
                            id = initial?.id ?: 0L, uid = initial?.uid ?: "", name = name, target = target!!,
                            targetDate = if (hasDate) date else null, accountId = accountId, color = color, iconKey = icon, note = note
                        )
                    )
                }
            ) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
fun GoalDetailScreen(vm: MainViewModel, id: Long, onBack: () -> Unit) {
    val tools by vm.tools.collectAsStateWithLifecycle()
    val accounts by vm.accounts.collectAsStateWithLifecycle()
    val symbol by vm.currency.collectAsStateWithLifecycle()
    val goal = tools.goals.firstOrNull { it.id == id }
    var entryMode by remember { mutableStateOf<Boolean?>(null) } // false = contribute, true = withdraw
    var editing by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }

    if (goal == null) {
        ToolScaffold("Goal", onBack) { EmptyState(Icons.Filled.Flag, "This goal no longer exists.") }
        return
    }
    val view = remember(goal, tools.goalEntries) { GoalMath.view(goal, tools.goalEntries, LocalDate.now()) }
    val entries = remember(goal, tools.goalEntries) { tools.goalEntries.filter { it.goalId == goal.id } }
    val col = Color(goal.color)

    ToolScaffold(goal.name, onBack) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            ToolCard {
                Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(Fmt.money(symbol, view.saved) + " of " + Fmt.money(symbol, goal.target), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    ProgressLine((view.percent / 100.0).toFloat(), col)
                    LabelValueRow("Progress", String.format(Locale.ENGLISH, "%.1f%%", view.percent))
                    LabelValueRow("Remaining", Fmt.money(symbol, view.remaining))
                    goal.targetDate?.let { LabelValueRow("Target date", Fmt.date(it)) }
                    view.monthlyNeeded?.let { LabelValueRow("To finish on time", Fmt.money(symbol, it) + " / month") }
                    Text(goalStatus(view), color = if (view.status == GoalMath.Status.OVERDUE) ExpenseColor else MaterialTheme.colorScheme.onSurfaceVariant, fontWeight = FontWeight.SemiBold)
                    accounts.firstOrNull { it.id == goal.accountId }?.let { Muted("Set aside from ${it.name}. The money stays in the account.") }
                    if (goal.note.isNotBlank()) Muted(goal.note)
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                Button(onClick = { entryMode = false }, modifier = Modifier.weight(1f)) { Text("Contribute") }
                OutlinedButton(enabled = view.saved > 0.0, onClick = { entryMode = true }, modifier = Modifier.weight(1f)) { Text("Withdraw") }
            }
            OutlinedButton(onClick = { editing = true }, modifier = Modifier.fillMaxWidth()) { Text("Edit goal") }
            SectionTitle("History")
            if (entries.isEmpty()) Muted("No contributions yet.", Modifier.padding(horizontal = 20.dp))
            entries.forEach { e ->
                ToolCard {
                    Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                (if (e.isWithdrawal) "-" else "+") + Fmt.money(symbol, e.amount),
                                fontWeight = FontWeight.SemiBold, color = if (e.isWithdrawal) ExpenseColor else IncomeColor
                            )
                            Muted(Fmt.date(e.date) + if (e.note.isNotBlank()) " · ${e.note}" else "")
                        }
                        IconButton(onClick = { vm.deleteGoalEntry(e.id) }) { Icon(Icons.Filled.Delete, contentDescription = "Delete entry") }
                    }
                }
            }
            Muted("Contributions and withdrawals only track what you have set aside. They don't change any account balance and are never counted as expenses.", Modifier.padding(horizontal = 8.dp))
            OutlinedButton(onClick = { deleting = true }, modifier = Modifier.fillMaxWidth()) { Text("Delete goal", color = MaterialTheme.colorScheme.error) }
            Spacer(Modifier.padding(bottom = 24.dp))
        }
    }

    entryMode?.let { withdraw ->
        var amountText by remember(withdraw) { mutableStateOf("") }
        var date by remember(withdraw) { mutableStateOf(System.currentTimeMillis()) }
        var note by remember(withdraw) { mutableStateOf("") }
        val amount = parseAmount(amountText)
        AlertDialog(
            onDismissRequest = { entryMode = null },
            title = { Text(if (withdraw) "Withdraw from goal" else "Add to goal") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    AmountField(amountText, { amountText = it }, if (withdraw) "Amount (up to ${Fmt.plain(view.saved)})" else "Amount")
                    DateField(date, { date = it })
                    OutlinedTextField(value = note, onValueChange = { note = it.take(200) }, label = { Text("Note (optional)") })
                }
            },
            confirmButton = {
                TextButton(enabled = amount != null && amount > 0.0, onClick = {
                    vm.addGoalEntry(goal.id, amount!!, withdraw, date, note) { ok -> if (ok) entryMode = null }
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { entryMode = null }) { Text("Cancel") } }
        )
    }
    if (editing) {
        GoalDialog(
            initial = goal, accounts = accounts, onDismiss = { editing = false },
            onSave = { g -> vm.saveGoal(g) { ok -> if (ok) editing = false } }
        )
    }
    if (deleting) {
        ConfirmDialog(
            title = "Delete this goal?",
            text = "Only the goal and its history are removed. No account balance or transaction changes.",
            confirm = "Delete",
            onConfirm = { deleting = false; vm.deleteGoal(goal.id) { ok -> if (ok) onBack() } },
            onDismiss = { deleting = false }
        )
    }
}
