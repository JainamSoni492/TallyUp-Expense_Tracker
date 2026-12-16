package com.example.tallyup.util

import com.example.tallyup.data.Account
import com.example.tallyup.data.Category
import com.example.tallyup.data.Recurring
import com.example.tallyup.data.Txn
import java.time.Instant
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.util.Locale
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/*
 * JSON backup support. Pure Kotlin + org.json (built into Android) so it can be unit tested.
 *
 * Two formats are read:
 *  - TALLYUP: this app's own backup ("format":"tallyup-backup"), written by [BackupJson.encode].
 *  - PAISA:   a Paisa backup (top-level "backupVersion", "transactions", "accounts", "categories" ...).
 *             Mapping rules were derived from ONE real backup file (backupVersion 3); see PaisaJson.
 *
 * Both are turned into the same neutral [Bundle]; [BundlePlanner] then validates it, matches it to
 * existing data and flags duplicates. Nothing here touches the database.
 */

enum class BundleSource { PAISA, TALLYUP }

data class BAccount(
    val ref: String, val name: String, val holder: String, val type: String,
    val color: Long?, val iconKey: String?, val initialBalance: Double
)

data class BCategory(val ref: String, val name: String, val isIncome: Boolean, val color: Long?, val iconKey: String?)

data class BTxn(
    /** 1-based position in the file's transaction list (used in messages). */
    val index: Int,
    val externalId: String?,
    val title: String,
    val amount: Double,
    val kind: ImportKind,
    val date: Long,
    val note: String,
    val accountRef: String?,
    val categoryRef: String?,
    val toAccountRef: String?,
    val locationName: String? = null,
    val latitude: Double? = null,
    val longitude: Double? = null,
    /** Set by the reader when the record can't be imported; the planner reports it as INVALID. */
    val problem: String? = null
)

data class BRecurring(
    val title: String, val amount: Double, val isIncome: Boolean, val accountRef: String?,
    val categoryRef: String?, val frequency: String, val nextDue: Long, val active: Boolean,
    val startDate: Long = 0L, val endDate: Long? = null
)

data class Bundle(
    val source: BundleSource,
    val accounts: List<BAccount>,
    val categories: List<BCategory>,
    val txns: List<BTxn>,
    val recurring: List<BRecurring>,
    val warnings: List<String>,
    /** Money & Tools data from a v2 TallyUp backup; null for Paisa files and v1 backups. */
    val extras: Extras? = null
)

class BackupFormatException(message: String) : Exception(message)

private fun JSONObject.str(k: String): String? = if (!has(k) || isNull(k)) null else opt(k)?.toString()
private fun JSONObject.dbl(k: String): Double? =
    if (!has(k) || isNull(k)) null else (opt(k) as? Number)?.toDouble() ?: opt(k)?.toString()?.toDoubleOrNull()
private fun JSONObject.lng(k: String): Long? =
    if (!has(k) || isNull(k)) null else (opt(k) as? Number)?.toLong() ?: opt(k)?.toString()?.toLongOrNull()
private fun JSONObject.bool(k: String): Boolean = has(k) && !isNull(k) && opt(k).let { it == true || it.toString() == "true" }
private fun JSONObject.arr(k: String): JSONArray = optJSONArray(k) ?: JSONArray()
private fun JSONArray.objects(): List<JSONObject> = (0 until length()).mapNotNull { optJSONObject(it) }

private fun validColor(v: Long?): Long? = v?.takeIf { it in 0L..0xFFFFFFFFL }

object BackupDetect {
    /** Picks the reader for [root]. Throws [BackupFormatException] with a user-readable message. */
    fun read(text: String): Bundle {
        val root = try {
            JSONObject(text.removePrefix("\uFEFF"))
        } catch (e: JSONException) {
            throw BackupFormatException("This isn't a valid JSON file.")
        }
        return when {
            root.str("format") == BackupJson.FORMAT -> BackupJson.decode(root)
            root.has("backupVersion") && root.has("transactions") && root.has("accounts") -> PaisaJson.decode(root)
            else -> throw BackupFormatException("Unrecognised JSON file. Expected a Paisa backup or a TallyUp backup.")
        }
    }
}

