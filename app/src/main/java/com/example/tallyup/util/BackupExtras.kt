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
import com.example.tallyup.data.Settlement
import com.example.tallyup.data.TxnLabel
import com.example.tallyup.data.TxnPerson
import org.json.JSONArray
import org.json.JSONObject

/*
 * Backup format v2 = format v1 plus an optional "extras" object holding Money & Tools data.
 *  - A v1 file (no extras) still imports exactly as before.
 *  - A v2 file read by this app restores extras; the base sections are unchanged, so nothing about
 *    accounts, categories, transactions or recurring entries is different.
 *  - Records link to each other by stable "uid" strings (never by database ids), so importing the same
 *    file twice adds nothing the second time.
 *  - Account balance moves (loans, repayments, settlements, fronted bill money) are NOT stored: they are
 *    rebuilt from the loans / bills / settlements on import, so a backup can never carry a balance twice.
 *  - Accounts and categories are referenced by the same ids as the base sections ("accountId"/"categoryId").
 *  - Transactions are referenced by their "uid" (the transaction externalId already used by the base format).
 */

private fun JSONObject.s(k: String): String? = if (!has(k) || isNull(k)) null else opt(k)?.toString()
private fun JSONObject.d(k: String): Double? =
    if (!has(k) || isNull(k)) null else (opt(k) as? Number)?.toDouble() ?: opt(k)?.toString()?.toDoubleOrNull()
private fun JSONObject.l(k: String): Long? =
    if (!has(k) || isNull(k)) null else (opt(k) as? Number)?.toLong() ?: opt(k)?.toString()?.toLongOrNull()
private fun JSONObject.b(k: String): Boolean = has(k) && !isNull(k) && opt(k).let { it == true || it.toString() == "true" }
private fun JSONObject.a(k: String): List<JSONObject> {
    val arr = optJSONArray(k) ?: return emptyList()
    return (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }
}

/** Everything the extras section needs from the database, as plain lists. */
data class ExtrasSource(
    val people: List<Person>, val budgets: List<Budget>, val loans: List<Loan>, val payments: List<LoanPayment>,
    val goals: List<Goal>, val goalEntries: List<GoalEntry>, val bills: List<Bill>, val shares: List<BillShare>,
    val settlements: List<Settlement>, val labels: List<Label>, val txnLabels: List<TxnLabel>, val txnPeople: List<TxnPerson>,
    val assets: List<AssetItem>, val assetValues: List<AssetValue>,
    /** database transaction id -> its externalId (every exported transaction has one) */
    val txnUid: Map<Long, String>
)

data class XPerson(val uid: String, val name: String, val note: String, val isSelf: Boolean, val iconKey: String = "mdi:account")
data class XBudget(val categoryRef: String, val monthKey: Int, val amount: Double)
data class XLoan(
    val uid: String, val personUid: String, val isLent: Boolean, val principal: Double, val date: Long,
    val dueDate: Long?, val note: String, val accountRef: String?
)
data class XPayment(val uid: String, val loanUid: String, val amount: Double, val date: Long, val note: String, val accountRef: String?)
data class XGoal(
    val uid: String, val name: String, val target: Double, val targetDate: Long?, val accountRef: String?,
    val color: Long, val iconKey: String, val note: String
)
data class XGoalEntry(val uid: String, val goalUid: String, val amount: Double, val isWithdrawal: Boolean, val date: Long, val note: String)
data class XBill(
    val uid: String, val title: String, val total: Double, val date: Long, val payerUid: String, val splitType: String,
    val note: String, val accountRef: String?, val categoryRef: String?, val txnUid: String?
)
data class XShare(val billUid: String, val personUid: String, val amount: Double)
data class XSettlement(
    val uid: String, val fromUid: String, val toUid: String, val amount: Double, val date: Long,
    val note: String, val accountRef: String?
)
data class XLabel(val uid: String, val name: String, val color: Long, val iconKey: String = "mdi:tag")
data class XTxnLabel(val txnUid: String, val labelUid: String)
data class XTxnPerson(val txnUid: String, val personUid: String)
data class XAsset(val uid: String, val name: String, val isLiability: Boolean, val kind: String, val note: String, val archived: Boolean, val iconKey: String = "mdi:bank")
data class XAssetValue(val assetUid: String, val value: Double, val date: Long, val note: String)

