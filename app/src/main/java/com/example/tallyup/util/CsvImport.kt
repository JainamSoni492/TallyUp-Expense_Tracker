package com.example.tallyup.util

import com.example.tallyup.data.Account
import com.example.tallyup.data.Category
import com.example.tallyup.data.Txn
import java.math.BigDecimal
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.time.format.ResolverStyle
import java.util.Locale

/**
 * CSV import engine. Pure Kotlin (no Android types) so it can be unit tested.
 *
 * IMPORTANT: no real Paisa export has been verified yet. Column detection below is therefore a
 * generic, alias-based guess (plus this app's own export format) and the user can re-map every
 * column on the preview screen. Do not describe this as "Paisa compatible" until a real sample
 * file has been run through it.
 */
enum class ImportKind { INCOME, EXPENSE, TRANSFER }

enum class RowStatus { VALID, INVALID, DUPLICATE_EXISTING, DUPLICATE_IN_FILE }

/** Column indexes into a CSV row; null = not mapped. */
data class ColumnMapping(
    val date: Int? = null,
    val type: Int? = null,
    val amount: Int? = null,
    val title: Int? = null,
    val category: Int? = null,
    val account: Int? = null,
    val transferTo: Int? = null,
    val note: Int? = null
) {
    /** Date and amount are the minimum needed to build a transaction. */
    val isUsable: Boolean get() = date != null && amount != null
}

data class ParsedRow(
    val line: Int,
    val status: RowStatus,
    /** Human readable reason for INVALID / duplicate rows; empty for VALID. */
    val message: String,
    val kind: ImportKind? = null,
    val amount: Double = 0.0,
    val date: Long = 0L,
    val title: String = "",
    val categoryName: String = "",
    val accountName: String = "",
    val transferToName: String = "",
    val note: String = "",
    /** True when the sign of the amount (not a type column) decided income vs expense. */
    val kindInferred: Boolean = false,
    val key: String = ""
)

data class ImportAnalysis(
    val headers: List<String>,
    val mapping: ColumnMapping,
    val rows: List<ParsedRow>,
    /** Names found in the file that don't match an existing account / category (case-insensitive). */
    val missingAccounts: List<String>,
    val missingCategories: List<Pair<String, Boolean>>, // name to isIncome
    val dateFormatNote: String
) {
    val valid get() = rows.count { it.status == RowStatus.VALID }
    val invalid get() = rows.count { it.status == RowStatus.INVALID }
    val duplicates get() = rows.count { it.status == RowStatus.DUPLICATE_EXISTING || it.status == RowStatus.DUPLICATE_IN_FILE }
}

object CsvImport {
    private val aliases: Map<String, List<String>> = mapOf(
        "date" to listOf("date", "transaction date", "txn date", "datetime", "time", "created", "created at", "day"),
        "type" to listOf("type", "transaction type", "txn type", "kind", "direction", "income/expense"),
        "amount" to listOf("amount", "value", "sum", "total", "price", "amt"),
        "title" to listOf("title", "name", "description", "desc", "merchant", "payee", "details", "memo", "narration"),
        "category" to listOf("category", "cat", "group"),
        "account" to listOf("account", "account name", "from account", "from", "source", "wallet", "source account"),
        "transferTo" to listOf("transfer_to", "transfer to", "to account", "to", "destination", "target account", "destination account"),
        "note" to listOf("note", "notes", "remark", "remarks", "comment", "comments")
    )

    private fun norm(s: String) = s.trim().lowercase(Locale.ROOT).replace(Regex("[\\s_\\-]+"), " ")

