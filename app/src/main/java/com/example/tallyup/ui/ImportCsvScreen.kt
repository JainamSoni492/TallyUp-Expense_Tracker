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
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import com.example.tallyup.util.ColumnMapping
import com.example.tallyup.util.CsvImport
import com.example.tallyup.util.CsvParser
import com.example.tallyup.util.Fmt
import com.example.tallyup.util.ImportAnalysis
import com.example.tallyup.util.ImportKind
import com.example.tallyup.util.RowStatus
import kotlinx.coroutines.launch

/**
 * Import CSV: pick file -> check column mapping -> review preview (valid / invalid / duplicates)
 * -> confirm or cancel -> summary. Nothing is written until the user taps Import.
 */
@Composable
fun ImportCsvScreen(vm: MainViewModel, onBack: () -> Unit) {
    val accounts by vm.accounts.collectAsStateWithLifecycle()
    val symbol by vm.currency.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()

    var fileName by remember { mutableStateOf<String?>(null) }
    var rows by remember { mutableStateOf<List<CsvParser.Row>?>(null) }
    var mapping by remember { mutableStateOf(ColumnMapping()) }
    var defaultAccount by remember { mutableStateOf("") }
    var monthFirst by remember { mutableStateOf(false) }
    var createMissing by remember { mutableStateOf(true) }
    var analysis by remember { mutableStateOf<ImportAnalysis?>(null) }
    val includeDup = remember { mutableStateListOf<Int>() }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var result by remember { mutableStateOf<MainViewModel.ImportResult?>(null) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            busy = true; error = null; analysis = null; includeDup.clear()
            try {
                val parsed = vm.readCsv(uri)
                if (parsed.size < 2) {
                    error = "This file has no data rows. A header row plus at least one transaction is needed."
                    rows = null
                } else {
                    rows = parsed
                    fileName = uri.lastPathSegment?.substringAfterLast('/')
                    mapping = CsvImport.guessMapping(parsed.first().cells)
                    defaultAccount = accounts.firstOrNull()?.name.orEmpty()
                }
            } catch (e: Exception) {
                error = "Couldn't read that file. Make sure it is a UTF-8 CSV file."
                rows = null
            }
            busy = false
        }
    }

    // Re-analyse whenever the user changes mapping / defaults. Heavy work runs off the main thread.
    LaunchedEffect(rows, mapping, defaultAccount, monthFirst) {
        val r = rows ?: return@LaunchedEffect
        busy = true
        includeDup.clear()
        analysis = vm.analyseCsv(r, mapping, defaultAccount, monthFirst)
        busy = false
    }

    Column(Modifier.fillMaxSize()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack, modifier = Modifier.padding(start = 8.dp)) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
            }
            ScreenTitle("Import CSV")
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
                    "Choose a CSV file exported from Paisa (or this app). The file is read on this device only. " +
                        "You'll review everything before anything is saved.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            item {
                Button(
                    enabled = !busy,
                    onClick = {
                        picker.launch(
                            arrayOf(
                                "text/csv", "text/comma-separated-values", "application/csv",
                                "text/plain", "application/vnd.ms-excel", "application/octet-stream"
                            )
                        )
                    }
                ) { Text(if (rows == null) "Choose CSV file" else "Choose a different file") }
            }
            error?.let { item { Text(it, color = MaterialTheme.colorScheme.error) } }
            if (busy) item { Text("Reading…", style = MaterialTheme.typography.bodyMedium) }

            val a = analysis
            val r = rows
            if (r != null) {
                item {
                    Text(
                        "${fileName ?: "File"} · ${r.size - 1} data rows",
                        style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold
                    )
                }
                item { MappingEditor(r.first().cells, mapping) { mapping = it } }
                item {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Read 03/04/2025 as March 4 (month first)", Modifier.weight(1f))
                        Switch(checked = monthFirst, onCheckedChange = { monthFirst = it })
                    }
                }
                item {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Create accounts and categories that don't exist yet", Modifier.weight(1f))
                        Switch(checked = createMissing, onCheckedChange = { createMissing = it })
                    }
                }
                if (mapping.account == null) {
                    item {
                        Text("No account column mapped. Put every row in:", style = MaterialTheme.typography.bodyMedium)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            accounts.forEach { acc ->
                                OutlinedButton(onClick = { defaultAccount = acc.name }) {
                                    Text(if (defaultAccount == acc.name) "✓ ${acc.name}" else acc.name)
                                }
                            }
                        }
                    }
                }
            }

            if (a != null && mapping.isUsable) {
                item {
                    Text(a.dateFormatNote, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(
                        "${a.valid} ready · ${a.duplicates} suspected duplicates · ${a.invalid} with errors",
                        style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold
                    )
                    if (a.missingAccounts.isNotEmpty()) {
                        Text(
                            (if (createMissing) "Will create accounts: " else "Rows using these accounts will fail: ") +
                                a.missingAccounts.joinToString(),
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    if (a.missingCategories.isNotEmpty()) {
                        Text(
                            (if (createMissing) "Will create categories: " else "Will use Other for: ") +
                                a.missingCategories.joinToString { it.first },
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
                items(a.rows, key = { it.line }) { row ->
                    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (row.status == RowStatus.DUPLICATE_EXISTING || row.status == RowStatus.DUPLICATE_IN_FILE) {
                                Checkbox(
                                    checked = row.line in includeDup,
                                    onCheckedChange = { on -> if (on) includeDup.add(row.line) else includeDup.remove(row.line) }
                                )
                            }
                            Column(Modifier.weight(1f)) {
                                val head = when (row.status) {
                                    RowStatus.INVALID -> "Line ${row.line}: skipped"
                                    RowStatus.VALID -> "Line ${row.line}"
                                    else -> "Line ${row.line}: possible duplicate (tick to import anyway)"
                                }
                                Text(head, style = MaterialTheme.typography.labelMedium, color = statusColor(row.status))
                                if (row.status == RowStatus.INVALID) {
                                    Text(row.message, style = MaterialTheme.typography.bodyMedium)
                                } else {
                                    val kind = when (row.kind) {
                                        ImportKind.INCOME -> "Income"
                                        ImportKind.EXPENSE -> "Expense"
                                        else -> "Transfer ${row.accountName} → ${row.transferToName}"
                                    }
                                    Text(
                                        "${row.title.ifBlank { "(no title)" }} · ${Fmt.money(symbol, row.amount)}",
                                        style = MaterialTheme.typography.bodyMedium
                                    )
                                    Text(
                                        "$kind · ${Fmt.date(row.date)}" +
                                            (if (row.kind != ImportKind.TRANSFER) " · ${row.accountName}" else "") +
                                            (if (row.categoryName.isNotEmpty()) " · ${row.categoryName}" else "") +
                                            (if (row.kindInferred) " · type guessed from sign" else ""),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    if (row.status != RowStatus.VALID) {
                                        Text(row.message, style = MaterialTheme.typography.bodySmall)
                                    }
                                }
                            }
                        }
                    }
                }
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        OutlinedButton(onClick = onBack, enabled = !busy) { Text("Cancel") }
                        Button(
                            enabled = !busy && (a.valid + includeDup.size) > 0,
                            onClick = {
                                scope.launch {
                                    busy = true
                                    result = vm.commitImport(a, includeDup.toSet(), createMissing)
                                    busy = false
                                }
                            }
                        ) { Text("Import ${a.valid + includeDup.size} rows") }
                    }
                }
            }
        }
    }
}

