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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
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
import com.example.tallyup.data.Loan
import com.example.tallyup.util.Fmt
import com.example.tallyup.util.LoanMath
import java.time.LocalDate

private val OverdueColor = Color(0xFFE5484D)

private fun statusLabel(v: LoanMath.View): String = when (v.status) {
    LoanMath.Status.PAID -> "Paid"
    LoanMath.Status.OVERDUE -> {
        val late = -(v.daysToDue ?: 0L)
        "Overdue by $late " + if (late == 1L) "day" else "days"
    }
    LoanMath.Status.PARTIAL -> "Part paid" + dueSuffix(v)
    LoanMath.Status.OPEN -> "Open" + dueSuffix(v)
}

private fun dueSuffix(v: LoanMath.View): String = when (val d = v.daysToDue) {
    null -> ""
    0L -> " · due today"
    1L -> " · due tomorrow"
    else -> " · due in $d days"
}

@Composable
private fun statusColor(v: LoanMath.View): Color = when (v.status) {
    LoanMath.Status.OVERDUE -> OverdueColor
    LoanMath.Status.PAID -> IncomeColor
    else -> MaterialTheme.colorScheme.onSurfaceVariant
}

@Composable
fun LoansScreen(vm: MainViewModel, onBack: () -> Unit, onOpen: (Long) -> Unit) {
    val tools by vm.tools.collectAsStateWithLifecycle()
    val accounts by vm.accounts.collectAsStateWithLifecycle()
    val symbol by vm.currency.collectAsStateWithLifecycle()
    var filter by remember { mutableStateOf(0) } // 0 open, 1 lent, 2 borrowed, 3 paid
    var creating by remember { mutableStateOf(false) }

    val views = remember(tools.loans, tools.payments) { LoanMath.views(tools.loans, tools.payments, LocalDate.now()) }
    val summary = remember(views) { LoanMath.summary(views) }
    val shown = remember(views, filter) {
        when (filter) {
            1 -> views.filter { it.loan.isLent && it.status != LoanMath.Status.PAID }
            2 -> views.filter { !it.loan.isLent && it.status != LoanMath.Status.PAID }
            3 -> views.filter { it.status == LoanMath.Status.PAID }
            else -> views.filter { it.status != LoanMath.Status.PAID }
        }
    }

    ToolScaffold("Loans", onBack, onAdd = { creating = true }, addLabel = "Add loan") {
        LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 96.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                ToolCard {
                    Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        LabelValueRow("Owed to you", Fmt.money(symbol, summary.owedToMe), IncomeColor)
                        LabelValueRow("You owe", Fmt.money(symbol, summary.iOwe), ExpenseColor)
                        if (summary.overdue.isNotEmpty()) {
                            Text("${summary.overdue.size} overdue", color = OverdueColor, fontWeight = FontWeight.SemiBold)
                        }
                        summary.dueSoon.take(3).forEach { v ->
                            Muted("Due soon: " + tools.personName(v.loan.personId) + " · " + Fmt.money(symbol, v.outstanding) + dueSuffix(v))
                        }
                        Muted("Loans are kept apart from income and expenses. They only move an account balance if you pick an account.")
                    }
                }
            }
            item {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("Open", "Lent", "Borrowed", "Paid").forEachIndexed { i, label ->
                        FilterChip(selected = filter == i, onClick = { filter = i }, label = { Text(label) })
                    }
                }
            }
            if (shown.isEmpty()) {
                item { EmptyState(Icons.Filled.Payments, if (views.isEmpty()) "No loans yet.\nTap + to record money you lent or borrowed." else "Nothing here.") }
            }
            items(shown, key = { it.loan.id }) { v ->
                ToolCard(onClick = { onOpen(v.loan.id) }) {
                    Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        IconBadge(ToolIcons.loans, if (v.loan.isLent) IncomeColor else ExpenseColor)
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text(tools.personName(v.loan.personId), style = MaterialTheme.typography.titleMedium)
                            Text(
                                (if (v.loan.isLent) "You lent · " else "You borrowed · ") + statusLabel(v),
                                style = MaterialTheme.typography.bodySmall, color = statusColor(v)
                            )
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(Fmt.money(symbol, if (v.status == LoanMath.Status.PAID) v.loan.principal else v.outstanding), fontWeight = FontWeight.SemiBold)
                            if (v.status == LoanMath.Status.PARTIAL) Muted("of " + Fmt.money(symbol, v.loan.principal))
                        }
                    }
                }
            }
        }
    }

    if (creating) {
        LoanDialog(
            initial = null, accounts = accounts, peopleNames = tools.people.filter { !it.isSelf }.map { it.name }, paid = 0.0,
            onDismiss = { creating = false },
            onSave = { loan, name -> vm.saveLoan(loan, name) { ok -> if (ok) creating = false } }
        )
    }
}

