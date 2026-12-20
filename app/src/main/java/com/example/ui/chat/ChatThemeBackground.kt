package com.example.ui.chat

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Pure-code vector background renderer for ALL 12 tiled patterns and ALL 4 animations
 * (no image files needed).
 */
@Composable
fun ChatThemeBackground(
    theme: ChatThemeConfig,
    isDarkMode: Boolean,
    modifier: Modifier = Modifier,
    animate: Boolean = true
) {
    val palette = theme.resolve(isDarkMode)
    val baseModifier = if (palette.feedGradient != null && palette.feedGradient.size >= 2) {
        modifier.background(Brush.verticalGradient(palette.feedGradient))
    } else {
        modifier.background(palette.feedBg)
    }

    val phase = if (animate && theme.animation != "none") {
        val transition = rememberInfiniteTransition(label = "chat_theme_anim")
        val p by transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(
                    durationMillis = when (theme.animation) {
                        "rain" -> 1600
                        "falling_snow" -> 5200
                        "floating_hearts" -> 6000
                        else -> 3400
                    },
                    easing = LinearEasing
                ),
                repeatMode = RepeatMode.Restart
            ),
            label = "phase"
        )
        p
    } else 0f

    Box(modifier = baseModifier) {
        if (theme.pattern != "none" || theme.animation != "none") {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val pColor = (palette.patternColor ?: Color(0xFF94A3B8)).copy(alpha = palette.patternOpacity)
                val pAccent = (palette.patternAccent ?: palette.patternColor ?: Color(0xFFFDE68A)).copy(alpha = palette.patternOpacity)
                if (theme.pattern != "none") {
                    drawTiledPattern(theme.pattern, pColor, pAccent)
                }
                when (theme.animation) {
                    "falling_snow" -> drawSnow(phase, isDarkMode || theme.forcesDarkFeed)
                    "rain" -> drawRain(phase, isDarkMode || theme.forcesDarkFeed)
                    "twinkling_stars" -> drawTwinklingStars(phase)
                    "floating_hearts" -> drawFloatingHearts(phase, isDarkMode || theme.forcesDarkFeed)
                }
            }
        }
    }
}

