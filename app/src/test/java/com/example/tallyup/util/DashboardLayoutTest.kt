package com.example.tallyup.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DashboardLayoutTest {
    @Test fun emptyStringGivesDefaultOrderAllVisible() {
        val l = DashboardLayout.parse("")
        assertEquals(DashCard.entries.toList(), l.map { it.card })
        assertTrue(l.all { it.visible })
        assertEquals(l, DashboardLayout.parse(null))
    }

    @Test fun roundTripKeepsOrderAndVisibility() {
        val l = DashboardLayout.toggle(DashboardLayout.move(DashboardLayout.default(), 3, -2), 0)
        val back = DashboardLayout.parse(DashboardLayout.serialize(l))
        assertEquals(l, back)
    }

    @Test fun unknownDuplicateAndMissingKeysAreHandled() {
        val l = DashboardLayout.parse("trend,bogus,trend,-summary")
        assertEquals(DashCard.TREND, l[0].card)
        assertEquals(DashCard.SUMMARY, l[1].card)
        assertFalse(l[1].visible)
        assertEquals(DashCard.entries.size, l.size)
        assertEquals(DashCard.entries.size, l.map { it.card }.toSet().size)
    }

    @Test fun moveStaysInBounds() {
        val l = DashboardLayout.default()
        assertEquals(l, DashboardLayout.move(l, 0, -1))
        assertEquals(l, DashboardLayout.move(l, l.lastIndex, 1))
        assertEquals(DashCard.TREND, DashboardLayout.move(l, 1, -1)[0].card)
    }

    @Test fun hiddenCardsAreSkippedAndHalfCardsPair() {
        val l = DashboardLayout.parse("weekly,last30,summary,weekly,-categories,budgets,trend")
        val rows = DashboardLayout.rows(l.filter { it.card in setOf(DashCard.WEEKLY, DashCard.LAST30, DashCard.SUMMARY, DashCard.CATEGORIES, DashCard.BUDGETS, DashCard.TREND) })
        assertEquals(listOf(DashCard.WEEKLY, DashCard.LAST30), rows[0])
        assertEquals(listOf(DashCard.SUMMARY), rows[1])
        assertTrue(rows.none { DashCard.CATEGORIES in it })
    }

    @Test fun loneHalfCardGetsItsOwnRow() {
        val rows = DashboardLayout.rows(listOf(DashEntry(DashCard.WEEKLY, true), DashEntry(DashCard.TREND, true), DashEntry(DashCard.LAST30, true)))
        assertEquals(3, rows.size)
        assertTrue(rows.all { it.size == 1 })
    }

    @Test fun sizesRoundTripAndHalfOnlyForHalfCards() {
        var l = DashboardLayout.default()
        l = DashboardLayout.resize(l, DashCard.WEEKLY, true, 2)
        l = DashboardLayout.resize(l, DashCard.TREND, false, 0) // trend cannot be half
        val back = DashboardLayout.parse(DashboardLayout.serialize(l))
        assertEquals(l, back)
        assertTrue(back.first { it.card == DashCard.TREND }.full)
        assertEquals(2, back.first { it.card == DashCard.WEEKLY }.zoom)
    }

    @Test fun moveToPutsCardAtTargetPlace() {
        val l = DashboardLayout.moveTo(DashboardLayout.default(), DashCard.LABELS, DashCard.SUMMARY)
        assertEquals(DashCard.LABELS, l[0].card)
        assertEquals(DashCard.entries.size, l.size)
    }
}
