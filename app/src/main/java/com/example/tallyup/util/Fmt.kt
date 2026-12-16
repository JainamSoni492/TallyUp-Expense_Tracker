package com.example.tallyup.util

import java.math.BigDecimal
import java.text.NumberFormat
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAdjusters
import java.util.Locale
import kotlin.math.abs

enum class Period(val label: String) {
    DAY("Day"), WEEK("Week"), MONTH("Month"), YEAR("Year")
}

data class DateRange(val start: Long, val end: Long, val label: String)

object Fmt {
    private val zone: ZoneId get() = ZoneId.systemDefault()

    private val numberFormat: NumberFormat =
        NumberFormat.getNumberInstance(Locale.forLanguageTag("en-IN")).apply {
            minimumFractionDigits = 2
            maximumFractionDigits = 2
        }

    private val dateFormat = DateTimeFormatter.ofPattern("EEE, d MMM yyyy")

    fun money(symbol: String, value: Double): String =
        (if (value < 0) "-" else "") + symbol + numberFormat.format(abs(value))

    private val timeFormat = DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH)
    private val shortDayFormat = DateTimeFormatter.ofPattern("MMM d", Locale.ENGLISH)

    fun time(ms: Long): String =
        Instant.ofEpochMilli(ms).atZone(zone).toLocalTime().format(timeFormat)

    /** "Today", "Yesterday" or "Oct 22". */
    fun shortDay(ms: Long): String {
        val day = toLocalDate(ms)
        val today = LocalDate.now(zone)
        return when (day) {
            today -> "Today"
            today.minusDays(1) -> "Yesterday"
            else -> day.format(shortDayFormat)
        }
    }

    /** Compact amount for tight spaces: 7260 -> ₹7.26K, 25500 -> ₹25.5K. */
    fun compact(symbol: String, value: Double): String {
        val a = abs(value)
        val sign = if (value < 0) "-" else ""
        fun scaled(v: Double, suffix: String): String {
            val digits = when {
                v < 10 -> 2
                v < 100 -> 1
                else -> 0
            }
            return sign + symbol + String.format(Locale.ENGLISH, "%.${digits}f", v) + suffix
        }
        return when {
            a >= 1_000_000 -> scaled(a / 1_000_000, "M")
            a >= 1_000 -> scaled(a / 1_000, "K")
            else -> sign + symbol + String.format(Locale.ENGLISH, "%.0f", a)
        }
    }

    /** Plain text for editing an amount: 250.0 -> "250", 12.5 -> "12.5" */
    fun plain(value: Double): String = BigDecimal.valueOf(value).stripTrailingZeros().toPlainString()

    fun toLocalDate(ms: Long): LocalDate = Instant.ofEpochMilli(ms).atZone(zone).toLocalDate()

    fun date(ms: Long): String = toLocalDate(ms).format(dateFormat)

    fun iso(ms: Long): String = toLocalDate(ms).toString()

    fun dayHeader(day: LocalDate): String {
        val today = LocalDate.now(zone)
        return when (day) {
            today -> "Today"
            today.minusDays(1) -> "Yesterday"
            else -> day.format(dateFormat)
        }
    }

    /** Replace the calendar date of [ms] with a date-picker result, keeping the local time of day. */
    fun withDate(ms: Long, utcPickerMillis: Long): Long {
        val date = Instant.ofEpochMilli(utcPickerMillis).atZone(ZoneOffset.UTC).toLocalDate()
        val time = Instant.ofEpochMilli(ms).atZone(zone).toLocalTime()
        return date.atTime(time).atZone(zone).toInstant().toEpochMilli()
    }

    /** Replace the time of day of [ms], keeping its local date. */
    fun withTime(ms: Long, hour: Int, minute: Int): Long =
        toLocalDate(ms).atTime(hour, minute).atZone(zone).toInstant().toEpochMilli()

    fun hour(ms: Long): Int = Instant.ofEpochMilli(ms).atZone(zone).hour
    fun minute(ms: Long): Int = Instant.ofEpochMilli(ms).atZone(zone).minute

    /** Inclusive start day .. inclusive end day (both UTC picker millis) -> half-open local range. */
    fun rangeFromPicker(startUtc: Long, endUtc: Long): DateRange {
        val s = Instant.ofEpochMilli(startUtc).atZone(ZoneOffset.UTC).toLocalDate()
        val e = Instant.ofEpochMilli(maxOf(startUtc, endUtc)).atZone(ZoneOffset.UTC).toLocalDate()
        val full = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH)
        val short = DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH)
        val label = if (s == e) s.format(full) else s.format(short) + " – " + e.format(full)
        return DateRange(
            s.atStartOfDay(zone).toInstant().toEpochMilli(),
            e.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli(),
            label
        )
    }

    /** Material date picker works in UTC midnight millis. */
    fun toPickerMillis(ms: Long): Long =
        toLocalDate(ms).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()

    /** Picked UTC date -> local noon of that date. */
    fun fromPickerMillis(utcMillis: Long): Long =
        Instant.ofEpochMilli(utcMillis).atZone(ZoneOffset.UTC).toLocalDate()
            .atTime(12, 0).atZone(zone).toInstant().toEpochMilli()
}

object Periods {
    fun range(period: Period, offset: Int): DateRange {
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now(zone)
        val o = offset.toLong()
        val start: LocalDate
        val end: LocalDate
        val label: String
        when (period) {
            Period.DAY -> {
                start = today.plusDays(o)
                end = start.plusDays(1)
                label = when (offset) {
                    0 -> "Today"
                    -1 -> "Yesterday"
                    else -> start.format(DateTimeFormatter.ofPattern("EEE, d MMM yyyy"))
                }
            }
            Period.WEEK -> {
                start = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).plusWeeks(o)
                end = start.plusWeeks(1)
                val f = DateTimeFormatter.ofPattern("d MMM")
                label = if (offset == 0) "This week"
                else start.format(f) + " – " + end.minusDays(1).format(f)
            }
            Period.MONTH -> {
                start = today.withDayOfMonth(1).plusMonths(o)
                end = start.plusMonths(1)
                label = start.format(DateTimeFormatter.ofPattern("MMMM yyyy"))
            }
            Period.YEAR -> {
                start = today.withDayOfYear(1).plusYears(o)
                end = start.plusYears(1)
                label = start.year.toString()
            }
        }
        return DateRange(
            start.atStartOfDay(zone).toInstant().toEpochMilli(),
            end.atStartOfDay(zone).toInstant().toEpochMilli(),
            label
        )
    }

    /** Next due time for a recurring entry. */
    fun advance(ms: Long, frequency: String): Long {
        val dt = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault())
        val next = when (frequency) {
            "DAILY" -> dt.plusDays(1)
            "WEEKLY" -> dt.plusWeeks(1)
            "YEARLY" -> dt.plusYears(1)
            else -> dt.plusMonths(1)
        }
        return next.toInstant().toEpochMilli()
    }
}
