package com.shreyas.pie.core

import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit

/**
 * A credit card whose bill Pie reminds you about. Only reminders: paying a card bill is never logged
 * as spending (the purchases already are), so nothing is counted twice.
 */
data class CardBill(
    val id: String,
    val name: String,
    /** Day of the month the statement is made, 1 to 31 (a short month uses its last day). */
    val billDay: Int,
    /** Day of the month the payment is due, 1 to 31. A day after the bill day is the same month, otherwise the next. */
    val dueDay: Int,
)

/** You ticked one bill as paid, with the amount if you noted it. Nothing is worked out from it. */
data class BillPaid(
    val cardId: String,
    /** The due date of the bill that was paid: one tick per card per cycle. */
    val due: LocalDate,
    val paidOn: LocalDate,
    val paise: Long?,
    val note: String,
)

enum class BillState { PAID, OPEN, SOON, TODAY, OVERDUE }

/** Where one card's current bill stands today. */
data class BillStatus(
    val card: CardBill,
    val statement: LocalDate,
    val due: LocalDate,
    val state: BillState,
    val paid: BillPaid?,
    /** Days from today to the due date: negative once it has passed. */
    val daysLeft: Long,
    /** When the next statement comes. */
    val nextStatement: LocalDate,
) {
    val needsYou: Boolean get() = state == BillState.SOON || state == BillState.TODAY || state == BillState.OVERDUE
}

object Bills {
    /** "Due soon" starts this many days before the due date. */
    const val SOON_DAYS = 3
    const val NAME_MAX = 30

    fun dayIn(month: YearMonth, day: Int): LocalDate = month.atDay(day.coerceIn(1, month.lengthOfMonth()))

    /** The statement made in [month]. */
    fun statementIn(card: CardBill, month: YearMonth): LocalDate = dayIn(month, card.billDay)

    /** The due date of the statement made on [statement]. */
    fun dueFor(card: CardBill, statement: LocalDate): LocalDate {
        val month = YearMonth.from(statement)
        return if (card.dueDay > card.billDay) dayIn(month, card.dueDay) else dayIn(month.plusMonths(1), card.dueDay)
    }

    /** The latest statement on or before [today]. */
    fun lastStatement(card: CardBill, today: LocalDate): LocalDate {
        val thisMonth = statementIn(card, YearMonth.from(today))
        return if (!thisMonth.isAfter(today)) thisMonth else statementIn(card, YearMonth.from(today).minusMonths(1))
    }

    /**
     * The bill to show today: the one from the latest statement. It stays overdue, if unpaid, until the
     * next statement replaces it. A tick for that bill's due date makes it paid.
     */
    fun status(card: CardBill, paid: List<BillPaid>, today: LocalDate): BillStatus {
        val statement = lastStatement(card, today)
        val due = dueFor(card, statement)
        val tick = paid.lastOrNull { it.cardId == card.id && it.due == due }
        val left = ChronoUnit.DAYS.between(today, due)
        val state = when {
            tick != null -> BillState.PAID
            left < 0 -> BillState.OVERDUE
            left == 0L -> BillState.TODAY
            left <= SOON_DAYS -> BillState.SOON
            else -> BillState.OPEN
        }
        val next = statementIn(card, YearMonth.from(statement).plusMonths(1))
        return BillStatus(card, statement, due, state, tick, left, next)
    }

    fun statuses(cards: List<CardBill>, paid: List<BillPaid>, today: LocalDate): List<BillStatus> =
        cards.map { status(it, paid, today) }

    /**
     * The days Pie nudges, while the bill is unpaid: the statement day, [SOON_DAYS] before the due date,
     * the due date, and the day after. At most four nudges a bill.
     */
    fun nudgeToday(s: BillStatus, today: LocalDate): Boolean =
        s.state != BillState.PAID && (today == s.statement || s.daysLeft == SOON_DAYS.toLong() || s.daysLeft == 0L || s.daysLeft == -1L)

    /** One line for the nudge, such as "Axis MY Zone: due today". */
    fun line(s: BillStatus): String = s.card.name + ": " + when {
        s.state == BillState.OVERDUE -> "was due ${s.due.dayOfMonth} ${month(s.due)}"
        s.daysLeft == 0L -> "due today"
        s.daysLeft == 1L -> "due tomorrow"
        else -> "due ${s.due.dayOfMonth} ${month(s.due)}, in ${s.daysLeft} days"
    }

    private fun month(d: LocalDate): String = d.month.name.take(3).lowercase().replaceFirstChar { it.uppercase() }

    /** "1st", "2nd", "23rd", "31st". */
    fun ordinal(day: Int): String {
        val suffix = if (day % 100 in 11..13) "th" else when (day % 10) {
            1 -> "st"
            2 -> "nd"
            3 -> "rd"
            else -> "th"
        }
        return "$day$suffix"
    }

    /** Checks a new or edited card. Returns a plain reason, or null when it's fine. */
    fun problem(name: String, billDay: Int?, dueDay: Int?, others: List<CardBill>, editingId: String? = null): String? = when {
        name.isBlank() -> "Give the card a name."
        name.trim().length > NAME_MAX -> "Keep the name under $NAME_MAX letters."
        others.any { it.id != editingId && it.name.equals(name.trim(), ignoreCase = true) } -> "You already have a card with that name."
        billDay == null || billDay !in 1..31 -> "The statement day is a date from 1 to 31."
        dueDay == null || dueDay !in 1..31 -> "The due day is a date from 1 to 31."
        else -> null
    }

    /** Keeps ticks for cards that still exist, newest 120 at most. */
    fun tidy(paid: List<BillPaid>, cards: List<CardBill>): List<BillPaid> {
        val ids = cards.map { it.id }.toSet()
        return paid.filter { it.cardId in ids }.sortedBy { it.due }.takeLast(120)
    }

    fun cardMap(c: CardBill): Map<String, Any?> = mapOf("id" to c.id, "name" to c.name, "billDay" to c.billDay, "dueDay" to c.dueDay)

    fun cardOf(m: JMap): CardBill? = runCatching {
        CardBill(m.str("id")!!, m.str("name")!!, m.int("billDay")!!.coerceIn(1, 31), m.int("dueDay")!!.coerceIn(1, 31))
    }.getOrNull()

    fun paidMap(p: BillPaid): Map<String, Any?> = mapOf(
        "cardId" to p.cardId, "due" to p.due.toString(), "paidOn" to p.paidOn.toString(), "paise" to p.paise, "note" to p.note,
    )

    fun paidOf(m: JMap): BillPaid? = runCatching {
        BillPaid(m.str("cardId")!!, LocalDate.parse(m.str("due")!!), LocalDate.parse(m.str("paidOn")!!), m.lng("paise"), m.str("note").orEmpty())
    }.getOrNull()
}
