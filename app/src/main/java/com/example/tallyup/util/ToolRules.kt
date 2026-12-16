package com.example.tallyup.util

import com.example.tallyup.data.Account
import com.example.tallyup.data.AssetItem
import com.example.tallyup.data.AssetValue
import com.example.tallyup.data.BalanceMove
import com.example.tallyup.data.Bill
import com.example.tallyup.data.BillShare
import com.example.tallyup.data.Budget
import com.example.tallyup.data.Goal
import com.example.tallyup.data.GoalEntry
import com.example.tallyup.data.Loan
import com.example.tallyup.data.LoanPayment
import com.example.tallyup.data.MoveSource
import com.example.tallyup.data.Settlement
import com.example.tallyup.data.Txn
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit
import kotlin.math.max
import kotlin.math.min

/*
 * Pure Kotlin (no Android classes) so every rule can be unit tested on the JVM.
 *
 * Money rules shared by everything below:
 *  - Amounts are compared in whole cents, never with == on doubles.
 *  - Loans, repayments, fronted bill money and settlements are never Txn rows. They move an account
 *    only through ONE BalanceMove per source row (see MoveRules), so they can never count as income
 *    or expense and can never change a balance twice.
 *  - Goal contributions move nothing at all: they earmark money that is already in an account.
 */

object Cents {
    fun of(v: Double): Long = Math.round(v * 100.0)
    fun toDouble(c: Long): Double = c / 100.0
}

// ============================================================================================
// Budgets
// ============================================================================================

object BudgetMath {
    fun key(m: YearMonth): Int = m.year * 100 + m.monthValue
    fun monthOf(key: Int): YearMonth = YearMonth.of(key / 100, key % 100)

    /**
     * The limit in force for [categoryId] in [month]: the newest row not after that month. A row with
     * amount 0 means "budget removed from this month on". Older months keep the limit they had.
     */
    fun limitFor(rows: List<Budget>, categoryId: Long, month: YearMonth): Double? {
        val k = key(month)
        val row = rows.filter { it.categoryId == categoryId && it.monthKey <= k }.maxByOrNull { it.monthKey } ?: return null
        return row.amount.takeIf { it > 0.0 }
    }

    /** Expense only; transfers are excluded (they are neither spending nor earning). */
    fun spentByCategory(txns: List<Txn>, month: YearMonth): Map<Long, Double> =
        txns.filter { !it.isTransfer && !it.isIncome && YearMonth.from(Analytics.day(it.date)) == month }
            .groupBy { it.categoryId }
            .mapValues { (_, list) -> Money.sum(list.map { it.amount }) }

    enum class Level { OK, NEAR, REACHED, OVER }

    data class Line(val categoryId: Long, val limit: Double, val spent: Double) {
        val remaining: Double get() = Money.round(limit - spent)
        val percent: Double get() = if (limit <= 0.0) 0.0 else spent / limit * 100.0
        val level: Level
            get() {
                val s = Cents.of(spent)
                val l = Cents.of(limit)
                return when {
                    s > l -> Level.OVER
                    s == l -> Level.REACHED
                    percent >= 80.0 -> Level.NEAR
                    else -> Level.OK
                }
            }
    }

    /** One line per expense category that has a limit in [month]. */
    fun lines(rows: List<Budget>, expenseCategoryIds: List<Long>, txns: List<Txn>, month: YearMonth): List<Line> {
        val spent = spentByCategory(txns, month)
        return expenseCategoryIds.mapNotNull { id ->
            limitFor(rows, id, month)?.let { Line(id, it, spent[id] ?: 0.0) }
        }
    }

    data class Totals(val limit: Double, val spent: Double) {
        val remaining: Double get() = Money.round(limit - spent)
        val percent: Double get() = if (limit <= 0.0) 0.0 else spent / limit * 100.0
    }

    fun totals(lines: List<Line>): Totals =
        Totals(Money.sum(lines.map { it.limit }), Money.sum(lines.map { it.spent }))
}

// ============================================================================================
// Loans
// ============================================================================================

object LoanMath {
    enum class Status { OPEN, PARTIAL, PAID, OVERDUE }

    data class View(
        val loan: Loan,
        val paid: Double,
        val outstanding: Double,
        val status: Status,
        /** Negative when overdue; null without a due date. */
        val daysToDue: Long?
    )

    fun paid(loanId: Long, payments: List<LoanPayment>): Double =
        Money.sum(payments.filter { it.loanId == loanId }.map { it.amount })

