package com.shreyas.pie

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.shreyas.pie.core.BIG_AMOUNT_PAISE
import com.shreyas.pie.core.Category
import com.shreyas.pie.core.Defaults
import com.shreyas.pie.core.Emails
import com.shreyas.pie.core.Entry
import com.shreyas.pie.core.Expr
import com.shreyas.pie.core.BillPaid
import com.shreyas.pie.core.Bills
import com.shreyas.pie.core.CardBill
import com.shreyas.pie.core.Kind
import com.shreyas.pie.core.Labels
import com.shreyas.pie.core.Money
import com.shreyas.pie.core.PieData
import com.shreyas.pie.core.Stats
import com.shreyas.pie.core.Sync
import com.shreyas.pie.core.str
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.YearMonth
import java.util.UUID

enum class Tab { ADD, HISTORY, SETTINGS, CARDS }

/** The entry being typed (Add) or changed (Edit). */
data class Form(
    val kind: Kind = Kind.EXPENSE,
    val expr: Expr = Expr(),
    val category: String? = null,
    val paidVia: String = "",
    val note: String = "",
    /** A date and time picked by hand; null = now (Add) or unchanged (Edit). */
    val whenAt: LocalDateTime? = null,
    /** The saved entry being edited; null when adding. */
    val editing: Entry? = null,
) {
    val paise: Long? get() = expr.paise()
}

/** A question the screen shows before going on. */
sealed class Ask {
    data class Big(val paise: Long, val editing: Boolean) : Ask()
    data class Twin(val twin: Entry, val editing: Boolean) : Ask()
    data class Delete(val entry: Entry) : Ask()
    data class Create(val email: String) : Ask()
    object Logout : Ask()
}

class Snack(val text: String, val undo: (() -> Unit)? = null)

class PieVm(app: Application) : AndroidViewModel(app) {
    val repo = Repo.get(app)
    val data: StateFlow<PieData> = repo.data

    var tab by mutableStateOf(Tab.ADD)
    var form by mutableStateOf(freshForm(Kind.EXPENSE))
    var edit by mutableStateOf<Form?>(null)
    var month by mutableStateOf(YearMonth.now())
    var ask by mutableStateOf<Ask?>(null)
    var reloginOpen by mutableStateOf(false)

    // sign-in
    var emailText by mutableStateOf("")
    var passwordText by mutableStateOf("")
    var busy by mutableStateOf(false)
    var setupError by mutableStateOf<String?>(null)

    val snacks = MutableSharedFlow<Snack>(extraBufferCapacity = 8)

    private var lastSeen = System.currentTimeMillis()
    private var syncJob: Job? = null
    @Volatile private var again = false

    fun freshForm(kind: Kind): Form = Form(kind = kind, paidVia = data.value.defaultPaidVia(kind))

    // ------------------------------------------------------------------ the form

    private fun change(editing: Boolean, f: (Form) -> Form) {
        if (editing) edit = edit?.let(f) else form = f(form)
    }

    fun key(k: String, editing: Boolean = false) = change(editing) { it.copy(expr = it.expr.press(k)) }

    fun setKind(kind: Kind, editing: Boolean = false) = change(editing) { f ->
        if (f.kind == kind) f
        else {
            val cats = data.value.cats(kind)
            f.copy(
                kind = kind,
                category = f.category?.takeIf { c -> cats.any { it.name == c } },
                paidVia = if (f.editing == null) data.value.defaultPaidVia(kind) else f.paidVia,
            )
        }
    }

    fun pickCategory(name: String, editing: Boolean = false) = change(editing) { it.copy(category = name) }
    fun pickPaidVia(p: String, editing: Boolean = false) = change(editing) { it.copy(paidVia = p) }
    fun setNote(n: String, editing: Boolean = false) = change(editing) { it.copy(note = n.take(Defaults.NOTE_MAX)) }
    fun setWhen(at: LocalDateTime?, editing: Boolean = false) = change(editing) { it.copy(whenAt = at) }

    /** Opens Add (from a shortcut or the reminder) ready for [kind]. */
    fun openAdd(kind: Kind) {
        edit = null
        tab = Tab.ADD
        setKind(kind)
    }

