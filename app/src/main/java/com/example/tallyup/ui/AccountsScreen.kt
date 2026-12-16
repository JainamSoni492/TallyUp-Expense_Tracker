@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class, androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.example.tallyup.ui

import androidx.compose.material3.IconButton
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.tallyup.data.Account
import com.example.tallyup.util.Fmt
import com.example.tallyup.util.Ledger
import com.example.tallyup.util.Money

/** How many transactions are previewed under the cards for the selected account. */
private const val PREVIEW_COUNT = 5

/**
 * The Accounts tab: every account as a horizontally swipeable card (plus a trailing "add" card).
 * The activity list underneath follows whichever card is in front. Tapping a card opens that
 * account's detail screen.
 */
@Composable
fun AccountsScreen(
    vm: MainViewModel,
    onOpenAccount: (Long) -> Unit,
    onOpenTxn: (Long) -> Unit
) {
    val accounts by vm.accounts.collectAsStateWithLifecycle()
    val balances by vm.balances.collectAsStateWithLifecycle()
    val txns by vm.transactions.collectAsStateWithLifecycle()
    val categories by vm.categories.collectAsStateWithLifecycle()
    val symbol by vm.currency.collectAsStateWithLifecycle()

    var creating by remember { mutableStateOf(false) }
    var ordering by remember { mutableStateOf(false) }
    // Account count expected once a just-saved account arrives from the database; then swipe to it.
    var pendingCount by remember { mutableStateOf<Int?>(null) }
    val total = Money.sum(accounts.map { balances[it.id] ?: 0.0 })
    val catMap = remember(categories) { categories.associateBy { it.id } }
    val accMap = remember(accounts) { accounts.associateBy { it.id } }

    // One extra page at the end holds the "Add account" card.
    val pagerState = rememberPagerState(pageCount = { accounts.size + 1 })
    val selected: Account? = accounts.getOrNull(pagerState.currentPage)

    LaunchedEffect(selected?.id) { vm.focusedAccount.value = selected?.id ?: 0L }

    LaunchedEffect(accounts.size, pendingCount) {
        val expected = pendingCount
        if (expected != null && accounts.size >= expected) {
            pagerState.animateScrollToPage(expected - 1)
            pendingCount = null
        }
    }

    val listState = rememberLazyListState()

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 96.dp)
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                ScreenTitle("Accounts", Modifier.weight(1f))
                if (accounts.size > 1) {
                    OutlinedButton(
                        onClick = { ordering = !ordering },
                        shape = CircleShape,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.padding(end = 8.dp).height(36.dp)
                    ) {
                        Icon(Icons.Filled.SwapVert, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (ordering) "Done" else "Order")
                    }
                }
                OutlinedButton(
                    onClick = { creating = true },
                    shape = CircleShape,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.padding(end = 16.dp).height(36.dp)
                ) {
                    Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Add")
                }
            }
        }
        if (accounts.isEmpty()) {
            item {
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    EmptyState(Icons.Filled.AccountBalanceWallet, "No accounts yet.")
                    OutlinedButton(onClick = { creating = true }) { Text("Add an account") }
                }
            }
        } else if (ordering) {
            item {
                Text(
                    "Hold a card, then drag it up or down. Tap Done when finished.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)
                )
            }
            item(key = REORDER_ITEM_KEY) {
                AccountReorderList(accounts, balances, symbol, listState) { vm.setAccountOrder(it) }
            }
        } else {
            item {
                Column(Modifier.padding(horizontal = 20.dp, vertical = 4.dp)) {
                    Text(
                        "TOTAL ACROSS ${accounts.size} ${if (accounts.size == 1) "ACCOUNT" else "ACCOUNTS"}",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        Fmt.money(symbol, total),
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1
                    )
                }
            }
            item {
                Spacer(Modifier.height(12.dp))
                HorizontalPager(
                    state = pagerState,
                    contentPadding = PaddingValues(horizontal = 24.dp),
                    pageSpacing = 12.dp,
                    key = { index -> accounts.getOrNull(index)?.id ?: -1L },
                    modifier = Modifier.fillMaxWidth()
                ) { page ->
                    val account = accounts.getOrNull(page)
                    if (account != null) {
                        AccountCard(
                            account = account,
                            balance = balances[account.id] ?: 0.0,
                            txnCount = txns.count { Ledger.affects(it, account.id) },
                            symbol = symbol,
                            onClick = { onOpenAccount(account.id) },
                            onLongClick = if (accounts.size > 1) ({ ordering = true }) else null
                        )
                    } else {
                        AddAccountCard(onClick = { creating = true })
                    }
                }
                PagerDots(pagerState)
            }
            item {
                if (selected != null) {
                    SectionHeader(
                        title = "Recent · ${selected.name}",
                        actionLabel = "Open",
                        onAction = { onOpenAccount(selected.id) }
                    )
                } else {
                    SectionHeader(title = "New account")
                }
            }
            if (selected != null) {
                val recent = txns.filter { Ledger.affects(it, selected.id) }.take(PREVIEW_COUNT)
                if (recent.isEmpty()) {
                    item { EmptyState(Icons.Filled.AccountBalanceWallet, "No transactions in ${selected.name} yet.") }
                } else {
                    items(recent.size) { i ->
                        val t = recent[i]
                        TxnRow(
                            txn = t,
                            category = catMap[t.categoryId],
                            account = if (t.isTransfer) accMap[t.accountId] else null,
                            symbol = symbol,
                            toAccount = t.transferAccountId?.let { accMap[it] },
                            viewAccountId = selected.id
                        ) { onOpenTxn(t.id) }
                    }
                }
            } else {
                item {
                    Text(
                        "Tap the card to create another account.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)
                    )
                }
            }
        }
    }

    if (creating) {
        AccountDialog(
            initial = null,
            existing = accounts,
            onDismiss = { creating = false },
            onSave = { acc ->
                val before = accounts.size // captured now: the list may already have grown when the callback runs
                vm.saveAccount(acc) { ok ->
                    if (ok) {
                        creating = false
                        pendingCount = before + 1
                    }
                }
            }
        )
    }
}