    fun view(loan: Loan, payments: List<LoanPayment>, today: LocalDate): View {
        val paid = paid(loan.id, payments)
        val outstanding = max(0.0, Money.round(loan.principal - paid))
        val days = loan.dueDate?.let { ChronoUnit.DAYS.between(today, Analytics.day(it)) }
        val status = when {
            Cents.of(outstanding) <= 0L -> Status.PAID
            days != null && days < 0 -> Status.OVERDUE
            Cents.of(paid) > 0L -> Status.PARTIAL
            else -> Status.OPEN
        }
        return View(loan, paid, outstanding, status, days)
    }

    fun views(loans: List<Loan>, payments: List<LoanPayment>, today: LocalDate): List<View> =
        loans.map { view(it, payments, today) }

    /** A repayment must be positive and may not exceed what is still outstanding. */
    fun paymentError(v: View, amount: Double): String? = when {
        amount <= 0.0 -> "Enter an amount above zero"
        Cents.of(amount) > Cents.of(v.outstanding) -> "That is more than the outstanding balance"
        else -> null
    }

    /** The principal can't drop below what has already been repaid. */
    fun principalError(paid: Double, newPrincipal: Double): String? = when {
        newPrincipal <= 0.0 -> "Enter an amount above zero"
        Cents.of(newPrincipal) < Cents.of(paid) -> "Already repaid more than that"
        else -> null
    }

    data class Summary(
        val owedToMe: Double,
        val iOwe: Double,
        val overdue: List<View>,
        val dueSoon: List<View>
    )

    fun summary(views: List<View>, soonDays: Int = 7): Summary {
        val open = views.filter { it.status != Status.PAID }
        return Summary(
            owedToMe = Money.sum(open.filter { it.loan.isLent }.map { it.outstanding }),
            iOwe = Money.sum(open.filter { !it.loan.isLent }.map { it.outstanding }),
            overdue = open.filter { it.status == Status.OVERDUE }.sortedBy { it.daysToDue },
            dueSoon = open.filter { it.daysToDue != null && it.daysToDue in 0..soonDays.toLong() }.sortedBy { it.daysToDue }
        )
    }
}

// ============================================================================================
// Goals
// ============================================================================================

object GoalMath {
    enum class Status { ACTIVE, DONE, OVERDUE }

    data class View(
        val goal: Goal,
        val saved: Double,
        val remaining: Double,
        val percent: Double,
        val status: Status,
        val daysLeft: Long?,
        /** What to put aside per month to finish on time; null when done, undated or already late. */
        val monthlyNeeded: Double?
    )

    fun saved(goalId: Long, entries: List<GoalEntry>): Double =
        Money.sum(entries.filter { it.goalId == goalId }.map { if (it.isWithdrawal) -it.amount else it.amount })

    fun view(goal: Goal, entries: List<GoalEntry>, today: LocalDate): View {
        val saved = max(0.0, saved(goal.id, entries))
        val remaining = max(0.0, Money.round(goal.target - saved))
        val percent = if (goal.target <= 0.0) 0.0 else min(100.0, max(0.0, saved / goal.target * 100.0))
        val days = goal.targetDate?.let { ChronoUnit.DAYS.between(today, Analytics.day(it)) }
        val done = Cents.of(remaining) <= 0L
        val status = when {
            done -> Status.DONE
            days != null && days < 0 -> Status.OVERDUE
            else -> Status.ACTIVE
        }
        val monthly = if (!done && days != null && days >= 0) {
            val months = max(1.0, Math.ceil(days / 30.0))
            Money.round(remaining / months)
        } else null
        return View(goal, saved, remaining, percent, status, days, monthly)
    }

    /** Money already earmarked by goals linked to [accountId]. */
    fun reservedOn(accountId: Long, goals: List<Goal>, entries: List<GoalEntry>): Double =
        Money.sum(goals.filter { it.accountId == accountId }.map { max(0.0, saved(it.id, entries)) })

    /**
     * Why a contribution is not allowed, or null. With a linked account the money must exist and must not
     * already be earmarked by a goal: that is what stops the same money being counted twice.
     */
    fun contributionError(goal: Goal, amount: Double, goals: List<Goal>, entries: List<GoalEntry>, accountBalance: Double?): String? {
        if (amount <= 0.0) return "Enter an amount above zero"
        val acc = goal.accountId ?: return null
        val balance = accountBalance ?: return null
        val free = Money.round(balance - reservedOn(acc, goals, entries))
        return if (Cents.of(amount) > Cents.of(free)) "Only ${Fmt.plain(max(0.0, free))} of that account is free (the rest is already set aside for goals)" else null
    }