    /**
     * Saves the form after two checks: a big amount (₹10,000 or more) and the same amount and category saved
     * a moment ago (a double tap). The form clears at once, so a second tap cannot save twice.
     */
    fun save(editing: Boolean, skipBig: Boolean = false, skipTwin: Boolean = false) {
        val f = (if (editing) edit else form) ?: return
        val paise = f.paise
        val cat = f.category
        if (paise == null || cat == null || !Labels.canSave(paise, cat)) return
        val orig = f.editing
        if (!skipBig && paise >= BIG_AMOUNT_PAISE && orig?.paise != paise) {
            ask = Ask.Big(paise, editing)
            return
        }
        val now = System.currentTimeMillis()
        val at = f.whenAt
        val date = at?.toLocalDate() ?: orig?.date ?: LocalDate.now()
        val time = at?.let { hhmm(it.hour, it.minute) } ?: orig?.time ?: LocalTime.now().let { hhmm(it.hour, it.minute) }
        if (orig == null && !skipTwin) {
            val twin = Stats.recentTwin(data.value.entries, f.kind, paise, cat, date, now)
            if (twin != null) {
                ask = Ask.Twin(twin, editing)
                return
            }
        }
        val e = Entry(
            id = orig?.id ?: UUID.randomUUID().toString(),
            kind = f.kind,
            paise = paise,
            category = cat,
            paidVia = f.paidVia,
            note = f.note.trim().take(Defaults.NOTE_MAX),
            date = date,
            time = time,
            loggedAt = orig?.loggedAt ?: now,
        )
        ask = null
        val who = data.value.email
        if (editing) edit = null
        else form = freshForm(f.kind).copy(paidVia = f.paidVia, whenAt = f.whenAt)   // a picked day stays for the next entry
        viewModelScope.launch {
            repo.update { Sync.save(it, e).copy(lastPaidVia = it.lastPaidVia + (e.kind.label to e.paidVia)) }
            if (editing) snacks.tryEmit(Snack("Changes saved · ${Money.format(e.paise)} · ${e.category}"))
            else snacks.tryEmit(Snack(Labels.saved(e)) { if (data.value.email == who) removeQuietly(e.id) })
            syncSoon()
        }
    }

    private fun hhmm(h: Int, m: Int) = h.toString().padStart(2, '0') + ":" + m.toString().padStart(2, '0')

    private fun removeQuietly(id: String) {
        viewModelScope.launch {
            repo.update { Sync.delete(it, id) }
            syncSoon()
        }
    }

    fun startEdit(e: Entry) {
        edit = Form(kind = e.kind, expr = Expr.of(e.paise), category = e.category, paidVia = e.paidVia, note = e.note, editing = e)
    }

    fun confirmDelete(e: Entry) {
        ask = null
        edit = null
        val who = data.value.email
        viewModelScope.launch {
            repo.update { Sync.delete(it, e.id) }
            snacks.tryEmit(Snack("Deleted ${Money.format(e.paise)} · ${e.category}") { if (data.value.email == who) restore(e) })
            syncSoon()
        }
    }

    private fun restore(e: Entry) {
        viewModelScope.launch {
            repo.update { Sync.save(it, e) }
            syncSoon()
        }
    }

    // ------------------------------------------------------------------ syncing

    /** Sends queued changes and pulls the latest. If the phone is offline, a background job finishes the upload later. */
    fun syncSoon(feedback: Boolean = false) {
        if (syncJob?.isActive == true) {
            again = true
            return
        }
        syncJob = viewModelScope.launch {
            do {
                again = false
                val r = repo.sync()
                if (r !is SyncResult.Done) {
                    if (data.value.pending.isNotEmpty()) SyncWorker.enqueue(getApplication<Application>())
                    if (feedback) when (r) {
                        is SyncResult.Offline -> snacks.tryEmit(Snack("Couldn't sync: ${r.message} Entries are safe on the phone."))
                        is SyncResult.Failed -> snacks.tryEmit(Snack(r.message))
                        else -> {}
                    }
                    break
                }
                if (feedback && !again) snacks.tryEmit(Snack("All synced"))
            } while (again)
        }
    }

