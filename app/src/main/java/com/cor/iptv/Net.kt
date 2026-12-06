package com.cor.iptv

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.ensureActive
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.concurrent.TimeUnit

object Net {
    const val UA = "Mozilla/5.0 (Linux; Android 10) CorIPTV/1.0"
    const val PLAYER_UA = "VLC/3.0.20 LibVLC/3.0.20"
    val ALT_PLAYER_UAS = listOf("Lavf/60.3.100", "okhttp/4.12.0", "IPTVSmartersPlayer", "Mozilla/5.0 (Linux; Android 10) CorIPTV/1.0")

    val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .retryOnConnectionFailure(true)
        .build()

    /** For small, time-critical portal calls (login, channel link): fail fast and try again instead of hanging. */
    val fastClient: OkHttpClient = client.newBuilder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS)
        .build()

    suspend fun getFast(url: String, headers: Map<String, String> = emptyMap()): String =
        try {
            getOnce(url, headers, fastClient)
        } catch (e: IOException) {
            kotlinx.coroutines.delay(250)
            getOnce(url, headers, fastClient)
        }

    /** Reads only the beginning of a (possibly huge) response. */
    suspend fun head(url: String, maxBytes: Int = 65_536): String = withContext(Dispatchers.IO) {
        val r = Request.Builder().url(url).header("User-Agent", PLAYER_UA).build()
        client.newCall(r).execute().use { resp ->
            if (!resp.isSuccessful) throw IOException("HTTP " + resp.code)
            val src = resp.body?.byteStream() ?: return@use ""
            val buf = ByteArray(maxBytes)
            var n = 0
            while (n < maxBytes) {
                val k = src.read(buf, n, maxBytes - n)
                if (k <= 0) break
                n += k
            }
            String(buf, 0, n)
        }
    }

    /** Reads a (possibly huge) text list line by line from the network, without keeping it whole in memory. */
    suspend fun eachLine(url: String, onLine: (String) -> Unit) = withContext(Dispatchers.IO) {
        var lastErr: IOException? = null
        for (t in 0..1) {
            try {
                val r = Request.Builder().url(url).header("User-Agent", UA).build()
                client.newCall(r).execute().use { resp ->
                    if (!resp.isSuccessful) throw IOException("HTTP " + resp.code)
                    val rd = resp.body?.charStream()?.buffered(131_072) ?: return@withContext
                    while (true) {
                        ensureActive()
                        onLine(rd.readLine() ?: break)
                    }
                }
                return@withContext
            } catch (e: IOException) {
                lastErr = e
                kotlinx.coroutines.delay(700)
            }
        }
        throw lastErr ?: IOException("list")
    }

    /** Streams a (possibly huge) list and only counts how often [needle] appears, without keeping it in memory. */
    suspend fun countOccurrences(url: String, needle: String): Int = withContext(Dispatchers.IO) {
        val r = Request.Builder().url(url).header("User-Agent", UA).build()
        client.newCall(r).execute().use { resp ->
            if (!resp.isSuccessful) throw IOException("HTTP " + resp.code)
            val rd = resp.body?.charStream() ?: return@use 0
            val buf = CharArray(65_536)
            var carry = ""
            var count = 0
            while (true) {
                val k = rd.read(buf)
                if (k <= 0) break
                val chunk = carry + String(buf, 0, k)
                var i = chunk.indexOf(needle)
                while (i >= 0) { count++; i = chunk.indexOf(needle, i + needle.length) }
                carry = chunk.takeLast(needle.length - 1)
            }
            count
        }
    }

    suspend fun get(url: String, headers: Map<String, String> = emptyMap()): String =
        try {
            getOnce(url, headers)
        } catch (e: IOException) {
            kotlinx.coroutines.delay(700)
            getOnce(url, headers)
        }

    private suspend fun getOnce(url: String, headers: Map<String, String>, c: OkHttpClient = client): String = withContext(Dispatchers.IO) {
        val b = Request.Builder().url(url).header("User-Agent", headers["User-Agent"] ?: UA)
        headers.forEach { (k, v) -> if (k != "User-Agent") b.header(k, v) }
        c.newCall(b.build()).execute().use { r ->
            if (!r.isSuccessful) throw IOException("HTTP " + r.code)
            r.body?.string() ?: ""
        }
    }
}
