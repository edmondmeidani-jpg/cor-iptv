package com.cor.iptv

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/** Start of a local day, `back` days ago (0 = today). */
private fun dayStart(back: Int): Long = Calendar.getInstance().apply {
    add(Calendar.DAY_OF_YEAR, -back)
    set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
}.timeInMillis

private fun dayLabel(state: AppState, back: Int): String = when (back) {
    0 -> state.s("today")
    1 -> state.s("yesterday")
    else -> SimpleDateFormat("EEEE d MMM", Locale(state.lang.ifBlank { "en" })).format(Date(dayStart(back))).replaceFirstChar { it.uppercase() }
}

/** REPLAY: channel → day → programme, then the recorded programme plays like a film (with seeking). */
@Composable
fun ReplayScreen(state: AppState) {
    val scope = rememberCoroutineScope()
    var all by remember { mutableStateOf(state.items[Section.LIVE.name + "|" + ALL]) }
    var loadErr by remember { mutableStateOf(false) }
    LaunchedEffect(state.activeId) {
        if (all == null) {
            all = runCatching { loadItems(state, Section.LIVE, ALL) }.getOrNull()
            if (all == null) loadErr = true
        }
    }
    val cats = state.categories[Section.LIVE].orEmpty().associateBy { it.id }
    val channels = remember(all) { all.orEmpty().filter { it.archive > 0 && cats[it.categoryId]?.let { c -> state.isLocked(c) } != true } }
    var ch by remember { mutableStateOf<Item?>(null) }
    var day by remember { mutableIntStateOf(0) }
    var progs by remember { mutableStateOf<List<EpgEntry>?>(null) }
    var busy by remember { mutableStateOf(false) }
    LaunchedEffect(channels) { if (ch == null) ch = channels.firstOrNull() }
    LaunchedEffect(ch, day) {
        val c = ch ?: return@LaunchedEffect
        progs = null
        progs = runCatching { state.provider()?.archiveEpg(c, dayStart(day), dayStart(day - 1)) }.getOrNull().orEmpty()
    }
    fun play(e: EpgEntry) {
        val c = ch ?: return
        if (busy) return
        busy = true
        scope.launch {
            val urls = runCatching { state.provider()?.archiveUrls(c, e) }.getOrNull().orEmpty()
            busy = false
            if (urls.isEmpty()) { state.toast = state.s("noProg"); return@launch }
            state.play(listOf(Item(id = "replay:" + c.id + ":" + e.startMs, name = c.name + " · " + e.title, section = Section.MOVIES,
                logo = c.logo, url = urls.joinToString("\n"))), 0)
        }
    }
    val maxDays = (ch?.archive ?: 7).coerceIn(1, 14)

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = maxWidth > 700.dp
        Column(Modifier.fillMaxSize()) {
            Header(state, title = state.s("replay"), showBack = true)
            GoldTitle(state.s("replayTitle"), if (wide) 40 else 22, Modifier.align(Alignment.CenterHorizontally).padding(vertical = if (wide) 18.dp else 10.dp))
            when {
                all == null && !loadErr -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = C.gold) }
                channels.isEmpty() -> Box(Modifier.fillMaxSize().padding(30.dp), contentAlignment = Alignment.Center) {
                    Text(state.s("noArchive"), color = C.text, fontSize = 20.sp)
                }
                wide -> Row(Modifier.fillMaxSize().padding(start = 60.dp, end = 60.dp, bottom = 40.dp), horizontalArrangement = Arrangement.spacedBy(28.dp)) {
                    ReplayPanel(state.s("channels").uppercase(), Modifier.weight(1f)) {
                        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            itemsIndexed(channels, key = { _, it -> it.id }) { _, it ->
                                ReplayRow(selected = ch?.id == it.id, onClick = { ch = it; day = 0 }) {
                                    ChannelLogo(it.logo)
                                    Spacer(Modifier.width(12.dp))
                                    Text(it.name, color = C.text, fontSize = 19.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                                    Text("▶", color = C.gold, fontSize = 16.sp)
                                }
                            }
                        }
                    }
                    ReplayPanel(state.s("dayCol").uppercase(), Modifier.weight(0.9f)) {
                        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            itemsIndexed((0 until maxDays).toList()) { _, d ->
                                ReplayRow(selected = d == day, onClick = { day = d }) {
                                    Text(dayLabel(state, d), color = C.text, fontSize = 20.sp, maxLines = 1)
                                }
                            }
                        }
                    }
                    ReplayPanel(state.s("programs").uppercase(), Modifier.weight(1.2f)) { ProgramList(state, progs, ::play) }
                }
                else -> Column(Modifier.fillMaxSize().padding(horizontal = 12.dp)) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        itemsIndexed(channels, key = { _, it -> it.id }) { _, it ->
                            ReplayRow(selected = ch?.id == it.id, onClick = { ch = it; day = 0 }, modifier = Modifier.width(170.dp)) {
                                ChannelLogo(it.logo)
                                Spacer(Modifier.width(8.dp))
                                Text(it.name, color = C.text, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        itemsIndexed((0 until maxDays).toList()) { _, d ->
                            ReplayRow(selected = d == day, onClick = { day = d }) { Text(dayLabel(state, d), color = C.text, fontSize = 14.sp, maxLines = 1) }
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Box(Modifier.weight(1f).fillMaxWidth().glassPanel(18.dp).padding(10.dp)) { ProgramList(state, progs, ::play) }
                }
            }
        }
        if (busy) Box(Modifier.fillMaxSize().background(Color(0x66000000)), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = C.gold) }
    }
}

