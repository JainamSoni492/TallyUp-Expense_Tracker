@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.example.tallyup.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Sell
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import com.example.tallyup.data.Label
import com.example.tallyup.data.Person
import com.example.tallyup.util.Fmt
import com.example.tallyup.util.Ledger
import com.example.tallyup.util.LoanMath
import com.example.tallyup.util.Money
import com.example.tallyup.util.SplitMath
import java.time.LocalDate

// ------------------------------------------------------------------ labels

@Composable
fun LabelsScreen(vm: MainViewModel, onBack: () -> Unit, onOpen: (Long) -> Unit) {
    val tools by vm.tools.collectAsStateWithLifecycle()
    val txns by vm.transactions.collectAsStateWithLifecycle()
    val symbol by vm.currency.collectAsStateWithLifecycle()
    var editing by remember { mutableStateOf<Label?>(null) }
    var creating by remember { mutableStateOf(false) }
    val byTxn = remember(txns) { txns.associateBy { it.id } }

    ToolScaffold("Labels", onBack, onAdd = { creating = true }, addLabel = "Add label") {
        LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 96.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (tools.labels.isEmpty()) {
                item { EmptyState(Icons.Filled.Sell, "No labels yet.\nTap + to create one, then add it to transactions from their detail screen.") }
            }
            items(tools.labels, key = { it.id }) { label ->
                val linked = tools.txnLabels.filter { it.labelId == label.id }.mapNotNull { byTxn[it.txnId] }
                ToolCard(onClick = { onOpen(label.id) }) {
                    Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        IconBadge(AppIcons.get(label.iconKey), Color(label.color))
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text(label.name, style = MaterialTheme.typography.titleMedium)
                            Muted(if (linked.size == 1) "1 transaction" else "${linked.size} transactions")
                        }
                        Text(Fmt.money(symbol, Ledger.expense(linked)), fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
    if (creating) {
        LabelDialog(null, onDismiss = { creating = false }, onSave = { n, c, i -> vm.saveLabel(0L, n, c, i) { ok -> if (ok) creating = false } })
    }
    editing?.let { l ->
        LabelDialog(l, onDismiss = { editing = null }, onSave = { n, c, i -> vm.saveLabel(l.id, n, c, i) { ok -> if (ok) editing = null } })
    }
}

@Composable
private fun LabelDialog(initial: Label?, onDismiss: () -> Unit, onSave: (String, Long, String) -> Unit) {
    var name by remember { mutableStateOf(initial?.name ?: "") }
    var color by remember { mutableStateOf(initial?.color ?: Palette.colors[1]) }
    var icon by remember { mutableStateOf(initial?.iconKey ?: "mdi:tag") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "New label" else "Edit label") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(value = name, onValueChange = { name = it.take(30) }, label = { Text("Name") }, singleLine = true)
                ColorPicker(color) { color = it }
                IconPicker(icon, Color(color)) { icon = it }
            }
        },
        confirmButton = { TextButton(enabled = name.isNotBlank(), onClick = { onSave(name, color, icon) }) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
fun LabelDetailScreen(vm: MainViewModel, id: Long, onBack: () -> Unit, onOpenTxn: (Long) -> Unit) {
    val tools by vm.tools.collectAsStateWithLifecycle()
    val txns by vm.transactions.collectAsStateWithLifecycle()
    val accounts by vm.accounts.collectAsStateWithLifecycle()
    val categories by vm.categories.collectAsStateWithLifecycle()
    val symbol by vm.currency.collectAsStateWithLifecycle()
    val label = tools.labels.firstOrNull { it.id == id }
    var editing by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }

    if (label == null) {
        ToolScaffold("Label", onBack) { EmptyState(Icons.Filled.Sell, "This label no longer exists.") }
        return
    }
    val ids = remember(tools.txnLabels, label) { tools.txnLabels.filter { it.labelId == label.id }.map { it.txnId }.toSet() }
    val linked = remember(txns, ids) { txns.filter { it.id in ids } }
    val accMap = remember(accounts) { accounts.associateBy { it.id } }
    val catMap = remember(categories) { categories.associateBy { it.id } }

    ToolScaffold(label.name, onBack) {
        LazyColumn(contentPadding = PaddingValues(bottom = 32.dp)) {
            item {
                GroupCard(Modifier.padding(bottom = 8.dp)) {
                    Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        LabelValueRow("Transactions", linked.size.toString())
                        LabelValueRow("Spent", Fmt.money(symbol, Ledger.expense(linked)), ExpenseColor)
                        LabelValueRow("Received", Fmt.money(symbol, Ledger.income(linked)), IncomeColor)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = { editing = true }) { Text("Edit") }
                            OutlinedButton(onClick = { deleting = true }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
                        }
                    }
                }
            }
            if (linked.isEmpty()) item { EmptyState(Icons.Filled.Sell, "Nothing is labelled \"${label.name}\" yet.") }
            items(linked, key = { it.id }) { t ->
                TxnRow(
                    txn = t, category = catMap[t.categoryId], account = accMap[t.accountId], symbol = symbol,
                    toAccount = t.transferAccountId?.let { accMap[it] }
                ) { onOpenTxn(t.id) }
            }
        }
    }
    if (editing) LabelDialog(label, onDismiss = { editing = false }, onSave = { n, c, i -> vm.saveLabel(label.id, n, c, i) { ok -> if (ok) editing = false } })
    if (deleting) {
        ConfirmDialog(
            title = "Delete \"${label.name}\"?",
            text = "The label is removed from ${linked.size} transaction(s). The transactions themselves stay.",
            confirm = "Delete",
            onConfirm = { deleting = false; vm.deleteLabel(label.id); onBack() },
            onDismiss = { deleting = false }
        )
    }
}

