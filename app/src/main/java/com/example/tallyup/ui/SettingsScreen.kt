@file:OptIn(ExperimentalMaterial3Api::class)

package com.example.tallyup.ui

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.IconButton
import androidx.compose.ui.Alignment
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Person
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle

@Composable
fun SettingsScreen(
    vm: MainViewModel,
    onBack: () -> Unit,
    onAccounts: () -> Unit,
    onCategories: () -> Unit,
    onRecurring: () -> Unit,
    onImport: () -> Unit,
    onImportJson: () -> Unit
) {
    val theme by vm.theme.collectAsStateWithLifecycle()
    val symbol by vm.currency.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var editCurrency by remember { mutableStateOf(false) }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/csv")
    ) { uri ->
        if (uri != null) {
            vm.exportCsv(uri) { ok ->
                Toast.makeText(
                    context,
                    if (ok) "Exported" else "Export failed",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    val exportJsonLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            vm.exportJson(uri) { ok ->
                Toast.makeText(
                    context,
                    if (ok) "Backup saved" else "Backup failed. Nothing was changed.",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState())
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack, modifier = Modifier.padding(start = 8.dp)) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
            }
            ScreenTitle("Settings", Modifier.padding(start = 0.dp))
        }

        SectionTitle("Appearance")
        Row(
            Modifier.padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            listOf("System", "Light", "Dark").forEachIndexed { i, label ->
                FilterChip(
                    selected = theme == i,
                    onClick = { vm.setTheme(i) },
                    label = { Text(label) }
                )
            }
        }
        ListItem(
            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
            headlineContent = { Text("Currency symbol") },
            supportingContent = { Text(symbol) },
            modifier = Modifier.clickable { editCurrency = true }
        )

        if (!com.example.tallyup.security.Vault.showingDemo) {
            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            SectionTitle("Privacy")
            com.example.tallyup.security.PrivacySettings()
        }

        HorizontalDivider(Modifier.padding(vertical = 8.dp))
        SectionTitle("Quick expense")
        com.example.tallyup.quick.QuickExpenseSettings()

        HorizontalDivider(Modifier.padding(vertical = 8.dp))
        SectionTitle("Manage")
        GroupCard {
        ListItem(
            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
            leadingContent = { Icon(Icons.Filled.AccountBalanceWallet, contentDescription = null) },
            headlineContent = { Text("Accounts") },
            modifier = Modifier.clickable(onClick = onAccounts)
        )
        ListItem(
            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
            leadingContent = { Icon(Icons.Filled.Category, contentDescription = null) },
            headlineContent = { Text("Categories") },
            modifier = Modifier.clickable(onClick = onCategories)
        )
        ListItem(
            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
            leadingContent = { Icon(Icons.Filled.Repeat, contentDescription = null) },
            headlineContent = { Text("Recurring entries") },
            supportingContent = { Text("Rent, EMIs, subscriptions") },
            modifier = Modifier.clickable(onClick = onRecurring)
        )
        }

        HorizontalDivider(Modifier.padding(vertical = 8.dp))
        SectionTitle("Data")
        GroupCard {
        ListItem(
            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
            leadingContent = { Icon(Icons.Filled.FileDownload, contentDescription = null) },
            headlineContent = { Text("Export to CSV") },
            supportingContent = { Text("Save all transactions as a spreadsheet file") },
            modifier = Modifier.clickable { exportLauncher.launch("tallyup-export.csv") }
        )
        ListItem(
            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
            leadingContent = { Icon(Icons.Filled.FileUpload, contentDescription = null) },
            headlineContent = { Text("Import CSV") },
            supportingContent = { Text("Review and add transactions from a CSV file") },
            modifier = Modifier.clickable(onClick = onImport)
        )
        ListItem(
            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
            leadingContent = { Icon(Icons.Filled.FileDownload, contentDescription = null) },
            headlineContent = { Text("Export JSON backup") },
            supportingContent = { Text("Accounts, categories, transactions and recurring entries") },
            modifier = Modifier.clickable { exportJsonLauncher.launch("tallyup-backup.json") }
        )
        ListItem(
            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
            leadingContent = { Icon(Icons.Filled.FileUpload, contentDescription = null) },
            headlineContent = { Text("Import JSON") },
            supportingContent = { Text("Paisa backup or TallyUp backup") },
            modifier = Modifier.clickable(onClick = onImportJson)
        )
        }

        HorizontalDivider(Modifier.padding(vertical = 8.dp))
        SectionTitle("About")
        val uriHandler = LocalUriHandler.current
        val openLink: (String) -> Unit = { url ->
            runCatching { uriHandler.openUri(url) }
                .onFailure { Toast.makeText(context, "No app found to open this link", Toast.LENGTH_SHORT).show() }
        }
        GroupCard {
        ListItem(
            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
            leadingContent = { Icon(Icons.Filled.Code, contentDescription = null) },
            headlineContent = { Text("Source code on GitHub") },
            supportingContent = { Text("${AppLinks.OWNER}/${AppLinks.REPO}") },
            modifier = Modifier.clickable { openLink(AppLinks.REPO_URL) }
        )
        ListItem(
            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
            leadingContent = { Icon(Icons.Filled.BugReport, contentDescription = null) },
            headlineContent = { Text("Report a bug or suggest a feature") },
            supportingContent = { Text("Opens GitHub Issues") },
            modifier = Modifier.clickable { openLink(AppLinks.ISSUES_URL) }
        )
        ListItem(
            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
            leadingContent = { Icon(Icons.Filled.Person, contentDescription = null) },
            headlineContent = { Text("Developer") },
            supportingContent = { Text("@${AppLinks.OWNER} on GitHub") },
            modifier = Modifier.clickable { openLink(AppLinks.PROFILE_URL) }
        )
        }
        ListItem(
            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
            headlineContent = { Text("TallyUp") },
            supportingContent = { Text("Version 1.0 · open source (GPL-3.0) · all data stays on this device") }
        )
    }

    if (editCurrency) {
        var text by remember { mutableStateOf(symbol) }
        AlertDialog(
            onDismissRequest = { editCurrency = false },
            title = { Text("Currency symbol") },
            text = {
                OutlinedTextField(
                    value = text,
                    onValueChange = { if (it.length <= 4) text = it },
                    singleLine = true
                )
            },
            confirmButton = {
                TextButton(
                    enabled = text.isNotBlank(),
                    onClick = {
                        vm.setCurrency(text.trim())
                        editCurrency = false
                    }
                ) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { editCurrency = false }) { Text("Cancel") } }
        )
    }
}

/** Where the project lives on GitHub. Change these two names if the repository is ever renamed or moved. */
object AppLinks {
    const val OWNER = "JainamSoni492"
    const val REPO = "TallyUp-Expense_Tracker"
    const val PROFILE_URL = "https://github.com/$OWNER"
    const val REPO_URL = "https://github.com/$OWNER/$REPO"
    const val ISSUES_URL = "$REPO_URL/issues"
}
