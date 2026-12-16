package com.example.tallyup.util

import com.example.tallyup.data.Account
import com.example.tallyup.data.BalanceMove
import com.example.tallyup.data.Recurring
import com.example.tallyup.data.Txn
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAdjusters
import java.util.Locale

/**
 * All numbers shown on the dashboard and in the charts are computed here, from stored rows only.
 * Nothing is estimated or invented: a day with no transactions is a real zero, and a series that
 * cannot be known (the future, or a month with no data) is null / empty rather than filled in.
 *
 * Transfers ([Txn.isTransfer]) are never income or expense. Every function that sums income or
 * expense skips them; only [balanceHistory] looks at them, because they do move account balances.
 *
 * No Android classes are used so the file can be unit tested on the JVM.
 */
object Analytics {
    private val zone: ZoneId get() = ZoneId.systemDefault()

    fun day(ms: Long): LocalDate = Instant.ofEpochMilli(ms).atZone(zone).toLocalDate()

    fun startMs(d: LocalDate): Long = d.atStartOfDay(zone).toInstant().toEpochMilli()

    /** Income/expense rows (no transfers) whose day is in [from, toExclusive). */
    fun flows(txns: List<Txn>, from: LocalDate, toExclusive: LocalDate): List<Txn> {
        val s = startMs(from)
        val e = startMs(toExclusive)
        return txns.filter { !it.isTransfer && it.date >= s && it.date < e }
    }

    // ---------------------------------------------------------------- income vs expense buckets

    enum class Granularity(val label: String) {
        DAY("Day"), WEEK("Week"), MONTH("Month"), YEAR("Year")
    }

    data class Bucket(val start: LocalDate, val label: String, val income: Double, val expense: Double) {
        val net: Double get() = Money.round(income - expense)
    }

    fun bucketStart(d: LocalDate, g: Granularity): LocalDate = when (g) {
        Granularity.DAY -> d
        Granularity.WEEK -> d.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        Granularity.MONTH -> d.withDayOfMonth(1)
        Granularity.YEAR -> d.withDayOfYear(1)
    }

    fun nextBucket(start: LocalDate, g: Granularity): LocalDate = when (g) {
        Granularity.DAY -> start.plusDays(1)
        Granularity.WEEK -> start.plusWeeks(1)
        Granularity.MONTH -> start.plusMonths(1)
        Granularity.YEAR -> start.plusYears(1)
    }

