package com.cor.iptv

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import androidx.compose.foundation.border
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.ui.focus.onFocusChanged

const val ALL = "*"
const val FAV = "__fav__"

private fun cacheKey(section: Section, cat: String) = section.name + "|" + cat

suspend fun loadItems(state: AppState, section: Section, cat: String): List<Item> {
    val key = cacheKey(section, cat)
    state.items[key]?.let { return it }
    val p = state.provider() ?: return emptyList()
    val list = p.items(section, cat)
    state.items[key] = list
    return list
}

@Composable
fun BrowseScreen(state: AppState, section: Section) {
    var selected by remember(section) { mutableStateOf(ALL) }
    var loadingCats by remember { mutableStateOf(false) }
    var loadingItems by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var retry by remember { mutableIntStateOf(0) }
    val cats = state.categories[section]
    val title = when (section) { Section.LIVE -> state.s("live"); Section.MOVIES -> state.s("movies"); Section.SERIES -> state.s("series") }

    LaunchedEffect(section, state.dataVersion, retry) {
        if (state.categories[section] != null) return@LaunchedEffect
        val p = state.provider() ?: return@LaunchedEffect
        loadingCats = true
        error = null
        try {
            state.categories[section] = p.categories(section)
        } catch (e: Exception) {
            error = e.message ?: "error"
        }
        loadingCats = false
    }
    LaunchedEffect(cats) {
        // Movies and series: open the first category instead of loading the whole library at once.
        if (section != Section.LIVE && selected == ALL && !cats.isNullOrEmpty()) {
            cats.firstOrNull { !it.isAdult }?.let { selected = it.id }
        }
    }
    val listKey = if (selected == FAV) cacheKey(section, ALL) else cacheKey(section, selected)
    LaunchedEffect(section, selected, state.dataVersion, retry, cats) {
        if (cats == null) return@LaunchedEffect
        val cat = if (selected == FAV) ALL else selected
        if (state.items[cacheKey(section, cat)] != null) return@LaunchedEffect
        loadingItems = true
        error = null
        try {
            loadItems(state, section, cat)
        } catch (e: Exception) {
            error = e.message ?: "error"
        }
        loadingItems = false
    }

    Column(Modifier.fillMaxSize()) {
        Header(state, title = title, showBack = true)
        if (state.activePortal == null) {
            ErrorBox(state, state.s("noP"), "", onRetry = { state.go(Screen.PORTALS) }); return@Column
        }
        if (error != null && cats == null) {
            ErrorBox(state, state.s("errNet"), state.s("errNetTxt"), onRetry = { retry++ }); return@Column
        }
        if (cats == null || loadingCats) { Loading(state); return@Column }
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val wide = maxWidth > 700.dp
            val selCat = cats.firstOrNull { it.id == selected }
            val all = state.items[listKey]
            val list = when {
                all == null -> null
                selected == FAV -> all.filter { state.isFav(it) }
                else -> all
            }
            val chips: List<Pair<String, String>> = listOf(ALL to state.s("all"), FAV to "★ " + state.s("fav")) + cats.map { it.id to it.name }
            val pick: (String) -> Unit = { id ->
                val c = cats.firstOrNull { it.id == id }
                if (state.isLocked(c)) {
                    state.requirePin { state.unlocked[id] = true; selected = id }
                } else {
                    selected = id
                }
                Unit
            }
            if (wide) {
                Column(Modifier.fillMaxSize()) {
                    Row(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 24.dp)) {
                        CategoryPanel(state, cats, chips, selected, pick, Modifier.width(310.dp).fillMaxHeight())
                        Spacer(Modifier.width(20.dp))
                        if (section == Section.LIVE) {
                            LiveColumns(state, list, loadingItems, error, selCat) { retry++ }
                        } else {
                            Box(Modifier.weight(1f).fillMaxHeight()) {
                                VodArea(state, section, list, loadingItems, error, selCat) { retry++ }
                            }
                        }
                    }
                    HintBar(state)
                }
            } else {
                Column(Modifier.fillMaxSize()) {
                    LazyRow(Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(chips) { (id, name) ->
                            FocusCard(onClick = { pick(id) }, shape = RoundedCornerShape(50), selected = id == selected) {
                                Text(name, color = C.text, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1, modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp))
                            }
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Box(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                        ItemsArea(state, section, list, loadingItems, error, selCat, wide = false) { retry++ }
                    }
                }
            }
        }
    }
}

