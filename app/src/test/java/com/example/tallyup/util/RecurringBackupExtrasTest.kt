package com.example.tallyup.util

import com.example.tallyup.data.AssetItem
import com.example.tallyup.data.AssetValue
import com.example.tallyup.data.Bill
import com.example.tallyup.data.BillShare
import com.example.tallyup.data.Budget
import com.example.tallyup.data.Goal
import com.example.tallyup.data.GoalEntry
import com.example.tallyup.data.Label
import com.example.tallyup.data.Loan
import com.example.tallyup.data.LoanPayment
import com.example.tallyup.data.Person
import com.example.tallyup.data.Recurring
import com.example.tallyup.data.Settlement
import com.example.tallyup.data.Txn
import com.example.tallyup.data.TxnLabel
import com.example.tallyup.data.TxnPerson
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

private fun at(y: Int, m: Int, d: Int): Long =
    LocalDate.of(y, m, d).atTime(12, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

private fun day(ms: Long): LocalDate = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).toLocalDate()

class RecurringRulesTest {
    private fun rec(freq: String, start: Long, next: Long = start, end: Long? = null, active: Boolean = true) =
        Recurring(id = 1, title = "Rent", amount = 100.0, isIncome = false, accountId = 1, categoryId = 1, frequency = freq,
            nextDue = next, active = active, startDate = start, endDate = end)

    @Test fun monthlyKeepsTheAnchorDayInsteadOfDrifting() {
        val a = at(2026, 1, 31)
        assertEquals(LocalDate.of(2026, 2, 28), day(RecurringRules.occurrence(a, "MONTHLY", 1)))
        assertEquals(LocalDate.of(2026, 3, 31), day(RecurringRules.occurrence(a, "MONTHLY", 2)))
        assertEquals(LocalDate.of(2026, 4, 30), day(RecurringRules.occurrence(a, "MONTHLY", 3)))
    }

    @Test fun weeklyAndYearlySteps() {
        val a = at(2026, 10, 25)
        assertEquals(LocalDate.of(2026, 11, 8), day(RecurringRules.occurrence(a, "WEEKLY", 2)))
        assertEquals(LocalDate.of(2028, 10, 25), day(RecurringRules.occurrence(a, "YEARLY", 2)))
    }

    @Test fun dailyPlanPostsEveryMissedDayOnce() {
        val r = rec("DAILY", at(2026, 10, 20))
        val run = RecurringRules.plan(r, at(2026, 10, 22) + 3_600_000L)
        assertEquals(listOf(20, 21, 22), run.due.map { day(it).dayOfMonth })
        assertEquals(LocalDate.of(2026, 10, 23), day(run.nextDue))
        assertFalse(run.finished)
        // running again from the saved nextDue posts nothing new
        val again = RecurringRules.plan(r.copy(nextDue = run.nextDue), at(2026, 10, 22) + 3_600_000L)
        assertTrue(again.due.isEmpty())
    }

    @Test fun nothingIsDueBeforeTheStartDate() {
        val run = RecurringRules.plan(rec("MONTHLY", at(2026, 12, 1)), at(2026, 10, 25))
        assertTrue(run.due.isEmpty())
        assertEquals(LocalDate.of(2026, 12, 1), day(run.nextDue))
    }

    @Test fun endDateStopsPostingAndMarksFinished() {
        val run = RecurringRules.plan(rec("DAILY", at(2026, 10, 20), end = at(2026, 10, 21)), at(2026, 10, 25))
        assertEquals(2, run.due.size)
        assertTrue(run.finished)
    }

    @Test fun capLeavesTheRestForTheNextRunWithoutGaps() {
        val r = rec("DAILY", at(2024, 1, 1))
        val run = RecurringRules.plan(r, at(2026, 10, 25), cap = 400)
        assertEquals(400, run.due.size)
        val next = RecurringRules.plan(r.copy(nextDue = run.nextDue), at(2026, 10, 25), cap = 400)
        assertEquals(day(run.due.last()).plusDays(1), day(next.due.first()))
    }

    @Test fun skipMissedJumpsPastNow() {
        val r = rec("WEEKLY", at(2026, 9, 1), active = false)
        val next = RecurringRules.nextAfter(r, at(2026, 10, 25))
        assertEquals(LocalDate.of(2026, 10, 27), day(next))
        assertTrue(RecurringRules.missedCount(r, at(2026, 10, 25)) > 5)
    }

