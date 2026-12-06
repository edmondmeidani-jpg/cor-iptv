package com.cor.iptv

import android.content.Context
import androidx.annotation.OptIn
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.extractor.ts.DefaultTsPayloadReaderFactory
import kotlinx.coroutines.cancel
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.aspectRatio
import kotlinx.coroutines.launch

/** Wraps a data source and drops the Icy-MetaData request header, which some IPTV servers reject. */
@OptIn(UnstableApi::class)
class NoIcyFactory(private val inner: DataSource.Factory) : DataSource.Factory {
    override fun createDataSource(): DataSource {
        val d = inner.createDataSource()
        return object : DataSource by d {
            override fun open(dataSpec: DataSpec): Long =
                d.open(dataSpec.withRequestHeaders(dataSpec.httpRequestHeaders.filterKeys { !it.equals("Icy-MetaData", true) }))
        }
    }
}

data class StreamTry(val url: String, val mime: String?, val headers: Map<String, String>, val okhttp: Boolean, val urlIndex: Int = 0) {
    /** Describes "how" the stream was opened, without the channel itself. */
    val recipe: String get() = urlIndex.toString() + "|" + (mime ?: "") + "|" + (headers["User-Agent"] ?: "") + "|" + okhttp + (if (headers.containsKey("Referer")) "|r" else "")
}

/** Remembers, per portal, which way of opening streams worked last, so the next channel starts at once. */
object Recipes {
    private val mem = HashMap<Long, String>()
    fun get(portalId: Long, store: Store): String? = mem[portalId] ?: store.recipe(portalId)?.also { mem[portalId] = it }
    fun put(portalId: Long, store: Store, r: String) {
        if (mem[portalId] == r) return
        mem[portalId] = r
        store.setRecipe(portalId, r)
    }
}

/** Owns one ExoPlayer and tries every way of opening a stream until one works. */
@OptIn(UnstableApi::class)
class StreamController(ctx: Context, private val store: Store? = null) {
    /** Audio delay (ms, + = sound later) and subtitle delay (ms, + = later), changed live from the player options. */
    @Volatile var audioDelayMs: Int = store?.audioDelay ?: 0
    @Volatile var subDelayMs: Int = store?.subDelay ?: 0
    var aspect by mutableStateOf(store?.aspect ?: 0)

    /** COR SMART STABILITY ENGINE: network, buffer, memory, decoder and error watcher. */
    val engine = SmartEngine(ctx.applicationContext)
    private val bufMode = store?.buffer ?: 3

    // Start fast (0.5 s), then keep a buffer that depends on the "Buffer" option (Smart = chosen by the engine).
    private val smartProfile = if (bufMode == 3) engine.profile() else null
    private val bufferMs = when (bufMode) {
        4 -> intArrayOf(2_000, 30_000, 250, 1_000)   // minimal: picture as soon as a quarter second is in
        0 -> intArrayOf(8_000, 25_000, 500, 3_000)
        2 -> intArrayOf(30_000, 120_000, 1_000, 5_000)
        1 -> intArrayOf(15_000, 60_000, 500, 5_000)
        else -> intArrayOf(smartProfile!!.minMs, smartProfile.maxMs, smartProfile.startMs, smartProfile.afterStallMs)
    }
    val exo: ExoPlayer = ExoPlayer.Builder(ctx)
        .setLoadControl(
            DefaultLoadControl.Builder()
                .setBufferDurationsMs(bufferMs[0], bufferMs[1], bufferMs[2], bufferMs[3])
                .setPrioritizeTimeOverSizeThresholds(true)
                .setTargetBufferBytes(smartProfile?.bytes ?: if (bufMode == 2) 128 * 1024 * 1024 else 64 * 1024 * 1024)
                .build()
        )
        .setWakeMode(androidx.media3.common.C.WAKE_MODE_NETWORK)
        // Decoder fallback + live audio / subtitle delay.
        .setRenderersFactory(CorRenderers(ctx, this, store?.let { it.smartOpt && it.preferSoftware } == true))
        .build()
    private val autoReconnect: Boolean get() = store?.autoReconnect ?: true
    private val appCtx = ctx.applicationContext

    init {
        // Tunneled playback (Android TV): video goes straight from the decoder to the screen, smoother and lower delay
        (exo.trackSelector as? androidx.media3.exoplayer.trackselection.DefaultTrackSelector)?.let { ts ->
            ts.setParameters(ts.buildUponParameters().setTunnelingEnabled(store?.tunnel == true))
        }
        applyTrackPrefs()
        if (store?.afr == true) exo.videoChangeFrameRateStrategy = androidx.media3.common.C.VIDEO_CHANGE_FRAME_RATE_STRATEGY_ONLY_IF_SEAMLESS
        else exo.videoChangeFrameRateStrategy = androidx.media3.common.C.VIDEO_CHANGE_FRAME_RATE_STRATEGY_OFF
        exo.addAnalyticsListener(object : androidx.media3.exoplayer.analytics.AnalyticsListener {
            override fun onBandwidthEstimate(eventTime: androidx.media3.exoplayer.analytics.AnalyticsListener.EventTime, totalLoadTimeMs: Int, totalBytesLoaded: Long, bitrateEstimate: Long) {
                engine.bandwidthKbps = bitrateEstimate / 1000
            }
            override fun onDroppedVideoFrames(eventTime: androidx.media3.exoplayer.analytics.AnalyticsListener.EventTime, droppedFrames: Int, elapsedMs: Long) {
                Diag.dropped += droppedFrames
                if (bufMode != 3) { engine.dropped += droppedFrames; return }
                val cap = engine.onDropped(droppedFrames, exo.videoFormat?.height ?: 0)
                if (cap > 0) capQuality(cap)
            }
            override fun onLoadError(eventTime: androidx.media3.exoplayer.analytics.AnalyticsListener.EventTime, loadEventInfo: androidx.media3.exoplayer.source.LoadEventInfo, mediaLoadData: androidx.media3.exoplayer.source.MediaLoadData, error: java.io.IOException, wasCanceled: Boolean) {
                noteLoadError(error)
            }
            override fun onVideoDecoderInitialized(eventTime: androidx.media3.exoplayer.analytics.AnalyticsListener.EventTime, decoderName: String, initializedTimestampMs: Long, initializationDurationMs: Long) {
                engine.decoder = decoderName
            }
        })
    }