    private fun bucketLabel(start: LocalDate, g: Granularity): String = when (g) {
        Granularity.DAY -> start.format(DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH))
        Granularity.WEEK -> start.format(DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH))
        Granularity.MONTH -> start.format(DateTimeFormatter.ofPattern("MMM yy", Locale.ENGLISH))
        Granularity.YEAR -> start.year.toString()
    }

    /**
     * Income and expense per [g] bucket over [from, toExclusive). Every bucket in the range is returned,
     * including ones with no activity (a real 0). Transfers are excluded.
     */
    fun incomeVsExpense(txns: List<Txn>, from: LocalDate, toExclusive: LocalDate, g: Granularity): List<Bucket> {
        if (!from.isBefore(toExclusive)) return emptyList()
        val rows = flows(txns, from, toExclusive)
        val byStart = rows.groupBy { bucketStart(day(it.date), g) }
        val out = ArrayList<Bucket>()
        var cur = bucketStart(from, g)
        var guard = 0
        while (cur.isBefore(toExclusive) && guard < 5000) {
            val list = byStart[cur].orEmpty()
            out.add(
                Bucket(
                    start = cur,
                    label = bucketLabel(cur, g),
                    income = Money.sum(list.filter { it.isIncome }.map { it.amount }),
                    expense = Money.sum(list.filter { !it.isIncome }.map { it.amount })
                )
            )
            cur = nextBucket(cur, g)
            guard++
        }
        return out
    }

    /** A sensible bucket size for a range of [days] days so charts stay readable. */
    fun autoGranularity(days: Long): Granularity = when {
        days <= 35 -> Granularity.DAY
        days <= 200 -> Granularity.WEEK
        days <= 1100 -> Granularity.MONTH
        else -> Granularity.YEAR
    }

    // ---------------------------------------------------------------- categories

    data class CategoryTotal(val categoryId: Long, val amount: Double)

    /** Total per category for expense (or income) rows in [from, toExclusive), largest first. */
    fun categoryTotals(txns: List<Txn>, from: LocalDate, toExclusive: LocalDate, income: Boolean): List<CategoryTotal> =
        flows(txns, from, toExclusive)
            .filter { it.isIncome == income }
            .groupBy { it.categoryId }
            .map { (id, list) -> CategoryTotal(id, Money.sum(list.map { it.amount })) }
            .sortedByDescending { it.amount }

    // ---------------------------------------------------------------- month summary

    data class MonthSummary(val income: Double, val expense: Double) {
        val savings: Double get() = Money.round(income - expense)

        /** Savings as a share of income; null when there was no income to compare against. */
        val savingsRate: Double? get() = if (income > 0.0) savings / income * 100.0 else null
    }

    fun monthSummary(txns: List<Txn>, month: YearMonth): MonthSummary {
        val rows = flows(txns, month.atDay(1), month.plusMonths(1).atDay(1))
        return MonthSummary(Ledger.income(rows), Ledger.expense(rows))
    }

    /** Percent change from [previous] to [current]; null when there is no earlier figure to compare to. */
    fun percentChange(current: Double, previous: Double): Double? =
        if (previous > 0.0) (current - previous) / previous * 100.0 else null

    // ---------------------------------------------------------------- trend

    /**
     * Running (income - expense) for each day of [month], index 0 = day 1. Days after [lastDay] are null
     * (they have not happened). Pass [lastDay] = null for a finished month.
     */
    fun cumulativeNet(txns: List<Txn>, month: YearMonth, lastDay: Int? = null): List<Double?> {
        val len = month.lengthOfMonth()
        val cutoff = lastDay?.coerceIn(0, len) ?: len
        val rows = flows(txns, month.atDay(1), month.plusMonths(1).atDay(1))
        val perDay = DoubleArray(len)
        for (t in rows) {
            val d = day(t.date).dayOfMonth - 1
            perDay[d] += if (t.isIncome) t.amount else -t.amount
        }
        val out = ArrayList<Double?>(len)
        var running = 0.0
        for (i in 0 until len) {
            if (i < cutoff) {
                running = Money.round(running + perDay[i])
                out.add(running)
            } else {
                out.add(null)
            }
        }
        return out
    }

    data class Upcoming(
        val recurringId: Long,
        val title: String,
        val amount: Double,
        val isIncome: Boolean,
        val due: Long,
        val accountId: Long,
        val categoryId: Long
    )

    /**
     * Every occurrence of an active recurring entry whose due time is in (fromMs, toMs], soonest first.
     * Uses the same schedule rule as the app's recurring processor ([RecurringRules]) and stops at an entry's end date.
     */
    fun upcoming(recurring: List<Recurring>, fromMs: Long, toMs: Long): List<Upcoming> {
        val out = ArrayList<Upcoming>()
        for (r in recurring) {
            if (!r.active) continue
            for (due in RecurringRules.between(r, fromMs, toMs)) {
                out.add(Upcoming(r.id, r.title, r.amount, r.isIncome, due, r.accountId, r.categoryId))
            }
        }
        return out.sortedBy { it.due }
    }

    /**
     * Continues [actual] (this month's running net, nulls for days not yet reached) with scheduled
     * recurring entries for the remaining days of [month]. Returns null when no recurring entry
     * falls in the rest of the month, so the chart draws nothing instead of a flat made-up line.
     * The first value is anchored on the last known day so the dashed line joins the solid one.
     */
    fun upcomingSeries(actual: List<Double?>, month: YearMonth, recurring: List<Recurring>, today: LocalDate): List<Double?>? {
        val len = month.lengthOfMonth()
        val lastKnown = actual.indexOfLast { it != null }
        if (lastKnown < 0 || lastKnown >= len - 1) return null
        val from = startMs(today.plusDays(1)) - 1
        val to = startMs(month.plusMonths(1).atDay(1)) - 1
        val items = upcoming(recurring, from, to)
        if (items.isEmpty()) return null
        val perDay = DoubleArray(len)
        for (u in items) {
            val d = day(u.due).dayOfMonth - 1
            if (d in 0 until len) perDay[d] += if (u.isIncome) u.amount else -u.amount
        }
        val out = ArrayList<Double?>(len)
        var running = actual[lastKnown] ?: 0.0
        for (i in 0 until len) {
            when {
                i < lastKnown -> out.add(null)
                i == lastKnown -> out.add(running)
                else -> {
                    running = Money.round(running + perDay[i])
                    out.add(running)
                }
            }
        }
        return out
    }

    // ---------------------------------------------------------------- weekly / last 30 days

    data class WeekCompare(
        val thisWeek: List<Double>,
        val lastWeek: List<Double>,
        /** 0 = Monday .. 6 = Sunday: index of today within this week. Days after it have not happened. */
        val todayIndex: Int
    ) {
        val thisTotal: Double get() = Money.sum(thisWeek)
        val lastTotal: Double get() = Money.sum(lastWeek)
    }

    /** Expense per weekday (Mon..Sun) for the week containing [today] and the week before it. */
    fun weekCompare(txns: List<Txn>, today: LocalDate): WeekCompare {
        val monday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        fun week(start: LocalDate): List<Double> {
            val rows = flows(txns, start, start.plusDays(7)).filter { !it.isIncome }
            val byDay = rows.groupBy { day(it.date) }
            return (0 until 7).map { i -> Money.sum(byDay[start.plusDays(i.toLong())].orEmpty().map { it.amount }) }
        }
        return WeekCompare(week(monday), week(monday.minusWeeks(1)), today.dayOfWeek.value - 1)
    }

    data class Last30(
        val total: Double,
        val previousTotal: Double,
        /** Running expense for each of the last 30 days, oldest first (always 30 values). */
        val running: List<Double>,
        val previousRunning: List<Double>
    ) {
        val change: Double? get() = percentChange(total, previousTotal)
    }

    /** Expense in the 30 days ending [today] (inclusive) versus the 30 days before that. */
    fun last30(txns: List<Txn>, today: LocalDate): Last30 {
        val curStart = today.minusDays(29)
        val prevStart = today.minusDays(59)
        fun running(start: LocalDate): List<Double> {
            val byDay = flows(txns, start, start.plusDays(30)).filter { !it.isIncome }.groupBy { day(it.date) }
            var acc = 0.0
            return (0 until 30).map { i ->
                acc = Money.round(acc + Money.sum(byDay[start.plusDays(i.toLong())].orEmpty().map { it.amount }))
                acc
            }
        }
        val cur = running(curStart)
        val prev = running(prevStart)
        return Last30(cur.last(), prev.last(), cur, prev)
    }

    /**
     * Running expense total for each day in [from, toExclusive), oldest first (one value per day, so
     * two ranges of the same length line up by index). Transfers and income are excluded.
     */
    fun runningExpense(txns: List<Txn>, from: LocalDate, toExclusive: LocalDate): List<Double> {
        if (!from.isBefore(toExclusive)) return emptyList()
        val byDay = flows(txns, from, toExclusive).filter { !it.isIncome }.groupBy { day(it.date) }
        val out = ArrayList<Double>()
        var acc = 0.0
        var d = from
        while (d.isBefore(toExclusive)) {
            acc = Money.round(acc + Money.sum(byDay[d].orEmpty().map { it.amount }))
            out.add(acc)
            d = d.plusDays(1)
        }
        return out
    }

    // ---------------------------------------------------------------- heatmap

    data class DayActivity(val count: Int, val expense: Double, val income: Double)

    /** Income/expense transaction count and totals per day in [from, toExclusive). Days with none are absent. */
    fun activityByDay(txns: List<Txn>, from: LocalDate, toExclusive: LocalDate): Map<LocalDate, DayActivity> =
        flows(txns, from, toExclusive).groupBy { day(it.date) }.mapValues { (_, list) ->
            DayActivity(
                count = list.size,
                expense = Ledger.expense(list),
                income = Ledger.income(list)
            )
        }

    /** 0 (none) .. 4 (busiest) shade for a day with [count] transactions, relative to the busiest day [max]. */
    fun heatLevel(count: Int, max: Int): Int {
        if (count <= 0 || max <= 0) return 0
        val r = count.toDouble() / max
        return when {
            r > 0.75 -> 4
            r > 0.5 -> 3
            r > 0.25 -> 2
            else -> 1
        }
    }

    // ---------------------------------------------------------------- accounts

    data class NetWorth(val assets: Double, val liabilities: Double) {
        val net: Double get() = Money.round(assets - liabilities)
    }

    /** Positive account balances are assets, negative ones (e.g. an overdrawn card) are liabilities. */
    fun netWorth(balances: Collection<Double>): NetWorth =
        NetWorth(
            assets = Money.sum(balances.filter { it > 0.0 }),
            liabilities = Money.sum(balances.filter { it < 0.0 }.map { -it })
        )

    data class BalancePoint(val day: LocalDate, val balance: Double)

    /**
     * End-of-day balance of [account] for each day in [from, toExclusive), derived with the same
     * [Ledger] rules the Accounts tab uses (starting balance + every transaction up to that day,
     * including transfers in and out). Because balances are computed from stored rows, this is exact
     * history, not an estimate. Empty for an empty range.
     */
    fun balanceHistory(
        account: Account, txns: List<Txn>, from: LocalDate, toExclusive: LocalDate,
        moves: List<BalanceMove> = emptyList()
    ): List<BalancePoint> {
        if (!from.isBefore(toExclusive)) return emptyList()
        val fromMs = startMs(from)
        var running = Money.round(
            account.initialBalance +
                Money.sum(txns.filter { it.date < fromMs }.map { Ledger.effect(it, account.id) }) +
                Money.sum(moves.filter { it.accountId == account.id && it.date < fromMs }.map { it.amount })
        )
        val byDay = txns.filter { it.date >= fromMs && Ledger.affects(it, account.id) }
            .groupBy { day(it.date) }
        val movesByDay = moves.filter { it.accountId == account.id && it.date >= fromMs }.groupBy { day(it.date) }
        val out = ArrayList<BalancePoint>()
        var d = from
        while (d.isBefore(toExclusive)) {
            val delta = Money.sum(byDay[d].orEmpty().map { Ledger.effect(it, account.id) }) +
                Money.sum(movesByDay[d].orEmpty().map { it.amount })
            running = Money.round(running + delta)
            out.add(BalancePoint(d, running))
            d = d.plusDays(1)
        }
        return out
    }

    // ---------------------------------------------------------------- recurring / places

    /** Monthly equivalent of an active recurring entry (daily x30, weekly x52/12, yearly /12). */
    fun monthlyEquivalent(r: Recurring): Double = when (r.frequency) {
        "DAILY" -> r.amount * 30.0
        "WEEKLY" -> r.amount * 52.0 / 12.0
        "YEARLY" -> r.amount / 12.0
        else -> r.amount
    }

    /** Monthly recurring expense total across active entries. */
    fun monthlyRecurringExpense(recurring: List<Recurring>): Double =
        Money.round(recurring.filter { it.active && !it.isIncome }.sumOf { monthlyEquivalent(it) })

    data class PlaceTotal(val name: String, val count: Int, val expense: Double)

    /** Transactions grouped by their saved location label (rows without a location are skipped). */
    fun places(txns: List<Txn>): List<PlaceTotal> =
        txns.filter { !it.isTransfer && !it.locationName.isNullOrBlank() }
            .groupBy { it.locationName!!.trim() }
            .map { (name, list) -> PlaceTotal(name, list.size, Ledger.expense(list)) }
            .sortedWith(compareByDescending<PlaceTotal> { it.count }.thenBy { it.name.lowercase() })
}
