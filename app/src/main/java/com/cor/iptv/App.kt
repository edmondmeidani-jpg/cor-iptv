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
import androidx.compose.foundation.border
import androidx.compose.material.icons.filled.Search
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.clickable
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.ui.graphics.graphicsLayer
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

private fun daysLeft(exp: String): Int? {
    val m = Regex("(\\d{2})\\.(\\d{2})\\.(\\d{4})").find(exp) ?: return null
    val cal = java.util.Calendar.getInstance()
    cal.set(m.groupValues[3].toInt(), m.groupValues[2].toInt() - 1, m.groupValues[1].toInt(), 23, 59)
    return ((cal.timeInMillis - System.currentTimeMillis()) / 86_400_000L).toInt()
}

@Composable
private fun NavBar(state: AppState, modifier: Modifier = Modifier) {
    val tabs = listOf(
        state.s("home") to Screen.HOME, state.s("live") to Screen.LIVE, state.s("movies") to Screen.MOVIES,
        state.s("series") to Screen.SERIES, "★ " + state.s("fav") to Screen.FAVORITES, state.s("settings") to Screen.SETTINGS,
    )
    Row(
        modifier.background(Color(0x26FFFFFF), RoundedCornerShape(50)).border(1.5.dp, Color(0x33DCC8FF), RoundedCornerShape(50)).padding(6.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        tabs.forEach { (name, scr) ->
            val on = state.screen == scr || (scr == Screen.SERIES && state.screen == Screen.SERIES_DETAIL)
            val src = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
            val focused by src.collectIsFocusedAsState()
            Box(
                Modifier
                    .background(
                        when {
                            on -> Brush.verticalGradient(listOf(Color(0xFF6A4A2A), Color(0xFF3A2A40)))
                            focused -> Brush.verticalGradient(listOf(Color(0x55FFFFFF), Color(0x22FFFFFF)))
                            else -> Brush.verticalGradient(listOf(Color.Transparent, Color.Transparent))
                        },
                        RoundedCornerShape(50),
                    )
                    .border(if (on || focused) 2.dp else 0.dp, if (focused) Color.White else if (on) Color(0xFFFFC970) else Color.Transparent, RoundedCornerShape(50))
                    .clickable(interactionSource = src, indication = null) {
                        if (scr == Screen.HOME) state.home() else { state.home(); state.go(scr) }
                    }
                    .padding(horizontal = 22.dp, vertical = 10.dp),
            ) {
                Text(name, color = if (on) Color(0xFFFFE2B0) else Color(0xDDFFFFFF), fontSize = 19.sp, fontWeight = if (on) FontWeight.Bold else FontWeight.Medium, maxLines = 1, softWrap = false)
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
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val narrow = maxWidth < 900.dp
        if (!narrow) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Image(painterResource(R.drawable.logo), null, Modifier.size(52.dp))
                Spacer(Modifier.width(10.dp))
                Text("cor", color = Color(0xFFF0C48C), fontSize = 30.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, softWrap = false)
                Text(" iptv", color = C.text, fontSize = 30.sp, fontWeight = FontWeight.Light, maxLines = 1, softWrap = false)
                Spacer(Modifier.weight(1f))
                NavBar(state)
                Spacer(Modifier.width(14.dp))
                FocusCard(onClick = { state.go(Screen.SEARCH) }, shape = RoundedCornerShape(50), focusScale = 1.1f) {
                    androidx.compose.material3.Icon(
                        androidx.compose.material.icons.Icons.Filled.Search, contentDescription = state.s("search"),
                        tint = C.gold, modifier = Modifier.padding(12.dp).size(22.dp),
                    )
                }
                Spacer(Modifier.weight(1f))
                Column(horizontalAlignment = Alignment.End) {
                    Text(clock, color = C.text, fontSize = 40.sp, fontWeight = FontWeight.Light, maxLines = 1, softWrap = false)
                    val p = state.activePortal
                    val exp = state.account?.expires.orEmpty()
                    if (p != null) {
                        val d = daysLeft(exp)
                        Text(p.name + (if (exp.isNotBlank()) " • " + exp else "") + (if (d != null) " (" + d + ")" else ""),
                            color = Color(0xCCFFFFFF), fontSize = 14.sp, maxLines = 1, softWrap = false)
                    }
                }
            }
            return@BoxWithConstraints
        }
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (showBack) {
                Pill("‹", onClick = { state.back() })
                Spacer(Modifier.width(10.dp))
            }
            Image(painterResource(R.drawable.logo), null, Modifier.size(36.dp))
            Spacer(Modifier.width(8.dp))
            if (title == null) {
                Text("cor", color = Color(0xFFF0C48C), fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, softWrap = false)
                Text(" iptv", color = C.text, fontSize = 20.sp, fontWeight = FontWeight.Medium, maxLines = 1, softWrap = false)
                Spacer(Modifier.weight(1f))
            } else {
                Spacer(Modifier.width(4.dp))
                Text(title, color = C.text, fontSize = 19.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            }
            FocusCard(onClick = { state.go(Screen.SEARCH) }, shape = RoundedCornerShape(50)) {
                Row(Modifier.padding(horizontal = 12.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                    androidx.compose.material3.Icon(
                        androidx.compose.material.icons.Icons.Filled.Search, contentDescription = null,
                        tint = C.gold, modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(state.s("search"), color = C.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false)
                }
            }
            Spacer(Modifier.width(10.dp))
            Text(clock, color = C.text, fontSize = 20.sp, fontWeight = FontWeight.Medium, maxLines = 1, softWrap = false)
        }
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
    FancyBackground(Modifier.fillMaxSize())
    Column(Modifier.fillMaxSize().padding(24.dp)) {
        RowGap(12.dp) {
            Image(painterResource(R.drawable.logo), null, Modifier.size(72.dp))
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

private data class TileDef(val title: String, val sub: String, val icon: String, val colors: List<Color>, val rim: Color, val go: () -> Unit)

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
        runCatching { loadItems(state, Section.LIVE, ALL) }
    }
    LaunchedEffect(Unit) { runCatching { fr.requestFocus() } }
    fun count(sec: Section, word: String): String = state.items[sec.name + "|" + ALL]?.size?.let { "%,d".format(it).replace(',', ' ') + " " + word } ?: ""
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = maxWidth > 700.dp
        Streaks(Modifier.fillMaxSize())
        Column(Modifier.fillMaxSize()) {
            Header(state)
            val portal = state.activePortal
            if (portal == null) {
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        Image(painterResource(R.drawable.logo), null, Modifier.size(120.dp))
                        Title(state.s("noP"), 22)
                        Pill("+ " + state.s("addP"), onClick = { state.go(Screen.PORTALS) }, primary = true, modifier = Modifier.focusRequester(fr))
                    }
                }
                return@Column
            }
            val tiles = listOf(
                TileDef(state.s("live"), count(Section.LIVE, state.s("live").lowercase().let { "" }).trim(), "▶", listOf(Color(0xFF6FC3FF), Color(0xFF3B6CF0), Color(0xFF2836C8)), Color(0xFF8FD0FF)) { state.go(Screen.LIVE) },
                TileDef(state.s("movies"), count(Section.MOVIES, ""), "🎬", listOf(Color(0xFFFFB38A), Color(0xFFF2736A), Color(0xFFD9456A)), Color(0xFFFFC9A8)) { state.go(Screen.MOVIES) },
                TileDef(state.s("series"), count(Section.SERIES, ""), "❐", listOf(Color(0xFFC9A0FF), Color(0xFF9D5CF2), Color(0xFF6A2BD8)), Color(0xFFD9C0FF)) { state.go(Screen.SERIES) },
                TileDef(state.s("fav"), state.favs.size.toString(), "★", listOf(Color(0xFF8AF0D0), Color(0xFF2FC4A0), Color(0xFF138A7A)), Color(0xFFA8F5DE)) { state.go(Screen.FAVORITES) },
                TileDef(state.s("settings"), "", "⚙", listOf(Color(0xFFFF9AD8), Color(0xFFE052B4), Color(0xFFA8308F)), Color(0xFFFFC0E8)) { state.go(Screen.SETTINGS) },
            )
            Spacer(Modifier.height(if (wide) 40.dp else 8.dp))
            if (wide) {
                Spacer(Modifier.weight(0.6f))
                Row(Modifier.fillMaxWidth().padding(horizontal = 40.dp), horizontalArrangement = Arrangement.spacedBy(26.dp)) {
                    tiles.forEachIndexed { i, t ->
                        val rot = listOf(18f, 8f, 0f, -8f, -18f)[i]
                        Column(Modifier.weight(1f)) {
                            GlassTile(t, rot, if (i == 0) Modifier.focusRequester(fr) else Modifier, tall = true)
                            // mirrored reflection on the "floor"
                            Box(Modifier.fillMaxWidth().height(110.dp).padding(top = 10.dp).clipToBounds()) {
                                Box(Modifier.fillMaxWidth().wrapContentHeight(Alignment.Top, unbounded = true).align(Alignment.TopCenter)
                                    .graphicsLayer { scaleY = -1f; alpha = 0.32f; translationY = -0f }) {
                                    GlassTile(t, rot, Modifier, tall = true, reflection = true)
                                }
                                Box(Modifier.matchParentSize().background(Brush.verticalGradient(listOf(Color(0x00170A45), Color(0xF0120838)))))
                            }
                        }
                    }
                }
                Spacer(Modifier.weight(1f))
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(2),
                    modifier = Modifier.weight(1f).padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    items(tiles.size) { i -> GlassTile(tiles[i], 0f, if (i == 0) Modifier.focusRequester(fr) else Modifier, tall = false) }
                }
            }
            // Account / expiry (phones; on TV it is in the header)
            if (!wide) Row(Modifier.fillMaxWidth().padding(horizontal = 36.dp), verticalAlignment = Alignment.CenterVertically) {
                val acc = state.account
                val expText = when {
                    state.accountError -> "⚠"
                    acc == null -> "…"
                    acc.expires.isBlank() -> "—"
                    else -> acc.expires
                }
                Spacer(Modifier.weight(1f))
                Column(
                    Modifier.background(Color(0xE6160C3C), RoundedCornerShape(18.dp)).padding(horizontal = 18.dp, vertical = 10.dp),
                    horizontalAlignment = Alignment.End,
                ) {
                    Dim("MAC " + portal.mac.ifBlank { state.store.deviceMac }, 12)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Dim(state.s("exp") + " · " + portal.name + "  ", 13)
                        Text(expText, color = if (state.accountError) C.red else C.green, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold)
                    }
                }
            }
            Box(Modifier.fillMaxWidth().padding(vertical = 16.dp, horizontal = 12.dp)) {
            Row(
                Modifier.align(Alignment.Center).horizontalScroll(rememberScrollState())
                    .background(Color(0x1FFFFFFF), RoundedCornerShape(50)).border(1.dp, Color(0x26FFFFFF), RoundedCornerShape(50))
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RingPill("●", Color(0xFF5A7BFF), state.s("portals")) { state.go(Screen.PORTALS) }
                RingPill("↻", Color(0xFFFFB057), state.s("refresh")) { state.reload(); state.toast = state.s("refresh") }
                RingPill("🌐", Color(0xFF4FE0C5), state.s("language") + " : " + I18n.langName(state.lang)) { state.go(Screen.LANG) }
                if (wide) RingPill("⚙", Color(0xFFDE58C2), state.s("settings")) { state.go(Screen.SETTINGS) }
                RingPill("●", Color(0xFFFF4D5E), state.s("exit")) { state.exitAsk = true }
            }
            if (wide) Text("MAC: " + portal.mac.ifBlank { state.store.deviceMac }, color = Color(0x99FFFFFF), fontSize = 13.sp,
                modifier = Modifier.align(Alignment.CenterEnd).padding(end = 24.dp))
            }
        }
    }
}

