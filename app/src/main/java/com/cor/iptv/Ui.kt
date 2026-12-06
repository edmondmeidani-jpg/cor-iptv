package com.cor.iptv

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.ui.graphics.graphicsLayer

object C {
    // COR PREMIUM: black, bordeaux and champagne gold
    val bg = Brush.verticalGradient(listOf(Color(0xFF151217), Color(0xFF100D10), Color(0xFF0B090B)))
    val gold = Color(0xFFE9C48A)
    val gold2 = Color(0xFFC98F4A)
    val text = Color(0xFFF2E6D2)
    val white = Color(0xFFFFF8EE)
    val dim = Color(0xFFAA9C8C)
    val glass = Color(0x402A2326)
    val glassBorder = Color(0x55E9C48A)
    val red = Color(0xFFE0485A)
    val green = Color(0xFF5FE0A8)
    val orange = Color(0xFFE9A85A)
    val blue = Color(0xFF6A8BD8)
    val purple = Color(0xFF9A5A8C)
    val teal = Color(0xFF4FB8A8)
    val bordeaux = Color(0xFF7A1424)
    val goldBrush = Brush.verticalGradient(listOf(Color(0xFFF7DDAA), Color(0xFFD9A863), Color(0xFF9C6A2E)))
    val goldText = Brush.verticalGradient(listOf(Color(0xFFFBEBC8), Color(0xFFE6BD7E), Color(0xFFB98848)))
    val rim = Brush.linearGradient(listOf(Color(0x99F2D7A6), Color(0x33FFFFFF), Color(0x66A8743A)))
    val glassFill = Brush.verticalGradient(listOf(Color(0xF0322B2F), Color(0xF0221D21), Color(0xF0171416)))
    val condensed: androidx.compose.ui.text.font.FontFamily by lazy {
        androidx.compose.ui.text.font.FontFamily(android.graphics.Typeface.create("sans-serif-condensed", android.graphics.Typeface.NORMAL))
    }
}

/** The whole app uses Roboto Condensed (built into Android) like the Premium design. */
fun premiumTypography(): androidx.compose.material3.Typography {
    val t = androidx.compose.material3.Typography()
    val f = C.condensed
    return t.copy(
        displayLarge = t.displayLarge.copy(fontFamily = f), displayMedium = t.displayMedium.copy(fontFamily = f), displaySmall = t.displaySmall.copy(fontFamily = f),
        headlineLarge = t.headlineLarge.copy(fontFamily = f), headlineMedium = t.headlineMedium.copy(fontFamily = f), headlineSmall = t.headlineSmall.copy(fontFamily = f),
        titleLarge = t.titleLarge.copy(fontFamily = f), titleMedium = t.titleMedium.copy(fontFamily = f), titleSmall = t.titleSmall.copy(fontFamily = f),
        bodyLarge = t.bodyLarge.copy(fontFamily = f), bodyMedium = t.bodyMedium.copy(fontFamily = f), bodySmall = t.bodySmall.copy(fontFamily = f),
        labelLarge = t.labelLarge.copy(fontFamily = f), labelMedium = t.labelMedium.copy(fontFamily = f), labelSmall = t.labelSmall.copy(fontFamily = f),
    )
}

/** Background of the colourful design: deep night blue with soft violet, pink and turquoise lights. */
@Composable
fun SilkBackground(modifier: Modifier = Modifier) {
    androidx.compose.foundation.layout.BoxWithConstraints(modifier) {
        val w = constraints.maxWidth.toFloat().coerceAtLeast(1f)
        val h = constraints.maxHeight.toFloat().coerceAtLeast(1f)
        androidx.compose.foundation.layout.Box(
            Modifier.matchParentSize()
                .background(Brush.verticalGradient(listOf(Color(0xFF1A1619), Color(0xFF110E11), Color(0xFF0C0A0C))))
                .background(Brush.radialGradient(listOf(Color(0x664A0A18), Color.Transparent), center = androidx.compose.ui.geometry.Offset(w * 0.5f, h * 0.62f), radius = w * 0.55f))
                .background(Brush.radialGradient(listOf(Color(0x33E9C48A), Color.Transparent), center = androidx.compose.ui.geometry.Offset(w * 0.12f, h * 0.02f), radius = w * 0.3f))
        )
    }
}

