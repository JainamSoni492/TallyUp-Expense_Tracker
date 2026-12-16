package com.example.tallyup.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.tallyup.TallyApp
import com.example.tallyup.data.Account
import com.example.tallyup.data.AssetItem
import com.example.tallyup.data.BalanceMove
import com.example.tallyup.data.Goal
import com.example.tallyup.data.Loan
import com.example.tallyup.data.Pending
import com.example.tallyup.data.PendingInput
import com.example.tallyup.data.PendingRepo
import com.example.tallyup.data.Person
import com.example.tallyup.data.ToolError
import com.example.tallyup.data.ToolsRepository
import com.example.tallyup.data.BillDraft
import com.example.tallyup.data.Category
import com.example.tallyup.data.Recurring
import com.example.tallyup.data.Seed
import com.example.tallyup.data.Txn
import com.example.tallyup.util.BackupDetect
import com.example.tallyup.util.BackupJson
import com.example.tallyup.util.Bundle
import com.example.tallyup.util.BundlePlan
import com.example.tallyup.util.BundlePlanner
import com.example.tallyup.util.BundleSource
import com.example.tallyup.util.DateRange
import com.example.tallyup.util.ImportKind
import com.example.tallyup.util.RowStatus
import com.example.tallyup.util.Fmt
import com.example.tallyup.util.Ledger
import com.example.tallyup.util.Period
import com.example.tallyup.util.Periods
import com.example.tallyup.util.Money
import com.example.tallyup.util.ReceiptStore
import androidx.room.withTransaction
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.YearMonth

/** One-shot message for the root snackbar. [undo] carries a deleted row so it can be restored. */
data class UiEvent(val message: String, val actionLabel: String? = null, val undo: Txn? = null)

sealed interface TxnLoad {
    data object Loading : TxnLoad
    data class Done(val txn: Txn?) : TxnLoad
}

val ALL_TIME = DateRange(Long.MIN_VALUE, Long.MAX_VALUE, "All time")

class MainViewModel(app: Application) : AndroidViewModel(app) {
    private val db = (app as TallyApp).db
    private val store = (app as TallyApp).settings

    private val _events = MutableSharedFlow<UiEvent>(extraBufferCapacity = 16)
    val events: SharedFlow<UiEvent> = _events.asSharedFlow()

    // ---- data ----
    val accounts: StateFlow<List<Account>> =
        combine(db.accounts().observeAll(), store.accountOrder) { list, order ->
            val rank = order.split(',').mapNotNull { it.trim().toLongOrNull() }.withIndex().associate { it.value to it.index }
            list.sortedWith(compareBy({ rank[it.id] ?: Int.MAX_VALUE }, { it.id }))
        }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /** Saves the order the account cards are shown in. */
    fun setAccountOrder(ids: List<Long>) {
        viewModelScope.launch { store.setAccountOrder(ids.joinToString(",")) }
    }
    val categories: StateFlow<List<Category>> =
        db.categories().observeAll().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val transactions: StateFlow<List<Txn>> =
        db.txns().observeAll().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val recurring: StateFlow<List<Recurring>> =
        db.recurring().observeAll().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    // ---- settings ----
    val theme: StateFlow<Int> = store.theme.stateIn(viewModelScope, SharingStarted.Eagerly, 0)
    val currency: StateFlow<String> = store.currency.stateIn(viewModelScope, SharingStarted.Eagerly, "₹")
    val lastAccount: StateFlow<Long> = store.lastAccount.stateIn(viewModelScope, SharingStarted.Eagerly, -1L)
    val dashboardLayout: StateFlow<String> = store.dashboardLayout.stateIn(viewModelScope, SharingStarted.Eagerly, "")

    // ---- filters ----
    val period = MutableStateFlow(Period.MONTH)
    val offset = MutableStateFlow(0)
    val query = MutableStateFlow("")
    /** 0 = all, 1 = expense, 2 = income */
    val typeFilter = MutableStateFlow(0)
    val overviewIncome = MutableStateFlow(false)

    val range: StateFlow<DateRange> = combine(period, offset) { p, o -> Periods.range(p, o) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, Periods.range(Period.MONTH, 0))

