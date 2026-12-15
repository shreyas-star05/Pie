package com.shreyas.pie.core

import java.time.LocalDate

enum class Kind(val label: String) {
    EXPENSE("Expense"),
    INCOME("Income");

    companion object {
        fun of(s: String?): Kind = if (s.equals("Income", ignoreCase = true)) INCOME else EXPENSE
    }
}

/** One payment or receipt. Amounts are in paise so sums are exact. */
data class Entry(
    val id: String,
    val kind: Kind,
    val paise: Long,
    val category: String,
    val paidVia: String,
    val note: String,
    val date: LocalDate,
    /** "HH:mm", or "" when not known (for example a row typed into the Sheet without a time). */
    val time: String,
    /** When it was saved on the phone (epoch ms). */
    val loggedAt: Long,
)

/** A change waiting to reach the Sheet. The newest change for an id replaces older ones. */
data class Op(
    val seq: Long,
    val id: String,
    val delete: Boolean,
    val entry: Entry? = null,
    /** Set when the Sheet refused this change (shown to the person so they can fix or delete it). */
    val error: String? = null,
)

data class Category(val name: String, val emoji: String)

/** Everything the app keeps on the phone, saved as one JSON file. */
data class PieData(
    /** The signed-in person's email (small letters); empty when signed out. */
    val email: String = "",
    val password: String = "",
    val entries: List<Entry> = emptyList(),
    val pending: List<Op> = emptyList(),
    val nextSeq: Long = 1,
    val expenseCats: List<Category> = Defaults.EXPENSE,
    val incomeCats: List<Category> = Defaults.INCOME,
    val paidVia: List<String> = Defaults.PAID_VIA,
    /** The last "paid via" picked for expenses and for income: the next entry starts with it. */
    val lastPaidVia: Map<String, String> = emptyMap(),
    val reminderOn: Boolean = true,
    /** Minutes after midnight: 21:30 by default. */
    val reminderMinute: Int = 21 * 60 + 30,
    val lastSyncAt: Long = 0,
    val lastError: String? = null,
    /** The server refused the email or password (changed by the owner?): ask to log in again, keep everything. */
    val needsLogin: Boolean = false,
    val askedNotifications: Boolean = false,
    /** Credit cards whose bills Pie reminds you about. Reminders only: bill payments are never logged. */
    val cards: List<CardBill> = emptyList(),
    val billsPaid: List<BillPaid> = emptyList(),
    val cardReminders: Boolean = true,
) {
    val loggedIn: Boolean get() = email.isNotEmpty()

    fun cats(kind: Kind): List<Category> = if (kind == Kind.INCOME) incomeCats else expenseCats

    fun emojiFor(kind: Kind, category: String): String =
        (cats(kind).firstOrNull { it.name.equals(category, ignoreCase = true) }
            ?: Defaults.EXPENSE.firstOrNull { it.name.equals(category, ignoreCase = true) }
            ?: Defaults.INCOME.firstOrNull { it.name.equals(category, ignoreCase = true) })?.emoji ?: "🏷️"

    fun defaultPaidVia(kind: Kind): String {
        val last = lastPaidVia[kind.label]
        if (last != null && paidVia.contains(last)) return last
        val pref = if (kind == Kind.INCOME) "Bank" else "UPI"
        return if (paidVia.contains(pref)) pref else paidVia.firstOrNull() ?: ""
    }

    fun isPending(id: String): Boolean = pending.any { it.id == id }

    fun failed(id: String): String? = pending.firstOrNull { it.id == id }?.error

    fun toJson(): String = Json.write(
        mapOf(
            "v" to 1,
            "email" to email, "password" to password,
            "entries" to entries.map { Store.entry(it) },
            "pending" to pending.map { Store.op(it) },
            "nextSeq" to nextSeq,
            "expenseCats" to expenseCats.map { mapOf("name" to it.name, "emoji" to it.emoji) },
            "incomeCats" to incomeCats.map { mapOf("name" to it.name, "emoji" to it.emoji) },
            "paidVia" to paidVia,
            "lastPaidVia" to lastPaidVia,
            "reminderOn" to reminderOn, "reminderMinute" to reminderMinute,
            "lastSyncAt" to lastSyncAt, "lastError" to lastError,
            "needsLogin" to needsLogin, "askedNotifications" to askedNotifications,
            "cards" to cards.map { Bills.cardMap(it) },
            "billsPaid" to billsPaid.map { Bills.paidMap(it) },
            "cardReminders" to cardReminders,
        ),
    )

    companion object {
        fun fromJson(s: String): PieData {
            val m = Json.parseObj(s)
            fun cats(k: String, def: List<Category>): List<Category> =
                if (m[k] == null) def else m.objs(k).mapNotNull { c ->
                    val n = c.str("name")?.trim().orEmpty()
                    if (n.isEmpty()) null else Category(n, c.str("emoji")?.ifBlank { null } ?: "🏷️")
                }
            @Suppress("UNCHECKED_CAST")
            val last = (m["lastPaidVia"] as? Map<String, Any?>)?.mapNotNull { (k, v) -> (v as? String)?.let { k to it } }?.toMap() ?: emptyMap()
            return PieData(
                // files from the first build (name instead of email) start signed out
                email = m.str("email").orEmpty(),
                password = if (m.str("email").isNullOrEmpty()) "" else m.str("password").orEmpty(),
                entries = m.objs("entries").mapNotNull { Store.entryOf(it) },
                pending = m.objs("pending").mapNotNull { Store.opOf(it) },
                nextSeq = m.lng("nextSeq") ?: 1,
                expenseCats = cats("expenseCats", Defaults.EXPENSE),
                incomeCats = cats("incomeCats", Defaults.INCOME),
                paidVia = if (m["paidVia"] == null) Defaults.PAID_VIA else m.strs("paidVia"),
                lastPaidVia = last,
                reminderOn = m.bool("reminderOn") ?: true,
                reminderMinute = m.int("reminderMinute") ?: (21 * 60 + 30),
                lastSyncAt = m.lng("lastSyncAt") ?: 0,
                lastError = m.str("lastError"),
                needsLogin = m.bool("needsLogin") ?: false,
                askedNotifications = m.bool("askedNotifications") ?: false,
                cards = m.objs("cards").mapNotNull { Bills.cardOf(it) },
                billsPaid = m.objs("billsPaid").mapNotNull { Bills.paidOf(it) },
                cardReminders = m.bool("cardReminders") ?: true,
            )
        }
    }
}