    /** Lower the highest allowed picture height (adaptive streams switch down by themselves). */
    private fun capQuality(h: Int) {
        val w = when (h) { 1080 -> 1920; 720 -> 1280; else -> 854 }
        exo.trackSelectionParameters = exo.trackSelectionParameters.buildUpon().setMaxVideoSize(w, h).build()
    }

    /** Fresh readings for the status panel. */
    fun refreshStats() {
        engine.bufferMs = (exo.bufferedPosition - exo.currentPosition).coerceAtLeast(0L)
        engine.readMemory()
        engine.readNetwork()
    }

    /** Resolution limit, preferred audio language and subtitles from the settings. */
    fun applyTrackPrefs() {
        val st = store ?: return
        val b = exo.trackSelectionParameters.buildUpon()
        when (st.maxRes) {
            0 -> b.clearVideoSizeConstraints()
            2160 -> b.setMaxVideoSize(3840, 2160)
            1080 -> b.setMaxVideoSize(1920, 1080)
            720 -> b.setMaxVideoSize(1280, 720)
            else -> b.setMaxVideoSize(854, 480)
        }
        b.setPreferredAudioLanguage(st.audioLang.ifBlank { null })
        when (st.subLang) {
            "off" -> b.setTrackTypeDisabled(androidx.media3.common.C.TRACK_TYPE_TEXT, true)
            "" -> b.setTrackTypeDisabled(androidx.media3.common.C.TRACK_TYPE_TEXT, false).setPreferredTextLanguage(null)
            else -> b.setTrackTypeDisabled(androidx.media3.common.C.TRACK_TYPE_TEXT, false).setPreferredTextLanguage(st.subLang)
        }
        // Smart Auto Optimization: no 4K on devices that can't decode it or have little RAM.
        if (st.maxRes == 0 && st.smartOpt) {
            val cap = SmartOptimizer.analyze(appCtx, st).maxHeight
            if (cap > 0) b.setMaxVideoSize(1920, cap)
        }
        exo.trackSelectionParameters = b.build()
    }
    private val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Main)
    /** MAC portals give a one-time link per connection: fetch a fresh one before every new try. */
    private var refresher: (suspend () -> List<String>)? = null
    private var loadGen = 0
    /**
     * Start drawing only at a real keyframe (clean picture). Some providers never mark their keyframes:
     * then the picture would stay frozen, so the freeze guard switches this on for the rest of the session.
     */
    private var allowNonIdr = false
    private var curPortal = -1L
    private fun extractors() = DefaultExtractorsFactory().setTsExtractorFlags(
        DefaultTsPayloadReaderFactory.FLAG_DETECT_ACCESS_UNITS or (if (allowNonIdr) DefaultTsPayloadReaderFactory.FLAG_ALLOW_NON_IDR_KEYFRAMES else 0)
    )

    // Freeze guard: is the picture (and the clock) really moving while the player says "playing"?
    private var lastFrames = -1
    private var framesStillSince = 0L
    private var lastPos = -1L
    private var posStillSince = 0L
    private var freezes = 0

    // ---------------- Freeze Doctor ----------------
    // When a channel freezes, find out whether the internet, the server, the decoder or the stream itself is at fault,
    // then use the recovery that fits that cause.
    enum class Cause(val key: String) { INTERNET("causeInternet"), SERVER("causeServer"), DECODER("causeDecoder"), STREAM("causeStream") }
    /** The cause being fixed right now (shown on the loading circle); null while playing normally. */
    var cause by mutableStateOf<Cause?>(null)
    var causeFix by mutableStateOf("")
    /** Last diagnosis, for the engine panel. */
    var lastDiag by mutableStateOf<Pair<Cause, String>?>(null)
    var diagCount by mutableIntStateOf(0)
    /** Read by the video renderer each time a decoder starts: true = swap the hardware/software preference. */
    @Volatile var softDecoder = false
    private var decoderSwaps = 0
    private var serverFails = 0
    private var serverFailAt = 0L
    private var waitingNet = false
    private var lastLoadErrAt = 0L
    private var lastLoadErr = ""
    private var lastBuffered = -1L
    private var bufferGrewAt = 0L

    private fun noteLoadError(e: java.io.IOException) {
        lastLoadErrAt = android.os.SystemClock.elapsedRealtime()
        var t: Throwable? = e
        var kind = "io"
        while (t != null) {
            when (t) {
                is androidx.media3.datasource.HttpDataSource.InvalidResponseCodeException -> { kind = "http " + t.responseCode; break }
                is java.net.SocketTimeoutException -> { kind = "timeout"; break }
                is java.net.UnknownHostException -> { kind = "dns"; break }
                is java.net.ConnectException -> { kind = "refused"; break }
            }
            t = t.cause
        }
        lastLoadErr = kind
    }

    private fun hasNetwork(): Boolean {
        if (android.os.Build.VERSION.SDK_INT < 23) return true
        val cm = appCtx.getSystemService(Context.CONNECTIVITY_SERVICE) as? android.net.ConnectivityManager ?: return true
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        return caps.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    /** The internet is up but slower than this channel needs. */
    private fun slowLink(): Boolean {
        val bw = engine.bandwidthKbps
        if (bw <= 0) return false
        val need = (exo.videoFormat?.bitrate ?: 0).let { if (it > 0) it / 1000 else 0 }
        return bw < 1_200 || (need > 0 && bw < need * 1.1)
    }

    /**
     * kind: "buffering" (no data comes), "picture" (frames stopped), "clock" (playback position stopped),
     * "ended" (server closed the stream), "error" (a loading error).
     */
    private fun diagnose(kind: String, now: Long): Cause {
        if (!hasNetwork()) return Cause.INTERNET
        if (kind == "ended") return Cause.SERVER
        val recentErr = now - lastLoadErrAt < 15_000
        if (recentErr && lastLoadErr == "dns") return Cause.INTERNET
        if (recentErr && (lastLoadErr.startsWith("http") || lastLoadErr == "refused")) return Cause.SERVER
        val dataFlowing = bufferGrewAt > 0 && now - bufferGrewAt < 4_000
        val clockRuns = posStillSince > 0 && now - posStillSince < 3_000
        return when (kind) {
            // data arrives and the sound/clock goes on, but no new pictures: the decoder, or a stream without clean keyframes
            "picture" -> when {
                dataFlowing || clockRuns -> if (!allowNonIdr) Cause.STREAM else Cause.DECODER
                slowLink() -> Cause.INTERNET
                else -> Cause.SERVER
            }
            // data arrives but the playback clock is stuck: broken timestamps in the stream
            "clock" -> if (dataFlowing) Cause.STREAM else if (slowLink()) Cause.INTERNET else Cause.SERVER
            else -> if (slowLink() || (recentErr && lastLoadErr == "timeout" && engine.bandwidthKbps in 1..3_000)) Cause.INTERNET else Cause.SERVER
        }
    }

    /** Use the recovery that fits the cause. */
    private fun recover(c: Cause, why: String) {
        val now = android.os.SystemClock.elapsedRealtime()
        freezes++
        diagCount++
        engine.reconnects++
        Diag.reconnects++
        cause = c
        buffering = true
        framesStillSince = 0L; posStillSince = 0L; lastFrames = -1; lastPos = -1L
        startedAt = now
        when (c) {
            Cause.INTERNET -> if (!hasNetwork()) {
                // nothing to do until the connection is back: the network watcher (or the watchdog) resumes it
                causeFix = "fixWaitNet"
                waitingNet = true
                exo.stop()
            } else {
                // connected but too slow for this quality: one step lower, then reconnect
                causeFix = "fixLower"
                val h = exo.videoFormat?.height ?: 0
                if (h > 480) capQuality(engine.lower(h, "internet"))
                startFresh(attempt, keepReady = true)
            }
            Cause.SERVER -> {
                if (now - serverFailAt > 90_000) serverFails = 0
                serverFails++; serverFailAt = now
                if (serverFails >= 3 && candidates.size > 1) {
                    // this way of opening it keeps failing: try the next one (other address, player identity or HTTP stack)
                    causeFix = "fixNextSource"
                    serverFails = 0
                    startFresh((attempt + 1) % candidates.size, keepReady = true)
                } else {
                    // a fresh connection (and for MAC portals a fresh link), with a short pause after repeated failures
                    causeFix = "fixNewLink"
                    val wait = if (serverFails <= 1) 0L else minOf(1_000L * serverFails, 4_000L)
                    main.postDelayed({ if (!released) startFresh(attempt, keepReady = true) }, wait)
                }
            }
            Cause.DECODER -> {
                causeFix = "fixDecoder"
                decoderSwaps++
                softDecoder = !softDecoder
                val h = exo.videoFormat?.height ?: 0
                if (decoderSwaps >= 2 && h > 1080 && engine.capHeight == 0) capQuality(engine.lower(h, "decoder"))
                startFresh(attempt, keepReady = true)
            }
            Cause.STREAM -> {
                causeFix = "fixKeyframe"
                allowNonIdr = true
                startFresh(attempt, keepReady = true)
            }
        }
        lastDiag = c to causeFix
        engine.lastAction = c.name.lowercase() + " → " + causeFix
        Diag.cause(c.name, "$why → $causeFix" + if (lastLoadErr.isNotEmpty() && now - lastLoadErrAt < 15_000) " ($lastLoadErr)" else "")
    }
    private var endedSince = 0L
    /** This channel started from a link prepared in advance: if that link has gone stale, fetch a fresh one once. */
    private var prepared = false
    private var freshTries = 0
    private var startedAt = 0L
    private var firstFrame = false

    var zoom by mutableStateOf(false)
    var buffering by mutableStateOf(true)
    var playing by mutableStateOf(false)
    var failed by mutableStateOf(false)
    var lastError by mutableStateOf("")
    var log by mutableStateOf<List<String>>(emptyList())
    var attempt by mutableIntStateOf(0)
    var total by mutableIntStateOf(0)
    private var candidates: List<StreamTry> = emptyList()
    private var released = false
    private var onWorked: ((String) -> Unit)? = null
    private var readyOnce = false
    private var reconnects = 0
    private val main = android.os.Handler(android.os.Looper.getMainLooper())
    private var bufferingSince = 0L
    private var stallStart = 0L
    private var loadStart = 0L
    private var loadName = ""
    private var netCallback: Any? = null

    /** Watchdog: a stream that hangs in "loading" is restarted instead of spinning forever. */
    private val watchdog = object : Runnable {
        override fun run() {
            if (released) return
            val now = android.os.SystemClock.elapsedRealtime()
            val b = exo.bufferedPosition
            if (lastBuffered >= 0 && b > lastBuffered + 150) bufferGrewAt = now
            lastBuffered = b
            if (waitingNet) {
                // waiting for the internet: resume as soon as it is back (the network callback usually does it first)
                if (hasNetwork()) { waitingNet = false; startFresh(attempt, keepReady = readyOnce) }
                main.postDelayed(this, 2_000)
                return
            }
            if (candidates.isNotEmpty() && !failed && exo.playbackState == Player.STATE_BUFFERING && bufferingSince > 0) {
                val stuck = now - bufferingSince
                if (readyOnce && autoReconnect && stuck > 8_000) {
                    // was playing, now stuck loading: find out why, then fix that
                    bufferingSince = now
                    recover(diagnose("buffering", now), "loading stuck")
                } else if (!readyOnce && !hasNetwork()) {
                    bufferingSince = now
                    recover(Cause.INTERNET, "no internet")
                } else if (!readyOnce && stuck > (if (refresher != null) 8_000 else 15_000)) {
                    // never started: try the next way of opening it
                    bufferingSince = now
                    Diag.log("Try ${attempt + 1}/${candidates.size}: no picture after ${stuck / 1000} s" + (candidates.getOrNull(attempt)?.let { c -> " · " + (if (c.okhttp) "okhttp" else "default") + " · headers " + c.headers.keys.joinToString("+") } ?: ""))
                    startFresh(attempt + 1)
                }
            }
            // The server closed the live stream (state ENDED) or the player fell idle on its own:
            // the last picture would stay frozen forever, so reconnect.
            if (candidates.isNotEmpty() && !failed && readyOnce && autoReconnect && exo.playWhenReady &&
                (exo.playbackState == Player.STATE_ENDED || exo.playbackState == Player.STATE_IDLE)) {
                if (endedSince == 0L) endedSince = now
                else if (now - endedSince > 3_000) { endedSince = 0L; recover(diagnose("ended", now), "stream closed") }
            } else endedSince = 0L
            checkFrozen(now)
            main.postDelayed(this, 2_000)
        }
    }

    private fun checkFrozen(now: Long) {
        if (candidates.isEmpty() || failed || !exo.playWhenReady || exo.playbackState != Player.STATE_READY) {
            framesStillSince = 0L; posStillSince = 0L; lastFrames = -1; lastPos = -1L
            return
        }
        val hasVideo = exo.videoFormat != null
        // 1) the picture never appeared although sound/clock run: provider without marked keyframes
        if (hasVideo && !firstFrame && startedAt > 0 && now - startedAt > 3_500 && !allowNonIdr) {
            if (curPortal >= 0) store?.setNonIdr(curPortal)
            recover(Cause.STREAM, "no picture after 3.5 s")
            return
        }
        // a recovery that worked: playing again
        if (cause != null && firstFrame && now - startedAt > 4_000) { cause = null; causeFix = ""; waitingNet = false }
        val p = exo.currentPosition
        if (p != lastPos) { lastPos = p; posStillSince = now }
        // 2) the picture stopped moving
        val counters = exo.videoDecoderCounters
        if (hasVideo && counters != null) {
            counters.ensureUpdated()
            val f = counters.renderedOutputBufferCount
            if (f != lastFrames) { lastFrames = f; framesStillSince = now }
            else if (framesStillSince > 0 && now - framesStillSince > 5_000) { recover(diagnose("picture", now), "picture frozen"); return }
        }
        // 3) the clock stopped (sound and picture both stuck)
        if (posStillSince > 0 && now - posStillSince > 6_000) recover(diagnose("clock", now), "playback stuck")
    }


    /** When the Wi-Fi / internet comes back, resume the channel by itself. */
    private fun watchNetwork() {
        if (android.os.Build.VERSION.SDK_INT < 24) return
        val cm = appCtx.getSystemService(Context.CONNECTIVITY_SERVICE) as? android.net.ConnectivityManager ?: return
        val cb = object : android.net.ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: android.net.Network) {
                main.post {
                    if (released || candidates.isEmpty()) return@post
                    if (autoReconnect && (waitingNet || failed || exo.playbackState == Player.STATE_IDLE || exo.playbackState == Player.STATE_BUFFERING)) {
                        failed = false
                        waitingNet = false
                        startFresh(if (readyOnce) attempt else 0, keepReady = readyOnce)
                    }
                }
            }
        }
        runCatching { cm.registerDefaultNetworkCallback(cb); netCallback = cb }
    }

    init {
        main.postDelayed(watchdog, 2_000)
        exo.addListener(object : Player.Listener {
            override fun onRenderedFirstFrame() {
                firstFrame = true
                if (tFrame < 0 && t0 > 0) {
                    tFrame = android.os.SystemClock.elapsedRealtime() - t0
                    Diag.log("Start: link ${tLink} ms · ready ${tReady} ms · picture ${tFrame} ms · try ${attempt + 1}/${total} · " + (if (allowNonIdr) "keyframe-free" else "keyframe"))
                }
            }
        })
        watchNetwork()
        exo.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(st: Int) {
                if (st == Player.STATE_ENDED && readyOnce && autoReconnect && !released && candidates.isNotEmpty()) {
                    // live channels never "end": the server dropped the connection, so open it again right away
                    Diag.log("Stream ended by server, reconnecting")
                    engine.lastAction = "server closed → reconnect"
                    main.post { if (!released && exo.playbackState == Player.STATE_ENDED) recover(diagnose("ended", android.os.SystemClock.elapsedRealtime()), "stream ended") }
                }
                buffering = st == Player.STATE_BUFFERING || (st == Player.STATE_IDLE && !failed)
                if (st == Player.STATE_BUFFERING && readyOnce && bufferingSince == 0L && bufMode == 3) {
                    val cap = engine.onStall(exo.videoFormat?.height ?: 0)
                    if (cap > 0) capQuality(cap)
                }
                bufferingSince = if (st == Player.STATE_BUFFERING) (if (bufferingSince == 0L) android.os.SystemClock.elapsedRealtime() else bufferingSince) else 0L
                if (st == Player.STATE_BUFFERING && readyOnce && stallStart == 0L) { stallStart = android.os.SystemClock.elapsedRealtime(); Diag.stalls++ }
                if (st == Player.STATE_READY && stallStart > 0L) { Diag.stallMs += android.os.SystemClock.elapsedRealtime() - stallStart; stallStart = 0L }
                if (st == Player.STATE_READY && !readyOnce && loadStart > 0L) {
                    Diag.channelStarted(android.os.SystemClock.elapsedRealtime() - loadStart, loadName); loadStart = 0L
                    if (tReady < 0 && t0 > 0) tReady = android.os.SystemClock.elapsedRealtime() - t0
                }
                if (st == Player.STATE_READY) {
                    failed = false
                    readyOnce = true
                    reconnects = 0
                    candidates.getOrNull(attempt)?.let { c -> onWorked?.invoke(c.recipe) }
                }
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                playing = isPlaying
            }

            override fun onPlayerError(error: PlaybackException) {
                if (released) return
                engine.errors++
                Diag.error(error.errorCode, error.errorCodeName)
                if (error.errorCode in 4000..4999 && store != null && store.smartOpt) SmartOptimizer.onDecoderError(store)
                // The picture is too big for this TV's decoder: drop to 1080p and try again.
                if (error.errorCode == PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES && engine.capHeight == 0) {
                    engine.capHeight = 1080
                    engine.lastAction = "4K → 1080p (decoder)"
                    capQuality(1080)
                    startFresh(attempt, keepReady = readyOnce)
                    return
                }
                // Live HLS fell behind: jump back to the live edge.
                if (error.errorCode == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW) {
                    exo.seekToDefaultPosition()
                    exo.prepare()
                    return
                }
                // The stream was playing and dropped: never give up. Reconnect with a short pause;
                // every 4th failure try the next way of opening it (and wrap around).
                if (readyOnce && autoReconnect) {
                    val now = android.os.SystemClock.elapsedRealtime()
                    when {
                        // no connection at all: wait for it instead of burning through retries
                        !hasNetwork() -> { recover(Cause.INTERNET, error.errorCodeName); return }
                        // the decoder failed: swap hardware/software and go on
                        error.errorCode in 4000..4999 -> { recover(Cause.DECODER, error.errorCodeName); return }
                        // the data was broken (bad container / timestamps)
                        error.errorCode in 3000..3999 -> { recover(Cause.STREAM, error.errorCodeName); return }
                        else -> { recover(diagnose("error", now), error.errorCodeName); return }
                    }
                }
                // MAC portal refused this link (expired / session closed): ask the portal for a new one before trying other ways
                val httpRefused = Regex("(401|403|404|444|458|509|5\\d\\d)").containsMatchIn(lastLoadErr) && android.os.SystemClock.elapsedRealtime() - lastLoadErrAt < 10_000
                if (!readyOnce && refresher != null && httpRefused && freshTries < 2) {
                    freshTries++
                    Diag.log("Portal refused the link ($lastLoadErr), asking for a new one")
                    main.postDelayed({ if (!released) startFresh(attempt) }, 1_500L * freshTries)
                    return
                }
                // Still refused after fresh links: the server is closing the door (444 = no answer). Trying other ways
                // only adds connections and can get the device blocked for a while, so stop and say why.
                val otherAddressLeft = candidates.getOrNull(attempt)?.let { c -> candidates.drop(attempt + 1).any { it.urlIndex != c.urlIndex } } == true
                if (!readyOnce && refresher != null && httpRefused && lastLoadErr.contains("444") && !otherAddressLeft) {
                    Diag.log("Server keeps refusing (444): stop retrying")
                    lastError = "HTTP 444 · " + (appCtx.getString(R.string.err444))
                    failed = true
                    buffering = false
                    exo.stop()
                    return
                }
                if (prepared && !readyOnce && attempt == 0 && refresher != null) {
                    prepared = false
                    Diag.log("Prepared link expired, asking for a new one")
                    startFresh(0)
                    return
                }
                val cause = error.cause?.message?.take(120) ?: ""
                lastError = error.errorCodeName + if (cause.isNotBlank()) " · $cause" else ""
                candidates.getOrNull(attempt)?.let { c ->
                    val host = Regex("^https?://([^/]+)").find(c.url)?.groupValues?.get(1) ?: "?"
                    val code = Regex("(\\d{3})").find(cause)?.value ?: error.errorCodeName.removePrefix("ERROR_CODE_")
                    val kind = c.url.substringAfterLast('.').take(4).let { if (it.length <= 4 && !it.contains('/')) it else "" }
                    log = (log + "$host ${if (kind.isNotEmpty()) ".$kind " else ""}→ $code").takeLast(12)
                    Diag.log("Try ${attempt + 1}/${candidates.size} failed: $host → $code · " + (if (c.okhttp) "okhttp" else "default") + (c.mime?.let { " $it" } ?: "") + " · headers " + c.headers.keys.joinToString("+"))
                }
                startFresh(attempt + 1)
            }
        })
    }

    /** Key of what is playing now (channel or episode); "" when stopped. */
    var currentKey = ""
        private set
    /** Where the start time goes (ms since OK): portal link, stream ready, first picture. -1 = not yet. */
    var tLink by androidx.compose.runtime.mutableLongStateOf(-1L)
    var tReady by androidx.compose.runtime.mutableLongStateOf(-1L)
    var tFrame by androidx.compose.runtime.mutableLongStateOf(-1L)
    private var t0 = 0L
    val isReleased: Boolean get() = released

    /** Stop and forget the current stream, keep the player itself for the next one (no rebuild). */
    fun stopAll() {
        currentKey = ""
        candidates = emptyList()
        failed = false
        exo.stop()
        exo.clearMediaItems()
    }

    suspend fun load(state: AppState, item: Item?, series: Item?, episode: Episode?) {
        if (released) return
        // Same channel already playing (e.g. the preview -> full screen, or back to the list): keep it, no reconnect.
        val key = episode?.let { "EP:" + it.id } ?: item?.key.orEmpty()
        if (key.isNotEmpty() && key == currentKey && !failed && candidates.isNotEmpty() &&
            (exo.playbackState == Player.STATE_READY || exo.playbackState == Player.STATE_BUFFERING)) {
            exo.playWhenReady = true
            Diag.log("Same stream kept (no reconnect): " + (item?.name ?: ""))
            return
        }
        currentKey = key
        t0 = android.os.SystemClock.elapsedRealtime(); tLink = -1L; tReady = -1L; tFrame = -1L
        freezes = 0
        endedSince = 0L
        prepared = false
        freshTries = 0
        cause = null; causeFix = ""; waitingNet = false
        serverFails = 0; decoderSwaps = 0; softDecoder = false
        loadStart = android.os.SystemClock.elapsedRealtime()
        loadName = episode?.title ?: item?.name ?: ""
        Diag.log("Open: " + loadName)
        stallStart = 0L
        main.removeCallbacksAndMessages(null)
        main.postDelayed(watchdog, 2_000)
        bufferingSince = 0L
        exo.stop()
        failed = false
        buffering = true
        lastError = ""
        log = emptyList()
        val p = state.provider()
        val urls = try {
            when {
                p == null -> emptyList()
                item != null && item.isReplay -> item.url.split('\n').filter { it.isNotBlank() }
                episode != null && series != null -> p.episodeUrls(series, episode)
                // Channel Engine: use the address prepared while the previous channel played
                item != null -> ChannelEngine.take(state, item)?.also { prepared = true } ?: p.streamUrls(item)
                else -> emptyList()
            }
        } catch (e: Exception) {
            lastError = e.message ?: ""
            emptyList()
        }
        tLink = android.os.SystemClock.elapsedRealtime() - t0
        if (urls.isEmpty() || p == null) {
            candidates = emptyList()
            total = 0
            failed = true
            buffering = false
            return
        }
        val h = p.playHeaders()
        val isMac = state.activePortal?.kind == PortalKind.MAC
        loadGen++
        refresher = if (isMac && item?.isReplay != true) ({
            when {
                episode != null && series != null -> p.episodeUrls(series, episode)
                item != null -> p.streamUrls(item)
                else -> emptyList()
            }
        }) else null
        val list = ArrayList<StreamTry>()
        if (isMac) {
            // MAC portal: open the stream like a MAG box / StbEmu does. The stream server only gets the box
            // User-Agent and the mac cookie; the portal-only headers (Referer, X-User-Agent) make some servers
            // refuse or never answer. Every try asks the portal for a new one-time link (startFresh).
            val hMin = h.filterKeys { it == "User-Agent" || it == "Cookie" }
            val hUa = h.filterKeys { it == "User-Agent" }
            // ways per address, then taken in turns (1st way of each address first) so a second address
            // (the channel's own one / the portal link) is tried early, not after every way of the first
            val per = urls.mapIndexed { i, u ->
                val l = ArrayList<StreamTry>()
                val noExt = !Regex("\\.[a-zA-Z0-9]{2,4}(\\?|$)").containsMatchIn(u.substringAfterLast('/'))
                if (u.substringBefore('?').endsWith(".mpd", true)) l += StreamTry(u, MimeTypes.APPLICATION_MPD, hMin, okhttp = false, urlIndex = i)
                l += StreamTry(u, null, hMin, okhttp = false, urlIndex = i)
                if (u.contains(".m3u8") || noExt) l += StreamTry(u, MimeTypes.APPLICATION_M3U8, hMin, okhttp = false, urlIndex = i)
                l += StreamTry(u, null, hUa, okhttp = true, urlIndex = i)
                l += StreamTry(u, null, h, okhttp = false, urlIndex = i)
                l
            }
            for (k in 0 until (per.maxOfOrNull { it.size } ?: 0)) per.forEach { l -> l.getOrNull(k)?.let { list += it } }
        } else {
        // DASH (.mpd) addresses: tell the player it is DASH from the start
        urls.forEachIndexed { i, u -> if (u.substringBefore('?').endsWith(".mpd", true)) list += StreamTry(u, MimeTypes.APPLICATION_MPD, h, okhttp = false, urlIndex = i) }
        urls.forEachIndexed { i, u -> list += StreamTry(u, null, h, okhttp = false, urlIndex = i) }
        urls.forEachIndexed { i, u -> Net.ALT_PLAYER_UAS.forEach { ua -> list += StreamTry(u, null, mapOf("User-Agent" to ua), okhttp = false, urlIndex = i) } }
        urls.forEachIndexed { i, u ->
            if (u.contains(".m3u8") || !Regex("\\.[a-zA-Z0-9]{2,4}(\\?|$)").containsMatchIn(u.substringAfterLast('/')))
                list += StreamTry(u, MimeTypes.APPLICATION_M3U8, h, okhttp = false, urlIndex = i)
        }
        urls.forEachIndexed { i, u -> list += StreamTry(u, null, h, okhttp = true, urlIndex = i) }
        }
        val portalId = state.activePortal?.id ?: -1L
        curPortal = portalId
        // learned from earlier channels of this portal: start straight in keyframe mode (no 3-6 s black wait)
        // MAC portal live channels: show the picture from the first frame that can be drawn instead of waiting
        // seconds for a full keyframe (MAG boxes / StbEmu do the same)
        allowNonIdr = item?.section == Section.LIVE && (isMac || state.store.nonIdr(portalId))
        val known = Recipes.get(portalId, state.store)
        val learned = list.distinct().let { l -> if (known == null) l else l.filter { it.recipe == known } + l.filter { it.recipe != known } }
        // Stream format chosen in the settings (like TiviMate): MPEG-TS or HLS first
        fun isHls(c: StreamTry) = c.mime == MimeTypes.APPLICATION_M3U8 || c.url.contains(".m3u8")
        val ordered = when (state.store.streamFmt) {
            1 -> learned.sortedBy { if (isHls(it)) 1 else 0 }
            2 -> learned.sortedBy { if (isHls(it)) 0 else 1 }
            else -> learned
        }
        onWorked = { r -> Recipes.put(portalId, state.store, r) }
        candidates = ordered
        total = candidates.size
        start(0)
    }

    fun retry() {
        if (candidates.isEmpty()) return
        failed = false
        startFresh(0)
    }

    /** Like start(), but for MAC portals first asks the portal for a new one-time link. */
    private fun startFresh(i: Int, keepReady: Boolean = false) {
        val r = refresher
        if (r == null || i >= candidates.size) { start(i, keepReady); return }
        val gen = loadGen
        buffering = true
        scope.launch {
            val fresh = try { r() } catch (e: Exception) { if (e is kotlinx.coroutines.CancellationException) throw e; null }
            if (released || gen != loadGen) return@launch
            if (!fresh.isNullOrEmpty()) candidates = candidates.map { c -> fresh.getOrNull(c.urlIndex)?.let { c.copy(url = it) } ?: c }
            start(i, keepReady)
        }
    }

    private fun start(i: Int, keepReady: Boolean = false) {
        if (released) return
        firstFrame = false
        lastBuffered = -1L; bufferGrewAt = 0L
        startedAt = android.os.SystemClock.elapsedRealtime()
        framesStillSince = 0L; posStillSince = 0L; lastFrames = -1; lastPos = -1L
        if (!keepReady) {
            readyOnce = false
            reconnects = 0
        }
        attempt = i
        if (i >= candidates.size) {
            failed = true
            buffering = false
            return
        }
        val c = candidates[i]
        val ua = c.headers["User-Agent"] ?: Net.PLAYER_UA
        val extra = c.headers - "User-Agent"
        val ds: DataSource.Factory = if (c.okhttp) {
            OkHttpDataSource.Factory(Net.client).setUserAgent(ua).setDefaultRequestProperties(extra)
        } else {
            DefaultHttpDataSource.Factory()
                .setUserAgent(ua)
                .setDefaultRequestProperties(extra)
                .setAllowCrossProtocolRedirects(true)
                .setConnectTimeoutMs(5_000)
                .setReadTimeoutMs(10_000)
        }
        val b = MediaItem.Builder().setUri(c.url)
        if (c.mime != null) b.setMimeType(c.mime)
        exo.setMediaSource(DefaultMediaSourceFactory(NoIcyFactory(ds), extractors()).createMediaSource(b.build()))
        exo.prepare()
        exo.playWhenReady = true
    }

    fun release() {
        released = true
        scope.cancel()
        main.removeCallbacksAndMessages(null)
        if (android.os.Build.VERSION.SDK_INT >= 24) {
            (netCallback as? android.net.ConnectivityManager.NetworkCallback)?.let { cb ->
                runCatching { (appCtx.getSystemService(Context.CONNECTIVITY_SERVICE) as android.net.ConnectivityManager).unregisterNetworkCallback(cb) }
            }
        }
        exo.release()
    }
}

