package com.example.tallyup.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

/** One DAO for every Money & Tools table. Multi-step changes are wrapped in db.withTransaction by the caller. */
@Dao
interface ToolsDao {
    // ---- people ----
    @Query("SELECT * FROM people ORDER BY isSelf DESC, name COLLATE NOCASE")
    fun observePeople(): Flow<List<Person>>

    @Query("SELECT * FROM people ORDER BY id")
    suspend fun people(): List<Person>

    @Query("SELECT * FROM people WHERE isSelf = 1 LIMIT 1")
    suspend fun selfPerson(): Person?

    @Insert
    suspend fun insertPerson(p: Person): Long

    @Update
    suspend fun updatePerson(p: Person)

    @Query("DELETE FROM people WHERE id = :id AND isSelf = 0")
    suspend fun deletePerson(id: Long)

    @Query("SELECT (SELECT COUNT(*) FROM loans WHERE personId = :id) + (SELECT COUNT(*) FROM bills WHERE payerId = :id) + (SELECT COUNT(*) FROM bill_shares WHERE personId = :id) + (SELECT COUNT(*) FROM settlements WHERE fromPersonId = :id OR toPersonId = :id)")
    suspend fun personReferences(id: Long): Int

    @Query("DELETE FROM txn_people WHERE personId = :id")
    suspend fun deletePersonLinks(id: Long)

    // ---- budgets ----
    @Query("SELECT * FROM budgets ORDER BY categoryId, monthKey")
    fun observeBudgets(): Flow<List<Budget>>

    @Query("SELECT * FROM budgets ORDER BY categoryId, monthKey")
    suspend fun budgets(): List<Budget>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertBudget(b: Budget): Long

    @Query("DELETE FROM budgets WHERE categoryId = :categoryId")
    suspend fun deleteBudgetsFor(categoryId: Long)

    @Query("UPDATE budgets SET categoryId = :to WHERE categoryId = :from AND monthKey NOT IN (SELECT monthKey FROM budgets WHERE categoryId = :to)")
    suspend fun moveBudgets(from: Long, to: Long)

    // ---- loans ----
    @Query("SELECT * FROM loans ORDER BY date DESC, id DESC")
    fun observeLoans(): Flow<List<Loan>>

    @Query("SELECT * FROM loans ORDER BY id")
    suspend fun loans(): List<Loan>

    @Query("SELECT * FROM loans WHERE id = :id")
    suspend fun loan(id: Long): Loan?

    @Insert
    suspend fun insertLoan(l: Loan): Long

    @Update
    suspend fun updateLoan(l: Loan)

    @Query("DELETE FROM loans WHERE id = :id")
    suspend fun deleteLoan(id: Long)

    @Query("SELECT * FROM loan_payments ORDER BY date DESC, id DESC")
    fun observeLoanPayments(): Flow<List<LoanPayment>>

    @Query("SELECT * FROM loan_payments ORDER BY id")
    suspend fun loanPayments(): List<LoanPayment>

    @Query("SELECT * FROM loan_payments WHERE loanId = :loanId")
    suspend fun paymentsOf(loanId: Long): List<LoanPayment>

    @Query("SELECT * FROM loan_payments WHERE id = :id")
    suspend fun loanPayment(id: Long): LoanPayment?

    @Insert
    suspend fun insertLoanPayment(p: LoanPayment): Long

    @Query("DELETE FROM loan_payments WHERE id = :id")
    suspend fun deleteLoanPayment(id: Long)

    // ---- goals ----
    @Query("SELECT * FROM goals ORDER BY id")
    fun observeGoals(): Flow<List<Goal>>

    @Query("SELECT * FROM goals ORDER BY id")
    suspend fun goals(): List<Goal>

    @Insert
    suspend fun insertGoal(g: Goal): Long

    @Update
    suspend fun updateGoal(g: Goal)

    @Query("DELETE FROM goals WHERE id = :id")
    suspend fun deleteGoal(id: Long)

