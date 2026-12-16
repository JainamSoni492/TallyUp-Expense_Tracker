package com.example.tallyup.util

import com.example.tallyup.data.Recurring
import com.example.tallyup.data.Txn
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * Recurring schedule maths. Occurrences are computed from a fixed ANCHOR (the first due time) as
 * anchor + n * unit, never by repeatedly adding to the previous date. A monthly entry that starts on
 * 31 January therefore falls on 28/29 February, then 31 March again (no drift to the 28th).
 */
object RecurringRules {
    private val zone: ZoneId get() = ZoneId.systemDefault()

    /** n-th occurrence (n = 0 is the anchor itself). */
    fun occurrence(anchor: Long, frequency: String, n: Int): Long {
        val base = Instant.ofEpochMilli(anchor).atZone(zone)
        val t = when (frequency) {
            "DAILY" -> base.plusDays(n.toLong())
            "WEEKLY" -> base.plusWeeks(n.toLong())
            "YEARLY" -> base.plusYears(n.toLong())
            else -> base.plusMonths(n.toLong())
        }
        return t.toInstant().toEpochMilli()
    }

    fun anchorOf(r: Recurring): Long = if (r.startDate > 0L) r.startDate else r.nextDue

    private fun day(ms: Long): LocalDate = Instant.ofEpochMilli(ms).atZone(zone).toLocalDate()

    /** True when [due] falls after the last allowed day. */
    fun pastEnd(endDate: Long?, due: Long): Boolean = endDate != null && day(due).isAfter(day(endDate))

    /** Index of the first occurrence at or after [ms]. */
    private fun indexAtOrAfter(anchor: Long, frequency: String, ms: Long): Int {
        var n = 0
        // Estimate to avoid walking years of daily steps one by one.
        val approx = when (frequency) {
            "DAILY" -> (ms - anchor) / 86_400_000L
            "WEEKLY" -> (ms - anchor) / (7 * 86_400_000L)
            "YEARLY" -> (ms - anchor) / (365 * 86_400_000L)
            else -> (ms - anchor) / (30 * 86_400_000L)
        }
        if (approx > 3) n = (approx - 3).toInt()
        while (occurrence(anchor, frequency, n) < ms) n++
        return n
    }

    data class Run(
        /** Occurrences to post now, oldest first. */
        val due: List<Long>,
        /** Next occurrence that has not been posted. */
        val nextDue: Long,
        /** True when no later occurrence is allowed (end date reached). */
        val finished: Boolean
    )

    /**
     * Occurrences of [r] due at or before [now], respecting the end date. At most [cap] per call; when the
     * cap is hit [nextDue] points at the first unposted one, so the next run carries on without a gap.
     */
    fun plan(r: Recurring, now: Long, cap: Int = 400): Run {
        val anchor = anchorOf(r)
        var n = indexAtOrAfter(anchor, r.frequency, r.nextDue)
        val out = ArrayList<Long>()
        var due = occurrence(anchor, r.frequency, n)
        while (due <= now && !pastEnd(r.endDate, due) && out.size < cap) {
            out.add(due)
            n++
            due = occurrence(anchor, r.frequency, n)
        }
        return Run(out, due, pastEnd(r.endDate, due))
    }

    /** First occurrence strictly after [now] (used to skip occurrences missed while an entry was paused). */
    fun nextAfter(r: Recurring, now: Long): Long {
        val anchor = anchorOf(r)
        var n = indexAtOrAfter(anchor, r.frequency, r.nextDue)
        var due = occurrence(anchor, r.frequency, n)
        while (due <= now) {
            n++
            due = occurrence(anchor, r.frequency, n)
        }
        return due
    }

    /** How many occurrences would post if the entry ran now (used by the resume dialog). */
    fun missedCount(r: Recurring, now: Long): Int = plan(r, now, cap = 1000).due.size

