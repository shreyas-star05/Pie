package com.shreyas.pie.core

import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

data class Totals(val spent: Long, val received: Long) {
    val balance: Long get() = received - spent
}

data class DayGroup(val date: LocalDate, val entries: List<Entry>, val totals: Totals)

object Stats {
    val NEWEST_FIRST: Comparator<Entry> = compareByDescending<Entry> { it.date }
        .thenByDescending { it.time }
        .thenByDescending { it.loggedAt }
        .thenBy { it.id }

    fun month(entries: List<Entry>, ym: YearMonth): List<Entry> =
        entries.filter { YearMonth.from(it.date) == ym }.sortedWith(NEWEST_FIRST)

    fun totals(entries: List<Entry>): Totals = Totals(
        spent = entries.filter { it.kind == Kind.EXPENSE }.sumOf { it.paise },
        received = entries.filter { it.kind == Kind.INCOME }.sumOf { it.paise },
    )

    fun days(entries: List<Entry>): List<DayGroup> =
        entries.sortedWith(NEWEST_FIRST).groupBy { it.date }.map { (d, list) -> DayGroup(d, list, totals(list)) }

    /**
     * The same amount and category saved a moment ago: probably a double tap, so the app asks first.
     * [windowMs] is how recent counts as "a moment ago".
     */
    fun recentTwin(entries: List<Entry>, kind: Kind, paise: Long, category: String, date: LocalDate, now: Long, windowMs: Long = 3 * 60_000L): Entry? =
        entries.firstOrNull {
            it.kind == kind && it.paise == paise && it.category.equals(category, ignoreCase = true) &&
                it.date == date && now - it.loggedAt in 0..windowMs
        }

    /** Something was logged for [day] or on [day]: the evening reminder then stays quiet. */
    fun loggedOn(entries: List<Entry>, day: LocalDate, zone: ZoneId): Boolean =
        entries.any { it.date == day || (it.loggedAt > 0 && Instant.ofEpochMilli(it.loggedAt).atZone(zone).toLocalDate() == day) }

    /** Months that have entries, newest first, always including [current]. */
    fun months(entries: List<Entry>, current: YearMonth): List<YearMonth> =
        (entries.map { YearMonth.from(it.date) } + current).distinct().sortedDescending()
}

/** An amount this big gets a "Is this right?" check before saving: ₹10,000 or more. */
const val BIG_AMOUNT_PAISE = 10_000_00L