    fun onResume() {
        val now = System.currentTimeMillis()
        if (now - lastSeen > 5 * 60_000L) {
            // back after a while: a new entry starts at "now" again, History shows this month
            if (form.whenAt != null && form.expr.isEmpty) form = form.copy(whenAt = null)
            month = YearMonth.now()
        }
        lastSeen = now
        if (data.value.loggedIn) syncSoon()
    }

    fun onPause() {
        lastSeen = System.currentTimeMillis()
    }

    // ------------------------------------------------------------------ sign-in

    /** Signs in; if the email has no account yet, asks before making one. */
    fun join() {
        val email = Emails.clean(emailText)
        val pw = passwordText
        if (!Emails.valid(email)) { setupError = "Type your full email address, like name@gmail.com."; return }
        if (pw.length < 4) { setupError = "Make the password at least 4 characters."; return }
        busy = true
        setupError = null
        viewModelScope.launch {
            when (val a = repo.ask(mapOf("action" to "login", "email" to email, "password" to pw))) {
                is Answer.Ok -> signedIn(a.m.str("email") ?: email, pw)
                is Answer.No -> if (a.code == "no_user") ask = Ask.Create(email) else setupError = a.message
                is Answer.Unreachable -> setupError = a.message
            }
            busy = false
        }
    }

    fun create(email: String) {
        ask = null
        busy = true
        setupError = null
        val pw = passwordText
        viewModelScope.launch {
            when (val a = repo.ask(mapOf("action" to "register", "email" to email, "password" to pw))) {
                is Answer.Ok -> signedIn(a.m.str("email") ?: email, pw)
                is Answer.No -> setupError = a.message
                is Answer.Unreachable -> setupError = a.message
            }
            busy = false
        }
    }

    private suspend fun signedIn(email: String, pw: String) {
        repo.update {
            val same = it.email == email
            it.copy(
                email = email, password = pw, needsLogin = false, lastError = null,
                entries = if (same) it.entries else emptyList(),
                pending = if (same) it.pending else emptyList(),
            )
        }
        emailText = ""
        passwordText = ""
        tab = Tab.ADD
        edit = null
        form = freshForm(Kind.EXPENSE)
        Reminder.schedule(getApplication<Application>(), data.value)
        syncSoon()
    }

    /** The password was changed by the owner: sign in again, keeping every entry on the phone. */
    fun relogin(rawEmail: String, pw: String) {
        val email = Emails.clean(rawEmail)
        busy = true
        setupError = null
        viewModelScope.launch {
            when (val a = repo.ask(mapOf("action" to "login", "email" to email, "password" to pw))) {
                is Answer.Ok -> {
                    repo.update { it.copy(email = a.m.str("email") ?: email, password = pw, needsLogin = false, lastError = null) }
                    reloginOpen = false
                    syncSoon()
                }
                is Answer.No -> setupError = a.message
                is Answer.Unreachable -> setupError = a.message
            }
            busy = false
        }
    }

    fun logout() {
        ask = null
        viewModelScope.launch {
            repo.update {
                it.copy(
                    email = "", password = "", entries = emptyList(), pending = emptyList(), lastSyncAt = 0, lastError = null, needsLogin = false,
                    cards = emptyList(), billsPaid = emptyList(),
                )
            }
            Reminder.schedule(getApplication<Application>(), data.value)
            BillReminder.schedule(getApplication<Application>(), data.value)
            tab = Tab.ADD
            edit = null
            form = freshForm(Kind.EXPENSE)
            setupError = null
        }
    }

    // ------------------------------------------------------------------ card bills (reminders only)

    /** Adds a card, or changes one when [id] is given. Returns a plain reason when it can't. */
    fun saveCard(id: String?, name: String, billDay: Int?, dueDay: Int?): String? {
        Bills.problem(name, billDay, dueDay, data.value.cards, id)?.let { return it }
        val card = CardBill(id ?: ("c" + System.currentTimeMillis().toString(36)), name.trim(), billDay!!, dueDay!!)
        viewModelScope.launch {
            repo.update { d -> d.copy(cards = if (id == null) d.cards + card else d.cards.map { if (it.id == id) card else it }) }
            BillReminder.schedule(getApplication<Application>(), data.value)
        }
        return null
    }