data class Extras(
    val people: List<XPerson> = emptyList(), val budgets: List<XBudget> = emptyList(),
    val loans: List<XLoan> = emptyList(), val payments: List<XPayment> = emptyList(),
    val goals: List<XGoal> = emptyList(), val goalEntries: List<XGoalEntry> = emptyList(),
    val bills: List<XBill> = emptyList(), val shares: List<XShare> = emptyList(),
    val settlements: List<XSettlement> = emptyList(), val labels: List<XLabel> = emptyList(),
    val txnLabels: List<XTxnLabel> = emptyList(), val txnPeople: List<XTxnPerson> = emptyList(),
    val assets: List<XAsset> = emptyList(), val assetValues: List<XAssetValue> = emptyList()
) {
    /** "3 loans", "2 goals" ... for the import preview; empty when nothing is in the file. */
    fun summary(): List<String> = buildList {
        fun add(n: Int, one: String, many: String) { if (n > 0) add("$n ${if (n == 1) one else many}") }
        add(budgets.size, "budget", "budgets")
        add(loans.size, "loan", "loans")
        add(goals.size, "goal", "goals")
        add(bills.size, "split bill", "split bills")
        add(settlements.size, "settlement", "settlements")
        add(people.count { !it.isSelf }, "person", "people")
        add(labels.size, "label", "labels")
        add(assets.size, "asset or liability", "assets and liabilities")
    }
}

object BackupExtras {
    fun encode(x: ExtrasSource): JSONObject {
        val uidOfPerson = x.people.associate { it.id to it.uid }
        val uidOfLoan = x.loans.associate { it.id to it.uid }
        val uidOfGoal = x.goals.associate { it.id to it.uid }
        val uidOfBill = x.bills.associate { it.id to it.uid }
        val uidOfLabel = x.labels.associate { it.id to it.uid }
        val uidOfAsset = x.assets.associate { it.id to it.uid }
        val o = JSONObject()
        o.put("people", JSONArray().also { arr ->
            x.people.forEach { arr.put(JSONObject().put("uid", it.uid).put("name", it.name).put("note", it.note).put("isSelf", it.isSelf).put("iconKey", it.iconKey)) }
        })
        o.put("budgets", JSONArray().also { arr ->
            x.budgets.forEach { arr.put(JSONObject().put("categoryId", it.categoryId).put("monthKey", it.monthKey).put("amount", it.amount)) }
        })
        o.put("loans", JSONArray().also { arr ->
            x.loans.forEach { l ->
                val j = JSONObject().put("uid", l.uid).put("personUid", uidOfPerson[l.personId] ?: "").put("isLent", l.isLent)
                    .put("principal", l.principal).put("date", l.date).put("note", l.note)
                l.dueDate?.let { j.put("dueDate", it) }
                l.accountId?.let { j.put("accountId", it) }
                arr.put(j)
            }
        })
        o.put("loanPayments", JSONArray().also { arr ->
            x.payments.forEach { p ->
                val j = JSONObject().put("uid", p.uid).put("loanUid", uidOfLoan[p.loanId] ?: "").put("amount", p.amount)
                    .put("date", p.date).put("note", p.note)
                p.accountId?.let { j.put("accountId", it) }
                arr.put(j)
            }
        })
        o.put("goals", JSONArray().also { arr ->
            x.goals.forEach { g ->
                val j = JSONObject().put("uid", g.uid).put("name", g.name).put("target", g.target).put("color", g.color)
                    .put("iconKey", g.iconKey).put("note", g.note)
                g.targetDate?.let { j.put("targetDate", it) }
                g.accountId?.let { j.put("accountId", it) }
                arr.put(j)
            }
        })
        o.put("goalEntries", JSONArray().also { arr ->
            x.goalEntries.forEach {
                arr.put(JSONObject().put("uid", it.uid).put("goalUid", uidOfGoal[it.goalId] ?: "").put("amount", it.amount)
                    .put("isWithdrawal", it.isWithdrawal).put("date", it.date).put("note", it.note))
            }
        })
        o.put("bills", JSONArray().also { arr ->
            x.bills.forEach { b ->
                val j = JSONObject().put("uid", b.uid).put("title", b.title).put("total", b.total).put("date", b.date)
                    .put("payerUid", uidOfPerson[b.payerId] ?: "").put("splitType", b.splitType).put("note", b.note)
                b.accountId?.let { j.put("accountId", it) }
                b.categoryId?.let { j.put("categoryId", it) }
                b.txnId?.let { id -> x.txnUid[id]?.let { j.put("txnUid", it) } }
                arr.put(j)
            }
        })
        o.put("billShares", JSONArray().also { arr ->
            x.shares.forEach {
                arr.put(JSONObject().put("billUid", uidOfBill[it.billId] ?: "").put("personUid", uidOfPerson[it.personId] ?: "").put("amount", it.amount))
            }
        })
        o.put("settlements", JSONArray().also { arr ->
            x.settlements.forEach { s ->
                val j = JSONObject().put("uid", s.uid).put("fromUid", uidOfPerson[s.fromPersonId] ?: "").put("toUid", uidOfPerson[s.toPersonId] ?: "")
                    .put("amount", s.amount).put("date", s.date).put("note", s.note)
                s.accountId?.let { j.put("accountId", it) }
                arr.put(j)
            }
        })
        o.put("labels", JSONArray().also { arr ->
            x.labels.forEach { arr.put(JSONObject().put("uid", it.uid).put("name", it.name).put("color", it.color).put("iconKey", it.iconKey)) }
        })
        o.put("txnLabels", JSONArray().also { arr ->
            x.txnLabels.forEach { l ->
                val t = x.txnUid[l.txnId]; val lu = uidOfLabel[l.labelId]
                if (t != null && lu != null) arr.put(JSONObject().put("txnUid", t).put("labelUid", lu))
            }
        })
        o.put("txnPeople", JSONArray().also { arr ->
            x.txnPeople.forEach { l ->
                val t = x.txnUid[l.txnId]; val pu = uidOfPerson[l.personId]
                if (t != null && pu != null) arr.put(JSONObject().put("txnUid", t).put("personUid", pu))
            }
        })
        o.put("assets", JSONArray().also { arr ->
            x.assets.forEach {
                arr.put(JSONObject().put("uid", it.uid).put("name", it.name).put("isLiability", it.isLiability)
                    .put("kind", it.kind).put("note", it.note).put("archived", it.archived).put("iconKey", it.iconKey))
            }
        })
        o.put("assetValues", JSONArray().also { arr ->
            x.assetValues.forEach { v ->
                uidOfAsset[v.assetId]?.let { arr.put(JSONObject().put("assetUid", it).put("value", v.value).put("date", v.date).put("note", v.note)) }
            }
        })
        return o
    }

