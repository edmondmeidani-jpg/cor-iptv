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
import androidx.compose.ui.focus.focusRequester
import kotlinx.coroutines.delay
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState

const val ALL = "*"
const val FAV = "__fav__"

private fun cacheKey(section: Section, cat: String) = section.name + "|" + cat

suspend fun loadItems(state: AppState, section: Section, cat: String): List<Item> {
    val key = cacheKey(section, cat)
    state.items[key]?.let { return it }
    // Live: once the full list is here, a country / category is only a filter of it (no new download)
    if (section == Section.LIVE && cat != ALL) {
        state.items[cacheKey(section, ALL)]?.let { all ->
            val l = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { all.filter { it.categoryId == cat } }
            if (l.isNotEmpty()) { state.items[key] = l; return l }
        }
    }
    val p = state.provider() ?: return emptyList()
    val list = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { p.items(section, cat) }
    state.items[key] = list
    return list
}

@Composable
fun BrowseScreen(state: AppState, section: Section) {
    var selected by remember(section) { mutableStateOf(state.lastCat[section] ?: ALL) }
    LaunchedEffect(section, selected) { state.lastCat[section] = selected }
    // Movies/series: wait until the first category is chosen, so the whole library is never loaded by mistake.
    var picked by remember(section) { mutableStateOf(section == Section.LIVE || state.lastCat[section] != null) }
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
            if (e is kotlinx.coroutines.CancellationException) throw e
            error = e.message ?: "error"
        } finally {
            loadingCats = false
        }
    }
    LaunchedEffect(cats) {
        // Movies and series: open the first category instead of loading the whole library at once.
        if (section != Section.LIVE && selected == ALL && !cats.isNullOrEmpty()) {
            cats.firstOrNull { !it.isAdult }?.let { selected = it.id }
        }
        if (cats != null) picked = true
    }
    val listKey = if (selected == FAV) cacheKey(section, ALL) else cacheKey(section, selected)
    LaunchedEffect(section, selected, state.dataVersion, retry, cats, picked) {
        if (cats == null || !picked) return@LaunchedEffect
        val cat = if (selected == FAV) ALL else selected
        if (state.items[cacheKey(section, cat)] != null) return@LaunchedEffect
        loadingItems = true
        error = null
        try {
            loadItems(state, section, cat)
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            error = e.message ?: "error"
        } finally {
            loadingItems = false
        }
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
                picked = true
                Unit
            }
            if (wide) {
                Column(Modifier.fillMaxSize()) {
                    Row(Modifier.weight(1f).fillMaxWidth().padding(start = 36.dp, end = 36.dp, top = 22.dp, bottom = 24.dp)) {
                        CategoryPanel(state, cats, chips, selected, pick, Modifier.width(330.dp).fillMaxHeight())
                        Spacer(Modifier.width(20.dp))
                        if (section == Section.LIVE) {
                            LiveColumns(state, list, loadingItems, error, selCat) { retry++ }
                        } else {
                            Box(Modifier.weight(1f).fillMaxHeight()) {
                                VodArea(state, section, list, loadingItems, error, selCat) { retry++ }
                            }
                        }
                    }
                }
            } else {
                Column(Modifier.fillMaxSize()) {
                    val chipState = androidx.compose.foundation.lazy.rememberLazyListState((chips.indexOfFirst { it.first == selected } - 1).coerceAtLeast(0))
                    LazyRow(Modifier.fillMaxWidth().padding(horizontal = 12.dp), state = chipState, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(chips) { (id, name) ->
                            FocusCard(onClick = { pick(id) }, shape = RoundedCornerShape(50), selected = id == selected) {
                                Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Text(when (id) { ALL -> "🌐"; FAV -> "★"; else -> flagFor(name) }, fontSize = 16.sp, color = C.gold)
                                    Spacer(Modifier.width(6.dp))
                                    Text(name, color = C.text, fontSize = 16.sp, fontWeight = FontWeight.Medium, maxLines = 1)
                                }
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
        section == Section.LIVE -> {
            val lastKey = state.playList.getOrNull(state.playIndex)?.key
            val ls = androidx.compose.foundation.lazy.rememberLazyListState((list.indexOfFirst { it.key == lastKey } - 2).coerceAtLeast(0))
            LazyColumn(state = ls, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                itemsIndexed(list, key = { _, it -> it.key }) { i, ch ->
                    ChannelRow(state, ch, i) { state.play(list, i) }
                }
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
    FocusCard(onClick = onClick, modifier = Modifier.fillMaxWidth().height(68.dp), shape = RoundedCornerShape(16.dp)) {
        Row(Modifier.fillMaxSize().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(if (ch.number > 0) ch.number.toString() else (index + 1).toString(), color = C.gold, fontSize = 22.sp, fontWeight = FontWeight.Medium, modifier = Modifier.width(52.dp))
            Box(Modifier.size(width = 70.dp, height = 46.dp), contentAlignment = Alignment.Center) {
                if (ch.logo.isNotBlank()) AsyncImage(model = ch.logo, contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize().padding(2.dp))
                else Text(ch.name.take(3).uppercase(), color = C.gold, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.width(12.dp))
            Text(ch.name, color = C.text, fontSize = 20.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            if (state.isFav(ch)) Text("★", color = C.gold, fontSize = 18.sp)
        }
    }
}

@Composable
fun QualityBadges(modifier: Modifier = Modifier, small: Boolean = false) {
    Row(modifier.fillMaxWidth().padding(6.dp)) {
        listOf("4K", "HD").forEachIndexed { i, b ->
            if (i == 1) Spacer(Modifier.weight(1f))
            Text(b, color = C.text, fontSize = if (small) 11.sp else 13.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.background(Color(0xCC1A1518), RoundedCornerShape(6.dp)).border(1.dp, C.gold, RoundedCornerShape(6.dp)).padding(horizontal = 5.dp, vertical = 1.dp))
        }
    }
}

@Composable
fun Poster(state: AppState, it: Item, onClick: () -> Unit) {
    FocusCard(onClick = onClick, modifier = Modifier.fillMaxWidth().aspectRatio(0.7f), shape = RoundedCornerShape(16.dp), background = Brush.verticalGradient(listOf(Color(0xFF2A3270), Color(0xFF1A1418)))) {
        Box(Modifier.fillMaxSize().padding(4.dp).clip(RoundedCornerShape(12.dp))) {
            if (it.logo.isNotBlank()) AsyncImage(model = it.logo, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            else Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { GoldTitle(it.name.take(18), 16, align = androidx.compose.ui.text.style.TextAlign.Center) }
            Box(Modifier.fillMaxWidth().align(Alignment.BottomCenter).background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xE6000000)))).padding(8.dp)) {
                Text(it.name, color = C.text, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = androidx.compose.ui.text.style.TextAlign.Center, modifier = Modifier.fillMaxWidth())
            }
            Row(Modifier.fillMaxWidth().padding(6.dp)) {
                if (it.rating.isNotBlank()) Text("★ " + it.rating, color = C.text, fontSize = 12.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.background(Color(0xCC1A1518), RoundedCornerShape(6.dp)).border(1.dp, C.gold, RoundedCornerShape(6.dp)).padding(horizontal = 5.dp, vertical = 1.dp))
                Spacer(Modifier.weight(1f))
                Text((if (state.isFav(it)) "♥ " else "") + it.year.ifBlank { "HD" }, color = C.text, fontSize = 12.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.background(Color(0xCC1A1518), RoundedCornerShape(6.dp)).border(1.dp, C.gold, RoundedCornerShape(6.dp)).padding(horizontal = 5.dp, vertical = 1.dp))
            }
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
            if (ex is kotlinx.coroutines.CancellationException) throw ex
            error = true
        }
    }
    Column(Modifier.fillMaxSize()) {
        Header(state, title = series.name, showBack = true)
        val list = eps
        when {
            error -> ErrorBox(state, state.s("errNet"), state.s("errNetTxt")) { retry++ }
            list == null -> Loading(state)
            else -> BoxWithConstraints(Modifier.fillMaxSize()) {
                val wide = maxWidth > 700.dp
                val seasons = list.map { it.season }.distinct().sorted()
                val shown = list.filter { it.season == season }
                val first = shown.firstOrNull()
                val cover: @Composable (Modifier) -> Unit = { m ->
                    Column(m.glassPanel(26.dp).border(2.dp, Brush.verticalGradient(listOf(Color(0xAAE9C48A), Color(0x33E9C48A))), RoundedCornerShape(26.dp)).padding(12.dp)) {
                        Box(Modifier.fillMaxWidth().weight(1f).clip(RoundedCornerShape(18.dp)).border(2.dp, C.rim, RoundedCornerShape(18.dp)).background(Color(0xFF0E0B0D))) {
                            if (series.logo.isNotBlank()) AsyncImage(model = series.logo, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Transparent, Color(0x990A0E24)))))
                            GoldTitle(series.name.uppercase(), if (wide) 34 else 22, serif = false, modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp), align = TextAlign.End)
                        }
                        Spacer(Modifier.height(10.dp))
                        val meta = listOfNotNull(series.name.uppercase(), series.year.ifBlank { null }, if (series.rating.isNotBlank()) "★ " + series.rating + "/10" else null).joinToString(" • ")
                        Text(meta, color = C.text, fontSize = if (wide) 20.sp else 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
                    }
                }
                val seasonList: @Composable () -> Unit = {
                    seasons.forEach { sn ->
                        GlossPill(state.s("season") + " " + sn, { season = sn }, Modifier.width(if (wide) 250.dp else 150.dp), gold = sn == season)
                    }
                }
                val actions: @Composable () -> Unit = {
                    GlossPill("▶  " + state.s("playNow"), { if (first != null) state.playEpisode(series, list, list.indexOf(first)) }, Modifier.width(if (wide) 290.dp else 170.dp), big = wide)
                    GlossPill((if (state.isFav(series)) "♥  " else "♡  ") + state.s("addFav"), { state.toggleFav(series) }, Modifier.width(if (wide) 360.dp else 200.dp), big = wide)
                }
                val episodes: @Composable (Modifier) -> Unit = { m ->
                    LazyRow(m, horizontalArrangement = Arrangement.spacedBy(if (wide) 26.dp else 12.dp), contentPadding = androidx.compose.foundation.layout.PaddingValues(4.dp)) {
                        items(shown) { ep ->
                            FocusCard(
                                onClick = { state.playEpisode(series, list, list.indexOf(ep)) },
                                modifier = Modifier.width(if (wide) 380.dp else 220.dp).fillMaxHeight(),
                                shape = RoundedCornerShape(22.dp),
                            ) {
                                Column(Modifier.fillMaxSize().padding(10.dp)) {
                                    Box(Modifier.fillMaxWidth().weight(1f).clip(RoundedCornerShape(16.dp)).border(1.5.dp, C.rim, RoundedCornerShape(16.dp)).background(Color(0xFF0E0B0D))) {
                                        if (series.logo.isNotBlank()) AsyncImage(model = series.logo, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                                        Box(Modifier.fillMaxSize().background(Color(0x55000000)))
                                        Text("▶", color = C.gold, fontSize = if (wide) 42.sp else 28.sp, modifier = Modifier.align(Alignment.Center))
                                        Text("E" + ep.number, color = C.white, fontSize = 16.sp, fontWeight = FontWeight.Bold,
                                            modifier = Modifier.align(Alignment.TopStart).padding(8.dp).background(Color(0xCC1A1518), RoundedCornerShape(6.dp)).border(1.dp, C.gold, RoundedCornerShape(6.dp)).padding(horizontal = 6.dp, vertical = 1.dp))
                                    }
                                    Spacer(Modifier.height(8.dp))
                                    Text(state.s("episode").let { if (it == "episode") "Episode" else it } + " " + ep.number + ": " + ep.title,
                                        color = C.text, fontSize = if (wide) 22.sp else 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                }
                if (wide) {
                    Column(Modifier.fillMaxSize().padding(start = 40.dp, end = 40.dp, top = 24.dp, bottom = 26.dp)) {
                        Row(Modifier.fillMaxWidth().weight(1.15f)) {
                            cover(Modifier.width(620.dp).fillMaxHeight())
                            Spacer(Modifier.width(36.dp))
                            Column(Modifier.weight(1f).fillMaxHeight()) {
                                Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.weight(1f).verticalScroll(rememberScrollState())) { seasonList() }
                                Spacer(Modifier.height(14.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(28.dp)) { actions() }
                            }
                        }
                        Spacer(Modifier.height(24.dp))
                        episodes(Modifier.fillMaxWidth().weight(0.85f))
                    }
                } else {
                    Column(Modifier.fillMaxSize().padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        cover(Modifier.fillMaxWidth().height(230.dp))
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) { seasonList() }
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { actions() }
                        episodes(Modifier.fillMaxWidth().weight(1f))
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
    // open where you were: the chosen country stays in view when you come back from a channel
    val catState = androidx.compose.foundation.lazy.rememberLazyListState((chips.indexOfFirst { it.first == selected } - 2).coerceAtLeast(0))
    LazyColumn(
        modifier.glassPanel(28.dp).border(2.dp, Brush.verticalGradient(listOf(Color(0xAAE9C48A), Color(0x33E9C48A), Color(0xAAE9C48A))), RoundedCornerShape(28.dp)).padding(12.dp),
        state = catState,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        items(chips) { (id, name) ->
            val c = cats.firstOrNull { it.id == id }
            val on = id == selected
            val icon = when (id) { ALL -> "🌐"; FAV -> "★"; else -> flagFor(name) }
            FocusCard(
                onClick = { pick(id) },
                modifier = Modifier.fillMaxWidth().height(64.dp),
                shape = RoundedCornerShape(50),
                background = if (on) Brush.verticalGradient(listOf(Color(0x997A1424), Color(0x664A0C1A))) else Brush.verticalGradient(listOf(Color.Transparent, Color.Transparent)),
                focusScale = 1.04f,
            ) {
                Box(Modifier.fillMaxSize().then(if (on) Modifier.border(2.5.dp, Brush.verticalGradient(listOf(Color(0xFFF7DDAA), Color(0xFFB0702C))), RoundedCornerShape(50)) else Modifier)) {
                    Row(Modifier.fillMaxSize().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier.size(50.dp).background(Brush.radialGradient(listOf(Color(0xFF3A3236), Color(0xFF171316))), RoundedCornerShape(50))
                                .border(2.dp, Brush.verticalGradient(listOf(Color(0xFFFFD38A), Color(0xFF8A6A3A))), RoundedCornerShape(50)),
                            contentAlignment = Alignment.Center,
                        ) { Text(icon, fontSize = 26.sp, color = C.gold) }
                        Spacer(Modifier.width(14.dp))
                        Text(name, color = C.text, fontSize = 24.sp, fontWeight = FontWeight.Normal, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        if (c != null && c.isAdult && state.store.parental) Text(if (state.isLocked(c)) "🔒" else "🔓", fontSize = 14.sp)
                    }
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
    val ctrl = remember { state.player(ctx) }
    // start on the channel that is already playing (coming back from full screen), else the first one
    val startIdx = remember(list) { list.indexOfFirst { it.key == ctrl.currentKey }.coerceAtLeast(0) }
    var preview by remember(list) { mutableIntStateOf(startIdx) }
    // The preview follows the remote: stop on a channel for a moment and it plays on the right.
    var focusedIdx by remember(list) { mutableIntStateOf(startIdx) }
    // opening full screen keeps the same player running (instant); leaving to anywhere else stops it
    androidx.compose.runtime.DisposableEffect(Unit) { onDispose { if (state.screen != Screen.PLAYER) ctrl.stopAll() } }
    // While you scroll, the preview pauses (no video decoding behind the list = smooth scrolling); it plays again when you stop.
    var paused by remember(list) { mutableStateOf(false) }
    LaunchedEffect(focusedIdx) {
        if (focusedIdx != preview && !paused) { paused = true; ctrl.exo.stop() }
        delay(900)
        if (preview == focusedIdx) { if (paused) { paused = false; ctrl.retry() } }
        else { paused = false; preview = focusedIdx }
    }
    val cur = list.getOrNull(preview)
    var epg by remember(cur?.key) { mutableStateOf<List<EpgEntry>>(emptyList()) }
    LaunchedEffect(cur?.key) {
        if (cur != null) {
            ctrl.load(state, cur, null, null)
            epg = EpgEngine.cached(state, cur) ?: emptyList()
            epg = EpgEngine.get(state, cur)
            // guides of the channels around the focused one, ready when you move
            EpgEngine.prefetch(state, listOfNotNull(list.getOrNull(preview + 1), list.getOrNull(preview - 1)))
        }
    }
    // coming back from full screen: the list is where you left it, with the remote on that channel
    val chState = androidx.compose.foundation.lazy.rememberLazyListState((startIdx - 2).coerceAtLeast(0))
    val startFocus = remember(list) { androidx.compose.ui.focus.FocusRequester() }
    LaunchedEffect(list) { if (startIdx > 0) { delay(120); runCatching { startFocus.requestFocus() } } }
    LazyColumn(
        Modifier.weight(1.25f).fillMaxHeight().glassPanel(28.dp).padding(10.dp),
        state = chState,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        itemsIndexed(list, key = { _, it -> it.key }) { i, ch ->
            val on = i == preview
            Row(Modifier.fillMaxWidth().height(80.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(if (ch.number > 0) ch.number.toString() else (i + 1).toString(), color = C.gold, fontSize = 32.sp, fontWeight = FontWeight.Normal,
                    maxLines = 1, modifier = Modifier.width(70.dp).padding(start = 10.dp))
                FocusCard(
                    // OK = full screen at once; hold OK = add / remove from favourites.
                    // close the preview's connection first: many portals allow one stream at a time
                    onClick = { state.play(list, i) },
                    onLongClick = { state.toggleFav(ch); state.toast = if (state.isFav(ch)) "★ " + state.s("addFav") else state.s("removeFav") },
                    modifier = Modifier.weight(1f).fillMaxHeight().then(if (i == startIdx) Modifier.focusRequester(startFocus) else Modifier).onFocusChanged { if (it.isFocused) focusedIdx = i },
                    shape = RoundedCornerShape(14.dp),
                    background = if (on) Brush.horizontalGradient(listOf(Color(0x99C99A5B), Color(0x667A1424), Color(0x404A0C1A))) else Brush.horizontalGradient(listOf(Color(0x40302A2E), Color(0x26201B1E))),
                    focusScale = 1.02f,
                ) {
                    Row(Modifier.fillMaxSize().padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (on) Box(Modifier.width(4.dp).height(56.dp).background(C.goldBrush, RoundedCornerShape(4.dp)))
                        Spacer(Modifier.width(10.dp))
                        Box(Modifier.size(width = 100.dp, height = 56.dp), contentAlignment = Alignment.Center) {
                            if (ch.logo.isNotBlank()) AsyncImage(model = ch.logo, contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
                            else Text(ch.name.take(3).uppercase(), color = C.gold, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                        }
                        Spacer(Modifier.width(16.dp))
                        Text(ch.name, color = C.text, fontSize = 30.sp, fontWeight = if (on) FontWeight.Bold else FontWeight.Normal, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        if (state.isFav(ch)) Text("★", color = C.gold, fontSize = 22.sp)
                    }
                }
            }
        }
    }
    Spacer(Modifier.width(24.dp))
    Column(
        Modifier.weight(0.95f).fillMaxHeight(),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Box(
            Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(24.dp))
                .border(3.dp, Brush.verticalGradient(listOf(Color(0xFFF2D7A6), Color(0xFFD9A863), Color(0xFFC98F4A))), RoundedCornerShape(24.dp))
                .padding(8.dp).clip(RoundedCornerShape(18.dp)).background(Color.Black),
        ) {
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
            Column(
                Modifier.fillMaxWidth().weight(1f).glassPanel(24.dp)
                    .border(2.dp, Brush.verticalGradient(listOf(Color(0xAA9FF5EA), Color(0x332FD6C8))), RoundedCornerShape(24.dp)).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                GoldTitle(cur.name, 30, serif = false)
                val now = epg.firstOrNull()
                EpgLine(if (now != null) EpgEngine.label(now) + " • Live" else state.s("epgGuide") + ": —", true)
                epg.drop(1).take(2).forEach { e -> EpgLine(EpgEngine.label(e), false) }
            }
            Text(state.s("liveHint"), color = C.dim, fontSize = 16.sp, modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp))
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
            Modifier.fillMaxWidth().height(300.dp).glassPanel(26.dp).padding(8.dp).clip(RoundedCornerShape(20.dp)).background(Color(0xFF0E0B0D)),
        ) {
            if (hero.logo.isNotBlank()) {
                AsyncImage(model = hero.logo, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            }
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0x660A0E24), Color(0xB30A0E24), Color(0xE60A0E24)))))
            Column(Modifier.align(Alignment.Center).padding(horizontal = 30.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
                GoldTitle(hero.name.uppercase(), 46, align = androidx.compose.ui.text.style.TextAlign.Center)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(22.dp)) {
                    Row(Modifier.background(C.goldBrush, RoundedCornerShape(8.dp)).padding(horizontal = 10.dp, vertical = 3.dp)) {
                        Text(hero.year.ifBlank { "HD" }, color = Color(0xFF1A1206), fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    }
                    if (hero.rating.isNotBlank()) Text("★ " + hero.rating + "/10", color = C.text, fontSize = 26.sp, fontWeight = FontWeight.Bold)
                }
                RowGap(24.dp) {
                    GlossPill(state.s("watchNow"), { open(heroIdx) }, Modifier.width(260.dp), gold = true)
                    GlossPill(if (state.isFav(hero)) "★ " + state.s("fav") else "☆ " + state.s("fav"), { state.toggleFav(hero) }, Modifier.width(260.dp))
                }
            }
        }
        LazyVerticalGrid(columns = GridCells.Adaptive(170.dp), horizontalArrangement = Arrangement.spacedBy(22.dp), verticalArrangement = Arrangement.spacedBy(22.dp), contentPadding = androidx.compose.foundation.layout.PaddingValues(6.dp)) {
            itemsIndexed(list, key = { _, it -> it.key }) { i, it ->
                Box(Modifier.onFocusChanged { f -> if (f.hasFocus) heroIdx = i }) {
                    Poster(state, it) { open(i) }
                }
            }
        }
    }
}

@Composable
fun EpgLine(text: String, now: Boolean) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(if (now) Color(0x40FFFFFF) else Color(0x1AFFFFFF)),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(5.dp).height(48.dp).background(if (now) C.goldBrush else Brush.verticalGradient(listOf(Color(0x66E9C48A), Color(0x66E9C48A)))))
        Spacer(Modifier.width(14.dp))
        Text(text, color = C.text, fontSize = 22.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
