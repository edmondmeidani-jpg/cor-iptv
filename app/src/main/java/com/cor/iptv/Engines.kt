package com.cor.iptv

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.util.concurrent.ConcurrentHashMap

private val engineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

/**
 * EPG ENGINE
 * One request per channel and portal, kept for 20 minutes and shared by the list preview and the player;
 * programmes already over are dropped, times are shown in this device's time zone, the neighbours'
 * guides are fetched in the background so they show at once when you zap.
 */
object EpgEngine {
    private class Slot(val at: Long, val list: List<EpgEntry>)
    private val cache = ConcurrentHashMap<String, Slot>()
    private val inflight = ConcurrentHashMap<String, Deferred<List<EpgEntry>>>()
    private val gate = Semaphore(3)
    var hits by mutableIntStateOf(0)
    var fetches by mutableIntStateOf(0)
    val size: Int get() = cache.size

    private fun key(state: AppState, item: Item) = "${state.activePortal?.id}|${item.key}"
    private fun now() = System.currentTimeMillis()

    /** Programmes that are not over yet. */
    fun current(list: List<EpgEntry>): List<EpgEntry> {
        val t = now()
        return list.filter { it.endMs == 0L || it.endMs > t }
    }

    /** The guide from the cache, or null if it must be fetched. */
    fun cached(state: AppState, item: Item): List<EpgEntry>? {
        val s = cache[key(state, item)] ?: return null
        val ttl = if (s.list.isEmpty()) 5 * 60_000L else 20 * 60_000L
        // also refetch when every cached programme is over
        if (now() - s.at > ttl || (s.list.isNotEmpty() && current(s.list).isEmpty())) return null
        return current(s.list)
    }

    suspend fun get(state: AppState, item: Item): List<EpgEntry> {
        if (item.section != Section.LIVE) return emptyList()
        cached(state, item)?.let { hits++; return it }
        val k = key(state, item)
        val d = inflight.getOrPut(k) {
            engineScope.async {
                gate.withPermit {
                    fetches++
                    runCatching { state.provider()?.epg(item) }.getOrNull().orEmpty()
                        .sortedBy { it.startMs }
                        .also { cache[k] = Slot(System.currentTimeMillis(), it) }
                }
            }
        }
        return try { current(d.await()) } finally { inflight.remove(k, d) }
    }

    fun prefetch(state: AppState, items: List<Item>) {
        items.forEach { it -> if (cached(state, it) == null) engineScope.launch { get(state, it) } }
    }

    /** 0..1 through the programme, or -1 when the guide has no times. */
    fun progress(e: EpgEntry): Float {
        if (e.startMs <= 0 || e.endMs <= e.startMs) return -1f
        return ((now() - e.startMs).toFloat() / (e.endMs - e.startMs)).coerceIn(0f, 1f)
    }

    fun label(e: EpgEntry): String = if (e.end.isNotBlank()) e.start + "–" + e.end + "  " + e.title else e.start + " - " + e.title

    /** Memory Manager: keep only the newest guides. */
    fun trim(keep: Int) {
        if (cache.size <= keep) return
        cache.entries.sortedBy { it.value.at }.take(cache.size - keep).forEach { cache.remove(it.key) }
    }
}

/**
 * CHANNEL ENGINE
 * While a channel plays, the channels before and after it are made ready: their addresses are resolved
 * (for MAC portals a link is asked for in advance), the stream host's name is looked up, and their guide is fetched.
 * CH+/CH− then starts without waiting for the portal.
 */
object ChannelEngine {
    private class Pre(val urls: List<String>, val at: Long, val mac: Boolean)
    private val pre = ConcurrentHashMap<String, Pre>()
    var ready by mutableIntStateOf(0)
    var hits by mutableIntStateOf(0)

    private fun key(state: AppState, item: Item) = "${state.activePortal?.id}|${item.key}"

    /** Addresses prepared in advance for this channel, if still fresh (MAC links expire quickly). */
    fun take(state: AppState, item: Item): List<String>? {
        val p = pre.remove(key(state, item)) ?: return null
        ready = pre.size
        val ttl = if (p.mac) 25_000L else 10 * 60_000L
        if (System.currentTimeMillis() - p.at > ttl || p.urls.isEmpty()) return null
        hits++
        return p.urls
    }

