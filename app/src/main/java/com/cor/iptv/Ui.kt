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
