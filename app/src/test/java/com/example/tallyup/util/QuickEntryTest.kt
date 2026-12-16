package com.example.tallyup.util

import com.example.tallyup.data.Category
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class QuickEntryTest {
    private val cats = listOf(
        Category(id = 1, name = "Food", iconKey = "food", color = 0, isIncome = false),
        Category(id = 2, name = "Food delivery", iconKey = "food", color = 0, isIncome = false),
        Category(id = 3, name = "Salary", iconKey = "work", color = 0, isIncome = true)
    )

    @Test fun amountFirstThenTitle() {
        val p = QuickEntry.parse("250 lunch with team", cats)
        assertEquals(250.0, p.amount!!, 0.0)
        assertEquals("lunch with team", p.title)
        assertNull(p.income)
        assertNull(p.categoryId)
    }

    @Test fun amountLastAndCurrencyAndCommas() {
        assertEquals(1250.5, QuickEntry.parse("taxi ₹1,250.50", cats).amount!!, 0.0)
        assertEquals("taxi", QuickEntry.parse("taxi ₹1,250.50", cats).title)
    }

    @Test fun plusMeansIncomeMinusMeansExpense() {
        assertEquals(true, QuickEntry.parse("+50000 salary", cats).income)
        assertEquals(false, QuickEntry.parse("-40 tea", cats).income)
    }

    @Test fun categoryNameInTheTextIsPickedLongestFirst() {
        assertEquals(2L, QuickEntry.parse("300 food delivery", cats).categoryId)
        assertEquals(1L, QuickEntry.parse("90 food", cats).categoryId)
    }

    @Test fun incomeCategoryImpliesIncome() {
        val p = QuickEntry.parse("20000 salary", cats)
        assertEquals(3L, p.categoryId)
        assertEquals(true, p.income)
    }

    @Test fun noAmountIsRejected() {
        assertNull(QuickEntry.parse("just a note", cats).amount)
        assertNull(QuickEntry.parse("0 nothing", cats).amount)
        assertNull(QuickEntry.parse("", cats).amount)
    }

    @Test fun absurdAmountsAreRejected() {
        assertNull(QuickEntry.parse("99999999999999999999 yacht", cats).amount)
    }
}