@Composable
private fun statusColor(s: RowStatus) = when (s) {
    RowStatus.VALID -> MaterialTheme.colorScheme.primary
    RowStatus.INVALID -> MaterialTheme.colorScheme.error
    else -> MaterialTheme.colorScheme.tertiary
}

@Composable
fun ImportSummary(r: MainViewModel.ImportResult, onDone: () -> Unit) {
    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (r.error != null) {
            Text(r.error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.titleMedium)
        } else {
            Text("Import finished", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        }
        Text("Imported: ${r.imported}")
        Text("Skipped as duplicates: ${r.skippedDuplicates}")
        Text("Skipped with errors: ${r.skippedInvalid}")
        if (r.failedRows > 0) Text("Failed (missing account): ${r.failedRows}")
        if (r.createdAccounts > 0) Text("New accounts created: ${r.createdAccounts}")
        if (r.createdCategories > 0) Text("New categories created: ${r.createdCategories}")
        if (r.importedRecurring > 0) Text("Recurring entries restored: ${r.importedRecurring}")
        Button(onClick = onDone) { Text("Done") }
    }
}

@Composable
private fun MappingEditor(headers: List<String>, m: ColumnMapping, onChange: (ColumnMapping) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text("Columns (check these match your file)", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
        ColumnPick("Date *", headers, m.date) { onChange(m.copy(date = it)) }
        ColumnPick("Amount *", headers, m.amount) { onChange(m.copy(amount = it)) }
        ColumnPick("Type", headers, m.type) { onChange(m.copy(type = it)) }
        ColumnPick("Title / description", headers, m.title) { onChange(m.copy(title = it)) }
        ColumnPick("Category", headers, m.category) { onChange(m.copy(category = it)) }
        ColumnPick("Account", headers, m.account) { onChange(m.copy(account = it)) }
        ColumnPick("Transfer to", headers, m.transferTo) { onChange(m.copy(transferTo = it)) }
        ColumnPick("Note", headers, m.note) { onChange(m.copy(note = it)) }
    }
}

@Composable
private fun ColumnPick(label: String, headers: List<String>, selected: Int?, onSelect: (Int?) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f))
        OutlinedButton(onClick = { open = true }) {
            Text(selected?.let { idx -> headers.getOrNull(idx)?.ifBlank { "Column ${idx + 1}" } } ?: "— not in file —")
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(text = { Text("— not in file —") }, onClick = { onSelect(null); open = false })
            headers.forEachIndexed { i, h ->
                DropdownMenuItem(text = { Text(h.ifBlank { "Column ${i + 1}" }) }, onClick = { onSelect(i); open = false })
            }
        }
    }
}