    /** Best-effort header detection. Each column index is used at most once. */
    fun guessMapping(headers: List<String>): ColumnMapping {
        val used = HashSet<Int>()
        fun find(key: String): Int? {
            val wanted = aliases.getValue(key).map { norm(it) }
            // exact alias match first (in alias priority order), then "contains"
            for (w in wanted) {
                val i = headers.indexOfFirst { norm(it) == w }
                if (i >= 0 && i !in used) { used.add(i); return i }
            }
            return null
        }
        // Order matters: the more specific names are claimed first.
        val transferTo = find("transferTo")
        val date = find("date")
        val type = find("type")
        val amount = find("amount")
        val category = find("category")
        val account = find("account")
        val title = find("title")
        val note = find("note")
        return ColumnMapping(date, type, amount, title, category, account, transferTo, note)
    }

    // ---------- value parsing ----------

    fun parseKind(raw: String): ImportKind? = when (norm(raw)) {
        "income", "credit", "cr", "in", "inflow", "deposit", "received", "+" -> ImportKind.INCOME
        "expense", "debit", "dr", "out", "outflow", "withdrawal", "spent", "paid", "-" -> ImportKind.EXPENSE
        "transfer", "transfers", "xfer", "move" -> ImportKind.TRANSFER
        else -> null
    }

    /** Returns signed amount, or null when unparseable. Accepts 1,234.50  (1234.50)  -50  ₹50  50 Dr etc. */
    fun parseAmount(raw: String): BigDecimal? {
        var s = raw.trim()
        if (s.isEmpty()) return null
        var negative = false
        if (s.startsWith("(") && s.endsWith(")")) { negative = true; s = s.substring(1, s.length - 1) }
        s = s.replace(Regex("[\\p{Sc}\\s]"), "")
            .replace(Regex("(?i)(inr|usd|eur|gbp|rs\\.?)"), "")
        if (s.endsWith("-")) { negative = true; s = s.dropLast(1) }
        if (s.startsWith("-")) { negative = !negative; s = s.substring(1) } else if (s.startsWith("+")) s = s.substring(1)
        // "1.234,50" (European) vs "1,234.50"
        val lastComma = s.lastIndexOf(',')
        val lastDot = s.lastIndexOf('.')
        s = if (lastComma > lastDot && s.length - lastComma - 1 in 1..2) s.replace(".", "").replace(',', '.')
        else s.replace(",", "")
        if (!s.matches(Regex("\\d+(\\.\\d+)?|\\.\\d+"))) return null
        val v = s.toBigDecimalOrNull() ?: return null
        return if (negative) v.negate() else v
    }

    private val zone: ZoneId get() = ZoneId.systemDefault()
    private val isoDateTime = listOf(
        "uuuu-MM-dd'T'HH:mm:ss", "uuuu-MM-dd'T'HH:mm", "uuuu-MM-dd HH:mm:ss", "uuuu-MM-dd HH:mm"
    )
    private val dayFirstDateTime = listOf(
        "dd/MM/uuuu HH:mm:ss", "dd/MM/uuuu HH:mm", "dd-MM-uuuu HH:mm:ss", "dd-MM-uuuu HH:mm",
        "dd/MM/uuuu hh:mm a", "dd MMM uuuu HH:mm", "d MMM uuuu HH:mm"
    )
    private val monthFirstDateTime = listOf(
        "MM/dd/uuuu HH:mm:ss", "MM/dd/uuuu HH:mm", "MM-dd-uuuu HH:mm:ss", "MM-dd-uuuu HH:mm",
        "MM/dd/uuuu hh:mm a", "MMM d, uuuu HH:mm"
    )
    private val isoDate = listOf("uuuu-MM-dd", "uuuu/MM/dd")
    private val dayFirstDate = listOf("dd/MM/uuuu", "dd-MM-uuuu", "dd.MM.uuuu", "d/M/uuuu", "d-M-uuuu", "dd MMM uuuu", "d MMM uuuu")
    private val monthFirstDate = listOf("MM/dd/uuuu", "MM-dd-uuuu", "M/d/uuuu", "M-d-uuuu", "MMM d, uuuu", "MMMM d, uuuu")

