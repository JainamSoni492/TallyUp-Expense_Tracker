@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.example.tallyup.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Receipt
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import com.example.tallyup.util.AutoPlace
import com.example.tallyup.util.LocationHelper
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.material.icons.filled.Add
import androidx.compose.ui.platform.LocalContext
import com.example.tallyup.data.Category
import com.example.tallyup.data.PendingInput
import com.example.tallyup.data.Txn
import com.example.tallyup.util.Place
import com.example.tallyup.util.ReceiptStore
import com.example.tallyup.util.Fmt
import com.example.tallyup.util.Money

private sealed interface EditorLoad {
    data object Loading : EditorLoad
    data class Ready(val txn: Txn?) : EditorLoad
    data object Missing : EditorLoad
    data object Failed : EditorLoad
}

/**
 * Add, edit or duplicate. [id] != 0 edits that row; [dupOf] != 0 starts a NEW unsaved entry
 * pre-filled from that row. The source row is read from the database (not from an in-memory list)
 * so an edit can never be mistaken for a new insert while data is still loading.
 */
@Composable
fun TxnEditorScreen(
    vm: MainViewModel,
    id: Long,
    dupOf: Long,
    presetAccount: Long,
    onClose: () -> Unit
) {
    val sourceId = if (id != 0L) id else dupOf
    val load by produceState<EditorLoad>(EditorLoad.Loading, sourceId) {
        value = if (sourceId == 0L) EditorLoad.Ready(null) else try {
            vm.getTxn(sourceId)?.let { EditorLoad.Ready(it) } ?: EditorLoad.Missing
        } catch (e: Exception) {
            EditorLoad.Failed
        }
    }
    when (val l = load) {
        EditorLoad.Loading -> EditorShell("Transaction", onClose) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        }
        EditorLoad.Missing -> EditorShell("Transaction", onClose) {
            EmptyState(Icons.Filled.Receipt, "This transaction no longer exists.")
        }
        EditorLoad.Failed -> EditorShell("Transaction", onClose) {
            EmptyState(Icons.Filled.Receipt, "Couldn't load this transaction.")
        }
        is EditorLoad.Ready -> TxnForm(
            vm = vm,
            source = l.txn,
            isEdit = id != 0L,
            presetAccount = presetAccount,
            onClose = onClose
        )
    }
}

@Composable
private fun EditorShell(title: String, onClose: () -> Unit, content: @Composable () -> Unit) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(title) },
                navigationIcon = {
                    IconButton(onClick = onClose) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { inner -> Box(Modifier.padding(inner).fillMaxSize()) { content() } }
}

