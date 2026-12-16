package com.example.tallyup.util

import com.example.tallyup.data.Account
import com.example.tallyup.data.Category
import com.example.tallyup.data.Txn
import java.io.StringReader
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CsvImportTest {
    private val cash = Account(id = 1, name = "Cash", type = "CASH", color = 0, iconKey = "wallet", initialBalance = 0.0)
    private val bank = Account(id = 2, name = "Bank", type = "BANK", color = 0, iconKey = "bank", initialBalance = 0.0)
    private val food = Category(id = 1, name = "Food", iconKey = "restaurant", color = 0, isIncome = false)
    private val salary = Category(id = 9, name = "Salary", iconKey = "work", color = 0, isIncome = true)

    private fun run(csv: String, existing: List<Txn> = emptyList()): ImportAnalysis {
        val rows = CsvParser.parse(StringReader(csv))
        val m = CsvImport.guessMapping(rows.first().cells)
        return CsvImport.analyse(rows, m, listOf(cash, bank), listOf(food, salary), existing, "Cash")
    }

    @Test fun parserHandlesQuotesCommasNewlinesAndBom() {
        val rows = CsvParser.parse(StringReader("\uFEFFa,b\r\n\"x, y\",\"he said \"\"hi\"\"\"\r\n\"multi\nline\",2\r\n"))
        assertEquals(listOf("a", "b"), rows[0].cells)
        assertEquals(listOf("x, y", "he said \"hi\""), rows[1].cells)
        assertEquals(listOf("multi\nline", "2"), rows[2].cells)
        assertEquals(3, rows.size)
    }

    @Test fun detectsSemicolonDelimiter() {
        val rows = CsvParser.parse(StringReader("date;amount\n2025-01-02;10\n"))
        assertEquals(listOf("2025-01-02", "10"), rows[1].cells)
    }

    @Test fun amountFormats() {
        assertEquals("1234.50", CsvImport.parseAmount("1,234.50")!!.toPlainString())
        assertEquals("-50", CsvImport.parseAmount("(50)")!!.toPlainString())
        assertEquals("-75.00", CsvImport.parseAmount("-₹75.00")!!.toPlainString())
        assertNull(CsvImport.parseAmount("abc"))
        assertNull(CsvImport.parseAmount(""))
    }

    @Test fun dayFirstVersusMonthFirst() {
        val d1 = CsvImport.parseDate("03/04/2025")!!
        val d2 = CsvImport.parseDate("03/04/2025", monthFirst = true)!!
        assertEquals("2025-04-03", Fmt.iso(d1))
        assertEquals("2025-03-04", Fmt.iso(d2))
        assertNull(CsvImport.parseDate("31/02/2025"))
    }

    @Test fun validInvalidAndMissingNames() {
        val a = run(
            "date,type,title,amount,category,account\n" +
                "2025-01-02,expense,Lunch,120.50,Food,Cash\n" +
                "2025-01-03,income,Pay,5000,Bonus,Wallet\n" +
                "not-a-date,expense,X,1,Food,Cash\n" +
                "2025-01-04,expense,Y,abc,Food,Cash\n"
        )
        assertEquals(2, a.valid)
        assertEquals(2, a.invalid)
        assertEquals(listOf("Wallet"), a.missingAccounts)
        assertEquals(listOf("Bonus" to true), a.missingCategories)
    }

    @Test fun transferNeedsBothAccountsAndIsNeverIncomeOrExpense() {
        val a = run(
            "date,type,title,amount,account,transfer_to\n" +
                "2025-01-02,transfer,Move,100,Cash,Bank\n" +
                "2025-01-02,transfer,Bad,100,Cash,\n" +
                "2025-01-02,transfer,Same,100,Cash,cash\n"
        )
        assertEquals(1, a.valid)
        assertEquals(ImportKind.TRANSFER, a.rows[0].kind)
        assertEquals(2, a.invalid)
    }

    @Test fun duplicatesAgainstExistingAndWithinFile() {
        val t = Txn(id = 5, title = "Lunch", amount = 120.5, isIncome = false, accountId = 1, categoryId = 1,
            date = CsvImport.parseDate("2025-01-02")!!)
        val a = run(
            "date,type,title,amount,category,account\n" +
                "2025-01-02,expense,Lunch,120.50,Food,Cash\n" +
                "2025-01-05,expense,Tea,10,Food,Cash\n" +
                "2025-01-05,expense,Tea,10,Food,Cash\n",
            existing = listOf(t)
        )
        assertEquals(RowStatus.DUPLICATE_EXISTING, a.rows[0].status)
        assertEquals(RowStatus.VALID, a.rows[1].status)
        assertEquals(RowStatus.DUPLICATE_IN_FILE, a.rows[2].status)
    }

    @Test fun unusableMappingReturnsNoRows() {
        val rows = CsvParser.parse(StringReader("foo,bar\n1,2\n"))
        val a = CsvImport.analyse(rows, CsvImport.guessMapping(rows.first().cells), listOf(cash), listOf(food), emptyList(), "Cash")
        assertTrue(a.rows.isEmpty())
    }
}
