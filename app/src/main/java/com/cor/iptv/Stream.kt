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

data class StreamTry(val url: String, val mime: String?, val headers: Map<String, String>, val okhttp: Boolean)

/** Owns one ExoPlayer and tries every way of opening a stream until one works. */
@OptIn(UnstableApi::class)
class StreamController(ctx: Context) {
    val exo: ExoPlayer = ExoPlayer.Builder(ctx)
        .setLoadControl(DefaultLoadControl.Builder().setBufferDurationsMs(15_000, 60_000, 1_500, 3_000).build())
        .build()
    private val extractors = DefaultExtractorsFactory().setTsExtractorFlags(
        DefaultTsPayloadReaderFactory.FLAG_ALLOW_NON_IDR_KEYFRAMES or DefaultTsPayloadReaderFactory.FLAG_DETECT_ACCESS_UNITS
    )

    var buffering by mutableStateOf(true)
    var playing by mutableStateOf(false)
    var failed by mutableStateOf(false)
    var lastError by mutableStateOf("")
    var attempt by mutableIntStateOf(0)
    var total by mutableIntStateOf(0)
    private var candidates: List<StreamTry> = emptyList()
    private var released = false

    init {
        exo.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(st: Int) {
                buffering = st == Player.STATE_BUFFERING || (st == Player.STATE_IDLE && !failed)
                if (st == Player.STATE_READY) failed = false
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                playing = isPlaying
            }

            override fun onPlayerError(error: PlaybackException) {
                val cause = error.cause?.message?.take(120) ?: ""
                lastError = error.errorCodeName + if (cause.isNotBlank()) " · $cause" else ""
                start(attempt + 1)
            }
        })
    }

    suspend fun load(state: AppState, item: Item?, series: Item?, episode: Episode?) {
        if (released) return
        exo.stop()
        failed = false
        buffering = true
        lastError = ""
        val p = state.provider()
        val urls = try {
            when {
                p == null -> emptyList()
                episode != null && series != null -> p.episodeUrls(series, episode)
                item != null -> p.streamUrls(item)
                else -> emptyList()
            }
        } catch (e: Exception) {
            lastError = e.message ?: ""
            emptyList()
        }
        if (urls.isEmpty() || p == null) {
            candidates = emptyList()
            total = 0
            failed = true
            buffering = false
            return
        }
        val h = p.playHeaders()
        val isMac = state.activePortal?.kind == PortalKind.MAC
        val list = ArrayList<StreamTry>()
        urls.forEach { list += StreamTry(it, null, h, okhttp = false) }
        if (!isMac) Net.ALT_PLAYER_UAS.forEach { ua -> list += StreamTry(urls.first(), null, mapOf("User-Agent" to ua), okhttp = false) }
        urls.filter { it.contains(".m3u8") || !Regex("\\.[a-zA-Z0-9]{2,4}(\\?|$)").containsMatchIn(it.substringAfterLast('/')) }
            .forEach { list += StreamTry(it, MimeTypes.APPLICATION_M3U8, h, okhttp = false) }
        urls.forEach { list += StreamTry(it, null, h, okhttp = true) }
        candidates = list.distinct()
        total = candidates.size
        start(0)
    }

    fun retry() {
        if (candidates.isEmpty()) return
        failed = false
        start(0)
    }

    private fun start(i: Int) {
        if (released) return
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
                .setConnectTimeoutMs(15_000)
                .setReadTimeoutMs(30_000)
        }
        val b = MediaItem.Builder().setUri(c.url)
        if (c.mime != null) b.setMimeType(c.mime)
        exo.setMediaSource(DefaultMediaSourceFactory(NoIcyFactory(ds), extractors).createMediaSource(b.build()))
        exo.prepare()
        exo.playWhenReady = true
    }

    fun release() {
        released = true
        exo.release()
    }
}

@OptIn(UnstableApi::class)
@androidx.compose.runtime.Composable
fun StreamSurface(ctrl: StreamController, modifier: androidx.compose.ui.Modifier) {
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
        modifier = modifier,
    )
}
