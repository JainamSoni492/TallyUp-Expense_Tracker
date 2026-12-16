@file:OptIn(ExperimentalMaterial3Api::class)

package com.example.tallyup.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Receipt
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.tallyup.data.Txn
import com.example.tallyup.util.Fmt

@Composable
fun TxnDetailScreen(
    vm: MainViewModel,
    id: Long,
    onBack: () -> Unit,
    onEdit: (Long) -> Unit,
    onDuplicate: (Long) -> Unit
) {
    val load by remember(id) { vm.observeTxn(id) }
        .collectAsStateWithLifecycle(initialValue = TxnLoad.Loading)
    val categories by vm.categories.collectAsStateWithLifecycle()
    val accounts by vm.accounts.collectAsStateWithLifecycle()
    val symbol by vm.currency.collectAsStateWithLifecycle()
    var confirmDelete by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }

    val txn: Txn? = (load as? TxnLoad.Done)?.txn

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Transaction") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { inner ->
        when {
            load is TxnLoad.Loading -> Box(Modifier.padding(inner).fillMaxSize(), Alignment.Center) {
                CircularProgressIndicator()
            }
            txn == null -> Box(Modifier.padding(inner).fillMaxSize()) {
                EmptyState(Icons.Filled.Receipt, "This transaction no longer exists.")
            }
            else -> {
                val cat = categories.firstOrNull { it.id == txn.categoryId }
                val acc = accounts.firstOrNull { it.id == txn.accountId }
                val toAcc = txn.transferAccountId?.let { id -> accounts.firstOrNull { it.id == id } }
                val tint = when {
                    txn.isTransfer -> MaterialTheme.colorScheme.onSurface
                    txn.isIncome -> IncomeColor
                    else -> ExpenseColor
                }
                Column(
                    Modifier.padding(inner).verticalScroll(rememberScrollState()).padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                        if (txn.isTransfer) {
                            CategoryBadge(
                                Icons.Filled.SwapHoriz,
                                MaterialTheme.colorScheme.onSurfaceVariant,
                                size = 72.dp
                            )
                        } else {
                            CategoryBadge(
                                AppIcons.get(cat?.iconKey ?: "more"),
                                Color(cat?.color ?: 0xFF64748BL),
                                size = 72.dp
                            )
                        }
                        Spacer(Modifier.height(12.dp))
                        Text(
                            (if (txn.isTransfer) "" else if (txn.isIncome) "+" else "-") + Fmt.money(symbol, txn.amount),
                            style = MaterialTheme.typography.displaySmall,
                            fontWeight = FontWeight.Bold,
                            color = tint
                        )
                        Text(
                            txn.title,
                            style = MaterialTheme.typography.titleLarge,
                            textAlign = TextAlign.Center
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(28.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                            if (txn.isTransfer) {
                                DetailRow("Type", "Transfer")
                                DetailRow("From", acc?.name ?: "Deleted account")
                                DetailRow("To", toAcc?.name ?: "Deleted account")
                            } else {
                                DetailRow("Type", if (txn.isIncome) "Income" else "Expense")
                                DetailRow("Category", cat?.name ?: "Uncategorised")
                                DetailRow("Account", acc?.name ?: "—")
                            }
                            DetailRow("Date", Fmt.date(txn.date))
                            DetailRow("Time", Fmt.time(txn.date))
                            if (txn.note.isNotBlank()) DetailRow("Note", txn.note)
                            if (!txn.locationName.isNullOrBlank()) DetailRow("Location", txn.locationName)
                        }
                    }
                    if (!txn.locationName.isNullOrBlank()) {
                        val context = LocalContext.current
                        var mapFailed by remember(txn.id) { mutableStateOf(false) }
                        OutlinedButton(
                            onClick = {
                                val q = if (txn.latitude != null && txn.longitude != null) {
                                    "geo:${txn.latitude},${txn.longitude}?q=${txn.latitude},${txn.longitude}(${Uri.encode(txn.locationName)})"
                                } else {
                                    "geo:0,0?q=${Uri.encode(txn.locationName)}"
                                }
                                try {
                                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(q)))
                                } catch (e: Exception) {
                                    mapFailed = true
                                }
                            },
                            shape = CircleShape,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Filled.Place, contentDescription = null)
                            Spacer(Modifier.padding(horizontal = 4.dp))
                            Text("Open in maps")
                        }
                        if (mapFailed) {
                            Text(
                                "No maps app found on this device.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                    if (!txn.receiptPath.isNullOrBlank()) {
                        Text("RECEIPT", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        ReceiptPreview(txn.receiptPath)
                    }
                    TxnTagging(vm, txn.id)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        Button(
                            onClick = { onEdit(txn.id) },
                            shape = CircleShape,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Filled.Edit, contentDescription = null)
                            Spacer(Modifier.padding(horizontal = 4.dp))
                            Text("Edit")
                        }
                        OutlinedButton(
                            onClick = { onDuplicate(txn.id) },
                            shape = CircleShape,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Filled.ContentCopy, contentDescription = null)
                            Spacer(Modifier.padding(horizontal = 4.dp))
                            Text("Duplicate")
                        }
                    }
                    OutlinedButton(
                        onClick = { confirmDelete = true },
                        enabled = !deleting,
                        shape = CircleShape,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Filled.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                        Spacer(Modifier.padding(horizontal = 4.dp))
                        Text("Delete", color = MaterialTheme.colorScheme.error)
                    }
                }
                if (confirmDelete) {
                    ConfirmDialog(
                        title = "Delete transaction?",
                        text = "You can undo right after deleting.",
                        confirm = "Delete",
                        onConfirm = {
                            confirmDelete = false
                            if (!deleting) {
                                deleting = true
                                vm.deleteTxn(txn) { ok -> if (ok) onBack() else deleting = false }
                            }
                        },
                        onDismiss = { confirmDelete = false }
                    )
                }
            }
        }
    }
}

@Composable
private fun DetailRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
        Text(
            label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(0.35f)
        )
        Text(value, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(0.65f))
    }
}