private fun DrawScope.drawTiledPattern(pattern: String, c: Color, accent: Color) {
    val tile = 112.dp.toPx()
    val cols = (size.width / tile).toInt() + 2
    val rows = (size.height / tile).toInt() + 2
    val stroke = Stroke(width = 1.6.dp.toPx())
    for (r in 0..rows) {
        for (col in 0..cols) {
            val ox = col * tile + if (r % 2 == 1) tile * 0.35f else 0f
            val oy = r * tile
            when (pattern) {
                "hearts" -> drawHeart(Offset(ox + 28f, oy + 32f), 14f, c, filled = (r + col) % 2 == 0)
                "rose_love" -> {
                    drawCircle(c, radius = 12f, center = Offset(ox + 28f, oy + 32f), style = stroke)
                    drawCircle(c, radius = 5f, center = Offset(ox + 28f, oy + 32f), style = stroke)
                    drawOval(c, topLeft = Offset(ox + 70f, oy + 76f), size = Size(14f, 8f))
                }
                "paw_prints" -> drawPaw(Offset(ox + 34f, oy + 36f), c)
                "bones_and_balls" -> {
                    drawLine(c, Offset(ox + 20f, oy + 26f), Offset(ox + 52f, oy + 42f), strokeWidth = 4f)
                    drawCircle(c, 6f, Offset(ox + 18f, oy + 24f))
                    drawCircle(c, 6f, Offset(ox + 54f, oy + 44f))
                    drawCircle(c, 12f, Offset(ox + 84f, oy + 82f), style = stroke)
                }
                "puppy_faces" -> {
                    drawCircle(c, 14f, Offset(ox + 38f, oy + 38f), style = stroke)
                    drawOval(c, Offset(ox + 18f, oy + 30f), Size(7f, 16f))
                    drawOval(c, Offset(ox + 51f, oy + 30f), Size(7f, 16f))
                    drawCircle(c, 2.5f, Offset(ox + 38f, oy + 41f))
                }
                "cat_faces" -> {
                    drawCircle(c, 13f, Offset(ox + 40f, oy + 42f), style = stroke)
                    drawLine(c, Offset(ox + 29f, oy + 32f), Offset(ox + 29f, oy + 20f), strokeWidth = 2f)
                    drawLine(c, Offset(ox + 29f, oy + 20f), Offset(ox + 38f, oy + 29f), strokeWidth = 2f)
                    drawLine(c, Offset(ox + 51f, oy + 32f), Offset(ox + 51f, oy + 20f), strokeWidth = 2f)
                    drawLine(c, Offset(ox + 51f, oy + 20f), Offset(ox + 42f, oy + 29f), strokeWidth = 2f)
                    drawCircle(c, 2f, Offset(ox + 40f, oy + 43f))
                }
                "yarn_and_fish" -> {
                    drawCircle(c, 13f, Offset(ox + 30f, oy + 30f), style = stroke)
                    drawArc(c, 20f, 160f, false, Offset(ox + 18f, oy + 18f), Size(24f, 24f), style = stroke)
                    drawOval(c, Offset(ox + 68f, oy + 70f), Size(22f, 11f), style = stroke)
                }
                "sleepy_cats" -> {
                    drawOval(c, Offset(ox + 26f, oy + 34f), Size(32f, 18f))
                    drawSparkle(Offset(ox + 84f, oy + 24f), 8f, c)
                }
                "stars_night" -> {
                    drawCircle(c, 2.6f, Offset(ox + 20f, oy + 26f))
                    drawCircle(accent, 3f, Offset(ox + 78f, oy + 62f))
                    drawSparkle(Offset(ox + 48f, oy + 82f), 9f, accent)
                }
                "cricket" -> {
                    drawCircle(c, 13f, Offset(ox + 32f, oy + 32f), style = stroke)
                    drawLine(c, Offset(ox + 82f, oy + 22f), Offset(ox + 82f, oy + 58f), strokeWidth = 5f)
                    drawLine(c, Offset(ox + 30f, oy + 76f), Offset(ox + 30f, oy + 104f), strokeWidth = 2f)
                    drawLine(c, Offset(ox + 38f, oy + 76f), Offset(ox + 38f, oy + 104f), strokeWidth = 2f)
                    drawLine(c, Offset(ox + 46f, oy + 76f), Offset(ox + 46f, oy + 104f), strokeWidth = 2f)
                }
                "flowers" -> {
                    val fc = Offset(ox + 36f, oy + 36f)
                    for (i in 0 until 5) {
                        val a = (i * 72.0) * PI / 180.0
                        drawCircle(c, 6.5f, Offset(fc.x + cos(a).toFloat() * 10f, fc.y + sin(a).toFloat() * 10f), style = stroke)
                    }
                    drawCircle(accent, 4f, fc)
                }
                else -> { // doodles
                    drawRoundRect(c, Offset(ox + 18f, oy + 22f), Size(32f, 20f), style = stroke)
                    drawSparkle(Offset(ox + 80f, oy + 30f), 9f, c)
                    drawHeart(Offset(ox + 36f, oy + 84f), 10f, c, filled = false)
                }
            }
        }
    }
}

private fun DrawScope.drawPaw(center: Offset, c: Color) {
    drawOval(c, Offset(center.x - 10f, center.y - 4f), Size(20f, 15f))
    drawCircle(c, 4.5f, Offset(center.x - 11f, center.y - 10f))
    drawCircle(c, 4.8f, Offset(center.x - 4f, center.y - 16f))
    drawCircle(c, 4.8f, Offset(center.x + 4f, center.y - 16f))
    drawCircle(c, 4.5f, Offset(center.x + 11f, center.y - 10f))
}

