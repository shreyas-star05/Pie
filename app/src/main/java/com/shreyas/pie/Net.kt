package com.shreyas.pie

import com.shreyas.pie.core.JMap
import com.shreyas.pie.core.Json
import java.io.IOException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL

/** The link was reached but is not a working Pie Sheet: retrying will not help, the link needs fixing. */
class SheetLinkError(msg: String) : IOException(msg)

/** Talks to the Sheet script. One JSON request in, one JSON answer out. */
interface Backend {
    /** Blocking. Throws IOException when the Sheet cannot be reached or answers with something unreadable. */
    fun call(url: String, body: Map<String, Any?>): JMap
}

object HttpBackend : Backend {
    /** Lets the emulator test use its plain-http stand-in for the Sheet. Never set in the app itself. */
    @Volatile var allowHttp = false

    /** The emulator test switches this on to act out having no internet. */
    @Volatile var forceOffline = false

    override fun call(url: String, body: Map<String, Any?>): JMap {
        if (forceOffline) throw IOException("No internet connection.")
        val ok = url.startsWith("https://") || (allowHttp && url.startsWith("http://"))
        if (!ok) throw SheetLinkError("The Sheet link must start with https://")
        val payload = Json.write(body)
        // Google's script servers now and then sit on a request; every Pie request is safe to repeat.
        var (code, text) = withRetry { post(url, payload) }
        var hops = 0
        // Apps Script answers a POST with a redirect to the result, which is fetched with GET
        while (code in 300..399 && hops < 5 && text.isNotEmpty()) {
            val next = text
            val r = withRetry { get(next) }
            code = r.first
            text = r.second
            hops++
        }
        if (code == 404) throw SheetLinkError("That Sheet link was not found. Copy the web app link again (it ends in /exec).")
        if (code == 401 || code == 403) throw SheetLinkError("Google refused the link. In Apps Script: Deploy > Manage deployments, \"Who has access\" must be \"Anyone\".")
        if (code !in 200..299) throw IOException("The Sheet answered with error $code. Pie will try again.")
        val t = text.trimStart()
        if (!t.startsWith("{")) throw SheetLinkError("That link did not answer like a Pie Sheet. Check it ends in /exec and \"Who has access\" is \"Anyone\".")
        return try {
            Json.parseObj(t)
        } catch (e: IllegalArgumentException) {
            throw IOException("The Sheet's answer was cut off. Pie will try again.")
        }
    }

    private fun <T> withRetry(call: () -> T): T {
        var last: IOException? = null
        repeat(2) {
            try {
                return call()
            } catch (e: SocketTimeoutException) {
                last = e
            } catch (e: IOException) {
                throw IOException("No internet connection, or Google could not be reached.", e)
            }
        }
        throw IOException("The Sheet took too long to answer. Your entries are safe on the phone and will go up later.", last)
    }

    private fun post(url: String, body: String): Pair<Int, String> {
        val c = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            instanceFollowRedirects = false
            connectTimeout = 15_000
            readTimeout = 45_000
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
        }
        try {
            c.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            return read(c)
        } finally {
            c.disconnect()
        }
    }

    private fun get(url: String): Pair<Int, String> {
        val c = (URL(url).openConnection() as HttpURLConnection).apply {
            instanceFollowRedirects = false
            connectTimeout = 15_000
            readTimeout = 45_000
        }
        try {
            return read(c)
        } finally {
            c.disconnect()
        }
    }

    private fun read(c: HttpURLConnection): Pair<Int, String> {
        val code = c.responseCode
        if (code in 300..399) return code to (c.getHeaderField("Location") ?: "")
        val stream = if (code in 200..299) c.inputStream else c.errorStream
        val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
        return code to text
    }
}

/** Tidies a pasted Sheet link: spaces and anything after /exec are dropped. Null when it is clearly not one. */
fun cleanSheetLink(raw: String): String? {
    val s = raw.trim().replace(" ", "")
    if (s.isEmpty()) return null
    val i = s.indexOf("/exec")
    val cut = if (i >= 0) s.substring(0, i + 5) else s
    if (!cut.startsWith("https://") && !(HttpBackend.allowHttp && cut.startsWith("http://"))) return null
    return cut
}
