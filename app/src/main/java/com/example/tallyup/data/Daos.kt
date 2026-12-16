package com.example.tallyup.data

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface AccountDao {
    @Query("SELECT * FROM accounts ORDER BY id")
    fun observeAll(): Flow<List<Account>>

    @Query("SELECT * FROM accounts ORDER BY id")
    suspend fun all(): List<Account>

    @Query("SELECT COUNT(*) FROM accounts")
    suspend fun count(): Int

    @Insert
    suspend fun insert(account: Account): Long

    @Update
    suspend fun update(account: Account)

    @Delete
    suspend fun delete(account: Account)
}

@Dao
interface CategoryDao {
    @Query("SELECT * FROM categories ORDER BY id")
    fun observeAll(): Flow<List<Category>>

    @Query("SELECT * FROM categories ORDER BY id")
    suspend fun all(): List<Category>

    @Query("SELECT COUNT(*) FROM categories")
    suspend fun count(): Int

    @Insert
    suspend fun insert(category: Category): Long

    @Insert
    suspend fun insertAll(categories: List<Category>)

    @Update
    suspend fun update(category: Category)

    @Delete
    suspend fun delete(category: Category)
}

data class CategoryUse(val categoryId: Long, val total: Int, val recent: Int, val lastUsed: Long)

@Dao
interface TxnDao {
    @Query("SELECT * FROM transactions ORDER BY date DESC, id DESC")
    fun observeAll(): Flow<List<Txn>>

    /**
     * Filtering and sorting happen in SQLite. [type]: 0 all, 1 expense, 2 income, 3 transfer (income/expense never include transfers). [categoryId]: 0 = any.
     * [pattern] is a LIKE pattern already escaped with backslash; ignored when [hasQuery] is 0.
     * [sort]: 0 newest, 1 oldest, 2 highest amount, 3 lowest amount.
     */
    @Query(
        """
        SELECT * FROM transactions
        WHERE date >= :start AND date < :end
          AND (:type = 0
               OR (:type = 1 AND isIncome = 0 AND transferAccountId IS NULL)
               OR (:type = 2 AND isIncome = 1 AND transferAccountId IS NULL)
               OR (:type = 3 AND transferAccountId IS NOT NULL))
          AND (:categoryId = 0 OR categoryId = :categoryId)
          AND (:hasQuery = 0
               OR title LIKE :pattern ESCAPE '\'
               OR note LIKE :pattern ESCAPE '\'
               OR locationName LIKE :pattern ESCAPE '\'
               OR accountId IN (SELECT id FROM accounts WHERE name LIKE :pattern ESCAPE '\')
               OR transferAccountId IN (SELECT id FROM accounts WHERE name LIKE :pattern ESCAPE '\')
               OR categoryId IN (SELECT id FROM categories WHERE name LIKE :pattern ESCAPE '\'))
        ORDER BY
          CASE WHEN :sort = 0 THEN date END DESC,
          CASE WHEN :sort = 1 THEN date END ASC,
          CASE WHEN :sort = 2 THEN amount END DESC,
          CASE WHEN :sort = 3 THEN amount END ASC,
          id DESC
        """
    )
    fun observeFiltered(
        start: Long,
        end: Long,
        type: Int,
        categoryId: Long,
        hasQuery: Int,
        pattern: String,
        sort: Int
    ): Flow<List<Txn>>

    @Query("SELECT * FROM transactions WHERE id = :id")
    fun observeById(id: Long): Flow<Txn?>

    @Query("SELECT * FROM transactions WHERE id = :id")
    suspend fun getById(id: Long): Txn?

    @Insert
    suspend fun insert(txn: Txn): Long

    /** Returns the number of rows changed (1 on success). */
    @Update
    suspend fun update(txn: Txn): Int

    /** Used by Quick Expense: a save token that is already stored means this save already happened. */
    @Query("SELECT COUNT(*) FROM transactions WHERE externalId = :externalId")
    suspend fun countByExternalId(externalId: String): Int

    @Query("SELECT * FROM transactions WHERE externalId = :externalId LIMIT 1")
    suspend fun byExternalId(externalId: String): Txn?

    /** How often and how recently each category was used (transfers have no category and are left out). */
    @Query(
        """
        SELECT categoryId AS categoryId, COUNT(*) AS total,
               SUM(CASE WHEN date >= :since THEN 1 ELSE 0 END) AS recent, MAX(date) AS lastUsed
        FROM transactions WHERE categoryId > 0 GROUP BY categoryId
        """
    )
    suspend fun categoryUsage(since: Long): List<CategoryUse>

