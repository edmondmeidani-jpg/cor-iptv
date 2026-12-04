package com.cor.iptv

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.graphics.drawscope.Stroke

object C {
    val bg = Brush.radialGradient(listOf(Color(0xFF2A1170), Color(0xFF170A45), Color(0xFF0B0626)), radius = 1800f)
    val gold = Color(0xFFFFC94D)
    val gold2 = Color(0xFFF0A92E)
    val text = Color(0xFFF4F1FF)
    val dim = Color(0xFFC9C0F0)
    val glass = Color(0x14FFFFFF)
    val glassBorder = Color(0x2EDCC8FF)
    val red = Color(0xFFFF4D5E)
    val green = Color(0xFF4FE0A5)
    val orange = Color(0xFFFFB057)
    val goldBrush = Brush.verticalGradient(listOf(Color(0xFFFFD76A), Color(0xFFF0A92E)))
}

/** A focusable, clickable card that lights up when selected with the remote. */
@Composable
fun FocusCard(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    shape: RoundedCornerShape = RoundedCornerShape(16.dp),
    background: Brush? = null,
    selected: Boolean = false,
    focusScale: Float = 1.04f,
    content: @Composable () -> Unit,
) {
    val src = remember { MutableInteractionSource() }
    val focused by src.collectIsFocusedAsState()
    val sc by animateFloatAsState(if (focused) focusScale else 1f, label = "focus")
    val border = when {
        focused -> BorderStroke(3.dp, C.gold)
        selected -> BorderStroke(2.dp, Color(0xFFFFE0A8))
        else -> BorderStroke(1.5.dp, C.glassBorder)
    }
    val bgMod = if (background != null) Modifier.background(background, shape)
    else Modifier.background(if (selected) Color(0x33FFB060) else C.glass, shape)
    Box(
        modifier
            .scale(sc)
            .clip(shape)
            .then(bgMod)
            .border(border, shape)
            .clickable(interactionSource = src, indication = null, onClick = onClick),
    ) { content() }
}

@Composable
fun Pill(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, primary: Boolean = false, color: Color = C.text) {
    FocusCard(
        onClick = onClick,
        modifier = modifier,
        shape = RoundedCornerShape(50),
        background = if (primary) C.goldBrush else null,
        focusScale = 1.06f,
    ) {
        Text(
            text,
            color = if (primary) Color(0xFF1A1033) else color,
            fontWeight = FontWeight.Bold,
            fontSize = 15.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
        )
    }
}

@Composable
fun Title(text: String, size: Int = 24) {
    Text(text, color = C.text, fontSize = size.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
}

@Composable
fun Dim(text: String, size: Int = 13, color: Color = C.dim, lines: Int = 1) {
    Text(text, color = color, fontSize = size.sp, maxLines = lines, overflow = TextOverflow.Ellipsis)
}

@Composable
fun RowGap(gap: Dp = 10.dp, content: @Composable () -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(gap), verticalAlignment = Alignment.CenterVertically) { content() }
}

/** The glowing light streaks behind the home tiles. */
@Composable
fun Streaks(modifier: Modifier = Modifier) {
    androidx.compose.foundation.Canvas(modifier) {
        val w = size.width
        val h = size.height
        fun streak(y0: Float, ctrl: Float, y1: Float, a: Color, b: Color, width: Float) {
            val p = androidx.compose.ui.graphics.Path().apply {
                moveTo(-w * 0.05f, h * y0)
                quadraticBezierTo(w * 0.5f, h * ctrl, w * 1.05f, h * y1)
            }
            drawPath(p, Brush.horizontalGradient(listOf(a, Color(0x00FFFFFF), b)), style = androidx.compose.ui.graphics.drawscope.Stroke(width = width))
            drawPath(p, Brush.horizontalGradient(listOf(a.copy(alpha = 0.25f), Color(0x00FFFFFF), b.copy(alpha = 0.25f))), style = androidx.compose.ui.graphics.drawscope.Stroke(width = width * 7f))
        }
        streak(0.18f, 0.42f, 0.16f, Color(0xFFFFB060), Color(0xFF5AB8FF), 4f)
        streak(0.26f, 0.48f, 0.24f, Color(0xAAFF7A59), Color(0xAA9D7BFF), 2.5f)
    }
}