    fun withdrawalError(goal: Goal, amount: Double, entries: List<GoalEntry>): String? = when {
        amount <= 0.0 -> "Enter an amount above zero"
        Cents.of(amount) > Cents.of(saved(goal.id, entries)) -> "That is more than what is saved"
        else -> null
    }
}

// ============================================================================================
// Bill splitting
// ============================================================================================

object SplitMath {
    /** [count] equal shares of [total] in whole cents; the leftover cents go to the first participants. */
    fun equalShares(total: Double, count: Int): List<Double> {
        if (count <= 0) return emptyList()
        val cents = Cents.of(total)
        val base = cents / count
        val extra = (cents % count).toInt()
        return List(count) { Cents.toDouble(base + if (it < extra) 1 else 0) }
    }

    /** Null when the custom amounts add up to the total exactly. */
    fun customError(total: Double, amounts: List<Double>): String? {
        if (amounts.isEmpty()) return "Add at least one participant"
        if (amounts.any { it < 0.0 }) return "Amounts can't be negative"
        val sum = amounts.sumOf { Cents.of(it) }
        val t = Cents.of(total)
        return when {
            sum == t -> null
            sum < t -> "${Fmt.plain(Cents.toDouble(t - sum))} is not assigned yet"
            else -> "Shares are ${Fmt.plain(Cents.toDouble(sum - t))} over the total"
        }
    }

    /** [from] owes [to] [amount] (always positive). */
    data class Debt(val from: Long, val to: Long, val amount: Double)

    /**
     * Net pairwise debts. Each share of a non-payer is a debt to the payer; each settlement reduces what
     * the payer-of-the-settlement owes the receiver. Opposite debts between two people are netted.
     */
    fun debts(bills: List<Bill>, shares: List<BillShare>, settlements: List<Settlement>): List<Debt> {
        val ledger = HashMap<Pair<Long, Long>, Long>()
        fun add(debtor: Long, creditor: Long, cents: Long) {
            if (debtor == creditor || cents == 0L) return
            ledger[debtor to creditor] = (ledger[debtor to creditor] ?: 0L) + cents
        }
        val payer = bills.associate { it.id to it.payerId }
        for (s in shares) {
            val p = payer[s.billId] ?: continue
            add(s.personId, p, Cents.of(s.amount))
        }
        for (st in settlements) add(st.fromPersonId, st.toPersonId, -Cents.of(st.amount))

        val out = ArrayList<Debt>()
        val seen = HashSet<Pair<Long, Long>>()
        for ((k, _) in ledger) {
            val (a, b) = k
            val pair = if (a < b) a to b else b to a
            if (!seen.add(pair)) continue
            val net = (ledger[pair.first to pair.second] ?: 0L) - (ledger[pair.second to pair.first] ?: 0L)
            when {
                net > 0 -> out.add(Debt(pair.first, pair.second, Cents.toDouble(net)))
                net < 0 -> out.add(Debt(pair.second, pair.first, Cents.toDouble(-net)))
            }
        }
        return out.sortedWith(compareBy({ it.from }, { it.to }))
    }

    /** What [personId] owes in total and is owed in total. */
    fun totalsFor(debts: List<Debt>, personId: Long): Pair<Double, Double> {
        val owes = Money.sum(debts.filter { it.from == personId }.map { it.amount })
        val owed = Money.sum(debts.filter { it.to == personId }.map { it.amount })
        return owed to owes
    }

    /** A settlement may clear at most what [from] currently owes [to]. */
    fun settlementError(debts: List<Debt>, from: Long, to: Long, amount: Double): String? {
        if (from == to) return "Pick two different people"
        if (amount <= 0.0) return "Enter an amount above zero"
        val owed = debts.firstOrNull { it.from == from && it.to == to }?.amount ?: 0.0
        return if (Cents.of(amount) > Cents.of(owed)) "That is more than what is owed (${Fmt.plain(owed)})" else null
    }
}

// ============================================================================================
// Balance moves: the single path from loans / bills / settlements to account balances
// ============================================================================================

