package com.example.tallyup.data

import androidx.room.withTransaction
import com.example.tallyup.util.Analytics
import com.example.tallyup.util.BudgetMath
import com.example.tallyup.util.Cents
import com.example.tallyup.util.Extras
import com.example.tallyup.util.ExtrasSource
import com.example.tallyup.util.GoalMath
import com.example.tallyup.util.Ledger
import com.example.tallyup.util.LoanMath
import com.example.tallyup.util.Money
import com.example.tallyup.util.MoveRules
import com.example.tallyup.util.RecurringRules
import com.example.tallyup.util.SplitMath
import java.time.LocalDate
import java.time.YearMonth

/** A rule was broken; the message is shown to the user as is. Nothing has been written. */
class ToolError(message: String) : Exception(message)

data class BillDraft(
    val title: String,
    val total: Double,
    val date: Long,
    val payerId: Long,
    val splitType: String,
    /** personId -> share. For EQUAL the amounts are ignored and recomputed. */
    val participants: List<Pair<Long, Double>>,
    val note: String,
    /** Only when the payer is "Me": the account the money came out of. */
    val accountId: Long?,
    val categoryId: Long?
)

/**
 * Every operation that touches money runs inside ONE database transaction and validates first, so a
 * failure leaves nothing half-written. Loans, repayments, bills and settlements change account balances
 * only by writing/removing their single [BalanceMove] ([MoveRules]); they never create income/expense rows,
 * except a bill's own share, which is a normal expense linked to its bill.
 */
class ToolsRepository(private val db: AppDatabase) {
    private val dao get() = db.tools()

    private fun money(v: Double, what: String) {
        if (v.isNaN() || v.isInfinite() || v <= 0.0) throw ToolError("$what must be above zero")
        if (v > Money.MAX.toDouble()) throw ToolError("$what is too large")
    }

    private suspend fun requireAccount(id: Long?) {
        if (id == null) return
        if (db.accounts().all().none { it.id == id }) throw ToolError("That account no longer exists")
    }

    private suspend fun self(): Person {
        dao.selfPerson()?.let { return it }
        Seed.ensureSelf(db)
        return dao.selfPerson() ?: throw ToolError("Couldn't find your own entry in People")
    }

    // ============================================================ people
    suspend fun ensurePerson(name: String): Long = db.withTransaction {
        val n = name.trim().take(40)
        if (n.isEmpty()) throw ToolError("Enter a name")
        dao.people().firstOrNull { it.name.equals(n, ignoreCase = true) }?.id
            ?: dao.insertPerson(Person(uid = newUid(), name = n))
    }

    /** Trims and caps an icon key from the picker; blank means "keep the current / default icon". */
    private fun cleanIcon(key: String?): String? = key?.trim()?.take(80)?.takeIf { it.isNotEmpty() }

    suspend fun savePerson(id: Long, name: String, note: String, iconKey: String? = null): Long = db.withTransaction {
        val n = name.trim().take(40)
        if (n.isEmpty()) throw ToolError("Enter a name")
        val all = dao.people()
        if (all.any { it.id != id && it.name.equals(n, ignoreCase = true) }) throw ToolError("Someone with that name already exists")
        val icon = cleanIcon(iconKey)
        if (id == 0L) dao.insertPerson(Person(uid = newUid(), name = n, note = note.trim().take(200), iconKey = icon ?: "mdi:account"))
        else {
            val old = all.firstOrNull { it.id == id } ?: throw ToolError("That person no longer exists")
            dao.updatePerson(old.copy(name = if (old.isSelf) old.name else n, note = note.trim().take(200), iconKey = icon ?: old.iconKey))
            id
        }
    }

    suspend fun deletePerson(id: Long) = db.withTransaction {
        val p = dao.people().firstOrNull { it.id == id } ?: return@withTransaction
        if (p.isSelf) throw ToolError("\"Me\" can't be deleted")
        if (dao.personReferences(id) > 0) throw ToolError("${p.name} is used by loans or bills. Remove those first.")
        dao.deletePersonLinks(id)
        dao.deletePerson(id)
    }

