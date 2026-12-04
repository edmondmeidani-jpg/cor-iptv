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

    val ctrl = remember { StreamController(ctx) }
    DisposableEffect(Unit) { onDispose { ctrl.release() } }
    var overlay by remember { mutableStateOf(true) }
    var overlayTick by remember { mutableIntStateOf(0) }
    var epg by remember(mediaKey) { mutableStateOf<List<EpgEntry>>(emptyList()) }
    var pos by remember { mutableLongStateOf(0L) }
    var dur by remember { mutableLongStateOf(0L) }
    val focus = remember { FocusRequester() }
    val exo = ctrl.exo
    val screenW = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp.dp
    val drawerW = if (screenW > 900.dp) 380.dp else (screenW * 0.42f).coerceIn(240.dp, 340.dp)
    val drawerOn = isLive && state.playList.size > 1

    LaunchedEffect(mediaKey) {
        ctrl.load(state, item, series, episode)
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
            epg = runCatching { state.provider()?.epg(item) ?: emptyList() }.getOrDefault(emptyList())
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

    Box(
        Modifier.fillMaxSize().background(Color.Black)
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
                modifier = Modifier.align(Alignment.TopEnd).padding(24.dp).background(Color(0xCC0A061E), RoundedCornerShape(18.dp)).padding(horizontal = 22.dp, vertical = 6.dp),
            )
        }

        if (ctrl.failed) {
            Column(
                Modifier.align(Alignment.Center).padding(20.dp).background(Color(0xCC0A061E), RoundedCornerShape(24.dp)).padding(28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text("⚠", fontSize = 40.sp, color = C.orange)
                Title(state.s("errCh"), 20)
                Dim(state.s("errChTxt"), 14, lines = 3)
                if (ctrl.lastError.isNotBlank()) Dim(ctrl.lastError, 11, C.orange, lines = 2)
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
            }
        }

        if (overlay) {
            Row(
                Modifier.fillMaxWidth().align(Alignment.TopCenter)
                    .background(Brush.verticalGradient(listOf(Color(0xCC05031A), Color.Transparent)))
                    .padding(start = if (drawerOn) drawerW + 16.dp else 24.dp, end = 24.dp, top = 16.dp, bottom = 16.dp),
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
            if (drawerOn) {
                ChannelDrawer(state, drawerW, onPick = { i -> state.playIndex = i; overlayTick++ }, onTouch = { overlayTick++ })
            }
            Column(
                Modifier.fillMaxWidth().align(Alignment.BottomCenter)
                    .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xE605031A))))
                    .padding(start = if (drawerOn) drawerW + 16.dp else 24.dp, end = 24.dp, top = 18.dp, bottom = 18.dp),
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
                    Pill(if (ctrl.playing) "⏸" else "▶", onClick = { togglePlay() }, primary = true)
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


/** Channel list on the left of the player: tap the screen, pick another channel. */
@Composable
private fun ChannelDrawer(state: AppState, w: androidx.compose.ui.unit.Dp, onPick: (Int) -> Unit, onTouch: () -> Unit) {
    val list = state.playList
    val cur = state.playIndex
    val ls = rememberLazyListState(initialFirstVisibleItemIndex = (cur - 3).coerceAtLeast(0))
    val fr = remember { FocusRequester() }
    LaunchedEffect(cur) {
        runCatching { ls.scrollToItem((cur - 3).coerceAtLeast(0)) }
        delay(150)
        runCatching { fr.requestFocus() }
    }
    LaunchedEffect(ls.isScrollInProgress) { if (ls.isScrollInProgress) onTouch() }
    Box(Modifier.fillMaxSize()) {
        Column(
            Modifier.width(w).fillMaxHeight()
                .background(Color(0xFF130A38), RoundedCornerShape(topEnd = 24.dp, bottomEnd = 24.dp))
                .padding(start = 10.dp, end = 10.dp, top = 14.dp, bottom = 10.dp),
        ) {
            Text(state.s("live") + " · " + list.size, color = C.gold, fontSize = 14.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 6.dp, bottom = 8.dp))
            LazyColumn(state = ls, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                itemsIndexed(list, key = { _, it -> it.key }) { i, ch ->
                    val on = i == cur
                    FocusCard(
                        onClick = { onPick(i) },
                        modifier = (if (on) Modifier.focusRequester(fr) else Modifier).fillMaxWidth().height(54.dp),
                        shape = RoundedCornerShape(14.dp),
                        background = if (on) Brush.horizontalGradient(listOf(Color(0xFF5B3DF0), Color(0xFF7A5CFF))) else Brush.horizontalGradient(listOf(Color(0xFF221553), Color(0xFF1C1148))),
                        selected = on,
                        focusScale = 1.03f,
                    ) {
                        Row(Modifier.fillMaxSize().padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(if (ch.number > 0) ch.number.toString() else (i + 1).toString(), color = C.gold, fontSize = 13.sp, fontWeight = FontWeight.Bold, modifier = Modifier.width(44.dp))
                            Box(Modifier.size(width = 46.dp, height = 30.dp), contentAlignment = Alignment.Center) {
                                if (ch.logo.isNotBlank()) AsyncImage(model = ch.logo, contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
                            }
                            Spacer(Modifier.width(8.dp))
                            Text(ch.name, color = Color.White, fontSize = 14.sp, fontWeight = if (on) FontWeight.Bold else FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
    }
}
