package com.example.tallyup.data

import androidx.room.withTransaction
import com.example.tallyup.util.Money
import kotlinx.coroutines.flow.first

/**
 * The one save path for Quick Expense (entry screen, notification reply). It writes an ordinary [Txn]
 * to the existing database, so balances, budgets, dashboard totals, analytics and JSON/CSV export all see
 * it exactly like a transaction entered in the main editor: nothing is stored or calculated separately.
 *
 * Saving is idempotent per [Draft.token]: the token becomes the transaction's externalId, and a token that is
 * already stored is reported as [Result.Duplicate] instead of inserting again. Together with the single
 * database transaction this makes double taps, a re-delivered broadcast or a restored screen harmless.
 */
class QuickSaver(private val db: AppDatabase, private val store: SettingsStore) {

    data class Draft(
        val token: String,
        val amount: Double,
        val isIncome: Boolean,
        val accountId: Long,
        val categoryId: Long,
        val title: String,
        val note: String = "",
        val date: Long = System.currentTimeMillis(),
        val locationName: String? = null,
        val latitude: Double? = null,
        val longitude: Double? = null,
        val receiptPath: String? = null,
        /** Optional part still pending; 0 means none. */
        val pendingName: String = "",
        val pendingAmount: Double = 0.0
    )

    sealed class Result {
        data class Saved(val txn: Txn, val accountName: String, val categoryName: String) : Result()
        data class Duplicate(val txn: Txn?) : Result()
        data class Invalid(val message: String) : Result()
    }

    data class Defaults(val accountId: Long, val expenseCategoryId: Long, val incomeCategoryId: Long, val lastWasIncome: Boolean)

    /** Last used account/categories, validated against what still exists; falls back to the first of each. */
    suspend fun defaults(): Defaults {
        val accounts = db.accounts().all()
        val cats = db.categories().all()
        val acc = store.lastAccount.first().takeIf { id -> accounts.any { it.id == id } } ?: accounts.firstOrNull()?.id ?: -1L
        val exp = store.quickExpenseCategory.first().takeIf { id -> cats.any { it.id == id && !it.isIncome } }
            ?: cats.firstOrNull { !it.isIncome }?.id ?: -1L
        val inc = store.quickIncomeCategory.first().takeIf { id -> cats.any { it.id == id && it.isIncome } }
            ?: cats.firstOrNull { it.isIncome }?.id ?: -1L
        return Defaults(acc, exp, inc, store.quickLastWasIncome.first())
    }

    suspend fun save(d: Draft): Result {
        val amount = Money.round(d.amount)
        if (d.amount.isNaN() || d.amount.isInfinite() || amount <= 0.0) return Result.Invalid("Enter an amount above zero")
        if (amount > Money.MAX.toDouble()) return Result.Invalid("That amount is too large")
        if (d.token.isBlank()) return Result.Invalid("Missing save token")

        val pending = PendingInput(d.pendingName.trim(), d.pendingAmount)
        val pendings = PendingRepo(db)

        val result = db.withTransaction<Result> {
            db.txns().byExternalId(d.token)?.let { return@withTransaction Result.Duplicate(it) }
            val account = db.accounts().all().firstOrNull { it.id == d.accountId }
                ?: return@withTransaction Result.Invalid("Pick an account")
            val category = db.categories().all().firstOrNull { it.id == d.categoryId }
                ?: return@withTransaction Result.Invalid("Pick a category")
            if (category.isIncome != d.isIncome) return@withTransaction Result.Invalid("Pick a ${if (d.isIncome) "income" else "expense"} category")
            val title = d.title.trim().ifEmpty { category.name }.take(120)
            val receipt = d.receiptPath?.takeIf { it.isNotBlank() }
            val row = Txn(
                title = title, amount = amount, isIncome = d.isIncome, accountId = account.id, categoryId = category.id,
                date = d.date, note = d.note.trim().take(500), locationName = d.locationName?.trim()?.takeIf { it.isNotEmpty() },
                latitude = if (d.locationName.isNullOrBlank()) null else d.latitude,
                longitude = if (d.locationName.isNullOrBlank()) null else d.longitude,
                receiptPath = receipt, externalId = d.token
            )
            // Throws before the insert when the pending doesn't fit the amount.
            pendings.validateForTxn(amount, pending)
            val id = db.txns().insert(row)
            pendings.saveForTxn(id, d.isIncome, pending, d.date)
            Result.Saved(row.copy(id = id), account.name, category.name)
        }
        if (result is Result.Saved) store.rememberQuickChoice(result.txn.accountId, result.txn.categoryId, result.txn.isIncome)
        return result
    }

    /** Moves money between two accounts: neither income nor expense. Idempotent per [token], like [save]. */
    suspend fun transfer(token: String, rawAmount: Double, fromId: Long, toId: Long, title: String): Result {
        val amount = Money.round(rawAmount)
        if (rawAmount.isNaN() || rawAmount.isInfinite() || amount <= 0.0) return Result.Invalid("Enter an amount above zero")
        if (amount > Money.MAX.toDouble()) return Result.Invalid("That amount is too large")
        if (token.isBlank()) return Result.Invalid("Missing save token")
        return db.withTransaction<Result> {
            db.txns().byExternalId(token)?.let { return@withTransaction Result.Duplicate(it) }
            val accounts = db.accounts().all()
            val from = accounts.firstOrNull { it.id == fromId } ?: return@withTransaction Result.Invalid("Pick the account to send from")
            val to = accounts.firstOrNull { it.id == toId } ?: return@withTransaction Result.Invalid("Pick the account to send to")
            if (from.id == to.id) return@withTransaction Result.Invalid("Pick two different accounts")
            val row = Txn(
                title = title.trim().ifEmpty { "Transfer" }.take(120), amount = amount, isIncome = false,
                accountId = from.id, categoryId = 0L, date = System.currentTimeMillis(),
                transferAccountId = to.id, externalId = token
            )
            Result.Saved(row.copy(id = db.txns().insert(row)), from.name, "Transfer")
        }
    }

    /** Removes a transaction made by [save], but only if it still carries the same token (never a different row). */
    suspend fun undo(txnId: Long, token: String): Boolean = db.withTransaction {
        val t = db.txns().getById(txnId) ?: return@withTransaction false
        if (t.externalId != token) return@withTransaction false
        db.tools().deleteTxnLabels(txnId)
        db.tools().deleteTxnPeople(txnId)
        db.pendings().deleteForTxn(txnId)
        db.txns().delete(t) == 1
    }
}
