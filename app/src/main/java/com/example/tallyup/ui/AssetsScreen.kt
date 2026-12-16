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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import com.example.tallyup.data.AssetItem
import com.example.tallyup.util.Fmt
import com.example.tallyup.util.LoanMath
import com.example.tallyup.util.NetWorthCalc
import java.time.LocalDate

private val AssetKinds = listOf("PROPERTY" to "Property", "VEHICLE" to "Vehicle", "INVESTMENT" to "Investment", "VALUABLES" to "Gold & valuables", "OTHER" to "Other")
private val LiabilityKinds = listOf("HOME_LOAN" to "Home loan", "VEHICLE_LOAN" to "Vehicle loan", "CREDIT" to "Credit / EMI", "OTHER" to "Other")

/** Suggested icon for a kind of asset or liability (library keys); the user can pick any other. */
private fun defaultAssetIcon(kind: String): String = when (kind) {
    "PROPERTY", "HOME_LOAN" -> "mdi:home-city"
    "VEHICLE", "VEHICLE_LOAN" -> "mdi:car"
    "INVESTMENT" -> "mdi:trending-up"
    "VALUABLES" -> "mdi:diamond-stone"
    "CREDIT" -> "mdi:credit-card"
    else -> "mdi:bank"
}

private fun kindLabel(item: AssetItem): String =
    (if (item.isLiability) LiabilityKinds else AssetKinds).firstOrNull { it.first == item.kind }?.second ?: "Other"

@Composable
fun AssetsScreen(vm: MainViewModel, onBack: () -> Unit, onOpenAccount: (Long) -> Unit) {
    val accounts by vm.accounts.collectAsStateWithLifecycle()
    val balances by vm.balances.collectAsStateWithLifecycle()
    val tools by vm.tools.collectAsStateWithLifecycle()
    val symbol by vm.currency.collectAsStateWithLifecycle()
    var creating by remember { mutableStateOf(false) }
    var openItem by remember { mutableStateOf<Long?>(null) }

    val loanViews = remember(tools.loans, tools.payments) { LoanMath.views(tools.loans, tools.payments, LocalDate.now()) }
    val nw = remember(balances, tools.assets, tools.assetValues, loanViews) {
        NetWorthCalc.compute(balances.values, tools.assets, tools.assetValues, loanViews)
    }
    val items = remember(tools.assets) { tools.assets.filter { !it.archived } }

    ToolScaffold("Assets & Net Worth", onBack, onAdd = { creating = true }, addLabel = "Add asset or liability") {
        LazyColumn(contentPadding = PaddingValues(bottom = 96.dp)) {
            item {
                GroupCard(Modifier.padding(bottom = 8.dp)) {
                    Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("NET WORTH", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(
                            Fmt.money(symbol, nw.net), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.ExtraBold,
                            color = if (nw.net < 0) ExpenseColor else MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(Modifier.height(8.dp))
                        LabelValueRow("Total assets", Fmt.money(symbol, nw.totalAssets), IncomeColor)
                        Muted("   Accounts " + Fmt.money(symbol, nw.accountAssets) + " · Other assets " + Fmt.money(symbol, nw.manualAssets) + " · Lent out " + Fmt.money(symbol, nw.loansReceivable))
                        Spacer(Modifier.height(4.dp))
                        LabelValueRow("Total liabilities", Fmt.money(symbol, nw.totalLiabilities), ExpenseColor)
                        Muted("   Overdrawn accounts " + Fmt.money(symbol, nw.accountLiabilities) + " · Other liabilities " + Fmt.money(symbol, nw.manualLiabilities) + " · Borrowed " + Fmt.money(symbol, nw.loansPayable))
                        Spacer(Modifier.height(8.dp))
                        Muted("Money in your accounts is counted automatically, and so are loans you lent or borrowed (only what is still outstanding). Add here only things that are not accounts. Goals are not counted: that money is already in your accounts.")
                    }
                }
            }
            item { SectionTitle("Other assets & liabilities") }
            if (items.isEmpty()) {
                item { Muted("Nothing added yet. Tap + to add a property, vehicle, investment or a loan from a bank.", Modifier.padding(horizontal = 20.dp, vertical = 4.dp)) }
            }
            items(items, key = { it.id }) { a ->
                val value = NetWorthCalc.currentValue(a, tools.assetValues)
                val last = tools.assetValues.filter { it.assetId == a.id }.maxByOrNull { it.date }
                ToolCard(Modifier.padding(horizontal = 16.dp, vertical = 4.dp), onClick = { openItem = a.id }) {
                    Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        IconBadge(AppIcons.get(a.iconKey), if (a.isLiability) ExpenseColor else IncomeColor)
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text(a.name, style = MaterialTheme.typography.titleMedium)
                            Muted((if (a.isLiability) "Liability" else "Asset") + " · " + kindLabel(a) + (last?.let { " · updated " + Fmt.date(it.date) } ?: ""))
                        }
                        Text(Fmt.money(symbol, value), fontWeight = FontWeight.SemiBold, color = if (a.isLiability) ExpenseColor else MaterialTheme.colorScheme.onSurface)
                    }
                }
            }
            item { SectionTitle("Accounts (counted automatically)") }
            items(accounts, key = { "acc" + it.id }) { a ->
                val b = balances[a.id] ?: a.initialBalance
                ToolCard(Modifier.padding(horizontal = 16.dp, vertical = 4.dp), onClick = { onOpenAccount(a.id) }) {
                    Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        IconBadge(AppIcons.get(a.iconKey), Color(a.color))
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text(a.name, style = MaterialTheme.typography.titleMedium)
                            Muted(if (b < 0) "Liability" else "Asset")
                        }
                        Text(Fmt.money(symbol, b), fontWeight = FontWeight.SemiBold, color = if (b < 0) ExpenseColor else MaterialTheme.colorScheme.onSurface, maxLines = 1)
                    }
                }
            }
        }
    }

    if (creating) {
        NewAssetDialog(
            existingAccountNames = accounts.map { it.name },
            onDismiss = { creating = false },
            onSave = { item, value, date -> vm.saveAsset(item, value, date) { ok -> if (ok) creating = false } }
        )
    }
    openItem?.let { id ->
        val item = tools.assets.firstOrNull { it.id == id }
        if (item == null) openItem = null else AssetDialog(vm, item, symbol, tools.assetValues.filter { it.assetId == id }) { openItem = null }
    }
}