// ============================================================================================
// Paisa
// ============================================================================================

/**
 * Paisa backup reader. Verified against a single real backup (backupVersion 3):
 *  - transaction "type": 0 = expense, 1 = income, 2 = transfer (fromAccount -> toAccount, no account/category);
 *  - amounts are positive, the sign comes from the type; "createdAt" is a local date-time with milliseconds;
 *  - accounts/categories/transactions reference each other by "uuid";
 *  - category "type": 0 = expense, 1 = income.
 * Choices that are NOT verifiable from the sample are called out in the returned warnings.
 */
object PaisaJson {
    private val unsupportedSections = listOf(
        "assets", "budgets", "billSplitters", "billParticipants", "goals", "loans",
        "recurrings", "labels", "places", "peoples", "images", "templates"
    )

    fun parseDate(s: String?): Long? {
        if (s.isNullOrBlank()) return null
        val t = s.trim()
        return try {
            LocalDateTime.parse(t).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        } catch (_: Exception) {
            try { OffsetDateTime.parse(t).toInstant().toEpochMilli() } catch (_: Exception) {
                try { Instant.parse(t).toEpochMilli() } catch (_: Exception) { null }
            }
        }
    }

    fun decode(root: JSONObject): Bundle {
        val warnings = ArrayList<String>()
        val version = root.optInt("backupVersion", -1)
        if (version != 3) warnings.add("Backup version $version: only version 3 has been checked against a real file. Review the preview carefully.")

        // ---- accounts: "name" is the holder, "bankName" the account label ("Cash", "Savings" ...) ----
        val usedNames = HashSet<String>()
        val accounts = ArrayList<BAccount>()
        var nonZeroAmounts = 0
        var excluded = 0
        var currencies = 0
        for (a in root.arr("accounts").objects()) {
            val uuid = a.str("uuid")
            if (uuid == null) { warnings.add("An account without an id was skipped."); continue }
            val holder = a.str("name").orEmpty().trim()
            val label = a.str("bankName").orEmpty().trim()
            var name = label.ifEmpty { holder }.ifEmpty { "Account" }.take(40)
            var n = 2
            while (!usedNames.add(name.lowercase(Locale.ROOT))) { name = name.take(36) + " ($n)"; n++ }
            if ((a.dbl("amount") ?: 0.0) != 0.0) nonZeroAmounts++
            if (a.bool("isExcluded")) excluded++
            if (!a.str("currencyCode").isNullOrBlank()) currencies++
            accounts.add(
                BAccount(
                    ref = uuid, name = name,
                    holder = if (label.isNotEmpty() && holder != name) holder.take(40) else "",
                    type = if (label.equals("cash", true)) "CASH" else "BANK",
                    color = validColor(a.lng("color")), iconKey = null, initialBalance = 0.0
                )
            )
        }
        if (nonZeroAmounts > 0) warnings.add("$nonZeroAmounts account(s) carry a stored amount in Paisa. It is not imported, because its meaning isn't verified; balances are recalculated from transactions (starting balance 0).")
        if (excluded > 0) warnings.add("$excluded account(s) are marked 'excluded' in Paisa. This app has no such setting, so they are imported as normal accounts.")
        if (currencies > 0) warnings.add("Account currencies are ignored; all amounts are imported as-is without conversion.")

        // ---- categories ----
        val categories = ArrayList<BCategory>()
        var subCategories = 0
        for (c in root.arr("categories").objects()) {
            val uuid = c.str("uuid") ?: continue
            val type = c.lng("type")
            if (type != 0L && type != 1L) { warnings.add("Category \"${c.str("name").orEmpty().trim()}\" has an unknown type and was skipped."); continue }
            if (!c.isNull("parent") && c.has("parent")) subCategories++
            categories.add(
                BCategory(
                    ref = uuid, name = c.str("name").orEmpty().trim().ifEmpty { "Unnamed" }.take(40),
                    isIncome = type == 1L, color = validColor(c.lng("color")), iconKey = null
                )
            )
        }
        if (subCategories > 0) warnings.add("$subCategories sub-categories are imported as ordinary categories (nesting isn't supported).")
        val catName = categories.associate { it.ref to it.name }

        // ---- transactions ----
        var ignoredLinks = 0
        var withTags = 0
        var withRate = 0
        val txns = ArrayList<BTxn>()
        root.arr("transactions").objects().forEachIndexed { i, t ->
            val idx = i + 1
            val uuid = t.str("uuid")
            val amount = t.dbl("amount")
            val date = parseDate(t.str("createdAt"))
            val type = t.lng("type")
            val kind = when (type) { 0L -> ImportKind.EXPENSE; 1L -> ImportKind.INCOME; 2L -> ImportKind.TRANSFER; else -> null }
            if (listOf("loan", "recurring", "budget", "place", "people").any { !t.isNull(it) && t.has(it) }) ignoredLinks++
            if (t.arr("tags").length() > 0) withTags++
            if (!t.isNull("exchangeRate") && t.has("exchangeRate")) withRate++

            val account = t.str("account")
            val from = t.str("fromAccount")
            val to = t.str("toAccount")
            val src = if (kind == ImportKind.TRANSFER) from else account
            val problem = when {
                kind == null -> "Unknown transaction type ${type ?: "(missing)"}"
                amount == null -> "Missing or invalid amount"
                amount <= 0.0 -> "Amount must be greater than zero"
                date == null -> "Missing or unrecognised date \"${t.str("createdAt").orEmpty()}\""
                src == null -> if (kind == ImportKind.TRANSFER) "Transfer has no source account" else "No account"
                kind == ImportKind.TRANSFER && to == null -> "Transfer has no destination account"
                kind == ImportKind.TRANSFER && to == from -> "Transfer source and destination are the same account"
                else -> null
            }
            val catRef = if (kind == ImportKind.TRANSFER) null else t.str("category")
            val description = t.str("description").orEmpty().trim()
            val title = t.str("name").orEmpty().trim()
                .ifEmpty { if (kind == ImportKind.TRANSFER) "Transfer" else catName[catRef].orEmpty() }
                .ifEmpty { "Imported" }.take(120)
            txns.add(
                BTxn(
                    index = idx, externalId = uuid, title = title, amount = amount?.let { Money.round(it) } ?: 0.0,
                    kind = kind ?: ImportKind.EXPENSE, date = date ?: 0L, note = description,
                    accountRef = src, categoryRef = catRef, toAccountRef = if (kind == ImportKind.TRANSFER) to else null,
                    problem = problem
                )
            )
        }
        if (ignoredLinks > 0) warnings.add("$ignoredLinks transaction(s) link to loans, budgets, recurring entries, places or people. The transactions are imported; those links are not.")
        if (withTags > 0) warnings.add("Tags on $withTags transaction(s) are not imported.")
        if (withRate > 0) warnings.add("$withRate transaction(s) use exchange rates. Amounts are imported as-is, without conversion.")

        for (key in unsupportedSections) {
            val n = root.arr(key).length()
            if (n > 0) warnings.add("$n $key record(s) in this backup are not supported and are not imported.")
        }
        if (root.arr("users").length() > 1) warnings.add("This backup has several Paisa users. Everything is merged into this app's single profile.")

        return Bundle(BundleSource.PAISA, accounts, categories, txns, emptyList(), warnings)
    }
}

