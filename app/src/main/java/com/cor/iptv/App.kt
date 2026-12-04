package com.cor.iptv

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun CorApp(store: Store, onExit: () -> Unit) {
    val state = remember { AppState(store) }
    MaterialTheme(colorScheme = darkColorScheme(primary = C.gold, background = Color(0xFF0B0626), surface = Color(0xFF1A0D48))) {
        Box(Modifier.fillMaxSize().background(C.bg)) {
            BackHandler(enabled = true) {
                if (state.pinAction != null) {
                    state.pinAction = null
                } else if (state.exitAsk) {
                    state.exitAsk = false
                } else if (!state.back()) {
                    if (state.screen == Screen.LANG && state.store.lang.isBlank()) { onExit() } else { state.exitAsk = true }
                }
            }
            when (state.screen) {
                Screen.LANG -> LanguageScreen(state, first = state.store.lang.isBlank())
                Screen.HOME -> HomeScreen(state)
                Screen.LIVE -> BrowseScreen(state, Section.LIVE)
                Screen.MOVIES -> BrowseScreen(state, Section.MOVIES)
                Screen.SERIES -> BrowseScreen(state, Section.SERIES)
                Screen.SERIES_DETAIL -> SeriesScreen(state)
                Screen.PLAYER -> PlayerScreen(state)
                Screen.PORTALS -> PortalsScreen(state)
                Screen.SETTINGS -> SettingsScreen(state)
                Screen.SEARCH -> SearchScreen(state)
                Screen.FAVORITES -> FavoritesScreen(state)
            }
            state.pinAction?.let { PinDialog(state) }
            if (state.exitAsk) ExitDialog(state, onExit)
            state.toast?.let { msg ->
                LaunchedEffect(msg) { delay(2500); state.toast = null }
                Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.BottomCenter) {
                    Box(Modifier.background(Color(0xF0140C32), RoundedCornerShape(14.dp)).padding(horizontal = 18.dp, vertical = 12.dp)) {
                        Text(msg, color = C.text, fontSize = 14.sp)
                    }
                }
            }
        }
    }
}

@Composable
fun Header(state: AppState, title: String? = null, showBack: Boolean = false) {
    var clock by remember { mutableStateOf("") }
    LaunchedEffect(Unit) {
        while (true) {
            clock = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())
            delay(10_000)
        }
    }
    Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        if (showBack) {
            Pill("‹", onClick = { state.back() })
            Spacer(Modifier.width(12.dp))
        }
        Image(painterResource(R.drawable.logo), null, Modifier.size(40.dp))
        Spacer(Modifier.width(10.dp))
        if (title == null) {
            Text("cor", color = Color(0xFFF0C48C), fontSize = 24.sp, fontWeight = FontWeight.ExtraBold)
            Text(" iptv", color = C.text, fontSize = 24.sp)
        } else Title(title)
        Spacer(Modifier.weight(1f))
        Pill("🔍 " + state.s("search"), onClick = { state.go(Screen.SEARCH) })
        Spacer(Modifier.width(14.dp))
        Text(clock, color = C.text, fontSize = 26.sp)
    }
}

@Composable
fun Loading(state: AppState) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            CircularProgressIndicator(color = C.gold)
            Spacer(Modifier.height(12.dp))
            Dim(state.s("loading") + "…")
        }
    }
}

@Composable
fun ErrorBox(state: AppState, title: String, text: String, onRetry: () -> Unit) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(24.dp)) {
            Text("⚠", fontSize = 48.sp, color = C.orange)
            Title(title, 22)
            Dim(text, 15, lines = 4)
            RowGap {
                Pill(state.s("retry"), onClick = onRetry, primary = true)
                Pill(state.s("portals"), onClick = { state.go(Screen.PORTALS) })
            }
        }
    }
}

/* ---------------------------------------------------------------- Language (first start + settings) */

