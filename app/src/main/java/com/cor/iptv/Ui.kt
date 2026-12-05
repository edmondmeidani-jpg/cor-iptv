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
    val bg = Brush.verticalGradient(listOf(Color(0xFF0E1640), Color(0xFF1A1248), Color(0xFF0A2A3A)))
    val gold = Color(0xFFFFB062)
    val gold2 = Color(0xFFFF7A3D)
    val text = Color(0xFFFFF1E8)
    val white = Color(0xFFFFFAF6)
    val dim = Color(0xFFC9BED9)
    val glass = Color(0x40302A78)
    val glassBorder = Color(0x55FFFFFF)
    val red = Color(0xFFFF6B6B)
    val green = Color(0xFF5FE0A8)
    val orange = Color(0xFFFFB057)
    val blue = Color(0xFF4F7BFF)
    val purple = Color(0xFFA35CFF)
    val teal = Color(0xFF2FD6C8)
    val goldBrush = Brush.verticalGradient(listOf(Color(0xFFFFC15A), Color(0xFFFF7A3D), Color(0xFFE5243A)))
    val goldText = Brush.verticalGradient(listOf(Color(0xFFFFD38A), Color(0xFFFF8A4D), Color(0xFFF0504A)))
    val rim = Brush.linearGradient(listOf(Color(0x80FFFFFF), Color(0x40FF8FB8), Color(0x6680D8FF)))
    val glassFill = Brush.verticalGradient(listOf(Color(0x664A3C9A), Color(0x4D2A2070), Color(0x66140F40)))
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
                .background(Color(0xFF0A0820))
                .background(Brush.radialGradient(listOf(Color(0x593C2CDC), Color.Transparent), center = androidx.compose.ui.geometry.Offset(w * 0.16f, h * 0.72f), radius = w * 0.5f))
                .background(Brush.radialGradient(listOf(Color(0x38FF5AAA), Color.Transparent), center = androidx.compose.ui.geometry.Offset(w * 0.86f, h * 0.25f), radius = w * 0.48f))
                .background(Brush.radialGradient(listOf(Color(0x2E28C8DC), Color.Transparent), center = androidx.compose.ui.geometry.Offset(w * 0.52f, h * 1.1f), radius = w * 0.45f))
                .background(Brush.radialGradient(listOf(Color(0x24FF7A3D), Color.Transparent), center = androidx.compose.ui.geometry.Offset(w * 0.5f, h * 0.05f), radius = w * 0.35f))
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
    content: @Composable () -> Unit,
) {
    val src = remember { MutableInteractionSource() }
    val focused by src.collectIsFocusedAsState()
    val sc by animateFloatAsState(if (focused) focusScale else 1f, label = "focus")
    val bgMod = when {
        background != null -> Modifier.background(background, shape)
        selected -> Modifier.background(Brush.verticalGradient(listOf(Color(0xFFFF9A4D), Color(0xFFE5543A), Color(0xFFB8243A))), shape)
        else -> Modifier.background(C.glassFill, shape)
    }
    val borderMod = when {
        focused -> Modifier.border(3.dp, Brush.linearGradient(listOf(Color(0xFFFFFFFF), Color(0xFFFFB062), Color(0xFFFF6FA8), Color(0xFFFFFFFF))), shape)
        selected -> Modifier.border(2.dp, Color(0xFFFFD0A8), shape)
        else -> Modifier.border(1.2.dp, C.rim, shape)
    }
    Box(
        modifier
            .graphicsLayer {
                scaleX = sc; scaleY = sc
                if (focused) {
                    shadowElevation = 28f
                    this.shape = shape
                    ambientShadowColor = Color(0xFFFF7A3D)
                    spotShadowColor = Color(0xFFFF6FA8)
                }
            }
            .clip(shape)
            .then(bgMod)
            .then(if (focused) Modifier.background(Color(0x26FFB8A0), shape) else Modifier)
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
        background = if (primary) C.goldBrush else null,
        focusScale = 1.06f,
    ) {
        Text(
            text,
            color = if (primary) C.white else color,
            fontWeight = FontWeight.Bold,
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

/** Behind the welcome / portal screens: the silk background with a soft dark veil. */
@Composable
fun FancyBackground(modifier: Modifier = Modifier) {
    Box(modifier.background(Color(0x14000000)))
}
