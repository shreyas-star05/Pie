package com.shreyas.pie.core

import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Email addresses: what counts as one, and the friendly name taken from it. */
object Emails {
    /** Small letters, no spaces. */
    fun clean(raw: String): String = raw.filterNot { it.isWhitespace() }.lowercase()

    /** Same rule as the server: name@place.tld, and none of / : ? * [ ] ' (the email also names a tab). */
    fun valid(email: String): Boolean =
        email.length in 6..80 &&
            Regex("^[^\\s@]+@[^\\s@]+\\.[^\\s@]{2,}$").matches(email) &&
            email.none { it in "[]*?/\\:'\"!,;<>()" }

    /** "shreyas.jadhav99@gmail.com" -> "Shreyas" (for "Hi, Shreyas"). */
    fun firstName(email: String): String {
        val local = email.substringBefore("@")
        val word = local.split('.', '_', '-', '+').firstOrNull { w -> w.any { it.isLetter() } }?.filter { it.isLetter() }.orEmpty()
        return if (word.isEmpty()) local else word.replaceFirstChar { it.uppercaseChar() }
    }
}

/** The words the screens show, kept here so they can be checked. */
object Labels {
    private val DAY = DateTimeFormatter.ofPattern("EEE, d MMM", Locale.ENGLISH)
    private val DAY_YEAR = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH)
    private val MONTH = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.ENGLISH)

    fun day(date: LocalDate, today: LocalDate): String = when {
        date == today -> "Today"
        date == today.minusDays(1) -> "Yesterday"
        date.year == today.year -> date.format(DAY)
        else -> date.format(DAY_YEAR)
    }

    /** "06:40" -> "6:40 AM"; blank stays blank. */
    fun time(hhmm: String): String {
        val p = hhmm.split(":")
        val h = p.getOrNull(0)?.toIntOrNull() ?: return ""
        val m = p.getOrNull(1)?.toIntOrNull() ?: return ""
        return ReminderTime.label(h * 60 + m)
    }

    fun month(ym: YearMonth): String = ym.format(MONTH)

    /** What the big button says: it reads back exactly what will be saved. */
    fun saveButton(kind: Kind, paise: Long?, category: String?, editing: Boolean, paidVia: String = ""): String {
        val via = if (paidVia.isBlank()) "" else " · $paidVia"
        return when {
            paise == null -> "Type the amount"
            paise <= 0 -> "Amount must be more than ₹0"
            paise > Expr.MAX_PAISE -> "That amount is too big"
            category == null -> if (kind == Kind.INCOME) "Pick where it came from" else "Pick a category"
            editing -> "Save changes · ${Money.format(paise)} · $category$via"
            else -> "Save ${Money.format(paise)} · $category$via"
        }
    }

    fun canSave(paise: Long?, category: String?): Boolean =
        paise != null && paise > 0 && paise <= Expr.MAX_PAISE && category != null

    /** "Saved ₹1,250 · Groceries · UPI" */
    fun saved(e: Entry): String = listOf("Saved ${Money.format(e.paise)}", e.category, e.paidVia).filter { it.isNotBlank() }.joinToString(" · ")

    /** The small line under an entry in History. */
    fun detail(e: Entry): String = listOf(e.paidVia, time(e.time), e.note).filter { it.isNotBlank() }.joinToString(" · ")

    /** "Today: spent ₹1,250 in 3 entries" */
    fun today(entries: List<Entry>, today: LocalDate): String {
        val list = entries.filter { it.date == today }
        if (list.isEmpty()) return "Nothing logged today yet"
        val spent = list.filter { it.kind == Kind.EXPENSE }.sumOf { it.paise }
        val n = list.size
        return "Today: spent ${Money.format(spent)} · $n ${if (n == 1) "entry" else "entries"}"
    }
}