@OptIn(UnstableApi::class)
@androidx.compose.runtime.Composable
fun StreamSurface(ctrl: StreamController, modifier: androidx.compose.ui.Modifier) {
    val fixed = when (ctrl.aspect) { 3 -> 16f / 9f; 4 -> 4f / 3f; else -> 0f }
    androidx.compose.foundation.layout.Box(modifier, contentAlignment = androidx.compose.ui.Alignment.Center) {
        androidx.compose.ui.viewinterop.AndroidView(
            factory = { c ->
                androidx.media3.ui.PlayerView(c).apply {
                    useController = false
                    player = ctrl.exo
                    resizeMode = androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FIT
                    keepScreenOn = true
                    setFocusable(false)
                }
            },
            onRelease = { v -> v.player = null },
            update = { v ->
                if (v.player !== ctrl.exo) v.player = ctrl.exo
                v.resizeMode = when (ctrl.aspect) {
                    1 -> androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                    2, 3, 4 -> androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FILL
                    else -> androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FIT
                }
            },
            modifier = if (fixed > 0f) androidx.compose.ui.Modifier.fillMaxSize().aspectRatio(fixed, matchHeightConstraintsFirst = true)
            else androidx.compose.ui.Modifier.fillMaxSize(),
        )
    }
}