@Composable
private fun PagerDots(state: PagerState) {
    if (state.pageCount <= 1) return
    Row(
        Modifier.fillMaxWidth().padding(top = 12.dp),
        horizontalArrangement = Arrangement.Center
    ) {
        repeat(state.pageCount) { i ->
            val on = state.currentPage == i
            Box(
                Modifier
                    .padding(horizontal = 3.dp)
                    .size(if (on) 8.dp else 6.dp)
                    .clip(CircleShape)
                    .background(
                        if (on) MaterialTheme.colorScheme.onSurface
                        else MaterialTheme.colorScheme.outlineVariant
                    )
            )
        }
    }
}

/**
 * A bank-card style tile in the account's own colour: icon, name, holder (or type) and balance.
 * [onClick] is null on the detail screen, where the card is just a header.
 */
@Composable
fun AccountCard(
    account: Account,
    balance: Double,
    txnCount: Int,
    symbol: String,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null
) {
    val base = Color(account.color)
    val brush = Brush.linearGradient(listOf(base, lerp(base, Color.Black, 0.38f)))
    val onCard = Color.White
    val subtitle = account.holder.ifBlank {
        accountTypeLabel(account.type) + " · " + txnCount + if (txnCount == 1) " transaction" else " transactions"
    }
    val content: @Composable () -> Unit = {
        Box(Modifier.fillMaxWidth().background(brush)) {
            Column(Modifier.fillMaxWidth().padding(22.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier.size(44.dp).clip(CircleShape).background(onCard.copy(alpha = 0.2f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(AppIcons.get(account.iconKey), contentDescription = null, tint = onCard, modifier = Modifier.size(24.dp))
                    }
                    Spacer(Modifier.weight(1f))
                    Text(
                        accountTypeLabel(account.type).uppercase(),
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp),
                        color = onCard.copy(alpha = 0.85f)
                    )
                }
                Spacer(Modifier.height(14.dp))
                Text(
                    account.name,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = onCard,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = onCard.copy(alpha = 0.8f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(16.dp))
                Text(
                    "BALANCE",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, letterSpacing = 1.4.sp),
                    color = onCard.copy(alpha = 0.75f)
                )
                Text(
                    Fmt.money(symbol, balance),
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.ExtraBold,
                    color = onCard,
                    maxLines = 1
                )
            }
        }
    }
    val shape = RoundedCornerShape(28.dp)
    val size = modifier.fillMaxWidth().heightIn(min = 192.dp)
    if (onClick != null) {
        Surface(
            shape = shape,
            color = base,
            modifier = size.clip(shape).combinedClickable(onClick = onClick, onLongClick = onLongClick)
        ) { content() }
    } else {
        Surface(shape = shape, color = base, modifier = size) { content() }
    }
}

@Composable
private fun AddAccountCard(onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth().height(192.dp)
    ) {
        Column(
            Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(32.dp))
            Spacer(Modifier.height(8.dp))
            Text("Add account", style = MaterialTheme.typography.titleMedium)
        }
    }
}

/**
 * Deleting is only direct for an account nothing links to. Otherwise the linked transactions
 * (including transfers into it) and recurring entries must be moved to another account first;
 * they are never deleted with the account. [onDone] fires on cancel and success; [onDeleted] only on success.
 */
