package com.shreyas.pie.core

import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

/**
 * Checks for the core. Plain functions so they run both under JUnit (CoreTest, on GitHub) and with a bare
 * Kotlin compiler (LocalChecks.main), which is how they are run before pushing.
 */
object CoreChecks {
    private fun eq(actual: Any?, expected: Any?, what: String) {
        if (actual != expected) throw AssertionError("$what: expected <$expected> but was <$actual>")
    }
    private fun yes(cond: Boolean, what: String) { if (!cond) throw AssertionError(what) }

    private fun typed(vararg keys: String): Expr = keys.fold(Expr()) { e, k -> e.press(k) }
    private fun digits(s: String): Expr = s.fold(Expr()) { e, c -> e.press(c.toString()) }

    private val day = LocalDate.of(2026, 12, 10)
    private fun e(id: String, paise: Long = 125000, date: LocalDate = day, kind: Kind = Kind.EXPENSE, cat: String = "Groceries", time: String = "06:40", at: Long = 1_000L) =
        Entry(id, kind, paise, cat, "UPI", "", date, time, at)

    val all: List<Pair<String, () -> Unit>> = listOf(
        "Indian digit grouping" to {
            eq(Money.group(0), "0", "0"); eq(Money.group(999), "999", "999"); eq(Money.group(1000), "1,000", "1000")
            eq(Money.group(100000), "1,00,000", "1 lakh"); eq(Money.group(1250000), "12,50,000", "12.5 lakh")
            eq(Money.group(123456789), "12,34,56,789", "12 crore")
        },
        "rupee formatting shows paise only when there are some" to {
            eq(Money.format(125000), "₹1,250", "1250"); eq(Money.format(1250), "₹12.50", "12.50")
            eq(Money.format(5), "₹0.05", "5 paise"); eq(Money.format(-125000), "−₹1,250", "minus")
            eq(Money.format(125000, symbol = false), "1,250", "no symbol")
            eq(Money.paise(1250.5), 125050L, "to paise"); eq(Money.paise(0.1 + 0.2), 30L, "float noise rounds away")
        },
        "amounts in words, Indian system" to {
            eq(Money.words(125000), "One thousand two hundred fifty rupees", "1250")
            eq(Money.words(100), "One rupee", "1 rupee"); eq(Money.words(1), "One paisa", "1 paisa")
            eq(Money.words(1250), "Twelve rupees and fifty paise", "12.50")
            eq(Money.words(12_50_000_00L), "Twelve lakh fifty thousand rupees", "12.5 lakh")
            eq(Money.words(1_00_00_000_00L), "One crore rupees", "1 crore")
            eq(Money.words(99_99_99_999_00L), "Ninety-nine crore ninety-nine lakh ninety-nine thousand nine hundred ninety-nine rupees", "max")
            eq(Money.words(21_00L), "Twenty-one rupees", "hyphen"); eq(Money.words(1_05_00L), "One hundred five rupees", "105")
            eq(Money.words(0), "", "zero is blank"); eq(Money.words(-5), "", "negative is blank")
        },
        "keypad: plain amounts" to {
            eq(digits("1250").paise(), 125000L, "1250"); eq(digits("1250").display(), "1,250", "display 1250")
            eq(digits("05").text, "5", "no leading zero"); eq(digits("0").paise(), 0L, "zero")
            eq(typed(".").text, "0.", "dot first"); eq(typed("1", ".", "5", "5", "5").text, "1.55", "two decimals max")
            eq(typed("1", ".", ".").text, "1.", "one dot"); eq(typed("1", ".", "5").paise(), 150L, "1.5")
            eq(Expr().paise(), null, "nothing typed"); eq(typed("00").text, "", "00 on empty")
            eq(typed("5", "00").text, "500", "00 after 5"); eq(typed("0", "00").text, "0", "00 after 0")
            eq(digits("1234567890").text, "123456789", "9 digits max")
            eq(typed("1", "2", Expr.BACK).text, "1", "back"); eq(typed("1", "2", Expr.CLEAR).text, "", "clear")
            eq(typed("x").text, "", "unknown key")
        },
        "keypad: adding up a bill" to {
            val sum = typed("1", "2", "0", "+", "4", "5")
            eq(sum.paise(), 16500L, "120+45"); eq(sum.display(), "120 + 45", "display"); yes(sum.hasOperator, "has operator")
            eq(typed("+").text, "", "no leading +"); eq(typed("1", "+", "-").text, "1-", "operator replaced")
            eq(typed("1", "+").paise(), 100L, "trailing + ignored"); eq(typed("1", ".", "+").text, "1+", "dangling dot dropped")
            eq(typed("1", "0", "-", "2", "0").paise(), -1000L, "can go below zero (Save stays off)")
            eq(typed("1", "2", "0", "0", "+", "1", "0", "0", "0", "0", "0").display(), "1,200 + 1,00,000", "grouped terms")
            eq(typed("1", "-", "5").display(), "1 − 5", "real minus sign")
        },
        "keypad text for an amount being edited" to {
            eq(Expr.of(125050).text, "1250.5", "1250.50"); eq(Expr.of(125000).text, "1250", "1250"); eq(Expr.of(1205).text, "12.05", "12.05")
            eq(Expr.of(0).text, "", "zero"); eq(Expr.of(125050).paise(), 125050L, "round trip")
        },
        "phone file round trip" to {
            val d = PieData(
                email = "shreyas@gmail.com", password = "0123",
                entries = listOf(e("a"), e("b", 50_000_50, kind = Kind.INCOME, cat = "Salary").copy(note = "Dec \"bonus\"\nline")),
                pending = listOf(Op(3, "b", false, e("b")), Op(4, "z", true, error = "bad date")), nextSeq = 5,
                expenseCats = Defaults.EXPENSE + Category("Chai", "☕"), paidVia = listOf("UPI", "Octane card"),
                lastPaidVia = mapOf("Expense" to "Octane card"), reminderOn = false, reminderMinute = 20 * 60, lastSyncAt = 99,
                lastError = "offline", needsLogin = true, askedNotifications = true,
            )
            eq(PieData.fromJson(d.toJson()), d, "same after saving and loading")
            eq(PieData.fromJson("{}"), PieData(), "empty file gives defaults")
            val old = PieData.fromJson("{\"url\":\"https://x/exec\",\"name\":\"Shreyas\",\"password\":\"0123\"}")
            yes(!old.loggedIn && old.password.isEmpty(), "a first-build file (name, no email) starts signed out")
        },
        "what is sent to the Sheet comes back the same" to {
            val x = e("w", 125050).copy(note = "for Piyu", time = "21:05", loggedAt = 1_765_000_000_000L)
            val back = Sheet.entryOf(Json.parseObj(Json.write(Sheet.entry(x))))
            eq(back, x, "wire round trip")
            eq(Json.write(Sheet.op(Op(1, "w", true))), "{\"op\":\"delete\",\"id\":\"w\"}", "delete op")
            eq(Sheet.entryOf(mapOf("id" to "q", "date" to "2026-12-10", "amount" to 0.0)), null, "zero amount refused")
            eq(Sheet.entryOf(mapOf("id" to "q", "date" to "10/12/2026", "amount" to 5.0)), null, "bad date refused")
            eq(Sheet.entryOf(mapOf("id" to "q", "date" to "2026-12-10", "amount" to 5L))?.category, "Other", "blank category")
        },
        "queue: newest change for an entry wins" to {
            var d = PieData()
            d = Sync.save(d, e("a")); d = Sync.save(d, e("b")); d = Sync.save(d, e("a", 130000))
            eq(d.pending.map { it.id }, listOf("b", "a"), "one change per entry")
            eq(d.pending.last().entry?.paise, 130000L, "the edit is what goes")
            eq(d.entries.first { it.id == "a" }.paise, 130000L, "phone shows the edit")
            yes(d.pending.map { it.seq } == listOf(2L, 3L), "seqs grow: ${d.pending.map { it.seq }}")
            d = Sync.delete(d, "b")
            eq(d.pending.map { it.id to it.delete }, listOf("a" to false, "b" to true), "delete replaces the save")
            eq(d.entries.map { it.id }, listOf("a"), "gone from the phone at once")
        },
        "merge: the Sheet is the truth, queued changes stay on top" to {
            val from = Sync.windowStart(day)
            eq(from, LocalDate.of(2025, 11, 1), "window start")
            var d = PieData(entries = listOf(e("old", date = LocalDate.of(2025, 1, 5)), e("gone"), e("kept")))
            d = Sync.save(d, e("new1"))
            val sent = d.pending
            d = Sync.save(d, e("new2"))                 // typed while the sync was running
            d = d.copy(needsLogin = true, lastError = "x")
            val server = listOf(e("kept", 999), e("new1"), e("fromSheet", 4200, time = "23:00"))
            val m = Sync.merge(d, sent, server, from, emptyMap(), now = 77)
            eq(m.entries.map { it.id }.toSet(), setOf("old", "kept", "new1", "fromSheet", "new2"), "ids after merge")
            eq(m.entries.first { it.id == "kept" }.paise, 999L, "edit made in the Sheet shows")
            eq(m.pending.map { it.id }, listOf("new2"), "only the unsent change stays queued")
            eq(m.lastSyncAt, 77L, "sync time"); eq(m.needsLogin, false, "login ok"); eq(m.lastError, null, "error cleared")
            eq(m.entries.first().id, "fromSheet", "newest first")
        },
        "merge: refused changes stay queued with the reason" to {
            var d = Sync.save(PieData(), e("bad")); d = Sync.save(d, e("good"))
            val m = Sync.merge(d, d.pending, listOf(e("good")), Sync.windowStart(day), mapOf("bad" to "bad amount: 0"), now = 1)
            eq(m.pending.map { it.id to it.error }, listOf("bad" to "bad amount: 0"), "kept with reason")
            yes(m.entries.any { it.id == "bad" }, "still on the phone")
            yes(Sync.refusedMessage(m)!!.contains("bad amount"), "message")
            eq(Sync.refusedMessage(d), null, "no message when nothing refused")
            eq(m.failed("bad"), "bad amount: 0", "failed lookup")
        },
        "merge: a delete queued during the sync wins over what the Sheet sent" to {
            var d = Sync.save(PieData(), e("a"))
            val sent = d.pending
            d = Sync.delete(d, "a")
            val m = Sync.merge(d, sent, listOf(e("a")), Sync.windowStart(day), emptyMap(), 1)
            eq(m.entries.map { it.id }, emptyList<String>(), "stays deleted"); eq(m.pending.single().delete, true, "delete still queued")
        },
        "month totals and days" to {
            val list = listOf(
                e("x1", 10000, LocalDate.of(2026, 12, 9), time = "09:00"), e("x2", 25000, LocalDate.of(2026, 12, 10), time = "08:00"),
                e("x3", 5_000_000, LocalDate.of(2026, 12, 10), Kind.INCOME, "Salary", time = "10:00"), e("x4", 777, LocalDate.of(2026, 11, 30)),
            )
            val dec = Stats.month(list, YearMonth.of(2026, 12))
            eq(dec.map { it.id }, listOf("x3", "x2", "x1"), "December, newest first")
            val t = Stats.totals(dec)
            eq(t.spent, 35000L, "spent"); eq(t.received, 5_000_000L, "received"); eq(t.balance, 4_965_000L, "balance")
            val days = Stats.days(dec)
            eq(days.map { it.date.dayOfMonth }, listOf(10, 9), "days newest first"); eq(days[0].totals.spent, 25000L, "day spent")
            eq(Stats.months(list, YearMonth.of(2027, 1)), listOf(YearMonth.of(2027, 1), YearMonth.of(2026, 12), YearMonth.of(2026, 11)), "months")
        },
        "double-tap guard" to {
            val list = listOf(e("t", 25000, at = 1_000_000L))
            yes(Stats.recentTwin(list, Kind.EXPENSE, 25000, "groceries", day, now = 1_000_000L + 60_000) != null, "a minute later")
            eq(Stats.recentTwin(list, Kind.EXPENSE, 25000, "Groceries", day, now = 1_000_000L + 4 * 60_000), null, "4 minutes later")
            eq(Stats.recentTwin(list, Kind.EXPENSE, 26000, "Groceries", day, now = 1_000_000L), null, "other amount")
            eq(Stats.recentTwin(list, Kind.INCOME, 25000, "Groceries", day, now = 1_000_000L), null, "other type")
        },
        "reminder: was anything logged today" to {
            val zone = ZoneId.of("Asia/Kolkata")
            val atNoonToday = day.atTime(12, 0).atZone(zone).toInstant().toEpochMilli()
            yes(Stats.loggedOn(listOf(e("a", date = day.minusDays(3), at = atNoonToday)), day, zone), "logged today for an older day")
            yes(Stats.loggedOn(listOf(e("a", date = day, at = 0)), day, zone), "entry dated today")
            yes(!Stats.loggedOn(listOf(e("a", date = day.minusDays(1), at = atNoonToday - 86_400_000L)), day, zone), "only yesterday")
        },
        "reminder time" to {
            val zone = ZoneId.of("Asia/Kolkata")
            val morning = day.atTime(6, 40).atZone(zone)
            eq(ReminderTime.next(morning, 21 * 60 + 30).toLocalDateTime().toString(), "2026-12-10T21:30", "later today")
            val late = day.atTime(22, 0).atZone(zone)
            eq(ReminderTime.next(late, 21 * 60 + 30).toLocalDateTime().toString(), "2026-12-11T21:30", "tomorrow")
            eq(ReminderTime.next(day.atTime(21, 30).atZone(zone), 21 * 60 + 30).toLocalDate(), day.plusDays(1), "not the same minute")
            eq(ReminderTime.label(21 * 60 + 30), "9:30 PM", "label pm"); eq(ReminderTime.label(0), "12:00 AM", "midnight")
            eq(ReminderTime.label(12 * 60 + 5), "12:05 PM", "noon")
        },
        "screen words" to {
            eq(Labels.day(day, day), "Today", "today"); eq(Labels.day(day.minusDays(1), day), "Yesterday", "yesterday")
            eq(Labels.day(LocalDate.of(2026, 12, 7), day), "Mon, 7 Dec", "this year"); eq(Labels.day(LocalDate.of(2025, 12, 7), day), "7 Dec 2025", "last year")
            eq(Labels.time("06:40"), "6:40 AM", "time"); eq(Labels.time(""), "", "no time"); eq(Labels.time("21:05"), "9:05 PM", "pm")
            eq(Labels.month(YearMonth.of(2026, 12)), "December 2026", "month")
            eq(Labels.saveButton(Kind.EXPENSE, null, null, false), "Type the amount", "empty")
            eq(Labels.saveButton(Kind.EXPENSE, -100, "Milk", false), "Amount must be more than ₹0", "negative")
            eq(Labels.saveButton(Kind.EXPENSE, 125000, null, false), "Pick a category", "no category")
            eq(Labels.saveButton(Kind.INCOME, 125000, null, false), "Pick where it came from", "no income category")
            eq(Labels.saveButton(Kind.EXPENSE, 125000, "Groceries", false), "Save ₹1,250 · Groceries", "ready")
            eq(Labels.saveButton(Kind.EXPENSE, 130000, "Groceries", true), "Save changes · ₹1,300 · Groceries", "edit")
            eq(Labels.saveButton(Kind.EXPENSE, 125000, "Groceries", false, "UPI"), "Save ₹1,250 · Groceries · UPI", "reads back paid via")
            eq(Labels.saveButton(Kind.EXPENSE, 125000, null, false, "UPI"), "Pick a category", "paid via not shown until ready")
            yes(Labels.canSave(125000, "Milk") && !Labels.canSave(0, "Milk") && !Labels.canSave(5, null), "canSave")
            eq(Labels.saved(e("s")), "Saved ₹1,250 · Groceries · UPI", "saved")
            eq(Labels.detail(e("s").copy(note = "DMart")), "UPI · 6:40 AM · DMart", "detail")
            eq(Labels.today(listOf(e("a"), e("b", 5000), e("c", 100, day.minusDays(1))), day), "Today: spent ₹1,300 · 2 entries", "today line")
            eq(Labels.today(emptyList(), day), "Nothing logged today yet", "nothing today")
        },
        "emails" to {
            eq(Emails.clean(" Vandana.Jadhav@Gmail.COM "), "vandana.jadhav@gmail.com", "clean")
            for (ok in listOf("a@b.co", "shreyas@gmail.com", "x.y+pie@company.co.in")) yes(Emails.valid(ok), "valid $ok")
            for (bad in listOf("shreyas", "a@b", "@gmail.com", "mom/dad@x.com", "o'brien@x.com", "a[b@x.com", "x".repeat(80) + "@g.com", ""))
                yes(!Emails.valid(bad), "invalid $bad")
            eq(Emails.firstName("shreyas.jadhav99@gmail.com"), "Shreyas", "first name")
            eq(Emails.firstName("piyu_j@gmail.com"), "Piyu", "underscore")
            eq(Emails.firstName("99acres@gmail.com"), "Acres", "letters only")
            eq(Emails.firstName("1234@gmail.com"), "1234", "no letters")
            eq(PieData(email = "a@b.co").loggedIn, true, "signed in"); eq(PieData().loggedIn, false, "signed out")
        },
        "defaults" to {
            eq(Defaults.EXPENSE.map { it.name.lowercase() }.distinct().size, Defaults.EXPENSE.size, "unique expense names")
            eq(Defaults.INCOME.map { it.name.lowercase() }.distinct().size, Defaults.INCOME.size, "unique income names")
            eq(PieData().defaultPaidVia(Kind.EXPENSE), "UPI", "expenses start on UPI")
            eq(PieData().defaultPaidVia(Kind.INCOME), "Bank", "income starts on Bank")
            eq(PieData(lastPaidVia = mapOf("Expense" to "Cash")).defaultPaidVia(Kind.EXPENSE), "Cash", "remembers the last one")
            eq(PieData(lastPaidVia = mapOf("Expense" to "Gone")).defaultPaidVia(Kind.EXPENSE), "UPI", "a removed option is not used")
            eq(PieData().emojiFor(Kind.EXPENSE, "milk"), "🥛", "emoji lookup"); eq(PieData().emojiFor(Kind.EXPENSE, "Zzz"), "🏷️", "unknown")
            eq(Kind.of("income"), Kind.INCOME, "kind"); eq(Kind.of(null), Kind.EXPENSE, "kind default")
        },
        "card bills: due dates follow the statement day" to {
            val nextMonth = CardBill("a", "Axis MY Zone", billDay = 25, dueDay = 13)
            eq(Bills.dueFor(nextMonth, LocalDate.of(2026, 12, 25)), LocalDate.of(2027, 1, 13), "due next month")
            val sameMonth = CardBill("b", "Octane", billDay = 1, dueDay = 20)
            eq(Bills.dueFor(sameMonth, LocalDate.of(2027, 2, 1)), LocalDate.of(2027, 2, 20), "due the same month")
            val endOfMonth = CardBill("c", "Privilege", billDay = 31, dueDay = 18)
            eq(Bills.statementIn(endOfMonth, YearMonth.of(2027, 2)), LocalDate.of(2027, 2, 28), "short month uses its last day")
            eq(Bills.dueFor(endOfMonth, LocalDate.of(2027, 2, 28)), LocalDate.of(2027, 3, 18), "then due next month")
            eq(Bills.lastStatement(nextMonth, LocalDate.of(2027, 1, 5)), LocalDate.of(2026, 12, 25), "latest statement")
            eq(Bills.lastStatement(nextMonth, LocalDate.of(2027, 1, 25)), LocalDate.of(2027, 1, 25), "statement day itself")
            eq(Bills.ordinal(1), "1st", "1st"); eq(Bills.ordinal(22), "22nd", "22nd"); eq(Bills.ordinal(13), "13th", "13th"); eq(Bills.ordinal(23), "23rd", "23rd")
        },
        "card bills: status, ticks and nudges" to {
            val card = CardBill("a", "Axis MY Zone", billDay = 25, dueDay = 13)
            fun at(d: Int, m: Int = 1, paid: List<BillPaid> = emptyList()) = Bills.status(card, paid, LocalDate.of(2027, m, d))
            eq(at(1).state, BillState.OPEN, "statement out, plenty of time")
            eq(at(10).state, BillState.SOON, "3 days before"); eq(at(10).daysLeft, 3L, "days left")
            eq(at(13).state, BillState.TODAY, "due today"); eq(at(14).state, BillState.OVERDUE, "overdue")
            eq(at(24).state, BillState.OVERDUE, "stays overdue until the next statement")
            eq(at(25).due, LocalDate.of(2027, 2, 13), "next statement starts the next bill")
            val tick = BillPaid("a", LocalDate.of(2027, 1, 13), LocalDate.of(2027, 1, 2), 1234500, "")
            eq(at(10, paid = listOf(tick)).state, BillState.PAID, "ticked")
            eq(at(26, paid = listOf(tick)).state, BillState.OPEN, "a tick covers only its own bill")
            yes(Bills.nudgeToday(at(10), LocalDate.of(2027, 1, 10)), "nudge 3 days before")
            yes(Bills.nudgeToday(at(13), LocalDate.of(2027, 1, 13)), "nudge on the due day")
            yes(Bills.nudgeToday(at(14), LocalDate.of(2027, 1, 14)), "nudge the day after")
            yes(!Bills.nudgeToday(at(15), LocalDate.of(2027, 1, 15)), "then quiet")
            yes(!Bills.nudgeToday(at(11), LocalDate.of(2027, 1, 11)), "quiet between nudges")
            yes(Bills.nudgeToday(Bills.status(card, emptyList(), LocalDate.of(2026, 12, 25)), LocalDate.of(2026, 12, 25)), "nudge on the statement day")
            yes(!Bills.nudgeToday(at(13, paid = listOf(tick)), LocalDate.of(2027, 1, 13)), "no nudge once ticked")
            eq(Bills.line(at(13)), "Axis MY Zone: due today", "line today"); eq(Bills.line(at(12)), "Axis MY Zone: due tomorrow", "line tomorrow")
            eq(Bills.line(at(10)), "Axis MY Zone: due 13 Jan, in 3 days", "line soon"); eq(Bills.line(at(15)), "Axis MY Zone: was due 13 Jan", "line overdue")
        },
        "card bills: checks, the phone file, and no spending" to {
            val cards = listOf(CardBill("a", "Axis MY Zone", 25, 13))
            eq(Bills.problem("", 1, 2, cards), "Give the card a name.", "name needed")
            eq(Bills.problem("axis my zone", 1, 2, cards), "You already have a card with that name.", "no duplicates")
            eq(Bills.problem("Axis MY Zone", 1, 2, cards, editingId = "a"), null, "editing keeps its own name")
            eq(Bills.problem("Octane", 0, 2, cards), "The statement day is a date from 1 to 31.", "bill day range")
            eq(Bills.problem("Octane", 1, null, cards), "The due day is a date from 1 to 31.", "due day needed")
            val tick = BillPaid("a", LocalDate.of(2027, 1, 13), LocalDate.of(2027, 1, 2), null, "paid in full")
            val d = PieData(email = "a@b.co", cards = cards, billsPaid = listOf(tick), cardReminders = false)
            val back = PieData.fromJson(d.toJson())
            eq(back.cards, cards, "cards saved"); eq(back.billsPaid, listOf(tick), "ticks saved"); eq(back.cardReminders, false, "switch saved")
            eq(back.entries.size, 0, "a paid bill adds no spending entry")
            eq(PieData.fromJson(PieData(email = "a@b.co").toJson()).cardReminders, true, "reminders on by default")
            eq(Bills.tidy(listOf(tick, tick.copy(cardId = "gone")), cards), listOf(tick), "ticks of removed cards go")
        },
    )

    /** Runs every check; returns the failures as "name: message". */
    fun run(): List<String> = all.mapNotNull { (name, f) ->
        try { f(); null } catch (t: Throwable) { "$name: ${t.message ?: t}" }
    }
}
