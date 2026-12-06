package com.cor.iptv

import androidx.compose.foundation.verticalScroll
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
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.offset
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun CorApp(store: Store, onExit: () -> Unit) {
    // TVs and big landscape screens: lay the UI out on a 1600-wide canvas, so it fits any TV (960, 1280 or 1920 dp wide).
    val cfg = androidx.compose.ui.platform.LocalConfiguration.current
    val isTv = (cfg.uiMode and android.content.res.Configuration.UI_MODE_TYPE_MASK) == android.content.res.Configuration.UI_MODE_TYPE_TELEVISION
    val scaleUi = isTv || (cfg.screenWidthDp >= 900 && cfg.screenWidthDp > cfg.screenHeightDp)
    val d = androidx.compose.ui.platform.LocalDensity.current
    if (scaleUi && cfg.screenWidthDp > 0) {
        val nd = androidx.compose.ui.unit.Density(d.density * cfg.screenWidthDp / 1600f, 1f)
        androidx.compose.runtime.CompositionLocalProvider(androidx.compose.ui.platform.LocalDensity provides nd) { CorAppContent(store, onExit) }
    } else {
        CorAppContent(store, onExit)
    }
}

@Composable
private fun CorAppContent(store: Store, onExit: () -> Unit) {
    val state = remember { AppState(store).also { MemoryManager.state = it } }
    LaunchedEffect(Unit) { Diag.firstScreen() }
    MaterialTheme(colorScheme = darkColorScheme(primary = C.gold, background = Color(0xFF110E11), surface = Color(0xFF1E1A1D)), typography = premiumTypography()) {
        Box(Modifier.fillMaxSize().background(C.bg)) {
            SilkBackground(Modifier.fillMaxSize())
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
                Screen.MOVIES -> NetflixBrowse(state, Section.MOVIES)
                Screen.SERIES -> NetflixBrowse(state, Section.SERIES)
                Screen.SERIES_DETAIL -> SeriesScreen(state)
                Screen.PLAYER -> PlayerScreen(state)
                Screen.PORTALS -> PortalsScreen(state)
                Screen.SETTINGS -> SettingsScreen(state)
                Screen.SEARCH -> SearchScreen(state)
                Screen.FAVORITES -> FavoritesScreen(state)
                Screen.REPLAY -> ReplayScreen(state)
            }
            state.pinAction?.let { PinDialog(state) }
            if (state.exitAsk) ExitDialog(state, onExit)
            state.toast?.let { msg ->
                LaunchedEffect(msg) { delay(2500); state.toast = null }
                Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.BottomCenter) {
                    Box(Modifier.glassPanel(16.dp).background(Color(0xE6150F12)).padding(horizontal = 20.dp, vertical = 12.dp)) {
                        Text(msg, color = C.text, fontSize = 16.sp)
                    }
                }
            }
        }
    }
}

