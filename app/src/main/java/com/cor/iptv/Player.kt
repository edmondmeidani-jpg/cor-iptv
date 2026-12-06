package com.cor.iptv

import android.view.KeyEvent as AKeyEvent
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
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.nativeKeyCode
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import androidx.activity.compose.BackHandler
import android.app.Activity
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.ui.layout.ContentScale
import coil.compose.AsyncImage
import kotlinx.coroutines.launch
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.heightIn

private fun fmtTime(ms: Long): String {
    if (ms <= 0) return "00:00"
    val s = ms / 1000
    val h = s / 3600
    val m = (s % 3600) / 60
    val sec = s % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, sec) else "%02d:%02d".format(m, sec)
}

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

    val ctrl = remember { state.player(ctx) }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    DisposableEffect(Unit) {
        Pip.playerOn = true
        // back to the live list: the same channel keeps playing in its preview; anywhere else: stop it
        onDispose { Pip.playerOn = false; if (state.screen != Screen.LIVE) ctrl.stopAll() }
    }
    // Leaving the app (not into picture-in-picture): pause; coming back: play again.
    val lifecycle = androidx.compose.ui.platform.LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        var wasPlaying = false
        val obs = androidx.lifecycle.LifecycleEventObserver { _, e ->
            if (e == androidx.lifecycle.Lifecycle.Event.ON_STOP) { wasPlaying = ctrl.exo.playWhenReady; ctrl.exo.pause() }
            if (e == androidx.lifecycle.Lifecycle.Event.ON_START && wasPlaying) ctrl.exo.play()
        }
        lifecycle.addObserver(obs)
        onDispose { lifecycle.removeObserver(obs) }
    }
    // Auto Frame Rate: switch the TV's refresh rate to the video's (24 / 25 / 30 / 50 / 60 Hz).
    DisposableEffect(Unit) {
        val act = ctx as? Activity
        val listener = object : androidx.media3.common.Player.Listener {
            override fun onTracksChanged(tracks: androidx.media3.common.Tracks) {
                if (act != null && state.store.afr) matchFrameRate(act, tracks)
            }
        }
        ctrl.exo.addListener(listener)
        onDispose {
            ctrl.exo.removeListener(listener)
            if (act != null && android.os.Build.VERSION.SDK_INT >= 23) {
                val lp = act.window.attributes
                if (lp.preferredDisplayModeId != 0) { lp.preferredDisplayModeId = 0; act.window.attributes = lp }
            }
        }
    }
    var overlay by remember { mutableStateOf(true) }
    var showEpg by remember { mutableStateOf(false) }
    var tracks by remember { mutableStateOf(false) }
    var overlayTick by remember { mutableIntStateOf(0) }
    var epg by remember(mediaKey) { mutableStateOf<List<EpgEntry>>(emptyList()) }
    var pos by remember { mutableLongStateOf(0L) }
    var dur by remember { mutableLongStateOf(0L) }
    val focus = remember { FocusRequester() }
    val exo = ctrl.exo
    val screenW = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp.dp
    val drawerW = if (screenW > 900.dp) 380.dp else (screenW * 0.42f).coerceIn(240.dp, 340.dp)
    val drawerOn = isLive && state.playList.isNotEmpty()
    // On TVs the countries are a column next to the channels; on phones they are chips above them.
    val catWFull = if (screenW > 900.dp) 260.dp else 0.dp
    // TV: the countries column stays hidden; ◀ in the channel list opens it, choosing a country closes it again
    var catsOpen by remember { mutableStateOf(false) }
    LaunchedEffect(overlay) { if (!overlay) catsOpen = false }
    val catW = if (catsOpen) catWFull else 0.dp

    LaunchedEffect(mediaKey) {
        // External player chosen in the settings: hand the stream over and come back to the list.
        if (state.store.extPlayer.isNotBlank()) {
            val ok = openExternal(ctx, state, item, series, episode, title, state.store.extPlayer)
            if (ok) { state.back(); return@LaunchedEffect }
            state.toast = state.s("extMissing")
        }
        MemoryManager.check(ctx, "channel")
        ctrl.load(state, item, series, episode)
        // Channel Engine: once this channel runs, get the next and previous ones ready
        if (isLive) { delay(2_500); ChannelEngine.prepareAround(state) }
    }

    // Full screen: hide the system bars; on phones turn to landscape while watching.
    DisposableEffect(Unit) {
        val act = ctx as? Activity
        val isTv = (ctx.resources.configuration.uiMode and Configuration.UI_MODE_TYPE_MASK) == Configuration.UI_MODE_TYPE_TELEVISION
        val oldOrientation = act?.requestedOrientation
        if (act != null) {
            val c = WindowCompat.getInsetsController(act.window, act.window.decorView)
            c.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            c.hide(WindowInsetsCompat.Type.systemBars())
            if (!isTv) act.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        }
        onDispose {
            if (act != null) {
                WindowCompat.getInsetsController(act.window, act.window.decorView).show(WindowInsetsCompat.Type.systemBars())
                if (!isTv) act.requestedOrientation = oldOrientation ?: ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            }
        }
    }

    // Back closes the overlay / channel list first.
    BackHandler(enabled = overlay) { overlay = false; runCatching { focus.requestFocus() } }

    // Typing a channel number with the remote.
    var typed by remember { mutableStateOf("") }
    LaunchedEffect(typed) {
        if (typed.isNotEmpty()) {
            delay(1_600)
            val n = typed.toIntOrNull()
            val idx = state.playList.indexOfFirst { it.number == n }
            if (idx >= 0) state.playIndex = idx else state.toast = "#$typed · " + state.s("noResults")
            typed = ""
        }
    }
    LaunchedEffect(mediaKey) {
        if (item != null && isLive) {
            epg = EpgEngine.cached(state, item) ?: emptyList()
            // keep the guide current: the programme that just ended drops off by itself
            while (true) {
                epg = EpgEngine.get(state, item)
                delay(60_000)
            }
        }
    }
    LaunchedEffect(overlay, overlayTick) {
        if (overlay) {
            delay(if (isLive && state.playList.size > 1) 10_000 else 6_000)
            overlay = false
            runCatching { focus.requestFocus() }
        }
    }
    LaunchedEffect(Unit) {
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

    var backEaten by remember { mutableStateOf(false) }
    Box(
        Modifier.fillMaxSize().background(Color.Black)
            .onPreviewKeyEvent { ev ->
                if (ev.key.nativeKeyCode != AKeyEvent.KEYCODE_BACK) return@onPreviewKeyEvent false
                if (ev.type == KeyEventType.KeyDown && overlay && catsOpen) {
                    catsOpen = false; backEaten = true; overlayTick++
                    true
                } else if (ev.type == KeyEventType.KeyDown && overlay) {
                    overlay = false; backEaten = true
                    runCatching { focus.requestFocus() }
                    true
                } else if (ev.type == KeyEventType.KeyUp && backEaten) {
                    backEaten = false; true
                } else false
            }
            .focusRequester(focus)
            .focusable()
            .onKeyEvent { ev ->
                if (ev.type != KeyEventType.KeyDown) return@onKeyEvent false
                // Channel list open on TV: let the arrows move inside the list.
                if (overlay && isLive && state.playList.size > 1) {
                    val k = ev.key.nativeKeyCode
                    if (k == AKeyEvent.KEYCODE_DPAD_UP || k == AKeyEvent.KEYCODE_DPAD_DOWN || k == AKeyEvent.KEYCODE_DPAD_LEFT ||
                        k == AKeyEvent.KEYCODE_DPAD_RIGHT || k == AKeyEvent.KEYCODE_DPAD_CENTER || k == AKeyEvent.KEYCODE_ENTER
                    ) {
                        overlayTick++
                        return@onKeyEvent false
                    }
                }
                val code = ev.key.nativeKeyCode
                if (isLive && code in AKeyEvent.KEYCODE_0..AKeyEvent.KEYCODE_9) {
                    typed = (typed + (code - AKeyEvent.KEYCODE_0)).takeLast(4)
                    return@onKeyEvent true
                }
                when (code) {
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
                        // live: ◀ opens the channel list with all the countries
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
        StreamSurface(ctrl, Modifier.fillMaxSize())

        if (typed.isNotEmpty()) {
            Text(
                typed, color = C.gold, fontSize = 54.sp, fontWeight = FontWeight.Black,
                modifier = Modifier.align(Alignment.TopEnd).padding(24.dp).background(Color(0xCC0E0A0C), RoundedCornerShape(18.dp)).padding(horizontal = 22.dp, vertical = 6.dp),
            )
        }

        if (ctrl.failed) {
            Column(
                Modifier.align(Alignment.Center).padding(20.dp).background(Color(0xCC0E0A0C), RoundedCornerShape(24.dp)).padding(28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text("⚠", fontSize = 40.sp, color = C.orange)
                Title(state.s("errCh"), 20)
                Dim(state.s("errChTxt"), 14, lines = 3)
                if (ctrl.lastError.isNotBlank()) Dim(ctrl.lastError, 13, C.orange, lines = 4)
                ctrl.log.distinct().take(6).forEach { Dim(it, 11, C.dim) }
                val acc = state.account
                if (acc != null && acc.maxCons.isNotBlank()) {
                    val full = (acc.activeCons.toIntOrNull() ?: 0) >= (acc.maxCons.toIntOrNull() ?: 99)
                    Dim("👥 " + acc.activeCons.ifBlank { "0" } + " / " + acc.maxCons, 14, if (full) C.red else C.green)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Pill(state.s("retry"), onClick = { ctrl.retry() }, primary = true)
                    if (!isEpisode && state.playList.size > 1) Pill(state.s("nextCh"), onClick = { step(1) })
                    Pill(state.s("back"), onClick = { state.back() })
                }
            }
        } else if (ctrl.buffering) {
            Column(
                Modifier.align(Alignment.Center).background(Color(0x990A061E), RoundedCornerShape(24.dp)).padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                CircularProgressIndicator(color = C.gold, modifier = Modifier.size(56.dp))
                Spacer(Modifier.height(10.dp))
                val t = if (ctrl.attempt > 0) state.s("reconnecting") + " " + (ctrl.attempt + 1) + "/" + ctrl.total else state.s("buffering") + "…"
                Text(t, color = C.text, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                // live timing: where the waiting time goes
                val sec = { v: Long -> if (v < 0) "…" else "%.1f s".format(v / 1000f) }
                Text("Portal " + sec(ctrl.tLink) + "  ·  Stream " + sec(ctrl.tReady) + "  ·  " + state.s("tryN") + " " + (ctrl.attempt + 1) + "/" + ctrl.total,
                    color = C.dim, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp))
                // Freeze Doctor: what caused the freeze and what it is doing about it
                ctrl.cause?.let { c ->
                    Spacer(Modifier.height(6.dp))
                    Text("🩺 " + state.s(c.key) + " → " + state.s(ctrl.causeFix), color = C.gold, fontSize = 14.sp)
                }
            }
        }

        if (overlay && !Pip.active) {
            val left = if (drawerOn) drawerW + catW + 16.dp else 0.dp
            var clock by remember { mutableStateOf("") }
            LaunchedEffect(Unit) { while (true) { clock = java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault()).format(java.util.Date()); delay(10_000) } }
            BoxWithConstraints(Modifier.fillMaxSize()) {
                val big = maxWidth > 900.dp
                // top: brand + clock
                Row(
                    Modifier.fillMaxWidth().align(Alignment.TopCenter)
                        .background(Brush.verticalGradient(listOf(Color(0xB3000000), Color.Transparent)))
                        .padding(start = left + 20.dp, end = 24.dp, top = 14.dp, bottom = 24.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Pill("‹", onClick = { state.back() })
                    Spacer(Modifier.width(12.dp))
                    BrandLogo(if (big) 52.dp else 38.dp)
                    Spacer(Modifier.width(12.dp))
                    GoldTitle("COR IPTV PREMIUM", if (big) 24 else 14)
                    Spacer(Modifier.weight(1f))
                    if (item != null) Pill(if (state.isFav(item)) "★" else "☆", onClick = { state.toggleFav(item) }, color = C.gold)
                    Spacer(Modifier.width(14.dp))
                    Text(clock, color = C.text, fontSize = if (big) 38.sp else 22.sp)
                }
                if (drawerOn) {
                    ChannelDrawer(state, drawerW, catW, tv = catWFull > 0.dp, onCats = { catsOpen = it; overlayTick++ }, onPick = { l, i ->
                        if (l !== state.playList) state.playList = l
                        state.playIndex = i; overlayTick++
                    }, onTouch = { overlayTick++ })
                }
                // EPG list above the bar
                if (showEpg && epg.isNotEmpty()) {
                    Column(
                        Modifier.align(Alignment.BottomEnd).padding(end = 30.dp, bottom = if (big) 300.dp else 200.dp).width(if (big) 520.dp else 320.dp)
                            .glassPanel(22.dp).background(Color(0xB3151114)).padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        epg.take(8).forEachIndexed { i, e -> EpgLine(EpgEngine.label(e), i == 0) }
                    }
                }
                // bottom glass bar (hidden while the error card with its own buttons is shown)
                if (!ctrl.failed) {
                // soft shadow behind the texts so they stay readable on bright pictures (no frame)
                Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(if (big) 300.dp else 170.dp)
                    .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0x99000000), Color(0xD9000000)))))
                Row(
                    Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                        .padding(start = left + (if (big) 40.dp else 12.dp), end = if (big) 40.dp else 12.dp, bottom = if (big) 30.dp else 10.dp)
                        .padding(if (big) 12.dp else 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        Modifier.size(if (big) 120.dp else 52.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        val logo = item?.logo ?: series?.logo
                        if (!logo.isNullOrBlank()) AsyncImage(model = logo, contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize().padding(10.dp))
                        else Image(androidx.compose.ui.res.painterResource(R.drawable.logo), null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
                    }
                    Spacer(Modifier.width(if (big) 26.dp else 12.dp))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(if (big) 10.dp else 5.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (item != null && item.number > 0 && isLive) {
                                Text(item.number.toString() + "  ", color = C.gold, fontSize = if (big) 36.sp else 20.sp)
                            }
                            GoldTitle(title, if (big) 40 else 20, serif = false)
                        }
                        val sub = when {
                            isLive && epg.isNotEmpty() -> EpgEngine.label(epg.first()) + " • LIVE"
                            isLive -> "LIVE"
                            dur > 0 -> fmtTime(pos) + " / " + fmtTime(dur)
                            else -> ""
                        }
                        if (sub.isNotBlank()) Text(sub, color = C.text, fontSize = if (big) 30.sp else 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        val frac = if (!isLive && dur > 0) (pos.toFloat() / dur.toFloat()).coerceIn(0f, 1f) else if (isLive) epg.firstOrNull()?.let { EpgEngine.progress(it) }?.takeIf { it >= 0f } ?: 0f else 0f
                        Box(Modifier.fillMaxWidth().height(if (big) 8.dp else 5.dp).clip(RoundedCornerShape(50)).background(Color(0x55FFFFFF))) {
                            Box(Modifier.fillMaxWidth(frac).fillMaxHeight().background(Brush.horizontalGradient(listOf(Color(0xFF7A1424), Color(0xFFE9C48A))), RoundedCornerShape(50)))
                        }
                        Row(Modifier.fillMaxWidth().padding(top = if (big) 8.dp else 4.dp), horizontalArrangement = Arrangement.spacedBy(if (big) 18.dp else 6.dp)) {
                            val mod = Modifier.weight(1f)
                            if (isLive || isEpisode) GlossPill(if (isLive) "CH−" else "⏮", { step(-1) }, mod, big = big)
                            if (!isLive) GlossPill("−10s", { exo.seekTo((exo.currentPosition - 10_000).coerceAtLeast(0)); overlayTick++ }, mod, big = big)
                            GlossPill(if (big) (if (ctrl.playing) "⏸ Pause" else "▶ Play") else (if (ctrl.playing) "⏸" else "▶"), { togglePlay() }, Modifier.weight(1.1f), big = big)
                            if (!isLive) GlossPill("+10s", { exo.seekTo(exo.currentPosition + 10_000); overlayTick++ }, mod, big = big)
                            if (isLive || isEpisode) GlossPill(if (isLive) "CH+" else "⏭", { step(1) }, mod, big = big)
                            GlossPill(if (big) "⚙ " + state.s("playerOpts") else "⚙", { tracks = true; overlayTick++ }, Modifier.weight(if (big) 1.6f else 1f), big = big)
                            if (isLive) GlossPill("EPG", { showEpg = !showEpg; overlayTick++ }, mod, big = big)
                            GlossPill(if (big) "⛶ " + state.s("fullScreen") else "⛶", { ctrl.aspect = if (ctrl.aspect == 1) (state.store.aspect.takeIf { it != 1 } ?: 0) else 1; overlayTick++ }, Modifier.weight(if (big) 1.5f else 1f), big = big, gold = ctrl.aspect == 1)
                        }
                    }
                }
                }
            }
        }
        if (tracks) PlayerOptions(state, ctrl, onExternal = { which ->
            tracks = false
            scope.launch {
                ctrl.exo.stop()
                if (!openExternal(ctx, state, item, series, episode, title, which)) { state.toast = state.s("extMissing"); ctrl.retry() }
            }
        }) { tracks = false }
    }
}

