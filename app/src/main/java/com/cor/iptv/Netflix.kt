package com.cor.iptv

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import androidx.compose.material.icons.filled.Search
import kotlinx.coroutines.delay

private val NfBg = Color(0xFF0B0B0F)
private val NfRed = Color(0xFFE50914)

/**
 * Movies and series in the style of Netflix: a big picture of the selected title at the top
 * (title, year, rating, plot, Play / My list), and below it one row of posters per category.
 * Moving over a poster changes the big picture; OK plays the film or opens the series.
 */
@Composable
fun NetflixBrowse(state: AppState, section: Section) {
    var error by remember { mutableStateOf<String?>(null) }
    var retry by remember { mutableIntStateOf(0) }
    val cats = state.categories[section]
    LaunchedEffect(section, state.dataVersion, retry) {
        if (state.categories[section] != null) return@LaunchedEffect
        val p = state.provider() ?: return@LaunchedEffect
        error = null
        try { state.categories[section] = p.categories(section) } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            error = e.message ?: "error"
        }
    }
    var hero by remember(section) { mutableStateOf<Item?>(null) }
    val title = if (section == Section.MOVIES) state.s("movies") else state.s("series")

    Box(Modifier.fillMaxSize().background(NfBg)) {
        if (state.activePortal == null) { ErrorBox(state, state.s("noP"), "", onRetry = { state.go(Screen.PORTALS) }); return@Box }
        if (error != null && cats == null) { ErrorBox(state, state.s("errNet"), state.s("errNetTxt"), onRetry = { retry++ }); return@Box }
        if (cats == null) { Loading(state); return@Box }
        val rows = remember(cats, state.unlocked.size) { cats.filter { !it.isAdult && !state.isLocked(it) } }
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val wide = maxWidth > 700.dp
            val heroH = if (wide) maxHeight * 0.56f else maxHeight * 0.42f
            // ----- big picture of the selected title
            val h = hero
            Box(Modifier.fillMaxWidth().height(heroH + 60.dp)) {
                if (h != null && h.logo.isNotBlank()) {
                    AsyncImage(model = h.logo, contentDescription = null, contentScale = ContentScale.Crop,
                        modifier = Modifier.align(Alignment.TopEnd).fillMaxWidth(if (wide) 0.66f else 1f).fillMaxHeight())
                }
                Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(0f to NfBg, (if (wide) 0.36f else 0.05f) to NfBg.copy(alpha = 0.85f), 0.7f to Color.Transparent)))
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.45f to Color.Transparent, 1f to NfBg)))
                Box(Modifier.fillMaxWidth().height(120.dp).background(Brush.verticalGradient(listOf(Color(0xCC000000), Color.Transparent))))
            }
            Column(Modifier.fillMaxSize()) {
                // top bar
                Row(Modifier.fillMaxWidth().padding(horizontal = if (wide) 60.dp else 16.dp, vertical = if (wide) 26.dp else 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    FocusCard(onClick = { state.back() }, shape = RoundedCornerShape(50)) {
                        Text("‹", color = Color.White, fontSize = if (wide) 30.sp else 22.sp, modifier = Modifier.padding(horizontal = 16.dp))
                    }
                    Spacer(Modifier.width(18.dp))
                    BrandLogo(if (wide) 46.dp else 34.dp)
                    Spacer(Modifier.width(14.dp))
                    Text(title.uppercase(), color = Color.White, fontSize = if (wide) 30.sp else 20.sp, fontWeight = FontWeight.Bold, letterSpacing = 3.sp)
                    Spacer(Modifier.weight(1f))
                    FocusCard(onClick = { state.go(Screen.SEARCH) }, shape = RoundedCornerShape(50)) {
                        androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.Filled.Search, null, tint = Color.White,
                            modifier = Modifier.padding(10.dp).size(if (wide) 28.dp else 20.dp))
                    }
                }
                // hero text
                Box(Modifier.fillMaxWidth().height(heroH - (if (wide) 110.dp else 70.dp))) {
                    if (h != null) {
                        Column(Modifier.align(Alignment.BottomStart).padding(start = if (wide) 60.dp else 16.dp, bottom = 10.dp).fillMaxWidth(if (wide) 0.45f else 0.95f),
                            verticalArrangement = Arrangement.spacedBy(if (wide) 12.dp else 6.dp)) {
                            Text((if (section == Section.SERIES) "S É R I E" else "F I L M"), color = NfRed, fontSize = if (wide) 20.sp else 13.sp, fontWeight = FontWeight.Bold)
                            Text(h.name, color = Color.White, fontSize = if (wide) 54.sp else 28.sp, fontWeight = FontWeight.ExtraBold, maxLines = 2,
                                overflow = TextOverflow.Ellipsis, lineHeight = if (wide) 58.sp else 32.sp, fontFamily = C.condensed)
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                                if (h.rating.isNotBlank()) Text("★ " + h.rating, color = Color(0xFF46D369), fontSize = if (wide) 22.sp else 15.sp, fontWeight = FontWeight.Bold)
                                if (h.year.isNotBlank()) Text(h.year, color = Color(0xFFDDDDDD), fontSize = if (wide) 22.sp else 15.sp)
                                Text("HD", color = Color(0xFFDDDDDD), fontSize = if (wide) 16.sp else 12.sp,
                                    modifier = Modifier.border(1.dp, Color(0xFF999999), RoundedCornerShape(4.dp)).padding(horizontal = 6.dp, vertical = 1.dp))
                            }
                            if (h.plot.isNotBlank() && wide) Text(h.plot, color = Color(0xFFCCCCCC), fontSize = 19.sp, maxLines = 3, overflow = TextOverflow.Ellipsis, lineHeight = 26.sp)
                        }
                    }
                }
                // rows of posters
                val first = remember { FocusRequester() }
                LaunchedEffect(rows) { delay(300); runCatching { first.requestFocus() } }
                LazyColumn(Modifier.weight(1f).fillMaxWidth(), contentPadding = PaddingValues(bottom = 40.dp), verticalArrangement = Arrangement.spacedBy(if (wide) 22.dp else 14.dp)) {
                    itemsIndexed(rows, key = { _, c -> c.id }) { ri, cat ->
                        NetflixRow(state, section, cat, wide, if (ri == 0) first else null) { hero = it }
                    }
                }
            }
        }
    }
}

