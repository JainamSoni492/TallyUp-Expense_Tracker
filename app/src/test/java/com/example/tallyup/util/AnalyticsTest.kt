package com.example.tallyup.util

import com.example.tallyup.data.Account
import com.example.tallyup.data.Recurring
import com.example.tallyup.data.Txn
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AnalyticsTest {
    private val zone = ZoneId.systemDefault()
    private fun ms(d: LocalDate, hour: Int = 12) = d.atTime(hour, 0).atZone(zone).toInstant().toEpochMilli()

    private var nextId = 1L
    private fun expense(d: LocalDate, amt: Double, acc: Long = 1, cat: Long = 1) =
        Txn(id = nextId++, title = "e", amount = amt, isIncome = false, accountId = acc, categoryId = cat, date = ms(d))

    private fun income(d: LocalDate, amt: Double, acc: Long = 1) =
        Txn(id = nextId++, title = "i", amount = amt, isIncome = true, accountId = acc, categoryId = 9, date = ms(d))

    private fun transfer(d: LocalDate, amt: Double, from: Long, to: Long) =
        Txn(id = nextId++, title = "t", amount = amt, isIncome = false, accountId = from, categoryId = 0, date = ms(d), transferAccountId = to)

    private val day = LocalDate.of(2026, 10, 24) // a Saturday

    @Test fun transfersAreNeverIncomeOrExpense() {
        val rows = listOf(expense(day, 100.0), income(day, 500.0), transfer(day, 9999.0, 1, 2))
        val s = Analytics.monthSummary(rows, YearMonth.of(2026, 10))
        assertEquals(500.0, s.income, 0.0)
        assertEquals(100.0, s.expense, 0.0)
        assertEquals(400.0, s.savings, 0.0)
        assertEquals(80.0, s.savingsRate!!, 1e-9)
        val b = Analytics.incomeVsExpense(rows, day, day.plusDays(1), Analytics.Granularity.DAY)
        assertEquals(1, b.size)
        assertEquals(500.0, b[0].income, 0.0)
        assertEquals(100.0, b[0].expense, 0.0)
        assertTrue(Analytics.categoryTotals(rows, day, day.plusDays(1), income = false).none { it.categoryId == 0L })
        // Activity counts income/expense rows only: the expense and the income, not the transfer.
        assertEquals(2, Analytics.activityByDay(rows, day, day.plusDays(1))[day]!!.count)
    }

    @Test fun savingsRateIsNullWithoutIncome() {
        val s = Analytics.monthSummary(listOf(expense(day, 50.0)), YearMonth.of(2026, 10))
        assertNull(s.savingsRate)
        assertEquals(-50.0, s.savings, 0.0)
    }

    @Test fun percentChangeNeedsABaseline() {
        assertNull(Analytics.percentChange(100.0, 0.0))
        assertEquals(50.0, Analytics.percentChange(150.0, 100.0)!!, 1e-9)
        assertEquals(-25.0, Analytics.percentChange(75.0, 100.0)!!, 1e-9)
    }

    @Test fun bucketsCoverEmptyDaysAsRealZeros() {
        val rows = listOf(expense(day, 10.0), expense(day.plusDays(2), 30.0))
        val b = Analytics.incomeVsExpense(rows, day, day.plusDays(3), Analytics.Granularity.DAY)
        assertEquals(listOf(10.0, 0.0, 30.0), b.map { it.expense })
    }

    @Test fun weekBucketsStartOnMonday() {
        val b = Analytics.incomeVsExpense(listOf(expense(day, 10.0)), day.minusDays(10), day.plusDays(1), Analytics.Granularity.WEEK)
        assertTrue(b.all { it.start.dayOfWeek == java.time.DayOfWeek.MONDAY })
        assertEquals(10.0, b.sumOf { it.expense }, 0.0)
    }

    @Test fun monthAndYearBuckets() {
        val rows = listOf(expense(LocalDate.of(2026, 8, 5), 1.0), expense(LocalDate.of(2026, 10, 5), 2.0))
        val m = Analytics.incomeVsExpense(rows, LocalDate.of(2026, 8, 1), LocalDate.of(2026, 11, 1), Analytics.Granularity.MONTH)
        assertEquals(listOf(1.0, 0.0, 2.0), m.map { it.expense })
        val y = Analytics.incomeVsExpense(rows, LocalDate.of(2026, 1, 1), LocalDate.of(2027, 1, 1), Analytics.Granularity.YEAR)
        assertEquals(listOf(3.0), y.map { it.expense })
    }

    @Test fun emptyOrReversedRangeGivesNoBuckets() {
        assertTrue(Analytics.incomeVsExpense(emptyList(), day, day, Analytics.Granularity.DAY).isEmpty())
        assertTrue(Analytics.incomeVsExpense(emptyList(), day, day.minusDays(1), Analytics.Granularity.DAY).isEmpty())
    }

    @Test fun cumulativeNetStopsAtToday() {
        val rows = listOf(income(LocalDate.of(2026, 10, 1), 100.0), expense(LocalDate.of(2026, 10, 3), 30.0))
        val s = Analytics.cumulativeNet(rows, YearMonth.of(2026, 10), lastDay = 4)
        assertEquals(31, s.size)
        assertEquals(100.0, s[0]!!, 0.0)
        assertEquals(70.0, s[2]!!, 0.0)
        assertEquals(70.0, s[3]!!, 0.0)
        assertNull(s[4])
    }

    @Test fun cumulativeNetIgnoresTransfers() {
        val rows = listOf(transfer(LocalDate.of(2026, 10, 2), 500.0, 1, 2))
        val s = Analytics.cumulativeNet(rows, YearMonth.of(2026, 10), 5)
        assertTrue(s.take(5).all { it == 0.0 })
    }

    @Test fun weekCompareSplitsMondayToSunday() {
        // 2026-10-24 is a Saturday; its week starts Monday 2026-10-19.
        val rows = listOf(
            expense(LocalDate.of(2026, 10, 19), 10.0),
            expense(day, 40.0),
            expense(LocalDate.of(2026, 10, 12), 5.0),
            income(day, 999.0),
            transfer(day, 777.0, 1, 2)
        )
        val w = Analytics.weekCompare(rows, day)
        assertEquals(5, w.todayIndex)
        assertEquals(10.0, w.thisWeek[0], 0.0)
        assertEquals(40.0, w.thisWeek[5], 0.0)
        assertEquals(50.0, w.thisTotal, 0.0)
        assertEquals(5.0, w.lastWeek[0], 0.0)
        assertEquals(5.0, w.lastTotal, 0.0)
    }

    @Test fun last30ComparesAgainstThePreviousThirty() {
        val rows = listOf(
            expense(day, 100.0),
            expense(day.minusDays(29), 50.0),
            expense(day.minusDays(30), 80.0),
            expense(day.minusDays(59), 20.0),
            expense(day.minusDays(60), 1000.0)
        )
        val l = Analytics.last30(rows, day)
        assertEquals(150.0, l.total, 0.0)
        assertEquals(100.0, l.previousTotal, 0.0)
        assertEquals(50.0, l.change!!, 1e-9)
        assertEquals(30, l.running.size)
        assertEquals(150.0, l.running.last(), 0.0)
        assertEquals(50.0, l.running.first(), 0.0)
    }

    @Test fun last30HasNoChangeWithoutAPreviousPeriod() {
        assertNull(Analytics.last30(listOf(expense(day, 10.0)), day).change)
    }

    @Test fun upcomingStepsLikeTheRecurringProcessor() {
        val r = Recurring(id = 1, title = "Rent", amount = 100.0, isIncome = false, accountId = 1, categoryId = 1,
            frequency = "WEEKLY", nextDue = ms(day.plusDays(1)))
        val inactive = r.copy(id = 2, active = false)
        val list = Analytics.upcoming(listOf(r, inactive), ms(day), ms(day.plusDays(15)))
        assertEquals(3, list.size) // day+1, day+8, day+15
        assertTrue(list.all { it.recurringId == 1L })
        assertEquals(list.map { it.due }.sorted(), list.map { it.due })
    }

    @Test fun upcomingSeriesIsNullWhenNothingIsScheduled() {
        val actual: List<Double?> = List(31) { if (it < 24) 0.0 else null }
        assertNull(Analytics.upcomingSeries(actual, YearMonth.of(2026, 10), emptyList(), day))
    }

    @Test fun upcomingSeriesContinuesFromTheLastKnownDay() {
        val actual: List<Double?> = List(31) { if (it < 24) 100.0 else null }
        val r = Recurring(id = 1, title = "Sub", amount = 30.0, isIncome = false, accountId = 1, categoryId = 1,
            frequency = "MONTHLY", nextDue = ms(LocalDate.of(2026, 10, 28)))
        val s = Analytics.upcomingSeries(actual, YearMonth.of(2026, 10), listOf(r), day)
        assertNotNull(s)
        assertEquals(100.0, s!![23]!!, 0.0)
        assertEquals(100.0, s[26]!!, 0.0)
        assertEquals(70.0, s[27]!!, 0.0)
        assertEquals(70.0, s[30]!!, 0.0)
        assertNull(s[22])
    }

    @Test fun balanceHistoryMatchesTheLedger() {
        val cash = Account(id = 1, name = "Cash", type = "CASH", color = 0, iconKey = "w", initialBalance = 1000.0)
        val rows = listOf(
            expense(day.minusDays(5), 100.0, acc = 1),       // before the range
            income(day, 50.0, acc = 1),
            transfer(day.plusDays(1), 200.0, from = 1, to = 2),
            transfer(day.plusDays(2), 70.0, from = 2, to = 1)
        )
        val h = Analytics.balanceHistory(cash, rows, day, day.plusDays(3))
        assertEquals(listOf(950.0, 750.0, 820.0), h.map { it.balance })
        assertEquals(Ledger.balance(cash, rows), h.last().balance, 0.0)
    }

    @Test fun balanceHistoryOfEmptyRangeIsEmpty() {
        val cash = Account(id = 1, name = "Cash", type = "CASH", color = 0, iconKey = "w", initialBalance = 1.0)
        assertTrue(Analytics.balanceHistory(cash, emptyList(), day, day).isEmpty())
    }

    @Test fun netWorthSplitsAssetsAndLiabilities() {
        val nw = Analytics.netWorth(listOf(1000.0, 250.5, -300.0, 0.0))
        assertEquals(1250.5, nw.assets, 0.0)
        assertEquals(300.0, nw.liabilities, 0.0)
        assertEquals(950.5, nw.net, 0.0)
    }

    @Test fun heatLevelScalesWithTheBusiestDay() {
        assertEquals(0, Analytics.heatLevel(0, 10))
        assertEquals(0, Analytics.heatLevel(3, 0))
        assertEquals(4, Analytics.heatLevel(10, 10))
        assertEquals(1, Analytics.heatLevel(1, 10))
        assertEquals(2, Analytics.heatLevel(3, 10))
        assertEquals(3, Analytics.heatLevel(6, 10))
    }

    @Test fun monthlyRecurringTotalCountsActiveExpensesOnly() {
        fun r(f: String, a: Double, inc: Boolean = false, active: Boolean = true) =
            Recurring(title = "x", amount = a, isIncome = inc, accountId = 1, categoryId = 1, frequency = f, nextDue = 0, active = active)
        val total = Analytics.monthlyRecurringExpense(
            listOf(r("MONTHLY", 100.0), r("YEARLY", 1200.0), r("WEEKLY", 12.0), r("MONTHLY", 999.0, inc = true), r("MONTHLY", 999.0, active = false))
        )
        assertEquals(100.0 + 100.0 + 52.0, total, 1e-9)
    }

    @Test fun placesGroupByLocationAndSkipTransfers() {
        val a = expense(day, 10.0).copy(locationName = "Cafe")
        val b = expense(day, 20.0).copy(locationName = " Cafe ")
        val c = expense(day, 5.0).copy(locationName = "Gym")
        val t = transfer(day, 500.0, 1, 2).copy(locationName = "Bank")
        val none = expense(day, 1.0)
        val p = Analytics.places(listOf(a, b, c, t, none))
        assertEquals(listOf("Cafe", "Gym"), p.map { it.name })
        assertEquals(2, p[0].count)
        assertEquals(30.0, p[0].expense, 0.0)
    }

    @Test fun autoGranularityPicksReadableBuckets() {
        assertEquals(Analytics.Granularity.DAY, Analytics.autoGranularity(30))
        assertEquals(Analytics.Granularity.WEEK, Analytics.autoGranularity(90))
        assertEquals(Analytics.Granularity.MONTH, Analytics.autoGranularity(365))
        assertEquals(Analytics.Granularity.YEAR, Analytics.autoGranularity(2000))
    }
}