/** Picture-in-picture state shared with the activity. */
object Pip {
    var active by mutableStateOf(false)
    @Volatile var playerOn = false

    fun supported(act: Activity): Boolean =
        android.os.Build.VERSION.SDK_INT >= 26 && act.packageManager.hasSystemFeature(android.content.pm.PackageManager.FEATURE_PICTURE_IN_PICTURE)

    fun enter(act: Activity): Boolean {
        if (!supported(act)) return false
        return runCatching {
            act.enterPictureInPictureMode(android.app.PictureInPictureParams.Builder().setAspectRatio(android.util.Rational(16, 9)).build())
        }.getOrDefault(false)
    }
}

/** Picks the display mode whose refresh rate matches the video (same resolution), on TVs that offer it. */
private fun matchFrameRate(act: Activity, tracks: androidx.media3.common.Tracks) {
    if (android.os.Build.VERSION.SDK_INT < 23) return
    val g = tracks.groups.firstOrNull { it.type == androidx.media3.common.C.TRACK_TYPE_VIDEO && it.isSelected } ?: return
    var fps = -1f
    for (i in 0 until g.length) if (g.isTrackSelected(i)) fps = g.getTrackFormat(i).frameRate
    if (fps <= 0f) return
    @Suppress("DEPRECATION")
    val display = act.windowManager.defaultDisplay ?: return
    val cur = display.mode
    val modes = display.supportedModes.filter { it.physicalWidth == cur.physicalWidth && it.physicalHeight == cur.physicalHeight }
    val best = modes.firstOrNull { kotlin.math.abs(it.refreshRate - fps) < 0.1f }
        ?: modes.firstOrNull { kotlin.math.abs(it.refreshRate - fps * 2) < 0.15f }
        ?: return
    val lp = act.window.attributes
    if (lp.preferredDisplayModeId != best.modeId) { lp.preferredDisplayModeId = best.modeId; act.window.attributes = lp }
}