    /** Rows whose place is only a temporary "lat, lon" label (saved while offline); see PlaceRefiner. */
    @Query(
        """
        SELECT * FROM transactions
        WHERE latitude IS NOT NULL AND longitude IS NOT NULL
          AND locationName GLOB '*[0-9].[0-9][0-9][0-9][0-9][0-9], *[0-9].[0-9][0-9][0-9][0-9][0-9]'
        ORDER BY date DESC LIMIT 30
        """
    )
    suspend fun withCoordinateLabel(): List<Txn>

    /** Only renames while the place is still the temporary label, so it never overwrites an edit made meanwhile. */
    @Query("UPDATE transactions SET locationName = :name WHERE id = :id AND locationName = :old")
    suspend fun renameLocation(id: Long, old: String, name: String): Int

    @Query("SELECT MAX(date) FROM transactions WHERE externalId LIKE 'demo-%'")
    suspend fun newestDemoDate(): Long?

    @Query("UPDATE transactions SET date = date + :delta WHERE externalId LIKE 'demo-%'")
    suspend fun shiftDemoDates(delta: Long)

    /** Returns the number of rows removed (1 on success). */
    @Delete
    suspend fun delete(txn: Txn): Int

    /** Rows that affect the account: its own entries plus transfers coming in. */
    @Query("SELECT COUNT(*) FROM transactions WHERE accountId = :accountId OR transferAccountId = :accountId")
    suspend fun countForAccount(accountId: Long): Int

    @Query("UPDATE transactions SET accountId = :to WHERE accountId = :from")
    suspend fun reassignAccount(from: Long, to: Long)

    @Query("UPDATE transactions SET transferAccountId = :to WHERE transferAccountId = :from")
    suspend fun reassignTransferTarget(from: Long, to: Long)

    @Query("SELECT receiptPath FROM transactions WHERE receiptPath IS NOT NULL")
    suspend fun receiptPaths(): List<String>

    @Query("SELECT COUNT(*) FROM transactions WHERE categoryId = :categoryId")
    suspend fun countForCategory(categoryId: Long): Int

    @Query("UPDATE transactions SET categoryId = :to WHERE categoryId = :from")
    suspend fun reassignCategory(from: Long, to: Long)

    @Insert
    suspend fun insertAll(txns: List<Txn>)

    /**
     * Used by recurring posting. The unique (recurringId, recurringDue) index makes a second insert of the
     * same occurrence a no-op; returns the new row id, or -1 when it was already posted.
     */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIgnore(txn: Txn): Long

    @Query("SELECT * FROM transactions ORDER BY date, id")
    suspend fun all(): List<Txn>

    /** Gives every row without an external id a random one so later exports are stable. Returns rows changed. */
    @Query("UPDATE transactions SET externalId = lower(hex(randomblob(16))) WHERE externalId IS NULL")
    suspend fun assignMissingExternalIds(): Int

    @Query("SELECT externalId FROM transactions WHERE id = :id")
    suspend fun externalIdOf(id: Long): String?
}

@Dao
interface RecurringDao {
    @Query("SELECT * FROM recurring ORDER BY nextDue")
    fun observeAll(): Flow<List<Recurring>>

    @Query("SELECT * FROM recurring WHERE active = 1 AND nextDue <= :now")
    suspend fun due(now: Long): List<Recurring>

    @Insert
    suspend fun insert(recurring: Recurring): Long

    @Update
    suspend fun update(recurring: Recurring)

    @Delete
    suspend fun delete(recurring: Recurring)

    @Query("SELECT * FROM recurring ORDER BY id")
    suspend fun all(): List<Recurring>

    @Query("SELECT * FROM recurring WHERE id = :id")
    suspend fun byId(id: Long): Recurring?

    @Insert
    suspend fun insertAll(items: List<Recurring>)

    @Query("SELECT COUNT(*) FROM recurring WHERE accountId = :accountId")
    suspend fun countForAccount(accountId: Long): Int

    @Query("UPDATE recurring SET accountId = :to WHERE accountId = :from")
    suspend fun reassignAccount(from: Long, to: Long)

    @Query("SELECT COUNT(*) FROM recurring WHERE categoryId = :categoryId")
    suspend fun countForCategory(categoryId: Long): Int

    @Query("UPDATE recurring SET categoryId = :to WHERE categoryId = :from")
    suspend fun reassignCategory(from: Long, to: Long)
}
