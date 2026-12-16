package com.example.tallyup.data

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        Account::class, Category::class, Txn::class, Recurring::class,
        Person::class, Budget::class, Loan::class, LoanPayment::class, Goal::class, GoalEntry::class,
        Bill::class, BillShare::class, Settlement::class, Label::class, TxnLabel::class, TxnPerson::class,
        AssetItem::class, AssetValue::class, BalanceMove::class, Pending::class, SavedPlace::class
    ],
    version = 8,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun accounts(): AccountDao
    abstract fun categories(): CategoryDao
    abstract fun txns(): TxnDao
    abstract fun recurring(): RecurringDao
    abstract fun tools(): ToolsDao
    abstract fun pendings(): PendingDao
    abstract fun savedPlaces(): SavedPlaceDao
}

/** v1 -> v2: optional location and receipt photo on transactions. Existing rows keep NULLs. */
val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE transactions ADD COLUMN locationName TEXT")
        db.execSQL("ALTER TABLE transactions ADD COLUMN latitude REAL")
        db.execSQL("ALTER TABLE transactions ADD COLUMN longitude REAL")
        db.execSQL("ALTER TABLE transactions ADD COLUMN receiptPath TEXT")
    }
}

/**
 * v2 -> v3: account holder/subtitle and transfers between accounts. Existing rows keep their data:
 * accounts get an empty holder, transactions get a NULL transfer target (so they stay income/expense).
 */
val MIGRATION_2_3 = object : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE accounts ADD COLUMN holder TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE transactions ADD COLUMN transferAccountId INTEGER")
    }
}

/**
 * v3 -> v4: adds a nullable external id (plus index) to transactions so imports and backups can
 * recognise rows they have already seen. Existing rows get NULL; nothing is dropped or rewritten.
 */
val MIGRATION_3_4 = object : Migration(3, 4) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE transactions ADD COLUMN externalId TEXT")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_transactions_externalId ON transactions(externalId)")
    }
}

/**
 * v4 -> v5: Money & Tools. Only ADDS: new tables, two nullable/defaulted columns on transactions and
 * recurring, one index. No existing row is deleted or rewritten, except that recurring rows get
 * startDate = nextDue (their schedule anchor) and a "Me" person is created.
 */
val MIGRATION_4_5 = object : Migration(4, 5) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE transactions ADD COLUMN recurringId INTEGER")
        db.execSQL("ALTER TABLE transactions ADD COLUMN recurringDue INTEGER")
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_transactions_recurringId_recurringDue ON transactions(recurringId, recurringDue)")
        db.execSQL("ALTER TABLE recurring ADD COLUMN startDate INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE recurring ADD COLUMN endDate INTEGER")
        db.execSQL("UPDATE recurring SET startDate = nextDue WHERE startDate = 0")

        db.execSQL("CREATE TABLE IF NOT EXISTS people (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, uid TEXT NOT NULL, name TEXT NOT NULL, note TEXT NOT NULL, isSelf INTEGER NOT NULL)")
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_people_uid ON people(uid)")
        db.execSQL("INSERT INTO people (uid, name, note, isSelf) VALUES (lower(hex(randomblob(16))), 'Me', '', 1)")

        db.execSQL("CREATE TABLE IF NOT EXISTS budgets (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, categoryId INTEGER NOT NULL, monthKey INTEGER NOT NULL, amount REAL NOT NULL)")
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_budgets_categoryId_monthKey ON budgets(categoryId, monthKey)")

        db.execSQL("CREATE TABLE IF NOT EXISTS loans (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, uid TEXT NOT NULL, personId INTEGER NOT NULL, isLent INTEGER NOT NULL, principal REAL NOT NULL, date INTEGER NOT NULL, dueDate INTEGER, note TEXT NOT NULL, accountId INTEGER)")
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_loans_uid ON loans(uid)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_loans_personId ON loans(personId)")

        db.execSQL("CREATE TABLE IF NOT EXISTS loan_payments (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, uid TEXT NOT NULL, loanId INTEGER NOT NULL, amount REAL NOT NULL, date INTEGER NOT NULL, note TEXT NOT NULL, accountId INTEGER)")
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_loan_payments_uid ON loan_payments(uid)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_loan_payments_loanId ON loan_payments(loanId)")

        db.execSQL("CREATE TABLE IF NOT EXISTS goals (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, uid TEXT NOT NULL, name TEXT NOT NULL, target REAL NOT NULL, targetDate INTEGER, accountId INTEGER, color INTEGER NOT NULL, iconKey TEXT NOT NULL, note TEXT NOT NULL)")
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_goals_uid ON goals(uid)")

        db.execSQL("CREATE TABLE IF NOT EXISTS goal_entries (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, uid TEXT NOT NULL, goalId INTEGER NOT NULL, amount REAL NOT NULL, isWithdrawal INTEGER NOT NULL, date INTEGER NOT NULL, note TEXT NOT NULL)")
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_goal_entries_uid ON goal_entries(uid)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_goal_entries_goalId ON goal_entries(goalId)")

        db.execSQL("CREATE TABLE IF NOT EXISTS bills (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, uid TEXT NOT NULL, title TEXT NOT NULL, total REAL NOT NULL, date INTEGER NOT NULL, payerId INTEGER NOT NULL, splitType TEXT NOT NULL, note TEXT NOT NULL, accountId INTEGER, categoryId INTEGER, txnId INTEGER)")
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_bills_uid ON bills(uid)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_bills_txnId ON bills(txnId)")

        db.execSQL("CREATE TABLE IF NOT EXISTS bill_shares (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, billId INTEGER NOT NULL, personId INTEGER NOT NULL, amount REAL NOT NULL)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_bill_shares_billId ON bill_shares(billId)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_bill_shares_personId ON bill_shares(personId)")

        db.execSQL("CREATE TABLE IF NOT EXISTS settlements (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, uid TEXT NOT NULL, fromPersonId INTEGER NOT NULL, toPersonId INTEGER NOT NULL, amount REAL NOT NULL, date INTEGER NOT NULL, note TEXT NOT NULL, accountId INTEGER)")
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_settlements_uid ON settlements(uid)")

        db.execSQL("CREATE TABLE IF NOT EXISTS labels (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, uid TEXT NOT NULL, name TEXT NOT NULL, color INTEGER NOT NULL)")
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_labels_uid ON labels(uid)")

        db.execSQL("CREATE TABLE IF NOT EXISTS txn_labels (txnId INTEGER NOT NULL, labelId INTEGER NOT NULL, PRIMARY KEY(txnId, labelId))")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_txn_labels_labelId ON txn_labels(labelId)")

        db.execSQL("CREATE TABLE IF NOT EXISTS txn_people (txnId INTEGER NOT NULL, personId INTEGER NOT NULL, PRIMARY KEY(txnId, personId))")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_txn_people_personId ON txn_people(personId)")

        db.execSQL("CREATE TABLE IF NOT EXISTS asset_items (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, uid TEXT NOT NULL, name TEXT NOT NULL, isLiability INTEGER NOT NULL, kind TEXT NOT NULL, note TEXT NOT NULL, archived INTEGER NOT NULL)")
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_asset_items_uid ON asset_items(uid)")

        db.execSQL("CREATE TABLE IF NOT EXISTS asset_values (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, assetId INTEGER NOT NULL, value REAL NOT NULL, date INTEGER NOT NULL, note TEXT NOT NULL)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_asset_values_assetId ON asset_values(assetId)")

        db.execSQL("CREATE TABLE IF NOT EXISTS balance_moves (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, accountId INTEGER NOT NULL, amount REAL NOT NULL, date INTEGER NOT NULL, source TEXT NOT NULL, sourceId INTEGER NOT NULL, label TEXT NOT NULL)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_balance_moves_accountId ON balance_moves(accountId)")
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_balance_moves_source_sourceId ON balance_moves(source, sourceId)")
    }
}