    // ============================================================ budgets
    /**
     * Sets the limit from [month] onwards. Earlier months keep what they had. [amount] 0 removes the
     * budget from [month] on (history before it stays).
     */
    suspend fun setBudget(categoryId: Long, month: YearMonth, amount: Double) = db.withTransaction {
        val cat = db.categories().all().firstOrNull { it.id == categoryId } ?: throw ToolError("That category no longer exists")
        if (cat.isIncome) throw ToolError("Budgets are for expense categories")
        if (amount.isNaN() || amount < 0.0) throw ToolError("Enter a valid amount")
        if (amount > Money.MAX.toDouble()) throw ToolError("That amount is too large")
        dao.upsertBudget(Budget(categoryId = categoryId, monthKey = BudgetMath.key(month), amount = Money.round(amount)))
    }

    // ============================================================ loans
    /** [personName] is matched to an existing person (ignoring case) or created, inside the same transaction. */
    suspend fun saveLoan(loan: Loan, personName: String): Long = db.withTransaction {
        money(loan.principal, "The amount")
        val personId = ensurePerson(personName)
        requireAccount(loan.accountId)
        val due = loan.dueDate
        if (due != null && Analytics.day(due).isBefore(Analytics.day(loan.date))) throw ToolError("The due date can't be before the loan date")
        val person = dao.people().firstOrNull { it.id == personId } ?: throw ToolError("Pick a person")
        if (person.isSelf) throw ToolError("Pick someone other than yourself")
        val row = loan.copy(personId = personId, principal = Money.round(loan.principal), note = loan.note.trim().take(200))
        val id: Long
        if (row.id == 0L) {
            id = dao.insertLoan(row.copy(uid = if (row.uid.isBlank()) newUid() else row.uid))
        } else {
            val old = dao.loan(row.id) ?: throw ToolError("That loan no longer exists")
            val payments = dao.paymentsOf(old.id)
            if (old.isLent != row.isLent && payments.isNotEmpty()) throw ToolError("Can't switch lent/borrowed after repayments were recorded")
            LoanMath.principalError(LoanMath.paid(old.id, payments), row.principal)?.let { throw ToolError(it) }
            dao.updateLoan(row.copy(uid = old.uid))
            id = old.id
        }
        syncLoanMove(dao.loan(id)!!)
        id
    }

    private suspend fun syncLoanMove(l: Loan) {
        val name = dao.people().firstOrNull { it.id == l.personId }?.name ?: "someone"
        val m = MoveRules.loanMove(l, name)
        if (m != null) dao.upsertMove(m) else dao.deleteMove(MoveSource.LOAN, l.id)
    }

    suspend fun deleteLoan(id: Long) = db.withTransaction {
        for (p in dao.paymentsOf(id)) {
            dao.deleteMove(MoveSource.LOAN_PAYMENT, p.id)
            dao.deleteLoanPayment(p.id)
        }
        dao.deleteMove(MoveSource.LOAN, id)
        dao.deleteLoan(id)
    }

    suspend fun addPayment(loanId: Long, amount: Double, date: Long, accountId: Long?, note: String): Long = db.withTransaction {
        val loan = dao.loan(loanId) ?: throw ToolError("That loan no longer exists")
        requireAccount(accountId)
        val view = LoanMath.view(loan, dao.paymentsOf(loanId), LocalDate.now())
        LoanMath.paymentError(view, amount)?.let { throw ToolError(it) }
        val p = LoanPayment(
            uid = newUid(), loanId = loanId, amount = Money.round(amount), date = date,
            note = note.trim().take(200), accountId = accountId
        )
        val id = dao.insertLoanPayment(p)
        val name = dao.people().firstOrNull { it.id == loan.personId }?.name ?: "someone"
        MoveRules.paymentMove(loan, p.copy(id = id), name)?.let { dao.upsertMove(it) }
        id
    }