/** Label and person chips on a transaction. Toggling saves immediately. */
@Composable
internal fun TxnTagging(vm: MainViewModel, txnId: Long) {
    val tools by vm.tools.collectAsStateWithLifecycle()
    val labelIds = remember(tools.txnLabels, txnId) { tools.txnLabels.filter { it.txnId == txnId }.map { it.labelId }.toSet() }
    val personIds = remember(tools.txnPeople, txnId) { tools.txnPeople.filter { it.txnId == txnId }.map { it.personId }.toSet() }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("LABELS", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (tools.labels.isEmpty()) Muted("No labels yet. Create some in Money & Tools > Labels.")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            tools.labels.forEach { l ->
                FilterChip(
                    selected = l.id in labelIds, onClick = { vm.setTxnLabel(txnId, l.id, l.id !in labelIds) },
                    leadingIcon = { Icon(AppIcons.get(l.iconKey), contentDescription = null, modifier = Modifier.size(18.dp)) },
                    label = { Text(l.name) }
                )
            }
        }
        val others = tools.people.filter { !it.isSelf }
        if (others.isNotEmpty()) {
            Text("PEOPLE", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                others.forEach { p ->
                    FilterChip(
                        selected = p.id in personIds, onClick = { vm.setTxnPerson(txnId, p.id, p.id !in personIds) },
                        leadingIcon = { Icon(AppIcons.get(p.iconKey), contentDescription = null, modifier = Modifier.size(18.dp)) },
                        label = { Text(p.name) }
                    )
                }
            }
        }
    }
}

// ------------------------------------------------------------------ people