private fun DrawScope.drawSparkle(center: Offset, r: Float, c: Color) {
    val path = Path().apply {
        moveTo(center.x, center.y - r)
        lineTo(center.x + r * 0.28f, center.y - r * 0.28f)
        lineTo(center.x + r, center.y)
        lineTo(center.x + r * 0.28f, center.y + r * 0.28f)
        lineTo(center.x, center.y + r)
        lineTo(center.x - r * 0.28f, center.y + r * 0.28f)
        lineTo(center.x - r, center.y)
        lineTo(center.x - r * 0.28f, center.y - r * 0.28f)
        close()
    }
    drawPath(path, c)
}

private fun DrawScope.drawHeart(center: Offset, s: Float, c: Color, filled: Boolean) {
    val path = Path().apply {
        moveTo(center.x, center.y + s * 0.6f)
        cubicTo(center.x - s * 1.2f, center.y - s * 0.1f, center.x - s * 0.6f, center.y - s * 0.9f, center.x, center.y - s * 0.25f)
        cubicTo(center.x + s * 0.6f, center.y - s * 0.9f, center.x + s * 1.2f, center.y - s * 0.1f, center.x, center.y + s * 0.6f)
        close()
    }
    if (filled) drawPath(path, c) else drawPath(path, c, style = Stroke(width = 1.6.dp.toPx()))
}

private fun DrawScope.drawSnow(phase: Float, dark: Boolean) {
    val color = if (dark) Color.White.copy(alpha = 0.62f) else Color.White.copy(alpha = 0.85f)
    for (i in 0 until 28) {
        val xBase = ((i * 73) % 100) / 100f * size.width
        val drift = sin((phase + i * 0.17f) * 2f * PI.toFloat()) * 14f
        val y = (((phase * (0.7f + (i % 5) * 0.15f)) + i * 0.13f) % 1f) * size.height
        val r = 2.5f + (i % 4) * 1.5f
        drawCircle(color, radius = r, center = Offset(xBase + drift, y))
    }
}

private fun DrawScope.drawRain(phase: Float, dark: Boolean) {
    val color = if (dark) Color(0x66BFDBFE) else Color(0x663B82F6)
    for (i in 0 until 32) {
        val x = ((i * 47) % 100) / 100f * size.width
        val y = (((phase * (1.2f + (i % 3) * 0.35f)) + i * 0.11f) % 1f) * size.height
        drawLine(color, Offset(x, y), Offset(x - 6f, y + 26f), strokeWidth = 1.8f)
    }
}

private fun DrawScope.drawTwinklingStars(phase: Float) {
    for (i in 0 until 36) {
        val x = ((i * 61 + 13) % 100) / 100f * size.width
        val y = ((i * 37 + 7) % 100) / 100f * size.height
        val alpha = 0.25f + 0.65f * ((sin((phase + i * 0.23f) * 2f * PI.toFloat()) + 1f) / 2f)
        val c = if (i % 3 == 0) Color(0xFFFDE68A).copy(alpha = alpha) else Color.White.copy(alpha = alpha)
        if (i % 5 == 0) drawSparkle(Offset(x, y), 7f, c) else drawCircle(c, 2.4f, Offset(x, y))
    }
}

private fun DrawScope.drawFloatingHearts(phase: Float, dark: Boolean) {
    val c = if (dark) Color(0x55FF5C8A) else Color(0x44E91E63)
    for (i in 0 until 14) {
        val xBase = ((i * 67 + 11) % 100) / 100f * size.width
        val sway = sin((phase + i * 0.19f) * 2f * PI.toFloat()) * 16f
        val y = size.height - (((phase * (0.65f + (i % 4) * 0.18f)) + i * 0.14f) % 1f) * (size.height + 40f)
        drawHeart(Offset(xBase + sway, y), 10f + (i % 3) * 4f, c, filled = true)
    }
}
