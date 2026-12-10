package com.shreyas.pie.core

import java.time.LocalDate

/** What goes to and comes back from the Sheet script (apps-script/Code.gs). */
object Sheet {
    /** The columns of each person's tab. Keep in step with COLUMNS in Code.gs (a test checks this). */
    val COLUMNS = listOf("Date", "Time", "Type", "Amount", "Category", "Paid via", "Note", "Person", "Logged at", "ID")

    fun entry(e: Entry): Map<String, Any?> = mapOf(
        "id" to e.id,
        "date" to e.date.toString(),
        "time" to e.time,
        "type" to e.kind.label,
        "amount" to Money.rupees(e.paise),
        "category" to e.category,
        "paidVia" to e.paidVia,
        "note" to e.note,
        "loggedAt" to e.loggedAt,
    )

    fun op(o: Op): Map<String, Any?> =
        if (o.delete || o.entry == null) mapOf("op" to "delete", "id" to o.id)
        else mapOf("op" to "save", "id" to o.id, "entry" to entry(o.entry))

    /** An entry the Sheet sent back, or null if it cannot be read. */
    fun entryOf(m: JMap): Entry? = runCatching {
        val amount = m.dbl("amount") ?: return null
        val paise = Money.paise(amount)
        if (paise <= 0) return null
        Entry(
            id = m.str("id")?.takeIf { it.isNotBlank() } ?: return null,
            kind = Kind.of(m.str("type")),
            paise = paise,
            category = m.str("category")?.ifBlank { null } ?: "Other",
            paidVia = m.str("paidVia").orEmpty(),
            note = m.str("note").orEmpty(),
            date = LocalDate.parse(m.str("date") ?: return null),
            time = m.str("time").orEmpty(),
            loggedAt = m.lng("loggedAt") ?: 0,
        )
    }.getOrNull()

    /** What the Sheet says when it would not take the name or password: the app asks to log in again. */
    val AUTH_CODES = setOf("no_user", "bad_password")
}