/** Days until the subscription ends; understands 16.01.2028, 2028-01-16 and "January 16, 2028, 7:00 pm". */
fun daysLeft(exp: String): Int? {
    val cal = java.util.Calendar.getInstance()
    val dmy = Regex("(\\d{1,2})\\.(\\d{1,2})\\.(\\d{4})").find(exp)
    val ymd = Regex("(\\d{4})-(\\d{1,2})-(\\d{1,2})").find(exp)
    val mdy = Regex("([A-Za-z]{3,})\\.? (\\d{1,2}),? (\\d{4})").find(exp)
    when {
        dmy != null -> cal.set(dmy.groupValues[3].toInt(), dmy.groupValues[2].toInt() - 1, dmy.groupValues[1].toInt(), 23, 59)
        ymd != null -> cal.set(ymd.groupValues[1].toInt(), ymd.groupValues[2].toInt() - 1, ymd.groupValues[3].toInt(), 23, 59)
        mdy != null -> {
            val months = listOf("jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec")
            val mo = months.indexOf(mdy.groupValues[1].take(3).lowercase())
            if (mo < 0) return null
            cal.set(mdy.groupValues[3].toInt(), mo, mdy.groupValues[2].toInt(), 23, 59)
        }
        else -> return null
    }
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
                            on -> Brush.verticalGradient(listOf(Color(0xFF7A1424), Color(0xFF4A0C1A)))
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
fun BrandLogo(size: androidx.compose.ui.unit.Dp) {
    Image(painterResource(R.drawable.logo), null, Modifier.size(size), contentScale = androidx.compose.ui.layout.ContentScale.Fit)
}

@Composable
fun PortalChip(state: AppState, modifier: Modifier = Modifier, small: Boolean = false) {
    val p = state.activePortal ?: return
    val exp = state.account?.expires.orEmpty()
    val d = daysLeft(exp)
    val kind = when (p.kind) { PortalKind.MAC -> "MAC"; PortalKind.XTREAM -> "Xtream"; PortalKind.M3U -> "M3U" }
    val txt = "Portal: " + kind + (if (d != null) " • " + d + " " + state.s("days") else if (exp.isNotBlank()) " • " + exp else "")
    Row(
        modifier.clip(RoundedCornerShape(50)).background(C.glassFill).border(1.2.dp, C.rim, RoundedCornerShape(50))
            .padding(horizontal = if (small) 10.dp else 14.dp, vertical = if (small) 4.dp else 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(if (small) 12.dp else 16.dp).background(C.goldBrush, RoundedCornerShape(4.dp)).border(1.dp, Color(0xFFFFD38A), RoundedCornerShape(4.dp)))
        Spacer(Modifier.width(8.dp))
        Text(txt, color = C.text, fontSize = if (small) 12.sp else 17.sp, maxLines = 1, softWrap = false)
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
        val barShape = RoundedCornerShape(bottomStart = 22.dp, bottomEnd = 22.dp)
        val bar = Modifier.fillMaxWidth()
            .background(Brush.verticalGradient(listOf(Color(0xCC1C181B), Color(0x99151215), Color(0x330F0C0E))), barShape)
            .border(1.dp, Brush.horizontalGradient(listOf(Color(0x00E9C48A), Color(0x99E0485A), Color(0xCCE9C48A), Color(0x00E9C48A))), barShape)
        if (!narrow) {
            Box(Modifier.fillMaxWidth()) {
                Row(bar.padding(horizontal = 28.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (showBack) {
                        Pill("‹", onClick = { state.back() })
                        Spacer(Modifier.width(14.dp))
                    }
                    BrandLogo(72.dp)
                    Spacer(Modifier.width(16.dp))
                    GoldTitle("COR IPTV PREMIUM", 24)
                    if (title != null) {
                        Text("  ·  " + title, color = C.dim, fontSize = 22.sp, maxLines = 1, softWrap = false)
                    }
                    Spacer(Modifier.weight(0.6f))
                    FocusCard(onClick = { state.go(Screen.SEARCH) }, modifier = Modifier.width(440.dp), shape = RoundedCornerShape(50), focusScale = 1.03f) {
                        Row(Modifier.padding(horizontal = 18.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                            androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.Filled.Search, null, tint = C.text, modifier = Modifier.size(24.dp))
                            Spacer(Modifier.width(12.dp))
                            Text(state.s("search") + "…", color = C.text, fontSize = 20.sp, maxLines = 1)
                        }
                    }
                    Spacer(Modifier.weight(1f))
                    Text(clock, color = C.text, fontSize = 38.sp, fontWeight = FontWeight.Normal, maxLines = 1, softWrap = false)
                }
                if (title == null) PortalChip(state, Modifier.align(Alignment.BottomEnd).padding(end = 40.dp).offset(y = 22.dp))
            }
            return@BoxWithConstraints
        }
        Row(
            bar.padding(horizontal = 12.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (showBack) {
                Pill("‹", onClick = { state.back() })
                Spacer(Modifier.width(8.dp))
            }
            BrandLogo(30.dp)
            Spacer(Modifier.width(8.dp))
            if (title == null) {
                GoldTitle("COR IPTV PREMIUM", 13, Modifier.weight(1f))
            } else {
                Text(title, color = C.text, fontSize = 20.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            }
            FocusCard(onClick = { state.go(Screen.SEARCH) }, shape = RoundedCornerShape(50)) {
                androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.Filled.Search, contentDescription = state.s("search"),
                    tint = C.text, modifier = Modifier.padding(6.dp).size(18.dp))
            }
            Spacer(Modifier.width(10.dp))
            Text(clock, color = C.text, fontSize = 16.sp, maxLines = 1, softWrap = false)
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
            Title(if (first) I18n.t("en", "welcome") + " · COR IPTV PREMIUM" else state.s("chooseLang"), 24)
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

private data class CardDef(val title: String, val sub: String, val icon: PIcon, val light: Color, val dark: Color, val tint: Color, val go: () -> Unit)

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
            if (e is kotlinx.coroutines.CancellationException) throw e
                state.accountError = true
            }
        }
        runCatching { loadItems(state, Section.LIVE, ALL) }
        // Movies / series totals, fetched cheaply in the background (the lists themselves load per category).
        for (sec in listOf(Section.MOVIES, Section.SERIES)) {
            if (state.counts[sec] == null) {
                try { p.count(sec)?.let { state.counts[sec] = it } } catch (e: Exception) { if (e is kotlinx.coroutines.CancellationException) throw e }
            }
        }
        // posters for the Films / Series cards: the first category of each
        for (sec in listOf(Section.MOVIES, Section.SERIES)) {
            if (cardPics(state, sec).isNotEmpty()) continue
            try {
                val cats = state.categories[sec] ?: p.categories(sec).also { state.categories[sec] = it }
                cats.firstOrNull { !it.isAdult && !state.isLocked(it) }?.let { loadItems(state, sec, it.id) }
            } catch (e: Exception) { if (e is kotlinx.coroutines.CancellationException) throw e }
        }
    }
    LaunchedEffect(Unit) { runCatching { fr.requestFocus() } }
    fun count(sec: Section, word: String): String = (state.items[sec.name + "|" + ALL]?.size ?: state.counts[sec])?.let { "%,d".format(it).replace(',', ' ').replace('\u00a0', ' ') + " " + word } ?: ""
    if (state.activePortal == null) { PortalsScreen(state); return }
    LaunchedEffect(state.activeId) { state.loadRecent() }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = maxWidth > 700.dp
        val tileH = maxHeight * 0.40f
        val tiles = listOf(
            HomeTile(state.s("live").uppercase(), state.s("liveSub"), CorIcons.LiveTv, count(Section.LIVE, state.s("channels"))) { state.go(Screen.LIVE) },
            HomeTile(state.s("movies").uppercase(), state.s("moviesSub"), CorIcons.Movie, count(Section.MOVIES, state.s("movies").lowercase())) { state.go(Screen.MOVIES) },
            HomeTile(state.s("series").uppercase(), state.s("seriesSub"), CorIcons.Tv, count(Section.SERIES, state.s("series").lowercase())) { state.go(Screen.SERIES) },
            HomeTile(state.s("replay").uppercase(), state.s("replaySub"), CorIcons.History, "") { state.go(Screen.REPLAY) },
        )
        // Continue Watching: what was watched last; until then, the first films of the list
        val cont: List<Item> = state.recent.ifEmpty {
            state.items.entries.firstOrNull { it.key.startsWith(Section.MOVIES.name + "|") && it.value.isNotEmpty() }?.value?.take(8).orEmpty()
        }
        fun open(it: Item) { if (it.section == Section.SERIES) { state.currentSeries = it; state.go(Screen.SERIES_DETAIL) } else state.play(listOf(it), 0) }
        val pills = listOf<Pair<String, () -> Unit>>(
            state.s("portals") to { state.go(Screen.PORTALS) },
            state.s("favorites") to { state.go(Screen.FAVORITES) },
            state.s("settings") to { state.go(Screen.SETTINGS) },
            state.s("refreshList") to { state.reload(); state.toast = state.s("refresh") },
            state.s("exit") to { state.exitAsk = true },
        )
        Column(Modifier.fillMaxSize()) {
            Header(state)
            if (wide) {
                Spacer(Modifier.weight(0.35f))
                Row(Modifier.fillMaxWidth().padding(horizontal = 56.dp).height(tileH), horizontalArrangement = Arrangement.spacedBy(26.dp), verticalAlignment = Alignment.CenterVertically) {
                    tiles.forEachIndexed { i, t -> HomeTileView(t, Modifier.weight(if (i == 0) 1.25f else 1f).fillMaxHeight(if (i == 0) 1f else 0.9f), big = i == 0, focus = if (i == 0) fr else null) }
                }
                Spacer(Modifier.weight(0.25f))
                if (cont.isNotEmpty()) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 56.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(if (state.recent.isNotEmpty()) state.s("continueW") else state.s("movies"), color = C.gold, fontSize = 22.sp, modifier = Modifier.width(230.dp))
                        androidx.compose.foundation.lazy.LazyRow(horizontalArrangement = Arrangement.spacedBy(18.dp), modifier = Modifier.weight(1f)) {
                            items(cont.size) { i -> ContinueCard(cont[i], Modifier.width(240.dp).height(118.dp)) { open(cont[i]) } }
                        }
                    }
                }
                Spacer(Modifier.weight(0.25f))
                Row(Modifier.fillMaxWidth().padding(horizontal = 56.dp).padding(bottom = 26.dp).glassPanel(40.dp).padding(14.dp), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                    pills.forEach { (t, f) -> GlossPill(t, f, Modifier.weight(1f), big = false, tv = true) }
                }
            } else {
                Column(Modifier.weight(1f).then(Modifier.verticalScroll(androidx.compose.foundation.rememberScrollState())).padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    PortalChip(state, small = true)
                    HomeTileView(tiles[0], Modifier.fillMaxWidth().height(172.dp), big = true, focus = fr, phone = true)
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        tiles.drop(1).forEach { HomeTileView(it, Modifier.weight(1f).height(124.dp), big = false, focus = null, small = true) }
                    }
                    if (cont.isNotEmpty()) {
                        Text(if (state.recent.isNotEmpty()) state.s("continueW") else state.s("movies"), color = C.gold, fontSize = 18.sp)
                        androidx.compose.foundation.lazy.LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            items(cont.size) { i -> ContinueCard(cont[i], Modifier.width(170.dp).height(96.dp)) { open(cont[i]) } }
                        }
                    }
                    pills.chunked(2).forEach { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { row.forEach { (t, f) -> GlossPill(t, f, Modifier.weight(1f)) } }
                    }
                }
            }
        }
    }
}

