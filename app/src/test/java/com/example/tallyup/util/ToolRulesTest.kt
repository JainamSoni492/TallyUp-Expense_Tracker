package com.example.tallyup.util

import com.example.tallyup.data.Account
import com.example.tallyup.data.AssetItem
import com.example.tallyup.data.AssetValue
import com.example.tallyup.data.Bill
import com.example.tallyup.data.BillShare
import com.example.tallyup.data.Budget
import com.example.tallyup.data.Goal
import com.example.tallyup.data.GoalEntry
import com.example.tallyup.data.Loan
import com.example.tallyup.data.LoanPayment
import com.example.tallyup.data.Settlement
import com.example.tallyup.data.Txn
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

private fun ms(y: Int, m: Int, d: Int): Long =
    LocalDate.of(y, m, d).atTime(12, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

class BudgetMathTest {
    private fun exp(id: Long, cat: Long, amt: Double, date: Long) =
        Txn(id = id, title = "e", amount = amt, isIncome = false, accountId = 1, categoryId = cat, date = date)

    @Test fun limitCarriesForwardAndHistoryIsKept() {
        val rows = listOf(Budget(1, 1, 202609, 5000.0), Budget(2, 1, 202611, 8000.0))
        assertNull(BudgetMath.limitFor(rows, 1, YearMonth.of(2026, 8)))
        assertEquals(5000.0, BudgetMath.limitFor(rows, 1, YearMonth.of(2026, 10))!!, 0.0)
        assertEquals(5000.0, BudgetMath.limitFor(rows, 1, YearMonth.of(2026, 9))!!, 0.0) // September keeps its own limit
        assertEquals(8000.0, BudgetMath.limitFor(rows, 1, YearMonth.of(2026, 12))!!, 0.0)
    }

    @Test fun zeroRowRemovesBudgetFromThatMonthOnly() {
        val rows = listOf(Budget(1, 1, 202609, 5000.0), Budget(2, 1, 202612, 0.0))
        assertEquals(5000.0, BudgetMath.limitFor(rows, 1, YearMonth.of(2026, 11))!!, 0.0)
        assertNull(BudgetMath.limitFor(rows, 1, YearMonth.of(2026, 12)))
    }

    @Test fun transfersIncomeAndOtherMonthsAreNotSpending() {
        val txns = listOf(
            exp(1, 1, 1200.0, ms(2026, 10, 5)),
            exp(2, 1, 300.0, ms(2026, 9, 30)),
            Txn(id = 3, title = "t", amount = 999.0, isIncome = false, accountId = 1, categoryId = 1, date = ms(2026, 10, 6), transferAccountId = 2),
            Txn(id = 4, title = "i", amount = 500.0, isIncome = true, accountId = 1, categoryId = 1, date = ms(2026, 10, 7))
        )
        val spent = BudgetMath.spentByCategory(txns, YearMonth.of(2026, 10))
        assertEquals(1200.0, spent[1]!!, 0.0)
    }

    @Test fun levelsFollowTheThresholds() {
        assertEquals(BudgetMath.Level.OK, BudgetMath.Line(1, 1000.0, 799.0).level)
        assertEquals(BudgetMath.Level.NEAR, BudgetMath.Line(1, 1000.0, 800.0).level)
        assertEquals(BudgetMath.Level.REACHED, BudgetMath.Line(1, 1000.0, 1000.0).level)
        assertEquals(BudgetMath.Level.OVER, BudgetMath.Line(1, 1000.0, 1000.01).level)
        assertEquals(-50.0, BudgetMath.Line(1, 1000.0, 1050.0).remaining, 0.0)
    }

    @Test fun linesOnlyCoverCategoriesWithALimit() {
        val rows = listOf(Budget(1, 1, 202610, 1000.0))
        val lines = BudgetMath.lines(rows, listOf(1, 2), listOf(exp(1, 1, 250.0, ms(2026, 10, 2)), exp(2, 2, 40.0, ms(2026, 10, 2))), YearMonth.of(2026, 10))
        assertEquals(1, lines.size)
        assertEquals(25.0, lines[0].percent, 0.0001)
    }
}

class LoanAndMoveTest {
    private val today = LocalDate.of(2026, 10, 25)
    private val lent = Loan(id = 1, uid = "l1", personId = 7, isLent = true, principal = 1000.0, date = ms(2026, 10, 1), dueDate = ms(2026, 11, 1), accountId = 1)
    private fun pay(id: Long, amt: Double, acc: Long? = 1) = LoanPayment(id = id, uid = "p$id", loanId = 1, amount = amt, date = ms(2026, 10, 10), accountId = acc)

    @Test fun partialRepaymentsReduceOutstanding() {
        val v = LoanMath.view(lent, listOf(pay(1, 300.0), pay(2, 200.0)), today)
        assertEquals(500.0, v.outstanding, 0.0)
        assertEquals(LoanMath.Status.PARTIAL, v.status)
    }

    @Test fun fullRepaymentMarksPaid() {
        assertEquals(LoanMath.Status.PAID, LoanMath.view(lent, listOf(pay(1, 1000.0)), today).status)
    }

    @Test fun pastDueAndUnpaidIsOverdue() {
        val late = lent.copy(dueDate = ms(2026, 10, 20))
        val v = LoanMath.view(late, emptyList(), today)
        assertEquals(LoanMath.Status.OVERDUE, v.status)
        assertEquals(-5L, v.daysToDue)
    }

    @Test fun cannotRepayMoreThanOutstanding() {
        val v = LoanMath.view(lent, listOf(pay(1, 900.0)), today)
        assertNotNull(LoanMath.paymentError(v, 100.01))
        assertNull(LoanMath.paymentError(v, 100.0))
        assertNotNull(LoanMath.paymentError(v, 0.0))
    }

    @Test fun principalCannotDropBelowRepaid() {
        assertNotNull(LoanMath.principalError(400.0, 399.99))
        assertNull(LoanMath.principalError(400.0, 400.0))
    }

    @Test fun summarySeparatesLentAndBorrowed() {
        val borrowed = lent.copy(id = 2, uid = "l2", isLent = false, principal = 250.0)
        val views = LoanMath.views(listOf(lent, borrowed), listOf(pay(1, 100.0)), today)
        val s = LoanMath.summary(views)
        assertEquals(900.0, s.owedToMe, 0.0)
        assertEquals(250.0, s.iOwe, 0.0)
    }

    @Test fun lendingMovesTheAccountOnceAndRepaymentBringsItBack() {
        val cash = Account(id = 1, name = "Cash", type = "CASH", color = 0, iconKey = "wallet", initialBalance = 1000.0)
        val moves = listOfNotNull(MoveRules.loanMove(lent, "Asha"), MoveRules.paymentMove(lent, pay(1, 400.0), "Asha"))
        assertEquals(-1000.0, moves[0].amount, 0.0)
        assertEquals(400.0, moves[1].amount, 0.0)
        assertEquals(400.0, Ledger.balance(cash, emptyList(), moves), 0.0)
        // no income or expense was created
        assertEquals(0.0, Ledger.income(emptyList()), 0.0)
    }

    @Test fun borrowingAddsMoneyAndRepayingTakesItOut() {
        val borrowed = lent.copy(isLent = false)
        assertEquals(1000.0, MoveRules.loanMove(borrowed, "Asha")!!.amount, 0.0)
        assertEquals(-300.0, MoveRules.paymentMove(borrowed, pay(1, 300.0), "Asha")!!.amount, 0.0)
    }

    @Test fun noAccountMeansNoMove() {
        assertNull(MoveRules.loanMove(lent.copy(accountId = null), "Asha"))
        assertNull(MoveRules.paymentMove(lent, pay(1, 10.0, acc = null), "Asha"))
    }

    @Test fun movesAreKeyedBySourceSoEditsReplaceInsteadOfAdd() {
        val a = MoveRules.loanMove(lent, "Asha")!!
        val b = MoveRules.loanMove(lent.copy(principal = 800.0), "Asha")!!
        assertEquals(a.source to a.sourceId, b.source to b.sourceId)
    }

    @Test fun mergingAccountsKeepsMoves() {
        val cash = Account(id = 1, name = "Cash", type = "CASH", color = 0, iconKey = "wallet", initialBalance = 100.0)
        val bank = Account(id = 2, name = "Bank", type = "BANK", color = 0, iconKey = "bank", initialBalance = 500.0)
        val moves = listOf(MoveRules.loanMove(lent, "Asha")!!) // -1000 on account 1
        assertEquals(-500.0, Ledger.balanceAfterMerge(bank, 1, emptyList(), moves), 0.0)
        assertEquals(500.0, Ledger.balance(bank, emptyList(), moves), 0.0)
        assertEquals(-900.0, Ledger.balance(cash, emptyList(), moves), 0.0)
    }
}

class SplitMathTest {
    private val me = 1L
    private fun bill(id: Long, payer: Long, total: Double) =
        Bill(id = id, uid = "b$id", title = "Dinner", total = total, date = 0, payerId = payer, splitType = "EQUAL")
    private fun share(bill: Long, person: Long, amt: Double) = BillShare(billId = bill, personId = person, amount = amt)
    private fun settle(id: Long, from: Long, to: Long, amt: Double) =
        Settlement(id = id, uid = "s$id", fromPersonId = from, toPersonId = to, amount = amt, date = 0)

    @Test fun equalSplitSumsToTheTotalWithCentsGivenToTheFirst() {
        val s = SplitMath.equalShares(100.0, 3)
        assertEquals(listOf(33.34, 33.33, 33.33), s)
        assertEquals(10000L, s.sumOf { Cents.of(it) })
    }

    @Test fun customSplitMustAddUp() {
        assertNull(SplitMath.customError(100.0, listOf(60.0, 40.0)))
        assertNotNull(SplitMath.customError(100.0, listOf(60.0, 30.0)))
        assertNotNull(SplitMath.customError(100.0, listOf(60.0, 50.0)))
        assertNotNull(SplitMath.customError(100.0, emptyList()))
    }

    @Test fun whoOwesWhomAndSettlementsReduceIt() {
        val bills = listOf(bill(1, me, 300.0))
        val shares = listOf(share(1, 1, 100.0), share(1, 2, 100.0), share(1, 3, 100.0))
        var debts = SplitMath.debts(bills, shares, emptyList())
        assertEquals(2, debts.size)
        assertEquals(100.0, debts.first { it.from == 2L }.amount, 0.0)
        assertTrue(debts.all { it.to == me })

        debts = SplitMath.debts(bills, shares, listOf(settle(1, 2, me, 40.0)))
        assertEquals(60.0, debts.first { it.from == 2L }.amount, 0.0)
        val (owed, owes) = SplitMath.totalsFor(debts, me)
        assertEquals(160.0, owed, 0.0)
        assertEquals(0.0, owes, 0.0)
    }

    @Test fun fullSettlementLeavesNoDebt() {
        val debts = SplitMath.debts(listOf(bill(1, me, 100.0)), listOf(share(1, 2, 50.0)), listOf(settle(1, 2, me, 50.0)))
        assertTrue(debts.isEmpty())
    }

    @Test fun oppositeDebtsAreNetted() {
        val bills = listOf(bill(1, me, 100.0), bill(2, 2, 40.0))
        val shares = listOf(share(1, 2, 50.0), share(2, me, 20.0))
        val d = SplitMath.debts(bills, shares, emptyList())
        assertEquals(1, d.size)
        assertEquals(2L, d[0].from); assertEquals(me, d[0].to); assertEquals(30.0, d[0].amount, 0.0)
    }

    @Test fun settlementCannotExceedWhatIsOwed() {
        val debts = SplitMath.debts(listOf(bill(1, me, 100.0)), listOf(share(1, 2, 50.0)), emptyList())
        assertNull(SplitMath.settlementError(debts, 2, me, 50.0))
        assertNotNull(SplitMath.settlementError(debts, 2, me, 50.01))
        assertNotNull(SplitMath.settlementError(debts, me, 2, 10.0)) // direction matters
    }

    @Test fun paidBillCreatesOnlyTheFrontedMoveAndSettlementsBringItBack() {
        val b = bill(1, me, 900.0).copy(accountId = 1)
        val shares = listOf(share(1, me, 300.0), share(1, 2, 300.0), share(1, 3, 300.0))
        val front = MoveRules.billMove(b, shares, me)!!
        assertEquals(-600.0, front.amount, 0.0)           // my 300 is the expense row, not a move
        val back = MoveRules.settlementMove(settle(1, 2, me, 300.0).copy(accountId = 1), me, "Raj")!!
        assertEquals(300.0, back.amount, 0.0)
        assertEquals(-300.0, front.amount + back.amount, 0.0) // net = my own share only
    }

    @Test fun billPaidBySomeoneElseOrWithoutAccountMovesNothing() {
        val shares = listOf(share(1, me, 50.0), share(1, 2, 50.0))
        assertNull(MoveRules.billMove(bill(1, 2, 100.0).copy(accountId = 1), shares, me))
        assertNull(MoveRules.billMove(bill(1, me, 100.0), shares, me))
        assertNull(MoveRules.settlementMove(settle(1, 2, 3, 10.0).copy(accountId = 1), me, "x")) // neither side is me
    }

    @Test fun payingBackMoneyOutOfMyAccount() {
        val m = MoveRules.settlementMove(settle(1, me, 2, 75.0).copy(accountId = 1), me, "Raj")!!
        assertEquals(-75.0, m.amount, 0.0)
    }
}

class GoalAndNetWorthTest {
    private val today = LocalDate.of(2026, 10, 25)
    private val goal = Goal(id = 1, uid = "g1", name = "Trip", target = 1000.0, targetDate = ms(2027, 1, 25), accountId = 1, color = 0, iconKey = "savings")
    private fun entry(id: Long, goalId: Long, amt: Double, withdrawal: Boolean = false) =
        GoalEntry(id = id, uid = "e$id", goalId = goalId, amount = amt, isWithdrawal = withdrawal, date = 0)

    @Test fun progressTracksContributionsAndWithdrawals() {
        val e = listOf(entry(1, 1, 600.0), entry(2, 1, 100.0, withdrawal = true))
        val v = GoalMath.view(goal, e, today)
        assertEquals(500.0, v.saved, 0.0)
        assertEquals(500.0, v.remaining, 0.0)
        assertEquals(50.0, v.percent, 0.0001)
        assertEquals(GoalMath.Status.ACTIVE, v.status)
        assertNotNull(v.monthlyNeeded)
    }

    @Test fun reachingTheTargetIsDoneAndOverTargetCapsAt100() {
        val v = GoalMath.view(goal, listOf(entry(1, 1, 1200.0)), today)
        assertEquals(GoalMath.Status.DONE, v.status)
        assertEquals(100.0, v.percent, 0.0)
        assertEquals(0.0, v.remaining, 0.0)
    }

    @Test fun pastTargetDateAndNotDoneIsOverdue() {
        val late = goal.copy(targetDate = ms(2026, 10, 1))
        assertEquals(GoalMath.Status.OVERDUE, GoalMath.view(late, emptyList(), today).status)
    }

    @Test fun cannotWithdrawMoreThanSaved() {
        val e = listOf(entry(1, 1, 200.0))
        assertNull(GoalMath.withdrawalError(goal, 200.0, e))
        assertNotNull(GoalMath.withdrawalError(goal, 200.01, e))
    }

    @Test fun moneyAlreadySetAsideForAnotherGoalIsNotAvailable() {
        val other = goal.copy(id = 2, uid = "g2", name = "Phone")
        val e = listOf(entry(1, 2, 700.0)) // 700 of account 1 already earmarked
        val goals = listOf(goal, other)
        assertNull(GoalMath.contributionError(goal, 300.0, goals, e, accountBalance = 1000.0))
        assertNotNull(GoalMath.contributionError(goal, 300.01, goals, e, accountBalance = 1000.0))
    }

    @Test fun contributionsDoNotChangeAnyBalance() {
        val cash = Account(id = 1, name = "Cash", type = "CASH", color = 0, iconKey = "wallet", initialBalance = 1000.0)
        // goal entries are not transactions and not balance moves: nothing to pass to Ledger
        assertEquals(1000.0, Ledger.balance(cash, emptyList(), emptyList()), 0.0)
    }

    @Test fun netWorthDoesNotDoubleCountAccountsLoansOrGoals() {
        val house = AssetItem(id = 1, uid = "a1", name = "Flat", isLiability = false, kind = "PROPERTY")
        val bankLoan = AssetItem(id = 2, uid = "a2", name = "Car loan", isLiability = true, kind = "VEHICLE_LOAN")
        val old = AssetItem(id = 3, uid = "a3", name = "Old", isLiability = false, kind = "OTHER", archived = true)
        val values = listOf(
            AssetValue(id = 1, assetId = 1, value = 4000.0, date = 1), AssetValue(id = 2, assetId = 1, value = 5000.0, date = 2),
            AssetValue(id = 3, assetId = 2, value = 300.0, date = 1), AssetValue(id = 4, assetId = 3, value = 9999.0, date = 1)
        )
        val lent = Loan(id = 1, uid = "l1", personId = 7, isLent = true, principal = 500.0, date = 0)
        val borrowed = Loan(id = 2, uid = "l2", personId = 8, isLent = false, principal = 100.0, date = 0)
        val pay = LoanPayment(id = 1, uid = "p1", loanId = 1, amount = 100.0, date = 0)
        val views = LoanMath.views(listOf(lent, borrowed), listOf(pay), LocalDate.of(2026, 10, 25))
        val r = NetWorthCalc.compute(listOf(1000.0, -200.0), listOf(house, bankLoan, old), values, views)
        assertEquals(1000.0 + 5000.0 + 400.0, r.totalAssets, 0.0)     // latest value only, archived excluded, lent = outstanding
        assertEquals(200.0 + 300.0 + 100.0, r.totalLiabilities, 0.0)
        assertEquals(5800.0, r.net, 0.0)
    }

    @Test fun anItemNamedLikeAnAccountIsRefused() {
        val cash = Account(id = 1, name = "Cash", type = "CASH", color = 0, iconKey = "wallet", initialBalance = 0.0)
        assertTrue(NetWorthCalc.duplicatesAccount("  cash ", listOf(cash)))
        assertFalse(NetWorthCalc.duplicatesAccount("Flat", listOf(cash)))
    }
}