/** The brand font (Cinzel: fine Roman capitals, like the gold lettering of the logo). */
val BrandFont = androidx.compose.ui.text.font.FontFamily(
    androidx.compose.ui.text.font.Font(R.font.brand_regular, FontWeight.Normal),
    androidx.compose.ui.text.font.Font(R.font.brand_semibold, FontWeight.SemiBold),
    androidx.compose.ui.text.font.Font(R.font.brand_semibold, FontWeight.Bold),
)

/** Gold text in the brand font, used for the brand name and big titles. */
@Composable
fun GoldTitle(text: String, size: Int, modifier: Modifier = Modifier, serif: Boolean = true, weight: FontWeight = FontWeight.SemiBold, align: androidx.compose.ui.text.style.TextAlign? = null) {
    Text(
        text, modifier = modifier, maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = align,
        style = androidx.compose.ui.text.TextStyle(
            brush = C.goldText, fontSize = size.sp, fontWeight = weight,
            fontFamily = if (serif) BrandFont else C.condensed,
            letterSpacing = if (serif) (size * 0.06f).sp else 0.sp,
            shadow = androidx.compose.ui.graphics.Shadow(Color(0x80000000), androidx.compose.ui.geometry.Offset(0f, 2f), 5f),
        ),
    )
}

/** A glass panel with a thin gold rim. */
fun Modifier.glassPanel(radius: Dp = 26.dp, rimAlpha: Float = 1f): Modifier {
    val shape = RoundedCornerShape(radius)
    return this.clip(shape).background(C.glassFill, shape).border(1.5.dp, C.rim, shape).graphicsAlpha(rimAlpha)
}
private fun Modifier.graphicsAlpha(a: Float): Modifier = if (a >= 1f) this else this

/** A focusable, clickable card that lights up when selected with the remote. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun FocusCard(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    shape: RoundedCornerShape = RoundedCornerShape(16.dp),
    background: Brush? = null,
    selected: Boolean = false,
    focusScale: Float = 1.04f,
    /** false = no thin frame around the card (buttons); the gold frame still shows when it has the focus */
    rim: Boolean = true,
    content: @Composable () -> Unit,
) {
    val src = remember { MutableInteractionSource() }
    val focused by src.collectIsFocusedAsState()
    val sc by animateFloatAsState(if (focused) focusScale else 1f, label = "focus")
    val bgMod = when {
        background != null -> Modifier.background(background, shape)
        selected -> Modifier.background(Brush.verticalGradient(listOf(Color(0xFF8E2234), Color(0xFF6A1426), Color(0xFF4A0C1A))), shape)
        else -> Modifier.background(C.glassFill, shape)
    }
    val borderMod = when {
        focused -> Modifier.border(3.dp, Brush.linearGradient(listOf(Color(0xFFFFF3D6), Color(0xFFE9C48A), Color(0xFFB8732E), Color(0xFFFFE3B0))), shape)
        selected -> Modifier.border(2.dp, Color(0xFFE9C48A), shape)
        !rim -> Modifier
        else -> Modifier.border(1.2.dp, C.rim, shape)
    }
    Box(
        modifier
            .graphicsLayer { scaleX = sc; scaleY = sc }
            .clip(shape)
            .then(bgMod)
            .then(if (focused) Modifier.background(Brush.verticalGradient(listOf(Color(0x40E9C48A), Color(0x337A1424))), shape) else Modifier)
            .then(borderMod)
            .then(
                if (onLongClick != null) Modifier.combinedClickable(interactionSource = src, indication = null, onLongClick = onLongClick, onClick = onClick)
                else Modifier.clickable(interactionSource = src, indication = null, onClick = onClick)
            ),
    ) { content() }
}