class HomeTile(val title: String, val sub: String, val icon: androidx.compose.ui.graphics.vector.ImageVector, val count: String, val go: () -> Unit)

/** A glossy dark tile with a champagne-gold rim; the focused one glows gold over a bordeaux light. */
@Composable
fun HomeTileView(t: HomeTile, modifier: Modifier, big: Boolean, focus: FocusRequester?, small: Boolean = false, phone: Boolean = false) {
    val src = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val focused by src.collectIsFocusedAsState()
    val sc by androidx.compose.animation.core.animateFloatAsState(if (focused) 1.05f else 1f, label = "tile")
    val shape = RoundedCornerShape(if (small) 18.dp else 28.dp)
    Box(
        modifier
            .graphicsLayer { scaleX = sc; scaleY = sc }
            .then(if (focused) Modifier.background(Brush.radialGradient(listOf(Color(0x997A1424), Color.Transparent)), shape) else Modifier)
            .padding(if (focused) 0.dp else 2.dp)
            .clip(shape)
            .background(Brush.verticalGradient(listOf(Color(0xFF3A3236), Color(0xFF231E21), Color(0xFF171316))), shape)
            .then(if (focused) Modifier.background(Brush.verticalGradient(listOf(Color(0x33E9C48A), Color(0x557A1424))), shape) else Modifier)
            .border(if (focused) 4.dp else 1.5.dp, if (focused) Brush.linearGradient(listOf(Color(0xFFFFF0CF), Color(0xFFE9C48A), Color(0xFFB0702C))) else C.rim, shape)
            .then(if (focus != null) Modifier.focusRequester(focus) else Modifier)
            .clickable(interactionSource = src, indication = null) { t.go() },
        contentAlignment = Alignment.Center,
    ) {
        // glass sheen
        Box(Modifier.matchParentSize().background(Brush.linearGradient(listOf(Color(0x22FFFFFF), Color.Transparent, Color.Transparent, Color(0x10FFFFFF)))))
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(10.dp)) {
            androidx.compose.material3.Icon(t.icon, null, tint = if (focused) Color(0xFFF7DDAA) else C.gold,
                modifier = Modifier.size(if (small) 30.dp else if (phone) 46.dp else if (big) 96.dp else 78.dp))
            Spacer(Modifier.height(if (small || phone) 6.dp else 14.dp))
            Text(t.title, maxLines = 1, softWrap = false, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                style = androidx.compose.ui.text.TextStyle(brush = C.goldText, fontSize = (if (small) 16 else if (phone) 26 else if (big) 52 else 42).sp, fontWeight = FontWeight.Bold, fontFamily = C.condensed))
            if (!small) Text(t.sub, color = C.text, fontSize = if (phone) 15.sp else if (big) 24.sp else 20.sp, maxLines = 1)
            if (t.count.isNotBlank()) Text(t.count, color = C.dim, fontSize = if (small) 12.sp else if (phone) 14.sp else 17.sp, maxLines = 1)
        }
    }
}