@Composable
private fun ChannelLogo(url: String) {
    Box(Modifier.size(40.dp).clip(RoundedCornerShape(8.dp)).background(Color(0x22FFFFFF)), contentAlignment = Alignment.Center) {
        if (url.isNotBlank()) AsyncImage(url, null, Modifier.fillMaxSize().padding(3.dp), contentScale = ContentScale.Fit)
    }
}

@Composable
private fun ReplayPanel(title: String, modifier: Modifier, content: @Composable () -> Unit) {
    Column(modifier.fillMaxHeight().glassPanel(26.dp).padding(18.dp)) {
        Text(title, color = C.gold, fontSize = 26.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
        Box(Modifier.fillMaxWidth().padding(vertical = 10.dp).height(1.dp).background(C.rim))
        content()
    }
}

@Composable
private fun ReplayRow(selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) {
    FocusCard(onClick = onClick, modifier = modifier.fillMaxWidth(), selected = selected, shape = RoundedCornerShape(14.dp), focusScale = 1.02f) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically, content = content)
    }
}

@Composable
private fun ProgramList(state: AppState, progs: List<EpgEntry>?, play: (EpgEntry) -> Unit) {
    when {
        progs == null -> Box(Modifier.fillMaxWidth().padding(30.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = C.gold) }
        progs.isEmpty() -> Text(state.s("noProg"), color = C.dim, fontSize = 17.sp, modifier = Modifier.padding(10.dp))
        else -> {
            val now = System.currentTimeMillis()
            val startAt = progs.indexOfLast { it.startMs <= now && it.archive }.coerceAtLeast(0)
            val ls = androidx.compose.foundation.lazy.rememberLazyListState(startAt)
            LazyColumn(state = ls, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                itemsIndexed(progs, key = { _, e -> e.startMs }) { _, e ->
                    val live = e.startMs <= now && e.endMs > now
                    ReplayRow(selected = false, onClick = { if (e.archive) play(e) else state.toast = state.s("noProg") }) {
                        Column(Modifier.weight(1f)) {
                            Text(e.title.ifBlank { "—" }, color = if (e.archive) C.text else C.dim, fontSize = 18.sp, fontWeight = if (live) FontWeight.Bold else FontWeight.Normal,
                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(e.start + " - " + e.end + if (live) "  ● LIVE" else "", color = if (live) C.red else C.dim, fontSize = 15.sp)
                        }
                        if (e.archive) Text("▶", color = C.gold, fontSize = 22.sp)
                    }
                }
            }
        }
    }
}