/** Opens the stream in VLC, MX Player or the system chooser. Returns false when that player isn't installed. */
suspend fun openExternal(ctx: android.content.Context, state: AppState, item: Item?, series: Item?, episode: Episode?, title: String, which: String): Boolean {
    val p = state.provider() ?: return false
    val url = try {
        (if (episode != null && series != null) p.episodeUrls(series, episode) else if (item != null) p.streamUrls(item) else emptyList()).firstOrNull()
    } catch (e: Exception) { if (e is kotlinx.coroutines.CancellationException) throw e; null } ?: return false
    val ua = p.playHeaders()["User-Agent"] ?: Net.PLAYER_UA
    fun base() = android.content.Intent(android.content.Intent.ACTION_VIEW).apply {
        setDataAndType(android.net.Uri.parse(url), "video/*")
        putExtra("title", title)
        putExtra("headers", arrayOf("User-Agent", ua))
        addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    val pkgs = when (which) {
        "vlc" -> listOf("org.videolan.vlc")
        "mx" -> listOf("com.mxtech.videoplayer.ad", "com.mxtech.videoplayer.pro")
        else -> emptyList()
    }
    return try {
        if (pkgs.isEmpty()) {
            ctx.startActivity(android.content.Intent.createChooser(base(), title).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
            true
        } else {
            val pkg = pkgs.firstOrNull { runCatching { ctx.packageManager.getPackageInfo(it, 0) }.isSuccess } ?: return false
            ctx.startActivity(base().setPackage(pkg))
            true
        }
    } catch (e: Exception) { false }
}

@Composable
private fun OptTitle(t: String) = Text(t, color = C.gold, fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 6.dp))

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun OptRow(content: @Composable () -> Unit) =
    androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { content() }

/** Everything about the picture and sound while watching: quality, audio, subtitles, aspect, delays, PiP, external players. */
@Composable
private fun PlayerOptions(state: AppState, ctrl: StreamController, onExternal: (String) -> Unit, onDismiss: () -> Unit) {
    val exo = ctrl.exo
    val ctx = LocalContext.current
    var tick by remember { mutableIntStateOf(0) }
    val groups = remember(tick) { exo.currentTracks.groups }
    val video = groups.filter { it.type == androidx.media3.common.C.TRACK_TYPE_VIDEO }
    val audio = groups.filter { it.type == androidx.media3.common.C.TRACK_TYPE_AUDIO }
    val text = groups.filter { it.type == androidx.media3.common.C.TRACK_TYPE_TEXT }
    var aDelay by remember { mutableIntStateOf(ctrl.audioDelayMs) }
    var sDelay by remember { mutableIntStateOf(ctrl.subDelayMs) }
    fun label(f: androidx.media3.common.Format, n: Int): String =
        listOfNotNull(f.label, f.language?.let { java.util.Locale(it).displayLanguage.ifBlank { it } }).firstOrNull() ?: ("#" + n)
    fun sel(on: Boolean, t: String) = (if (on) "● " else "○ ") + t
    val manualVideo = exo.trackSelectionParameters.overrides.keys.any { it.type == androidx.media3.common.C.TRACK_TYPE_VIDEO }
    androidx.compose.ui.window.Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier.glassPanel(24.dp).background(Color(0xF0151114)).padding(20.dp).heightIn(max = 600.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Title("⚙ " + state.s("playerOpts"), 22)
            LazyColumn(Modifier.weight(1f, fill = false), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                // resolution
                item { OptTitle(state.s("resolution")) }
                item {
                    OptRow {
                        Pill(sel(!manualVideo, "Auto"), onClick = {
                            exo.trackSelectionParameters = exo.trackSelectionParameters.buildUpon().clearOverridesOfType(androidx.media3.common.C.TRACK_TYPE_VIDEO).build(); tick++
                        })
                        video.forEach { g ->
                            for (i in 0 until g.length) {
                                val f = g.getTrackFormat(i)
                                val name = (if (f.height > 0) "${f.height}p" else "#${i + 1}") + (if (f.bitrate > 0) " · " + "%.1f".format(f.bitrate / 1_000_000f) + " Mb" else "")
                                Pill(sel(manualVideo && g.isTrackSelected(i), name), onClick = {
                                    exo.trackSelectionParameters = exo.trackSelectionParameters.buildUpon()
                                        .setOverrideForType(androidx.media3.common.TrackSelectionOverride(g.mediaTrackGroup, i)).build(); tick++
                                })
                            }
                        }
                    }
                }
                if (video.sumOf { it.length } <= 1) item { Dim(state.s("oneQuality"), 14) }
                // audio
                item { OptTitle(state.s("audio")) }
                item {
                    OptRow {
                        if (audio.sumOf { it.length } <= 1) Dim(state.s("noTracks"), 14)
                        else { var n = 0
                            audio.forEach { g -> for (i in 0 until g.length) { n++; val nn = n
                                Pill(sel(g.isTrackSelected(i), label(g.getTrackFormat(i), nn)), onClick = {
                                    exo.trackSelectionParameters = exo.trackSelectionParameters.buildUpon()
                                        .setOverrideForType(androidx.media3.common.TrackSelectionOverride(g.mediaTrackGroup, i)).build(); tick++
                                })
                            } } }
                    }
                }
                // subtitles
                item { OptTitle(state.s("subs")) }
                item {
                    OptRow {
                        val off = exo.trackSelectionParameters.disabledTrackTypes.contains(androidx.media3.common.C.TRACK_TYPE_TEXT)
                        Pill(sel(off, state.s("subsOff")), onClick = {
                            exo.trackSelectionParameters = exo.trackSelectionParameters.buildUpon().setTrackTypeDisabled(androidx.media3.common.C.TRACK_TYPE_TEXT, true).build(); tick++
                        })
                        var m = 0
                        text.forEach { g -> for (i in 0 until g.length) { m++; val mm = m
                            Pill(sel(!off && g.isTrackSelected(i), label(g.getTrackFormat(i), mm)), onClick = {
                                exo.trackSelectionParameters = exo.trackSelectionParameters.buildUpon()
                                    .setTrackTypeDisabled(androidx.media3.common.C.TRACK_TYPE_TEXT, false)
                                    .setOverrideForType(androidx.media3.common.TrackSelectionOverride(g.mediaTrackGroup, i)).build(); tick++
                            })
                        } }
                    }
                }
                // aspect
                item { OptTitle(state.s("aspect")) }
                item {
                    OptRow {
                        aspectNames(state).forEachIndexed { i, n -> Pill(sel(ctrl.aspect == i, n), onClick = { ctrl.aspect = i }) }
                    }
                }
                // delays
                item { OptTitle(state.s("audioDelay") + ": " + (if (aDelay > 0) "+" else "") + aDelay + " ms") }
                item {
                    OptRow {
                        listOf(-100, -50, 50, 100).forEach { d ->
                            Pill((if (d > 0) "+" else "") + d, onClick = { aDelay = (aDelay + d).coerceIn(-2000, 2000); ctrl.audioDelayMs = aDelay; state.store.audioDelay = aDelay })
                        }
                        Pill("0", onClick = { aDelay = 0; ctrl.audioDelayMs = 0; state.store.audioDelay = 0 })
                    }
                }
                item { OptTitle(state.s("subDelay") + ": +" + sDelay + " ms") }
                item {
                    OptRow {
                        listOf(-500, -250, 250, 500).forEach { d ->
                            Pill((if (d > 0) "+" else "") + d, onClick = { sDelay = (sDelay + d).coerceIn(0, 10_000); ctrl.subDelayMs = sDelay; state.store.subDelay = sDelay })
                        }
                        Pill("0", onClick = { sDelay = 0; ctrl.subDelayMs = 0; state.store.subDelay = 0 })
                    }
                }
                // COR SMART STABILITY ENGINE status
                item { OptTitle("COR SMART STABILITY ENGINE") }
                item { SmartPanel(state, ctrl) }
                // PiP + external
                item { OptTitle(state.s("more")) }
                item {
                    OptRow {
                        val act = ctx as? Activity
                        if (act != null && Pip.supported(act)) Pill("▣ Picture in Picture", onClick = { onDismiss(); Pip.enter(act) })
                        Pill("VLC", onClick = { onExternal("vlc") })
                        Pill("MX Player", onClick = { onExternal("mx") })
                        Pill(state.s("extAsk"), onClick = { onExternal("ask") })
                    }
                }
            }
            Pill(state.s("ok"), onClick = onDismiss, primary = true)
        }
    }
}

