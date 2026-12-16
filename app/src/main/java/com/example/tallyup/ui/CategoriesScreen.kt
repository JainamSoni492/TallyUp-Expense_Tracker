@file:OptIn(ExperimentalMaterial3Api::class)

package com.example.tallyup.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.tallyup.data.Category

@Composable
fun CategoriesScreen(vm: MainViewModel, onBack: () -> Unit) {
    val categories by vm.categories.collectAsStateWithLifecycle()

    var tab by remember { mutableIntStateOf(0) }
    var editing by remember { mutableStateOf<Category?>(null) }
    var creating by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<Category?>(null) }

    val isIncome = tab == 1
    val shown = categories.filter { it.isIncome == isIncome }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Categories") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        },
        floatingActionButton = {
            FloatingActionButton(onClick = { creating = true }) {
                Icon(Icons.Filled.Add, contentDescription = "Add category")
            }
        }
    ) { inner ->
        Column(Modifier.padding(inner).fillMaxSize()) {
            TabRow(selectedTabIndex = tab) {
                Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text("Expense") })
                Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text("Income") })
            }
            LazyColumn(contentPadding = PaddingValues(bottom = 96.dp)) {
                items(shown, key = { it.id }) { c ->
                    ListItem(
                        leadingContent = { IconBadge(AppIcons.get(c.iconKey), Color(c.color)) },
                        headlineContent = { Text(c.name) },
                        trailingContent = {
                            IconButton(onClick = { deleting = c }) {
                                Icon(Icons.Filled.Delete, contentDescription = "Delete")
                            }
                        },
                        modifier = Modifier.clickable { editing = c }
                    )
                }
            }
        }
    }

    if (creating) {
        CategoryDialog(
            isIncome = isIncome,
            initial = null,
            existing = categories,
            onDismiss = { creating = false },
            onSave = {
                vm.saveCategory(it)
                creating = false
            }
        )
    }
    editing?.let { cat ->
        CategoryDialog(
            isIncome = cat.isIncome,
            initial = cat,
            existing = categories,
            onDismiss = { editing = null },
            onSave = {
                vm.saveCategory(it)
                editing = null
            }
        )
    }
    deleting?.let { cat ->
        DeleteCategoryFlow(
            vm = vm,
            category = cat,
            others = categories.filter { it.isIncome == cat.isIncome && it.id != cat.id },
            onDone = { deleting = null }
        )
    }
}

/**
 * Unused categories are deleted after a simple confirmation. A category that transactions or
 * recurring entries use must have them moved to another category of the same type first, so history
 * is never lost or left pointing at nothing.
 */
@Composable
fun DeleteCategoryFlow(
    vm: MainViewModel,
    category: Category,
    others: List<Category>,
    onDone: () -> Unit
) {
    val usage by produceState<Pair<Int, Int>?>(null, category.id) { value = vm.categoryUsage(category.id) }
    var target by remember { mutableStateOf<Long?>(null) }
    var busy by remember { mutableStateOf(false) }
    val u = usage ?: return
    val linked = u.first + u.second

    if (linked == 0) {
        ConfirmDialog(
            title = "Delete ${category.name}?",
            text = "No transactions use this category.",
            confirm = "Delete",
            onConfirm = { vm.deleteCategory(category, null) { onDone() } },
            onDismiss = onDone
        )
    } else if (others.isEmpty()) {
        AlertDialog(
            onDismissRequest = onDone,
            title = { Text("Can't delete ${category.name}") },
            text = {
                Text(
                    "${u.first} transaction(s) and ${u.second} recurring entr${if (u.second == 1) "y" else "ies"} use it. " +
                        "Create another ${if (category.isIncome) "income" else "expense"} category first so they can be moved there."
                )
            },
            confirmButton = { TextButton(onClick = onDone) { Text("OK") } }
        )
    } else {
        AlertDialog(
            onDismissRequest = { if (!busy) onDone() },
            title = { Text("Move transactions before deleting") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        "${category.name} is used by ${u.first} transaction(s) and ${u.second} recurring entr${if (u.second == 1) "y" else "ies"}. " +
                            "Choose the category they should move to. Nothing is deleted."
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
                }
            },
            confirmButton = {
                TextButton(
                    enabled = target != null && !busy,
                    onClick = {
                        busy = true
                        vm.deleteCategory(category, target) { ok -> if (ok) onDone() else busy = false }
                    }
                ) { Text("Move and delete") }
            },
            dismissButton = { TextButton(onClick = onDone, enabled = !busy) { Text("Cancel") } }
        )
    }
}

/**
 * Create or edit a category. Shared with the transaction editor, which passes [allowTypeChange] so the
 * type can be chosen while creating. Names must be non-blank and unique within a type.
 */
@Composable
fun CategoryDialog(
    isIncome: Boolean,
    initial: Category?,
    existing: List<Category>,
    allowTypeChange: Boolean = false,
    onDismiss: () -> Unit,
    onSave: (Category) -> Unit
) {
    var name by remember { mutableStateOf(initial?.name ?: "") }
    var income by remember { mutableStateOf(isIncome) }
    var iconKey by remember { mutableStateOf(initial?.iconKey ?: "more") }
    var color by remember { mutableStateOf(initial?.color ?: Palette.colors.first()) }
    var attempted by remember { mutableStateOf(false) }

    val trimmed = name.trim()
    val error: String? = when {
        trimmed.isEmpty() -> "Enter a name"
        existing.any { it.id != initial?.id && it.isIncome == income && it.name.equals(trimmed, ignoreCase = true) } ->
            "A ${if (income) "income" else "expense"} category with this name already exists"
        else -> null
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "New category" else "Edit category") },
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
                    isError = attempted && error != null,
                    supportingText = { if (attempted && error != null) Text(error) }
                )
                if (allowTypeChange) {
                    Text("Type", style = MaterialTheme.typography.labelLarge)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(selected = !income, onClick = { income = false }, label = { Text("Expense") })
                        FilterChip(selected = income, onClick = { income = true }, label = { Text("Income") })
                    }
                }
                Text("Icon", style = MaterialTheme.typography.labelLarge)
                IconPicker(selected = iconKey, tint = Color(color), onSelect = { iconKey = it })
                Text("Colour", style = MaterialTheme.typography.labelLarge)
                ColorPicker(selected = color, onSelect = { color = it })
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    attempted = true
                    if (error == null) {
                        onSave(
                            Category(
                                id = initial?.id ?: 0L,
                                name = trimmed,
                                iconKey = iconKey,
                                color = color,
                                isIncome = income
                            )
                        )
                    }
                }
            ) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