    @Query("SELECT * FROM goal_entries ORDER BY date DESC, id DESC")
    fun observeGoalEntries(): Flow<List<GoalEntry>>

    @Query("SELECT * FROM goal_entries ORDER BY id")
    suspend fun goalEntries(): List<GoalEntry>

    @Insert
    suspend fun insertGoalEntry(e: GoalEntry): Long

    @Query("DELETE FROM goal_entries WHERE id = :id")
    suspend fun deleteGoalEntry(id: Long)

    @Query("DELETE FROM goal_entries WHERE goalId = :goalId")
    suspend fun deleteEntriesOfGoal(goalId: Long)

    // ---- bills ----
    @Query("SELECT * FROM bills ORDER BY date DESC, id DESC")
    fun observeBills(): Flow<List<Bill>>

    @Query("SELECT * FROM bills ORDER BY id")
    suspend fun bills(): List<Bill>

    @Query("SELECT * FROM bills WHERE id = :id")
    suspend fun bill(id: Long): Bill?

    @Insert
    suspend fun insertBill(b: Bill): Long

    @Update
    suspend fun updateBill(b: Bill)

    @Query("DELETE FROM bills WHERE id = :id")
    suspend fun deleteBill(id: Long)

    @Query("SELECT COUNT(*) FROM bills WHERE txnId = :txnId")
    suspend fun billsForTxn(txnId: Long): Int

    @Query("SELECT * FROM bill_shares ORDER BY id")
    fun observeShares(): Flow<List<BillShare>>

    @Query("SELECT * FROM bill_shares ORDER BY id")
    suspend fun shares(): List<BillShare>

    @Insert
    suspend fun insertShares(items: List<BillShare>)

    @Query("DELETE FROM bill_shares WHERE billId = :billId")
    suspend fun deleteSharesOf(billId: Long)

    @Query("SELECT * FROM settlements ORDER BY date DESC, id DESC")
    fun observeSettlements(): Flow<List<Settlement>>

    @Query("SELECT * FROM settlements ORDER BY id")
    suspend fun settlements(): List<Settlement>

    @Insert
    suspend fun insertSettlement(s: Settlement): Long

    @Query("DELETE FROM settlements WHERE id = :id")
    suspend fun deleteSettlement(id: Long)

    // ---- labels ----
    @Query("SELECT * FROM labels ORDER BY name COLLATE NOCASE")
    fun observeLabels(): Flow<List<Label>>

    @Query("SELECT * FROM labels ORDER BY id")
    suspend fun labels(): List<Label>

    @Insert
    suspend fun insertLabel(l: Label): Long

    @Update
    suspend fun updateLabel(l: Label)

    @Query("DELETE FROM labels WHERE id = :id")
    suspend fun deleteLabel(id: Long)

    @Query("SELECT * FROM txn_labels")
    fun observeTxnLabels(): Flow<List<TxnLabel>>

    @Query("SELECT * FROM txn_labels")
    suspend fun txnLabels(): List<TxnLabel>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun linkLabel(link: TxnLabel): Long

    @Query("DELETE FROM txn_labels WHERE txnId = :txnId AND labelId = :labelId")
    suspend fun unlinkLabel(txnId: Long, labelId: Long)

    @Query("DELETE FROM txn_labels WHERE labelId = :labelId")
    suspend fun deleteLabelLinks(labelId: Long)

    @Query("DELETE FROM txn_labels WHERE txnId = :txnId")
    suspend fun deleteTxnLabels(txnId: Long)

    @Query("SELECT * FROM txn_people")
    fun observeTxnPeople(): Flow<List<TxnPerson>>

    @Query("SELECT * FROM txn_people")
    suspend fun txnPeople(): List<TxnPerson>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun linkPerson(link: TxnPerson): Long

    @Query("DELETE FROM txn_people WHERE txnId = :txnId AND personId = :personId")
    suspend fun unlinkPerson(txnId: Long, personId: Long)

