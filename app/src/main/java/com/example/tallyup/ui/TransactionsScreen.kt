@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.example.tallyup.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.Receipt
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.DateRangePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDateRangePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.tallyup.util.Fmt
import com.example.tallyup.util.Ledger
import com.example.tallyup.util.Money

private val SortShort = listOf("Newest", "Oldest", "Highest", "Lowest")
private val SortLong = listOf("Newest first", "Oldest first", "Highest amount", "Lowest amount")

@Composable
fun TransactionsScreen(vm: MainViewModel, onOpenTxn: (Long) -> Unit) {
    val period by vm.period.collectAsStateWithLifecycle()
    val offset by vm.offset.collectAsStateWithLifecycle()
    val range by vm.range.collectAsStateWithLifecycle()
    val customRange by vm.customRange.collectAsStateWithLifecycle()
    val items by vm.listItems.collectAsStateWithLifecycle()
    val allTxns by vm.transactions.collectAsStateWithLifecycle()
    val query by vm.query.collectAsStateWithLifecycle()
    val filter by vm.typeFilter.collectAsStateWithLifecycle()
    val categoryFilter by vm.categoryFilter.collectAsStateWithLifecycle()
    val sort by vm.sort.collectAsStateWithLifecycle()
    val categories by vm.categories.collectAsStateWithLifecycle()
    val accounts by vm.accounts.collectAsStateWithLifecycle()
    val symbol by vm.currency.collectAsStateWithLifecycle()

    var showFilters by remember { mutableStateOf(false) }
    var sortOpen by remember { mutableStateOf(false) }

    val catMap = remember(categories) { categories.associateBy { it.id } }
    val accMap = remember(accounts) { accounts.associateBy { it.id } }
    val groupByDay = sort <= 1
    val grouped = remember(items, groupByDay) {
        if (groupByDay) items.groupBy { Fmt.toLocalDate(it.date) } else emptyMap()
    }
    // Transfers are listed but never counted as income or expense.
    val income = Ledger.income(items)
    val expense = Ledger.expense(items)
    val filtersActive = filter != 0 || categoryFilter != 0L || customRange != null || query.isNotBlank()
    val sheetFiltersActive = categoryFilter != 0L || customRange != null

    Column(Modifier.fillMaxSize()) {
        Text(
            "Search",
            style = MaterialTheme.typography.headlineMedium,
            modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 8.dp)
        )
        if (customRange == null) {
            PeriodBar(
                period = period,
                label = range.label,
                canGoNext = offset < 0,
                onPeriod = { vm.setPeriod(it) },
                onPrev = { vm.offset.value = offset - 1 },
                onNext = { vm.offset.value = offset + 1 }
            )
        } else {
            Row(Modifier.padding(horizontal = 16.dp)) {
                FilterChip(
                    selected = true,
                    onClick = { vm.customRange.value = null },
                    label = { Text(customRange?.label ?: "") },
                    trailingIcon = { Icon(Icons.Filled.Close, contentDescription = "Clear date range", modifier = Modifier.size(18.dp)) },
                    shape = CircleShape
                )
            }
        }
        OutlinedTextField(
            value = query,
            onValueChange = { vm.query.value = it },
            placeholder = { Text("Search title, note, category or account") },
            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
            trailingIcon = {
                if (query.isNotEmpty()) {
                    IconButton(onClick = { vm.query.value = "" }) {
                        Icon(Icons.Filled.Close, contentDescription = "Clear search")
                    }
                }
            },
            singleLine = true,
            shape = CircleShape,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)
        )
        Spacer(Modifier.height(4.dp))
        SummaryStrip(income = income, expense = expense, symbol = symbol)
        Row(
            Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp, top = 12.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                if (items.size == 1) "1 transaction" else "${items.size} transactions",
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f)
            )
            Box {
                OutlinedButton(
                    onClick = { sortOpen = true },
                    shape = CircleShape,
                    contentPadding = PaddingValues(horizontal = 14.dp),
                    modifier = Modifier.height(36.dp)
                ) {
                    Icon(Icons.AutoMirrored.Filled.Sort, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.size(6.dp))
                    Text(SortShort[sort])
                }
                DropdownMenu(expanded = sortOpen, onDismissRequest = { sortOpen = false }) {
                    SortLong.forEachIndexed { i, label ->
                        DropdownMenuItem(
                            text = { Text(label) },
                            onClick = { vm.sort.value = i; sortOpen = false },
                            trailingIcon = if (i == sort) ({ Text("✓") }) else null
                        )
                    }
                }
            }
            FilledTonalIconButton(onClick = { showFilters = true }) {
                BadgedBox(badge = { if (sheetFiltersActive) Badge() }) {
                    Icon(Icons.Filled.FilterList, contentDescription = "Filters")
                }
            }
        }
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            listOf("All", "Expense", "Income", "Transfer").forEachIndexed { i, label ->
                FilterChip(
                    selected = filter == i,
                    onClick = { vm.typeFilter.value = i },
                    shape = CircleShape,
                    label = { Text(label) }
                )
            }
            Spacer(Modifier.weight(1f))
            if (filtersActive) TextButton(onClick = { vm.clearFilters() }) { Text("Clear filters") }
        }

        when {
            items.isEmpty() && allTxns.isEmpty() ->
                EmptyState(Icons.Filled.Receipt, "No transactions yet.\nTap + to add your first one.")
            items.isEmpty() && filtersActive -> Column(
                Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                EmptyState(Icons.Filled.SearchOff, "No transactions match your search or filters.")
                OutlinedButton(onClick = { vm.clearFilters() }) { Text("Clear filters") }
            }
            items.isEmpty() -> EmptyState(Icons.Filled.Receipt, "Nothing here for this period.")
            else -> LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 96.dp)
            ) {
                if (groupByDay) {
                    grouped.forEach { (day, list) ->
                        item(key = "h$day") {
                            val net = Money.sum(list.filter { !it.isTransfer }.map { if (it.isIncome) it.amount else -it.amount })
                            Row(
                                Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    Fmt.dayHeader(day),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    Fmt.money(symbol, net),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        items(list, key = { it.id }) { t ->
                            TxnRow(
                                t, catMap[t.categoryId], accMap[t.accountId], symbol, showDay = false,
                                toAccount = t.transferAccountId?.let { accMap[it] }
                            ) { onOpenTxn(t.id) }
                        }
                    }
                } else {
                    items(items, key = { it.id }) { t ->
                        TxnRow(
                            t, catMap[t.categoryId], accMap[t.accountId], symbol, showDay = true,
                            toAccount = t.transferAccountId?.let { accMap[it] }
                        ) { onOpenTxn(t.id) }
                    }
                }
            }
        }
    }

    if (showFilters) {
        FilterSheet(vm = vm, onDismiss = { showFilters = false })
    }
}

