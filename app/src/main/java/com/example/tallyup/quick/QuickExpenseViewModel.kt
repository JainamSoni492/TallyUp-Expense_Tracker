package com.example.tallyup.quick

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.tallyup.TallyApp
import com.example.tallyup.data.Account
import com.example.tallyup.data.Category
import com.example.tallyup.data.QuickSaver
import com.example.tallyup.util.AutoPlace
import com.example.tallyup.util.Fmt
import com.example.tallyup.util.Place
import com.example.tallyup.util.ReceiptStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.UUID

/**
 * State of the small entry screen. It reads accounts and categories straight from the database and never
 * touches the main app's view model, so opening it does not load the dashboard or any transaction list.
 */
class QuickExpenseViewModel(app: Application) : AndroidViewModel(app) {
    private val tally = app as TallyApp
    private val saver = QuickSaver(tally.realDb, tally.settings)

    val theme = tally.settings.theme.stateIn(viewModelScope, SharingStarted.Eagerly, 0)
    val symbol = tally.settings.currency.stateIn(viewModelScope, SharingStarted.Eagerly, "₹")

    var loaded by mutableStateOf(false); private set
    var accounts by mutableStateOf<List<Account>>(emptyList()); private set
    var categories by mutableStateOf<List<Category>>(emptyList()); private set

    var isIncome by mutableStateOf(false); private set
    var amountText by mutableStateOf("")
    var title by mutableStateOf("")
    var note by mutableStateOf("")
    var date by mutableStateOf(System.currentTimeMillis())
    var dateTouched by mutableStateOf(false)
    var accountId by mutableStateOf(-1L)
    var categoryId by mutableStateOf(-1L)
    var place by mutableStateOf<Place?>(null)
    var receipt by mutableStateOf<String?>(null); private set

    var saving by mutableStateOf(false); private set
    var error by mutableStateOf<String?>(null)

    data class Saved(val txnId: Long, val token: String, val line: String, val addAnother: Boolean)
    var saved by mutableStateOf<Saved?>(null); private set

    private var token = newToken()
    private var defaults: QuickSaver.Defaults? = null
    private var started = false
    /** A receipt file created in this session and not yet owned by a saved transaction. */
    private var unsavedReceipt: String? = null

    private fun newToken() = "qe-" + UUID.randomUUID().toString()

    /** Loads accounts, categories and the remembered choices once; later calls only switch the type. */
    fun start(income: Boolean) {
        if (started) {
            if (saved == null && income != isIncome) changeIncomeType(income)
            return
        }
        started = true
        viewModelScope.launch {
            val db = tally.realDb
            accounts = db.accounts().all()
            categories = db.categories().all()
            val d = saver.defaults()
            defaults = d
            accountId = d.accountId
            isIncome = income
            categoryId = if (income) d.incomeCategoryId else d.expenseCategoryId
            loaded = true
        }
    }

    fun changeIncomeType(income: Boolean) {
        if (income == isIncome) return
        isIncome = income
        val d = defaults
        categoryId = (if (income) d?.incomeCategoryId else d?.expenseCategoryId)
            ?.takeIf { id -> categories.any { it.id == id && it.isIncome == income } }
            ?: categories.firstOrNull { it.isIncome == income }?.id ?: -1L
    }

    val amount: Double? get() = amountText.trim().toDoubleOrNull()?.takeIf { !it.isNaN() && !it.isInfinite() }
    val canSave: Boolean
        get() = loaded && !saving && saved == null && (amount ?: 0.0) > 0.0 &&
                accounts.any { it.id == accountId } && categories.any { it.id == categoryId && it.isIncome == isIncome }

    fun save(addAnother: Boolean) {
        if (!canSave) return
        saving = true
        error = null
        val draft = QuickSaver.Draft(
            token = token, amount = amount!!, isIncome = isIncome, accountId = accountId, categoryId = categoryId,
            title = title, note = note, date = if (dateTouched) date else System.currentTimeMillis(),
            locationName = place?.name, latitude = place?.lat, longitude = place?.lon, receiptPath = receipt
        )
        viewModelScope.launch {
            try {
                // No place chosen: add where you are now, by default.
                val auto = if (draft.locationName == null) kotlinx.coroutines.withTimeoutOrNull(5_000) {
                    runCatching { AutoPlace.resolve(tally, fast = true) }.getOrNull()
                } else null
                val toSave = if (auto == null) draft else draft.copy(locationName = auto.name, latitude = auto.lat, longitude = auto.lon)
                when (val r = saver.save(toSave)) {
                    is QuickSaver.Result.Saved -> {
                        unsavedReceipt = null // now belongs to the transaction
                        saved = Saved(
                            r.txn.id, draft.token,
                            (if (draft.isIncome) "+" else "") + Fmt.money(symbol.value, r.txn.amount) + " · " + r.categoryName + " · " + r.accountName,
                            addAnother
                        )
                    }
                    is QuickSaver.Result.Duplicate -> {
                        unsavedReceipt = null
                        saved = Saved(r.txn?.id ?: -1L, draft.token, "Already saved", addAnother)
                    }
                    is QuickSaver.Result.Invalid -> error = r.message
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                error = "Couldn't save. Nothing was changed."
            } finally {
                saving = false
            }
        }
    }

    fun undo() {
        val s = saved ?: return
        if (s.txnId < 0) return
        viewModelScope.launch {
            val ok = try { saver.undo(s.txnId, s.token) } catch (e: Exception) { false }
            if (ok) {
                // The row is gone, so the receipt file it pointed to is orphaned: drop it and start a new token.
                receipt?.let { discardFile(it) }
                receipt = null
                token = newToken()
                saved = null
                error = null
            } else {
                error = "Couldn't undo. Open the app to delete it."
            }
        }
    }

    /** Clears the form for another entry but keeps the type, account and category (the sensible defaults). */
    fun resetForNext() {
        amountText = ""; title = ""; note = ""; place = null; receipt = null
        dateTouched = false; date = System.currentTimeMillis()
        token = newToken()
        saved = null
        error = null
    }

    fun attachReceipt(name: String) {
        receipt?.takeIf { it == unsavedReceipt }?.let { discardFile(it) }
        receipt = name
        unsavedReceipt = name
    }

    fun removeReceipt() {
        receipt?.takeIf { it == unsavedReceipt }?.let { discardFile(it) }
        if (receipt == unsavedReceipt) unsavedReceipt = null
        receipt = null
    }

    private fun discardFile(name: String) {
        val ctx = tally.applicationContext
        viewModelScope.launch(Dispatchers.IO) { ReceiptStore.delete(ctx, name) }
    }

    override fun onCleared() {
        // The screen was closed without saving: do not leave a photo nobody references.
        unsavedReceipt?.let { ReceiptStore.delete(tally.applicationContext, it) }
        super.onCleared()
    }
}
