package com.cor.iptv

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.concurrent.TimeUnit

object Net {
    const val UA = "Mozilla/5.0 (Linux; Android 10) CorIPTV/1.0"
    const val PLAYER_UA = "VLC/3.0.20 LibVLC/3.0.20"
    val ALT_PLAYER_UAS = listOf("Lavf/60.3.100", "okhttp/4.12.0", "IPTVSmartersPlayer", "Mozilla/5.0 (Linux; Android 10) CorIPTV/1.0")

    val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(40, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .retryOnConnectionFailure(true)
        .build()

    suspend fun get(url: String, headers: Map<String, String> = emptyMap()): String = withContext(Dispatchers.IO) {
        val b = Request.Builder().url(url).header("User-Agent", headers["User-Agent"] ?: UA)
        headers.forEach { (k, v) -> if (k != "User-Agent") b.header(k, v) }
        client.newCall(b.build()).execute().use { r ->
            if (!r.isSuccessful) throw IOException("HTTP " + r.code)
            r.body?.string() ?: ""
        }
    }
}