    fun removeCard(id: String) {
        viewModelScope.launch {
            repo.update { d ->
                val cards = d.cards.filter { it.id != id }
                d.copy(cards = cards, billsPaid = Bills.tidy(d.billsPaid, cards))
            }
            BillReminder.schedule(getApplication<Application>(), data.value)
        }
    }

    /** Ticks a bill as paid. Nothing is added to spending: the purchases are already logged. */
    fun markPaid(cardId: String, due: LocalDate, paise: Long?, note: String) {
        viewModelScope.launch {
            repo.update { d ->
                val rest = d.billsPaid.filterNot { it.cardId == cardId && it.due == due }
                d.copy(billsPaid = Bills.tidy(rest + BillPaid(cardId, due, LocalDate.now(), paise, note.trim()), d.cards))
            }
        }
    }

    fun unmarkPaid(cardId: String, due: LocalDate) {
        viewModelScope.launch { repo.update { d -> d.copy(billsPaid = d.billsPaid.filterNot { it.cardId == cardId && it.due == due }) } }
    }

    fun setCardReminders(on: Boolean) {
        viewModelScope.launch {
            repo.update { it.copy(cardReminders = on) }
            BillReminder.schedule(getApplication<Application>(), data.value)
        }
    }

    // ------------------------------------------------------------------ settings

    fun setReminder(on: Boolean? = null, minute: Int? = null) {
        viewModelScope.launch {
            repo.update { it.copy(reminderOn = on ?: it.reminderOn, reminderMinute = minute ?: it.reminderMinute) }
            Reminder.schedule(getApplication<Application>(), data.value)
        }
    }

    fun markAskedNotifications() {
        viewModelScope.launch { repo.update { it.copy(askedNotifications = true) } }
    }

    /** Null when added, otherwise why not. */
    fun addCategory(kind: Kind, rawName: String, emoji: String, selectIn: Boolean? = null): String? {
        val name = rawName.trim().replace(Regex("\\s+"), " ").take(Defaults.CATEGORY_MAX)
        if (name.isEmpty()) return "Type a name."
        if (data.value.cats(kind).any { it.name.equals(name, ignoreCase = true) }) return "$name is already there."
        val c = Category(name, emoji.trim().ifEmpty { "🏷️" })
        viewModelScope.launch {
            repo.update { if (kind == Kind.INCOME) it.copy(incomeCats = it.incomeCats + c) else it.copy(expenseCats = it.expenseCats + c) }
        }
        if (selectIn != null) pickCategory(name, selectIn)
        return null
    }

    fun removeCategory(kind: Kind, name: String) {
        viewModelScope.launch {
            repo.update {
                if (kind == Kind.INCOME) it.copy(incomeCats = it.incomeCats.filterNot { c -> c.name == name }.ifEmpty { it.incomeCats })
                else it.copy(expenseCats = it.expenseCats.filterNot { c -> c.name == name }.ifEmpty { it.expenseCats })
            }
        }
        if (form.category == name) form = form.copy(category = null)
    }

    fun moveCategoryUp(kind: Kind, name: String) {
        viewModelScope.launch {
            repo.update {
                fun up(l: List<Category>): List<Category> {
                    val i = l.indexOfFirst { c -> c.name == name }
                    if (i <= 0) return l
                    val m = l.toMutableList()
                    val x = m.removeAt(i)
                    m.add(i - 1, x)
                    return m
                }
                if (kind == Kind.INCOME) it.copy(incomeCats = up(it.incomeCats)) else it.copy(expenseCats = up(it.expenseCats))
            }
        }
    }

    fun addPaidVia(raw: String): String? {
        val name = raw.trim().replace(Regex("\\s+"), " ").take(Defaults.PAID_VIA_MAX)
        if (name.isEmpty()) return "Type a name."
        if (data.value.paidVia.any { it.equals(name, ignoreCase = true) }) return "$name is already there."
        viewModelScope.launch { repo.update { it.copy(paidVia = it.paidVia + name) } }
        return null
    }

    fun removePaidVia(name: String) {
        viewModelScope.launch { repo.update { it.copy(paidVia = it.paidVia.filterNot { p -> p == name }.ifEmpty { it.paidVia }) } }
        if (form.paidVia == name) form = form.copy(paidVia = "")
    }
}