@Composable
private fun SmartPanel(state: AppState, ctrl: StreamController) {
    val e = ctrl.engine
    LaunchedEffect(Unit) { while (true) { ctrl.refreshStats(); kotlinx.coroutines.delay(1_000) } }
    val mode = if (state.store.buffer == 3) "Smart (auto)" else "Manual"
    val lines = listOf(
        "🌐 " + state.s("network") + ": " + e.network + (if (e.bandwidthKbps > 0) " · " + "%.1f".format(e.bandwidthKbps / 1000f) + " Mb/s" else ""),
        "⏱ Buffer: " + "%.1f".format(e.bufferMs / 1000f) + " s · " + mode,
        "🧠 RAM: " + e.ramFreeMb + " / " + e.ramTotalMb + " MB",
        "🎞 " + state.s("decoder") + ": " + e.decoder,
        "📉 " + state.s("droppedFrames") + ": " + e.dropped + " · " + state.s("stalls") + ": " + e.rebuffers,
        "🔁 " + state.s("reconnect") + ": " + e.reconnects + " · " + state.s("errors") + ": " + e.errors,
        "🎚 " + state.s("resolution") + ": " + (ctrl.exo.videoFormat?.height?.let { "${it}p" } ?: "—") + (if (e.capHeight > 0) " (max ${e.capHeight}p)" else ""),
        "📺 Channel Engine: " + ChannelEngine.ready + " ready · " + ChannelEngine.hits + " instant · start " + Diag.lastStartup + " ms",
        "🗓 EPG Engine: " + EpgEngine.size + " guides · " + EpgEngine.hits + " from cache",
        "🧹 Memory Manager: heap " + MemoryManager.heapPct + "% · " + MemoryManager.cleans + " × · " + MemoryManager.lastFreedMb + " MB",
    ) + (ctrl.lastDiag?.let { (c, fix) -> listOf("🩺 " + state.s("freezeCause") + ": " + state.s(c.key) + " → " + state.s(fix) + " (" + ctrl.diagCount + ")") } ?: emptyList()) +
        (if (e.lastAction.isNotBlank()) listOf("⚡ " + e.lastAction) else emptyList())
    Column(Modifier.fillMaxWidth().background(Color(0x33000000), RoundedCornerShape(14.dp)).padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        lines.forEach { Text(it, color = C.text, fontSize = 15.sp) }
    }
}

