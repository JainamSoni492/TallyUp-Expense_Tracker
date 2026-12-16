@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.example.tallyup.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.tallyup.data.Account
import com.example.tallyup.data.BillDraft
import com.example.tallyup.util.Fmt
import com.example.tallyup.util.SplitMath

@Composable
fun BillsScreen(vm: MainViewModel, onBack: () -> Unit, onOpen: (Long) -> Unit, onNew: () -> Unit) {
    val tools by vm.tools.collectAsStateWithLifecycle()
    val accounts by vm.accounts.collectAsStateWithLifecycle()
    val symbol by vm.currency.collectAsStateWithLifecycle()
    var settling by remember { mutableStateOf<SplitMath.Debt?>(null) }
    var deletingSettlement by remember { mutableStateOf<Long?>(null) }

    val debts = remember(tools.bills, tools.shares, tools.settlements) { SplitMath.debts(tools.bills, tools.shares, tools.settlements) }
    val (owedToMe, iOwe) = remember(debts, tools.selfId) { SplitMath.totalsFor(debts, tools.selfId) }

    ToolScaffold("Bill Splitter", onBack, onAdd = onNew, addLabel = "New bill") {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            ToolCard {
                Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    LabelValueRow("You are owed", Fmt.money(symbol, owedToMe), IncomeColor)
                    LabelValueRow("You owe", Fmt.money(symbol, iOwe), ExpenseColor)
                }
            }
            SectionTitle("Who owes whom")
            if (debts.isEmpty()) Muted("Everyone is settled up.", Modifier.padding(horizontal = 20.dp))
            debts.forEach { d ->
                ToolCard {
                    Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(tools.personName(d.from) + " owes " + tools.personName(d.to), fontWeight = FontWeight.SemiBold)
                            Text(Fmt.money(symbol, d.amount), style = MaterialTheme.typography.titleMedium)
                        }
                        OutlinedButton(onClick = { settling = d }) { Text("Settle") }
                    }
                }
            }
            SectionTitle("Bills")
            if (tools.bills.isEmpty()) EmptyState(Icons.Filled.Groups, "No bills yet.\nTap + to split a bill between people.")
            tools.bills.forEach { b ->
                ToolCard(onClick = { onOpen(b.id) }) {
                    Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        IconBadge(ToolIcons.split, ChartBlue)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(b.title, style = MaterialTheme.typography.titleMedium)
                            Muted(Fmt.date(b.date) + " · paid by " + tools.personName(b.payerId) + " · " + tools.shares.count { it.billId == b.id } + " people")
                        }
                        Text(Fmt.money(symbol, b.total), fontWeight = FontWeight.SemiBold)
                    }
                }
            }
            if (tools.settlements.isNotEmpty()) {
                SectionTitle("Settlements")
                tools.settlements.forEach { s ->
                    ToolCard {
                        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(tools.personName(s.fromPersonId) + " paid " + tools.personName(s.toPersonId), fontWeight = FontWeight.SemiBold)
                                Muted(Fmt.date(s.date) + (accounts.firstOrNull { it.id == s.accountId }?.let { " · ${it.name}" } ?: "") + if (s.note.isNotBlank()) " · ${s.note}" else "")
                            }
                            Text(Fmt.money(symbol, s.amount), fontWeight = FontWeight.SemiBold)
                            IconButton(onClick = { deletingSettlement = s.id }) { Icon(Icons.Filled.Delete, contentDescription = "Delete settlement") }
                        }
                    }
                }
            }
            Muted("A settlement clears debts between people. It never creates a second expense: your share of a bill you paid is recorded once, when you create the bill.", Modifier.padding(8.dp))
            Spacer(Modifier.padding(bottom = 96.dp))
        }
    }

    settling?.let { d ->
        val involvesMe = d.from == tools.selfId || d.to == tools.selfId
        var amountText by remember(d) { mutableStateOf(Fmt.plain(d.amount)) }
        var date by remember(d) { mutableStateOf(System.currentTimeMillis()) }
        var accountId by remember(d) { mutableStateOf<Long?>(null) }
        var note by remember(d) { mutableStateOf("") }
        val amount = parseAmount(amountText)
        AlertDialog(
            onDismissRequest = { settling = null },
            title = { Text(tools.personName(d.from) + " pays " + tools.personName(d.to)) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    AmountField(amountText, { amountText = it }, "Amount (up to ${Fmt.plain(d.amount)})")
                    DateField(date, { date = it })
                    if (involvesMe) {
                        Text("Account (optional)", style = MaterialTheme.typography.labelLarge)
                        AccountChips(accounts, accountId, allowNone = true) { accountId = it }
                        Muted(
                            if (accountId == null) "No account: the debt is cleared, no balance changes."
                            else if (d.to == tools.selfId) "The amount is added to this account once." else "The amount leaves this account once."
                        )
                    }
                    OutlinedTextField(value = note, onValueChange = { note = it.take(200) }, label = { Text("Note (optional)") })
                }
            },
            confirmButton = {
                TextButton(enabled = amount != null && amount > 0.0, onClick = {
                    vm.addSettlement(d.from, d.to, amount!!, date, accountId, note) { ok -> if (ok) settling = null }
                }) { Text("Record") }
            },
            dismissButton = { TextButton(onClick = { settling = null }) { Text("Cancel") } }
        )
    }
    deletingSettlement?.let { sid ->
        ConfirmDialog(
            title = "Remove this settlement?",
            text = "The debt comes back, and any account balance change it made is reversed.",
            confirm = "Remove",
            onConfirm = { deletingSettlement = null; vm.deleteSettlement(sid) },
            onDismiss = { deletingSettlement = null }
        )
    }
}

