@file:OptIn(ExperimentalMaterial3Api::class)

package com.example.tallyup.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.tallyup.data.Account
import com.example.tallyup.data.Pending
import com.example.tallyup.util.Fmt
import com.example.tallyup.util.Money

/**
 * Everything still to give or get. Given / Got changes the linked transaction (or creates an expense/income
 * for manual entries); Ignore just clears the pending without touching any money.
 */
@Composable
fun PendingScreen(vm: MainViewModel, onBack: () -> Unit) {
    val pendings by vm.pendings.collectAsStateWithLifecycle()
    val txns by vm.transactions.collectAsStateWithLifecycle()
    val accounts by vm.accounts.collectAsStateWithLifecycle()
    val symbol by vm.currency.collectAsStateWithLifecycle()
    var filter by remember { mutableStateOf(0) } // 0 all, 1 to give, 2 to get
    var adding by remember { mutableStateOf(false) }
    var settling by remember { mutableStateOf<Pending?>(null) }
    var ignoring by remember { mutableStateOf<Pending?>(null) }

    val txnTitle = remember(txns) { txns.associate { it.id to it.title } }
    val give = remember(pendings) { pendings.filter { it.toGive }.sumOf { it.amount } }
    val get = remember(pendings) { pendings.filter { !it.toGive }.sumOf { it.amount } }
    val shown = remember(pendings, filter) {
        when (filter) {
            1 -> pendings.filter { it.toGive }
            2 -> pendings.filter { !it.toGive }
            else -> pendings
        }
    }

    ToolScaffold("Pending", onBack, onAdd = { adding = true }, addLabel = "Add pending") {
        LazyColumn(
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            item {
                ToolCard {
                    Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        LabelValueRow("To get", Fmt.money(symbol, get), IncomeColor)
                        LabelValueRow("To give", Fmt.money(symbol, give), ExpenseColor)
                    }
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = filter == 0, onClick = { filter = 0 }, label = { Text("All") })
                    FilterChip(selected = filter == 1, onClick = { filter = 1 }, label = { Text("To give") })
                    FilterChip(selected = filter == 2, onClick = { filter = 2 }, label = { Text("To get") })
                }
            }
            if (shown.isEmpty()) {
                item { Muted("Nothing pending. Tap + to add one, or add a pending amount while saving a transaction.", Modifier.padding(8.dp)) }
            }
            items(shown, key = { it.id }) { p ->
                val color = if (p.toGive) ExpenseColor else IncomeColor
                ToolCard {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(p.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Muted(
                                    (if (p.toGive) "You have to give" else "You will get") + " \u2022 " +
                                        (p.txnId?.let { txnTitle[it] }?.let { "From: $it" } ?: if (p.txnId != null) "Transaction deleted" else "Added manually")
                                )
                            }
                            Text(Fmt.money(symbol, p.amount), style = MaterialTheme.typography.titleMedium, color = color, fontWeight = FontWeight.SemiBold)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = { settling = p }) { Text(if (p.toGive) "Given" else "Got") }
                            OutlinedButton(onClick = { ignoring = p }) { Text("Ignore") }
                        }
                    }
                }
            }
        }
    }

    if (adding) AddPendingDialog(accounts, onDismiss = { adding = false }) { name, amount, toGive, accountId, note ->
        vm.addPending(name, amount, toGive, accountId, note) { ok -> if (ok) adding = false }
    }

    settling?.let { p ->
        var text by remember(p.id) { mutableStateOf(Fmt.plain(Money.round(p.amount))) }
        val amount = parseAmount(text)
        val valid = amount != null && amount > 0.0 && Money.round(amount) <= Money.round(p.amount)
        AlertDialog(
            onDismissRequest = { settling = null },
            title = { Text(if (p.toGive) "Given to ${p.name}" else "Got from ${p.name}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    AmountField(text, { text = it }, "Amount (max ${Fmt.plain(Money.round(p.amount))})", Modifier.fillMaxWidth())
                    Muted(
                        if (p.txnId != null) "The linked transaction's amount will be reduced by this much."
                        else if (p.toGive) "An expense of this amount will be added to your account."
                        else "An income of this amount will be added to your account."
                    )
                }
            },
            confirmButton = {
                TextButton(enabled = valid, onClick = { vm.settlePending(p.id, amount!!) { ok -> if (ok) settling = null } }) { Text("Confirm") }
            },
            dismissButton = { TextButton(onClick = { settling = null }) { Text("Cancel") } }
        )
    }

    ignoring?.let { p ->
        ConfirmDialog(
            title = "Ignore this pending?",
            text = "It will be cleared from the list. No transaction or balance changes.",
            confirm = "Ignore",
            onConfirm = { vm.ignorePending(p.id); ignoring = null },
            onDismiss = { ignoring = null }
        )
    }
}

@Composable
private fun AddPendingDialog(
    accounts: List<Account>,
    onDismiss: () -> Unit,
    onSave: (name: String, amount: Double, toGive: Boolean, accountId: Long?, note: String) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var amountText by remember { mutableStateOf("") }
    var toGive by remember { mutableStateOf(true) }
    var menu by remember { mutableStateOf(false) }
    var accountId by remember { mutableStateOf(accounts.firstOrNull()?.id) }
    var note by remember { mutableStateOf("") }
    val amount = parseAmount(amountText)
    val canSave = name.isNotBlank() && amount != null && amount > 0.0 && accountId != null

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add pending") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(value = name, onValueChange = { name = it.take(40) }, label = { Text("Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                AmountField(amountText, { amountText = it }, "Amount", Modifier.fillMaxWidth())
                Column {
                    OutlinedButton(onClick = { menu = true }, modifier = Modifier.fillMaxWidth()) {
                        Text(if (toGive) "To give" else "To get", modifier = Modifier.weight(1f))
                        Icon(Icons.Filled.ArrowDropDown, contentDescription = null)
                    }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(text = { Text("To give") }, onClick = { toGive = true; menu = false })
                        DropdownMenuItem(text = { Text("To get") }, onClick = { toGive = false; menu = false })
                    }
                }
                Text("Account", style = MaterialTheme.typography.labelLarge)
                if (accounts.isEmpty()) Muted("Add an account first.")
                else AccountChips(accounts, accountId, allowNone = false) { accountId = it }
                Muted(if (toGive) "When marked Given, an expense is added to this account." else "When marked Got, an income is added to this account.")
                OutlinedTextField(value = note, onValueChange = { note = it.take(200) }, label = { Text("Note (optional)") }, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = { TextButton(enabled = canSave, onClick = { onSave(name, amount!!, toGive, accountId, note) }) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