@Composable
fun LanguageScreen(state: AppState, first: Boolean) {
    val fr = remember { FocusRequester() }
    Column(Modifier.fillMaxSize().padding(24.dp)) {
        RowGap(12.dp) {
            Image(painterResource(R.drawable.logo), null, Modifier.size(56.dp))
            Title(if (first) I18n.t("en", "welcome") + " · Cor IPTV" else state.s("chooseLang"), 24)
        }
        Spacer(Modifier.height(16.dp))
        Dim(state.s("chooseLang"), 16)
        Spacer(Modifier.height(16.dp))
        LazyVerticalGrid(columns = GridCells.Adaptive(170.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            items(I18n.langs) { l ->
                val m = if (l == I18n.langs.first()) Modifier.focusRequester(fr) else Modifier
                FocusCard(
                    onClick = {
                        state.setLanguage(l)
                        if (first) {
                            state.home()
                            if (state.portals.isEmpty()) state.go(Screen.PORTALS)
                        } else state.back()
                    },
                    modifier = m.height(58.dp),
                    selected = l == state.lang,
                ) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(I18n.langName(l), color = C.text, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
    LaunchedEffect(Unit) { runCatching { fr.requestFocus() } }
}

/* ---------------------------------------------------------------- Home */

@Composable
fun HomeScreen(state: AppState) {
    val fr = remember { FocusRequester() }
    LaunchedEffect(state.dataVersion, state.activeId) {
        val p = state.provider() ?: return@LaunchedEffect
        if (state.account == null) {
            try {
                state.account = p.account()
                state.accountError = false
            } catch (e: Exception) {
                state.accountError = true
            }
        }
    }
    LaunchedEffect(Unit) { runCatching { fr.requestFocus() } }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = maxWidth > 700.dp
        Column(Modifier.fillMaxSize()) {
            Header(state)
            val portal = state.activePortal
            if (portal == null) {
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        Title(state.s("noP"), 22)
                        Pill("+ " + state.s("addP"), onClick = { state.go(Screen.PORTALS) }, primary = true, modifier = Modifier.focusRequester(fr))
                    }
                }
                return@Column
            }
            // Expiry / account strip
            Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                val acc = state.account
                val expText = when {
                    state.accountError -> "⚠ " + state.s("errExp")
                    acc == null -> state.s("loading") + "…"
                    acc.expires.isBlank() -> "—"
                    else -> acc.expires
                }
                Dim(portal.name + " · " + state.s("exp") + ": ", 15)
                Text(expText, color = if (state.accountError) C.red else C.green, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.weight(1f))
                Dim("MAC " + (portal.mac.ifBlank { state.store.deviceMac }), 13)
            }
            Spacer(Modifier.height(16.dp))
            val tiles = listOf(
                Triple(state.s("live"), "▶", listOf(Color(0xFF5AB8FF), Color(0xFF2F49D8))) to { state.go(Screen.LIVE) },
                Triple(state.s("movies"), "🎬", listOf(Color(0xFFFFA071), Color(0xFFE0456A))) to { state.go(Screen.MOVIES) },
                Triple(state.s("series"), "📺", listOf(Color(0xFFB98CFF), Color(0xFF7A3DF0))) to { state.go(Screen.SERIES) },
                Triple(state.s("fav"), "★", listOf(Color(0xFF5CE3C0), Color(0xFF13997F))) to { state.go(Screen.FAVORITES) },
                Triple(state.s("settings"), "⚙", listOf(Color(0xFFFF8AD0), Color(0xFFB0308F))) to { state.go(Screen.SETTINGS) },
            )
            val cols = if (wide) 5 else 2
            LazyVerticalGrid(
                columns = GridCells.Fixed(cols),
                modifier = Modifier.weight(1f).padding(horizontal = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                items(tiles.size) { i ->
                    val (t, action) = tiles[i]
                    FocusCard(
                        onClick = action,
                        modifier = (if (i == 0) Modifier.focusRequester(fr) else Modifier).height(if (wide) 220.dp else 130.dp),
                        shape = RoundedCornerShape(22.dp),
                        background = Brush.linearGradient(t.third),
                        focusScale = 1.07f,
                    ) {
                        Box(Modifier.fillMaxSize().padding(16.dp)) {
                            Text(t.second, fontSize = 30.sp, modifier = Modifier.align(Alignment.TopEnd))
                            Text(t.first, color = Color.White, fontSize = if (wide) 30.sp else 22.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.align(Alignment.BottomStart))
                        }
                    }
                }
            }
            Row(
                Modifier.fillMaxWidth().padding(16.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Pill("☰ " + state.s("portals"), onClick = { state.go(Screen.PORTALS) })
                Pill("↻ " + state.s("refresh"), onClick = { state.reload(); state.toast = state.s("refresh") })
                Pill("🌐 " + I18n.langName(state.lang), onClick = { state.go(Screen.LANG) })
                Pill("⏻ " + state.s("exit"), onClick = { state.exitAsk = true }, color = Color(0xFFFF8A96))
            }
        }
    }
}