@Composable
fun ItemsArea(state: AppState, section: Section, list: List<Item>?, loading: Boolean, error: String?, cat: Category?, wide: Boolean, onRetry: () -> Unit) {
    when {
        state.isLocked(cat) -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("🔒", fontSize = 48.sp)
                Title(state.s("locked") + " · 18+", 22)
                Pill("PIN", onClick = { state.requirePin { state.unlocked[cat!!.id] = true } }, primary = true)
            }
        }
        error != null && list == null -> ErrorBox(state, state.s("errNet"), state.s("errNetTxt") + "\n(" + error.take(80) + ")", onRetry)
        list == null || loading -> Loading(state)
        list.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Title(if (section == Section.LIVE) state.s("noResults") else state.s("noContent"), 20)
                Dim(if (section == Section.LIVE) "" else state.s("noContentTxt"), 14)
            }
        }
        section == Section.LIVE -> LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            itemsIndexed(list, key = { _, it -> it.key }) { i, ch ->
                ChannelRow(state, ch, i) { state.play(list, i) }
            }
        }
        else -> LazyVerticalGrid(
            columns = GridCells.Adaptive(if (wide) 150.dp else 105.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            itemsIndexed(list, key = { _, it -> it.key }) { i, it ->
                Poster(state, it) {
                    if (section == Section.SERIES) {
                        state.currentSeries = it
                        state.go(Screen.SERIES_DETAIL)
                    } else state.play(list, i)
                }
            }
        }
    }
}

