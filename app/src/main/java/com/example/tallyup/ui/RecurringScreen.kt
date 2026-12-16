@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.example.tallyup.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.tallyup.data.Account
import com.example.tallyup.data.Category
import com.example.tallyup.data.Recurring
import com.example.tallyup.util.Fmt
import com.example.tallyup.util.RecurringRules
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton

@Composable
fun RecurringScreen(vm: MainViewModel, onBack: () -> Unit) {
    val items by vm.recurring.collectAsStateWithLifecycle()
    val accounts by vm.accounts.collectAsStateWithLifecycle()
    val categories by vm.categories.collectAsStateWithLifecycle()
    val symbol by vm.currency.collectAsStateWithLifecycle()

    var editing by remember { mutableStateOf<Recurring?>(null) }
    var creating by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<Recurring?>(null) }
    var resuming by remember { mutableStateOf<Recurring?>(null) }

    val catMap = remember(categories) { categories.associateBy { it.id } }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Recurring") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        },
        floatingActionButton = {
            if (accounts.isNotEmpty()) {
                FloatingActionButton(onClick = { creating = true }) {
                    Icon(Icons.Filled.Add, contentDescription = "Add recurring")
                }
            }
        }
    ) { inner ->
        if (items.isEmpty()) {
            Column(Modifier.padding(inner)) {
                EmptyState(
                    Icons.Filled.Repeat,
                    "No recurring entries.\nAdd rent, EMIs or subscriptions and they'll post themselves."
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.padding(inner).fillMaxSize(),
                contentPadding = PaddingValues(bottom = 96.dp)
            ) {
                items(items, key = { it.id }) { r ->
                    val cat = catMap[r.categoryId]
                    val state = RecurringRules.state(r)
                    ListItem(
                        leadingContent = {
                            IconBadge(AppIcons.get(cat?.iconKey ?: "more"), Color(cat?.color ?: 0xFF64748BL))
                        },
                        headlineContent = { Text(r.title) },
                        supportingContent = {
                            Text(
                                (if (r.isIncome) "+" else "-") + Fmt.money(symbol, r.amount) +
                                    " · " + frequencyLabel(r.frequency) +
                                    when (state) {
                                        RecurringRules.State.ENDED -> " · ended"
                                        RecurringRules.State.PAUSED -> " · paused · next " + Fmt.date(r.nextDue)
                                        RecurringRules.State.ACTIVE -> " · next " + Fmt.date(r.nextDue)
                                    } +
                                    (r.endDate?.let { " · until " + Fmt.date(it) } ?: "")
                            )
                        },
                        trailingContent = {
                            Switch(
                                checked = state == RecurringRules.State.ACTIVE,
                                enabled = state != RecurringRules.State.ENDED,
                                onCheckedChange = { on ->
                                    if (!on) vm.setRecurringActive(r, false)
                                    else if (RecurringRules.missedCount(r, System.currentTimeMillis()) > 0) resuming = r
                                    else vm.setRecurringActive(r, true)
                                }
                            )
                        },
                        modifier = Modifier.clickable { editing = r }
                    )
                }
            }
        }
    }

    if (creating) {
        RecurringDialog(
            initial = null,
            accounts = accounts,
            categories = categories,
            onDismiss = { creating = false },
            onSave = { vm.saveRecurring(it) { ok -> if (ok) creating = false } },
            onDelete = null
        )
    }
    editing?.let { r ->
        RecurringDialog(
            initial = r,
            accounts = accounts,
            categories = categories,
            onDismiss = { editing = null },
            onSave = { vm.saveRecurring(it) { ok -> if (ok) editing = null } },
            onDelete = {
                deleting = r
                editing = null
            }
        )
    }
    resuming?.let { r ->
        val missed = RecurringRules.missedCount(r, System.currentTimeMillis())
        AlertDialog(
            onDismissRequest = { resuming = null },
            title = { Text("Resume \"${r.title}\"?") },
            text = {
                Text(
                    "$missed occurrence(s) came due while it was paused. Post them now as transactions, or skip them and continue from the next date?"
                )
            },
            confirmButton = { TextButton(onClick = { resuming = null; vm.setRecurringActive(r, true, skipMissed = false) }) { Text("Post missed") } },
            dismissButton = { TextButton(onClick = { resuming = null; vm.setRecurringActive(r, true, skipMissed = true) }) { Text("Skip them") } }
        )
    }
    deleting?.let { r ->
        ConfirmDialog(
            title = "Delete \"${r.title}\"?",
            text = "Transactions it already created will stay.",
            confirm = "Delete",
            onConfirm = {
                vm.deleteRecurring(r)
                deleting = null
            },
            onDismiss = { deleting = null }
        )
    }
}