    fun prepareAround(state: AppState) {
        val list = state.playList
        if (list.size < 2) return
        val i = state.playIndex
        val around = listOf(1, -1, 2).map { list[((i + it) % list.size + list.size) % list.size] }.distinctBy { it.key }
            .filter { it.section == Section.LIVE && it.key != list.getOrNull(i)?.key }
        val mac = state.activePortal?.kind == PortalKind.MAC
        EpgEngine.prefetch(state, around)
        // MAC portals: asking for a link to another channel ends the current stream session on many servers
        // (the next open then fails with 444 / 403). Only the guide is prepared there, never links.
        if (mac) return
        // MAC links are personal and short-lived: only prepare the next and previous channel.
        (if (mac) around.take(2) else around).forEach { item ->
            engineScope.launch {
                val urls = runCatching { state.provider()?.streamUrls(item) }.getOrNull().orEmpty()
                if (urls.isEmpty()) return@launch
                pre[key(state, item)] = Pre(urls, System.currentTimeMillis(), mac)
                ready = pre.size
                // look the stream host up now, so the connection starts faster
                Regex("^https?://([^/:]+)").find(urls.first())?.groupValues?.get(1)?.let { h -> runCatching { java.net.InetAddress.getAllByName(h) } }
            }
        }
        // keep the map small
        if (pre.size > 8) pre.keys.take(pre.size - 8).forEach { pre.remove(it) }
    }

    fun clear() { pre.clear(); ready = 0 }
}

/**
 * MEMORY MANAGER
 * Every 30 s (and on every channel change) checks free RAM and the app's own memory; when it runs low it
 * empties the picture cache, old guides, prepared channels and — when it is serious — the channel lists of
 * other countries (they reload by themselves when opened). Old temporary files are deleted at start.
 */
object MemoryManager {
    var clearImages: (() -> Unit)? = null
    @Volatile var state: AppState? = null
    var cleans by mutableIntStateOf(0)
    var lastFreedMb by mutableLongStateOf(0L)
    var lastReason by mutableStateOf("")
    var heapPct by mutableIntStateOf(0)
    private var lastClean = 0L
    private var started = false
    private val main = android.os.Handler(android.os.Looper.getMainLooper())

    fun start(ctx: Context) {
        if (started) return
        started = true
        val app = ctx.applicationContext
        engineScope.launch { sweepDisk(app) }
        main.postDelayed(object : Runnable {
            override fun run() { check(app, "auto"); main.postDelayed(this, 30_000) }
        }, 30_000)
    }

    private fun heapUsed(): Long = Runtime.getRuntime().let { it.totalMemory() - it.freeMemory() }

    fun check(ctx: Context, reason: String) {
        val am = ctx.getSystemService(Context.ACTIVITY_SERVICE) as? android.app.ActivityManager ?: return
        val mi = android.app.ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }
        val rt = Runtime.getRuntime()
        heapPct = (heapUsed() * 100 / rt.maxMemory()).toInt()
        val lowSys = mi.lowMemory || mi.availMem < maxOf(200L * 1024 * 1024, mi.totalMem / 10)
        val severe = mi.lowMemory || heapPct > 85
        if ((lowSys || heapPct > 70) && android.os.SystemClock.elapsedRealtime() - lastClean > 20_000) {
            clean("$reason · RAM " + mi.availMem / (1024 * 1024) + " MB · heap $heapPct%", severe)
        }
    }

    fun clean(reason: String, severe: Boolean) {
        lastClean = android.os.SystemClock.elapsedRealtime()
        val before = heapUsed()
        clearImages?.invoke()
        EpgEngine.trim(if (severe) 20 else 120)
        if (severe) ChannelEngine.clear()
        if (severe) main.post {
            val s = state ?: return@post
            // keep the list that is playing / shown; the others reload by themselves
            val keepCat = s.playList.firstOrNull()?.categoryId.orEmpty()
            s.items.keys.filter { keepCat.isEmpty() || !it.endsWith("|$keepCat") }.drop(if (s.screen == Screen.PLAYER) 0 else 3).forEach { s.items.remove(it) }
        }
        Runtime.getRuntime().gc()
        lastFreedMb = ((before - heapUsed()) / (1024 * 1024)).coerceAtLeast(0)
        cleans++
        lastReason = reason
        Diag.log("Memory manager: $reason → freed $lastFreedMb MB" + if (severe) " (deep)" else "")
    }

    /** Delete temporary files older than three days (the picture cache manages itself). */
    private fun sweepDisk(ctx: Context) {
        val limit = System.currentTimeMillis() - 3L * 24 * 3600 * 1000
        var freed = 0L
        fun walk(f: java.io.File) {
            if (f.isDirectory) f.listFiles()?.forEach { walk(it) }
            else if (f.lastModified() < limit) { val l = f.length(); if (f.delete()) freed += l }
        }
        ctx.cacheDir.listFiles()?.filter { it.name != "img" }?.forEach { walk(it) }
        if (freed > 0) Diag.log("Memory manager: old temporary files deleted (${freed / 1024} KB)")
    }
}