@Composable
fun NewBillScreen(vm: MainViewModel, onBack: () -> Unit) {
    val tools by vm.tools.collectAsStateWithLifecycle()
    val accounts by vm.accounts.collectAsStateWithLifecycle()
    val categories by vm.categories.collectAsStateWithLifecycle()
    val symbol by vm.currency.collectAsStateWithLifecycle()
    val selfId = tools.selfId

    var title by remember { mutableStateOf("") }
    var totalText by remember { mutableStateOf("") }
    var date by remember { mutableStateOf(System.currentTimeMillis()) }
    var payer by remember { mutableStateOf<Long?>(null) }
    var equal by remember { mutableStateOf(true) }
    val selected = remember { mutableStateListOf<Long>() }
    val custom = remember { mutableStateMapOf<Long, String>() }
    var newPerson by remember { mutableStateOf("") }
    var accountId by remember { mutableStateOf<Long?>(null) }
    var categoryId by remember { mutableStateOf<Long?>(null) }
    var note by remember { mutableStateOf("") }
    var saving by remember { mutableStateOf(false) }

    // Start with "Me" selected and as payer once People has loaded.
    LaunchedEffect(selfId) {
        if (selfId > 0 && payer == null) {
            payer = selfId
            if (selfId !in selected) selected.add(selfId)
        }
    }
    val expenseCats = categories.filter { !it.isIncome }
    val total = parseAmount(totalText)
    val ids = selected.toList()
    val equalShares = if (total != null && total > 0.0) SplitMath.equalShares(total, ids.size) else emptyList()
    val customAmounts = ids.map { parseAmount(custom[it].orEmpty()) ?: 0.0 }
    val shareError: String? = when {
        ids.isEmpty() -> "Pick at least one participant"
        total == null || total <= 0.0 -> null
        equal -> null
        else -> SplitMath.customError(total, customAmounts)
    }
    val iPaid = payer == selfId
    val myShare = if (selfId in ids) (if (equal) equalShares.getOrNull(ids.indexOf(selfId)) else customAmounts[ids.indexOf(selfId)]) ?: 0.0 else 0.0
    val needCategory = iPaid && accountId != null && myShare > 0.0
    val canSave = !saving && title.isNotBlank() && total != null && total > 0.0 && payer != null && shareError == null &&
        (!needCategory || categoryId != null)

    ToolScaffold("New bill", onBack) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedTextField(value = title, onValueChange = { title = it.take(80) }, label = { Text("What was it for?") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            AmountField(totalText, { totalText = it }, "Total ($symbol)", Modifier.fillMaxWidth())
            DateField(date, { date = it })

            Text("Paid by", style = MaterialTheme.typography.labelLarge)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                tools.people.forEach { p ->
                    FilterChip(selected = payer == p.id, onClick = { payer = p.id; if (p.id != selfId) { accountId = null; categoryId = null } }, label = { Text(if (p.isSelf) "Me" else p.name) })
                }
            }
            Text("Split between", style = MaterialTheme.typography.labelLarge)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                tools.people.forEach { p ->
                    FilterChip(
                        selected = p.id in selected,
                        onClick = { if (p.id in selected) selected.remove(p.id) else selected.add(p.id) },
                        label = { Text(if (p.isSelf) "Me" else p.name) }
                    )
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = newPerson, onValueChange = { newPerson = it.take(40) }, label = { Text("Add a person") }, singleLine = true, modifier = Modifier.weight(1f))
                OutlinedButton(enabled = newPerson.isNotBlank(), onClick = {
                    val n = newPerson.trim()
                    vm.savePerson(0L, n, "") { ok -> if (ok) newPerson = "" }
                }) { Text("Add") }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = equal, onClick = { equal = true }, label = { Text("Split equally") })
                FilterChip(selected = !equal, onClick = { equal = false }, label = { Text("Custom amounts") })
            }
            if (ids.isNotEmpty()) {
                ids.forEachIndexed { i, pid ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(tools.personName(pid).let { if (pid == selfId) "Me" else it }, modifier = Modifier.weight(1f))
                        if (equal) {
                            Text(Fmt.money(symbol, equalShares.getOrNull(i) ?: 0.0), fontWeight = FontWeight.SemiBold)
                        } else {
                            AmountField(custom[pid].orEmpty(), { custom[pid] = it }, "Share", Modifier.width(140.dp))
                        }
                    }
                }
            }
            shareError?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }

            if (iPaid) {
                Text("Paid from (optional)", style = MaterialTheme.typography.labelLarge)
                AccountChips(accounts, accountId, allowNone = true) { accountId = it; if (it == null) categoryId = null }
                if (accountId != null) {
                    Muted("Your share is recorded once as an expense. The rest leaves the account now and comes back when people pay you.")
                    if (needCategory) {
                        Text("Category for your share", style = MaterialTheme.typography.labelLarge)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            expenseCats.forEach { c -> FilterChip(selected = categoryId == c.id, onClick = { categoryId = c.id }, label = { Text(c.name) }) }
                        }
                    }
                } else {
                    Muted("No account: only who owes whom is tracked, no balance changes.")
                }
            } else if (payer != null) {
                Muted("Someone else paid. You will owe them your share; paying them back is recorded as a settlement.")
            }
            OutlinedTextField(value = note, onValueChange = { note = it.take(200) }, label = { Text("Note (optional)") }, modifier = Modifier.fillMaxWidth())
            Button(
                enabled = canSave,
                onClick = {
                    saving = true
                    vm.createBill(
                        BillDraft(
                            title = title, total = total!!, date = date, payerId = payer!!, splitType = if (equal) "EQUAL" else "CUSTOM",
                            participants = ids.mapIndexed { i, pid -> pid to (if (equal) equalShares.getOrElse(i) { 0.0 } else customAmounts[i]) },
                            note = note, accountId = if (iPaid) accountId else null, categoryId = if (needCategory) categoryId else null
                        )
                    ) { ok -> if (ok) onBack() else saving = false }
                },
                modifier = Modifier.fillMaxWidth()
            ) { Text("Save bill") }
            Spacer(Modifier.padding(bottom = 32.dp))
        }
    }
}

