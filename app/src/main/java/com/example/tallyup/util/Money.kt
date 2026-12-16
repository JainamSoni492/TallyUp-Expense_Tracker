package com.example.tallyup.util

import java.math.BigDecimal
import java.math.RoundingMode

/**
 * Amounts are stored as Double (2 decimal places in practice). To keep totals exact, every value is
 * rounded to cents on entry and every sum is accumulated in BigDecimal, then rounded back.
 */
object Money {
    /** Largest amount accepted from the entry form. */
    val MAX: BigDecimal = BigDecimal("99999999999.99")

    /** Parses user text. Null when it is not a number. Result is rounded to 2 decimals. */
    fun parse(text: String): BigDecimal? =
        text.trim().toBigDecimalOrNull()?.setScale(2, RoundingMode.HALF_UP)

    fun round(value: Double): Double =
        BigDecimal.valueOf(value).setScale(2, RoundingMode.HALF_UP).toDouble()

    fun sum(values: Iterable<Double>): Double =
        values.fold(BigDecimal.ZERO) { acc, v -> acc.add(BigDecimal.valueOf(v)) }
            .setScale(2, RoundingMode.HALF_UP)
            .toDouble()
}