@Composable
private fun ContinueCard(it: Item, modifier: Modifier, onClick: () -> Unit) {
    FocusCard(onClick = onClick, modifier = modifier, shape = RoundedCornerShape(16.dp), focusScale = 1.06f) {
        Box(Modifier.fillMaxSize()) {
            if (it.logo.isNotBlank()) coil.compose.AsyncImage(it.logo, null, Modifier.fillMaxSize(), contentScale = androidx.compose.ui.layout.ContentScale.Crop)
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xCC000000)))))
            Text(it.name, color = C.text, fontSize = 15.sp, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                modifier = Modifier.align(Alignment.BottomStart).padding(horizontal = 10.dp, vertical = 8.dp))
        }
    }
}

/** Glass tile of the IBO-style main menu: 3D glass (light top edge, darker bottom), thin gold rim, gold-to-cyan frame when focused. */
@Composable
private fun GlassTileFrame(modifier: Modifier, radius: androidx.compose.ui.unit.Dp, onClick: () -> Unit, content: @Composable (Boolean) -> Unit) {
    val src = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val focused by src.collectIsFocusedAsState()
    val sc by androidx.compose.animation.core.animateFloatAsState(if (focused) 1.05f else 1f, label = "tile")
    val shape = RoundedCornerShape(radius)
    Box(
        modifier
            .graphicsLayer { scaleX = sc; scaleY = sc }
            .clip(shape)
            .background(
                if (focused) Brush.verticalGradient(listOf(Color(0xF05A5CB8), Color(0xF0322A86), Color(0xF01C1650)))
                else Brush.verticalGradient(listOf(Color(0x8C4A4E9A), Color(0x8C2A2666), Color(0xA6141036))), shape)
            .border(if (focused) 2.5.dp else 1.2.dp,
                if (focused) Brush.linearGradient(listOf(Color(0xFFFFE2B0), Color(0xFFFFF6E4), Color(0xFFF2D7A6), Color(0xFFC9F7FF)))
                else Brush.verticalGradient(listOf(Color(0x99FFFFFF), Color(0x55E9C48A), Color(0x99B08A4A))), shape)
            .clickable(interactionSource = src, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        // 3D: light falling on the upper half, shade at the bottom, bright top edge
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to Color(0x33FFFFFF), 0.45f to Color(0x08FFFFFF), 0.46f to Color(0x00FFFFFF), 1f to Color(0x33000000))))
        Box(Modifier.fillMaxWidth(0.86f).height(1.5.dp).align(Alignment.TopCenter).padding(top = 0.dp)
            .background(Brush.horizontalGradient(listOf(Color(0x00FFFFFF), Color(0xCCFFFFFF), Color(0x00FFFFFF)))))
        Box(Modifier.fillMaxWidth(0.6f).height(1.5.dp).align(Alignment.BottomCenter)
            .background(Brush.horizontalGradient(listOf(Color(0x00E9C48A), if (focused) Color(0xFFF2D7A6) else Color(0x99E9C48A), Color(0x00E9C48A)))))
        content(focused)
    }
}