    suspend fun deletePayment(id: Long) = db.withTransaction {
        dao.deleteMove(MoveSource.LOAN_PAYMENT, id)
        dao.deleteLoanPayment(id)
    }

    // ============================================================ goals
    suspend fun saveGoal(g: Goal): Long = db.withTransaction {
        if (g.name.isBlank()) throw ToolError("Enter a name")
        money(g.target, "The target")
        requireAccount(g.accountId)
        val row = g.copy(name = g.name.trim().take(60), target = Money.round(g.target), note = g.note.trim().take(200))
        if (row.id == 0L) dao.insertGoal(row.copy(uid = if (row.uid.isBlank()) newUid() else row.uid))
        else {
            val old = dao.goals().firstOrNull { it.id == row.id } ?: throw ToolError("That goal no longer exists")
            dao.updateGoal(row.copy(uid = old.uid))
            row.id
        }
    }

    suspend fun deleteGoal(id: Long) = db.withTransaction {
        dao.deleteEntriesOfGoal(id)
        dao.deleteGoal(id)
    }

    /** A contribution or withdrawal. Never touches an account balance or the expense totals. */
    suspend fun addGoalEntry(goalId: Long, amount: Double, withdrawal: Boolean, date: Long, note: String): Long = db.withTransaction {
        val goal = dao.goals().firstOrNull { it.id == goalId } ?: throw ToolError("That goal no longer exists")
        val entries = dao.goalEntries()
        if (withdrawal) {
            GoalMath.withdrawalError(goal, amount, entries)?.let { throw ToolError(it) }
        } else {
            val balance = goal.accountId?.let { id ->
                db.accounts().all().firstOrNull { it.id == id }?.let { Ledger.balance(it, db.txns().all(), dao.moves()) }
            }
            GoalMath.contributionError(goal, amount, dao.goals(), entries, balance)?.let { throw ToolError(it) }
        }
        dao.insertGoalEntry(
            GoalEntry(
                uid = newUid(), goalId = goalId, amount = Money.round(amount), isWithdrawal = withdrawal,
                date = date, note = note.trim().take(200)
            )
        )
    }

    suspend fun deleteGoalEntry(id: Long) = db.withTransaction {
        val all = dao.goalEntries()
        val e = all.firstOrNull { it.id == id } ?: return@withTransaction
        val after = GoalMath.saved(e.goalId, all.filter { it.id != id })
        if (after < 0.0) throw ToolError("Remove the later withdrawals first")
        dao.deleteGoalEntry(id)
    }

    // ============================================================ bills
    suspend fun createBill(d: BillDraft): Long = db.withTransaction {
        if (d.title.isBlank()) throw ToolError("Enter a title")
        money(d.total, "The total")
        if (d.participants.isEmpty()) throw ToolError("Add at least one participant")
        if (d.participants.map { it.first }.toSet().size != d.participants.size) throw ToolError("A person is listed twice")
        val people = dao.people().associateBy { it.id }
        if (d.participants.any { it.first !in people } || d.payerId !in people) throw ToolError("A participant no longer exists")
        val me = self()
        val amounts = if (d.splitType == "EQUAL") SplitMath.equalShares(d.total, d.participants.size) else d.participants.map { Money.round(it.second) }
        SplitMath.customError(d.total, amounts)?.let { throw ToolError(it) }
        val shares = d.participants.mapIndexed { i, p -> BillShare(billId = 0, personId = p.first, amount = amounts[i]) }
        val myShare = MoveRules.selfShare(shares, me.id)

        if (d.accountId != null) {
            requireAccount(d.accountId)
            if (d.payerId != me.id) throw ToolError("An account can only be used when you paid")
            if (Cents.of(myShare) > 0L) {
                val cat = db.categories().all().firstOrNull { it.id == d.categoryId }
                if (cat == null || cat.isIncome) throw ToolError("Pick an expense category for your share")
            }
        }
        val billId = dao.insertBill(
            Bill(
                uid = newUid(), title = d.title.trim().take(80), total = Money.round(d.total), date = d.date,
                payerId = d.payerId, splitType = d.splitType, note = d.note.trim().take(200),
                accountId = d.accountId, categoryId = d.categoryId
            )
        )
        dao.insertShares(shares.map { it.copy(billId = billId) })
        var bill = dao.bill(billId)!!
        if (d.accountId != null && Cents.of(myShare) > 0L) {
            val txnId = db.txns().insert(
                Txn(
                    title = bill.title, amount = myShare, isIncome = false, accountId = d.accountId,
                    categoryId = d.categoryId!!, date = d.date, note = "Your share of a split bill"
                )
            )
            dao.updateBill(bill.copy(txnId = txnId))
            bill = dao.bill(billId)!!
        }
        MoveRules.billMove(bill, dao.shares().filter { it.billId == billId }, me.id)?.let { dao.upsertMove(it) }
        billId
    }

