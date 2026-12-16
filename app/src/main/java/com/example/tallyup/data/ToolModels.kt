package com.example.tallyup.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import java.util.UUID

/** Random identity used to recognise the same record across backups. */
fun newUid(): String = UUID.randomUUID().toString().replace("-", "")

/**
 * Someone you lend to, borrow from, split bills with or tag on a transaction.
 * Exactly one row has [isSelf] = true: "Me", used as a bill participant and payer. It cannot be deleted.
 */
@Entity(tableName = "people", indices = [Index(value = ["uid"], unique = true)])
data class Person(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val uid: String,
    val name: String,
    val note: String = "",
    val isSelf: Boolean = false,
    /** Icon library key (see IconKeys). */
    val iconKey: String = "mdi:account"
)

/**
 * Monthly limit for one expense category, VERSIONED by month. [monthKey] = year * 100 + month (202610).
 * The limit that applies to a month is the newest row whose monthKey is not after it, so changing the
 * limit in October never rewrites September. An [amount] of 0 means "no budget from this month on".
 */
@Entity(tableName = "budgets", indices = [Index(value = ["categoryId", "monthKey"], unique = true)])
data class Budget(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val categoryId: Long,
    val monthKey: Int,
    val amount: Double
)

/**
 * Money lent ([isLent] true) or borrowed. NOT income or expense. If [accountId] is set, the principal moves
 * that account's balance exactly once, through a [BalanceMove] with source LOAN and sourceId = this id.
 */
@Entity(tableName = "loans", indices = [Index(value = ["uid"], unique = true), Index("personId")])
data class Loan(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val uid: String,
    val personId: Long,
    val isLent: Boolean,
    val principal: Double,
    val date: Long,
    val dueDate: Long? = null,
    val note: String = "",
    val accountId: Long? = null
)

@Entity(tableName = "loan_payments", indices = [Index(value = ["uid"], unique = true), Index("loanId")])
data class LoanPayment(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val uid: String,
    val loanId: Long,
    val amount: Double,
    val date: Long,
    val note: String = "",
    val accountId: Long? = null
)

/**
 * A savings goal. Contributions EARMARK money; they never move an account balance and are never expenses.
 * [accountId] (optional) is the account the money sits in: it only limits how much can be earmarked.
 */
@Entity(tableName = "goals", indices = [Index(value = ["uid"], unique = true)])
data class Goal(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val uid: String,
    val name: String,
    val target: Double,
    val targetDate: Long? = null,
    val accountId: Long? = null,
    val color: Long,
    val iconKey: String,
    val note: String = ""
)

@Entity(tableName = "goal_entries", indices = [Index(value = ["uid"], unique = true), Index("goalId")])
data class GoalEntry(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val uid: String,
    val goalId: Long,
    /** Always positive; [isWithdrawal] says which way it goes. */
    val amount: Double,
    val isWithdrawal: Boolean,
    val date: Long,
    val note: String = ""
)

/**
 * A shared bill. [payerId] paid all of [total]. Shares live in [BillShare]. When the payer is "Me" and
 * [accountId] is set, my own share is recorded once as the expense [txnId] and the rest I fronted is a
 * [BalanceMove] (source BILL); settlements later bring that money back.
 */
@Entity(tableName = "bills", indices = [Index(value = ["uid"], unique = true), Index("txnId")])
data class Bill(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val uid: String,
    val title: String,
    val total: Double,
    val date: Long,
    val payerId: Long,
    /** EQUAL or CUSTOM */
    val splitType: String,
    val note: String = "",
    val accountId: Long? = null,
    val categoryId: Long? = null,
    val txnId: Long? = null
)

@Entity(tableName = "bill_shares", indices = [Index("billId"), Index("personId")])
data class BillShare(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val billId: Long,
    val personId: Long,
    val amount: Double
)

/** [fromPersonId] paid [toPersonId] to clear part of what they owed. Moves my account only when I am one side. */
@Entity(tableName = "settlements", indices = [Index(value = ["uid"], unique = true)])
data class Settlement(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val uid: String,
    val fromPersonId: Long,
    val toPersonId: Long,
    val amount: Double,
    val date: Long,
    val note: String = "",
    val accountId: Long? = null
)

@Entity(tableName = "labels", indices = [Index(value = ["uid"], unique = true)])
data class Label(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val uid: String,
    val name: String,
    val color: Long,
    val iconKey: String = "mdi:tag"
)

@Entity(tableName = "txn_labels", primaryKeys = ["txnId", "labelId"], indices = [Index("labelId")])
data class TxnLabel(val txnId: Long, val labelId: Long)

@Entity(tableName = "txn_people", primaryKeys = ["txnId", "personId"], indices = [Index("personId")])
data class TxnPerson(val txnId: Long, val personId: Long)

/** A user-defined asset or liability that is NOT an account (house, car, gold, a bank loan ...). */
@Entity(tableName = "asset_items", indices = [Index(value = ["uid"], unique = true)])
data class AssetItem(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val uid: String,
    val name: String,
    val isLiability: Boolean,
    val kind: String,
    val note: String = "",
    val archived: Boolean = false,
    val iconKey: String = "mdi:bank"
)

/** One dated value of an [AssetItem]; the newest by date is its current value. */
@Entity(tableName = "asset_values", indices = [Index("assetId")])
data class AssetValue(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val assetId: Long,
    val value: Double,
    val date: Long,
    val note: String = ""
)

/**
 * The ONLY way loans, repayments, bill fronting and settlements change an account balance.
 * Unique on (source, sourceId): editing the source updates this row, so a balance can never change twice.
 * [amount] is signed (negative = money leaves the account).
 */
@Entity(tableName = "balance_moves", indices = [Index("accountId"), Index(value = ["source", "sourceId"], unique = true)])
data class BalanceMove(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val accountId: Long,
    val amount: Double,
    val date: Long,
    /** LOAN, LOAN_PAYMENT, BILL or SETTLEMENT */
    val source: String,
    val sourceId: Long,
    val label: String = ""
)

object MoveSource {
    const val LOAN = "LOAN"
    const val LOAN_PAYMENT = "LOAN_PAYMENT"
    const val BILL = "BILL"
    const val SETTLEMENT = "SETTLEMENT"
}