@Composable
internal fun LoanDialog(
    initial: Loan?,
    accounts: List<Account>,
    peopleNames: List<String>,
    paid: Double,
    onDismiss: () -> Unit,
    onSave: (Loan, String) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var lent by remember { mutableStateOf(initial?.isLent ?: true) }
    var amountText by remember { mutableStateOf(initial?.let { Fmt.plain(it.principal) } ?: "") }
    var date by remember { mutableStateOf(initial?.date ?: System.currentTimeMillis()) }
    var hasDue by remember { mutableStateOf(initial?.dueDate != null) }
    var due by remember { mutableStateOf(initial?.dueDate ?: (System.currentTimeMillis() + 30L * 86_400_000L)) }
    var accountId by remember { mutableStateOf(initial?.accountId) }
    var note by remember { mutableStateOf(initial?.note ?: "") }
    val amount = parseAmount(amountText)
    val canSave = name.isNotBlank() && amount != null && amount > 0.0
    val locked = initial != null && paid > 0.0

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "New loan" else "Edit loan") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (initial == null) {
                    OutlinedTextField(value = name, onValueChange = { name = it.take(40) }, label = { Text("Person") }, singleLine = true)
                    if (peopleNames.isNotEmpty()) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            peopleNames.forEach { n -> FilterChip(selected = name.equals(n, true), onClick = { name = n }, label = { Text(n) }) }
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = lent, enabled = !locked, onClick = { lent = true }, label = { Text("I lent") })
                    FilterChip(selected = !lent, enabled = !locked, onClick = { lent = false }, label = { Text("I borrowed") })
                }
                AmountField(amountText, { amountText = it }, "Amount")
                if (paid > 0.0) Muted("Already repaid ${Fmt.plain(paid)}. The amount can't go below that.")
                Text("Date", style = MaterialTheme.typography.labelLarge)
                DateField(date, { date = it })
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Due date", style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
                    Switch(checked = hasDue, onCheckedChange = { hasDue = it })
                }
                if (hasDue) DateField(due, { due = it })
                Text("Account (optional)", style = MaterialTheme.typography.labelLarge)
                AccountChips(accounts, accountId, allowNone = true) { accountId = it }
                Muted(
                    if (accountId == null) "No account: only the loan is recorded, no balance changes."
                    else if (lent) "The amount leaves this account once." else "The amount is added to this account once."
                )
                OutlinedTextField(value = note, onValueChange = { note = it.take(200) }, label = { Text("Note (optional)") })
            }
        },
        confirmButton = {
            TextButton(
                enabled = canSave || (initial != null && amount != null && amount > 0.0),
                onClick = {
                    onSave(
                        Loan(
                            id = initial?.id ?: 0L, uid = initial?.uid ?: "", personId = initial?.personId ?: 0L, isLent = lent,
                            principal = amount!!, date = date, dueDate = if (hasDue) due else null, note = note, accountId = accountId
                        ),
                        name
                    )
                }
            ) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
fun LoanDetailScreen(vm: MainViewModel, id: Long, onBack: () -> Unit) {
    val tools by vm.tools.collectAsStateWithLifecycle()
    val accounts by vm.accounts.collectAsStateWithLifecycle()
    val symbol by vm.currency.collectAsStateWithLifecycle()
    val loan = tools.loans.firstOrNull { it.id == id }
    var paying by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    var deletingPayment by remember { mutableStateOf<Long?>(null) }

    if (loan == null) {
        ToolScaffold("Loan", onBack) { EmptyState(Icons.Filled.Payments, "This loan no longer exists.") }
        return
    }
    val view = remember(loan, tools.payments) { LoanMath.view(loan, tools.payments, LocalDate.now()) }
    val payments = remember(loan, tools.payments) { tools.payments.filter { it.loanId == loan.id } }
    val accName = { aid: Long? -> accounts.firstOrNull { it.id == aid }?.name }

    ToolScaffold(tools.personName(loan.personId), onBack) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            ToolCard {
                Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(if (loan.isLent) "YOU LENT" else "YOU BORROWED", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(Fmt.money(symbol, view.outstanding) + " outstanding", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    ProgressLine(if (loan.principal <= 0) 0f else (view.paid / loan.principal).toFloat(), if (loan.isLent) IncomeColor else ExpenseColor)
                    LabelValueRow("Original amount", Fmt.money(symbol, loan.principal))
                    LabelValueRow("Repaid", Fmt.money(symbol, view.paid))
                    LabelValueRow("Lent on", Fmt.date(loan.date))
                    loan.dueDate?.let { LabelValueRow("Due", Fmt.date(it)) }
                    Text(statusLabel(view), color = statusColor(view), fontWeight = FontWeight.SemiBold)
                    accName(loan.accountId)?.let { Muted((if (loan.isLent) "Left " else "Went into ") + it + " when recorded") }
                    if (loan.note.isNotBlank()) Muted(loan.note)
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                Button(enabled = view.outstanding > 0.0, onClick = { paying = true }, modifier = Modifier.weight(1f)) { Text("Record repayment") }
                OutlinedButton(onClick = { editing = true }, modifier = Modifier.weight(1f)) { Text("Edit") }
            }
            SectionTitle("Repayments")
            if (payments.isEmpty()) Muted("No repayments yet.", Modifier.padding(horizontal = 20.dp))
            payments.forEach { p ->
                ToolCard {
                    Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(Fmt.money(symbol, p.amount), fontWeight = FontWeight.SemiBold)
                            Muted(Fmt.date(p.date) + (accName(p.accountId)?.let { " · $it" } ?: "") + (if (p.note.isNotBlank()) " · ${p.note}" else ""))
                        }
                        IconButton(onClick = { deletingPayment = p.id }) { Icon(Icons.Filled.Delete, contentDescription = "Delete repayment") }
                    }
                }
            }
            OutlinedButton(onClick = { deleting = true }, modifier = Modifier.fillMaxWidth()) {
                Text("Delete loan", color = MaterialTheme.colorScheme.error)
            }
            Spacer(Modifier.padding(bottom = 24.dp))
        }
    }

    if (paying) {
        RepaymentDialog(
            outstanding = view.outstanding, accounts = accounts, defaultAccount = loan.accountId, lent = loan.isLent,
            onDismiss = { paying = false },
            onSave = { amount, date, acc, note -> vm.addLoanPayment(loan.id, amount, date, acc, note) { ok -> if (ok) paying = false } }
        )
    }
    if (editing) {
        LoanDialog(
            initial = loan, accounts = accounts, peopleNames = emptyList(), paid = view.paid,
            onDismiss = { editing = false },
            onSave = { l, _ -> vm.saveLoan(l, tools.personName(loan.personId)) { ok -> if (ok) editing = false } }
        )
    }
    if (deleting) {
        ConfirmDialog(
            title = "Delete this loan?",
            text = "The loan and its ${payments.size} repayment(s) are removed, and any account balance change they made is reversed.",
            confirm = "Delete",
            onConfirm = { deleting = false; vm.deleteLoan(loan.id) { ok -> if (ok) onBack() } },
            onDismiss = { deleting = false }
        )
    }
    deletingPayment?.let { pid ->
        ConfirmDialog(
            title = "Remove this repayment?",
            text = "The outstanding balance goes back up, and any account balance change it made is reversed.",
            confirm = "Remove",
            onConfirm = { deletingPayment = null; vm.deleteLoanPayment(pid) },
            onDismiss = { deletingPayment = null }
        )
    }
}