fun aspectNames(state: AppState) = listOf(state.s("aFit"), "Zoom", state.s("aStretch"), "16:9", "4:3")

/** Channel list on the left of the player, with every country: ◀ goes to the countries, OK picks. */
@Composable
private fun ChannelDrawer(state: AppState, w: androidx.compose.ui.unit.Dp, catW: androidx.compose.ui.unit.Dp, tv: Boolean, onCats: (Boolean) -> Unit, onPick: (List<Item>, Int) -> Unit, onTouch: () -> Unit) {
    LaunchedEffect(Unit) {
        if (state.categories[Section.LIVE] == null) {
            runCatching { state.provider()?.categories(Section.LIVE)?.let { state.categories[Section.LIVE] = it } }
        }
    }
    val cats = state.categories[Section.LIVE].orEmpty()
    val playing = state.playList
    val curCat = playing.getOrNull(state.playIndex)?.categoryId.orEmpty()
    var viewCat by remember { mutableStateOf(curCat) }
    val showingPlaying = viewCat.isEmpty() || viewCat == curCat
    val list: List<Item>? = if (showingPlaying) playing else state.items[Section.LIVE.name + "|" + viewCat]
    LaunchedEffect(viewCat) {
        if (!showingPlaying && state.items[Section.LIVE.name + "|" + viewCat] == null) runCatching { loadItems(state, Section.LIVE, viewCat) }
    }
    val cur = if (showingPlaying) state.playIndex else -1
    val ls = rememberLazyListState(initialFirstVisibleItemIndex = (cur - 3).coerceAtLeast(0))
    val fr = remember { FocusRequester() }
    LaunchedEffect(cur, viewCat, list?.size) {
        runCatching { ls.scrollToItem((cur - 3).coerceAtLeast(0)) }
        delay(150)
        runCatching { fr.requestFocus() }
    }
    LaunchedEffect(ls.isScrollInProgress) { if (ls.isScrollInProgress) onTouch() }
    val panel = Modifier.fillMaxHeight()
        .background(Brush.verticalGradient(listOf(Color(0xF02A2326), Color(0xF01A1518), Color(0xF0120E10))))
        .border(1.5.dp, C.rim, RoundedCornerShape(topEnd = 24.dp, bottomEnd = 24.dp))
    fun pickCat(c: Category) {
        if (state.isLocked(c)) state.requirePin { viewCat = c.id; onCats(false) } else { viewCat = c.id; onCats(false) }
        onTouch()
    }
    val catFocus = remember { FocusRequester() }
    LaunchedEffect(catW) { if (catW > 0.dp) { delay(120); runCatching { catFocus.requestFocus() } } }
    @Composable
    fun catLabel(c: Category) = (if (c.isAdult && state.store.parental) "🔒 " else flagFor(c.name) + "  ") + c.name

    Row(Modifier.fillMaxHeight()) {
        if (catW > 0.dp && cats.isNotEmpty()) {
            // countries column (TV)
            Column(panel.width(catW).padding(start = 10.dp, end = 8.dp, top = 14.dp, bottom = 10.dp)) {
                Text(state.s("allCountries") + " · " + cats.size, color = C.gold, fontSize = 14.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 6.dp, bottom = 8.dp))
                val cs = rememberLazyListState(initialFirstVisibleItemIndex = (cats.indexOfFirst { it.id == viewCat } - 3).coerceAtLeast(0))
                LazyColumn(state = cs, verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    itemsIndexed(cats, key = { _, c -> c.id }) { _, c ->
                        val on = c.id == viewCat || (viewCat.isEmpty() && c.id == curCat)
                        val isSel = c.id == (viewCat.ifEmpty { curCat })
                        FocusCard(
                            onClick = { pickCat(c) },
                            modifier = (if (isSel || (viewCat.isEmpty() && curCat.isEmpty() && c == cats.first())) Modifier.focusRequester(catFocus) else Modifier)
                                .fillMaxWidth().height(46.dp)
                                .onPreviewKeyEvent { ev ->
                                    // ▶ goes back to the channels without changing country
                                    if (ev.type == KeyEventType.KeyDown && ev.key.nativeKeyCode == AKeyEvent.KEYCODE_DPAD_RIGHT) { onCats(false); true } else false
                                },
                            shape = RoundedCornerShape(12.dp),
                            background = if (on) Brush.horizontalGradient(listOf(Color(0xFFB07A3A), Color(0xFF5A3A40))) else Brush.horizontalGradient(listOf(Color(0xFF3A2A2E), Color(0xFF251C20))),
                            focusScale = 1.03f,
                        ) {
                            Box(Modifier.fillMaxSize().padding(horizontal = 10.dp), contentAlignment = Alignment.CenterStart) {
                                Text(catLabel(c), color = C.text, fontSize = 15.sp, fontWeight = if (on) FontWeight.Bold else FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
        }
        Column(panel.width(w).padding(start = 10.dp, end = 10.dp, top = 14.dp, bottom = 10.dp)) {
            if (catW == 0.dp && cats.isNotEmpty()) {
                // countries as chips (phone)
                // start the row at the chosen country (not at the first one) and follow it when it changes
                val selIdx = cats.indexOfFirst { it.id == viewCat.ifEmpty { curCat } }.coerceAtLeast(0)
                val rs = rememberLazyListState(initialFirstVisibleItemIndex = selIdx)
                LaunchedEffect(selIdx) { runCatching { rs.animateScrollToItem(selIdx) } }
                androidx.compose.foundation.lazy.LazyRow(state = rs, horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(bottom = 8.dp)) {
                    itemsIndexed(cats, key = { _, c -> c.id }) { _, c ->
                        val on = c.id == viewCat || (viewCat.isEmpty() && c.id == curCat)
                        Pill(catLabel(c), onClick = { pickCat(c) }, primary = on)
                    }
                }
            }
            val catName = cats.firstOrNull { it.id == (viewCat.ifEmpty { curCat }) }?.name ?: state.s("live")
            Text((if (tv && catW == 0.dp) "◀ " else "") + catName + " · " + (list?.size ?: 0), color = C.gold, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 6.dp, bottom = 8.dp))
            if (list == null) {
                Box(Modifier.fillMaxWidth().padding(30.dp), contentAlignment = Alignment.Center) { androidx.compose.material3.CircularProgressIndicator(color = C.gold) }
            } else LazyColumn(state = ls, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                itemsIndexed(list, key = { _, it -> it.key }) { i, ch ->
                    val on = i == cur
                    FocusCard(
                        onClick = { onPick(list, i) },
                        modifier = (if (on || (cur < 0 && i == 0)) Modifier.focusRequester(fr) else Modifier).fillMaxWidth().height(54.dp)
                            .onPreviewKeyEvent { ev ->
                                // ◀ on the remote: show the countries
                                if (tv && ev.type == KeyEventType.KeyDown && ev.key.nativeKeyCode == AKeyEvent.KEYCODE_DPAD_LEFT) { onCats(true); true } else false
                            },
                        shape = RoundedCornerShape(14.dp),
                        background = if (on) Brush.horizontalGradient(listOf(Color(0xFFB07A3A), Color(0xFF5A3A40))) else Brush.horizontalGradient(listOf(Color(0xFF3A2A2E), Color(0xFF251C20))),
                        selected = on,
                        focusScale = 1.03f,
                    ) {
                        Row(Modifier.fillMaxSize().padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(if (ch.number > 0) ch.number.toString() else (i + 1).toString(), color = C.gold, fontSize = 13.sp, fontWeight = FontWeight.Bold, modifier = Modifier.width(44.dp))
                            Box(Modifier.size(width = 46.dp, height = 30.dp), contentAlignment = Alignment.Center) {
                                if (ch.logo.isNotBlank()) AsyncImage(model = ch.logo, contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
                            }
                            Spacer(Modifier.width(8.dp))
                            Text(ch.name, color = C.text, fontSize = 16.sp, fontWeight = if (on) FontWeight.Bold else FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
    }
}