@Composable
private fun RecurringDialog(
    initial: Recurring?,
    accounts: List<Account>,
    categories: List<Category>,
    onDismiss: () -> Unit,
    onSave: (Recurring) -> Unit,
    onDelete: (() -> Unit)?
) {
    var title by remember { mutableStateOf(initial?.title ?: "") }
    var amountText by remember { mutableStateOf(initial?.let { Fmt.plain(it.amount) } ?: "") }
    var isIncome by remember { mutableStateOf(initial?.isIncome ?: false) }
    var accountId by remember { mutableStateOf(initial?.accountId ?: accounts.firstOrNull()?.id ?: -1L) }
    var categoryId by remember { mutableStateOf(initial?.categoryId ?: -1L) }
    var frequency by remember { mutableStateOf(initial?.frequency ?: "MONTHLY") }
    var nextDue by remember { mutableStateOf(initial?.nextDue ?: System.currentTimeMillis()) }
    var hasEnd by remember { mutableStateOf(initial?.endDate != null) }
    var endDate by remember { mutableStateOf(initial?.endDate ?: (System.currentTimeMillis() + 365L * 86_400_000L)) }

    val visible = categories.filter { it.isIncome == isIncome }
    val effectiveCategory = visible.firstOrNull { it.id == categoryId }?.id ?: visible.firstOrNull()?.id
    val amount = amountText.toDoubleOrNull() ?: 0.0
    val canSave = title.isNotBlank() && amount > 0.0 && effectiveCategory != null &&
        accounts.any { it.id == accountId }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "New recurring entry" else "Edit recurring entry") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Title (e.g. Rent, Netflix)") },
                    singleLine = true
                )
                OutlinedTextField(
                    value = amountText,
                    onValueChange = { v ->
                        if (v.count { it == '.' } <= 1 && v.all { it.isDigit() || it == '.' }) amountText = v
                    },
                    label = { Text("Amount") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = !isIncome, onClick = { isIncome = false }, label = { Text("Expense") })
                    FilterChip(selected = isIncome, onClick = { isIncome = true }, label = { Text("Income") })
                }
                Text("Category", style = MaterialTheme.typography.labelLarge)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    visible.forEach { c ->
                        FilterChip(
                            selected = c.id == effectiveCategory,
                            onClick = { categoryId = c.id },
                            label = { Text(c.name) }
                        )
                    }
                }
                Text("Account", style = MaterialTheme.typography.labelLarge)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    accounts.forEach { a ->
                        FilterChip(
                            selected = a.id == accountId,
                            onClick = { accountId = a.id },
                            label = { Text(a.name) }
                        )
                    }
                }
                Text("Repeats", style = MaterialTheme.typography.labelLarge)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Frequencies.forEach { (key, label) ->
                        FilterChip(
                            selected = frequency == key,
                            onClick = { frequency = key },
                            label = { Text(label) }
                        )
                    }
                }
                Text(if (initial == null) "Start date" else "Next date", style = MaterialTheme.typography.labelLarge)
                DateField(millis = nextDue, onChange = { nextDue = it })
                Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    Text("Ends on", style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
                    Switch(checked = hasEnd, onCheckedChange = { hasEnd = it })
                }
                if (hasEnd) DateField(millis = endDate, onChange = { endDate = it })
                if (initial != null) Text(
                    "Changing the next date or how often it repeats starts the schedule again from that date.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (onDelete != null) {
                    TextButton(onClick = onDelete) { Text("Delete this entry") }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = canSave,
                onClick = {
                    onSave(
                        Recurring(
                            id = initial?.id ?: 0L,
                            title = title.trim(),
                            amount = amount,
                            isIncome = isIncome,
                            accountId = accountId,
                            categoryId = effectiveCategory!!,
                            frequency = frequency,
                            nextDue = nextDue,
                            active = initial?.active ?: true,
                            startDate = initial?.startDate ?: 0L,
                            endDate = if (hasEnd) endDate else null
                        )
                    )
                }
            ) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