// ============================================================================================
// TallyUp's own backup
// ============================================================================================

object BackupJson {
    const val FORMAT = "tallyup-backup"
    /** 1 = base data; 2 = adds the optional "extras" object (Money & Tools). Version 1 files still import. */
    const val VERSION = 2

    /** Every transaction must already carry an externalId (the caller assigns missing ones first). */
    fun encode(
        accounts: List<Account>, categories: List<Category>, txns: List<Txn>,
        recurring: List<Recurring>, exportedAt: Long, extras: ExtrasSource? = null
    ): String {
        val root = JSONObject()
        root.put("format", FORMAT)
        root.put("version", VERSION)
        root.put("exportedAt", Instant.ofEpochMilli(exportedAt).toString())
        root.put("accounts", JSONArray().also { arr ->
            accounts.forEach { a ->
                arr.put(JSONObject().put("id", a.id).put("name", a.name).put("type", a.type).put("holder", a.holder)
                    .put("color", a.color).put("iconKey", a.iconKey).put("initialBalance", a.initialBalance))
            }
        })
        root.put("categories", JSONArray().also { arr ->
            categories.forEach { c ->
                arr.put(JSONObject().put("id", c.id).put("name", c.name).put("isIncome", c.isIncome)
                    .put("color", c.color).put("iconKey", c.iconKey))
            }
        })
        root.put("transactions", JSONArray().also { arr ->
            txns.forEach { t ->
                val o = JSONObject()
                    .put("uid", t.externalId ?: throw IllegalStateException("Transaction ${t.id} has no external id"))
                    .put("kind", if (t.isTransfer) "transfer" else if (t.isIncome) "income" else "expense")
                    .put("title", t.title).put("amount", t.amount)
                    .put("date", t.date).put("dateIso", Instant.ofEpochMilli(t.date).toString())
                    .put("note", t.note)
                    .put("accountId", t.accountId)
                if (!t.isTransfer) o.put("categoryId", t.categoryId)
                t.transferAccountId?.let { o.put("transferAccountId", it) }
                t.locationName?.let { o.put("locationName", it) }
                t.latitude?.let { o.put("latitude", it) }
                t.longitude?.let { o.put("longitude", it) }
                arr.put(o)
            }
        })
        root.put("recurring", JSONArray().also { arr ->
            recurring.forEach { r ->
                arr.put(JSONObject().put("title", r.title).put("amount", r.amount).put("isIncome", r.isIncome)
                    .put("accountId", r.accountId).put("categoryId", r.categoryId)
                    .put("frequency", r.frequency).put("nextDue", r.nextDue).put("active", r.active)
                    .put("startDate", RecurringRules.anchorOf(r)).also { j -> r.endDate?.let { j.put("endDate", it) } })
            }
        })
        if (extras != null) root.put("extras", BackupExtras.encode(extras))
        return root.toString(2)
    }