    @Test fun upcomingStopsAtTheEndDateAndSkipsPaused() {
        val on = rec("DAILY", at(2026, 10, 26), end = at(2026, 10, 28))
        val list = Analytics.upcoming(listOf(on, on.copy(id = 2, active = false)), at(2026, 10, 25), at(2026, 11, 30))
        assertEquals(3, list.size)
    }

    @Test fun stateReflectsPauseAndEnd() {
        assertEquals(RecurringRules.State.ACTIVE, RecurringRules.state(rec("DAILY", at(2026, 10, 20))))
        assertEquals(RecurringRules.State.PAUSED, RecurringRules.state(rec("DAILY", at(2026, 10, 20), active = false)))
        assertEquals(RecurringRules.State.ENDED, RecurringRules.state(rec("DAILY", at(2026, 10, 20), next = at(2026, 10, 25), end = at(2026, 10, 21))))
    }

    @Test fun oldRowsWithoutStartDateUseNextDueAsAnchor() {
        val legacy = rec("MONTHLY", 0L, next = at(2026, 11, 5))
        assertEquals(at(2026, 11, 5), RecurringRules.anchorOf(legacy))
    }
}

class HabitsTest {
    private fun e(id: Long, y: Int, m: Int, d: Int, amt: Double, title: String = "Coffee") =
        Txn(id = id, title = title, amount = amt, isIncome = false, accountId = 1, categoryId = 1, date = at(y, m, d))

    @Test fun summarisesSpendingAndIgnoresTransfersAndIncome() {
        val txns = listOf(
            e(1, 2026, 10, 24, 100.0), e(2, 2026, 10, 25, 50.0), e(3, 2026, 10, 25, 70.0),
            Txn(id = 4, title = "move", amount = 900.0, isIncome = false, accountId = 1, categoryId = 0, date = at(2026, 10, 25), transferAccountId = 2),
            Txn(id = 5, title = "pay", amount = 5000.0, isIncome = true, accountId = 1, categoryId = 2, date = at(2026, 10, 25))
        )
        val r = Habits.analyse(txns, LocalDate.of(2026, 10, 22), LocalDate.of(2026, 10, 25))
        assertEquals(220.0, r.total, 0.0)
        assertEquals(3, r.count)
        assertEquals(4, r.days)
        assertEquals(55.0, r.avgPerDay, 0.0)
        assertEquals(2, r.noSpendDays)
        assertEquals(2, r.longestNoSpendStreak)
        assertEquals(1, r.repeated.size)
        assertEquals(3, r.repeated[0].count)
        assertEquals(100.0, r.largest!!.amount, 0.0)
    }

    @Test fun noSpendingGivesZerosNotNaN() {
        val r = Habits.analyse(emptyList(), LocalDate.of(2026, 10, 1), LocalDate.of(2026, 10, 7))
        assertEquals(0, r.count)
        assertEquals(0.0, r.avgPerTxn, 0.0)
        assertEquals(0.0, r.weekendShare, 0.0)
        assertNull(r.largest)
    }
}

class BackupExtrasTest {
    private fun source(): ExtrasSource {
        val me = Person(id = 1, uid = "pme", name = "Me", isSelf = true)
        val raj = Person(id = 2, uid = "praj", name = "Raj")
        val loan = Loan(id = 1, uid = "l1", personId = 2, isLent = true, principal = 500.0, date = 10L, dueDate = 99L, accountId = 7)
        val bill = Bill(id = 1, uid = "b1", title = "Dinner", total = 600.0, date = 20L, payerId = 1, splitType = "EQUAL", accountId = 7, categoryId = 3, txnId = 55)
        return ExtrasSource(
            people = listOf(me, raj),
            budgets = listOf(Budget(1, 3, 202610, 4000.0)),
            loans = listOf(loan),
            payments = listOf(LoanPayment(id = 1, uid = "lp1", loanId = 1, amount = 100.0, date = 11L, accountId = 7)),
            goals = listOf(Goal(id = 1, uid = "g1", name = "Trip", target = 900.0, targetDate = 500L, accountId = 7, color = 0xFF0F766EL, iconKey = "savings")),
            goalEntries = listOf(GoalEntry(id = 1, uid = "ge1", goalId = 1, amount = 50.0, isWithdrawal = false, date = 12L)),
            bills = listOf(bill),
            shares = listOf(BillShare(1, 1, 1, 300.0), BillShare(2, 1, 2, 300.0)),
            settlements = listOf(Settlement(id = 1, uid = "s1", fromPersonId = 2, toPersonId = 1, amount = 100.0, date = 30L, accountId = 7)),
            labels = listOf(Label(id = 1, uid = "lb1", name = "Trip", color = 0xFF2563EBL)),
            txnLabels = listOf(TxnLabel(55, 1)),
            txnPeople = listOf(TxnPerson(55, 2)),
            assets = listOf(AssetItem(id = 1, uid = "as1", name = "Flat", isLiability = false, kind = "PROPERTY")),
            assetValues = listOf(AssetValue(id = 1, assetId = 1, value = 5000000.0, date = 40L)),
            txnUid = mapOf(55L to "txn-55")
        )
    }