@Composable
private fun NewAssetDialog(existingAccountNames: List<String>, onDismiss: () -> Unit, onSave: (AssetItem, Double, Long) -> Unit) {
    var liability by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf("") }
    var kind by remember { mutableStateOf("PROPERTY") }
    var valueText by remember { mutableStateOf("") }
    var date by remember { mutableStateOf(System.currentTimeMillis()) }
    var note by remember { mutableStateOf("") }
    var icon by remember { mutableStateOf(defaultAssetIcon("PROPERTY")) }
    var iconTouched by remember { mutableStateOf(false) }
    val value = parseAmount(valueText)
    val clash = existingAccountNames.any { it.trim().equals(name.trim(), ignoreCase = true) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add asset or liability") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = !liability, onClick = { liability = false; kind = "PROPERTY"; if (!iconTouched) icon = defaultAssetIcon(kind) }, label = { Text("Asset") })
                    FilterChip(selected = liability, onClick = { liability = true; kind = "HOME_LOAN"; if (!iconTouched) icon = defaultAssetIcon(kind) }, label = { Text("Liability") })
                }
                OutlinedTextField(value = name, onValueChange = { name = it.take(60) }, label = { Text("Name") }, singleLine = true)
                if (clash) Text("This is already an account, and accounts are counted automatically. Adding it here would count it twice.", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    (if (liability) LiabilityKinds else AssetKinds).forEach { (k, l) ->
                        FilterChip(selected = kind == k, onClick = { kind = k; if (!iconTouched) icon = defaultAssetIcon(k) }, label = { Text(l) })
                    }
                }
                IconPicker(icon, if (liability) ExpenseColor else IncomeColor) { icon = it; iconTouched = true }
                AmountField(valueText, { valueText = it }, if (liability) "Amount still owed" else "Current value")
                Text("As of", style = MaterialTheme.typography.labelLarge)
                DateField(date, { date = it })
                OutlinedTextField(value = note, onValueChange = { note = it.take(200) }, label = { Text("Note (optional)") })
                if (liability) Muted("Money you borrowed from a person belongs in Loans. It is counted automatically.")
            }
        },
        confirmButton = {
            TextButton(enabled = name.isNotBlank() && !clash && value != null && value >= 0.0, onClick = {
                onSave(AssetItem(uid = "", name = name, isLiability = liability, kind = kind, note = note, iconKey = icon), value!!, date)
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun AssetDialog(
    vm: MainViewModel,
    item: AssetItem,
    symbol: String,
    values: List<com.example.tallyup.data.AssetValue>,
    onClose: () -> Unit
) {
    var valueText by remember(item.id) { mutableStateOf("") }
    var date by remember(item.id) { mutableStateOf(System.currentTimeMillis()) }
    var confirmDelete by remember(item.id) { mutableStateOf(false) }
    val current = NetWorthCalc.currentValue(item, values)
    val sorted = values.sortedWith(compareByDescending<com.example.tallyup.data.AssetValue> { it.date }.thenByDescending { it.id })
    val value = parseAmount(valueText)
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(item.name) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(Fmt.money(symbol, current), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                Muted((if (item.isLiability) "Liability" else "Asset") + " · " + kindLabel(item))
                IconPicker(item.iconKey, if (item.isLiability) ExpenseColor else IncomeColor) { key ->
                    vm.saveAsset(item.copy(iconKey = key), null, System.currentTimeMillis())
                }
                AmountField(valueText, { valueText = it }, if (item.isLiability) "New amount owed" else "New value")
                DateField(date, { date = it })
                TextButton(enabled = value != null && value >= 0.0, onClick = {
                    vm.addAssetValue(item.id, value!!, date, "") { ok -> if (ok) valueText = "" }
                }) { Text("Update value") }
                Text("History", style = MaterialTheme.typography.labelLarge)
                sorted.forEach { v ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(Fmt.money(symbol, v.value), fontWeight = FontWeight.SemiBold)
                            Muted(Fmt.date(v.date))
                        }
                        IconButton(onClick = { vm.deleteAssetValue(v.id) }) { Icon(Icons.Filled.Delete, contentDescription = "Delete value") }
                    }
                }
                TextButton(onClick = {
                    vm.saveAsset(item.copy(archived = true), null, System.currentTimeMillis()) { ok -> if (ok) onClose() }
                }) { Text("Archive (stop counting it)") }
                TextButton(onClick = { confirmDelete = true }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text("Done") } }
    )
    if (confirmDelete) {
        ConfirmDialog(
            title = "Delete ${item.name}?",
            text = "It and its value history are removed and no longer counted in net worth.",
            confirm = "Delete",
            onConfirm = { confirmDelete = false; vm.deleteAsset(item.id) { ok -> if (ok) onClose() } },
            onDismiss = { confirmDelete = false }
        )
    }
}