/** Renderers with decoder fallback, a video clock offset (= audio delay) and delayed subtitles. */
@OptIn(UnstableApi::class)
class CorRenderers(ctx: Context, private val ctrl: StreamController, private val preferSoftware: Boolean = false) : androidx.media3.exoplayer.DefaultRenderersFactory(ctx) {
    init { setEnableDecoderFallback(true) }

    override fun buildVideoRenderers(
        context: Context,
        extensionRendererMode: Int,
        mediaCodecSelector: androidx.media3.exoplayer.mediacodec.MediaCodecSelector,
        enableDecoderFallback: Boolean,
        eventHandler: android.os.Handler,
        eventListener: androidx.media3.exoplayer.video.VideoRendererEventListener,
        allowedVideoJoiningTimeMs: Long,
        out: java.util.ArrayList<androidx.media3.exoplayer.Renderer>,
    ) {
        // Smart decoder choice: after repeated hardware decoder errors, try the software decoders first.
        // Freeze Doctor: when the decoder is at fault the controller flips softDecoder, and the next decoder start
        // uses the other kind (hardware ↔ software).
        val selector = androidx.media3.exoplayer.mediacodec.MediaCodecSelector { mime, secure, tunneling ->
            val l = mediaCodecSelector.getDecoderInfos(mime, secure, tunneling)
            if (preferSoftware != ctrl.softDecoder) l.sortedBy { if (it.softwareOnly) 0 else 1 } else l
        }
        out.add(object : androidx.media3.exoplayer.video.MediaCodecVideoRenderer(
            context, androidx.media3.exoplayer.mediacodec.DefaultMediaCodecAdapterFactory(), selector,
            allowedVideoJoiningTimeMs, enableDecoderFallback, eventHandler, eventListener, 50,
        ) {
            // Showing the picture a little earlier / later than the sound = audio delay.
            override fun render(positionUs: Long, elapsedRealtimeUs: Long) {
                super.render(positionUs + ctrl.audioDelayMs * 1000L, elapsedRealtimeUs)
            }
        })
    }

    override fun buildTextRenderers(
        context: Context,
        output: androidx.media3.exoplayer.text.TextOutput,
        outputLooper: android.os.Looper,
        extensionRendererMode: Int,
        out: java.util.ArrayList<androidx.media3.exoplayer.Renderer>,
    ) {
        val h = android.os.Handler(outputLooper)
        val delayed = object : androidx.media3.exoplayer.text.TextOutput {
            override fun onCues(cueGroup: androidx.media3.common.text.CueGroup) {
                val d = ctrl.subDelayMs
                if (d <= 0) output.onCues(cueGroup) else h.postDelayed({ output.onCues(cueGroup) }, d.toLong())
            }
        }
        super.buildTextRenderers(context, delayed, outputLooper, extensionRendererMode, out)
    }
}