    /** Occurrences in (fromMs, toMs] for the upcoming lists, respecting the end date. Does not change anything. */
    fun between(r: Recurring, fromMs: Long, toMs: Long, cap: Int = 1000): List<Long> {
        val anchor = anchorOf(r)
        var n = indexAtOrAfter(anchor, r.frequency, r.nextDue)
        val out = ArrayList<Long>()
        var due = occurrence(anchor, r.frequency, n)
        while (due <= toMs && !pastEnd(r.endDate, due) && out.size < cap) {
            if (due > fromMs) out.add(due)
            n++
            due = occurrence(anchor, r.frequency, n)
        }
        return out
    }

    enum class State { ACTIVE, PAUSED, ENDED }

    fun state(r: Recurring): State = when {
        pastEnd(r.endDate, r.nextDue) -> State.ENDED
        !r.active -> State.PAUSED
        else -> State.ACTIVE
    }
}

/** Patterns in spending, from income/expense rows only (transfers, loans and settlements are never in it). */
object Habits {
    data class TitleTotal(val title: String, val count: Int, val total: Double)

    data class Result(
        val from: LocalDate,
        val toInclusive: LocalDate,
        val days: Int,
        val total: Double,
        val count: Int,
        val avgPerDay: Double,
        val avgPerTxn: Double,
        val largest: Txn?,
        /** Monday..Sunday: average spend on that weekday across the range. */
        val weekdayAvg: List<Double>,
        val weekendShare: Double,
        /** Share of spend in day 1-10, 11-20 and 21-end of the month. */
        val monthPhaseShare: List<Double>,
        val noSpendDays: Int,
        val longestNoSpendStreak: Int,
        val repeated: List<TitleTotal>
    )

    fun analyse(txns: List<Txn>, from: LocalDate, toInclusive: LocalDate): Result {
        val days = (toInclusive.toEpochDay() - from.toEpochDay() + 1).toInt().coerceAtLeast(1)
        val expenses = Analytics.flows(txns, from, toInclusive.plusDays(1)).filter { !it.isIncome }
        val total = Money.sum(expenses.map { it.amount })

        val byDay = expenses.groupBy { Analytics.day(it.date) }
        val weekdayTotals = DoubleArray(7)
        val weekdayCount = IntArray(7)
        var weekend = 0.0
        val phase = DoubleArray(3)
        var noSpend = 0
        var streak = 0
        var longest = 0
        var d = from
        while (!d.isAfter(toInclusive)) {
            val idx = d.dayOfWeek.ordinal // Monday = 0
            weekdayCount[idx]++
            val spent = Money.sum(byDay[d].orEmpty().map { it.amount })
            weekdayTotals[idx] += spent
            if (d.dayOfWeek == DayOfWeek.SATURDAY || d.dayOfWeek == DayOfWeek.SUNDAY) weekend += spent
            phase[if (d.dayOfMonth <= 10) 0 else if (d.dayOfMonth <= 20) 1 else 2] += spent
            if (spent <= 0.0) { noSpend++; streak++; if (streak > longest) longest = streak } else streak = 0
            d = d.plusDays(1)
        }
        fun share(v: Double) = if (total <= 0.0) 0.0 else v / total
        val repeated = expenses.groupBy { it.title.trim().lowercase() }
            .filter { it.key.isNotEmpty() && it.value.size >= 2 }
            .map { (_, list) -> TitleTotal(list.first().title.trim(), list.size, Money.sum(list.map { it.amount })) }
            .sortedByDescending { it.total }
            .take(5)
        return Result(
            from = from, toInclusive = toInclusive, days = days, total = total, count = expenses.size,
            avgPerDay = Money.round(total / days),
            avgPerTxn = if (expenses.isEmpty()) 0.0 else Money.round(total / expenses.size),
            largest = expenses.maxByOrNull { it.amount },
            weekdayAvg = List(7) { if (weekdayCount[it] == 0) 0.0 else Money.round(weekdayTotals[it] / weekdayCount[it]) },
            weekendShare = share(weekend),
            monthPhaseShare = phase.map { share(it) },
            noSpendDays = noSpend, longestNoSpendStreak = longest, repeated = repeated
        )
    }
}
