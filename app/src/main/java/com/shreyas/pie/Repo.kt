package com.shreyas.pie

import android.content.Context
import android.util.AtomicFile
import com.shreyas.pie.core.JMap
import com.shreyas.pie.core.PieData
import com.shreyas.pie.core.Sheet
import com.shreyas.pie.core.Sync
import com.shreyas.pie.core.bool
import com.shreyas.pie.core.objs
import com.shreyas.pie.core.str
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.time.LocalDate

sealed class SyncResult {
    object Done : SyncResult()
    object NotLoggedIn : SyncResult()
    object NeedsLogin : SyncResult()
    data class Offline(val message: String) : SyncResult()
    data class Failed(val message: String) : SyncResult()
}

/** The answer to a setup request (connect, log in, join). */
sealed class Answer {
    data class Ok(val m: JMap) : Answer()
    data class No(val code: String, val message: String) : Answer()
    data class Unreachable(val message: String) : Answer()
}

/**
 * Everything Pie keeps on the phone (one JSON file, written safely so a crash mid-save cannot corrupt it),
 * and the one place that talks to the Sheet. Shared by the screens, the background upload and the reminder.
 */
class Repo private constructor(private val ctx: Context) {
    private val file = AtomicFile(File(ctx.filesDir, "pie.json"))
    private val lock = Mutex()
    private val syncLock = Mutex()
    private val _data = MutableStateFlow(load())
    val data: StateFlow<PieData> = _data
    val syncing = MutableStateFlow(false)

    /** The emulator test can swap this; the app always uses the real one. */
    @Volatile var backend: Backend = HttpBackend

    /** The server: the family Sheet's web-app link, built into the app. */
    val url: String get() = BuildConfig.SHEET_URL

    private fun load(): PieData = try {
        if (!file.baseFile.exists()) PieData() else PieData.fromJson(String(file.readFully(), Charsets.UTF_8))
    } catch (e: Exception) {
        // keep the unreadable file so nothing is silently thrown away, then start clean
        runCatching { file.baseFile.copyTo(File(ctx.filesDir, "pie-unreadable-${System.currentTimeMillis()}.json"), overwrite = true) }
        PieData()
    }

    private fun write(d: PieData) {
        val out = file.startWrite()
        try {
            out.write(d.toJson().toByteArray(Charsets.UTF_8))
            file.finishWrite(out)
        } catch (e: IOException) {
            file.failWrite(out)
            throw e
        }
    }

    /** Changes the data and saves it before anyone sees the change. */
    suspend fun update(f: (PieData) -> PieData): PieData = lock.withLock {
        withContext(Dispatchers.IO) {
            val old = _data.value
            val n = f(old)
            if (n != old) write(n)
            _data.value = n
            n
        }
    }

    /** A sign-in request (login, register). Never throws. */
    suspend fun ask(body: Map<String, Any?>): Answer = withContext(Dispatchers.IO) {
        try {
            val m = backend.call(url, body + ("appVersion" to BuildConfig.VERSION_NAME))
            if (m.bool("ok") == true) Answer.Ok(m)
            else Answer.No(m.str("code") ?: "error", m.str("error") ?: "That didn't work. Try again.")
        } catch (e: SheetLinkError) {
            Answer.No("bad_link", e.message ?: "Pie's server link is not working.")
        } catch (e: IOException) {
            Answer.Unreachable(e.message ?: "No internet connection.")
        }
    }

    /**
     * Sends the queued changes and brings the phone in step with the server. Safe to call any time and
     * from anywhere: only one sync runs at a time, and a change made meanwhile is sent by the next one.
     */
    suspend fun sync(): SyncResult = syncLock.withLock {
        val snap = _data.value
        if (!snap.loggedIn) return@withLock SyncResult.NotLoggedIn
        if (snap.needsLogin) return@withLock SyncResult.NeedsLogin
        syncing.value = true
        try {
            val sent = snap.pending
            val body = mapOf(
                "action" to "sync",
                "email" to snap.email,
                "password" to snap.password,
                "ops" to sent.map { Sheet.op(it) },
                "from" to Sync.windowStart(LocalDate.now()).toString(),
                "appVersion" to BuildConfig.VERSION_NAME,
            )
            val m = try {
                withContext(Dispatchers.IO) { backend.call(url, body) }
            } catch (e: IOException) {
                val msg = e.message ?: "No internet connection."
                update { if (it.email == snap.email) it.copy(lastError = msg) else it }
                return@withLock SyncResult.Offline(msg)
            }
            if (m.bool("ok") != true) {
                val code = m.str("code") ?: "error"
                val msg = m.str("error") ?: "That didn't work. Pie will try again."
                val auth = code in Sheet.AUTH_CODES
                update { if (it.email == snap.email) it.copy(lastError = msg, needsLogin = it.needsLogin || auth) else it }
                return@withLock if (auth) SyncResult.NeedsLogin else SyncResult.Failed(msg)
            }
            val server = m.objs("entries").mapNotNull { Sheet.entryOf(it) }
            val rejected = m.objs("rejected").mapNotNull { r -> r.str("id")?.let { it to (r.str("error") ?: "refused") } }.toMap()
            val from = m.str("from")?.takeIf { it.isNotEmpty() }?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
            update { cur ->
                // logged out or switched person while this was running: leave the new state alone
                if (cur.email != snap.email) cur
                else Sync.merge(cur, sent, server, from, rejected, System.currentTimeMillis())
            }
            SyncResult.Done
        } finally {
            syncing.value = false
        }
    }

    companion object {
        @Volatile private var instance: Repo? = null

        fun get(ctx: Context): Repo = instance ?: synchronized(this) {
            instance ?: Repo(ctx.applicationContext).also { instance = it }
        }
    }
}