    suspend fun updateBillInfo(id: Long, title: String, note: String) = db.withTransaction {
        if (title.isBlank()) throw ToolError("Enter a title")
        val b = dao.bill(id) ?: throw ToolError("That bill no longer exists")
        dao.updateBill(b.copy(title = title.trim().take(80), note = note.trim().take(200)))
        b.txnId?.let { tid -> db.txns().getById(tid)?.let { db.txns().update(it.copy(title = title.trim().take(80))) } }
    }

    suspend fun deleteBill(id: Long) = db.withTransaction {
        val b = dao.bill(id) ?: return@withTransaction
        val shares = dao.shares().filter { it.billId == id }
        val involved = (shares.map { it.personId } + b.payerId).toSet()
        val blocked = dao.settlements().any { it.fromPersonId in involved && it.toPersonId in involved }
        if (blocked) throw ToolError("Delete the settlements between these people first")
        b.txnId?.let { tid ->
            db.txns().getById(tid)?.let { db.txns().delete(it) }
            dao.deleteTxnLabels(tid)
            dao.deleteTxnPeople(tid)
        }
        dao.deleteMove(MoveSource.BILL, id)
        dao.deleteSharesOf(id)
        dao.deleteBill(id)
    }

    suspend fun addSettlement(from: Long, to: Long, amount: Double, date: Long, accountId: Long?, note: String): Long = db.withTransaction {
        val me = self()
        val debts = SplitMath.debts(dao.bills(), dao.shares(), dao.settlements())
        SplitMath.settlementError(debts, from, to, amount)?.let { throw ToolError(it) }
        requireAccount(accountId)
        if (accountId != null && me.id != from && me.id != to) throw ToolError("An account can only be used when you are one of the two people")
        val s = Settlement(
            uid = newUid(), fromPersonId = from, toPersonId = to, amount = Money.round(amount),
            date = date, note = note.trim().take(200), accountId = accountId
        )
        val id = dao.insertSettlement(s)
        val other = dao.people().firstOrNull { it.id == (if (from == me.id) to else from) }?.name ?: "someone"
        MoveRules.settlementMove(s.copy(id = id), me.id, other)?.let { dao.upsertMove(it) }
        id
    }

    suspend fun deleteSettlement(id: Long) = db.withTransaction {
        dao.deleteMove(MoveSource.SETTLEMENT, id)
        dao.deleteSettlement(id)
    }

    // ============================================================ labels & tags on transactions
    suspend fun saveLabel(id: Long, name: String, color: Long, iconKey: String? = null): Long = db.withTransaction {
        val n = name.trim().take(30)
        if (n.isEmpty()) throw ToolError("Enter a name")
        val all = dao.labels()
        if (all.any { it.id != id && it.name.equals(n, ignoreCase = true) }) throw ToolError("That label already exists")
        val icon = cleanIcon(iconKey)
        if (id == 0L) dao.insertLabel(Label(uid = newUid(), name = n, color = color, iconKey = icon ?: "mdi:tag"))
        else {
            val old = all.firstOrNull { it.id == id } ?: throw ToolError("That label no longer exists")
            dao.updateLabel(old.copy(name = n, color = color, iconKey = icon ?: old.iconKey))
            id
        }
    }

