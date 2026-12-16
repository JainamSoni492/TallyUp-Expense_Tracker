package com.example.tallyup.util

/** One dashboard card slot. [half] cards sit two to a row; full cards take the whole width. */
enum class DashCard(val key: String, val title: String, val half: Boolean) {
    SUMMARY("summary", "This month", false),
    PENDING("pending", "Pending", false),
    TREND("trend", "Trend", false),
    RECENT("recent", "Recent transactions", false),
    WEEKLY("weekly", "Weekly", true),
    LAST30("last30", "Last 30 days", true),
    CATEGORIES("categories", "Categories", true),
    BUDGETS("budgets", "Budgets", true),
    RECURRING("recurring", "Recurring & upcoming", false),
    ACCOUNTS("accounts", "Accounts", false),
    NET_WORTH("networth", "Assets & net worth", true),
    LOANS("loans", "Loans", true),
    GOALS("goals", "Goals", true),
    HEATMAP("heatmap", "Calendar heatmap", false),
    PLACES("places", "Places", true),
    PEOPLE("people", "People", true),
    LABELS("labels", "Labels", true),
    ANALYTICS("analytics", "Analytics", true);

    companion object {
        fun fromKey(key: String): DashCard? = entries.firstOrNull { it.key == key }
    }
}

/**
 * [full] = spans the whole row (only cards that start as half cards can be half). [zoom] indexes
 * [DashboardLayout.ZOOMS]: the card is laid out at that scale, so text and charts grow or shrink together.
 */
data class DashEntry(
    val card: DashCard,
    val visible: Boolean,
    val full: Boolean = !card.half,
    val zoom: Int = DashboardLayout.DEFAULT_ZOOM
) {
    val scale: Float get() = DashboardLayout.ZOOMS[zoom.coerceIn(0, DashboardLayout.ZOOMS.lastIndex)]
}

/**
 * Stored as one comma separated string of card keys in display order; a leading "-" marks a hidden card,
 * e.g. "summary,-trend,recent". Parsing never fails: unknown keys are dropped, duplicates ignored, and
 * any card missing from the string (for example one added in a later version) is appended as visible.
 * An empty or missing string yields the default order with everything visible.
 * A token may carry size options after a colon: "F" = full width, a digit 0..2 = zoom, e.g. "weekly:F2".
 */
object DashboardLayout {
    /** Small, normal, large. */
    val ZOOMS = floatArrayOf(0.8f, 1f, 1.25f)
    const val DEFAULT_ZOOM = 1

    fun default(): List<DashEntry> = DashCard.entries.map { DashEntry(it, true) }

    fun parse(raw: String?): List<DashEntry> {
        if (raw.isNullOrBlank()) return default()
        val seen = HashSet<DashCard>()
        val out = ArrayList<DashEntry>()
        for (token in raw.split(',')) {
            val t = token.trim()
            if (t.isEmpty()) continue
            val hidden = t.startsWith("-")
            val body = t.removePrefix("-")
            val card = DashCard.fromKey(body.substringBefore(':')) ?: continue
            var full = !card.half
            var zoom = DEFAULT_ZOOM
            for (ch in body.substringAfter(':', "")) {
                when (ch) {
                    'F' -> full = true
                    'H' -> full = false
                    in '0'..'2' -> zoom = ch - '0'
                }
            }
            if (!card.half) full = true
            if (seen.add(card)) out.add(DashEntry(card, !hidden, full, zoom))
        }
        for (c in DashCard.entries) if (c !in seen) out.add(DashEntry(c, true))
        return out
    }

    fun serialize(entries: List<DashEntry>): String =
        entries.joinToString(",") { e ->
            val opts = buildString {
                if (e.card.half && e.full) append('F')
                if (e.zoom != DEFAULT_ZOOM) append(e.zoom)
            }
            (if (e.visible) "" else "-") + e.card.key + (if (opts.isEmpty()) "" else ":$opts")
        }

    /** Moves [card] to where [target] is now (the cards in between shift by one). */
    fun moveTo(entries: List<DashEntry>, card: DashCard, target: DashCard): List<DashEntry> {
        val i = entries.indexOfFirst { it.card == card }
        val j = entries.indexOfFirst { it.card == target }
        if (i < 0 || j < 0 || i == j) return entries
        val list = entries.toMutableList()
        list.add(j, list.removeAt(i))
        return list
    }

    fun resize(entries: List<DashEntry>, card: DashCard, full: Boolean, zoom: Int): List<DashEntry> =
        entries.map {
            if (it.card == card) it.copy(full = full || !card.half, zoom = zoom.coerceIn(0, ZOOMS.lastIndex)) else it
        }

    fun move(entries: List<DashEntry>, index: Int, delta: Int): List<DashEntry> {
        val to = index + delta
        if (index !in entries.indices || to !in entries.indices) return entries
        val list = entries.toMutableList()
        val item = list.removeAt(index)
        list.add(to, item)
        return list
    }

    fun toggle(entries: List<DashEntry>, index: Int): List<DashEntry> {
        if (index !in entries.indices) return entries
        return entries.mapIndexed { i, e -> if (i == index) e.copy(visible = !e.visible) else e }
    }

    /** Visible entries grouped into rows: two consecutive half-width entries share a row, anything else stands alone. */
    fun pack(entries: List<DashEntry>): List<List<DashEntry>> {
        val visible = entries.filter { it.visible }
        val rows = ArrayList<List<DashEntry>>()
        var i = 0
        while (i < visible.size) {
            val c = visible[i]
            if (!c.full && i + 1 < visible.size && !visible[i + 1].full) {
                rows.add(listOf(c, visible[i + 1]))
                i += 2
            } else {
                rows.add(listOf(c))
                i += 1
            }
        }
        return rows
    }

    fun rows(entries: List<DashEntry>): List<List<DashCard>> = pack(entries).map { r -> r.map { it.card } }
}