object MoveRules {
    /** Lending takes the principal out of the account; borrowing puts it in. Null without an account. */
    fun loanMove(l: Loan, personName: String): BalanceMove? = l.accountId?.let {
        BalanceMove(
            accountId = it, amount = if (l.isLent) -l.principal else l.principal, date = l.date,
            source = MoveSource.LOAN, sourceId = l.id, label = (if (l.isLent) "Lent to " else "Borrowed from ") + personName
        )
    }

    /** A repayment on a loan I lent comes back in; one on a loan I borrowed goes out. */
    fun paymentMove(l: Loan, p: LoanPayment, personName: String): BalanceMove? = p.accountId?.let {
        BalanceMove(
            accountId = it, amount = if (l.isLent) p.amount else -p.amount, date = p.date,
            source = MoveSource.LOAN_PAYMENT, sourceId = p.id,
            label = (if (l.isLent) "Repayment from " else "Repayment to ") + personName
        )
    }

    fun selfShare(shares: List<BillShare>, selfId: Long): Double =
        Money.sum(shares.filter { it.personId == selfId }.map { it.amount })

    /**
     * When I paid the whole bill from an account, my own share is the expense row (the bill's Txn) and the
     * rest is money I fronted: it leaves the account now and comes back through settlements.
     */
    fun billMove(b: Bill, shares: List<BillShare>, selfId: Long): BalanceMove? {
        val acc = b.accountId ?: return null
        if (b.payerId != selfId) return null
        val fronted = Money.round(b.total - selfShare(shares, selfId))
        if (Cents.of(fronted) <= 0L) return null
        return BalanceMove(
            accountId = acc, amount = -fronted, date = b.date,
            source = MoveSource.BILL, sourceId = b.id, label = "Paid for others: ${b.title}"
        )
    }

    /** Only settlements where I am the payer or the receiver touch an account. */
    fun settlementMove(s: Settlement, selfId: Long, personName: String): BalanceMove? {
        val acc = s.accountId ?: return null
        return when (selfId) {
            s.fromPersonId -> BalanceMove(
                accountId = acc, amount = -s.amount, date = s.date,
                source = MoveSource.SETTLEMENT, sourceId = s.id, label = "Settled with $personName"
            )
            s.toPersonId -> BalanceMove(
                accountId = acc, amount = s.amount, date = s.date,
                source = MoveSource.SETTLEMENT, sourceId = s.id, label = "Settled by $personName"
            )
            else -> null
        }
    }
}

// ============================================================================================
// Net worth
// ============================================================================================

object NetWorthCalc {
    data class Result(
        val accountAssets: Double,
        val accountLiabilities: Double,
        val manualAssets: Double,
        val manualLiabilities: Double,
        val loansReceivable: Double,
        val loansPayable: Double
    ) {
        val totalAssets: Double get() = Money.sum(listOf(accountAssets, manualAssets, loansReceivable))
        val totalLiabilities: Double get() = Money.sum(listOf(accountLiabilities, manualLiabilities, loansPayable))
        val net: Double get() = Money.round(totalAssets - totalLiabilities)
    }

    fun currentValue(item: AssetItem, values: List<AssetValue>): Double =
        values.filter { it.assetId == item.id }
            .maxWithOrNull(compareBy<AssetValue>({ it.date }, { it.id }))?.value ?: 0.0

    /**
     * Account balances already include everything that moved through accounts (loans, settlements), so a
     * loan is added here only as what is still outstanding. Goals are NOT added: they earmark account money.
     * Manual items are things that are not accounts (property, vehicle, a bank loan ...).
     */
    fun compute(
        balances: Collection<Double>,
        items: List<AssetItem>,
        values: List<AssetValue>,
        loans: List<LoanMath.View>
    ): Result {
        val acc = Analytics.netWorth(balances)
        val active = items.filter { !it.archived }
        val open = loans.filter { it.status != LoanMath.Status.PAID }
        return Result(
            accountAssets = acc.assets,
            accountLiabilities = acc.liabilities,
            manualAssets = Money.sum(active.filter { !it.isLiability }.map { max(0.0, currentValue(it, values)) }),
            manualLiabilities = Money.sum(active.filter { it.isLiability }.map { max(0.0, currentValue(it, values)) }),
            loansReceivable = Money.sum(open.filter { it.loan.isLent }.map { it.outstanding }),
            loansPayable = Money.sum(open.filter { !it.loan.isLent }.map { it.outstanding })
        )
    }

    /** A manual item named like an account would double count that account's money. */
    fun duplicatesAccount(name: String, accounts: List<Account>): Boolean =
        accounts.any { it.name.trim().equals(name.trim(), ignoreCase = true) }
}