    fun decode(root: JSONObject): Bundle {
        val v = root.optInt("version", -1)
        if (v < 1 || v > VERSION) throw BackupFormatException("This backup was made by a newer version of the app (format version $v).")
        val warnings = ArrayList<String>()
        val accounts = root.arr("accounts").objects().mapNotNull { a ->
            val id = a.lng("id") ?: return@mapNotNull null
            BAccount(
                ref = id.toString(), name = a.str("name").orEmpty().trim().take(40).ifEmpty { "Account" },
                holder = a.str("holder").orEmpty(), type = a.str("type") ?: "BANK",
                color = validColor(a.lng("color")), iconKey = a.str("iconKey"), initialBalance = a.dbl("initialBalance") ?: 0.0
            )
        }
        val categories = root.arr("categories").objects().mapNotNull { c ->
            val id = c.lng("id") ?: return@mapNotNull null
            BCategory(id.toString(), c.str("name").orEmpty().trim().take(40).ifEmpty { "Unnamed" }, c.bool("isIncome"), validColor(c.lng("color")), c.str("iconKey"))
        }
        val txns = root.arr("transactions").objects().mapIndexed { i, t ->
            val kind = when (t.str("kind")) {
                "income" -> ImportKind.INCOME; "expense" -> ImportKind.EXPENSE; "transfer" -> ImportKind.TRANSFER; else -> null
            }
            val amount = t.dbl("amount")
            val date = t.lng("date")
            val acc = t.lng("accountId")?.toString()
            val to = t.lng("transferAccountId")?.toString()
            val problem = when {
                kind == null -> "Unknown kind \"${t.str("kind").orEmpty()}\""
                amount == null || amount <= 0.0 -> "Missing or invalid amount"
                date == null -> "Missing date"
                acc == null -> "No account"
                kind == ImportKind.TRANSFER && (to == null || to == acc) -> "Transfer needs two different accounts"
                else -> null
            }
            BTxn(
                index = i + 1, externalId = t.str("uid"), title = t.str("title").orEmpty().take(120).ifEmpty { "Imported" },
                amount = amount?.let { Money.round(it) } ?: 0.0, kind = kind ?: ImportKind.EXPENSE, date = date ?: 0L,
                note = t.str("note").orEmpty(), accountRef = acc,
                categoryRef = if (kind == ImportKind.TRANSFER) null else t.lng("categoryId")?.toString(),
                toAccountRef = if (kind == ImportKind.TRANSFER) to else null,
                locationName = t.str("locationName"), latitude = t.dbl("latitude"), longitude = t.dbl("longitude"), problem = problem
            )
        }
        val recurring = root.arr("recurring").objects().mapNotNull { r ->
            val amount = r.dbl("amount"); val due = r.lng("nextDue")
            if (amount == null || amount <= 0.0 || due == null) { warnings.add("A recurring entry with missing data was skipped."); return@mapNotNull null }
            BRecurring(
                r.str("title").orEmpty().ifEmpty { "Recurring" }, Money.round(amount), r.bool("isIncome"),
                r.lng("accountId")?.toString(), r.lng("categoryId")?.toString(),
                r.str("frequency") ?: "MONTHLY", due, !r.has("active") || r.bool("active"),
                r.lng("startDate") ?: 0L, r.lng("endDate")
            )
        }
        warnings.add("Receipt photos are not part of the backup file.")
        val extras = if (v >= 2) BackupExtras.decode(root.optJSONObject("extras")) else null
        return Bundle(BundleSource.TALLYUP, accounts, categories, txns, recurring, warnings, extras)
    }
}

