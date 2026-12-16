package com.example.tallyup.util

/*
 * Pure-Kotlin icon catalogue logic (no Android classes) so search, grouping and storage rules can be unit tested.
 *
 * Stored keys (the ONLY thing saved in the database / backups):
 *   "restaurant", "cart", ...   the original built-in icons, unchanged (see LegacyIcons)
 *   "mdi:bank-transfer"         an icon from the bundled Material Design Icons library
 * Anything else resolves to the default icon, so an old or unknown key can never crash or blank a screen.
 */

enum class IconGroup(val code: String, val label: String) {
    MONEY("money", "Money & banking"),
    SHOP("shop", "Shopping"),
    FOOD("food", "Food & drink"),
    TRANSPORT("transport", "Transport"),
    TRAVEL("travel", "Travel"),
    HOME("home", "Home & bills"),
    HEALTH("health", "Health & fitness"),
    EDU("edu", "Education & work"),
    FUN("fun", "Entertainment"),
    PEOPLE("people", "People"),
    PLACES("places", "Places"),
    NATURE("nature", "Nature & pets"),
    TECH("tech", "Tech"),
    OTHER("other", "More");

    companion object {
        fun fromCode(code: String): IconGroup = values().firstOrNull { it.code == code } ?: OTHER
    }
}

object IconKeys {
    const val MDI_PREFIX = "mdi:"

    /** Used when nothing is selected yet, and for keys nobody recognises. */
    const val DEFAULT = "mdi:shape-outline"

    fun mdi(name: String) = MDI_PREFIX + name
    fun isMdi(key: String) = key.startsWith(MDI_PREFIX) && key.length > MDI_PREFIX.length
    fun mdiName(key: String) = key.removePrefix(MDI_PREFIX)
}

data class IconEntry(
    val key: String,
    val label: String,
    val group: IconGroup,
    val outline: Boolean,
    val legacy: Boolean,
    /** lower-case words this icon can be found by: name words plus synonyms */
    val words: String
)

enum class IconStyle { ALL, FILLED, OUTLINE }

/** The original 28 icons (kept exactly, so every existing account/category/goal looks the same). */
object LegacyIcons {
    private fun e(key: String, label: String, group: IconGroup, words: String) = IconEntry(key, label, group, false, true, "$label $words".lowercase())

    val entries: List<IconEntry> = listOf(
        e("restaurant", "Restaurant", IconGroup.FOOD, "food dining eat meal"),
        e("cart", "Shopping cart", IconGroup.SHOP, "grocery groceries shopping trolley"),
        e("car", "Car", IconGroup.TRANSPORT, "vehicle auto drive"),
        e("bag", "Shopping bag", IconGroup.SHOP, "shopping clothes"),
        e("receipt", "Receipt", IconGroup.MONEY, "bill invoice"),
        e("home", "Home", IconGroup.HOME, "house rent mortgage"),
        e("health", "Hospital", IconGroup.HEALTH, "medical clinic doctor"),
        e("movie", "Movie", IconGroup.FUN, "cinema film"),
        e("flight", "Flight", IconGroup.TRAVEL, "airplane plane travel"),
        e("school", "School", IconGroup.EDU, "education tuition college"),
        e("work", "Work", IconGroup.EDU, "job briefcase salary office"),
        e("laptop", "Laptop", IconGroup.TECH, "computer"),
        e("gift", "Gift", IconGroup.SHOP, "present donation"),
        e("savings", "Savings", IconGroup.MONEY, "piggy bank save"),
        e("coffee", "Cafe", IconGroup.FOOD, "coffee tea"),
        e("music", "Music", IconGroup.FUN, "song"),
        e("game", "Games", IconGroup.FUN, "gaming gamepad"),
        e("fuel", "Fuel", IconGroup.TRANSPORT, "petrol gas diesel"),
        e("wifi", "Internet", IconGroup.HOME, "wifi broadband"),
        e("phone", "Phone", IconGroup.TECH, "mobile recharge"),
        e("fitness", "Fitness", IconGroup.HEALTH, "gym workout"),
        e("pets", "Pets", IconGroup.NATURE, "pet animal dog cat"),
        e("child", "Kids", IconGroup.PEOPLE, "child baby"),
        e("build", "Repairs", IconGroup.HOME, "tools maintenance service"),
        e("wallet", "Wallet", IconGroup.MONEY, "cash purse"),
        e("bank", "Bank", IconGroup.MONEY, "banking"),
        e("card", "Card", IconGroup.MONEY, "credit debit payment"),
        e("more", "More", IconGroup.OTHER, "other misc")
    )
    val keys: Set<String> = entries.map { it.key }.toSet()
}