/** Emoji flag / icon for a category name coming from the portal. */
fun flagFor(name: String): String {
    val n = name.lowercase()
    val map = listOf(
        listOf("alban", "shqip", "| al", "al |", "al:") to "🇦🇱",
        listOf("kosov", "| xk", "xk |") to "🇽🇰",
        listOf("macedon", "makedon", "| mk") to "🇲🇰",
        listOf("france", "fran", "| fr", "fr |") to "🇫🇷",
        listOf("german", "deutsch", "| de", "de |") to "🇩🇪",
        listOf("ital", "| it", "it |") to "🇮🇹",
        listOf("swiss", "switz", "schweiz", "suisse", "zvic", "| ch") to "🇨🇭",
        listOf("austria", "österr", "| at") to "🇦🇹",
        listOf("turk", "türk", "| tr") to "🇹🇷",
        listOf("greece", "greek", "ελλ", "| gr") to "🇬🇷",
        listOf("spain", "españa", "spanish", "| es") to "🇪🇸",
        listOf("portug", "| pt") to "🇵🇹",
        listOf("nether", "dutch", "holland", "| nl") to "🇳🇱",
        listOf("belg", "| be") to "🇧🇪",
        listOf("croat", "hrvat", "| hr") to "🇭🇷",
        listOf("serb", "srbi", "| rs") to "🇷🇸",
        listOf("bosn", "| ba") to "🇧🇦",
        listOf("montenegro", "crna gora", "| me") to "🇲🇪",
        listOf("uk ", "| uk", "united kingdom", "brit", "england") to "🇬🇧",
        listOf("usa", "| us", "united states", "america") to "🇺🇸",
        listOf("canada", "| ca") to "🇨🇦",
        listOf("arab", "| ar") to "🇸🇦",
        listOf("sport") to "⚽",
        listOf("kid", "child", "fëmij", "enfant", "cartoon") to "🧸",
        listOf("movie", "film", "cinema", "vod") to "🎬",
        listOf("music", "muzik") to "🎵",
        listOf("news", "lajm") to "📰",
        listOf("doc") to "🌍",
        listOf("adult", "xxx", "18+") to "🔞",
    )
    for ((keys, flag) in map) if (keys.any { n.contains(it) }) return flag
    return "📺"
}

@Composable
fun HintBar(state: AppState, modifier: Modifier = Modifier) {
    Row(
        modifier.fillMaxWidth().background(Color(0x40140A3C)).padding(horizontal = 32.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        listOf(Color(0xFF8A8AA8), Color(0xFFFFB060), Color(0xFF8A5CFF), Color(0xFF3FC48F)).forEach {
            Box(Modifier.padding(end = 10.dp).size(13.dp).background(it, RoundedCornerShape(50)))
        }
        androidx.compose.foundation.layout.Spacer(Modifier.weight(1f))
        @Composable
        fun item(icon: String, iconColor: Color, label: String, onClick: (() -> Unit)?) {
            val mod = if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier
            Row(mod.padding(start = 28.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(icon, color = iconColor, fontSize = 18.sp)
                Text("  " + label, color = Color(0xDDFFFFFF), fontSize = 16.sp)
            }
        }
        item("⌕", Color(0xFF5AD1FF), state.s("search")) { state.go(Screen.SEARCH) }
        item("☆", C.gold, state.s("fav")) { state.home(); state.go(Screen.FAVORITES) }
        item("▦", Color(0xFFFFB060), state.s("category"), null)
        item("Ⓞ", C.dim, "OK / " + state.s("play"), null)
    }
}

/** Soft coloured glows + light streaks used behind the welcome / portal screens. */
@Composable
fun FancyBackground(modifier: Modifier = Modifier) {
    Box(modifier) {
        androidx.compose.foundation.Canvas(Modifier.matchParentSize()) {
            val w = size.width
            val h = size.height
            drawRect(Brush.verticalGradient(listOf(Color(0xFF1A0B4A), Color(0xFF12073A), Color(0xFF080420))))
            drawCircle(Brush.radialGradient(listOf(Color(0x66FF8A3D), Color(0x00FF8A3D)), center = androidx.compose.ui.geometry.Offset(w * 0.08f, h * 0.18f), radius = w * 0.45f), radius = w * 0.45f, center = androidx.compose.ui.geometry.Offset(w * 0.08f, h * 0.18f))
            drawCircle(Brush.radialGradient(listOf(Color(0x664F86FF), Color(0x004F86FF)), center = androidx.compose.ui.geometry.Offset(w * 0.95f, h * 0.35f), radius = w * 0.5f), radius = w * 0.5f, center = androidx.compose.ui.geometry.Offset(w * 0.95f, h * 0.35f))
            drawCircle(Brush.radialGradient(listOf(Color(0x55B05CFF), Color(0x00B05CFF)), center = androidx.compose.ui.geometry.Offset(w * 0.5f, h * 0.95f), radius = w * 0.6f), radius = w * 0.6f, center = androidx.compose.ui.geometry.Offset(w * 0.5f, h * 0.95f))
            // little stars
            val r = java.util.Random(7)
            repeat(60) {
                val x = r.nextFloat() * w
                val y = r.nextFloat() * h
                drawCircle(Color.White.copy(alpha = 0.15f + r.nextFloat() * 0.35f), radius = 1f + r.nextFloat() * 2f, center = androidx.compose.ui.geometry.Offset(x, y))
            }
        }
        Streaks(Modifier.matchParentSize())
    }
}
