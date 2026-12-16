package com.example.tallyup.util

import com.example.tallyup.data.Account
import com.example.tallyup.data.Txn
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LedgerTest {
    private val cash = Account(id = 1, name = "Cash", type = "CASH", color = 0, iconKey = "wallet", initialBalance = 1000.0)
    private val bank = Account(id = 2, name = "Bank", type = "BANK", color = 0, iconKey = "bank", initialBalance = 5000.0)
    private val accounts = listOf(cash, bank)

    private fun expense(id: Long, acc: Long, amt: Double) =
        Txn(id = id, title = "e", amount = amt, isIncome = false, accountId = acc, categoryId = 1, date = id)

    private fun income(id: Long, acc: Long, amt: Double) =
        Txn(id = id, title = "i", amount = amt, isIncome = true, accountId = acc, categoryId = 9, date = id)

    private fun transfer(id: Long, from: Long, to: Long, amt: Double) =
        Txn(id = id, title = "t", amount = amt, isIncome = false, accountId = from, categoryId = 0, date = id, transferAccountId = to)

    @Test fun incomeAndExpenseMoveOwnAccountOnly() {
        val b = Ledger.balances(accounts, listOf(expense(1, 1, 200.0), income(2, 2, 300.0)))
        assertEquals(800.0, b[1]!!, 0.0)
        assertEquals(5300.0, b[2]!!, 0.0)
    }

    @Test fun transferMovesMoneyFromSourceToTarget() {
        val b = Ledger.balances(accounts, listOf(transfer(1, 1, 2, 400.0)))
        assertEquals(600.0, b[1]!!, 0.0)
        assertEquals(5400.0, b[2]!!, 0.0)
        assertEquals(6000.0, b.values.sum(), 0.0) // total unchanged
    }

    @Test fun transfersAreNotIncomeOrExpense() {
        val all = listOf(transfer(1, 1, 2, 400.0), expense(2, 1, 50.0), income(3, 2, 70.0))
        assertEquals(50.0, Ledger.expense(all), 0.0)
        assertEquals(70.0, Ledger.income(all), 0.0)
    }

    @Test fun transferHistoryAppearsOnBothAccountsWithCorrectSign() {
        val t = transfer(1, 1, 2, 400.0)
        assertTrue(Ledger.affects(t, 1))
        assertTrue(Ledger.affects(t, 2))
        assertEquals(-400.0, Ledger.effect(t, 1), 0.0)
        assertEquals(400.0, Ledger.effect(t, 2), 0.0)
        assertFalse(Ledger.affects(expense(2, 1, 5.0), 2))
    }

    @Test fun editingAmountUpdatesBothSides() {
        val before = listOf(transfer(1, 1, 2, 400.0))
        val after = listOf(before[0].copy(amount = 250.0))
        assertEquals(750.0, Ledger.balance(cash, after), 0.0)
        assertEquals(5250.0, Ledger.balance(bank, after), 0.0)
    }

    @Test fun deletingRestoresBalances() {
        val b = Ledger.balances(accounts, emptyList())
        assertEquals(1000.0, b[1]!!, 0.0)
        assertEquals(5000.0, b[2]!!, 0.0)
    }

    @Test fun selfTransferHasNoEffect() {
        val t = transfer(1, 1, 1, 100.0)
        assertEquals(0.0, Ledger.effect(t, 1), 0.0)
        assertEquals(1000.0, Ledger.balance(cash, listOf(t)), 0.0)
    }

    @Test fun sumsStayExactToTheCent() {
        val txns = listOf(expense(1, 1, 0.1), expense(2, 1, 0.2))
        assertEquals(999.7, Ledger.balance(cash, txns), 0.0)
    }

    @Test fun mergeIntoTargetKeepsTransfersConsistent() {
        // Deleting Cash into Bank: Cash's expense moves to Bank; the Cash->Bank transfer becomes a no-op.
        val txns = listOf(expense(1, 1, 100.0), transfer(2, 1, 2, 400.0))
        assertEquals(5000.0 - 100.0, Ledger.balanceAfterMerge(bank, 1, txns), 0.0)
    }
}
