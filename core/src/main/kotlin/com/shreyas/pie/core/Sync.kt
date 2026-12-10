package com.shreyas.pie.core

import java.time.LocalDate

/**
 * Keeps the phone and the Sheet in step.
 * Every change is saved on the phone first and queued; the queue is sent to the Sheet; the Sheet answers
 * with the person's entries, which become the phone's copy, with anything still queued applied on top.
 * So nothing typed is lost when offline, and edits made in the Sheet show up on the phone.
 */
object Sync {
    /** How far back the Sheet sends entries on each sync: this month and the 13 before it. */
    fun windowStart(today: LocalDate): LocalDate = today.minusMonths(13).withDayOfMonth(1)

    /** Saves (adds or replaces) an entry on the phone and queues it for the Sheet. */
    fun save(d: PieData, e: Entry): PieData =
        enqueue(d.copy(entries = apply(d.entries, Op(0, e.id, false, e))), Op(0, e.id, false, e))

    /** Removes an entry on the phone and queues the removal for the Sheet. */
    fun delete(d: PieData, id: String): PieData =
        enqueue(d.copy(entries = d.entries.filterNot { it.id == id }), Op(0, id, true))

    /** Adds a change to the queue; an older change for the same id is dropped (the newest one wins). */
    fun enqueue(d: PieData, op: Op): PieData =
        d.copy(pending = d.pending.filterNot { it.id == op.id } + op.copy(seq = d.nextSeq, error = null), nextSeq = d.nextSeq + 1)

    fun apply(entries: List<Entry>, op: Op): List<Entry> {
        val rest = entries.filterNot { it.id == op.id }
        return if (op.delete || op.entry == null) rest else rest + op.entry
    }

    /**
     * The phone's data after the Sheet answered a sync.
     * [sent] is the queue as it was sent; changes queued while the sync was running stay queued.
     * [server] is the Sheet's entries from [from] on; older entries on the phone are kept as they are.
     * [rejected] maps ids the Sheet refused to its reason: those stay queued with the reason shown.
     */
    fun merge(cur: PieData, sent: List<Op>, server: List<Entry>, from: LocalDate?, rejected: Map<String, String>, now: Long): PieData {
        val sentSeqs = sent.map { it.seq }.toSet()
        val remaining = cur.pending.mapNotNull { op ->
            if (op.seq !in sentSeqs) op
            else rejected[op.id]?.let { op.copy(error = it) }
        }
        val kept = if (from == null) emptyList() else cur.entries.filter { it.date < from }
        val serverIds = server.map { it.id }.toSet()
        var list = kept.filterNot { it.id in serverIds } + server
        for (op in remaining) list = apply(list, op)
        return cur.copy(
            entries = list.sortedWith(Stats.NEWEST_FIRST),
            pending = remaining,
            lastSyncAt = now,
            lastError = null,
            needsLogin = false,
        )
    }

    /** The message to show when some changes were refused by the Sheet. */
    fun refusedMessage(d: PieData): String? {
        val bad = d.pending.filter { it.error != null }
        if (bad.isEmpty()) return null
        return if (bad.size == 1) "1 entry could not be saved to the Sheet (${bad[0].error}). Open it to fix or delete it."
        else "${bad.size} entries could not be saved to the Sheet. Open them to fix or delete them."
    }
}