// ============================================================================================
// Planning: validation, matching to existing data, duplicates
// ============================================================================================

data class AccountPlan(val account: BAccount, val existing: Account?) {
    val finalName: String get() = existing?.name ?: account.name
}

/** One target category; [sources] > 1 means several backup categories were merged because they share name and type. */
data class CategoryPlan(val category: BCategory, val existing: Category?, val sources: Int)

data class BundleRow(val txn: BTxn, val status: RowStatus, val message: String)

data class RecurringRow(val item: BRecurring, val status: RowStatus, val message: String)

data class BundlePlan(
    val bundle: Bundle,
    val accounts: List<AccountPlan>,
    val categories: List<CategoryPlan>,
    val rows: List<BundleRow>,
    val recurring: List<RecurringRow>,
    val warnings: List<String>
) {
    val valid get() = rows.count { it.status == RowStatus.VALID }
    val invalid get() = rows.count { it.status == RowStatus.INVALID }
    val duplicates get() = rows.count { it.status == RowStatus.DUPLICATE_EXISTING || it.status == RowStatus.DUPLICATE_IN_FILE }
    val newAccounts get() = accounts.count { it.existing == null }
    val newCategories get() = categories.count { it.existing == null }
}

object BundlePlanner {
    private fun norm(s: String) = s.trim().lowercase(Locale.ROOT).replace(Regex("\\s+"), " ")
    private fun cents(a: Double) = Math.round(a * 100)

    private fun key(kind: ImportKind, amount: Double, stamp: String, title: String, acc: String, to: String) =
        "${kind.name}|${cents(amount)}|$stamp|${norm(title)}|${norm(acc)}|${norm(to)}"

