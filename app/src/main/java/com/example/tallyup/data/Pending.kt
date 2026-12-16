package com.example.tallyup.data

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Update
import androidx.room.withTransaction
import com.example.tallyup.util.Money
import kotlinx.coroutines.flow.Flow

/**
 * Money still to be given ([toGive]) or received, with [name] of the other person.
 * [amount] is what is STILL pending. Linked to a transaction when [txnId] is set (income -> to give,
 * expense -> to get); otherwise it is a manual entry that needs an [accountId] to settle into.
 */
@Entity(tableName = "pendings", indices = [Index(value = ["uid"], unique = true), Index("txnId")])
data class Pending(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val uid: String,
    val name: String,
    val amount: Double,
    val toGive: Boolean,
    val txnId: Long? = null,
    val accountId: Long? = null,
    val date: Long,
    val note: String = ""
)

/** Pending typed in the transaction editor. An [amount] of 0 means "no pending" (removes an existing one). */
data class PendingInput(val name: String, val amount: Double)

@Dao
interface PendingDao {
    @Query("SELECT * FROM pendings ORDER BY date DESC, id DESC")
    fun observeAll(): Flow<List<Pending>>

    @Query("SELECT * FROM pendings WHERE id = :id")
    suspend fun get(id: Long): Pending?

    @Query("SELECT * FROM pendings WHERE txnId = :txnId LIMIT 1")
    suspend fun forTxn(txnId: Long): Pending?

    @Query("SELECT COUNT(*) FROM pendings WHERE uid = :uid")
    suspend fun countUid(uid: String): Int

    @Insert
    suspend fun insert(p: Pending): Long

    @Update
    suspend fun update(p: Pending): Int

    @Query("DELETE FROM pendings WHERE id = :id")
    suspend fun delete(id: Long): Int

    @Query("DELETE FROM pendings WHERE txnId = :txnId")
    suspend fun deleteForTxn(txnId: Long)
}

/**
 * Settling a pending changes the money for real, inside one database transaction:
 *  - linked to a transaction: that transaction's amount shrinks (expense 100 -> 50 when 50 is received),
 *    so account balances follow automatically;
 *  - manual: a normal expense (to give) or income (to get) is created in the chosen account.
 * Ignoring only removes the pending; nothing else changes.
 */
class PendingRepo(private val db: AppDatabase) {
    private val dao get() = db.pendings()

    /** Throws before anything is written if the editor's pending doesn't fit the transaction. */
    fun validateForTxn(txnAmount: Double, input: PendingInput) {
        if (input.amount <= 0.0) return
        if (input.name.isBlank()) throw ToolError("Enter the name for the pending amount")
        if (input.amount > Money.MAX.toDouble()) throw ToolError("Pending amount is too large")
        if (Money.round(input.amount) >= Money.round(txnAmount)) throw ToolError("Pending must be less than the transaction amount")
    }

    suspend fun saveForTxn(txnId: Long, isIncome: Boolean, input: PendingInput, date: Long) {
        val old = dao.forTxn(txnId)
        val amt = Money.round(input.amount)
        if (amt <= 0.0) {
            if (old != null) dao.delete(old.id)
            return
        }
        val name = input.name.trim().take(40)
        if (old == null) dao.insert(Pending(uid = newUid(), name = name, amount = amt, toGive = isIncome, txnId = txnId, date = date))
        else dao.update(old.copy(name = name, amount = amt, toGive = isIncome))
    }

    suspend fun deleteForTxn(txnId: Long) = dao.deleteForTxn(txnId)

    suspend fun add(name: String, amount: Double, toGive: Boolean, accountId: Long?, note: String, uid: String = newUid()) {
        val n = name.trim().take(40)
        val amt = Money.round(amount)
        if (n.isEmpty()) throw ToolError("Enter a name")
        if (amt <= 0.0) throw ToolError("Amount must be above zero")
        if (amt > Money.MAX.toDouble()) throw ToolError("Amount is too large")
        if (accountId == null || db.accounts().all().none { it.id == accountId }) throw ToolError("Pick an account")
        dao.insert(Pending(uid = uid, name = n, amount = amt, toGive = toGive, accountId = accountId, date = System.currentTimeMillis(), note = note.trim().take(200)))
    }

    suspend fun settle(id: Long, rawAmount: Double) = db.withTransaction {
        val p = dao.get(id) ?: throw ToolError("That pending no longer exists")
        val amt = Money.round(rawAmount)
        if (amt <= 0.0) throw ToolError("Amount must be above zero")
        if (amt > p.amount) throw ToolError("Only ${Money.round(p.amount)} is pending")
        val txn = p.txnId?.let { db.txns().getById(it) }
        if (p.txnId != null && txn != null) {
            val newAmount = Money.round(txn.amount - amt)
            if (newAmount <= 0.0) throw ToolError("This is more than the transaction. Edit the transaction instead.")
            check(db.txns().update(txn.copy(amount = newAmount)) == 1) { "Transaction no longer exists" }
        } else if (p.txnId == null) {
            val accountId = p.accountId?.takeIf { a -> db.accounts().all().any { it.id == a } }
                ?: throw ToolError("The account for this pending was deleted")
            val income = !p.toGive
            val cat = db.categories().all().firstOrNull { it.isIncome == income && it.name == CATEGORY }?.id
                ?: db.categories().insert(Category(name = CATEGORY, iconKey = "more", color = 0xFF64748BL, isIncome = income))
            db.txns().insert(
                Txn(
                    title = (if (p.toGive) "Paid to " else "Received from ") + p.name,
                    amount = amt, isIncome = income, accountId = accountId, categoryId = cat,
                    date = System.currentTimeMillis(), note = p.note
                )
            )
        }
        // A pending whose transaction was deleted has nothing left to adjust; it is simply reduced.
        val left = Money.round(p.amount - amt)
        if (left <= 0.0) dao.delete(p.id) else dao.update(p.copy(amount = left))
    }

    suspend fun ignore(id: Long) {
        dao.delete(id)
    }

    companion object {
        const val CATEGORY = "Pending settlement"
    }
}
