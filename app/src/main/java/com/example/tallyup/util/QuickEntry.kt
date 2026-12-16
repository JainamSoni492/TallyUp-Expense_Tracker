package com.example.tallyup.util

import com.example.tallyup.data.Category

/**
 * Parses a one-line entry typed into the notification's reply box, e.g.
 * "250 lunch", "lunch 250", "₹1,250.50 taxi", "+50000 salary". Pure Kotlin so it can be unit tested.
 *
 *  - the first token that looks like an amount is the amount (currency symbols and thousands commas are ignored);
 *  - a leading "+" means income, a leading "-" means expense; otherwise the matched category decides, else expense;
 *  - the remaining words are the title;
 *  - a category whose name appears in the text is picked (longest name wins), else [Parsed.categoryId] is null.
 */
object QuickEntry {
    data class Parsed(val amount: Double?, val title: String, val income: Boolean?, val categoryId: Long?)

    private val amountToken = Regex("""^[+-]?[\p{Sc}]?(\d[\d,]*(\.\d+)?|\.\d+)[\p{Sc}]?$""")

    fun parse(input: String, categories: List<Category>): Parsed {
        val tokens = input.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        val idx = tokens.indexOfFirst { amountToken.matches(it) }
        if (idx < 0) return Parsed(null, input.trim(), null, matchCategory(input, null, categories)?.id)
        val raw = tokens[idx]
        val digits = raw.filter { it.isDigit() || it == '.' }
        val amount = digits.toDoubleOrNull()?.let { Money.round(it) }?.takeIf { it > 0.0 && it <= Money.MAX.toDouble() }
        var income: Boolean? = when {
            raw.startsWith("+") -> true
            raw.startsWith("-") -> false
            else -> null
        }
        val rest = tokens.filterIndexed { i, _ -> i != idx }.joinToString(" ")
        val cat = matchCategory(rest, income, categories)
        if (income == null && cat != null && cat.isIncome) income = true
        return Parsed(amount, rest, income, cat?.id)
    }

    private fun matchCategory(text: String, income: Boolean?, categories: List<Category>): Category? {
        val t = text.lowercase()
        if (t.isBlank()) return null
        return categories
            .filter { income == null || it.isIncome == income }
            .filter { it.name.isNotBlank() && t.contains(it.name.trim().lowercase()) }
            .maxByOrNull { it.name.length }
    }
}