    suspend fun deleteLabel(id: Long) = db.withTransaction {
        dao.deleteLabelLinks(id)
        dao.deleteLabel(id)
    }

    suspend fun setTxnLabel(txnId: Long, labelId: Long, on: Boolean) {
        if (on) dao.linkLabel(TxnLabel(txnId, labelId)) else dao.unlinkLabel(txnId, labelId)
    }

    suspend fun setTxnPerson(txnId: Long, personId: Long, on: Boolean) {
        if (on) dao.linkPerson(TxnPerson(txnId, personId)) else dao.unlinkPerson(txnId, personId)
    }

    /** Renames a place on every transaction that uses it (merging it into an existing place of that name). */
    suspend fun renamePlace(from: String, to: String) = db.withTransaction {
        val n = to.trim().take(80)
        if (n.isEmpty()) throw ToolError("Enter a name")
        dao.renamePlace(from, n)
    }

    // ============================================================ assets & liabilities
    suspend fun saveAsset(item: AssetItem, value: Double?, date: Long): Long = db.withTransaction {
        val n = item.name.trim().take(60)
        if (n.isEmpty()) throw ToolError("Enter a name")
        if (com.example.tallyup.util.NetWorthCalc.duplicatesAccount(n, db.accounts().all())) {
            throw ToolError("\"$n\" is already an account, and accounts are counted automatically. Adding it here would count it twice.")
        }
        if (item.id == 0L) {
            if (value == null || value < 0.0 || value.isNaN()) throw ToolError("Enter the current value")
            val id = dao.insertAssetItem(
                item.copy(uid = if (item.uid.isBlank()) newUid() else item.uid, name = n, iconKey = cleanIcon(item.iconKey) ?: "mdi:bank")
            )
            dao.insertAssetValue(AssetValue(assetId = id, value = Money.round(value), date = date))
            id
        } else {
            val old = dao.assetItems().firstOrNull { it.id == item.id } ?: throw ToolError("That item no longer exists")
            dao.updateAssetItem(
                old.copy(name = n, kind = item.kind, note = item.note.trim().take(200), archived = item.archived, iconKey = cleanIcon(item.iconKey) ?: old.iconKey)
            )
            item.id
        }
    }

    suspend fun addAssetValue(assetId: Long, value: Double, date: Long, note: String): Long = db.withTransaction {
        if (value.isNaN() || value < 0.0) throw ToolError("Enter a valid value")
        if (dao.assetItems().none { it.id == assetId }) throw ToolError("That item no longer exists")
        dao.insertAssetValue(AssetValue(assetId = assetId, value = Money.round(value), date = date, note = note.trim().take(200)))
    }

    suspend fun deleteAssetValue(id: Long) = db.withTransaction {
        val v = dao.assetValues().firstOrNull { it.id == id } ?: return@withTransaction
        if (dao.assetValues().count { it.assetId == v.assetId } <= 1) throw ToolError("An item needs at least one value. Delete the item instead.")
        dao.deleteAssetValue(id)
    }

    suspend fun deleteAsset(id: Long) = db.withTransaction {
        dao.deleteValuesOfAsset(id)
        dao.deleteAssetItem(id)
    }

    // ============================================================ recurring
    suspend fun saveRecurring(r: Recurring): Long = db.withTransaction {
        if (r.title.isBlank()) throw ToolError("Enter a title")
        money(r.amount, "The amount")
        requireAccount(r.accountId)
        val cat = db.categories().all().firstOrNull { it.id == r.categoryId }
        if (cat == null || cat.isIncome != r.isIncome) throw ToolError("Pick a category of the same type")
        if (r.frequency !in listOf("DAILY", "WEEKLY", "MONTHLY", "YEARLY")) throw ToolError("Pick how often it repeats")
        val end = r.endDate
        if (end != null && Analytics.day(end).isBefore(Analytics.day(r.nextDue))) throw ToolError("The end date can't be before the first date")
        val row = r.copy(title = r.title.trim().take(80), amount = Money.round(r.amount))
        if (row.id == 0L) {
            db.recurring().insert(row.copy(startDate = row.nextDue))
        } else {
            val old = db.recurring().byId(row.id) ?: throw ToolError("That entry no longer exists")
            // Changing the next date or the frequency starts a new schedule from that date.
            val reanchor = row.nextDue != old.nextDue || row.frequency != old.frequency
            db.recurring().update(row.copy(startDate = if (reanchor) row.nextDue else RecurringRules.anchorOf(old)))
            row.id
        }
    }