@Composable
fun DeleteAccountFlow(
    vm: MainViewModel,
    account: Account,
    others: List<Account>,
    onDone: () -> Unit,
    onDeleted: () -> Unit = {}
) {
    val usage by produceState<Pair<Int, Int>?>(null, account.id) { value = vm.accountUsage(account.id) }
    val txns by vm.transactions.collectAsStateWithLifecycle()
    val moves by vm.moves.collectAsStateWithLifecycle()
    val symbol by vm.currency.collectAsStateWithLifecycle()
    var target by remember { mutableStateOf<Long?>(null) }
    var busy by remember { mutableStateOf(false) }
    val u = usage ?: return
    val linked = u.first + u.second
    fun recurringText(n: Int) = "$n recurring entr${if (n == 1) "y" else "ies"}"

    if (linked == 0) {
        ConfirmDialog(
            title = "Delete ${account.name}?",
            text = "This account has no transactions.",
            confirm = "Delete",
            onConfirm = { vm.deleteAccount(account, null) { ok -> if (ok) onDeleted(); onDone() } },
            onDismiss = onDone
        )
    } else if (others.isEmpty()) {
        AlertDialog(
            onDismissRequest = onDone,
            title = { Text("Can't delete ${account.name}") },
            text = {
                Text(
                    "It has ${u.first} transaction(s) and ${recurringText(u.second)}. " +
                        "Create another account first so they can be moved there."
                )
            },
            confirmButton = { TextButton(onClick = onDone) { Text("OK") } }
        )
    } else {
        val targetAccount = others.firstOrNull { it.id == target }
        AlertDialog(
            onDismissRequest = { if (!busy) onDone() },
            title = { Text("Move transactions before deleting") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        "${account.name} has ${u.first} transaction(s) and ${recurringText(u.second)}. " +
                            "Choose the account they should move to. Nothing is deleted."
                    )
                    others.forEach { o ->
                        Row(
                            Modifier.fillMaxWidth().clickable { target = o.id },
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(selected = target == o.id, onClick = { target = o.id })
                            Text(o.name)
                        }
                    }
                    if (targetAccount != null) {
                        val before = Ledger.balance(targetAccount, txns, moves)
                        val after = Ledger.balanceAfterMerge(targetAccount, account.id, txns, moves)
                        Text(
                            "${targetAccount.name} balance: ${Fmt.money(symbol, before)} → ${Fmt.money(symbol, after)}. " +
                                "${account.name}'s starting balance is not carried over.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = target != null && !busy,
                    onClick = {
                        busy = true
                        vm.deleteAccount(account, target) { ok ->
                            if (ok) {
                                onDeleted()
                                onDone()
                            } else {
                                busy = false
                            }
                        }
                    }
                ) { Text("Move and delete") }
            },
            dismissButton = { TextButton(onClick = onDone, enabled = !busy) { Text("Cancel") } }
        )
    }
}

/** Create ([initial] null) or edit an account. Names are unique, case-insensitively. */
@Composable
fun AccountDialog(
    initial: Account?,
    existing: List<Account>,
    onDismiss: () -> Unit,
    onSave: (Account) -> Unit
) {
    var name by remember { mutableStateOf(initial?.name ?: "") }
    var holder by remember { mutableStateOf(initial?.holder ?: "") }
    var type by remember { mutableStateOf(initial?.type ?: "BANK") }
    var color by remember { mutableStateOf(initial?.color ?: Palette.colors.first()) }
    var balance by remember { mutableStateOf(initial?.let { Fmt.plain(it.initialBalance) } ?: "0") }
    var attempted by remember { mutableStateOf(false) }
    val trimmed = name.trim()
    val nameError: String? = when {
        trimmed.isEmpty() -> "Enter a name"
        existing.any { it.id != initial?.id && it.name.equals(trimmed, ignoreCase = true) } -> "You already have an account with this name"
        else -> null
    }
    val parsedBalance = Money.parse(balance)
    val balanceError: String? = when {
        parsedBalance == null -> "Enter a number, e.g. 0 or 1500.50"
        parsedBalance.abs() > Money.MAX -> "That amount is too large"
        else -> null
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "New account" else "Edit account") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { if (it.length <= 40) name = it },
                    label = { Text("Name") },
                    singleLine = true,
                    isError = attempted && nameError != null,
                    supportingText = { if (attempted && nameError != null) Text(nameError) }
                )
                OutlinedTextField(
                    value = holder,
                    onValueChange = { if (it.length <= 40) holder = it },
                    label = { Text("Account holder or note (optional)") },
                    singleLine = true
                )
                Text("Type", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AccountTypes.forEach { (key, label, _) ->
                        FilterChip(
                            selected = type == key,
                            onClick = { type = key },
                            label = { Text(label) }
                        )
                    }
                }
                OutlinedTextField(
                    value = balance,
                    onValueChange = { v ->
                        if (v.matches(Regex("-?\\d*\\.?\\d*"))) balance = v
                    },
                    label = { Text("Starting balance") },
                    singleLine = true,
                    isError = attempted && balanceError != null,
                    supportingText = { if (attempted && balanceError != null) Text(balanceError) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
                )
                Text("Colour", style = MaterialTheme.typography.labelLarge)
                ColorPicker(selected = color, onSelect = { color = it })
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    attempted = true
                    if (nameError == null && balanceError == null) {
                        onSave(
                            Account(
                                id = initial?.id ?: 0L,
                                name = trimmed,
                                type = type,
                                color = color,
                                iconKey = accountTypeIcon(type),
                                initialBalance = parsedBalance!!.toDouble(),
                                holder = holder.trim()
                            )
                        )
                    }
                }
            ) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
