package com.shreyas.pie

import com.shreyas.pie.core.JMap
import com.shreyas.pie.core.Json
import java.io.IOException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL

/** The server link is missing or not a working Pie server: retrying will not help, a new build is needed. */
class SheetLinkError(msg: String) : IOException(msg)

/** Talks to the Sheet's script (the "server"). One JSON request in, one JSON answer out. */
interface Backend {
    /** Blocking. Throws IOException when the server cannot be reached or answers with something unreadable. */
    fun call(url: String, body: Map<String, Any?>): JMap
}

object HttpBackend : Backend {
    /** Lets the emulator test use its plain-http stand-in server. Never set in the app itself. */
    @Volatile var allowHttp = false

    /** The emulator test switches this on to act out having no internet. */
    @Volatile var forceOffline = false

    override fun call(url: String, body: Map<String, Any?>): JMap {
        if (forceOffline) throw IOException("No internet connection.")
        val ok = url.startsWith("https://") || (allowHttp && url.startsWith("http://"))
        if (!ok) throw SheetLinkError("This copy of Pie is not set up yet. Ask the person who gave you Pie for the latest one.")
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
        if (code == 404) throw SheetLinkError("Pie's server link is not working (not found). Ask the person who gave you Pie.")
        if (code == 401 || code == 403) throw SheetLinkError("Pie's server is not open to the app. Ask the person who gave you Pie.")
        if (code !in 200..299) throw IOException("The server had a problem (error $code). Pie will try again.")
        val t = text.trimStart()
        if (!t.startsWith("{")) throw SheetLinkError("Pie's server answered strangely. Ask the person who gave you Pie.")
        return try {
            Json.parseObj(t)
        } catch (e: IllegalArgumentException) {
            throw IOException("The server's answer was cut off. Pie will try again.")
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
                throw IOException("No internet connection.", e)
            }
        }
        throw IOException("The server took too long. Your entries are safe on the phone and will go up later.", last)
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
