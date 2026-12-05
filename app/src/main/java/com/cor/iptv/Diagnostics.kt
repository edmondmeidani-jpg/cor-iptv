package com.cor.iptv

import android.content.Context
import android.os.Build
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Diagnostics: startup times, buffering, dropped frames, network / decoder errors, crash reports and
 * performance. Everything stays on the device; "Export" shares a plain text report the user chooses to send.
 */
object Diag {
    private lateinit var dir: File
    private val events = ArrayDeque<String>()
    private val lock = Any()

    var appStartMs = 0L
    var firstScreenMs = 0L
    val startups = ArrayList<Long>()      // channel start times (ms), last 50
    var stalls = 0
    var stallMs = 0L
    var dropped = 0
    var netErrors = 0
    var decoderErrors = 0
    var otherErrors = 0
    var reconnects = 0
    var plays = 0

    fun init(ctx: Context) {
        dir = File(ctx.filesDir, "diag").apply { mkdirs() }
        appStartMs = android.os.SystemClock.elapsedRealtime()
        // Crash reports: save the stack trace, then let Android handle the crash as usual.
        val prev = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            runCatching {
                val f = File(dir, "crash_" + System.currentTimeMillis() + ".txt")
                f.writeText(header(ctx) + "\nThread: " + t.name + "\n\n" + android.util.Log.getStackTraceString(e))
                // keep only the last 10 crash files
                dir.listFiles { x -> x.name.startsWith("crash_") }?.sortedBy { it.name }?.dropLast(10)?.forEach { it.delete() }
            }
            prev?.uncaughtException(t, e)
        }
    }

    fun log(msg: String) {
        val line = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date()) + "  " + msg
        synchronized(lock) {
            events.addLast(line)
            while (events.size > 200) events.removeFirst()
        }
    }

    fun firstScreen() {
        if (firstScreenMs == 0L && appStartMs > 0) {
            firstScreenMs = android.os.SystemClock.elapsedRealtime() - appStartMs
            log("App ready in ${firstScreenMs} ms")
        }
    }

    fun channelStarted(ms: Long, name: String) {
        synchronized(lock) {
            startups.add(ms)
            while (startups.size > 50) startups.removeAt(0)
        }
        plays++
        log("Start $ms ms · $name")
    }

    /** Freeze Doctor results: how many freezes came from each cause. */
    val causes = java.util.concurrent.ConcurrentHashMap<String, Int>()
    fun cause(c: String, detail: String) {
        causes[c] = (causes[c] ?: 0) + 1
        log("Freeze doctor: $c · $detail")
    }

    fun error(code: Int, name: String) {
        when (code) {
            in 2000..2999 -> netErrors++
            in 4000..4999 -> decoderErrors++
            else -> otherErrors++
        }
        log("Error $name")
    }

    val avgStartup: Long get() = synchronized(lock) { if (startups.isEmpty()) 0 else startups.sum() / startups.size }
    val lastStartup: Long get() = synchronized(lock) { startups.lastOrNull() ?: 0 }

    fun crashCount(): Int = if (::dir.isInitialized) dir.listFiles { x -> x.name.startsWith("crash_") }?.size ?: 0 else 0

    fun appMemoryMb(): Long {
        val rt = Runtime.getRuntime()
        return (rt.totalMemory() - rt.freeMemory()) / (1024 * 1024)
    }

    fun clear() {
        synchronized(lock) { events.clear(); startups.clear() }
        stalls = 0; stallMs = 0; dropped = 0; netErrors = 0; decoderErrors = 0; otherErrors = 0; reconnects = 0; plays = 0
        causes.clear()
        if (::dir.isInitialized) dir.listFiles()?.forEach { it.delete() }
    }

    private fun header(ctx: Context): String {
        val v = runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName }.getOrNull() ?: "?"
        return "COR IPTV PREMIUM $v\n" +
            "Device: ${Build.MANUFACTURER} ${Build.MODEL} · Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})\n" +
            "Time: " + SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
    }

    /** The full report shared by "Export diagnostics" (no portal addresses or passwords in it). */
    fun report(ctx: Context, opt: SmartOptimizer.Summary?): String {
        val sb = StringBuilder(header(ctx)).append("\n\n")
        sb.append("== Performance ==\n")
        sb.append("App start: ${firstScreenMs} ms\n")
        sb.append("Channel start: last ${lastStartup} ms · average ${avgStartup} ms · plays $plays\n")
        sb.append("Buffering: $stalls stalls · ${stallMs / 1000} s total\n")
        sb.append("Dropped frames: $dropped\n")
        sb.append("Errors: network $netErrors · decoder $decoderErrors · other $otherErrors · reconnects $reconnects\n")
        sb.append("App memory: ${appMemoryMb()} MB\n")
        if (causes.isNotEmpty()) sb.append("Freeze causes: " + causes.entries.joinToString(" · ") { it.key + " " + it.value } + "\n")
        if (opt != null) {
            sb.append("\n== Smart Auto Optimization ==\n")
            opt.lines.forEach { sb.append(it).append('\n') }
        }
        sb.append("\n== Events ==\n")
        synchronized(lock) { events.forEach { sb.append(it).append('\n') } }
        if (::dir.isInitialized) {
            dir.listFiles { x -> x.name.startsWith("crash_") }?.sortedByDescending { it.name }?.take(3)?.forEach {
                sb.append("\n== Crash ").append(it.name).append(" ==\n").append(it.readText().take(6000)).append('\n')
            }
        }
        // never leak credentials
        return sb.toString().replace(Regex("(password|username|mac|token|play_token)=[^&\\s]+", RegexOption.IGNORE_CASE), "$1=***")
    }

    fun share(ctx: Context, text: String) {
        val i = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(android.content.Intent.EXTRA_SUBJECT, "COR IPTV PREMIUM – diagnostics")
            putExtra(android.content.Intent.EXTRA_TEXT, text)
        }
        runCatching {
            ctx.startActivity(android.content.Intent.createChooser(i, "COR IPTV PREMIUM").addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
        }.onFailure {
            // TVs often have no share target: copy to the clipboard instead.
            val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
            cm.setPrimaryClip(android.content.ClipData.newPlainText("COR IPTV PREMIUM", text))
        }
    }
}