/**
 * v5 -> v6: icons for people, labels and assets/liabilities. Only ADDS three columns with a default, then gives
 * existing asset rows an icon that matches their kind. Existing icon keys elsewhere (accounts, categories, goals)
 * are not touched: they keep working through the original built-in key set.
 */
val MIGRATION_5_6 = object : Migration(5, 6) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE people ADD COLUMN iconKey TEXT NOT NULL DEFAULT 'mdi:account'")
        db.execSQL("ALTER TABLE labels ADD COLUMN iconKey TEXT NOT NULL DEFAULT 'mdi:tag'")
        db.execSQL("ALTER TABLE asset_items ADD COLUMN iconKey TEXT NOT NULL DEFAULT 'mdi:bank'")
        db.execSQL(
            "UPDATE asset_items SET iconKey = CASE kind " +
                "WHEN 'PROPERTY' THEN 'mdi:home-city' WHEN 'VEHICLE' THEN 'mdi:car' WHEN 'INVESTMENT' THEN 'mdi:trending-up' " +
                "WHEN 'VALUABLES' THEN 'mdi:diamond-stone' WHEN 'HOME_LOAN' THEN 'mdi:home-city' WHEN 'VEHICLE_LOAN' THEN 'mdi:car' " +
                "WHEN 'CREDIT' THEN 'mdi:credit-card' ELSE 'mdi:bank' END"
        )
    }
}

/** v6 -> v7: pending money to give/get. Only ADDS one table. */
val MIGRATION_6_7 = object : Migration(6, 7) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("CREATE TABLE IF NOT EXISTS pendings (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, uid TEXT NOT NULL, name TEXT NOT NULL, amount REAL NOT NULL, toGive INTEGER NOT NULL, txnId INTEGER, accountId INTEGER, date INTEGER NOT NULL, note TEXT NOT NULL)")
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_pendings_uid ON pendings(uid)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_pendings_txnId ON pendings(txnId)")
    }
}

/** v7 -> v8: places the user saved (or picked) so a shop is offered again when they are nearby. Only ADDS one table. */
val MIGRATION_7_8 = object : Migration(7, 8) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("CREATE TABLE IF NOT EXISTS saved_places (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, name TEXT NOT NULL, lat REAL NOT NULL, lon REAL NOT NULL, createdAt INTEGER NOT NULL)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_saved_places_name ON saved_places(name)")
    }
}