@Composable
private fun TxnForm(
    vm: MainViewModel,
    source: Txn?,
    isEdit: Boolean,
    presetAccount: Long,
    onClose: () -> Unit
) {
    val accounts by vm.accounts.collectAsStateWithLifecycle()
    val categories by vm.categories.collectAsStateWithLifecycle()
    val lastAccount by vm.lastAccount.collectAsStateWithLifecycle()
    val symbol by vm.currency.collectAsStateWithLifecycle()

    val isDuplicate = source != null && !isEdit
    // Initial values; a duplicate copies everything except the timestamp.
    val initialDate = remember { if (isEdit && source != null) source.date else System.currentTimeMillis() }
    val initialAmount = source?.let { Fmt.plain(Money.round(it.amount)) } ?: ""

    var isIncome by rememberSaveable { mutableStateOf(source?.isIncome ?: false) }
    var amountText by rememberSaveable { mutableStateOf(initialAmount) }
    var title by rememberSaveable { mutableStateOf(source?.title ?: "") }
    var note by rememberSaveable { mutableStateOf(source?.note ?: "") }
    var date by rememberSaveable { mutableStateOf(initialDate) }
    var categoryId by rememberSaveable { mutableStateOf(source?.categoryId ?: -1L) }
    // A new entry opened from an account starts on that account (presetAccount > 0).
    val initialAccount = source?.accountId ?: if (presetAccount > 0L) presetAccount else -1L
    var accountId by rememberSaveable { mutableStateOf(initialAccount) }
    var isTransfer by rememberSaveable { mutableStateOf(source?.isTransfer ?: false) }
    var toAccountId by rememberSaveable { mutableStateOf(source?.transferAccountId ?: -1L) }
    var newAccountOpen by remember { mutableStateOf(false) }
    // A duplicate never shares the original's receipt file (deleting one copy must not break the other).
    val initialReceipt: String? = if (isEdit) source?.receiptPath else null
    var locName by rememberSaveable { mutableStateOf(source?.locationName) }
    var locLat by rememberSaveable { mutableStateOf(source?.latitude) }
    var locLon by rememberSaveable { mutableStateOf(source?.longitude) }
    // True once the person removed the place on purpose: then none is added for them on save.
    var locCleared by rememberSaveable { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    var receipt by rememberSaveable { mutableStateOf(initialReceipt) }
    // Files imported during this edit session ("|"-joined); removed again if the edit is abandoned.
    var createdReceipts by rememberSaveable { mutableStateOf("") }
    var newCategoryOpen by remember { mutableStateOf(false) }
    // Pending money (to give on income, to get on expense). Loaded once when editing a row that has one.
    var pName by rememberSaveable { mutableStateOf("") }
    var pAmount by rememberSaveable { mutableStateOf("") }
    var pBaseName by rememberSaveable { mutableStateOf("") }
    var pBaseAmount by rememberSaveable { mutableStateOf("") }
    var pLoaded by rememberSaveable { mutableStateOf(!isEdit || source == null) }
    LaunchedEffect(source?.id, isEdit) {
        if (!pLoaded && source != null) {
            vm.pendingOfTxn(source.id)?.let { p ->
                pName = p.name; pAmount = Fmt.plain(Money.round(p.amount))
                pBaseName = pName; pBaseAmount = pAmount
            }
            pLoaded = true
        }
    }
    val context = LocalContext.current
    var attempted by rememberSaveable { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var confirmDiscard by remember { mutableStateOf(false) }

    val dirty = isIncome != (source?.isIncome ?: false) ||
        amountText != initialAmount ||
        title != (source?.title ?: "") ||
        note != (source?.note ?: "") ||
        date != initialDate ||
        categoryId != (source?.categoryId ?: -1L) ||
        accountId != initialAccount ||
        isTransfer != (source?.isTransfer ?: false) ||
        toAccountId != (source?.transferAccountId ?: -1L) ||
        locName != source?.locationName ||
        locLat != source?.latitude ||
        locLon != source?.longitude ||
        receipt != initialReceipt ||
        pName != pBaseName ||
        pAmount != pBaseAmount

    val visibleCategories = categories.filter { it.isIncome == isIncome }
    val effectiveAccount: Long? =
        accounts.firstOrNull { it.id == accountId }?.id
            ?: accounts.firstOrNull { it.id == lastAccount }?.id
            ?: accounts.firstOrNull()?.id
    val effectiveCategory: Long? =
        visibleCategories.firstOrNull { it.id == categoryId }?.id
            ?: visibleCategories.firstOrNull()?.id
    // Transfer target: never the same as the source; falls back to the first other account.
    val effectiveTo: Long? =
        accounts.firstOrNull { it.id == toAccountId && it.id != effectiveAccount }?.id
            ?: accounts.firstOrNull { it.id != effectiveAccount }?.id

    val parsed = Money.parse(amountText)
    val amountError: String? = when {
        amountText.isBlank() -> "Enter an amount"
        parsed == null -> "That isn't a valid amount"
        parsed.signum() <= 0 -> "Amount must be greater than zero"
        parsed > Money.MAX -> "That amount is too large"
        else -> null
    }
    val pParsed = Money.parse(pAmount)
    val pendingError: String? = when {
        isTransfer || pAmount.isBlank() -> null
        pParsed == null || pParsed.signum() <= 0 -> "Enter a valid pending amount"
        pName.isBlank() -> "Enter the name for the pending amount"
        pParsed != null && parsed != null && pParsed >= parsed -> "Pending must be less than the amount above"
        else -> null
    }
    val categoryError =
        if (!isTransfer && effectiveCategory == null) "Pick a category or tap New to create one" else null
    val accountError = if (effectiveAccount == null) "Add an account first" else null
    val transferError =
        if (isTransfer && effectiveTo == null) "A transfer needs two accounts. Add another account first." else null
    val amountTint = when {
        isTransfer -> MaterialTheme.colorScheme.onSurface
        isIncome -> IncomeColor
        else -> ExpenseColor
    }

    fun createdList() = createdReceipts.split('|').filter { it.isNotEmpty() }

    /** Drops the current receipt. A file made in this session is deleted now; the original waits for Save. */
    fun dropReceipt() {
        val cur = receipt
        if (cur != null && cur in createdList()) {
            vm.discardReceipt(cur)
            createdReceipts = createdList().filter { it != cur }.joinToString("|")
        }
        receipt = null
    }

    fun abandonEdit() {
        createdList().forEach { vm.discardReceipt(it) }
        createdReceipts = ""
        onClose()
    }

    fun requestClose() {
        if (dirty && !saving) confirmDiscard = true else onClose()
    }

    fun submit() {
        attempted = true
        if (saving || amountError != null || categoryError != null || accountError != null || transferError != null || pendingError != null) return
        saving = true
        val categoryName = if (isTransfer) "Transfer"
        else visibleCategories.firstOrNull { it.id == effectiveCategory }?.name ?: ""
        val placeName = locName?.trim()?.takeIf { it.isNotEmpty() }
        // A receipt file that vanished (e.g. cleared by the system) is dropped rather than saved as a dead reference.
        val receiptToSave = receipt?.takeIf { ReceiptStore.file(context, it).exists() }
        scope.launch {
        // No place was added (and it was not removed on purpose): add where you are now, by default.
        val auto: Place? = if (placeName == null && !isEdit && !locCleared && LocationHelper.hasPermission(context))
            withTimeoutOrNull(5_000) { runCatching { AutoPlace.resolve(context, fast = true) }.getOrNull() }
        else null
        vm.saveTxn(
            Txn(
                id = if (isEdit && source != null) source.id else 0L,
                title = title.trim().ifBlank { categoryName },
                amount = parsed!!.toDouble(),
                isIncome = isIncome && !isTransfer,
                accountId = effectiveAccount!!,
                categoryId = if (isTransfer) 0L else effectiveCategory!!,
                date = date,
                note = note.trim(),
                locationName = placeName ?: auto?.name,
                latitude = if (placeName != null) locLat else auto?.lat,
                longitude = if (placeName != null) locLon else auto?.lon,
                receiptPath = receiptToSave,
                transferAccountId = if (isTransfer) effectiveTo else null
            ),
            pending = PendingInput(pName.trim(), if (isTransfer) 0.0 else (pParsed?.toDouble() ?: 0.0))
        ) { ok ->
            if (ok) {
                // Saved: replaced/removed originals and any unused imports are no longer needed.
                if (initialReceipt != null && initialReceipt != receiptToSave) vm.discardReceipt(initialReceipt)
                createdList().filter { it != receiptToSave }.forEach { vm.discardReceipt(it) }
                onClose()
            } else {
                saving = false
            }
        }
        }
    }

    BackHandler(enabled = dirty && !saving) { confirmDiscard = true }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        when {
                            isEdit -> "Edit transaction"
                            isDuplicate -> "Duplicate transaction"
                            else -> "Add transaction"
                        }
                    )
                },
                navigationIcon = {
                    IconButton(onClick = ::requestClose) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { inner ->
        Column(
            modifier = Modifier
                .padding(inner)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            if (isDuplicate) {
                Text(
                    "This is a copy. Nothing is saved until you tap Save.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                SegmentedButton(
                    selected = !isIncome && !isTransfer,
                    onClick = { isIncome = false; isTransfer = false },
                    shape = SegmentedButtonDefaults.itemShape(0, 3),
                    colors = SegmentedButtonDefaults.colors(
                        activeContainerColor = ExpenseColor.copy(alpha = 0.18f),
                        activeContentColor = ExpenseColor
                    )
                ) { Text("Expense") }
                SegmentedButton(
                    selected = isIncome && !isTransfer,
                    onClick = { isIncome = true; isTransfer = false },
                    shape = SegmentedButtonDefaults.itemShape(1, 3),
                    colors = SegmentedButtonDefaults.colors(
                        activeContainerColor = IncomeColor.copy(alpha = 0.18f),
                        activeContentColor = IncomeColor
                    )
                ) { Text("Income") }
                SegmentedButton(
                    selected = isTransfer,
                    onClick = { isTransfer = true },
                    shape = SegmentedButtonDefaults.itemShape(2, 3)
                ) { Text("Transfer") }
            }

            OutlinedTextField(
                value = amountText,
                onValueChange = { v ->
                    val decimals = v.substringAfter('.', "").length
                    if (v.length <= 14 && v.count { it == '.' } <= 1 &&
                        v.all { it.isDigit() || it == '.' } && decimals <= 2
                    ) amountText = v
                },
                prefix = { Text(symbol, style = MaterialTheme.typography.headlineMedium, color = amountTint) },
                placeholder = { Text("0", style = MaterialTheme.typography.headlineMedium) },
                textStyle = MaterialTheme.typography.headlineMedium.copy(
                    fontWeight = FontWeight.Bold,
                    color = amountTint
                ),
                singleLine = true,
                isError = attempted && amountError != null,
                supportingText = { if (attempted && amountError != null) Text(amountError) },
                shape = RoundedCornerShape(24.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                    focusedBorderColor = amountTint,
                    unfocusedBorderColor = Color.Transparent
                ),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.fillMaxWidth()
            )

            Text("Date and time", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
            DateTimeFields(millis = date, onChange = { date = it })

            OutlinedTextField(
                value = title,
                onValueChange = { if (it.length <= 100) title = it },
                label = { Text(if (isTransfer) "Title (optional, defaults to Transfer)" else "Title (optional, defaults to category)") },
                singleLine = true,
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier.fillMaxWidth()
            )

            if (!isTransfer) {
                Text("Category", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    visibleCategories.forEach { c ->
                        SelectableTile(
                            label = c.name,
                            icon = AppIcons.get(c.iconKey),
                            color = Color(c.color),
                            selected = c.id == effectiveCategory,
                            onClick = { categoryId = c.id }
                        )
                    }
                    SelectableTile(
                        label = "New",
                        icon = Icons.Filled.Add,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        selected = false,
                        onClick = { newCategoryOpen = true }
                    )
                }
                if (categoryError != null) {
                    Text(categoryError, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }

            }

            Text(
                if (isTransfer) "From account" else "Account",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary
            )
            if (accounts.isEmpty()) {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("You need an account before adding transactions.")
                        OutlinedButton(onClick = { newAccountOpen = true }) { Text("Add an account") }
                    }
                }
            } else {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    accounts.forEach { a ->
                        SelectableTile(
                            label = a.name,
                            icon = AppIcons.get(a.iconKey),
                            color = Color(a.color),
                            selected = a.id == effectiveAccount,
                            onClick = { accountId = a.id }
                        )
                    }
                    SelectableTile(
                        label = "New",
                        icon = Icons.Filled.Add,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        selected = false,
                        onClick = { newAccountOpen = true }
                    )
                }
            }
            if (isTransfer) {
                Text("To account", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    accounts.filter { it.id != effectiveAccount }.forEach { a ->
                        SelectableTile(
                            label = a.name,
                            icon = AppIcons.get(a.iconKey),
                            color = Color(a.color),
                            selected = a.id == effectiveTo,
                            onClick = { toAccountId = a.id }
                        )
                    }
                }
                if (transferError != null) {
                    Text(transferError, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
                Text(
                    "Transfers move money between your accounts. They don't count as income or expense.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (!isTransfer && pLoaded) {
                Text(
                    if (isIncome) "Pending to give (optional)" else "Pending to get (optional)",
                    style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary
                )
                Text(
                    if (isIncome) "Part of this income you still have to give back. It stays counted until you mark it Given in Pending."
                    else "Part of this expense someone still has to give you. It stays counted until you mark it Got in Pending.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = pName,
                    onValueChange = { if (it.length <= 40) pName = it },
                    label = { Text(if (isIncome) "Give to (name)" else "Get from (name)") },
                    singleLine = true,
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = pAmount,
                    onValueChange = { v ->
                        val decimals = v.substringAfter('.', "").length
                        if (v.length <= 14 && v.count { it == '.' } <= 1 && v.all { it.isDigit() || it == '.' } && decimals <= 2) pAmount = v
                    },
                    label = { Text("Pending amount") },
                    prefix = { Text(symbol) },
                    singleLine = true,
                    isError = attempted && pendingError != null,
                    supportingText = { if (attempted && pendingError != null) Text(pendingError) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier.fillMaxWidth()
                )
            }

            Text("Location (optional)", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
            LocationSection(
                auto = !isEdit && source == null,
                place = locName?.let { Place(it, locLat, locLon) },
                onChange = { p ->
                    if (p == null) locCleared = true
                    locName = p?.name
                    locLat = p?.lat
                    locLon = p?.lon
                }
            )

            Text("Receipt photo (optional)", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
            ReceiptSection(
                vm = vm,
                receipt = receipt,
                onAttached = { name ->
                    dropReceipt()
                    receipt = name
                    createdReceipts = (createdList() + name).joinToString("|")
                },
                onRemove = ::dropReceipt
            )

            OutlinedTextField(
                value = note,
                onValueChange = { if (it.length <= 500) note = it },
                label = { Text("Note (optional)") },
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier.fillMaxWidth()
            )

            Button(
                onClick = ::submit,
                enabled = !saving,
                shape = CircleShape,
                modifier = Modifier.fillMaxWidth().height(56.dp)
            ) {
                Text(
                    when {
                        saving -> "Saving…"
                        isEdit -> "Update"
                        else -> "Save"
                    }
                )
            }
        }
    }

    if (confirmDiscard) {
        ConfirmDialog(
            title = "Discard changes?",
            text = if (isEdit) "Your edits to this transaction won't be saved." else "This transaction hasn't been saved.",
            confirm = "Discard",
            onConfirm = {
                confirmDiscard = false
                abandonEdit()
            },
            onDismiss = { confirmDiscard = false }
        )
    }

    if (newAccountOpen) {
        AccountDialog(
            initial = null,
            existing = accounts,
            onDismiss = { newAccountOpen = false },
            onSave = { acc -> vm.saveAccount(acc) { ok -> if (ok) newAccountOpen = false } }
        )
    }

    if (newCategoryOpen) {
        CategoryDialog(
            isIncome = isIncome,
            initial = null,
            existing = categories,
            allowTypeChange = true,
            onDismiss = { newCategoryOpen = false },
            onSave = { c: Category ->
                newCategoryOpen = false
                vm.saveCategory(c) { newId ->
                    // The category is saved permanently; switch the form to its type and select it.
                    isIncome = c.isIncome
                    isTransfer = false
                    categoryId = newId
                }
            }
        )
    }
}