private val tileTitle = androidx.compose.ui.text.TextStyle(
    shadow = androidx.compose.ui.graphics.Shadow(Color(0xAA000000), androidx.compose.ui.geometry.Offset(0f, 2f), 6f),
    letterSpacing = 2.sp,
)

@Composable
private fun MenuTile(c: CardDef, modifier: Modifier, big: Boolean = false) {
    GlassTileFrame(modifier, if (big) 30.dp else 26.dp, c.go) { focused ->
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            PremiumIcon(c.icon, Modifier.size(if (big) 104.dp else 84.dp), c.light, c.dark)
            Spacer(Modifier.height(if (big) 18.dp else 12.dp))
            Text(c.title, color = if (focused) Color(0xFFFFF3DC) else Color(0xFFF2DEB8), fontSize = if (big) 38.sp else 32.sp,
                fontWeight = FontWeight.Normal, fontFamily = BrandFont, maxLines = 1, softWrap = false, style = tileTitle)
            if (c.sub.isNotBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(c.sub, color = Color(0xFFD9CFE8), fontSize = if (big) 20.sp else 18.sp, maxLines = 1, softWrap = false, fontFamily = C.condensed,
                    style = androidx.compose.ui.text.TextStyle(letterSpacing = 1.sp))
            }
        }
    }
}