@Composable
private fun NetflixRow(state: AppState, section: Section, cat: Category, wide: Boolean, focus: FocusRequester?, onFocusItem: (Item) -> Unit) {
    var list by remember(cat.id) { mutableStateOf(state.items[section.name + "|" + cat.id]) }
    var failed by remember(cat.id) { mutableStateOf(false) }
    LaunchedEffect(cat.id, state.dataVersion) {
        if (list != null) return@LaunchedEffect
        try { list = loadItems(state, section, cat.id) } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            failed = true
        }
    }
    val l = list
    if (failed || (l != null && l.isEmpty())) return
    LaunchedEffect(l) { if (focus != null && !l.isNullOrEmpty()) onFocusItem(l.first()) }
    Column(Modifier.fillMaxWidth()) {
        Text(cat.name, color = Color(0xFFE5E5E5), fontSize = if (wide) 26.sp else 17.sp, fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(start = if (wide) 60.dp else 16.dp, bottom = if (wide) 10.dp else 6.dp), maxLines = 1)
        if (l == null) {
            Box(Modifier.fillMaxWidth().height(if (wide) 230.dp else 160.dp), contentAlignment = Alignment.CenterStart) {
                CircularProgressIndicator(color = NfRed, modifier = Modifier.padding(start = if (wide) 60.dp else 16.dp).size(30.dp), strokeWidth = 3.dp)
            }
            return@Column
        }
        val shown = l.take(60)
        LazyRow(contentPadding = PaddingValues(horizontal = if (wide) 60.dp else 16.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(if (wide) 16.dp else 10.dp)) {
            itemsIndexed(shown, key = { _, it -> it.key }) { i, it ->
                NetflixPoster(it, wide, if (i == 0) focus else null, onFocus = { onFocusItem(it) }) {
                    if (section == Section.SERIES) { state.currentSeries = it; state.go(Screen.SERIES_DETAIL) } else state.play(shown, i)
                }
            }
        }
    }
}

@Composable
private fun NetflixPoster(it: Item, wide: Boolean, focus: FocusRequester?, onFocus: () -> Unit, onClick: () -> Unit) {
    val src = remember { MutableInteractionSource() }
    val focused by src.collectIsFocusedAsState()
    LaunchedEffect(focused) { if (focused) onFocus() }
    val sc by animateFloatAsState(if (focused) 1.12f else 1f, label = "poster")
    val w = if (wide) 150.dp else 104.dp
    val shape = RoundedCornerShape(8.dp)
    Box(
        Modifier.width(w).height(w * 1.5f)
            .graphicsLayer { scaleX = sc; scaleY = sc }
            .then(if (focus != null) Modifier.focusRequester(focus) else Modifier)
            .clip(shape)
            .background(Color(0xFF1F1F24), shape)
            .border(if (focused) 3.dp else 0.dp, if (focused) Color.White else Color.Transparent, shape)
            .clickable(interactionSource = src, indication = null, onClick = onClick),
    ) {
        if (it.logo.isNotBlank()) AsyncImage(model = it.logo, contentDescription = it.name, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        else Box(Modifier.fillMaxSize().padding(8.dp), contentAlignment = Alignment.Center) {
            Text(it.name, color = Color.White, fontSize = if (wide) 18.sp else 13.sp, fontWeight = FontWeight.Bold, maxLines = 4, overflow = TextOverflow.Ellipsis)
        }
        if (focused || it.logo.isBlank()) {
            Box(Modifier.fillMaxWidth().align(Alignment.BottomCenter).background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xE6000000)))).padding(6.dp)) {
                Text(it.name, color = Color.White, fontSize = if (wide) 14.sp else 11.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}