    @Query("DELETE FROM txn_people WHERE txnId = :txnId")
    suspend fun deleteTxnPeople(txnId: Long)

    // ---- assets & liabilities ----
    @Query("SELECT * FROM asset_items ORDER BY id")
    fun observeAssetItems(): Flow<List<AssetItem>>

    @Query("SELECT * FROM asset_items ORDER BY id")
    suspend fun assetItems(): List<AssetItem>

    @Insert
    suspend fun insertAssetItem(a: AssetItem): Long

    @Update
    suspend fun updateAssetItem(a: AssetItem)

    @Query("DELETE FROM asset_items WHERE id = :id")
    suspend fun deleteAssetItem(id: Long)

    @Query("SELECT * FROM asset_values ORDER BY date DESC, id DESC")
    fun observeAssetValues(): Flow<List<AssetValue>>

    @Query("SELECT * FROM asset_values ORDER BY id")
    suspend fun assetValues(): List<AssetValue>

    @Insert
    suspend fun insertAssetValue(v: AssetValue): Long

    @Query("DELETE FROM asset_values WHERE id = :id")
    suspend fun deleteAssetValue(id: Long)

    @Query("DELETE FROM asset_values WHERE assetId = :assetId")
    suspend fun deleteValuesOfAsset(assetId: Long)

    // ---- balance moves ----
    @Query("SELECT * FROM balance_moves ORDER BY date DESC, id DESC")
    fun observeMoves(): Flow<List<BalanceMove>>

    @Query("SELECT * FROM balance_moves ORDER BY id")
    suspend fun moves(): List<BalanceMove>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMove(m: BalanceMove): Long

    @Query("DELETE FROM balance_moves WHERE source = :source AND sourceId = :sourceId")
    suspend fun deleteMove(source: String, sourceId: Long)

    @Query("SELECT COUNT(*) FROM balance_moves WHERE accountId = :accountId")
    suspend fun moveCountForAccount(accountId: Long): Int

    // ---- account deletion support: everything that points at an account ----
    @Query("UPDATE balance_moves SET accountId = :to WHERE accountId = :from")
    suspend fun reassignMoves(from: Long, to: Long)

    @Query("UPDATE loans SET accountId = :to WHERE accountId = :from")
    suspend fun reassignLoans(from: Long, to: Long)

    @Query("UPDATE loan_payments SET accountId = :to WHERE accountId = :from")
    suspend fun reassignLoanPayments(from: Long, to: Long)

    @Query("UPDATE goals SET accountId = :to WHERE accountId = :from")
    suspend fun reassignGoals(from: Long, to: Long)

    @Query("UPDATE bills SET accountId = :to WHERE accountId = :from")
    suspend fun reassignBills(from: Long, to: Long)

    @Query("UPDATE settlements SET accountId = :to WHERE accountId = :from")
    suspend fun reassignSettlements(from: Long, to: Long)

    @Query("SELECT (SELECT COUNT(*) FROM loans WHERE accountId = :id) + (SELECT COUNT(*) FROM loan_payments WHERE accountId = :id) + (SELECT COUNT(*) FROM goals WHERE accountId = :id) + (SELECT COUNT(*) FROM bills WHERE accountId = :id) + (SELECT COUNT(*) FROM settlements WHERE accountId = :id) + (SELECT COUNT(*) FROM balance_moves WHERE accountId = :id)")
    suspend fun accountReferences(id: Long): Int

    // ---- category deletion / places ----
    @Query("UPDATE bills SET categoryId = :to WHERE categoryId = :from")
    suspend fun reassignBillCategory(from: Long, to: Long)

    @Query("SELECT COUNT(*) FROM bills WHERE categoryId = :id")
    suspend fun billsInCategory(id: Long): Int

    @Query("UPDATE transactions SET locationName = :to WHERE locationName = :from")
    suspend fun renamePlace(from: String, to: String)
}