@Composable
private fun RingPill(icon: String, ring: Color, label: String, onClick: () -> Unit) {
    val src = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val focused by src.collectIsFocusedAsState()
    Row(
        Modifier
            .scale(if (focused) 1.08f else 1f)
            .background(if (focused) ring.copy(alpha = 0.3f) else Color(0x40140A3C), RoundedCornerShape(50))
            .border(if (focused) 2.5.dp else 1.5.dp, if (focused) Color.White else ring, RoundedCornerShape(50))
            .clickable(interactionSource = src, indication = null, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(icon, color = ring, fontSize = 13.sp)
        Spacer(Modifier.width(8.dp))
        Text(label, color = C.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

@Composable
private fun GlassTile(t: TileDef, rot: Float, modifier: Modifier, tall: Boolean, reflection: Boolean = false) {
    val src = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val focused by src.collectIsFocusedAsState()
    val sc by androidx.compose.animation.core.animateFloatAsState(if (focused) 1.08f else 1f, label = "tile")
    val tileShape = RoundedCornerShape(26.dp)
    Box(
        modifier
            .fillMaxWidth()
            .height(if (tall) 250.dp else 150.dp)
            .graphicsLayer {
                rotationY = if (focused) 0f else rot
                cameraDistance = 30f * density
                scaleX = sc
                scaleY = sc
                shadowElevation = if (focused) 40f else 16f
                shape = RoundedCornerShape(26.dp)
                clip = true
                ambientShadowColor = t.colors[1]
                spotShadowColor = t.colors[1]
            }
            .background(Brush.verticalGradient(t.colors), tileShape)
            .border(if (focused) 3.dp else 1.5.dp, if (focused) Color.White else t.rim.copy(alpha = 0.8f), tileShape)
            .then(if (reflection) Modifier else Modifier.clickable(interactionSource = src, indication = null, onClick = t.go)),
    ) {
        // glass highlight
        Box(Modifier.fillMaxWidth().height(if (tall) 110.dp else 60.dp).background(Brush.verticalGradient(listOf(Color(0x66FFFFFF), Color(0x00FFFFFF))), RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp)))
        Box(
            Modifier.align(Alignment.TopEnd).padding(14.dp).size(if (tall) 64.dp else 46.dp)
                .background(Color(0x40FFFFFF), RoundedCornerShape(16.dp))
                .border(1.5.dp, Color(0x80FFFFFF), RoundedCornerShape(16.dp)),
            contentAlignment = Alignment.Center,
        ) { Text(t.icon, color = Color.White, fontSize = if (tall) 28.sp else 20.sp, fontWeight = FontWeight.Bold) }
        Column(Modifier.align(Alignment.BottomStart).padding(horizontal = 20.dp, vertical = 18.dp)) {
            Text(t.title, color = Color.White, fontSize = if (tall) 34.sp else 22.sp, fontWeight = FontWeight.Black, maxLines = 1,
                style = androidx.compose.ui.text.TextStyle(shadow = androidx.compose.ui.graphics.Shadow(Color(0x66000000), androidx.compose.ui.geometry.Offset(0f, 4f), 10f)))
            if (t.sub.isNotBlank()) Text(t.sub, color = Color(0xE6FFFFFF), fontSize = if (tall) 17.sp else 13.sp, fontWeight = FontWeight.Medium)
        }
    }
}