    /** Income and expense rows in the selected period. Transfers are excluded: they are not spending or earning. */
    val inRange: StateFlow<List<Txn>> = combine(transactions, range) { all, r ->
        all.filter { it.date >= r.start && it.date < r.end && !it.isTransfer }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    // List screen filters (the period range above is overridden when [customRange] is set)
    /** 0 = any category */
    val categoryFilter = MutableStateFlow(0L)
    /** 0 newest, 1 oldest, 2 highest amount, 3 lowest amount */
    val sort = MutableStateFlow(0)
    /** Custom date range or [ALL_TIME]; null means "use the period selector". */
    val customRange = MutableStateFlow<DateRange?>(null)

    private data class ListQuery(val range: DateRange, val type: Int, val category: Long, val q: String, val sort: Int)

    @OptIn(ExperimentalCoroutinesApi::class)
    val listItems: StateFlow<List<Txn>> =
        combine(range, customRange, typeFilter, categoryFilter, query) { r, c, t, cat, q ->
            ListQuery(c ?: r, t, cat, q.trim(), 0)
        }.combine(sort) { f, s -> f.copy(sort = s) }
            .flatMapLatest { f ->
                db.txns().observeFiltered(
                    f.range.start, f.range.end, f.type, f.category,
                    if (f.q.isEmpty()) 0 else 1, likePattern(f.q), f.sort
                )
            }
            .catch {
                _events.tryEmit(UiEvent("Couldn't load transactions."))
                emit(emptyList())
            }
            .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    fun clearFilters() {
        typeFilter.value = 0
        categoryFilter.value = 0L
        query.value = ""
        customRange.value = null
    }

    private fun likePattern(q: String): String =
        "%" + q.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%"

    /** Account whose card is in front on the Accounts tab (0 = none). Lets the + button preselect it. */
    val focusedAccount = MutableStateFlow(0L)

    // ---- Money & Tools data ----
    val repo = ToolsRepository(db)
    private val pendingRepo = PendingRepo(db)

    /** All pending money (to give / to get), newest first. */
    val pendings: StateFlow<List<Pending>> =
        db.pendings().observeAll().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    suspend fun pendingOfTxn(txnId: Long): Pending? = db.pendings().forTxn(txnId)

    fun addPending(name: String, amount: Double, toGive: Boolean, accountId: Long?, note: String, onDone: (Boolean) -> Unit = {}) =
        act("Pending added", onDone) { pendingRepo.add(name, amount, toGive, accountId, note) }

    /** Given / Got: changes the linked transaction (or creates one for manual entries) and reduces the pending. */
    fun settlePending(id: Long, amount: Double, onDone: (Boolean) -> Unit = {}) =
        act("Updated", onDone) { pendingRepo.settle(id, amount) }

    fun ignorePending(id: Long) = act("Pending cleared") { pendingRepo.ignore(id) }

    /** Loan, bill and settlement money movements; they sit on top of transactions in every balance. */
    val moves: StateFlow<List<BalanceMove>> =
        db.tools().observeMoves().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    @Suppress("UNCHECKED_CAST")
    val tools: StateFlow<ToolsData> = combine(
        listOf<Flow<List<Any>>>(
            db.tools().observePeople(), db.tools().observeBudgets(), db.tools().observeLoans(),
            db.tools().observeLoanPayments(), db.tools().observeGoals(), db.tools().observeGoalEntries(),
            db.tools().observeBills(), db.tools().observeShares(), db.tools().observeSettlements(),
            db.tools().observeLabels(), db.tools().observeTxnLabels(), db.tools().observeTxnPeople(),
            db.tools().observeAssetItems(), db.tools().observeAssetValues(), db.tools().observeMoves()
        )
    ) { a ->
        ToolsData(
            people = a[0] as List<com.example.tallyup.data.Person>,
            budgets = a[1] as List<com.example.tallyup.data.Budget>,
            loans = a[2] as List<Loan>,
            payments = a[3] as List<com.example.tallyup.data.LoanPayment>,
            goals = a[4] as List<Goal>,
            goalEntries = a[5] as List<com.example.tallyup.data.GoalEntry>,
            bills = a[6] as List<com.example.tallyup.data.Bill>,
            shares = a[7] as List<com.example.tallyup.data.BillShare>,
            settlements = a[8] as List<com.example.tallyup.data.Settlement>,
            labels = a[9] as List<com.example.tallyup.data.Label>,
            txnLabels = a[10] as List<com.example.tallyup.data.TxnLabel>,
            txnPeople = a[11] as List<com.example.tallyup.data.TxnPerson>,
            assets = a[12] as List<AssetItem>,
            assetValues = a[13] as List<com.example.tallyup.data.AssetValue>,
            moves = a[14] as List<BalanceMove>
        )
    }.stateIn(viewModelScope, SharingStarted.Eagerly, ToolsData())

    /** account id -> current balance: starting balance + every transaction + every balance move (see [Ledger]). */
    val balances: StateFlow<Map<Long, Double>> = combine(accounts, transactions, moves) { accs, txns, mv ->
        Ledger.balances(accs, txns, mv)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyMap())

    /**
     * Runs one repository call. A broken rule ([ToolError]) is shown as a message and nothing is changed;
     * anything unexpected shows a generic message. [onDone] receives true on success.
     */
    fun act(success: String? = null, onDone: (Boolean) -> Unit = {}, block: suspend () -> Unit) {
        viewModelScope.launch {
            val ok = try {
                block()
                if (success != null) _events.tryEmit(UiEvent(success))
                true
            } catch (e: CancellationException) {
                throw e
            } catch (e: ToolError) {
                _events.tryEmit(UiEvent(e.message ?: "Couldn't save that."))
                false
            } catch (e: Exception) {
                _events.tryEmit(UiEvent("Something went wrong. Nothing was changed."))
                false
            }
            onDone(ok)
        }
    }

    /** Transactions that belong in [accountId]'s history: its own entries and transfers in or out, newest first. */
    fun accountHistory(accountId: Long): Flow<List<Txn>> =
        transactions.map { all -> all.filter { Ledger.affects(it, accountId) } }

    fun setPeriod(p: Period) {
        period.value = p
        offset.value = 0
    }

    // ---- transactions ----
    /** Result of a save/delete is reported through [onDone]; failures also raise a snackbar event. */
    fun saveTxn(t: Txn, pending: PendingInput? = null, onDone: (Boolean) -> Unit = {}) {
        viewModelScope.launch {
            val ok = try {
                var row = t.copy(amount = Money.round(t.amount))
                if (row.transferAccountId != null) {
                    // Normalise and validate transfers so a bad row can never reach the database.
                    row = row.copy(isIncome = false, categoryId = 0L)
                    val known = accounts.value.map { it.id }.toSet()
                    check(row.transferAccountId != row.accountId) { "Source and target must differ" }
                    check(row.accountId in known && row.transferAccountId!! in known) { "Unknown account" }
                }
                if (pending != null) pendingRepo.validateForTxn(row.amount, pending)
                var savedId = row.id
                if (row.id == 0L) {
                    savedId = db.txns().insert(row)
                } else {
                    if (repo.isBillTxn(row.id)) throw ToolError("This is your share of a split bill. Change it from the bill.")
                    // The editor rebuilds the row, so carry over the identity used by imports/backups.
                    val prior = db.txns().getById(row.id)
                    row = row.copy(
                        externalId = db.txns().externalIdOf(row.id),
                        recurringId = prior?.recurringId, recurringDue = prior?.recurringDue
                    )
                    check(db.txns().update(row) == 1) { "Transaction no longer exists" }
                }
                if (pending != null) {
                    val p = if (row.isTransfer) PendingInput("", 0.0) else pending
                    pendingRepo.saveForTxn(savedId, row.isIncome, p, row.date)
                }
                store.setLastAccount(row.accountId)
                _events.tryEmit(UiEvent(if (t.id == 0L) "Transaction added" else "Transaction updated"))
                true
            } catch (e: CancellationException) {
                throw e
            } catch (e: ToolError) {
                _events.tryEmit(UiEvent(e.message ?: "Couldn't save the transaction."))
                false
            } catch (e: Exception) {
                _events.tryEmit(UiEvent("Couldn't save the transaction. Nothing was changed."))
                false
            }
            onDone(ok)
        }
    }

    fun deleteTxn(t: Txn, onDone: (Boolean) -> Unit = {}) {
        viewModelScope.launch {
            val ok = try {
                if (repo.isBillTxn(t.id)) throw ToolError("This is your share of a split bill. Delete the bill instead.")
                db.withTransaction {
                    check(db.txns().delete(t) == 1) { "Transaction no longer exists" }
                    pendingRepo.deleteForTxn(t.id)
                    repo.forgetTxn(t.id)
                }
                _events.tryEmit(UiEvent("Transaction deleted", actionLabel = "Undo", undo = t))
                true
            } catch (e: CancellationException) {
                throw e
            } catch (e: ToolError) {
                _events.tryEmit(UiEvent(e.message ?: "Couldn't delete the transaction."))
                false
            } catch (e: Exception) {
                _events.tryEmit(UiEvent("Couldn't delete the transaction."))
                false
            }
            onDone(ok)
        }
    }

    /** Undo for delete: re-inserts the row with its original id. */
    fun restoreTxn(t: Txn) {
        viewModelScope.launch {
            try {
                db.txns().insert(t)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _events.tryEmit(UiEvent("Couldn't restore the transaction."))
            }
        }
    }

    suspend fun getTxn(id: Long): Txn? = db.txns().getById(id)

    fun observeTxn(id: Long): Flow<TxnLoad> =
        db.txns().observeById(id)
            .map<Txn?, TxnLoad> { TxnLoad.Done(it) }
            .catch { emit(TxnLoad.Done(null)) }

    // ---- accounts ----
    fun saveAccount(a: Account, onDone: (Boolean) -> Unit = {}) {
        viewModelScope.launch {
            val ok = try {
                if (a.id == 0L) db.accounts().insert(a) else db.accounts().update(a)
                true
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _events.tryEmit(UiEvent("Couldn't save the account."))
                false
            }
            onDone(ok)
        }
    }

    /** How many transactions (including incoming transfers) and recurring entries still point at [accountId]. */
    suspend fun accountUsage(accountId: Long): Pair<Int, Int> =
        db.txns().countForAccount(accountId) to
            (db.recurring().countForAccount(accountId) + repo.accountReferences(accountId))

    /**
     * Deletes an account only when nothing links to it, or after moving every linked transaction and
     * recurring entry to [moveTo]. Both steps run in one database transaction so a failure changes nothing.
     */
    fun deleteAccount(a: Account, moveTo: Long?, onDone: (Boolean) -> Unit = {}) {
        viewModelScope.launch {
            val ok = try {
                db.withTransaction {
                    val (txns, recs) = accountUsage(a.id)
                    if (txns + recs > 0) {
                        check(moveTo != null && moveTo != a.id && db.accounts().observeAll().first().any { it.id == moveTo }) {
                            "Linked transactions need a destination account"
                        }
                        db.txns().reassignAccount(a.id, moveTo)
                        db.txns().reassignTransferTarget(a.id, moveTo)
                        db.recurring().reassignAccount(a.id, moveTo)
                        repo.reassignAccount(a.id, moveTo)
                    }
                    db.accounts().delete(a)
                }
                _events.tryEmit(UiEvent("Account deleted"))
                true
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _events.tryEmit(UiEvent("Couldn't delete the account. Nothing was changed."))
                false
            }
            onDone(ok)
        }
    }

    // ---- categories ----
    /** [onSaved] receives the saved category's id (the new row id for an insert). */
    fun saveCategory(c: Category, onSaved: (Long) -> Unit = {}) {
        viewModelScope.launch {
            try {
                val id = if (c.id == 0L) db.categories().insert(c) else { db.categories().update(c); c.id }
                onSaved(id)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _events.tryEmit(UiEvent("Couldn't save the category."))
            }
        }
    }

    /** How many transactions and recurring entries use [categoryId]. */
    suspend fun categoryUsage(categoryId: Long): Pair<Int, Int> =
        db.txns().countForCategory(categoryId) to
            (db.recurring().countForCategory(categoryId) + repo.billsInCategory(categoryId))

    /**
     * Deletes a category only when nothing uses it, or after moving every transaction and recurring
     * entry to [moveTo] (which must be a different category of the same type). One database
     * transaction: on any failure nothing changes.
     */
    fun deleteCategory(c: Category, moveTo: Long?, onDone: (Boolean) -> Unit = {}) {
        viewModelScope.launch {
            val ok = try {
                db.withTransaction {
                    val (txns, recs) = categoryUsage(c.id)
                    if (txns + recs > 0) {
                        val target = db.categories().observeAll().first().firstOrNull { it.id == moveTo }
                        check(target != null && target.id != c.id && target.isIncome == c.isIncome) {
                            "Used categories need a destination of the same type"
                        }
                        db.txns().reassignCategory(c.id, target.id)
                        db.recurring().reassignCategory(c.id, target.id)
                        repo.reassignCategory(c.id, target.id)
                    } else {
                        repo.reassignCategory(c.id, null)
                    }
                    db.categories().delete(c)
                }
                _events.tryEmit(UiEvent("Category deleted"))
                true
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _events.tryEmit(UiEvent("Couldn't delete the category. Nothing was changed."))
                false
            }
            onDone(ok)
        }
    }

    // ---- CSV import ----
    /** Result shown on the final summary screen. */
    data class ImportResult(
        val imported: Int,
        val skippedDuplicates: Int,
        val skippedInvalid: Int,
        val failedRows: Int,
        val createdAccounts: Int,
        val createdCategories: Int,
        val error: String? = null,
        val importedRecurring: Int = 0
    )

    /** Reads and parses [uri] off the main thread. Throws on unreadable files; the caller shows the message. */
    suspend fun readCsv(uri: Uri): List<com.example.tallyup.util.CsvParser.Row> = withContext(Dispatchers.IO) {
        val input = getApplication<Application>().contentResolver.openInputStream(uri)
            ?: error("Couldn't open the file")
        input.bufferedReader(Charsets.UTF_8).use { com.example.tallyup.util.CsvParser.parse(it) }
    }

    suspend fun analyseCsv(
        rows: List<com.example.tallyup.util.CsvParser.Row>,
        mapping: com.example.tallyup.util.ColumnMapping,
        defaultAccountName: String,
        monthFirst: Boolean
    ): com.example.tallyup.util.ImportAnalysis = withContext(Dispatchers.Default) {
        com.example.tallyup.util.CsvImport.analyse(
            rows, mapping, accounts.value, categories.value, transactions.value, defaultAccountName, monthFirst
        )
    }

    /**
     * Saves the reviewed rows in ONE database transaction. Only VALID rows are imported, plus any
     * duplicate rows whose line number is in [includeDuplicateLines]. If anything throws, Room rolls
     * the whole thing back, so there is never a half-finished import.
     */
    suspend fun commitImport(
        analysis: com.example.tallyup.util.ImportAnalysis,
        includeDuplicateLines: Set<Int>,
        createMissing: Boolean
    ): ImportResult = withContext(Dispatchers.IO) {
        val invalid = analysis.rows.count { it.status == com.example.tallyup.util.RowStatus.INVALID }
        val dupSkipped = analysis.rows.count {
            (it.status == com.example.tallyup.util.RowStatus.DUPLICATE_EXISTING ||
                it.status == com.example.tallyup.util.RowStatus.DUPLICATE_IN_FILE) && it.line !in includeDuplicateLines
        }
        val toImport = analysis.rows.filter {
            it.status == com.example.tallyup.util.RowStatus.VALID || it.line in includeDuplicateLines
        }
        try {
            var newAccounts = 0
            var newCategories = 0
            var failed = 0
            var saved = 0
            db.withTransaction {
                fun n(s: String) = s.trim().lowercase()
                val accByName = db.accounts().observeAll().first().associateBy { n(it.name) }.toMutableMap()
                val catList = db.categories().observeAll().first().toMutableList()

                suspend fun accountId(name: String): Long? {
                    accByName[n(name)]?.let { return it.id }
                    if (!createMissing) return null
                    val a = Account(
                        name = name.trim().take(40), type = "BANK", color = Palette.colors.first(),
                        iconKey = accountTypeIcon("BANK"), initialBalance = 0.0
                    )
                    val id = db.accounts().insert(a)
                    accByName[n(name)] = a.copy(id = id)
                    newAccounts++
                    return id
                }

                suspend fun categoryId(name: String, income: Boolean): Long {
                    val wanted = name.trim()
                    if (wanted.isNotEmpty()) {
                        catList.firstOrNull { it.isIncome == income && n(it.name) == n(wanted) }?.let { return it.id }
                    }
                    // Unknown or blank category: create it when allowed, otherwise use the "Other" bucket.
                    val target = if (wanted.isNotEmpty() && createMissing) wanted.take(40) else if (income) "Other income" else "Other"
                    catList.firstOrNull { it.isIncome == income && n(it.name) == n(target) }?.let { return it.id }
                    val c = Category(
                        name = target, iconKey = "more",
                        color = Palette.colors[catList.size % Palette.colors.size], isIncome = income
                    )
                    val id = db.categories().insert(c)
                    catList.add(c.copy(id = id))
                    newCategories++
                    return id
                }

                val batch = ArrayList<Txn>(toImport.size)
                for (r in toImport) {
                    val from = accountId(r.accountName)
                    val to = if (r.kind == com.example.tallyup.util.ImportKind.TRANSFER) accountId(r.transferToName) else null
                    if (from == null || (r.kind == com.example.tallyup.util.ImportKind.TRANSFER && to == null)) { failed++; continue }
                    if (to != null && to == from) { failed++; continue }
                    val income = r.kind == com.example.tallyup.util.ImportKind.INCOME
                    batch.add(
                        Txn(
                            title = r.title.ifBlank { "Imported" }.take(120),
                            amount = Money.round(r.amount),
                            isIncome = income,
                            accountId = from,
                            categoryId = if (to != null) 0L else categoryId(r.categoryName, income),
                            date = r.date,
                            note = r.note,
                            transferAccountId = to
                        )
                    )
                }
                db.txns().insertAll(batch)
                saved = batch.size
            }
            ImportResult(saved, dupSkipped, invalid, failed, newAccounts, newCategories)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            ImportResult(0, dupSkipped, invalid, toImport.size, 0, 0, error = "Import failed and was rolled back. Nothing was saved.")
        }
    }

    // ---- JSON backup: export / import ----
    /**
     * Writes a complete, restorable backup to [uri]. Rows without an external id get one first (inside the
     * same database transaction as the read) so later exports and re-imports recognise the same rows.
     */
    fun exportJson(uri: Uri, onDone: (Boolean) -> Unit) {
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    val text = db.withTransaction {
                        db.txns().assignMissingExternalIds()
                        BackupJson.encode(
                            db.accounts().all(), db.categories().all(), db.txns().all(),
                            db.recurring().all(), System.currentTimeMillis(), repo.extrasSource()
                        )
                    }
                    val out = getApplication<Application>().contentResolver.openOutputStream(uri, "wt")
                        ?: error("Couldn't open the destination")
                    out.bufferedWriter(Charsets.UTF_8).use { it.write(text) }
                    true
                }.getOrDefault(false)
            }
            onDone(ok)
        }
    }

    /** Reads and recognises a JSON backup. Throws [com.example.tallyup.util.BackupFormatException] with a readable message. */
    suspend fun readBackup(uri: Uri): Bundle = withContext(Dispatchers.IO) {
        val input = getApplication<Application>().contentResolver.openInputStream(uri) ?: error("Couldn't open the file")
        val text = input.bufferedReader(Charsets.UTF_8).use { it.readText() }
        BackupDetect.read(text)
    }

    suspend fun planBackup(bundle: Bundle): BundlePlan = withContext(Dispatchers.Default) {
        BundlePlanner.plan(bundle, db.accounts().all(), db.categories().all(), db.txns().all(), db.recurring().all())
    }

    /**
     * Saves a reviewed backup in ONE database transaction (any failure rolls everything back).
     * Existing accounts/categories are matched by name and reused; missing ones are created. Valid rows are
     * imported plus any duplicate rows whose [BundleRow] index is in [includeDuplicateIndexes]. Nothing existing is
     * changed or deleted, except that an EMPTY existing account (e.g. the starter "Cash") adopts a backup's
     * starting balance so a restore reproduces the original balances.
     */
    suspend fun commitBackup(plan: BundlePlan, includeDuplicateIndexes: Set<Int>, includeRecurringDuplicates: Boolean = false): ImportResult =
        withContext(Dispatchers.IO) {
            val invalid = plan.rows.count { it.status == RowStatus.INVALID }
            val dupSkipped = plan.rows.count {
                (it.status == RowStatus.DUPLICATE_EXISTING || it.status == RowStatus.DUPLICATE_IN_FILE) &&
                    it.txn.index !in includeDuplicateIndexes
            }
            val toImport = plan.rows.filter { it.status == RowStatus.VALID || it.txn.index in includeDuplicateIndexes }
            try {
                var newAccounts = 0
                var newCategories = 0
                var failed = 0
                var saved = 0
                var savedRecurring = 0
                db.withTransaction {
                    fun n(s: String) = s.trim().lowercase()

                    // accounts
                    val accByName = db.accounts().all().associateBy { n(it.name) }.toMutableMap()
                    val accId = HashMap<String, Long>()
                    for (ap in plan.accounts) {
                        val b = ap.account
                        val ex = accByName[n(b.name)]
                        accId[b.ref] = if (ex != null) {
                            if (plan.bundle.source == BundleSource.TALLYUP && b.initialBalance != 0.0 &&
                                ex.initialBalance == 0.0 && db.txns().countForAccount(ex.id) + db.recurring().countForAccount(ex.id) == 0
                            ) {
                                db.accounts().update(ex.copy(initialBalance = b.initialBalance))
                            }
                            ex.id
                        } else {
                            val a = Account(
                                name = b.name, type = b.type, color = b.color ?: Palette.colors[accByName.size % Palette.colors.size],
                                iconKey = b.iconKey ?: accountTypeIcon(b.type), initialBalance = b.initialBalance, holder = b.holder
                            )
                            val id = db.accounts().insert(a)
                            accByName[n(b.name)] = a.copy(id = id)
                            newAccounts++
                            id
                        }
                    }

                    // categories (all of them, used or not)
                    val catList = db.categories().all().toMutableList()
                    suspend fun categoryFor(name: String?, income: Boolean, color: Long?, icon: String?): Long {
                        val wanted = name?.trim().orEmpty()
                        val target = wanted.ifEmpty { if (income) "Other income" else "Other" }
                        catList.firstOrNull { it.isIncome == income && n(it.name) == n(target) }?.let { return it.id }
                        val c = Category(
                            name = target.take(40), iconKey = icon ?: "more",
                            color = color ?: Palette.colors[catList.size % Palette.colors.size], isIncome = income
                        )
                        val id = db.categories().insert(c)
                        catList.add(c.copy(id = id))
                        newCategories++
                        return id
                    }
                    for (cp in plan.categories) {
                        categoryFor(cp.category.name, cp.category.isIncome, cp.category.color, cp.category.iconKey)
                    }
                    val catByRef = plan.bundle.categories.associateBy { it.ref }
                    suspend fun categoryForRef(ref: String?, income: Boolean): Long {
                        val b = catByRef[ref]
                        return if (b != null && b.isIncome == income) categoryFor(b.name, income, b.color, b.iconKey)
                        else categoryFor(b?.name, income, null, null)
                    }

                    // transactions
                    val batch = ArrayList<Txn>(toImport.size)
                    for (row in toImport) {
                        val t = row.txn
                        val from = accId[t.accountRef]
                        val to = t.toAccountRef?.let { accId[it] }
                        val transfer = t.kind == ImportKind.TRANSFER
                        if (from == null || (transfer && (to == null || to == from))) { failed++; continue }
                        val income = t.kind == ImportKind.INCOME
                        batch.add(
                            Txn(
                                title = t.title, amount = t.amount, isIncome = income,
                                accountId = from, categoryId = if (transfer) 0L else categoryForRef(t.categoryRef, income),
                                date = t.date, note = t.note, locationName = t.locationName,
                                latitude = t.latitude, longitude = t.longitude,
                                transferAccountId = if (transfer) to else null, externalId = t.externalId
                            )
                        )
                    }
                    db.txns().insertAll(batch)
                    saved = batch.size

                    // recurring entries (own backups only)
                    val recs = ArrayList<Recurring>()
                    for (r in plan.recurring) {
                        if (r.status == RowStatus.INVALID) continue
                        if (r.status != RowStatus.VALID && !includeRecurringDuplicates) continue
                        val from = accId[r.item.accountRef] ?: continue
                        recs.add(
                            Recurring(
                                title = r.item.title, amount = r.item.amount, isIncome = r.item.isIncome, accountId = from,
                                categoryId = categoryForRef(r.item.categoryRef, r.item.isIncome),
                                frequency = r.item.frequency, nextDue = r.item.nextDue, active = r.item.active,
                                startDate = r.item.startDate.takeIf { it > 0L } ?: r.item.nextDue, endDate = r.item.endDate
                            )
                        )
                    }
                    db.recurring().insertAll(recs)
                    savedRecurring = recs.size

                    // Money & Tools data from a v2 backup (additive, matched by uid; see ToolsRepository.restoreExtras)
                    plan.bundle.extras?.let { x ->
                        val txnIds = db.txns().all().mapNotNull { t -> t.externalId?.let { it to t.id } }.toMap()
                        repo.restoreExtras(
                            x,
                            accountId = { ref -> accId[ref] },
                            categoryId = { ref -> catByRef[ref]?.let { c -> categoryFor(c.name, c.isIncome, c.color, c.iconKey) } },
                            txnIdByUid = txnIds
                        )
                    }
                }
                ImportResult(saved, dupSkipped, invalid, failed, newAccounts, newCategories, importedRecurring = savedRecurring)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                ImportResult(0, dupSkipped, invalid, toImport.size, 0, 0, error = "Import failed and was rolled back. Nothing was saved.")
            }
        }

    // ---- recurring ----
    fun saveRecurring(r: Recurring, onDone: (Boolean) -> Unit = {}) {
        act(onDone = onDone) {
            repo.saveRecurring(r)
            processRecurring()
        }
    }

    fun deleteRecurring(r: Recurring) {
        act { db.recurring().delete(r) }
    }

    /** Pause, or resume (optionally skipping what was missed while paused). */
    fun setRecurringActive(r: Recurring, active: Boolean, skipMissed: Boolean = false) {
        act {
            repo.setRecurringActive(r.id, active, skipMissed, System.currentTimeMillis())
            if (active) processRecurring()
        }
    }

    /** Posts everything that came due. Called on app open and every time the app returns to the foreground. */
    fun refreshRecurring() {
        viewModelScope.launch {
            try {
                processRecurring()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Nothing was posted (one transaction); the next open tries again.
            }
        }
    }

    private suspend fun processRecurring() {
        val n = repo.processRecurring(System.currentTimeMillis())
        if (n > 0) _events.tryEmit(UiEvent(if (n == 1) "Posted 1 recurring transaction" else "Posted $n recurring transactions"))
    }

    // ---- budgets ----
    fun setBudget(categoryId: Long, month: YearMonth, amount: Double, onDone: (Boolean) -> Unit = {}) =
        act(onDone = onDone) { repo.setBudget(categoryId, month, amount) }

    // ---- people ----
    fun savePerson(id: Long, name: String, note: String, iconKey: String? = null, onDone: (Boolean) -> Unit = {}) =
        act(onDone = onDone) { repo.savePerson(id, name, note, iconKey) }

    fun deletePerson(id: Long, onDone: (Boolean) -> Unit = {}) =
        act("Person deleted", onDone) { repo.deletePerson(id) }

    // ---- loans ----
    fun saveLoan(loan: Loan, personName: String, onDone: (Boolean) -> Unit = {}) =
        act(onDone = onDone) { repo.saveLoan(loan, personName) }

    fun deleteLoan(id: Long, onDone: (Boolean) -> Unit = {}) =
        act("Loan deleted", onDone) { repo.deleteLoan(id) }

    fun addLoanPayment(loanId: Long, amount: Double, date: Long, accountId: Long?, note: String, onDone: (Boolean) -> Unit = {}) =
        act("Repayment recorded", onDone) { repo.addPayment(loanId, amount, date, accountId, note) }

    fun deleteLoanPayment(id: Long) = act("Repayment removed") { repo.deletePayment(id) }

    // ---- goals ----
    fun saveGoal(g: Goal, onDone: (Boolean) -> Unit = {}) = act(onDone = onDone) { repo.saveGoal(g) }

    fun deleteGoal(id: Long, onDone: (Boolean) -> Unit = {}) = act("Goal deleted", onDone) { repo.deleteGoal(id) }

    fun addGoalEntry(goalId: Long, amount: Double, withdrawal: Boolean, date: Long, note: String, onDone: (Boolean) -> Unit = {}) =
        act(if (withdrawal) "Withdrawal recorded" else "Contribution recorded", onDone) {
            repo.addGoalEntry(goalId, amount, withdrawal, date, note)
        }

    fun deleteGoalEntry(id: Long) = act { repo.deleteGoalEntry(id) }

    // ---- bills ----
    fun createBill(d: BillDraft, onDone: (Boolean) -> Unit = {}) = act("Bill saved", onDone) { repo.createBill(d) }

    fun updateBillInfo(id: Long, title: String, note: String, onDone: (Boolean) -> Unit = {}) =
        act(onDone = onDone) { repo.updateBillInfo(id, title, note) }

    fun deleteBill(id: Long, onDone: (Boolean) -> Unit = {}) = act("Bill deleted", onDone) { repo.deleteBill(id) }

    fun addSettlement(from: Long, to: Long, amount: Double, date: Long, accountId: Long?, note: String, onDone: (Boolean) -> Unit = {}) =
        act("Settlement recorded", onDone) { repo.addSettlement(from, to, amount, date, accountId, note) }

    fun deleteSettlement(id: Long) = act("Settlement removed") { repo.deleteSettlement(id) }

    // ---- labels / people on transactions / places ----
    fun saveLabel(id: Long, name: String, color: Long, iconKey: String? = null, onDone: (Boolean) -> Unit = {}) =
        act(onDone = onDone) { repo.saveLabel(id, name, color, iconKey) }

    fun deleteLabel(id: Long) = act("Label deleted") { repo.deleteLabel(id) }

    fun setTxnLabel(txnId: Long, labelId: Long, on: Boolean) = act { repo.setTxnLabel(txnId, labelId, on) }

    fun setTxnPerson(txnId: Long, personId: Long, on: Boolean) = act { repo.setTxnPerson(txnId, personId, on) }

    fun renamePlace(from: String, to: String, onDone: (Boolean) -> Unit = {}) =
        act("Place renamed", onDone) { repo.renamePlace(from, to) }

    // ---- assets & liabilities ----
    fun saveAsset(item: AssetItem, value: Double?, date: Long, onDone: (Boolean) -> Unit = {}) =
        act(onDone = onDone) { repo.saveAsset(item, value, date) }

    fun addAssetValue(assetId: Long, value: Double, date: Long, note: String, onDone: (Boolean) -> Unit = {}) =
        act("Value updated", onDone) { repo.addAssetValue(assetId, value, date, note) }

    fun deleteAssetValue(id: Long) = act { repo.deleteAssetValue(id) }

    fun deleteAsset(id: Long, onDone: (Boolean) -> Unit = {}) = act("Item deleted", onDone) { repo.deleteAsset(id) }

    // ---- settings ----
    fun setDashboardLayout(v: String) {
        viewModelScope.launch { store.setDashboardLayout(v) }
    }

    fun setTheme(v: Int) {
        viewModelScope.launch { store.setTheme(v) }
    }

    fun setCurrency(v: String) {
        viewModelScope.launch { store.setCurrency(v) }
    }

    // ---- export ----
    fun exportCsv(uri: Uri, onDone: (Boolean) -> Unit) {
        viewModelScope.launch {
            val cats = categories.value.associateBy { it.id }
            val accs = accounts.value.associateBy { it.id }
            val rows = transactions.value.sortedBy { it.date }
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    val out = getApplication<Application>().contentResolver.openOutputStream(uri)
                    if (out == null) {
                        false
                    } else {
                        out.bufferedWriter().use { w ->
                            w.write("date,type,title,amount,category,account,note,location,transfer_to\n")
                            rows.forEach { t ->
                                val line = listOf(
                                    Fmt.iso(t.date),
                                    when {
                                        t.isTransfer -> "transfer"
                                        t.isIncome -> "income"
                                        else -> "expense"
                                    },
                                    t.title,
                                    Fmt.plain(t.amount),
                                    cats[t.categoryId]?.name ?: "",
                                    accs[t.accountId]?.name ?: "",
                                    t.note,
                                    t.locationName ?: "",
                                    t.transferAccountId?.let { accs[it]?.name } ?: ""
                                ).joinToString(",") { csvEscape(it) }
                                w.write(line + "\n")
                            }
                        }
                        true
                    }
                }.getOrDefault(false)
            }
            onDone(ok)
        }
    }

    private fun csvEscape(s: String): String =
        if (s.contains(',') || s.contains('"') || s.contains('\n')) "\"" + s.replace("\"", "\"\"") + "\"" else s

    // ---- receipt photos ----
    /** Copies a picked/captured image into private storage. Null when it can't be read as an image. */
    suspend fun importReceipt(uri: Uri): String? = withContext(Dispatchers.IO) {
        ReceiptStore.copyIn(getApplication(), uri)
    }

    fun discardReceipt(name: String?) {
        viewModelScope.launch(Dispatchers.IO) { ReceiptStore.delete(getApplication(), name) }
    }

    init {
        viewModelScope.launch {
            Seed.ensure(db)
            Seed.ensureSelf(db)
            refreshRecurring()
            // Receipts whose transaction is gone (kept until now so Undo could restore them).
            withContext(Dispatchers.IO) {
                runCatching { ReceiptStore.cleanOrphans(getApplication(), db.txns().receiptPaths().toSet()) }
            }
        }
    }
}