    /**
     * Parses one date cell. Day-first is assumed for ambiguous numeric dates (e.g. 03/04/2025 = 3 April)
     * because the app defaults to ₹ / en-IN. [monthFirst] flips that for the whole file.
     * Date-only values become 12:00 local so a time-zone change can't move them to another day.
     */
    fun parseDate(raw: String, monthFirst: Boolean = false): Long? {
        val s = raw.trim()
        if (s.isEmpty()) return null
        if (s.matches(Regex("\\d{13}"))) return s.toLong()
        if (s.matches(Regex("\\d{10}"))) return s.toLong() * 1000
        val dateTimes = isoDateTime + if (monthFirst) monthFirstDateTime else dayFirstDateTime
        val dates = isoDate + if (monthFirst) monthFirstDate else dayFirstDate
        for (p in dateTimes) {
            try {
                val f = DateTimeFormatter.ofPattern(p, Locale.ENGLISH).withResolverStyle(ResolverStyle.STRICT)
                return LocalDateTime.parse(s, f).atZone(zone).toInstant().toEpochMilli()
            } catch (_: DateTimeParseException) { }
        }
        for (p in dates) {
            try {
                val f = DateTimeFormatter.ofPattern(p, Locale.ENGLISH).withResolverStyle(ResolverStyle.STRICT)
                return LocalDate.parse(s, f).atTime(12, 0).atZone(zone).toInstant().toEpochMilli()
            } catch (_: DateTimeParseException) { }
        }
        return null
    }

    // ---------- analysis ----------

    private fun dupKey(kind: ImportKind, amount: Double, date: Long, title: String, account: String, to: String): String =
        listOf(
            Fmt.iso(date), kind.name, BigDecimal.valueOf(amount).setScale(2).toPlainString(),
            norm(title), norm(account), norm(to)
        ).joinToString("|")

    /** Key used for existing rows, so a re-import of an exported / previously imported file is caught. */
    fun existingKeys(txns: List<Txn>, accounts: List<Account>, categories: List<Category>): Set<String> {
        val acc = accounts.associateBy { it.id }
        return txns.mapTo(HashSet()) { t ->
            val kind = when {
                t.isTransfer -> ImportKind.TRANSFER
                t.isIncome -> ImportKind.INCOME
                else -> ImportKind.EXPENSE
            }
            dupKey(kind, t.amount, t.date, t.title, acc[t.accountId]?.name.orEmpty(), t.transferAccountId?.let { acc[it]?.name }.orEmpty())
        }
    }