@Composable
fun BillDetailScreen(vm: MainViewModel, id: Long, onBack: () -> Unit) {
    val tools by vm.tools.collectAsStateWithLifecycle()
    val accounts by vm.accounts.collectAsStateWithLifecycle()
    val symbol by vm.currency.collectAsStateWithLifecycle()
    val bill = tools.bills.firstOrNull { it.id == id }
    var editing by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }

    if (bill == null) {
        ToolScaffold("Bill", onBack) { EmptyState(Icons.Filled.Groups, "This bill no longer exists.") }
        return
    }
    val shares = tools.shares.filter { it.billId == bill.id }
    ToolScaffold(bill.title, onBack) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            ToolCard {
                Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(Fmt.money(symbol, bill.total), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    LabelValueRow("Paid by", tools.personName(bill.payerId))
                    LabelValueRow("Date", Fmt.date(bill.date))
                    LabelValueRow("Split", if (bill.splitType == "EQUAL") "Equally" else "Custom amounts")
                    accounts.firstOrNull { it.id == bill.accountId }?.let { LabelValueRow("Account", it.name) }
                    if (bill.note.isNotBlank()) Muted(bill.note)
                }
            }
            SectionTitle("Shares")
            shares.forEach { s ->
                ToolCard {
                    Row(Modifier.padding(14.dp)) {
                        Text(tools.personName(s.personId), modifier = Modifier.weight(1f))
                        Text(Fmt.money(symbol, s.amount), fontWeight = FontWeight.SemiBold)
                    }
                }
            }
            if (bill.txnId != null) Muted("Your share is one expense transaction linked to this bill. Edit or delete it from here, not from the transaction list.", Modifier.padding(horizontal = 8.dp))
            OutlinedButton(onClick = { editing = true }, modifier = Modifier.fillMaxWidth()) { Text("Edit title and note") }
            OutlinedButton(onClick = { deleting = true }, modifier = Modifier.fillMaxWidth()) { Text("Delete bill", color = MaterialTheme.colorScheme.error) }
            Spacer(Modifier.padding(bottom = 24.dp))
        }
    }
    if (editing) {
        var t by remember { mutableStateOf(bill.title) }
        var n by remember { mutableStateOf(bill.note) }
        AlertDialog(
            onDismissRequest = { editing = false },
            title = { Text("Edit bill") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(value = t, onValueChange = { t = it.take(80) }, label = { Text("Title") }, singleLine = true)
                    OutlinedTextField(value = n, onValueChange = { n = it.take(200) }, label = { Text("Note") })
                    Muted("Amounts and shares can't be edited once a bill exists. Delete it and create it again to change them.")
                }
            },
            confirmButton = { TextButton(enabled = t.isNotBlank(), onClick = { vm.updateBillInfo(bill.id, t, n) { ok -> if (ok) editing = false } }) { Text("Save") } },
            dismissButton = { TextButton(onClick = { editing = false }) { Text("Cancel") } }
        )
    }
    if (deleting) {
        ConfirmDialog(
            title = "Delete this bill?",
            text = "The bill, its shares and the expense for your share are removed, and the money it moved in your account is put back.",
            confirm = "Delete",
            onConfirm = { deleting = false; vm.deleteBill(bill.id) { ok -> if (ok) onBack() } },
            onDismiss = { deleting = false }
        )
    }
}
