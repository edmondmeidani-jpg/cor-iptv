package com.cor.iptv

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.sign

/** One card of the colourful main menu. */
class MenuCard(val title: String, val sub: String, val icon: PIcon?, val image: Int, val a: Color, val b: Color, val pics: List<String> = emptyList(), val posters: Boolean = true, val go: () -> Unit)

/** Pictures for a card: channel logos for Live TV, real posters for films and series. */
fun cardPics(state: AppState, sec: Section): List<String> {
    val list = state.items[sec.name + "|" + ALL]?.takeIf { it.isNotEmpty() }
        ?: state.items.entries.firstOrNull { it.key.startsWith(sec.name + "|") && it.value.isNotEmpty() }?.value
        ?: return emptyList()
    return list.asSequence().map { it.logo }.filter { it.isNotBlank() }.distinct().take(12).toList()
}

fun menuCards(state: AppState, count: (Section, String) -> String): List<MenuCard> = listOf(
    MenuCard(state.s("search").uppercase(), "", null, R.drawable.card_search, Color(0xFF2EC4FF), Color(0xFF1B5BD6)) { state.go(Screen.SEARCH) },
    MenuCard(state.s("replay").uppercase(), "", PIcon.REPLAY, R.drawable.card_replay, Color(0xFF2FE0B8), Color(0xFF0E8A8A)) { state.go(Screen.LIVE) },
    MenuCard(state.s("live").uppercase(), count(Section.LIVE, state.s("channels")), PIcon.TV, R.drawable.card_tv, Color(0xFF4F8BFF), Color(0xFF3A2FD6), cardPics(state, Section.LIVE), posters = false) { state.go(Screen.LIVE) },
    MenuCard(state.s("movies").uppercase(), count(Section.MOVIES, state.s("movies").lowercase()), PIcon.REEL, R.drawable.card_films, Color(0xFFFFB347), Color(0xFFE2531E), cardPics(state, Section.MOVIES)) { state.go(Screen.MOVIES) },
    MenuCard(state.s("series").uppercase(), count(Section.SERIES, state.s("series").lowercase()), PIcon.CLAP, R.drawable.card_series, Color(0xFFC77DFF), Color(0xFF7B2FD6), cardPics(state, Section.SERIES)) { state.go(Screen.SERIES) },
    MenuCard(state.s("fav").uppercase(), state.favs.size.toString(), PIcon.STAR, R.drawable.card_fav, Color(0xFFFF6FA8), Color(0xFFC8236A)) { state.go(Screen.FAVORITES) },
)

/** The coloured picture card itself (used by the TV carousel and the phone grid). */
@Composable
fun MenuCardBody(c: MenuCard, modifier: Modifier, focused: Boolean, labelAlpha: Float = 1f, small: Boolean = false) {
    val shape = RoundedCornerShape(if (small) 20.dp else 24.dp)
    Box(
        modifier.clip(shape)
            .border(if (focused) 3.dp else 1.5.dp,
                if (focused) Brush.linearGradient(listOf(Color.White, c.a, c.b, Color.White))
                else Brush.linearGradient(listOf(c.a.copy(alpha = 0.6f), c.b.copy(alpha = 0.6f))), shape),
    ) {
        if (c.pics.size >= 4) {
            // a wall of real posters (films, series) or channel logos (live TV)
            val cols = 3
            val rows = if (c.posters) 3 else 4
            val gap = if (small) 3.dp else 4.dp
            Column(Modifier.fillMaxSize().background(Color(0xFF0E0B24)).padding(gap), verticalArrangement = Arrangement.spacedBy(gap)) {
                for (r in 0 until rows) {
                    Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(gap)) {
                        for (k in 0 until cols) {
                            val url = c.pics[(r * cols + k) % c.pics.size]
                            Box(Modifier.weight(1f).fillMaxSize().clip(RoundedCornerShape(if (small) 6.dp else 8.dp))
                                .background(if (c.posters) Color(0xFF1A1636) else Color(0xFF221C4A))) {
                                coil.compose.AsyncImage(model = url, contentDescription = null,
                                    contentScale = if (c.posters) ContentScale.Crop else ContentScale.Fit,
                                    modifier = Modifier.fillMaxSize().padding(if (c.posters) 0.dp else 8.dp))
                            }
                        }
                    }
                }
            }
            Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(c.a.copy(alpha = 0.18f), c.b.copy(alpha = 0.45f)))))
        } else {
            Image(painterResource(c.image), null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(c.a.copy(alpha = 0.33f), c.b.copy(alpha = 0.8f)))))
        }
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to Color(0x47FFFFFF), 0.4f to Color.Transparent, 0.55f to Color.Transparent, 1f to Color(0xD9060414))))
        Column(
            Modifier.align(Alignment.BottomCenter).padding(bottom = if (small) 14.dp else 26.dp).graphicsLayer { alpha = labelAlpha },
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            val ib = if (small) 46.dp else 64.dp
            Box(
                Modifier.size(ib).clip(RoundedCornerShape(if (small) 14.dp else 18.dp))
                    .background(Brush.linearGradient(listOf(c.a, c.b)))
                    .border(1.5.dp, Color(0x99FFFFFF), RoundedCornerShape(if (small) 14.dp else 18.dp)),
                contentAlignment = Alignment.Center,
            ) {
                if (c.icon != null) PremiumIcon(c.icon, Modifier.size(ib * 0.62f), Color.White, Color(0xFFE8E8FF))
                else androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.Filled.Search, null, tint = Color.White, modifier = Modifier.size(ib * 0.58f))
            }
            Spacer(Modifier.height(if (small) 8.dp else 12.dp))
            Text(c.title, color = Color.White, fontFamily = BrandFont, fontWeight = FontWeight.Bold, fontSize = if (small) 19.sp else 27.sp,
                letterSpacing = 2.sp, maxLines = 1, softWrap = false,
                style = androidx.compose.ui.text.TextStyle(shadow = androidx.compose.ui.graphics.Shadow(Color(0x99000000), androidx.compose.ui.geometry.Offset(0f, 2f), 8f)))
            if (c.sub.isNotBlank()) Text(c.sub, color = Color(0xD9FFFFFF), fontSize = if (small) 13.sp else 17.sp, letterSpacing = 1.sp, maxLines = 1, fontFamily = C.condensed)
        }
    }
}