@Composable
fun ChannelRow(state: AppState, ch: Item, index: Int, onClick: () -> Unit) {
    FocusCard(onClick = onClick, modifier = Modifier.fillMaxWidth().height(66.dp)) {
        Row(Modifier.fillMaxSize().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(if (ch.number > 0) ch.number.toString() else (index + 1).toString(), color = C.gold, fontSize = 16.sp, fontWeight = FontWeight.Bold, modifier = Modifier.width(52.dp))
            Box(Modifier.size(width = 64.dp, height = 44.dp).clip(RoundedCornerShape(8.dp)).background(Color(0x22FFFFFF)), contentAlignment = Alignment.Center) {
                if (ch.logo.isNotBlank()) AsyncImage(model = ch.logo, contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize().padding(4.dp))
                else Text(ch.name.take(3).uppercase(), color = C.dim, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.width(12.dp))
            Text(ch.name, color = C.text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            if (state.isFav(ch)) Text("★", color = C.gold, fontSize = 18.sp)
        }
    }
}

@Composable
fun Poster(state: AppState, it: Item, onClick: () -> Unit) {
    FocusCard(onClick = onClick, modifier = Modifier.fillMaxWidth().aspectRatio(0.68f), shape = RoundedCornerShape(14.dp), background = Brush.verticalGradient(listOf(Color(0xFF3A2A7A), Color(0xFF1A1040)))) {
        Box(Modifier.fillMaxSize()) {
            if (it.logo.isNotBlank()) AsyncImage(model = it.logo, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            Box(Modifier.fillMaxWidth().align(Alignment.BottomCenter).background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xE6000000)))).padding(8.dp)) {
                Text(it.name, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            if (it.rating.isNotBlank() && it.rating != "0") {
                Text("★ " + it.rating.take(3), color = C.gold, fontSize = 11.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.align(Alignment.TopStart).padding(6.dp).background(Color(0x99000000), RoundedCornerShape(6.dp)).padding(horizontal = 6.dp, vertical = 2.dp))
            }
            if (state.isFav(it)) Text("★", color = C.gold, fontSize = 18.sp, modifier = Modifier.align(Alignment.TopEnd).padding(6.dp))
        }
    }
}

/* ---------------------------------------------------------------- Series detail */

@Composable
fun SeriesScreen(state: AppState) {
    val series = state.currentSeries ?: run { state.back(); return }
    var eps by remember(series.key) { mutableStateOf<List<Episode>?>(null) }
    var error by remember { mutableStateOf(false) }
    var season by remember(series.key) { mutableIntStateOf(-1) }
    var retry by remember { mutableIntStateOf(0) }
    LaunchedEffect(series.key, retry) {
        error = false
        try {
            val e = state.provider()?.episodes(series) ?: emptyList()
            eps = e
            if (season < 0) season = e.firstOrNull()?.season ?: 1
        } catch (ex: Exception) {
            error = true
        }
    }
    Column(Modifier.fillMaxSize()) {
        Header(state, title = series.name, showBack = true)
        val list = eps
        when {
            error -> ErrorBox(state, state.s("errNet"), state.s("errNetTxt")) { retry++ }
            list == null -> Loading(state)
            else -> Row(Modifier.fillMaxSize().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Column(Modifier.width(220.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(Modifier.fillMaxWidth().aspectRatio(0.68f).clip(RoundedCornerShape(16.dp)).background(Color(0x33FFFFFF))) {
                        if (series.logo.isNotBlank()) AsyncImage(model = series.logo, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                    }
                    Pill((if (state.isFav(series)) "★ " else "☆ ") + state.s("fav"), onClick = { state.toggleFav(series) })
                    if (series.plot.isNotBlank()) Dim(series.plot, 12, lines = 6)
                }
                Column(Modifier.weight(1f)) {
                    val seasons = list.map { it.season }.distinct().sorted()
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(seasons) { sn ->
                            FocusCard(onClick = { season = sn }, shape = RoundedCornerShape(50), selected = sn == season) {
                                Text(state.s("season") + " " + sn, color = C.text, fontSize = 14.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp))
                            }
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    val shown = list.filter { it.season == season }
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(shown) { ep ->
                            FocusCard(onClick = { state.playEpisode(series, list, list.indexOf(ep)) }, modifier = Modifier.fillMaxWidth().height(58.dp)) {
                                Row(Modifier.fillMaxSize().padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Text("E" + ep.number, color = C.gold, fontSize = 15.sp, fontWeight = FontWeight.Bold, modifier = Modifier.width(56.dp))
                                    Text(ep.title, color = C.text, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                                    Text("▶", color = C.text, fontSize = 16.sp)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/* ---------------------------------------------------------------- Favorites */

@Composable
fun FavoritesScreen(state: AppState) {
    var lists by remember { mutableStateOf<Map<Section, List<Item>>?>(null) }
    LaunchedEffect(state.dataVersion) {
        val out = HashMap<Section, List<Item>>()
        for (sec in Section.values()) {
            out[sec] = runCatching { loadItems(state, sec, ALL) }.getOrDefault(emptyList()).filter { state.isFav(it) }
        }
        lists = out
    }
    Column(Modifier.fillMaxSize()) {
        Header(state, title = "★ " + state.s("fav"), showBack = true)
        val l = lists
        if (l == null) { Loading(state); return@Column }
        val total = l.values.sumOf { it.size }
        if (total == 0) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Dim(state.s("favEmpty"), 16, lines = 3) }
            return@Column
        }
        LazyColumn(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            for (sec in Section.values()) {
                val items = l[sec].orEmpty()
                if (items.isEmpty()) continue
                item { Title(when (sec) { Section.LIVE -> state.s("live"); Section.MOVIES -> state.s("movies"); Section.SERIES -> state.s("series") }, 18) }
                itemsIndexed(items) { i, it ->
                    ChannelRow(state, it, i) {
                        if (sec == Section.SERIES) { state.currentSeries = it; state.go(Screen.SERIES_DETAIL) } else state.play(items, i)
                    }
                }
            }
        }
    }
}

/* ---------------------------------------------------------------- Search */

@Composable
fun SearchScreen(state: AppState) {
    var q by remember { mutableStateOf("") }
    var pool by remember { mutableStateOf<Map<Section, List<Item>>?>(null) }
    LaunchedEffect(state.dataVersion) {
        val out = HashMap<Section, List<Item>>()
        for (sec in Section.values()) out[sec] = runCatching { loadItems(state, sec, ALL) }.getOrDefault(emptyList())
        pool = out
    }
    Column(Modifier.fillMaxSize()) {
        Header(state, title = state.s("search"), showBack = true)
        OutlinedTextField(
            value = q,
            onValueChange = { q = it },
            singleLine = true,
            placeholder = { Text(state.s("searchPh")) },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            colors = OutlinedTextFieldDefaults.colors(focusedTextColor = C.text, unfocusedTextColor = C.text, focusedBorderColor = C.gold, unfocusedBorderColor = C.glassBorder),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        )
        Spacer(Modifier.height(12.dp))
        val p = pool
        if (p == null) { Loading(state); return@Column }
        val query = q.trim().lowercase()
        if (query.length < 2) return@Column
        val results = Section.values().associateWith { sec -> p[sec].orEmpty().filter { it.name.lowercase().contains(query) }.take(60) }
        if (results.values.all { it.isEmpty() }) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Dim(state.s("noResults"), 16) }
            return@Column
        }
        LazyColumn(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            for (sec in Section.values()) {
                val items = results[sec].orEmpty()
                if (items.isEmpty()) continue
                item { Title(when (sec) { Section.LIVE -> state.s("live"); Section.MOVIES -> state.s("movies"); Section.SERIES -> state.s("series") } + " · " + items.size, 17) }
                itemsIndexed(items) { i, it ->
                    ChannelRow(state, it, i) {
                        if (sec == Section.SERIES) { state.currentSeries = it; state.go(Screen.SERIES_DETAIL) } else state.play(items, i)
                    }
                }
            }
        }
    }
}


@Composable
fun CategoryPanel(state: AppState, cats: List<Category>, chips: List<Pair<String, String>>, selected: String, pick: (String) -> Unit, modifier: Modifier) {
    LazyColumn(
        modifier.background(Color(0x1FFFFFFF), RoundedCornerShape(26.dp)).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        items(chips) { (id, name) ->
            val c = cats.firstOrNull { it.id == id }
            val on = id == selected
            val icon = when (id) { ALL -> "🌐"; FAV -> "★"; else -> flagFor(name) }
            FocusCard(
                onClick = { pick(id) },
                modifier = Modifier.fillMaxWidth().height(58.dp),
                shape = RoundedCornerShape(50),
                background = if (on) Brush.horizontalGradient(listOf(Color(0xFFFFB060), Color(0xFFF2736A))) else null,
                focusScale = 1.05f,
            ) {
                Row(Modifier.fillMaxSize().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(icon, fontSize = 22.sp, color = C.gold)
                    Spacer(Modifier.width(12.dp))
                    Text(name, color = Color.White, fontSize = 17.sp, fontWeight = if (on) FontWeight.Bold else FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    if (c != null && c.isAdult && state.store.parental) Text(if (state.isLocked(c)) "🔒" else "🔓", fontSize = 14.sp)
                }
            }
        }
    }
}

@Composable
fun androidx.compose.foundation.layout.RowScope.LiveColumns(state: AppState, list: List<Item>?, loading: Boolean, error: String?, cat: Category?, onRetry: () -> Unit) {
    if (list == null || list.isEmpty() || state.isLocked(cat) || (error != null && list == null) || loading) {
        Box(Modifier.weight(1f).fillMaxHeight()) { ItemsArea(state, Section.LIVE, list, loading, error, cat, wide = true, onRetry = onRetry) }
        return
    }
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var preview by remember(list) { mutableIntStateOf(0) }
    val ctrl = remember { StreamController(ctx) }
    androidx.compose.runtime.DisposableEffect(Unit) { onDispose { ctrl.release() } }
    val cur = list.getOrNull(preview)
    var epg by remember(cur?.key) { mutableStateOf<List<EpgEntry>>(emptyList()) }
    LaunchedEffect(cur?.key) {
        if (cur != null) {
            ctrl.load(state, cur, null, null)
            epg = runCatching { state.provider()?.epg(cur) ?: emptyList() }.getOrDefault(emptyList())
        }
    }
    LazyColumn(Modifier.weight(1.15f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        itemsIndexed(list, key = { _, it -> it.key }) { i, ch ->
            val on = i == preview
            FocusCard(
                onClick = { if (on) state.play(list, i) else preview = i },
                modifier = Modifier.fillMaxWidth().height(76.dp),
                shape = RoundedCornerShape(20.dp),
                background = if (on) Brush.horizontalGradient(listOf(Color(0xFF5B3DF0), Color(0xFF7A5CFF))) else null,
                selected = on,
                focusScale = 1.03f,
            ) {
                Row(Modifier.fillMaxSize().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(width = 86.dp, height = 50.dp), contentAlignment = Alignment.Center) {
                        if (ch.logo.isNotBlank()) AsyncImage(model = ch.logo, contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
                        else Text(ch.name.take(3).uppercase(), color = C.gold, fontSize = 18.sp, fontWeight = FontWeight.Black)
                    }
                    Spacer(Modifier.width(14.dp))
                    Text(ch.name, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    if (state.isFav(ch)) Text("★ ", color = C.gold, fontSize = 18.sp)
                    Text(if (ch.number > 0) ch.number.toString() else (i + 1).toString(), color = Color(0xCCFFFFFF), fontSize = 20.sp)
                }
            }
        }
    }
    Spacer(Modifier.width(20.dp))
    Column(
        Modifier.weight(1f).fillMaxHeight().background(Color(0x1FFFFFFF), RoundedCornerShape(26.dp)).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(18.dp)).background(Color.Black)) {
            StreamSurface(ctrl, Modifier.fillMaxSize())
            if (ctrl.failed) {
                Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("⚠", color = C.orange, fontSize = 28.sp)
                    Dim(state.s("errCh"), 13)
                    if (ctrl.lastError.isNotBlank()) Dim(ctrl.lastError, 10, C.orange, lines = 2)
                }
            } else if (ctrl.buffering) {
                CircularProgressIndicator(color = C.gold, modifier = Modifier.align(Alignment.Center).size(40.dp))
            }
        }
        if (cur != null) {
            Text(cur.name, color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val now = epg.firstOrNull()
            Text(if (now != null) now.start + " - " + now.title else state.s("epgGuide") + ": —", color = Color.White, fontSize = 18.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Box(Modifier.fillMaxWidth().height(5.dp).background(Color(0x33FFFFFF), RoundedCornerShape(5.dp))) {
                Box(Modifier.fillMaxWidth(if (now != null) 0.55f else 0f).height(5.dp).background(Brush.horizontalGradient(listOf(Color(0xFFFF7A59), Color(0xFFFFD36B))), RoundedCornerShape(5.dp)))
            }
            epg.drop(1).take(2).forEach { e -> Dim(e.start + " - " + e.title, 15, Color(0xCCFFFFFF)) }
            Spacer(Modifier.weight(1f))
            Pill("⛶  " + state.s("play"), onClick = { state.play(list, preview) }, primary = true)
        }
    }
}

@Composable
fun VodArea(state: AppState, section: Section, list: List<Item>?, loading: Boolean, error: String?, cat: Category?, onRetry: () -> Unit) {
    if (list == null || list.isEmpty() || state.isLocked(cat) || loading) {
        ItemsArea(state, section, list, loading, error, cat, wide = true, onRetry = onRetry)
        return
    }
    var heroIdx by remember(list) { mutableIntStateOf(0) }
    val hero = list.getOrNull(heroIdx) ?: list.first()
    val open: (Int) -> Unit = { i ->
        val it = list[i]
        if (section == Section.SERIES) { state.currentSeries = it; state.go(Screen.SERIES_DETAIL) } else state.play(list, i)
    }
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Box(
            Modifier.fillMaxWidth().height(250.dp).clip(RoundedCornerShape(24.dp))
                .background(Brush.horizontalGradient(listOf(Color(0xFF0E0A2A), Color(0xFF2A1A6A))))
                .border(2.dp, Color(0xFF4F86FF), RoundedCornerShape(24.dp)),
        ) {
            if (hero.logo.isNotBlank()) {
                AsyncImage(model = hero.logo, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxHeight().fillMaxWidth(0.55f).align(Alignment.CenterEnd))
            }
            Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(0f to Color(0xFF0B0826), 0.45f to Color(0xE60B0826), 0.75f to Color(0x330B0826))))
            Column(Modifier.align(Alignment.CenterStart).padding(start = 30.dp, end = 30.dp).fillMaxWidth(0.6f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(hero.name.uppercase(), color = Color(0xFFFFC94D), fontSize = 32.sp, fontWeight = FontWeight.Black, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (hero.plot.isNotBlank()) Dim(hero.plot, 15, Color(0xDDFFFFFF), lines = 2)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (hero.rating.isNotBlank() && hero.rating != "0") Text("★ " + hero.rating.take(3) + "/10   ", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                    Text("HD", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Black, modifier = Modifier.border(2.dp, Color(0xFFB98CFF), RoundedCornerShape(8.dp)).padding(horizontal = 8.dp, vertical = 2.dp))
                }
                RowGap(12.dp) {
                    Pill("▶  " + state.s("playNow"), onClick = { open(heroIdx) }, primary = true)
                    Pill((if (state.isFav(hero)) "★ " else "☆ ") + state.s("fav"), onClick = { state.toggleFav(hero) })
                }
            }
        }
        LazyVerticalGrid(columns = GridCells.Adaptive(160.dp), horizontalArrangement = Arrangement.spacedBy(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            itemsIndexed(list, key = { _, it -> it.key }) { i, it ->
                Box(Modifier.onFocusChanged { f -> if (f.hasFocus) heroIdx = i }) {
                    Poster(state, it) { open(i) }
                }
            }
        }
    }
}
