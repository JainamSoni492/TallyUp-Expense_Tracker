@file:OptIn(ExperimentalMaterial3Api::class)

package com.example.tallyup.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.tallyup.util.BackupFormatException
import com.example.tallyup.util.BundlePlan
import com.example.tallyup.util.BundleSource
import com.example.tallyup.util.Fmt
import com.example.tallyup.util.ImportKind
import com.example.tallyup.util.RowStatus
import kotlinx.coroutines.launch

/**
 * Import JSON: a Paisa backup or this app's own backup. Pick file -> preview (account/category matching,
 * warnings, valid / invalid / duplicate rows) -> confirm or cancel -> summary. Nothing is saved before Import.
 */
@Composable
fun ImportBackupScreen(vm: MainViewModel, onBack: () -> Unit) {
    val symbol by vm.currency.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var plan by remember { mutableStateOf<BundlePlan?>(null) }
    var fileName by remember { mutableStateOf<String?>(null) }
    val includeDup = remember { mutableStateListOf<Int>() }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var result by remember { mutableStateOf<MainViewModel.ImportResult?>(null) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            busy = true; error = null; plan = null; includeDup.clear()
            try {
                val bundle = vm.readBackup(uri)
                plan = vm.planBackup(bundle)
                fileName = uri.lastPathSegment?.substringAfterLast('/')
            } catch (e: BackupFormatException) {
                error = e.message
            } catch (e: Exception) {
                error = "Couldn't read that file."
            }
            busy = false
        }
    }

    Column(Modifier.fillMaxSize()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack, modifier = Modifier.padding(start = 8.dp)) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
            }
            ScreenTitle("Import JSON")
        }
        val done = result
        if (done != null) {
            ImportSummary(done, onBack)
            return@Column
        }
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            item {
                Text(
                    "Choose a Paisa backup or a TallyUp backup (.json). The file is read on this device only. " +
                        "Existing data is never deleted; you review everything before it is saved.",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            item {
                Button(enabled = !busy, onClick = {
                    picker.launch(arrayOf("application/json", "text/plain", "application/octet-stream"))
                }) { Text(if (plan == null) "Choose JSON file" else "Choose a different file") }
            }
            error?.let { item { Text(it, color = MaterialTheme.colorScheme.error) } }
            if (busy) item { Text("Reading…") }

            val p = plan
            if (p != null) {
                item {
                    Text(
                        "${fileName ?: "File"} · " + if (p.bundle.source == BundleSource.PAISA) "Paisa backup" else "TallyUp backup",
                        style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        "${p.valid} ready · ${p.duplicates} suspected duplicates · ${p.invalid} with errors",
                        style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold
                    )
                }
                val extraLines = p.bundle.extras?.summary().orEmpty()
                if (extraLines.isNotEmpty()) {
                    item {
                        Text("Also in this backup", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                        Text(
                            extraLines.joinToString(" · ") + ". Anything you already have (same id) is left as it is.",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
                if (p.warnings.isNotEmpty()) {
                    item {
                        Text("Please note", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                        p.warnings.forEach { Text("• $it", style = MaterialTheme.typography.bodySmall) }
                    }
                }
                item {
                    Text("Accounts", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                    p.accounts.forEach { ap ->
                        Text(
                            if (ap.existing != null) "• ${ap.account.name} → joins your existing \"${ap.existing.name}\""
                            else "• ${ap.account.name} → new account",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    Text(
                        "Categories: ${p.newCategories} new, ${p.categories.size - p.newCategories} already exist",
                        style = MaterialTheme.typography.bodySmall
                    )
                    if (p.recurring.isNotEmpty()) {
                        Text("Recurring entries: ${p.recurring.count { it.status == RowStatus.VALID }} to restore", style = MaterialTheme.typography.bodySmall)
                    }
                }
                val accName = p.accounts.associate { it.account.ref to it.finalName }
                items(p.rows, key = { it.txn.index }) { row ->
                    val t = row.txn
                    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        val isDup = row.status == RowStatus.DUPLICATE_EXISTING || row.status == RowStatus.DUPLICATE_IN_FILE
                        if (isDup) {
                            Checkbox(
                                checked = t.index in includeDup,
                                onCheckedChange = { on -> if (on) includeDup.add(t.index) else includeDup.remove(t.index) }
                            )
                        }
                        Column(Modifier.weight(1f)) {
                            Text(
                                when (row.status) {
                                    RowStatus.INVALID -> "Record ${t.index}: skipped"
                                    RowStatus.VALID -> "Record ${t.index}"
                                    else -> "Record ${t.index}: possible duplicate (tick to import anyway)"
                                },
                                style = MaterialTheme.typography.labelMedium,
                                color = when (row.status) {
                                    RowStatus.VALID -> MaterialTheme.colorScheme.primary
                                    RowStatus.INVALID -> MaterialTheme.colorScheme.error
                                    else -> MaterialTheme.colorScheme.tertiary
                                }
                            )
                            if (row.status == RowStatus.INVALID) {
                                Text("${t.title} — ${row.message}", style = MaterialTheme.typography.bodyMedium)
                            } else {
                                Text("${t.title} · ${Fmt.money(symbol, t.amount)}", style = MaterialTheme.typography.bodyMedium)
                                val kind = when (t.kind) {
                                    ImportKind.INCOME -> "Income"
                                    ImportKind.EXPENSE -> "Expense"
                                    else -> "Transfer ${accName[t.accountRef].orEmpty()} → ${accName[t.toAccountRef].orEmpty()}"
                                }
                                Text(
                                    "$kind · ${Fmt.date(t.date)}" + if (t.kind != ImportKind.TRANSFER) " · ${accName[t.accountRef].orEmpty()}" else "",
                                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                if (row.message.isNotEmpty()) Text(row.message, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        OutlinedButton(onClick = onBack, enabled = !busy) { Text("Cancel") }
                        Button(
                            enabled = !busy && (p.valid + includeDup.size + p.recurring.count { it.status == RowStatus.VALID } +
                                p.newAccounts + p.newCategories) > 0,
                            onClick = {
                                scope.launch {
                                    busy = true
                                    result = vm.commitBackup(p, includeDup.toSet())
                                    busy = false
                                }
                            }
                        ) { Text("Import ${p.valid + includeDup.size} transactions") }
                    }
                }
            }
        }
    }
}