@Composable
private fun SmallTile(title: String, icon: PIcon?, modifier: Modifier, onClick: () -> Unit) {
    GlassTileFrame(modifier, 22.dp, onClick) { focused ->
        Row(horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
            if (icon != null) PremiumIcon(icon, Modifier.size(40.dp), Color(0xFFF6E2BC), Color(0xFF8A6A3A))
            else androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.Filled.Search, null, tint = Color(0xFFF2DEB8), modifier = Modifier.size(36.dp))
            Spacer(Modifier.width(14.dp))
            Text(title, color = if (focused) Color(0xFFFFF3DC) else Color(0xFFF2DEB8), fontSize = 24.sp, fontWeight = FontWeight.Normal,
                fontFamily = BrandFont, maxLines = 1, softWrap = false, style = tileTitle)
        }
    }
}

/** The glossy navy pill with gold edges used under the cards. */
@Composable
fun GlossPill(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, big: Boolean = false, gold: Boolean = false, tv: Boolean = false) {
    FocusCard(
        onClick = onClick,
        modifier = modifier.height(if (tv) 54.dp else if (big) 66.dp else 50.dp),
        shape = RoundedCornerShape(50),
        background = if (gold) Brush.verticalGradient(listOf(Color(0xFFE7B872), Color(0xFFB07A3A), Color(0xFF8A5A28)))
        else Brush.verticalGradient(listOf(Color(0xFF3E3539), Color(0xFF251F23), Color(0xFF181417))),
        focusScale = 1.05f,
    ) {
        Box(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxWidth().height(if (big) 26.dp else 20.dp).background(Brush.verticalGradient(listOf(Color(0x40FFFFFF), Color(0x00FFFFFF))), RoundedCornerShape(50)))
            Box(Modifier.fillMaxWidth(0.7f).height(2.dp).align(Alignment.BottomCenter).padding(bottom = 0.dp)
                .background(Brush.horizontalGradient(listOf(Color(0x00E9C48A), Color(0xFFE9C48A), Color(0x00E9C48A)))))
            Text(text, color = C.text, fontSize = if (tv) 21.sp else if (big) 28.sp else 16.sp, fontWeight = if (tv) FontWeight.Normal else FontWeight.Medium, fontFamily = if (tv) C.condensed else null, maxLines = 1, softWrap = false,
                overflow = androidx.compose.ui.text.style.TextOverflow.Clip,
                modifier = Modifier.align(Alignment.Center).padding(horizontal = if (big) 12.dp else 2.dp),
                style = androidx.compose.ui.text.TextStyle(shadow = androidx.compose.ui.graphics.Shadow(Color(0x99000000), androidx.compose.ui.geometry.Offset(0f, 2f), 4f)))
        }
    }
}