    /**
     * Resumes or pauses. Resuming with occurrences missed during the pause either posts them or skips
     * them ([skipMissed]); skipping moves the next due date past now so nothing is posted retroactively.
     */
    suspend fun setRecurringActive(id: Long, active: Boolean, skipMissed: Boolean, now: Long) = db.withTransaction {
        val r = db.recurring().byId(id) ?: return@withTransaction
        if (!active) { db.recurring().update(r.copy(active = false)); return@withTransaction }
        val next = if (skipMissed) RecurringRules.nextAfter(r, now) else r.nextDue
        db.recurring().update(r.copy(active = true, nextDue = next))
    }

    /**
     * Posts every due occurrence of every active recurring entry, once. Safe to call any number of times
     * (app open, resume, after editing): a unique (recurringId, recurringDue) index plus INSERT-IGNORE means an
     * occurrence can never be posted twice, even if two calls overlap or the app dies half way. All of it is
     * one database transaction. Returns how many transactions were created.
     */
    suspend fun processRecurring(now: Long): Int = db.withTransaction {
        var posted = 0
        for (r in db.recurring().due(now)) {
            val run = RecurringRules.plan(r, now)
            for (due in run.due) {
                val id = db.txns().insertIgnore(
                    Txn(
                        title = r.title, amount = r.amount, isIncome = r.isIncome, accountId = r.accountId,
                        categoryId = r.categoryId, date = due, note = "Recurring",
                        recurringId = r.id, recurringDue = due
                    )
                )
                if (id != -1L) posted++
            }
            db.recurring().update(r.copy(nextDue = run.nextDue, active = r.active && !run.finished))
        }
        posted
    }

    // ============================================================ links from other screens
    /** Everything that still points at an account besides transactions and recurring entries. */
    suspend fun accountReferences(accountId: Long): Int = dao.accountReferences(accountId)

    suspend fun reassignAccount(from: Long, to: Long) {
        dao.reassignMoves(from, to)
        dao.reassignLoans(from, to)
        dao.reassignLoanPayments(from, to)
        dao.reassignGoals(from, to)
        dao.reassignBills(from, to)
        dao.reassignSettlements(from, to)
    }

    /** Budgets and bills of a category that is being merged into [to] (or deleted when [to] is null). */
    suspend fun reassignCategory(from: Long, to: Long?) {
        if (to != null) {
            dao.moveBudgets(from, to)
            dao.reassignBillCategory(from, to)
        }
        dao.deleteBudgetsFor(from)
    }

    suspend fun billsInCategory(id: Long): Int = dao.billsInCategory(id)

    /** True when a transaction is a bill's own expense row; editing or deleting it would desync the bill. */
    suspend fun isBillTxn(txnId: Long): Boolean = dao.billsForTxn(txnId) > 0

    suspend fun forgetTxn(txnId: Long) {
        dao.deleteTxnLabels(txnId)
        dao.deleteTxnPeople(txnId)
    }

    // ============================================================ backup
    /** Everything the v2 backup's extras section needs, read in the caller's transaction. */
    suspend fun extrasSource(): ExtrasSource = ExtrasSource(
        people = dao.people(), budgets = dao.budgets(), loans = dao.loans(), payments = dao.loanPayments(),
        goals = dao.goals(), goalEntries = dao.goalEntries(), bills = dao.bills(), shares = dao.shares(),
        settlements = dao.settlements(), labels = dao.labels(), txnLabels = dao.txnLabels(), txnPeople = dao.txnPeople(),
        assets = dao.assetItems(), assetValues = dao.assetValues(),
        txnUid = db.txns().all().mapNotNull { t -> t.externalId?.let { t.id to it } }.toMap()
    )