@Composable
private fun FilterSheet(vm: MainViewModel, onDismiss: () -> Unit) {
    val categories by vm.categories.collectAsStateWithLifecycle()
    val categoryFilter by vm.categoryFilter.collectAsStateWithLifecycle()
    val customRange by vm.customRange.collectAsStateWithLifecycle()
    var pickRange by remember { mutableStateOf(false) }
    val isAllTime = customRange == ALL_TIME
    val isCustom = customRange != null && !isAllTime

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("Filters", style = MaterialTheme.typography.titleLarge)

            Text("Category", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = categoryFilter == 0L,
                    onClick = { vm.categoryFilter.value = 0L },
                    label = { Text("All") },
                    shape = CircleShape
                )
                categories.forEach { c ->
                    FilterChip(
                        selected = categoryFilter == c.id,
                        onClick = { vm.categoryFilter.value = c.id },
                        label = { Text(c.name) },
                        shape = CircleShape,
                        leadingIcon = {
                            Icon(
                                AppIcons.get(c.iconKey),
                                contentDescription = null,
                                tint = Color(c.color),
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    )
                }
            }

            Text("Date range", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = customRange == null,
                    onClick = { vm.customRange.value = null },
                    label = { Text("Period selector") },
                    shape = CircleShape
                )
                FilterChip(
                    selected = isAllTime,
                    onClick = { vm.customRange.value = ALL_TIME },
                    label = { Text("All time") },
                    shape = CircleShape
                )
                FilterChip(
                    selected = isCustom,
                    onClick = { pickRange = true },
                    label = { Text(if (isCustom) customRange?.label ?: "Custom" else "Custom range…") },
                    shape = CircleShape
                )
            }

            Row(
                Modifier.fillMaxWidth().padding(top = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = { vm.clearFilters() },
                    shape = CircleShape,
                    modifier = Modifier.weight(1f)
                ) { Text("Clear all") }
                Button(onClick = onDismiss, shape = CircleShape, modifier = Modifier.weight(1f)) { Text("Done") }
            }
        }
    }

    if (pickRange) {
        val state = rememberDateRangePickerState()
        DatePickerDialog(
            onDismissRequest = { pickRange = false },
            confirmButton = {
                TextButton(
                    enabled = state.selectedStartDateMillis != null,
                    onClick = {
                        val s = state.selectedStartDateMillis
                        if (s != null) {
                            vm.customRange.value = Fmt.rangeFromPicker(s, state.selectedEndDateMillis ?: s)
                        }
                        pickRange = false
                    }
                ) { Text("Apply") }
            },
            dismissButton = { TextButton(onClick = { pickRange = false }) { Text("Cancel") } }
        ) {
            DateRangePicker(state = state, modifier = Modifier.height(500.dp))
        }
    }
}