@Composable
fun PeopleScreen(vm: MainViewModel, onBack: () -> Unit, onOpenTxn: (Long) -> Unit) {
    val tools by vm.tools.collectAsStateWithLifecycle()
    val txns by vm.transactions.collectAsStateWithLifecycle()
    val symbol by vm.currency.collectAsStateWithLifecycle()
    var editing by remember { mutableStateOf<Person?>(null) }
    var creating by remember { mutableStateOf(false) }

    val loanViews = remember(tools.loans, tools.payments) { LoanMath.views(tools.loans, tools.payments, LocalDate.now()) }
    val debts = remember(tools.bills, tools.shares, tools.settlements) { SplitMath.debts(tools.bills, tools.shares, tools.settlements) }
    val others = tools.people.filter { !it.isSelf }

    ToolScaffold("People", onBack, onAdd = { creating = true }, addLabel = "Add person") {
        LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 96.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (others.isEmpty()) item { EmptyState(Icons.Filled.Person, "No people yet.\nPeople you lend to, borrow from or split bills with show up here.") }
            items(others, key = { it.id }) { p ->
                val loansOwed = Money.sum(loanViews.filter { it.loan.personId == p.id && it.loan.isLent && it.status != LoanMath.Status.PAID }.map { it.outstanding })
                val loansIOwe = Money.sum(loanViews.filter { it.loan.personId == p.id && !it.loan.isLent && it.status != LoanMath.Status.PAID }.map { it.outstanding })
                val billOwedToMe = Money.sum(debts.filter { it.from == p.id && it.to == tools.selfId }.map { it.amount })
                val billIOwe = Money.sum(debts.filter { it.to == p.id && it.from == tools.selfId }.map { it.amount })
                val tagged = tools.txnPeople.count { it.personId == p.id }
                ToolCard(onClick = { editing = p }) {
                    Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        IconBadge(AppIcons.get(p.iconKey), ChartBlue)
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text(p.name, style = MaterialTheme.typography.titleMedium)
                            val parts = buildList {
                                if (loansOwed > 0) add("owes you ${Fmt.money(symbol, loansOwed)} (loan)")
                                if (loansIOwe > 0) add("you owe ${Fmt.money(symbol, loansIOwe)} (loan)")
                                if (billOwedToMe > 0) add("owes you ${Fmt.money(symbol, billOwedToMe)} (bills)")
                                if (billIOwe > 0) add("you owe ${Fmt.money(symbol, billIOwe)} (bills)")
                                if (tagged > 0) add("$tagged tagged transaction" + if (tagged == 1) "" else "s")
                            }
                            Muted(if (parts.isEmpty()) "Nothing outstanding" else parts.joinToString(" · "))
                        }
                    }
                }
            }
        }
    }
    if (creating) {
        PersonDialog(null, onDismiss = { creating = false }, onSave = { n, note, i -> vm.savePerson(0L, n, note, i) { ok -> if (ok) creating = false } }, onDelete = null)
    }
    editing?.let { p ->
        val taggedTxns = remember(tools.txnPeople, txns, p) { tools.txnPeople.filter { it.personId == p.id }.mapNotNull { l -> txns.firstOrNull { it.id == l.txnId } } }
        PersonDialog(
            p, onDismiss = { editing = null },
            onSave = { n, note, i -> vm.savePerson(p.id, n, note, i) { ok -> if (ok) editing = null } },
            onDelete = { vm.deletePerson(p.id) { ok -> if (ok) editing = null } },
            tagged = taggedTxns.take(5).map { it.title + " · " + Fmt.money(symbol, it.amount) to it.id },
            onOpenTxn = { editing = null; onOpenTxn(it) }
        )
    }
}

@Composable
private fun PersonDialog(
    initial: Person?,
    onDismiss: () -> Unit,
    onSave: (String, String, String) -> Unit,
    onDelete: (() -> Unit)?,
    tagged: List<Pair<String, Long>> = emptyList(),
    onOpenTxn: (Long) -> Unit = {}
) {
    var name by remember { mutableStateOf(initial?.name ?: "") }
    var note by remember { mutableStateOf(initial?.note ?: "") }
    var icon by remember { mutableStateOf(initial?.iconKey ?: "mdi:account") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "New person" else "Edit person") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(value = name, onValueChange = { name = it.take(40) }, label = { Text("Name") }, singleLine = true)
                OutlinedTextField(value = note, onValueChange = { note = it.take(200) }, label = { Text("Note (optional)") })
                IconPicker(icon, ChartBlue) { icon = it }
                if (tagged.isNotEmpty()) {
                    Text("Tagged transactions", style = MaterialTheme.typography.labelLarge)
                    tagged.forEach { (text, id) -> TextButton(onClick = { onOpenTxn(id) }) { Text(text, maxLines = 1) } }
                }
                if (onDelete != null) TextButton(onClick = onDelete) { Text("Delete person", color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = { TextButton(enabled = name.isNotBlank(), onClick = { onSave(name, note, icon) }) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