@Composable
private fun PremiumCardBody(c: CardDef, modifier: Modifier, tall: Boolean) {
    val src = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val focused by src.collectIsFocusedAsState()
    val sc by androidx.compose.animation.core.animateFloatAsState(if (focused) 1.07f else 1f, label = "card")
    val outer = RoundedCornerShape(if (tall) 34.dp else 24.dp)
    val inner = RoundedCornerShape(if (tall) 26.dp else 18.dp)
    Box(
        modifier
            .fillMaxWidth()
            .height(if (tall) 360.dp else 190.dp)
            .graphicsLayer {
                scaleX = sc; scaleY = sc
                shadowElevation = if (focused) 48f else 14f
                shape = outer
                ambientShadowColor = c.tint
                spotShadowColor = c.tint
            }
            .clip(outer)
            .background(Brush.verticalGradient(listOf(Color(0x40FFFFFF), Color(0x14FFFFFF))), outer)
            .border(1.5.dp, if (focused) c.tint else Color(0x55FFFFFF), outer)
            .clickable(interactionSource = src, indication = null, onClick = c.go)
            .padding(if (tall) 12.dp else 8.dp),
    ) {
        Box(
            Modifier.fillMaxSize()
                .clip(inner)
                .background(Brush.verticalGradient(listOf(c.tint.copy(alpha = 0.42f), c.dark.copy(alpha = 0.55f), Color(0xCC1A1518))), inner)
                .border(if (focused) 4.dp else 2.5.dp,
                    Brush.verticalGradient(listOf(Color(0xFFFFF1D6), c.tint, Color(0xFFE9C48A), c.tint)), inner),
        ) {
            // glass highlight
            Box(Modifier.fillMaxWidth().height(if (tall) 150.dp else 70.dp).background(Brush.verticalGradient(listOf(Color(0x40FFFFFF), Color(0x00FFFFFF))), inner))
            Column(Modifier.fillMaxSize().padding(10.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                PremiumIcon(c.icon, Modifier.size(if (tall) 120.dp else 62.dp), c.light, c.dark)
                Spacer(Modifier.height(if (tall) 34.dp else 10.dp))
                Text(c.title, maxLines = 1, softWrap = false,
                    style = androidx.compose.ui.text.TextStyle(brush = C.goldText, fontSize = if (tall) (if (c.title.length > 10) 26.sp else if (c.title.length > 8) 30.sp else 36.sp) else (if (c.title.length > 10) 14.sp else 18.sp), fontWeight = FontWeight.SemiBold, fontFamily = BrandFont, letterSpacing = 1.5.sp,
                        shadow = androidx.compose.ui.graphics.Shadow(Color(0xAA000000), androidx.compose.ui.geometry.Offset(0f, 3f), 8f)))
                if (c.sub.isNotBlank()) Text(c.sub, color = C.white, fontSize = if (tall) 24.sp else 14.sp, maxLines = 1)
            }
        }
    }
}