    /**
     * Adds the extras of a backup. Must run inside the caller's database transaction, after accounts,
     * categories and transactions were restored. It only ADDS: records whose uid already exists are left
     * alone (so importing the same file twice adds nothing), and children (repayments, goal entries, bill
     * shares, asset values) are only added for parents created by this import. Account moves are rebuilt
     * from the restored loans, bills and settlements, never copied.
     * [accountId] / [categoryId] translate backup ids to this database; null skips the link.
     */
    suspend fun restoreExtras(
        x: Extras,
        accountId: suspend (String) -> Long?,
        categoryId: suspend (String) -> Long?,
        txnIdByUid: Map<String, Long>
    ): Int {
        var added = 0
        val me = self()

        // people: "Me" maps to this database's own Me; the same uid, or the same name, is the same person
        val existing = dao.people()
        val personId = HashMap<String, Long>()
        for (p in x.people) {
            val id = when {
                p.isSelf -> me.id
                else -> existing.firstOrNull { it.uid == p.uid }?.id
                    ?: existing.firstOrNull { !it.isSelf && it.name.equals(p.name, ignoreCase = true) }?.id
                    ?: dao.insertPerson(Person(uid = p.uid, name = p.name, note = p.note, iconKey = p.iconKey)).also { added++ }
            }
            personId[p.uid] = id
        }
        fun person(uid: String): Long? = personId[uid]

        // budgets: never overwrite a limit that already exists for that category and month
        val haveBudget = dao.budgets().map { it.categoryId to it.monthKey }.toHashSet()
        for (b in x.budgets) {
            val cat = categoryId(b.categoryRef) ?: continue
            if (haveBudget.add(cat to b.monthKey)) { dao.upsertBudget(Budget(categoryId = cat, monthKey = b.monthKey, amount = b.amount)); added++ }
        }

        // loans (+ repayments of the loans created now)
        val loanUids = dao.loans().map { it.uid }.toHashSet()
        val newLoan = HashMap<String, Loan>()
        for (l in x.loans) {
            if (l.uid in loanUids) continue
            val pid = person(l.personUid) ?: continue
            val row = Loan(
                uid = l.uid, personId = pid, isLent = l.isLent, principal = l.principal, date = l.date,
                dueDate = l.dueDate, note = l.note, accountId = l.accountRef?.let { accountId(it) }
            )
            val id = dao.insertLoan(row)
            val saved = row.copy(id = id)
            newLoan[l.uid] = saved
            MoveRules.loanMove(saved, dao.people().firstOrNull { it.id == pid }?.name ?: "someone")?.let { dao.upsertMove(it) }
            added++
        }
        val paymentUids = dao.loanPayments().map { it.uid }.toHashSet()
        for (p in x.payments) {
            val loan = newLoan[p.loanUid] ?: continue
            if (p.uid in paymentUids) continue
            val row = LoanPayment(uid = p.uid, loanId = loan.id, amount = p.amount, date = p.date, note = p.note, accountId = p.accountRef?.let { accountId(it) })
            val id = dao.insertLoanPayment(row)
            MoveRules.paymentMove(loan, row.copy(id = id), dao.people().firstOrNull { it.id == loan.personId }?.name ?: "someone")?.let { dao.upsertMove(it) }
        }

        // goals (+ entries of the goals created now)
        val goalUids = dao.goals().map { it.uid }.toHashSet()
        val newGoal = HashMap<String, Long>()
        for (g in x.goals) {
            if (g.uid in goalUids) continue
            newGoal[g.uid] = dao.insertGoal(
                Goal(
                    uid = g.uid, name = g.name, target = g.target, targetDate = g.targetDate,
                    accountId = g.accountRef?.let { accountId(it) }, color = g.color, iconKey = g.iconKey, note = g.note
                )
            )
            added++
        }
        val entryUids = dao.goalEntries().map { it.uid }.toHashSet()
        for (e in x.goalEntries) {
            val gid = newGoal[e.goalUid] ?: continue
            if (e.uid in entryUids) continue
            dao.insertGoalEntry(GoalEntry(uid = e.uid, goalId = gid, amount = e.amount, isWithdrawal = e.isWithdrawal, date = e.date, note = e.note))
        }

        // bills (+ shares of the bills created now); the bill's own expense row came back with the transactions
        val billUids = dao.bills().map { it.uid }.toHashSet()
        for (b in x.bills) {
            if (b.uid in billUids) continue
            val payer = person(b.payerUid) ?: continue
            val shares = x.shares.filter { it.billUid == b.uid }.mapNotNull { sh -> person(sh.personUid)?.let { it to sh.amount } }
            if (shares.isEmpty()) continue
            val row = Bill(
                uid = b.uid, title = b.title, total = b.total, date = b.date, payerId = payer, splitType = b.splitType,
                note = b.note, accountId = b.accountRef?.let { accountId(it) }, categoryId = b.categoryRef?.let { categoryId(it) },
                txnId = b.txnUid?.let { txnIdByUid[it] }
            )
            val id = dao.insertBill(row)
            val rows = shares.map { BillShare(billId = id, personId = it.first, amount = it.second) }
            dao.insertShares(rows)
            MoveRules.billMove(row.copy(id = id), rows, me.id)?.let { dao.upsertMove(it) }
            added++
        }

        // settlements
        val settleUids = dao.settlements().map { it.uid }.toHashSet()
        for (s in x.settlements) {
            if (s.uid in settleUids) continue
            val from = person(s.fromUid) ?: continue
            val to = person(s.toUid) ?: continue
            val row = Settlement(uid = s.uid, fromPersonId = from, toPersonId = to, amount = s.amount, date = s.date, note = s.note, accountId = s.accountRef?.let { accountId(it) })
            val id = dao.insertSettlement(row)
            val other = dao.people().firstOrNull { it.id == (if (from == me.id) to else from) }?.name ?: "someone"
            MoveRules.settlementMove(row.copy(id = id), me.id, other)?.let { dao.upsertMove(it) }
            added++
        }

        // labels and the links from transactions
        val haveLabels = dao.labels()
        val labelId = HashMap<String, Long>()
        for (l in x.labels) {
            labelId[l.uid] = haveLabels.firstOrNull { it.uid == l.uid }?.id
                ?: haveLabels.firstOrNull { it.name.equals(l.name, ignoreCase = true) }?.id
                ?: dao.insertLabel(Label(uid = l.uid, name = l.name, color = l.color, iconKey = l.iconKey)).also { added++ }
        }
        for (l in x.txnLabels) {
            val t = txnIdByUid[l.txnUid] ?: continue
            val lb = labelId[l.labelUid] ?: continue
            dao.linkLabel(TxnLabel(t, lb))
        }
        for (l in x.txnPeople) {
            val t = txnIdByUid[l.txnUid] ?: continue
            val p = person(l.personUid) ?: continue
            dao.linkPerson(TxnPerson(t, p))
        }

        // assets and liabilities (+ values of the items created now)
        val assetUids = dao.assetItems().map { it.uid }.toHashSet()
        val newAsset = HashMap<String, Long>()
        for (a in x.assets) {
            if (a.uid in assetUids) continue
            newAsset[a.uid] = dao.insertAssetItem(
                AssetItem(uid = a.uid, name = a.name, isLiability = a.isLiability, kind = a.kind, note = a.note, archived = a.archived, iconKey = a.iconKey)
            )
            added++
        }
        for (v in x.assetValues) {
            val id = newAsset[v.assetUid] ?: continue
            dao.insertAssetValue(AssetValue(assetId = id, value = v.value, date = v.date, note = v.note))
        }
        return added
    }
}
