package com.cor.iptv

import android.view.KeyEvent as AKeyEvent
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.nativeKeyCode
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.extractor.ts.DefaultTsPayloadReaderFactory
import kotlinx.coroutines.delay

data class StreamTry(val url: String, val mime: String?, val headers: Map<String, String>, val okhttp: Boolean)

private fun fmtTime(ms: Long): String {
    if (ms <= 0) return "00:00"
    val s = ms / 1000
    val h = s / 3600
    val m = (s % 3600) / 60
    val sec = s % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, sec) else "%02d:%02d".format(m, sec)
}

@OptIn(UnstableApi::class)
@Composable
fun PlayerScreen(state: AppState) {
    val ctx = LocalContext.current
    val series = state.playSeries
    val isEpisode = series != null && state.playEpisodes.isNotEmpty()
    val item: Item? = if (isEpisode) null else state.playList.getOrNull(state.playIndex)
    val episode: Episode? = if (isEpisode) state.playEpisodes.getOrNull(state.playEpisodeIndex) else null
    val isLive = item?.section == Section.LIVE
    val title = when {
        episode != null -> (series?.name ?: "") + " · S" + episode.season + " E" + episode.number
        item != null -> item.name
        else -> ""
    }
    val mediaKey = item?.key ?: ("EP:" + (episode?.id ?: ""))

    var buffering by remember { mutableStateOf(true) }
    var playing by remember { mutableStateOf(true) }
    var overlay by remember { mutableStateOf(true) }
    var overlayTick by remember { mutableIntStateOf(0) }
    var attempt by remember(mediaKey) { mutableIntStateOf(0) }
    var failed by remember(mediaKey) { mutableStateOf(false) }
    var candidates by remember(mediaKey) { mutableStateOf<List<StreamTry>>(emptyList()) }
    var lastError by remember(mediaKey) { mutableStateOf("") }
    var epg by remember(mediaKey) { mutableStateOf<List<EpgEntry>>(emptyList()) }
    var pos by remember { mutableLongStateOf(0L) }
    var dur by remember { mutableLongStateOf(0L) }
    val focus = remember { FocusRequester() }

    val exo = remember {
        val load = DefaultLoadControl.Builder().setBufferDurationsMs(15_000, 60_000, 1_500, 3_000).build()
        ExoPlayer.Builder(ctx).setLoadControl(load).build()
    }
    val extractors = remember {
        DefaultExtractorsFactory().setTsExtractorFlags(
            DefaultTsPayloadReaderFactory.FLAG_ALLOW_NON_IDR_KEYFRAMES or DefaultTsPayloadReaderFactory.FLAG_DETECT_ACCESS_UNITS
        )
    }

    DisposableEffect(exo) {
        val l = object : Player.Listener {
            override fun onPlaybackStateChanged(st: Int) {
                buffering = st == Player.STATE_BUFFERING || st == Player.STATE_IDLE
                if (st == Player.STATE_READY) failed = false
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                playing = isPlaying
            }

            override fun onPlayerError(error: PlaybackException) {
                val cause = error.cause?.message?.take(120) ?: ""
                lastError = error.errorCodeName + if (cause.isNotBlank()) " · $cause" else ""
                attempt += 1
            }
        }
        exo.addListener(l)
        onDispose {
            exo.removeListener(l)
            exo.release()
        }
    }

    // Resolve stream URLs for the current channel / movie / episode.
    LaunchedEffect(mediaKey) {
        buffering = true
        val p = state.provider() ?: return@LaunchedEffect
        val urls = try {
            when {
                episode != null && series != null -> p.episodeUrls(series, episode)
                item != null -> p.streamUrls(item)
                else -> emptyList()
            }
        } catch (e: Exception) {
            emptyList()
        }
        val h = p.playHeaders()
        val isMac = state.activePortal?.kind == PortalKind.MAC
        val list = ArrayList<StreamTry>()
        // 1) plain Android HTTP stack (no gzip), like most IPTV players
        urls.forEach { list += StreamTry(it, null, h, okhttp = false) }
        // 2) other player identities that IPTV servers usually accept
        if (!isMac && urls.isNotEmpty()) {
            Net.ALT_PLAYER_UAS.forEach { ua -> list += StreamTry(urls.first(), null, mapOf("User-Agent" to ua), okhttp = false) }
        }
        // 3) HLS forced for addresses without a file extension
        urls.filter { it.contains(".m3u8") || !Regex("\\.[a-zA-Z0-9]{2,4}(\\?|$)").containsMatchIn(it.substringAfterLast('/')) }
            .forEach { list += StreamTry(it, MimeTypes.APPLICATION_M3U8, h, okhttp = false) }
        // 4) OkHttp stack as a last resort
        urls.forEach { list += StreamTry(it, null, h, okhttp = true) }
        candidates = list.distinct()
        attempt = 0
        if (urls.isEmpty()) failed = true
    }

    // Play the current candidate, moving on to the next one (and retrying) after errors.
    LaunchedEffect(candidates, attempt) {
        if (candidates.isEmpty()) return@LaunchedEffect
        if (attempt >= candidates.size) {
            failed = true
            return@LaunchedEffect
        }
        val c = candidates[attempt]
        val url = c.url
        val mime = c.mime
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
        val b = MediaItem.Builder().setUri(url)
        if (mime != null) b.setMimeType(mime)
        val source = DefaultMediaSourceFactory(ds, extractors).createMediaSource(b.build())
        exo.setMediaSource(source)
        exo.prepare()
        exo.playWhenReady = true
    }

    LaunchedEffect(mediaKey) {
        if (item != null && isLive) {
            epg = runCatching { state.provider()?.epg(item) ?: emptyList() }.getOrDefault(emptyList())
        }
    }

    LaunchedEffect(overlay, overlayTick) {
        if (overlay) {
            delay(6_000)
            overlay = false
            runCatching { focus.requestFocus() }
        }
    }

    LaunchedEffect(overlay) {
        while (true) {
            pos = exo.currentPosition
            dur = exo.duration.coerceAtLeast(0L)
            delay(1_000)
        }
    }

    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }

    fun step(d: Int) {
        if (isEpisode) {
            val n = state.playEpisodeIndex + d
            if (n in state.playEpisodes.indices) state.playEpisodeIndex = n
        } else {
            val size = state.playList.size
            if (size > 0) state.playIndex = (state.playIndex + d + size) % size
        }
        overlay = true
        overlayTick++
    }

    fun togglePlay() {
        if (exo.isPlaying) exo.pause() else exo.play()
        overlay = true
        overlayTick++
    }

    Box(
        Modifier.fillMaxSize().background(Color.Black)
            .focusRequester(focus)
            .focusable()
            .onKeyEvent { ev ->
                if (ev.type != KeyEventType.KeyDown) return@onKeyEvent false
                when (ev.key.nativeKeyCode) {
                    AKeyEvent.KEYCODE_DPAD_UP, AKeyEvent.KEYCODE_CHANNEL_UP, AKeyEvent.KEYCODE_PAGE_UP -> { step(1); true }
                    AKeyEvent.KEYCODE_DPAD_DOWN, AKeyEvent.KEYCODE_CHANNEL_DOWN, AKeyEvent.KEYCODE_PAGE_DOWN -> { step(-1); true }
                    AKeyEvent.KEYCODE_DPAD_CENTER, AKeyEvent.KEYCODE_ENTER, AKeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> {
                        if (isLive) { overlay = !overlay; overlayTick++ } else togglePlay()
                        true
                    }
                    AKeyEvent.KEYCODE_DPAD_RIGHT, AKeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> {
                        if (!isLive) exo.seekTo(exo.currentPosition + 10_000)
                        overlay = true; overlayTick++; true
                    }
                    AKeyEvent.KEYCODE_DPAD_LEFT, AKeyEvent.KEYCODE_MEDIA_REWIND -> {
                        if (!isLive) exo.seekTo((exo.currentPosition - 10_000).coerceAtLeast(0))
                        overlay = true; overlayTick++; true
                    }
                    else -> false
                }
            }
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {
                overlay = !overlay
                overlayTick++
            },
    ) {
        AndroidView(
            factory = { c ->
                PlayerView(c).apply {
                    useController = false
                    player = exo
                    resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                    keepScreenOn = true
                    setFocusable(false)
                }
            },
            modifier = Modifier.fillMaxSize(),
        )

        if (failed) {
            Column(
                Modifier.align(Alignment.Center).background(Color(0xCC0A061E), RoundedCornerShape(24.dp)).padding(28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text("⚠", fontSize = 40.sp, color = C.orange)
                Title(state.s("errCh"), 20)
                Dim(state.s("errChTxt"), 14, lines = 3)
                if (lastError.isNotBlank()) Dim(lastError, 11, C.orange, lines = 3)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Pill(state.s("retry"), onClick = { failed = false; attempt = 0; candidates = candidates.toList() }, primary = true)
                    if (!isEpisode && state.playList.size > 1) Pill(state.s("nextCh"), onClick = { step(1) })
                    Pill(state.s("back"), onClick = { state.back() })
                }
            }
        } else if (buffering) {
            Column(
                Modifier.align(Alignment.Center).background(Color(0x990A061E), RoundedCornerShape(24.dp)).padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                CircularProgressIndicator(color = C.gold, modifier = Modifier.size(56.dp))
                Spacer(Modifier.height(10.dp))
                Text(if (attempt > 0) state.s("reconnecting") + " " + (attempt + 1) + "/" + candidates.size.coerceAtLeast(1) else state.s("buffering") + "…", color = C.text, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            }
        }

        if (overlay) {
            // Top bar
            Row(
                Modifier.fillMaxWidth().align(Alignment.TopCenter)
                    .background(Brush.verticalGradient(listOf(Color(0xCC05031A), Color.Transparent)))
                    .padding(horizontal = 24.dp, vertical = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Pill("‹", onClick = { state.back() })
                Spacer(Modifier.width(14.dp))
                if (item != null && item.number > 0 && isLive) {
                    Text(item.number.toString(), color = C.gold, fontSize = 22.sp, fontWeight = FontWeight.Black)
                    Spacer(Modifier.width(12.dp))
                }
                Column(Modifier.weight(1f)) {
                    Text(title, color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (isLive && epg.isNotEmpty()) Dim(epg.first().start + " – " + epg.first().title, 14)
                }
                if (item != null) Pill(if (state.isFav(item)) "★" else "☆", onClick = { state.toggleFav(item) }, color = C.gold)
            }
            // Bottom bar
            Column(
                Modifier.fillMaxWidth().align(Alignment.BottomCenter)
                    .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xE605031A))))
                    .padding(horizontal = 24.dp, vertical = 18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (!isLive && dur > 0) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(fmtTime(pos), color = C.text, fontSize = 13.sp)
                        Spacer(Modifier.width(10.dp))
                        Box(Modifier.weight(1f).height(5.dp).background(Color(0x33FFFFFF), RoundedCornerShape(5.dp))) {
                            Box(Modifier.fillMaxWidth((pos.toFloat() / dur.toFloat()).coerceIn(0f, 1f)).height(5.dp).background(C.gold, RoundedCornerShape(5.dp)))
                        }
                        Spacer(Modifier.width(10.dp))
                        Text(fmtTime(dur), color = C.text, fontSize = 13.sp)
                    }
                }
                if (isLive && epg.size > 1) {
                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        epg.drop(1).take(3).forEach { e -> Dim(e.start + "  " + e.title, 13) }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Pill("⏮", onClick = { step(-1) })
                    Pill(if (playing) "⏸" else "▶", onClick = { togglePlay() }, primary = true)
                    Pill("⏭", onClick = { step(1) })
                    if (!isLive) {
                        Pill("−10s", onClick = { exo.seekTo((exo.currentPosition - 10_000).coerceAtLeast(0)); overlayTick++ })
                        Pill("+10s", onClick = { exo.seekTo(exo.currentPosition + 10_000); overlayTick++ })
                    }
                }
            }
        }
    }
}