/**
 * Smart Auto Optimization: brings the engines together. It looks at the device (RAM, cores, decoders, 4K support),
 * the connection, and past decoder errors, then picks the decoder, the buffer, the quality limit and the playback
 * settings, and keeps memory use low.
 */
object SmartOptimizer {
    data class Summary(val lines: List<String>, val maxHeight: Int, val preferSoftware: Boolean)

    private var cached: Summary? = null

    /** Can this device's decoders show 4K (H.264 or H.265)? */
    private fun supports4k(): Boolean = runCatching {
        val list = android.media.MediaCodecList(android.media.MediaCodecList.REGULAR_CODECS)
        list.codecInfos.any { ci ->
            !ci.isEncoder && ci.supportedTypes.any { t ->
                (t.equals("video/avc", true) || t.equals("video/hevc", true)) &&
                    runCatching { ci.getCapabilitiesForType(t).videoCapabilities?.isSizeSupported(3840, 2160) == true }.getOrDefault(false)
            }
        }
    }.getOrDefault(false)

    fun analyze(ctx: Context, store: Store, force: Boolean = false): Summary {
        if (!force) cached?.let { return it }
        val eng = SmartEngine(ctx.applicationContext)
        eng.readMemory()
        eng.readNetwork()
        val am = ctx.getSystemService(Context.ACTIVITY_SERVICE) as android.app.ActivityManager
        val lowRam = am.isLowRamDevice || eng.ramTotalMb in 1..1600
        val cores = Runtime.getRuntime().availableProcessors()
        val isTv = (ctx.resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_TYPE_MASK) == android.content.res.Configuration.UI_MODE_TYPE_TELEVISION
        val k4 = supports4k()
        val maxH = when {
            !k4 || lowRam -> 1080
            else -> 0
        }
        val soft = store.preferSoftware
        val lines = listOf(
            "Device: " + (if (isTv) "TV" else "Phone/Tablet") + " · ${eng.ramTotalMb} MB RAM" + (if (lowRam) " (low)" else "") + " · $cores cores",
            "4K decoding: " + (if (k4) "yes" else "no → max 1080p"),
            "Decoder: " + (if (soft) "software first (hardware had errors)" else "hardware first, software fallback"),
            "Network: " + eng.network + (if (eng.bandwidthKbps > 0) " · ~" + eng.bandwidthKbps / 1000 + " Mb/s link" else ""),
            "Buffer: " + if (store.buffer == 3) "Smart · " + eng.profile().label else "manual",
            "Images in memory: " + (if (lowRam) "10%" else "20%") + " of app memory",
            "Recovery: auto reconnect " + (if (store.autoReconnect) "on" else "off") + " · fresh links for MAC · quality step-down",
        )
        return Summary(lines, maxH, soft).also { cached = it }
    }

    /** Called after a decoder error: on the second one, use the software decoder first from now on. */
    fun onDecoderError(store: Store) {
        store.decoderErrors = store.decoderErrors + 1
        if (store.decoderErrors >= 2 && !store.preferSoftware) {
            store.preferSoftware = true
            cached = null
            Diag.log("Smart: switched to software decoder after repeated decoder errors")
        }
    }
}
