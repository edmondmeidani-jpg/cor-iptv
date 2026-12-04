package com.cor.iptv

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import kotlin.math.cos
import kotlin.math.sin

enum class PIcon { TV, REEL, CLAP, STAR, GLOBE, KEY, DOC, REPLAY }

/** Glossy "3D" icons of the Premium design, drawn in code so they stay sharp on every screen. */
@Composable
fun PremiumIcon(kind: PIcon, modifier: Modifier, light: Color, dark: Color) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val fill = Brush.verticalGradient(listOf(light, dark), startY = 0f, endY = h)
        val shine = Brush.verticalGradient(listOf(Color(0x99FFFFFF), Color(0x00FFFFFF)), startY = 0f, endY = h * 0.55f)
        when (kind) {
            PIcon.TV -> {
                val sw = w * 0.04f
                drawLine(light, Offset(w * 0.5f, h * 0.22f), Offset(w * 0.32f, h * 0.04f), sw, StrokeCap.Round)
                drawLine(light, Offset(w * 0.5f, h * 0.22f), Offset(w * 0.68f, h * 0.04f), sw, StrokeCap.Round)
                drawCircle(light, w * 0.035f, Offset(w * 0.32f, h * 0.04f))
                drawCircle(light, w * 0.035f, Offset(w * 0.68f, h * 0.04f))
                drawRoundRect(fill, Offset(w * 0.06f, h * 0.2f), Size(w * 0.88f, h * 0.62f), CornerRadius(w * 0.1f))
                drawRoundRect(Brush.verticalGradient(listOf(Color(0xFF9CC8FF), Color(0xFF2A4FC8), Color(0xFF1A2A80)), startY = h * 0.26f, endY = h * 0.76f),
                    Offset(w * 0.13f, h * 0.27f), Size(w * 0.74f, h * 0.48f), CornerRadius(w * 0.05f))
                // studio floor glow
                drawOval(Color(0x885AD1FF), Offset(w * 0.25f, h * 0.6f), Size(w * 0.5f, h * 0.1f))
                drawRoundRect(dark, Offset(w * 0.42f, h * 0.82f), Size(w * 0.16f, h * 0.08f))
                drawRoundRect(fill, Offset(w * 0.26f, h * 0.9f), Size(w * 0.48f, h * 0.06f), CornerRadius(w * 0.03f))
                drawRoundRect(shine, Offset(w * 0.06f, h * 0.2f), Size(w * 0.88f, h * 0.3f), CornerRadius(w * 0.1f))
            }
            PIcon.REEL -> {
                val c = Offset(w * 0.47f, h * 0.47f)
                val r = w * 0.42f
                drawLine(dark, Offset(c.x, c.y + r * 0.9f), Offset(w * 0.98f, h * 0.9f), w * 0.04f, StrokeCap.Round)
                drawCircle(fill, r, c)
                drawCircle(Color(0x33000000), r * 0.98f, c, style = Stroke(w * 0.03f))
                for (i in 0 until 5) {
                    val a = Math.toRadians((i * 72 - 90).toDouble())
                    drawCircle(Brush.radialGradient(listOf(Color(0xFF2A1A0A), Color(0xFF5A3A1A)), center = Offset(c.x + cos(a).toFloat() * r * 0.55f, c.y + sin(a).toFloat() * r * 0.55f), radius = r * 0.2f),
                        r * 0.2f, Offset(c.x + cos(a).toFloat() * r * 0.55f, c.y + sin(a).toFloat() * r * 0.55f))
                }
                drawCircle(light, r * 0.12f, c)
                drawCircle(shine, r, c)
            }
            PIcon.CLAP -> {
                drawRoundRect(fill, Offset(w * 0.1f, h * 0.38f), Size(w * 0.8f, h * 0.52f), CornerRadius(w * 0.06f))
                // striped top bar, tilted
                val bar = Path().apply {
                    moveTo(w * 0.1f, h * 0.36f); lineTo(w * 0.86f, h * 0.12f); lineTo(w * 0.9f, h * 0.24f); lineTo(w * 0.14f, h * 0.48f); close()
                }
                drawPath(bar, Brush.verticalGradient(listOf(Color(0xFF3A2470), Color(0xFF2A1858))))
                for (i in 0 until 4) {
                    val x0 = 0.18f + i * 0.18f
                    val p = Path().apply {
                        moveTo(w * x0, h * (0.335f - (x0 - 0.1f) * 0.315f))
                        lineTo(w * (x0 + 0.08f), h * (0.335f - (x0 - 0.02f) * 0.315f))
                        lineTo(w * (x0 + 0.12f), h * (0.455f - (x0 + 0.02f) * 0.315f))
                        lineTo(w * (x0 + 0.04f), h * (0.455f - (x0 - 0.06f) * 0.315f))
                        close()
                    }
                    drawPath(p, light)
                }
                for (i in 0 until 3) drawLine(Color(0xCCFFFFFF), Offset(w * 0.24f, h * (0.58f + i * 0.09f)), Offset(w * (0.76f - i * 0.12f), h * (0.58f + i * 0.09f)), w * 0.025f, StrokeCap.Round)
                drawRoundRect(shine, Offset(w * 0.1f, h * 0.38f), Size(w * 0.8f, h * 0.24f), CornerRadius(w * 0.06f))
            }
            PIcon.STAR -> {
                val c = Offset(w / 2, h * 0.52f)
                val p = Path()
                for (i in 0 until 10) {
                    val r = if (i % 2 == 0) w * 0.46f else w * 0.2f
                    val a = Math.toRadians((i * 36 - 90).toDouble())
                    val x = c.x + cos(a).toFloat() * r
                    val y = c.y + sin(a).toFloat() * r
                    if (i == 0) p.moveTo(x, y) else p.lineTo(x, y)
                }
                p.close()
                drawPath(p, fill)
                drawPath(p, Color(0x66FFFFFF), style = Stroke(w * 0.025f))
                drawPath(p, shine)
            }
            PIcon.REPLAY -> {
                val c = Offset(w / 2, h / 2)
                drawArc(fill, 120f, 300f, false, Offset(w * 0.12f, h * 0.12f), Size(w * 0.76f, h * 0.76f), style = Stroke(w * 0.1f, cap = StrokeCap.Round))
                val p = Path().apply { moveTo(w * 0.36f, h * 0.36f); lineTo(w * 0.64f, h * 0.5f); lineTo(w * 0.36f, h * 0.64f); close() }
                drawPath(p, fill)
                drawCircle(shine, w * 0.38f, c)
            }
            PIcon.GLOBE -> {
                val c = Offset(w / 2, h / 2)
                val r = w * 0.44f
                drawCircle(Brush.radialGradient(listOf(light.copy(alpha = 0.5f), dark.copy(alpha = 0.2f)), c, r), r, c)
                val st = Stroke(w * 0.045f)
                drawCircle(fill, r, c, style = st)
                drawOval(fill, Offset(c.x - r * 0.45f, c.y - r), Size(r * 0.9f, r * 2), style = st)
                drawLine(fill, Offset(c.x, c.y - r), Offset(c.x, c.y + r), st.width)
                drawLine(fill, Offset(c.x - r, c.y), Offset(c.x + r, c.y), st.width)
                drawLine(fill, Offset(c.x - r * 0.86f, c.y - r * 0.5f), Offset(c.x + r * 0.86f, c.y - r * 0.5f), st.width * 0.8f)
                drawLine(fill, Offset(c.x - r * 0.86f, c.y + r * 0.5f), Offset(c.x + r * 0.86f, c.y + r * 0.5f), st.width * 0.8f)
            }
            PIcon.KEY -> {
                val c = Offset(w * 0.68f, h * 0.3f)
                drawCircle(fill, w * 0.22f, c)
                drawCircle(Color(0xFF3A2410), w * 0.07f, Offset(c.x + w * 0.03f, c.y - h * 0.03f))
                val shaft = Path().apply {
                    moveTo(c.x - w * 0.12f, c.y + h * 0.1f); lineTo(w * 0.12f, h * 0.78f); lineTo(w * 0.2f, h * 0.86f); lineTo(c.x - w * 0.04f, c.y + h * 0.18f); close()
                }
                drawPath(shaft, fill)
                drawLine(dark, Offset(w * 0.26f, h * 0.64f), Offset(w * 0.34f, h * 0.72f), w * 0.06f, StrokeCap.Round)
                drawLine(dark, Offset(w * 0.18f, h * 0.72f), Offset(w * 0.25f, h * 0.79f), w * 0.06f, StrokeCap.Round)
                drawRoundRect(fill, Offset(w * 0.42f, h * 0.72f), Size(w * 0.48f, h * 0.18f), CornerRadius(w * 0.05f))
                drawCircle(shine, w * 0.22f, c)
            }
            PIcon.DOC -> {
                val p = Path().apply {
                    moveTo(w * 0.18f, h * 0.06f); lineTo(w * 0.62f, h * 0.06f); lineTo(w * 0.84f, h * 0.28f); lineTo(w * 0.84f, h * 0.94f); lineTo(w * 0.18f, h * 0.94f); close()
                }
                drawPath(p, Brush.verticalGradient(listOf(light.copy(alpha = 0.35f), dark.copy(alpha = 0.25f))))
                drawPath(p, fill, style = Stroke(w * 0.05f))
                drawPath(Path().apply { moveTo(w * 0.62f, h * 0.06f); lineTo(w * 0.62f, h * 0.28f); lineTo(w * 0.84f, h * 0.28f) }, fill, style = Stroke(w * 0.05f))
                for (i in 0 until 3) {
                    val y = h * (0.46f + i * 0.14f)
                    drawCircle(light, w * 0.04f, Offset(w * 0.32f, y))
                    drawLine(light, Offset(w * 0.42f, y), Offset(w * 0.72f, y), w * 0.05f, StrokeCap.Round)
                }
            }
        }
    }
}

@Suppress("unused")
private fun DrawScope.noop() {}