    /** Records with missing or unusable required fields are skipped (never guessed); the rest are kept. */
    fun decode(o: JSONObject?): Extras {
        if (o == null) return Extras()
        fun ok(v: Double?) = v != null && !v.isNaN() && !v.isInfinite()
        return Extras(
            people = o.a("people").mapNotNull { p ->
                val uid = p.s("uid") ?: return@mapNotNull null
                XPerson(
                    uid, p.s("name").orEmpty().trim().take(40).ifEmpty { "Person" }, p.s("note").orEmpty(), p.b("isSelf"),
                    p.s("iconKey")?.trim()?.take(80)?.ifEmpty { null } ?: "mdi:account"
                )
            },
            budgets = o.a("budgets").mapNotNull { b ->
                val cat = b.l("categoryId")?.toString() ?: return@mapNotNull null
                val key = b.l("monthKey")?.toInt() ?: return@mapNotNull null
                val amt = b.d("amount")
                if (!ok(amt) || amt!! < 0.0 || key % 100 !in 1..12) null else XBudget(cat, key, Money.round(amt))
            },
            loans = o.a("loans").mapNotNull { l ->
                val uid = l.s("uid") ?: return@mapNotNull null
                val person = l.s("personUid")?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
                val amt = l.d("principal"); val date = l.l("date")
                if (!ok(amt) || amt!! <= 0.0 || date == null) null
                else XLoan(uid, person, l.b("isLent"), Money.round(amt), date, l.l("dueDate"), l.s("note").orEmpty(), l.l("accountId")?.toString())
            },
            payments = o.a("loanPayments").mapNotNull { p ->
                val uid = p.s("uid") ?: return@mapNotNull null
                val loan = p.s("loanUid")?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
                val amt = p.d("amount"); val date = p.l("date")
                if (!ok(amt) || amt!! <= 0.0 || date == null) null
                else XPayment(uid, loan, Money.round(amt), date, p.s("note").orEmpty(), p.l("accountId")?.toString())
            },
            goals = o.a("goals").mapNotNull { g ->
                val uid = g.s("uid") ?: return@mapNotNull null
                val t = g.d("target")
                if (!ok(t) || t!! <= 0.0) null
                else XGoal(
                    uid, g.s("name").orEmpty().trim().take(60).ifEmpty { "Goal" }, Money.round(t), g.l("targetDate"),
                    g.l("accountId")?.toString(), g.l("color")?.takeIf { it in 0L..0xFFFFFFFFL } ?: 0xFF0F766EL,
                    g.s("iconKey") ?: "savings", g.s("note").orEmpty()
                )
            },
            goalEntries = o.a("goalEntries").mapNotNull { e ->
                val uid = e.s("uid") ?: return@mapNotNull null
                val goal = e.s("goalUid")?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
                val amt = e.d("amount"); val date = e.l("date")
                if (!ok(amt) || amt!! <= 0.0 || date == null) null
                else XGoalEntry(uid, goal, Money.round(amt), e.b("isWithdrawal"), date, e.s("note").orEmpty())
            },
            bills = o.a("bills").mapNotNull { b ->
                val uid = b.s("uid") ?: return@mapNotNull null
                val payer = b.s("payerUid")?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
                val total = b.d("total"); val date = b.l("date")
                if (!ok(total) || total!! <= 0.0 || date == null) null
                else XBill(
                    uid, b.s("title").orEmpty().trim().take(80).ifEmpty { "Bill" }, Money.round(total), date, payer,
                    if (b.s("splitType") == "CUSTOM") "CUSTOM" else "EQUAL", b.s("note").orEmpty(),
                    b.l("accountId")?.toString(), b.l("categoryId")?.toString(), b.s("txnUid")
                )
            },
            shares = o.a("billShares").mapNotNull { s ->
                val bill = s.s("billUid")?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
                val person = s.s("personUid")?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
                val amt = s.d("amount")
                if (!ok(amt) || amt!! < 0.0) null else XShare(bill, person, Money.round(amt))
            },
            settlements = o.a("settlements").mapNotNull { s ->
                val uid = s.s("uid") ?: return@mapNotNull null
                val from = s.s("fromUid")?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
                val to = s.s("toUid")?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
                val amt = s.d("amount"); val date = s.l("date")
                if (!ok(amt) || amt!! <= 0.0 || date == null || from == to) null
                else XSettlement(uid, from, to, Money.round(amt), date, s.s("note").orEmpty(), s.l("accountId")?.toString())
            },
            labels = o.a("labels").mapNotNull { l ->
                val uid = l.s("uid") ?: return@mapNotNull null
                XLabel(
                    uid, l.s("name").orEmpty().trim().take(30).ifEmpty { "Label" },
                    l.l("color")?.takeIf { it in 0L..0xFFFFFFFFL } ?: 0xFF2563EBL,
                    l.s("iconKey")?.trim()?.take(80)?.ifEmpty { null } ?: "mdi:tag"
                )
            },
            txnLabels = o.a("txnLabels").mapNotNull { l ->
                val t = l.s("txnUid") ?: return@mapNotNull null
                val lb = l.s("labelUid") ?: return@mapNotNull null
                XTxnLabel(t, lb)
            },
            txnPeople = o.a("txnPeople").mapNotNull { l ->
                val t = l.s("txnUid") ?: return@mapNotNull null
                val p = l.s("personUid") ?: return@mapNotNull null
                XTxnPerson(t, p)
            },
            assets = o.a("assets").mapNotNull { x ->
                val uid = x.s("uid") ?: return@mapNotNull null
                XAsset(
                    uid, x.s("name").orEmpty().trim().take(60).ifEmpty { "Item" }, x.b("isLiability"),
                    x.s("kind") ?: "OTHER", x.s("note").orEmpty(), x.b("archived"),
                    x.s("iconKey")?.trim()?.take(80)?.ifEmpty { null } ?: "mdi:bank"
                )
            },
            assetValues = o.a("assetValues").mapNotNull { v ->
                val asset = v.s("assetUid") ?: return@mapNotNull null
                val value = v.d("value"); val date = v.l("date")
                if (!ok(value) || value!! < 0.0 || date == null) null else XAssetValue(asset, Money.round(value), date, v.s("note").orEmpty())
            }
        )
    }
}