    /**
     * Turns raw CSV rows (first row = header) into a reviewed, classified list. Nothing is saved here.
     * [defaultAccountName] is used for rows whose account cell is empty / unmapped.
     */
    fun analyse(
        rows: List<CsvParser.Row>,
        mapping: ColumnMapping,
        accounts: List<Account>,
        categories: List<Category>,
        existing: List<Txn>,
        defaultAccountName: String,
        monthFirst: Boolean = false
    ): ImportAnalysis {
        val headers = rows.firstOrNull()?.cells.orEmpty()
        if (!mapping.isUsable) {
            return ImportAnalysis(headers, mapping, emptyList(), emptyList(), emptyList(), "Map the Date and Amount columns to continue")
        }
        val data = rows.drop(1)
        val seen = HashSet<String>()
        val existingSet = existingKeys(existing, accounts, categories)
        val out = ArrayList<ParsedRow>(data.size)

        fun cell(r: CsvParser.Row, idx: Int?): String = if (idx == null) "" else r.cells.getOrNull(idx).orEmpty().trim()

        for (r in data) {
            fun bad(msg: String) = ParsedRow(r.line, RowStatus.INVALID, msg)
            if (r.cells.size != headers.size && r.cells.size < (listOfNotNull(mapping.date, mapping.amount).max() + 1)) {
                out.add(bad("Row has ${r.cells.size} columns, expected ${headers.size}")); continue
            }
            val dateRaw = cell(r, mapping.date)
            val date = parseDate(dateRaw, monthFirst)
            if (date == null) { out.add(bad(if (dateRaw.isEmpty()) "Missing date" else "Unrecognised date \"$dateRaw\"")); continue }

            val amountRaw = cell(r, mapping.amount)
            val signed = parseAmount(amountRaw)
            if (signed == null) { out.add(bad(if (amountRaw.isEmpty()) "Missing amount" else "Invalid amount \"$amountRaw\"")); continue }
            val abs = signed.abs().setScale(2, java.math.RoundingMode.HALF_UP)
            if (abs.signum() == 0) { out.add(bad("Amount is zero")); continue }
            if (abs > Money.MAX) { out.add(bad("Amount is too large")); continue }

            val typeRaw = cell(r, mapping.type)
            var inferred = false
            val explicitKind: ImportKind? =
                if (mapping.type != null && typeRaw.isNotEmpty()) parseKind(typeRaw) else null
            if (mapping.type != null && typeRaw.isNotEmpty() && explicitKind == null) {
                out.add(bad("Unknown type \"$typeRaw\"")); continue
            }
            val kind: ImportKind = if (explicitKind != null) {
                explicitKind
            } else {
                inferred = true
                if (signed.signum() < 0) ImportKind.EXPENSE else ImportKind.INCOME
            }

            val accountName = cell(r, mapping.account).ifEmpty { defaultAccountName }
            val toName = cell(r, mapping.transferTo)
            if (accountName.isEmpty()) { out.add(bad("Missing account and no default account chosen")); continue }
            if (kind == ImportKind.TRANSFER) {
                // A known transfer is never silently turned into income / expense.
                if (toName.isEmpty()) { out.add(bad("Transfer has no destination account")); continue }
                if (norm(toName) == norm(accountName)) { out.add(bad("Transfer source and destination are the same account")); continue }
            }
            val categoryName = if (kind == ImportKind.TRANSFER) "" else cell(r, mapping.category)
            val title = cell(r, mapping.title).ifEmpty { if (kind == ImportKind.TRANSFER) "Transfer" else categoryName }
            val amount = abs.toDouble()
            val key = dupKey(kind, amount, date, title, accountName, if (kind == ImportKind.TRANSFER) toName else "")

            val (status, msg) = when {
                key in existingSet -> RowStatus.DUPLICATE_EXISTING to "Already in your transactions"
                !seen.add(key) -> RowStatus.DUPLICATE_IN_FILE to "Same as an earlier row in this file"
                else -> RowStatus.VALID to ""
            }
            out.add(
                ParsedRow(
                    line = r.line, status = status, message = msg, kind = kind, amount = amount, date = date,
                    title = title, categoryName = categoryName, accountName = accountName,
                    transferToName = if (kind == ImportKind.TRANSFER) toName else "",
                    note = cell(r, mapping.note), kindInferred = inferred, key = key
                )
            )
        }

        // Names that don't exist yet. Duplicates are skipped by default but still contribute nothing here.
        val accNames = accounts.map { norm(it.name) }.toSet()
        val usable = out.filter { it.status != RowStatus.INVALID }
        val missingAcc = usable.flatMap { listOf(it.accountName, it.transferToName) }
            .filter { it.isNotEmpty() && norm(it) !in accNames }
            .distinctBy { norm(it) }
        val catKey = categories.map { norm(it.name) to it.isIncome }.toSet()
        val missingCat = usable.filter { it.kind != ImportKind.TRANSFER && it.categoryName.isNotEmpty() }
            .map { it.categoryName to (it.kind == ImportKind.INCOME) }
            .filter { (n, inc) -> (norm(n) to inc) !in catKey }
            .distinctBy { norm(it.first) to it.second }

        return ImportAnalysis(
            headers = headers, mapping = mapping, rows = out,
            missingAccounts = missingAcc, missingCategories = missingCat,
            dateFormatNote = if (monthFirst) "Dates read as month/day/year" else "Dates read as day/month/year"
        )
    }
}