@Composable
fun Pill(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, primary: Boolean = false, color: Color = C.text) {
    FocusCard(
        onClick = onClick,
        modifier = modifier,
        shape = RoundedCornerShape(50),
        background = if (primary) C.goldBrush else Brush.verticalGradient(listOf(Color(0xFF3A3236), Color(0xFF221D20))),
        focusScale = 1.06f,
        rim = false,
    ) {
        Text(
            text,
            color = if (primary) Color(0xFF1A1206) else color,
            fontWeight = FontWeight.Medium,
            fontSize = 17.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 22.dp, vertical = 11.dp),
        )
    }
}

@Composable
fun Title(text: String, size: Int = 24) {
    Text(text, color = C.text, fontSize = size.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
}

@Composable
fun Dim(text: String, size: Int = 13, color: Color = C.dim, lines: Int = 1) {
    Text(text, color = color, fontSize = size.sp, maxLines = lines, overflow = TextOverflow.Ellipsis)
}

@Composable
fun RowGap(gap: Dp = 10.dp, content: @Composable () -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(gap), verticalAlignment = Alignment.CenterVertically) { content() }
}

/** Kept for older screens: the silk background already carries the light. */
@Composable
fun Streaks(modifier: Modifier = Modifier) { Box(modifier) }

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
        listOf(Color(0xFF8A8AA8), Color(0xFFE9C48A), Color(0xFF8A5CFF), Color(0xFF3FC48F)).forEach {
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
        item("▦", Color(0xFFE9C48A), state.s("category"), null)
        item("Ⓞ", C.dim, "OK / " + state.s("play"), null)
    }
}

/** Behind the welcome / portal screens: the silk background with a soft dark veil. */
@Composable
fun FancyBackground(modifier: Modifier = Modifier) {
    Box(modifier.background(Color(0x14000000)))
}

/** Small set of Material icons drawn from their path data (the extended icon pack is not bundled). */
object CorIcons {
    private fun icon(name: String, path: String) = androidx.compose.ui.graphics.vector.ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f)
        .addPath(androidx.compose.ui.graphics.vector.addPathNodes(path), fill = androidx.compose.ui.graphics.SolidColor(Color.Black))
        .build()
    val LiveTv by lazy { icon("live", "M21 6h-7.59l3.29-3.29L16 2l-4 4-4-4-.71.71L10.59 6H3c-1.1 0-2 .89-2 2v12c0 1.1.9 2 2 2h18c1.1 0 2-.9 2-2V8c0-1.11-.9-2-2-2zm0 14H3V8h18v12zM9 10v8l7-4z") }
    val Movie by lazy { icon("movie", "M18 4l2 4h-3l-2-4h-2l2 4h-3l-2-4H8l2 4H7L5 4H4c-1.1 0-1.99.9-1.99 2L2 18c0 1.1.9 2 2 2h16c1.1 0 2-.9 2-2V4h-4z") }
    val Tv by lazy { icon("tv", "M21 3H3c-1.1 0-2 .89-2 2v12c0 1.1.9 2 2 2h5v2h8v-2h5c1.1 0 1.99-.9 1.99-2L23 5c0-1.11-.9-2-2-2zm0 14H3V5h18v12z") }
    val History by lazy { icon("history", "M13 3c-4.97 0-9 4.03-9 9H1l3.89 3.89.07.14L9 12H6c0-3.87 3.13-7 7-7s7 3.13 7 7-3.13 7-7 7c-1.93 0-3.68-.79-4.94-2.06l-1.42 1.42C8.27 19.99 10.51 21 13 21c4.97 0 9-4.03 9-9s-4.03-9-9-9zm-1 5v5l4.28 2.54.72-1.21-3.5-2.08V8H12z") }
}