/** One line of the bundled library: `name <TAB> group <TAB> extra words <TAB> svg path`. */
object IconParser {
    class Parsed(val entries: List<IconEntry>, val paths: Map<String, String>)

    fun label(name: String): String = name.replace('-', ' ').replaceFirstChar { it.uppercase() }

    fun parse(lines: Sequence<String>): Parsed {
        val entries = ArrayList<IconEntry>(8000)
        val paths = HashMap<String, String>(16000)
        for (line in lines) {
            if (line.isBlank()) continue
            val p = line.split('\t')
            if (p.size < 4 || p[0].isEmpty() || p[3].isEmpty()) continue // skip a damaged line instead of failing
            val name = p[0]
            val key = IconKeys.mdi(name)
            if (paths.containsKey(key)) continue
            paths[key] = p[3]
            entries.add(
                IconEntry(
                    key = key, label = label(name), group = IconGroup.fromCode(p[1]),
                    outline = name.endsWith("-outline") || name.contains("-outline-"),
                    legacy = false, words = (name.replace('-', ' ') + " " + p[2]).lowercase()
                )
            )
        }
        return Parsed(entries, paths)
    }
}

object IconSearch {
    /**
     * Every query word must match. Per word: a whole word scores 3, a word start 2, anywhere inside 1. Results are
     * ordered by score, then shorter names first (so "bank" lists "Bank" before "Bank transfer out").
     */
    fun search(all: List<IconEntry>, query: String, group: IconGroup? = null, style: IconStyle = IconStyle.ALL): List<IconEntry> {
        val words = query.lowercase().split(' ', '-', '_').filter { it.isNotEmpty() }
        val pool = all.filter { e ->
            (group == null || e.group == group) &&
                when (style) { IconStyle.ALL -> true; IconStyle.FILLED -> !e.outline; IconStyle.OUTLINE -> e.outline }
        }
        if (words.isEmpty()) return pool
        val scored = ArrayList<Pair<Int, IconEntry>>()
        for (e in pool) {
            val tokens = e.words.split(' ')
            var total = 0
            var ok = true
            for (w in words) {
                val s = when {
                    tokens.any { it == w } -> 3
                    tokens.any { it.startsWith(w) } -> 2
                    e.words.contains(w) -> 1
                    else -> 0
                }
                if (s == 0) { ok = false; break }
                total += s
            }
            if (ok) scored.add(total to e)
        }
        return scored.sortedWith(compareByDescending<Pair<Int, IconEntry>> { it.first }.thenBy { it.second.label.length }.thenBy { it.second.label })
            .map { it.second }
    }
}

/** Recent / favourite lists, stored as one comma separated string each. */
object IconLists {
    const val MAX_RECENT = 24
    const val MAX_FAVOURITES = 200

    fun decode(raw: String?): List<String> = raw.orEmpty().split(',').map { it.trim() }.filter { it.isNotEmpty() }
    fun encode(list: List<String>): String = list.joinToString(",")

    /** Newest first, no duplicates, capped. */
    fun pushRecent(list: List<String>, key: String, max: Int = MAX_RECENT): List<String> =
        (listOf(key) + list.filter { it != key }).take(max)

    fun toggle(list: List<String>, key: String, max: Int = MAX_FAVOURITES): List<String> =
        if (key in list) list.filter { it != key } else (listOf(key) + list).take(max)
}