@Composable
private fun RepaymentDialog(
    outstanding: Double,
    accounts: List<Account>,
    defaultAccount: Long?,
    lent: Boolean,
    onDismiss: () -> Unit,
    onSave: (Double, Long, Long?, String) -> Unit
) {
    var amountText by remember { mutableStateOf(Fmt.plain(outstanding)) }
    var date by remember { mutableStateOf(System.currentTimeMillis()) }
    var accountId by remember { mutableStateOf(defaultAccount) }
    var note by remember { mutableStateOf("") }
    val amount = parseAmount(amountText)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Record repayment") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                AmountField(amountText, { amountText = it }, "Amount (up to ${Fmt.plain(outstanding)})")
                DateField(date, { date = it })
                Text("Account (optional)", style = MaterialTheme.typography.labelLarge)
                AccountChips(accounts, accountId, allowNone = true) { accountId = it }
                Muted(
                    if (accountId == null) "No account: the loan balance changes, no account balance does."
                    else if (lent) "The amount is added to this account once." else "The amount leaves this account once."
                )
                OutlinedTextField(value = note, onValueChange = { note = it.take(200) }, label = { Text("Note (optional)") })
            }
        },
        confirmButton = { TextButton(enabled = amount != null && amount > 0.0, onClick = { onSave(amount!!, date, accountId, note) }) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
