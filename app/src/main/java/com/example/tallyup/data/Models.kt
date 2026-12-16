package com.example.tallyup.data

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Ignore
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "accounts")
data class Account(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    /** CASH, BANK, CARD or WALLET */
    val type: String,
    /** ARGB colour as a Long, e.g. 0xFF0F766EL */
    val color: Long,
    val iconKey: String,
    val initialBalance: Double,
    /** Optional account holder / subtitle shown on the account card. Empty when unset. */
    @ColumnInfo(defaultValue = "''") val holder: String = ""
)

@Entity(tableName = "categories")
data class Category(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val iconKey: String,
    val color: Long,
    val isIncome: Boolean
)

@Entity(
    tableName = "transactions",
    indices = [
        Index("accountId"), Index("categoryId"), Index("date"), Index("externalId"),
        // One posted transaction per recurring entry and due time: makes double posting impossible.
        Index(value = ["recurringId", "recurringDue"], unique = true)
    ]
)
data class Txn(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val amount: Double,
    val isIncome: Boolean,
    val accountId: Long,
    val categoryId: Long,
    /** epoch millis */
    val date: Long,
    val note: String = "",
    /** Optional place label; null when no location is attached. */
    val locationName: String? = null,
    val latitude: Double? = null,
    val longitude: Double? = null,
    /** File name of the receipt photo inside the app's private receipts folder; null when none. */
    val receiptPath: String? = null,
    /**
     * Non-null marks this row as a TRANSFER: money moves from [accountId] (source) to this account.
     * Transfers are never income or expense; [isIncome] is false and [categoryId] is 0 for them.
     */
    val transferAccountId: Long? = null,
    /**
     * Stable identity used only to recognise the same transaction across imports/backups (a Paisa uuid,
     * or a random id assigned on first JSON export). Null for rows that were never exported/imported.
     */
    val externalId: String? = null,
    /** Set when a recurring entry posted this row. With [recurringDue] it is unique, so an occurrence can post only once. */
    val recurringId: Long? = null,
    val recurringDue: Long? = null
) {
    @get:Ignore
    val isTransfer: Boolean get() = transferAccountId != null
}

@Entity(tableName = "recurring")
data class Recurring(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val amount: Double,
    val isIncome: Boolean,
    val accountId: Long,
    val categoryId: Long,
    /** DAILY, WEEKLY, MONTHLY or YEARLY */
    val frequency: String,
    val nextDue: Long,
    val active: Boolean = true,
    /** Anchor of the schedule (first due time). 0 on rows created before v5; treated as [nextDue]. */
    val startDate: Long = 0L,
    /** Last day (epoch millis) an occurrence may post; null = never ends. */
    val endDate: Long? = null
)
