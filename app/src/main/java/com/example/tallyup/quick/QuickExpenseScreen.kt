@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.example.tallyup.quick

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddAPhoto
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.tallyup.ui.AppIcons
import com.example.tallyup.ui.DateField
import com.example.tallyup.ui.ExpenseColor
import com.example.tallyup.ui.IncomeColor
import com.example.tallyup.ui.LocationSection
import com.example.tallyup.ui.ReceiptPreview
import com.example.tallyup.util.ReceiptStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@Composable
fun QuickExpenseScreen(vm: QuickExpenseViewModel, onClose: () -> Unit, onOpenApp: () -> Unit) {
    val haptic = LocalHapticFeedback.current
    val symbol by vm.symbol.collectAsStateWithLifecycle()
    var shown by remember { mutableStateOf(false) }
    var more by rememberSaveable { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    val accent by animateColorAsState(if (vm.isIncome) IncomeColor else ExpenseColor, tween(250), label = "accent")
    val scrim by animateColorAsState(if (shown) Color.Black.copy(alpha = 0.45f) else Color.Transparent, tween(250), label = "scrim")

    LaunchedEffect(Unit) { shown = true }
    // Keyboard straight on the amount once the form is ready.
    LaunchedEffect(vm.loaded) { if (vm.loaded) { delay(150); try { focus.requestFocus() } catch (_: Exception) {} } }

    // After a save: confirm, buzz once, then either close or clear the form for the next entry.
    LaunchedEffect(vm.saved) {
        val s = vm.saved ?: return@LaunchedEffect
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        delay(if (s.addAnother) 900 else 1500)
        if (vm.saved === s) {
            if (s.addAnother) { vm.resetForNext(); try { focus.requestFocus() } catch (_: Exception) {} } else onClose()
        }
    }

    Box(
        Modifier.fillMaxSize().background(scrim)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {
                // Tapping outside closes only an untouched form, so a stray tap never throws away typing.
                if (vm.amountText.isEmpty() && vm.title.isEmpty() && vm.saved == null) onClose()
            }
    ) {
        AnimatedVisibility(
            visible = shown,
            enter = slideInVertically(spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMediumLow)) { it } + fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
            Surface(
                shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 6.dp,
                modifier = Modifier.fillMaxWidth().statusBarsPadding().imePadding()
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
            ) {
                Box {
                    AnimatedContent(
                        targetState = vm.saved != null,
                        transitionSpec = { fadeIn(tween(200)) togetherWith fadeOut(tween(150)) },
                        label = "phase"
                    ) { done ->
                        if (done) SavedPanel(vm, accent) else {
                            Column(
                                Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding().padding(horizontal = 20.dp, vertical = 16.dp),
                                verticalArrangement = Arrangement.spacedBy(14.dp)
                            ) {
                                Header(vm, accent, onClose)
                                if (!vm.loaded) {
                                    Box(Modifier.fillMaxWidth().height(120.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                                } else if (vm.accounts.isEmpty() || vm.categories.none { it.isIncome == vm.isIncome }) {
                                    SetupNeeded(onOpenApp)
                                } else {
                                    Form(vm, symbol, accent, focus, more, { more = !more }, haptic)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Header(vm: QuickExpenseViewModel, accent: Color, onClose: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.weight(1f)) {
            FilterChip(selected = !vm.isIncome, onClick = { vm.changeIncomeType(false) }, label = { Text("Expense") })
            FilterChip(selected = vm.isIncome, onClick = { vm.changeIncomeType(true) }, label = { Text("Income") })
        }
        IconButton(onClick = onClose) { Icon(Icons.Filled.Close, contentDescription = "Close", tint = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}

@Composable
private fun SetupNeeded(onOpenApp: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Nothing to add to yet", style = MaterialTheme.typography.titleMedium)
        Text(
            "Quick Expense needs at least one account and one category of this type. Open TallyUp once to set them up.",
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Button(onClick = onOpenApp, modifier = Modifier.fillMaxWidth()) { Text("Open TallyUp") }
    }
}

@Composable
private fun ColumnScope.Form(
    vm: QuickExpenseViewModel, symbol: String, accent: Color, focus: FocusRequester,
    more: Boolean, toggleMore: () -> Unit,
    haptic: androidx.compose.ui.hapticfeedback.HapticFeedback
) {
    // Amount
    OutlinedTextField(
        value = vm.amountText,
        onValueChange = { v ->
            if (v.length <= 12 && v.count { it == '.' } <= 1 && v.all { it.isDigit() || it == '.' } &&
                v.substringAfter('.', "").length <= 2
            ) vm.amountText = v
        },
        prefix = { Text(symbol, fontSize = 28.sp, fontWeight = FontWeight.Bold, color = accent) },
        placeholder = { Text("0", fontSize = 28.sp, fontWeight = FontWeight.Bold) },
        textStyle = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Next),
        shape = RoundedCornerShape(20.dp),
        modifier = Modifier.fillMaxWidth().focusRequester(focus)
    )

    // Category
    Text("Category", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    val cats = vm.categories.filter { it.isIncome == vm.isIncome }
    val catState = rememberLazyListState()
    LaunchedEffect(vm.isIncome, vm.categoryId, cats.size) {
        val i = cats.indexOfFirst { it.id == vm.categoryId }
        if (i > 0) catState.animateScrollToItem(i)
    }
    LazyRow(state = catState, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(cats, key = { it.id }) { c ->
            FilterChip(
                selected = c.id == vm.categoryId,
                onClick = { vm.categoryId = c.id },
                leadingIcon = { Icon(AppIcons.get(c.iconKey), contentDescription = null, modifier = Modifier.size(18.dp)) },
                label = { Text(c.name) }
            )
        }
    }

    // Account
    if (vm.accounts.size > 1) {
        Text("Account", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(vm.accounts, key = { it.id }) { a ->
                FilterChip(selected = a.id == vm.accountId, onClick = { vm.accountId = a.id }, label = { Text(a.name) })
            }
        }
    }

    OutlinedTextField(
        value = vm.title, onValueChange = { vm.title = it.take(120) },
        label = { Text("What was it for? (optional)") }, singleLine = true,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done, capitalization = androidx.compose.ui.text.input.KeyboardCapitalization.Sentences),
        keyboardActions = KeyboardActions(onDone = { vm.save(addAnother = false) }),
        shape = RoundedCornerShape(20.dp), modifier = Modifier.fillMaxWidth()
    )

    // More details: date, note, location, receipt
    TextButton(onClick = toggleMore, modifier = Modifier.align(Alignment.Start)) {
        Icon(if (more) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore, contentDescription = null)
        Spacer(Modifier.width(6.dp))
        Text(if (more) "Fewer details" else "More details: date, note, location, receipt")
    }
    AnimatedVisibility(visible = more, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Date", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            DateField(millis = vm.date, onChange = { vm.date = it; vm.dateTouched = true })
            OutlinedTextField(
                value = vm.note, onValueChange = { vm.note = it.take(500) }, label = { Text("Note (optional)") },
                shape = RoundedCornerShape(20.dp), modifier = Modifier.fillMaxWidth()
            )
            Text("Location (optional)", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            LocationSection(place = vm.place, onChange = { vm.place = it }, auto = true)
            Text("Receipt photo (optional)", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            QuickReceiptSection(receipt = vm.receipt, onAttached = vm::attachReceipt, onRemove = vm::removeReceipt)
        }
    }

    vm.error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium) }

    // Save
    val label = (if (vm.isIncome) "Save income" else "Save expense") + (vm.amount?.takeIf { it > 0 }?.let { " · " + com.example.tallyup.util.Fmt.money(symbol, it) } ?: "")
    Button(
        onClick = { vm.save(addAnother = false) },
        enabled = vm.canSave,
        shape = RoundedCornerShape(20.dp),
        modifier = Modifier.fillMaxWidth().height(56.dp)
    ) {
        if (vm.saving) CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
        else Text(label, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
    }
    TextButton(onClick = { vm.save(addAnother = true) }, enabled = vm.canSave, modifier = Modifier.align(Alignment.CenterHorizontally)) {
        Text("Save and add another")
    }
}

/** Confirmation: a check that springs in, what was saved, and Undo while it is still on screen. */
@Composable
private fun SavedPanel(vm: QuickExpenseViewModel, accent: Color) {
    val s = vm.saved ?: return
    var pop by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { pop = true }
    Column(
        Modifier.fillMaxWidth().navigationBarsPadding().padding(28.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        AnimatedVisibility(visible = pop, enter = scaleIn(spring(dampingRatio = 0.45f, stiffness = Spring.StiffnessLow)) + fadeIn()) {
            Box(Modifier.size(72.dp).clip(CircleShape).background(accent), contentAlignment = Alignment.Center) {
                Icon(Icons.Filled.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(40.dp))
            }
        }
        Text(if (vm.isIncome) "Income saved" else "Expense saved", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Text(s.line, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (s.txnId > 0) TextButton(onClick = { vm.undo() }) { Text("Undo") }
        vm.error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
    }
}

/** Camera or gallery receipt for the quick form. Same private storage as the main editor ([ReceiptStore]). */
@Composable
private fun QuickReceiptSection(receipt: String?, onAttached: (String) -> Unit, onRemove: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var pendingCapture by rememberSaveable { mutableStateOf("") }

    fun attach(uri: Uri, cleanup: File? = null) {
        busy = true; message = null
        scope.launch {
            val name = withContext(Dispatchers.IO) { ReceiptStore.copyIn(context, uri) }
            cleanup?.let { ReceiptStore.deleteCapture(it) }
            if (name == null) message = "Couldn't use that image. Try another one." else onAttached(name)
            busy = false
        }
    }

    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val f = if (pendingCapture.isNotEmpty()) File(pendingCapture) else null
        pendingCapture = ""
        if (ok && f != null && f.exists() && f.length() > 0) attach(Uri.fromFile(f), cleanup = f) else ReceiptStore.deleteCapture(f)
    }
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> if (uri != null) attach(uri) }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (receipt != null) ReceiptPreview(receipt)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            OutlinedButton(
                enabled = !busy, shape = RoundedCornerShape(20.dp), modifier = Modifier.weight(1f),
                onClick = {
                    try {
                        val (file, uri) = ReceiptStore.newCaptureTarget(context)
                        pendingCapture = file.path
                        camera.launch(uri)
                    } catch (e: Exception) {
                        message = "No camera app found. Choose a photo from the gallery instead."
                    }
                }
            ) { Icon(Icons.Filled.AddAPhoto, contentDescription = null, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Camera", maxLines = 1) }
            OutlinedButton(
                enabled = !busy, shape = RoundedCornerShape(20.dp), modifier = Modifier.weight(1f),
                onClick = {
                    try { gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
                    catch (e: Exception) { message = "Couldn't open the photo picker." }
                }
            ) { Icon(Icons.Filled.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Gallery", maxLines = 1) }
            if (receipt != null) {
                IconButton(onClick = onRemove, enabled = !busy) {
                    Icon(Icons.Filled.Delete, contentDescription = "Remove receipt", tint = MaterialTheme.colorScheme.error)
                }
            }
        }
        if (busy) Text("Saving photo…", style = MaterialTheme.typography.bodySmall)
        message?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
    }
}