    fun plan(
        bundle: Bundle,
        accounts: List<Account>,
        categories: List<Category>,
        txns: List<Txn>,
        recurring: List<Recurring>
    ): BundlePlan {
        val warnings = ArrayList(bundle.warnings)

        // accounts: match by name (case/space-insensitive)
        val existingAcc = accounts.associateBy { norm(it.name) }
        val accPlans = bundle.accounts.map { AccountPlan(it, existingAcc[norm(it.name)]) }
        val accByRef = accPlans.associateBy { it.account.ref }

        // categories: one plan per (name, type); several backup categories may share it
        val existingCat = categories.associateBy { norm(it.name) to it.isIncome }
        val catPlans = LinkedHashMap<Pair<String, Boolean>, CategoryPlan>()
        for (c in bundle.categories) {
            val k = norm(c.name) to c.isIncome
            val prev = catPlans[k]
            catPlans[k] = if (prev == null) CategoryPlan(c, existingCat[k], 1) else prev.copy(sources = prev.sources + 1)
        }
        val merged = catPlans.values.filter { it.sources > 1 }
        if (merged.isNotEmpty()) {
            warnings.add("Categories with the same name and type were merged: " + merged.joinToString { "\"${it.category.name}\" (${it.sources})" })
        }

        // existing transactions as duplicate keys
        val accName = accounts.associate { it.id to it.name }
        val existingIds = HashSet<String>()
        val existingExact = HashSet<String>()
        val existingDay = HashSet<String>()
        for (t in txns) {
            val kind = if (t.isTransfer) ImportKind.TRANSFER else if (t.isIncome) ImportKind.INCOME else ImportKind.EXPENSE
            val a = accName[t.accountId].orEmpty()
            val to = t.transferAccountId?.let { accName[it] }.orEmpty()
            t.externalId?.let { existingIds.add(it) }
            existingExact.add(key(kind, t.amount, t.date.toString(), t.title, a, to))
            // Day-level matching is only for rows that carry no identity of their own (e.g. earlier CSV imports).
            if (t.externalId == null) existingDay.add(key(kind, t.amount, Fmt.iso(t.date), t.title, a, to))
        }

        val seenIds = HashSet<String>()
        val seenExact = HashSet<String>()
        val rows = ArrayList<BundleRow>(bundle.txns.size)
        for (t in bundle.txns) {
            if (t.problem != null) { rows.add(BundleRow(t, RowStatus.INVALID, t.problem)); continue }
            val from = accByRef[t.accountRef]
            val to = t.toAccountRef?.let { accByRef[it] }
            if (from == null) { rows.add(BundleRow(t, RowStatus.INVALID, "Refers to an account that isn't in the file")); continue }
            if (t.kind == ImportKind.TRANSFER && to == null) { rows.add(BundleRow(t, RowStatus.INVALID, "Transfer destination isn't in the file")); continue }
            if (to != null && norm(to.finalName) == norm(from.finalName)) {
                rows.add(BundleRow(t, RowStatus.INVALID, "Transfer source and destination map to the same account")); continue
            }
            val toName = to?.finalName.orEmpty()
            val exact = key(t.kind, t.amount, t.date.toString(), t.title, from.finalName, toName)
            val day = key(t.kind, t.amount, Fmt.iso(t.date), t.title, from.finalName, toName)
            val (status, msg) = when {
                t.externalId != null && t.externalId in existingIds -> RowStatus.DUPLICATE_EXISTING to "Already imported (same id)"
                exact in existingExact -> RowStatus.DUPLICATE_EXISTING to "Same transaction already exists"
                t.externalId != null && !seenIds.add(t.externalId) -> RowStatus.DUPLICATE_IN_FILE to "Same id appears earlier in this file"
                !seenExact.add(exact) -> RowStatus.DUPLICATE_IN_FILE to "Identical to an earlier row in this file"
                day in existingDay -> RowStatus.DUPLICATE_EXISTING to "Possibly the same as an existing transaction (same day, amount, title, account)"
                else -> RowStatus.VALID to ""
            }
            rows.add(BundleRow(t, status, msg))
        }

        val recKeys = recurring.mapTo(HashSet()) { r ->
            "${norm(r.title)}|${cents(r.amount)}|${r.isIncome}|${norm(accName[r.accountId].orEmpty())}|${r.frequency}"
        }
        val recRows = bundle.recurring.map { r ->
            val a = accByRef[r.accountRef]
            when {
                a == null -> RecurringRow(r, RowStatus.INVALID, "Refers to an account that isn't in the file")
                "${norm(r.title)}|${cents(r.amount)}|${r.isIncome}|${norm(a.finalName)}|${r.frequency}" in recKeys ->
                    RecurringRow(r, RowStatus.DUPLICATE_EXISTING, "Already exists")
                else -> RecurringRow(r, RowStatus.VALID, "")
            }
        }
        return BundlePlan(bundle, accPlans, catPlans.values.toList(), rows, recRows, warnings)
    }
}