/**
 * TV main menu: a 3D carousel of coloured cards. ◀ ▶ turn it, OK opens the card in the middle.
 * The side cards turn away in perspective and fade; a mirror image shows under the cards.
 */
@Composable
fun Carousel3D(cards: List<MenuCard>, start: Int, focus: FocusRequester, modifier: Modifier) {
    var sel by remember { mutableIntStateOf(start) }
    // read only inside graphicsLayer: turning the carousel moves layers, it does not rebuild the cards
    val posState = animateFloatAsState(sel.toFloat(), spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMediumLow), label = "carousel")
    val src = remember { MutableInteractionSource() }
    val hasFocus by src.collectIsFocusedAsState()
    val cur = cards[sel]
    val glowA by animateColorAsState(cur.a, label = "glowA")
    val density = LocalDensity.current
    BoxWithConstraints(
        modifier
            .focusRequester(focus)
            .onPreviewKeyEvent { e ->
                if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (e.key) {
                    Key.DirectionLeft -> { if (sel > 0) sel--; true }
                    Key.DirectionRight -> { if (sel < cards.size - 1) sel++; true }
                    Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> { cards[sel].go(); true }
                    else -> false
                }
            }
            .focusable(interactionSource = src)
            // phones: swipe left / right to turn
            .pointerInput(cards.size) {
                var drag = 0f
                detectHorizontalDragGestures(
                    onDragStart = { drag = 0f },
                    onDragEnd = {
                        val step = 60.dp.toPx()
                        if (drag <= -step && sel < cards.size - 1) sel++
                        else if (drag >= step && sel > 0) sel--
                        drag = 0f
                    },
                ) { _, amount -> drag += amount }
            },
    ) {
        val cardW: Dp = minOf(270.dp, maxHeight * 0.66f, maxWidth * 0.56f)
        val cardH: Dp = cardW * 1.33f
        val stepPx = with(density) { (cardW * 1.02f).toPx() }
        // coloured light behind and under the middle card
        Box(Modifier.align(Alignment.Center).size(cardW * 2.6f, cardH * 1.5f)
            .background(Brush.radialGradient(listOf(glowA.copy(alpha = 0.33f), Color.Transparent))))
        Box(Modifier.align(Alignment.TopCenter).padding(top = 16.dp + cardH).size(cardW * 1.6f, 40.dp)
            .background(Brush.radialGradient(listOf(glowA.copy(alpha = 0.35f), Color.Transparent))))
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            for (i in cards.indices) {
                val d = abs(i - sel)
                if (d > 3) continue
                val c = cards[i]
                androidx.compose.runtime.key(i) {
                    Box(
                        Modifier.padding(top = 16.dp).zIndex(10f - d)
                            .graphicsLayer {
                                val o = i - posState.value
                                val ao = abs(o)
                                translationX = if (ao <= 1f) stepPx * o else (stepPx + stepPx * 0.82f * (ao - 1f)) * sign(o)
                                rotationY = (-o * 36f).coerceIn(-60f, 60f)
                                cameraDistance = 14f * density.density
                                val sc = 1f - 0.1f * min(ao, 2f)
                                scaleX = sc; scaleY = sc
                                alpha = if (ao <= 1f) 1f else (1f - (ao - 1f) * 0.45f).coerceAtLeast(0f)
                            },
                    ) {
                        MenuCardBody(c, Modifier.width(cardW).height(cardH)
                            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { if (i == sel) c.go() else sel = i },
                            focused = d == 0 && hasFocus, labelAlpha = if (d == 0) 1f else 0.55f)
                    }
                }
            }
        }
        // dots
        Row(Modifier.align(Alignment.BottomCenter).padding(bottom = 4.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            cards.forEachIndexed { i, c ->
                Box(Modifier.height(10.dp).width(if (i == sel) 34.dp else 10.dp).clip(RoundedCornerShape(5.dp))
                    .background(if (i == sel) Brush.horizontalGradient(listOf(c.a, c.b)) else Brush.horizontalGradient(listOf(Color(0x47FFFFFF), Color(0x47FFFFFF)))))
            }
        }
    }
}

/** Phone main menu: the same coloured cards in a grid. */
@Composable
fun MenuGrid(cards: List<MenuCard>, focus: FocusRequester, modifier: Modifier) {
    val order = listOf(2, 3, 4, 1, 5, 0).map { cards[it] }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        order.chunked(2).forEachIndexed { r, row ->
            Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                row.forEachIndexed { k, c ->
                    val s = remember { MutableInteractionSource() }
                    val f by s.collectIsFocusedAsState()
                    MenuCardBody(c, (if (r == 0 && k == 0) Modifier.focusRequester(focus) else Modifier).weight(1f).fillMaxSize()
                        .clickable(interactionSource = s, indication = null, onClick = c.go), focused = f, small = true)
                }
            }
        }
    }
}
