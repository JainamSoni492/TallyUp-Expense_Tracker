package com.example.tallyup.util

import com.example.tallyup.data.Account
import com.example.tallyup.data.Category
import com.example.tallyup.data.Recurring
import com.example.tallyup.data.Txn
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class BackupTest {
    // A miniature file with the same structure as a real Paisa backupVersion 3 export.
    private val paisa = """
    {"backupVersion":3,
     "accounts":[
       {"id":1,"uuid":"A1","name":"Jainam soni ","bankName":"Cash","amount":0.0,"color":4283215696,"icon":983316,"isExcluded":false,"currencyCode":null},
       {"id":2,"uuid":"A2","name":"Jainam soni ","bankName":"Bank","amount":0.0,"color":4280191205,"icon":983152,"isExcluded":false,"currencyCode":null},
       {"id":3,"uuid":"A3","name":"Jainam Soni","bankName":"Savings","amount":0.0,"color":4286336511,"icon":987119,"isExcluded":false,"currencyCode":null}],
     "categories":[
       {"id":1,"uuid":"C1","name":"Food","type":0,"color":4283283116,"parent":null},
       {"id":2,"uuid":"C2","name":"Salary","type":1,"color":4283283116,"parent":null},
       {"id":3,"uuid":"C3","name":"Components ","type":0,"color":4283283116,"parent":null},
       {"id":4,"uuid":"C4","name":"Components ","type":0,"color":4283283116,"parent":null}],
     "transactions":[
       {"id":1,"uuid":"T1","name":"Lunch ","amount":120.5,"createdAt":"2026-06-03T14:15:08.000","type":0,"description":"with team","account":"A1","category":"C1","fromAccount":null,"toAccount":null,"tags":[],"loan":null,"recurring":null,"budget":null,"exchangeRate":null,"place":null,"people":null},
       {"id":2,"uuid":"T2","name":"Pay","amount":5000.0,"createdAt":"2026-06-04T09:00:00.000","type":1,"description":"","account":"A2","category":"C2","fromAccount":null,"toAccount":null,"tags":[],"loan":null,"recurring":null,"budget":null,"exchangeRate":null,"place":null,"people":null},
       {"id":3,"uuid":"T3","name":"","amount":250.0,"createdAt":"2026-06-05T10:00:00.000","type":2,"description":"","account":null,"category":null,"fromAccount":"A2","toAccount":"A3","tags":[],"loan":null,"recurring":null,"budget":null,"exchangeRate":null,"place":null,"people":null},
       {"id":4,"uuid":"T4","name":"Bad","amount":10.0,"createdAt":"2026-06-05T10:00:00.000","type":2,"description":"","account":null,"category":null,"fromAccount":"A2","toAccount":"A2","tags":[],"loan":null,"recurring":null,"budget":null,"exchangeRate":null,"place":null,"people":null},
       {"id":5,"uuid":"T5","name":"NoDate","amount":10.0,"createdAt":"garbage","type":0,"description":"","account":"A1","category":"C1","fromAccount":null,"toAccount":null,"tags":[],"loan":null,"recurring":null,"budget":null,"exchangeRate":null,"place":null,"people":null}],
     "loans":[{"id":1}],"achievements":[{"id":1}]}
    """.trimIndent()

    private val cash = Account(id = 1, name = "Cash", type = "CASH", color = 1, iconKey = "wallet", initialBalance = 0.0)

    @Test fun paisaMappingRules() {
        val b = BackupDetect.read(paisa)
        assertEquals(BundleSource.PAISA, b.source)
        // account label becomes the name, the holder text moves to "holder"; no two names collide
        assertEquals(listOf("Cash", "Bank", "Savings"), b.accounts.map { it.name })
        assertEquals("Jainam soni", b.accounts[0].holder)
        assertEquals("CASH", b.accounts[0].type)
        assertEquals(4283215696L, b.accounts[0].color)
        assertEquals(ImportKind.EXPENSE, b.txns[0].kind)
        assertEquals("Lunch", b.txns[0].title)
        assertEquals("with team", b.txns[0].note)
        assertEquals(ImportKind.INCOME, b.txns[1].kind)
        assertEquals(ImportKind.TRANSFER, b.txns[2].kind)
        assertEquals("Transfer", b.txns[2].title)
        assertEquals("A2", b.txns[2].accountRef)
        assertEquals("A3", b.txns[2].toAccountRef)
        assertTrue(b.warnings.any { it.contains("loans") })
    }

    @Test fun paisaPlanFlagsInvalidRowsAndMatchesExistingAccount() {
        val plan = BundlePlanner.plan(BackupDetect.read(paisa), listOf(cash), emptyList(), emptyList(), emptyList())
        assertEquals(3, plan.valid)
        assertEquals(2, plan.invalid)          // same-account transfer, bad date
        assertEquals(cash, plan.accounts[0].existing)   // Paisa "Cash" joins the existing Cash
        assertEquals(2, plan.newAccounts)
        assertEquals(3, plan.categories.size)  // the two "Components" merge
        assertTrue(plan.warnings.any { it.contains("merged") })
    }

    @Test fun reimportOfSameBackupIsAllDuplicates() {
        val b = BackupDetect.read(paisa)
        val first = BundlePlanner.plan(b, listOf(cash), emptyList(), emptyList(), emptyList())
        // simulate what was saved: the valid rows, with their ids, in the existing account
        val accounts = listOf(cash, Account(2, "Bank", "BANK", 1, "bank", 0.0), Account(3, "Savings", "BANK", 1, "bank", 0.0))
        val saved = first.rows.filter { it.status == RowStatus.VALID }.mapIndexed { i, r ->
            val ids = mapOf("A1" to 1L, "A2" to 2L, "A3" to 3L)
            Txn(
                id = i + 1L, title = r.txn.title, amount = r.txn.amount, isIncome = r.txn.kind == ImportKind.INCOME,
                accountId = ids.getValue(r.txn.accountRef!!), categoryId = 1, date = r.txn.date, note = r.txn.note,
                transferAccountId = r.txn.toAccountRef?.let { ids.getValue(it) }, externalId = r.txn.externalId
            )
        }
        val second = BundlePlanner.plan(b, accounts, emptyList(), saved, emptyList())
        assertEquals(0, second.valid)
        assertEquals(3, second.rows.count { it.status == RowStatus.DUPLICATE_EXISTING })
    }

    @Test fun sameDayRowsWithDifferentTimesAreNotDuplicatesInsideAFile() {
        val one = paisa.replace("\"uuid\":\"T2\"", "\"uuid\":\"T2\"") // keep structure
        val b = BackupDetect.read(one)
        val twin = b.txns[0].copy(index = 99, externalId = "T99", date = b.txns[0].date + 60_000)
        val plan = BundlePlanner.plan(b.copy(txns = b.txns + twin), listOf(cash), emptyList(), emptyList(), emptyList())
        assertEquals(RowStatus.VALID, plan.rows.last().status)
    }

    @Test fun ownBackupRoundTripsAndIsRecognisedOnReimport() {
        val accounts = listOf(
            Account(1, "Cash", "CASH", 0xFF0F766EL, "wallet", 500.0),
            Account(2, "Bank", "BANK", 0xFF2563EBL, "bank", 1234.5, holder = "Me")
        )
        val cats = listOf(
            Category(1, "Food", "restaurant", 0xFFEA580CL, false),
            Category(2, "Salary", "work", 0xFF16A34AL, true)
        )
        val txns = listOf(
            Txn(1, "Lunch, with \"quotes\"", 120.5, false, 1, 1, 1_700_000_000_123L, "n", "Cafe", 12.5, 77.25, null, null, "u1"),
            Txn(2, "Pay", 25_000_000.0, true, 2, 2, 1_700_000_100_000L, externalId = "u2"),
            Txn(3, "", 250.0, false, 2, 0, 1_700_000_200_000L, transferAccountId = 1, externalId = "u3")
        )
        val rec = listOf(Recurring(1, "Rent", 9000.0, false, 1, 1, "MONTHLY", 1_800_000_000_000L, true))
        val json = BackupJson.encode(accounts, cats, txns, rec, 1_700_000_300_000L)

        val bundle = BackupDetect.read(json)
        assertEquals(BundleSource.TALLYUP, bundle.source)
        assertEquals(accounts.map { it.name }, bundle.accounts.map { it.name })
        assertEquals(500.0, bundle.accounts[0].initialBalance, 0.0)
        assertEquals("Me", bundle.accounts[1].holder)
        assertEquals(25_000_000.0, bundle.txns[1].amount, 0.0)
        assertEquals(1_700_000_000_123L, bundle.txns[0].date)          // millisecond exact
        assertEquals("Lunch, with \"quotes\"", bundle.txns[0].title)
        assertEquals(12.5, bundle.txns[0].latitude!!, 0.0)
        assertEquals(ImportKind.TRANSFER, bundle.txns[2].kind)
        assertEquals("2", bundle.txns[2].accountRef)
        assertEquals("1", bundle.txns[2].toAccountRef)
        assertEquals(1, bundle.recurring.size)

        // into an empty app everything is new and valid ...
        val fresh = BundlePlanner.plan(bundle, emptyList(), emptyList(), emptyList(), emptyList())
        assertEquals(3, fresh.valid)
        assertEquals(0, fresh.invalid)
        assertEquals(2, fresh.newAccounts)
        // ... and into the app it came from, everything is recognised as already there
        val same = BundlePlanner.plan(bundle, accounts, cats, txns, rec)
        assertEquals(0, same.valid)
        assertEquals(3, same.duplicates)
        assertEquals(RowStatus.DUPLICATE_EXISTING, same.recurring[0].status)
    }

    @Test fun exportRefusesRowsWithoutExternalId() {
        try {
            BackupJson.encode(emptyList(), emptyList(), listOf(Txn(1, "x", 1.0, false, 1, 1, 1L)), emptyList(), 0L)
            fail("expected an exception")
        } catch (e: IllegalStateException) {
            assertNotNull(e.message)
        }
    }

    @Test fun unrecognisedAndBrokenFilesGiveReadableErrors() {
        for (bad in listOf("not json", "{\"hello\":1}", "[]")) {
            try { BackupDetect.read(bad); fail("expected BackupFormatException for $bad") } catch (_: BackupFormatException) { }
        }
    }
}
