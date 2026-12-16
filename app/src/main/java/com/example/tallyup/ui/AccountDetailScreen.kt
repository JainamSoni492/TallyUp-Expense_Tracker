@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.example.tallyup.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Receipt
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.tallyup.util.Fmt
import com.example.tallyup.util.Ledger
import com.example.tallyup.util.Money

private val HistoryFilters = listOf("All", "Income", "Expense", "Transfers")

/**
 * One account: its balance card and only the transactions that affect it, i.e. its own income and
 * expenses plus transfers going out of it or coming into it. The chips filter that history.
 */
@Composable
fun AccountDetailScreen(
    vm: MainViewModel,
    accountId: Long,
    onBack: () -> Unit,
    onOpenTxn: (Long) -> Unit,
    onAddTxn: (Long) -> Unit
) {
    val accounts by vm.accounts.collectAsStateWithLifecycle()
    val balances by vm.balances.collectAsStateWithLifecycle()
    val allMoves by vm.moves.collectAsStateWithLifecycle()
    val accountMoves = remember(allMoves, accountId) { allMoves.filter { it.accountId == accountId } }
    val categories by vm.categories.collectAsStateWithLifecycle()
    val symbol by vm.currency.collectAsStateWithLifecycle()
    val history by remember(accountId) { vm.accountHistory(accountId) }
        .collectAsStateWithLifecycle(initialValue = emptyList())

    var filter by rememberSaveable { mutableStateOf(0) }
    var editing by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }

    val account = accounts.firstOrNull { it.id == accountId }
    val catMap = remember(categories) { categories.associateBy { it.id } }
    val accMap = remember(accounts) { accounts.associateBy { it.id } }

    val shown = remember(history, filter) {
        when (filter) {
            1 -> history.filter { !it.isTransfer && it.isIncome }
            2 -> history.filter { !it.isTransfer && !it.isIncome }
            3 -> history.filter { it.isTransfer }
            else -> history
        }
    }
    val moneyIn = Money.sum(shown.map { Ledger.effect(it, accountId) }.filter { it > 0 })
    val moneyOut = Money.sum(shown.map { Ledger.effect(it, accountId) }.filter { it < 0 }.map { -it })
    val grouped = remember(shown) { shown.groupBy { Fmt.toLocalDate(it.date) } }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(account?.name ?: "Account") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    if (account != null) {
                        IconButton(onClick = { editing = true }) {
                            Icon(Icons.Filled.Edit, contentDescription = "Edit account")
                        }
                        IconButton(onClick = { deleting = true }) {
                            Icon(Icons.Filled.Delete, contentDescription = "Delete account")
                        }
                    }
                }
            )
        },
        floatingActionButton = {
            if (account != null) {
                ExtendedFloatingActionButton(
                    onClick = { onAddTxn(account.id) },
                    icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                    text = { Text("Add transaction") }
                )
            }
        }
    ) { inner ->
        if (account == null) {
            Box(Modifier.padding(inner).fillMaxSize()) {
                EmptyState(Icons.Filled.Receipt, "This account no longer exists.")
            }
        } else {
            LazyColumn(
                modifier = Modifier.padding(inner).fillMaxSize(),
                contentPadding = PaddingValues(bottom = 112.dp)
            ) {
                item {
                    AccountCard(
                        account = account,
                        balance = balances[account.id] ?: 0.0,
                        txnCount = history.size,
                        symbol = symbol,
                        onClick = null,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                    )
                }
                item {
                    Row(
                        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        HistoryFilters.forEachIndexed { i, label ->
                            FilterChip(
                                selected = filter == i,
                                onClick = { filter = i },
                                shape = CircleShape,
                                label = { Text(label) }
                            )
                        }
                    }
                }
                item {
                    InOutStrip(moneyIn, moneyOut, symbol, Modifier.padding(top = 8.dp, bottom = 4.dp))
                }
                if (accountMoves.isNotEmpty()) {
                    item(key = "moves") {
                        Column(Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) {
                            Text("LOANS, BILLS & SETTLEMENTS", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(
                                "These change the balance above but are not income or expenses.",
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            accountMoves.forEach { m ->
                                Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text(m.label.ifBlank { m.source }, style = MaterialTheme.typography.bodyMedium)
                                        Text(Fmt.date(m.date), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    Text((if (m.amount > 0) "+" else "") + Fmt.money(symbol, m.amount), fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                    }
                }
                if (shown.isEmpty()) {
                    item {
                        EmptyState(
                            Icons.Filled.Receipt,
                            if (history.isEmpty()) "No transactions in this account yet."
                            else "No ${HistoryFilters[filter].lowercase()} in this account."
                        )
                    }
                } else {
                    grouped.forEach { (day, list) ->
                        item(key = "h$day") {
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
                                val net = Money.sum(list.map { Ledger.effect(it, accountId) })
                                Text(
                                    (if (net > 0) "+" else "") + Fmt.money(symbol, net),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        items(list, key = { it.id }) { t ->
                            TxnRow(
                                txn = t,
                                category = catMap[t.categoryId],
                                account = if (t.isTransfer) accMap[t.accountId] else null,
                                symbol = symbol,
                                showDay = false,
                                toAccount = t.transferAccountId?.let { accMap[it] },
                                viewAccountId = accountId
                            ) { onOpenTxn(t.id) }
                        }
                    }
                }
            }
        }
    }

    if (editing && account != null) {
        AccountDialog(
            initial = account,
            existing = accounts,
            onDismiss = { editing = false },
            onSave = { updated -> vm.saveAccount(updated) { ok -> if (ok) editing = false } }
        )
    }
    if (deleting && account != null) {
        DeleteAccountFlow(
            vm = vm,
            account = account,
            others = accounts.filter { it.id != account.id },
            onDone = { deleting = false },
            onDeleted = onBack
        )
    }
}

/** Money in and out of the account for whatever the chips currently show. */
@Composable
private fun InOutStrip(moneyIn: Double, moneyOut: Double, symbol: String, modifier: Modifier = Modifier) {
    @Composable
    fun cell(label: String, value: Double, color: androidx.compose.ui.graphics.Color, m: Modifier) {
        Column(m, horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                label,
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(4.dp))
            Text(
                Fmt.compact(symbol, value),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = color,
                maxLines = 1
            )
        }
    }
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp)
    ) {
        Row(Modifier.padding(vertical = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            cell("MONEY IN", moneyIn, IncomeColor, Modifier.weight(1f))
            Box(Modifier.width(1.dp).height(36.dp).background(MaterialTheme.colorScheme.outlineVariant))
            cell("MONEY OUT", moneyOut, ExpenseColor, Modifier.weight(1f))
        }
    }
}