/** How entries and queued changes are written in the phone's file. */
object Store {
    fun entry(e: Entry): Map<String, Any?> = mapOf(
        "id" to e.id, "kind" to e.kind.label, "paise" to e.paise, "category" to e.category,
        "paidVia" to e.paidVia, "note" to e.note, "date" to e.date.toString(), "time" to e.time, "loggedAt" to e.loggedAt,
    )

    fun entryOf(m: JMap): Entry? = runCatching {
        Entry(
            id = m.str("id")!!,
            kind = Kind.of(m.str("kind")),
            paise = m.lng("paise")!!,
            category = m.str("category").orEmpty(),
            paidVia = m.str("paidVia").orEmpty(),
            note = m.str("note").orEmpty(),
            date = LocalDate.parse(m.str("date")!!),
            time = m.str("time").orEmpty(),
            loggedAt = m.lng("loggedAt") ?: 0,
        )
    }.getOrNull()

    fun op(o: Op): Map<String, Any?> = mapOf(
        "seq" to o.seq, "id" to o.id, "delete" to o.delete, "entry" to o.entry?.let { entry(it) }, "error" to o.error,
    )

    fun opOf(m: JMap): Op? = runCatching {
        val delete = m.bool("delete") ?: false
        val e = m.obj("entry")?.let { entryOf(it) }
        if (!delete && e == null) null
        else Op(seq = m.lng("seq") ?: 0, id = m.str("id")!!, delete = delete, entry = e, error = m.str("error"))
    }.getOrNull()
}
