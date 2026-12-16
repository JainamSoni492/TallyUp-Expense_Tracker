@file:OptIn(ExperimentalMaterial3Api::class)

package com.example.tallyup.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.Savings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.tallyup.util.Analytics
import com.example.tallyup.util.Fmt

/** Feature name -> (title, one-line description) for tools whose data model is not built yet. */
private val SoonInfo: Map<String, Pair<String, String>> = mapOf(
    "budgets" to ("Budgets" to "Set a monthly limit per category and track spending against it."),
    "loans" to ("Loans" to "Track money you have lent or borrowed and what is still owed."),
    "goals" to ("Goals" to "Save towards a target amount by a date."),
    "split" to ("Bill Splitter" to "Split a shared bill between people."),
    "labels" to ("Labels" to "Tag transactions with your own labels and filter by them."),
    "people" to ("People" to "Link transactions to the people they involve."),
    "habits" to ("Spending Habits" to "Insights about when and how you spend.")
)

private class ToolItem(val title: String, val icon: ImageVector, val route: String, val soon: Boolean)

@Composable
fun MoneyToolsScreen(onBack: () -> Unit, onNavigate: (String) -> Unit) {
    val items = remember {
        listOf(
            ToolItem("Categories", Icons.Filled.Category, "categories", false),
            ToolItem("Budgets", ToolIcons.budgets, DashRoutes.BUDGETS, false),
            ToolItem("Assets & Net Worth", Icons.Filled.AccountBalance, DashRoutes.ASSETS, false),
            ToolItem("Loans", ToolIcons.loans, DashRoutes.LOANS, false),
            ToolItem("Goals", ToolIcons.goals, DashRoutes.GOALS, false),
            ToolItem("Recurring", Icons.Filled.Repeat, DashRoutes.RECURRING, false),
            ToolItem("Bill Splitter", ToolIcons.split, DashRoutes.BILLS, false),
            ToolItem("Labels", ToolIcons.labels, DashRoutes.LABELS, false),
            ToolItem("Places", Icons.Filled.Place, DashRoutes.PLACES, false),
            ToolItem("People", ToolIcons.people, DashRoutes.PEOPLE, false),
            ToolItem("Analytics", Icons.Filled.Insights, DashRoutes.ANALYTICS, false),
            ToolItem("Spending Habits", Icons.Filled.Psychology, DashRoutes.HABITS, false)
        )
    }
    Column(Modifier.fillMaxSize()) {
        SubScreenHeader("Money & Tools", onBack)
        LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(items, key = { it.route }) { t ->
                Surface(
                    onClick = { onNavigate(t.route) },
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(Modifier.padding(horizontal = 18.dp, vertical = 18.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(t.icon, contentDescription = null)
                        Spacer(Modifier.width(18.dp))
                        Text(t.title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                        if (t.soon) {
                            Text(
                                "Soon",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(Modifier.width(8.dp))
                        }
                        Icon(
                            Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun ComingSoonScreen(feature: String, onBack: () -> Unit) {
    val info = SoonInfo[feature] ?: (feature.replaceFirstChar { it.uppercase() } to "This tool is planned for a later phase.")
    Column(Modifier.fillMaxSize()) {
        SubScreenHeader(info.first, onBack)
        EmptyState(
            Icons.Filled.Savings,
            info.second + "\n\nThis isn't built yet, so there is no data here. Nothing in your existing transactions, accounts or backups is affected."
        )
    }
}

@Composable
fun PlacesScreen(vm: MainViewModel, onBack: () -> Unit, onOpenPlace: (String) -> Unit) {
    val txns by vm.transactions.collectAsStateWithLifecycle()
    val symbol by vm.currency.collectAsStateWithLifecycle()
    val places = remember(txns) { Analytics.places(txns) }
    var renaming by remember { mutableStateOf<String?>(null) }
    renaming?.let { old ->
        var text by remember(old) { mutableStateOf(old) }
        AlertDialog(
            onDismissRequest = { renaming = null },
            title = { Text("Rename place") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = text, onValueChange = { text = it.take(80) }, singleLine = true, label = { Text("Name") })
                    Text(
                        "Every transaction at \"$old\" is updated. If another place already has this name, they are merged.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = {
                TextButton(enabled = text.isNotBlank() && text.trim() != old, onClick = {
                    vm.renamePlace(old, text) { ok -> if (ok) renaming = null }
                }) { Text("Rename") }
            },
            dismissButton = { TextButton(onClick = { renaming = null }) { Text("Cancel") } }
        )
    }
    Column(Modifier.fillMaxSize()) {
        SubScreenHeader("Places", onBack)
        if (places.isEmpty()) {
            EmptyState(Icons.Filled.Place, "No places yet.\nAdd a location when you create a transaction and it will show up here.")
        } else {
            LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(places, key = { it.name }) { p ->
                    Surface(
                        onClick = { onOpenPlace(p.name) },
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                            IconBadge(Icons.Filled.Place, ChartBlue)
                            Spacer(Modifier.width(14.dp))
                            Column(Modifier.weight(1f)) {
                                Text(p.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    if (p.count == 1) "1 transaction" else "${p.count} transactions",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Text(Fmt.money(symbol, p.expense), fontWeight = FontWeight.SemiBold, maxLines = 1)
                            IconButton(onClick = { renaming = p.name }) { Icon(Icons.Filled.Edit, contentDescription = "Rename place") }
                        }
                    }
                }
            }
        }
    }
}
