package com.shreyas.pie.core

import java.time.ZonedDateTime

/** When the evening nudge rings next. */
object ReminderTime {
    /** Today at [minuteOfDay] if that is still at least a minute away, otherwise tomorrow at that time. */
    fun next(now: ZonedDateTime, minuteOfDay: Int): ZonedDateTime {
        val m = minuteOfDay.coerceIn(0, 24 * 60 - 1)
        val today = now.toLocalDate().atTime(m / 60, m % 60).atZone(now.zone)
        return if (today.isAfter(now.plusMinutes(1))) today else today.plusDays(1)
    }

    /** 1290 -> "9:30 PM" */
    fun label(minuteOfDay: Int): String {
        val h = minuteOfDay / 60
        val m = minuteOfDay % 60
        val h12 = if (h % 12 == 0) 12 else h % 12
        return "$h12:${m.toString().padStart(2, '0')} ${if (h < 12) "AM" else "PM"}"
    }
}