    @Test fun roundTripKeepsEverythingAndLinksByUid() {
        val x = BackupExtras.decode(BackupExtras.encode(source()))
        assertEquals(2, x.people.size)
        assertTrue(x.people.first { it.uid == "pme" }.isSelf)
        assertEquals(4000.0, x.budgets[0].amount, 0.0)
        assertEquals("3", x.budgets[0].categoryRef)
        assertEquals("praj", x.loans[0].personUid)
        assertEquals("7", x.loans[0].accountRef)
        assertEquals("l1", x.payments[0].loanUid)
        assertEquals("g1", x.goalEntries[0].goalUid)
        assertEquals("txn-55", x.bills[0].txnUid)
        assertEquals(2, x.shares.size)
        assertEquals("b1", x.shares[0].billUid)
        assertEquals("praj", x.settlements[0].fromUid)
        assertEquals(listOf(XTxnLabel("txn-55", "lb1")), x.txnLabels)
        assertEquals(listOf(XTxnPerson("txn-55", "praj")), x.txnPeople)
        assertEquals("as1", x.assetValues[0].assetUid)
        assertTrue(x.summary().isNotEmpty())
    }

    @Test fun balanceMovesAreNeverStoredSoTheyCannotBeCarriedTwice() {
        val json = BackupExtras.encode(source())
        assertFalse(json.has("balanceMoves"))
        assertFalse(json.has("moves"))
    }

    @Test fun unusableRecordsAreSkippedNotGuessed() {
        val o = JSONObject(
            """{"loans":[{"uid":"a","personUid":"p","principal":0,"date":1},{"uid":"b","personUid":"p","principal":50,"date":1}],
                "budgets":[{"categoryId":1,"monthKey":202613,"amount":5},{"categoryId":1,"monthKey":202610,"amount":-1}],
                "settlements":[{"uid":"s","fromUid":"x","toUid":"x","amount":5,"date":1}]}"""
        )
        val x = BackupExtras.decode(o)
        assertEquals(listOf("b"), x.loans.map { it.uid })
        assertTrue(x.budgets.isEmpty())
        assertTrue(x.settlements.isEmpty())
    }

    @Test fun missingExtrasDecodeToEmpty() {
        assertTrue(BackupExtras.decode(null).summary().isEmpty())
    }

    @Test fun versionOneBackupsStillImportAndCarryNoExtras() {
        val json = BackupJson.encode(emptyList(), emptyList(), emptyList(), emptyList(), 0L)
        val v1 = JSONObject(json).put("version", 1)
        v1.remove("extras")
        assertNull(BackupJson.decode(v1).extras)
    }

    @Test fun versionTwoBackupCarriesExtrasThroughTheBaseFormat() {
        val json = BackupJson.encode(emptyList(), emptyList(), emptyList(), emptyList(), 0L, source())
        val bundle = BackupJson.decode(JSONObject(json))
        assertNotNull(bundle.extras)
        assertEquals(1, bundle.extras!!.loans.size)
    }

    @Test fun recurringStartAndEndDatesSurviveABackup() {
        val r = Recurring(id = 1, title = "Rent", amount = 10.0, isIncome = false, accountId = 1, categoryId = 1, frequency = "MONTHLY",
            nextDue = at(2026, 11, 1), startDate = at(2026, 1, 1), endDate = at(2027, 1, 1))
        val acc = com.example.tallyup.data.Account(id = 1, name = "Cash", type = "CASH", color = 0, iconKey = "wallet", initialBalance = 0.0)
        val cat = com.example.tallyup.data.Category(id = 1, name = "Rent", iconKey = "home", color = 0, isIncome = false)
        val b = BackupJson.decode(JSONObject(BackupJson.encode(listOf(acc), listOf(cat), emptyList(), listOf(r), 0L)))
        assertEquals(at(2027, 1, 1), b.recurring[0].endDate)
        assertEquals(at(2026, 1, 1), b.recurring[0].startDate)
    }
}
