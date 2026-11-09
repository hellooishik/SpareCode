package com.sparecode.app.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.sin

/** Brand colour for each category, used for its icon and tiles. */
fun categoryColor(category: String): Color = when (category) {
    "Food" -> Color(0xFFFF7A45)
    "Shopping" -> Color(0xFFFF3F6C)
    "Travel" -> Color(0xFF2874F0)
    "Entertainment" -> Color(0xFFF84464)
    "Electronics" -> Color(0xFF14B88A)
    "All" -> Color(0xFF5B3DF5)
    else -> Color(0xFF8A5CF6)
}

/**
 * Small looping icon per category, drawn in code so it stays crisp and light:
 * steaming bowl, bouncing bag, gliding plane, wiggling ticket, pulsing phone, twinkling sparkle.
 */
@Composable
fun CategoryIcon(category: String, modifier: Modifier = Modifier, size: Dp = 28.dp, color: Color = categoryColor(category), animate: Boolean = true) {
    val t by rememberInfiniteTransition(label = "categoryIcon").animateFloat(
        0f, 1f, infiniteRepeatable(tween(1800, easing = LinearEasing)), label = "categoryT",
    )
    val bounce by rememberInfiniteTransition(label = "categoryBounce").animateFloat(
        0f, 1f, infiniteRepeatable(tween(700, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "categoryB",
    )
    val moving = animate && !reducedMotion()
    val phase = if (moving) t else 0f
    val b = if (moving) bounce else 0f
    Canvas(modifier.size(size)) {
        when (category) {
            "Food" -> food(color, phase)
            "Shopping" -> bag(color, b)
            "Travel" -> plane(color, phase)
            "Entertainment" -> ticket(color, phase)
            "Electronics" -> phone(color, phase)
            "All" -> grid(color, b)
            else -> sparkle(color, phase)
        }
    }
}

private fun DrawScope.food(color: Color, t: Float) {
    val w = size.width
    val stroke = w * 0.08f
    // Bowl
    val bowl = Path().apply {
        moveTo(w * 0.12f, w * 0.52f)
        lineTo(w * 0.88f, w * 0.52f)
        quadraticTo(w * 0.85f, w * 0.88f, w * 0.5f, w * 0.88f)
        quadraticTo(w * 0.15f, w * 0.88f, w * 0.12f, w * 0.52f)
        close()
    }
    drawPath(bowl, color)
    // Three steam wisps rising and fading, offset in time.
    for (i in 0..2) {
        val p = (t + i / 3f) % 1f
        val x = w * (0.32f + i * 0.18f)
        val y0 = w * 0.44f - p * w * 0.32f
        val wisp = Path().apply {
            moveTo(x, y0)
            quadraticTo(x + w * 0.06f * sin(p * 2 * PI.toFloat()), y0 - w * 0.08f, x, y0 - w * 0.16f)
        }
        drawPath(wisp, color.copy(alpha = (1f - p) * 0.9f), style = Stroke(stroke, cap = StrokeCap.Round))
    }
}

private fun DrawScope.bag(color: Color, b: Float) {
    val w = size.width
    translate(top = -b * w * 0.08f) {
        drawRoundRect(color, Offset(w * 0.18f, w * 0.34f), Size(w * 0.64f, w * 0.56f), CornerRadius(w * 0.1f))
        drawArc(
            color, 180f, 180f, false, Offset(w * 0.32f, w * 0.14f), Size(w * 0.36f, w * 0.4f),
            style = Stroke(w * 0.08f, cap = StrokeCap.Round),
        )
        drawCircle(Color.White.copy(alpha = 0.85f), w * 0.05f, Offset(w * 0.5f, w * 0.6f))
    }
    // Shadow shrinks as the bag lifts.
    drawOval(color.copy(alpha = 0.18f), Offset(w * (0.28f + b * 0.06f), w * 0.92f), Size(w * (0.44f - b * 0.12f), w * 0.06f))
}

private fun DrawScope.plane(color: Color, t: Float) {
    val w = size.width
    // Dashed trail
    for (i in 0..3) {
        val x = w * (0.08f + i * 0.13f) - (t * w * 0.13f)
        if (x > 0) drawLine(color.copy(alpha = 0.35f), Offset(x, w * 0.7f), Offset(x + w * 0.06f, w * 0.64f), w * 0.05f, StrokeCap.Round)
    }
    val dy = sin(t * 2 * PI.toFloat()) * w * 0.05f
    translate(left = w * 0.08f, top = dy) {
        rotate(-28f, Offset(w * 0.5f, w * 0.5f)) {
            // Fuselage, wings and tail
            drawRoundRect(color, Offset(w * 0.18f, w * 0.44f), Size(w * 0.66f, w * 0.12f), CornerRadius(w * 0.06f))
            val wing = Path().apply {
                moveTo(w * 0.42f, w * 0.46f); lineTo(w * 0.56f, w * 0.12f); lineTo(w * 0.64f, w * 0.12f); lineTo(w * 0.6f, w * 0.46f); close()
                moveTo(w * 0.42f, w * 0.54f); lineTo(w * 0.56f, w * 0.88f); lineTo(w * 0.64f, w * 0.88f); lineTo(w * 0.6f, w * 0.54f); close()
                moveTo(w * 0.2f, w * 0.46f); lineTo(w * 0.16f, w * 0.3f); lineTo(w * 0.24f, w * 0.3f); lineTo(w * 0.3f, w * 0.46f); close()
            }
            drawPath(wing, color)
        }
    }
}

private fun DrawScope.ticket(color: Color, t: Float) {
    val w = size.width
    val angle = sin(t * 2 * PI.toFloat()) * 10f
    rotate(angle) {
        val body = Path().apply {
            addRoundRect(androidx.compose.ui.geometry.RoundRect(w * 0.1f, w * 0.26f, w * 0.9f, w * 0.74f, CornerRadius(w * 0.08f)))
        }
        drawPath(body, color)
        drawCircle(Color.White, w * 0.08f, Offset(w * 0.1f, w * 0.5f))
        drawCircle(Color.White, w * 0.08f, Offset(w * 0.9f, w * 0.5f))
        for (i in 0..3) {
            val y = w * (0.31f + i * 0.12f)
            drawLine(Color.White.copy(alpha = 0.8f), Offset(w * 0.62f, y), Offset(w * 0.62f, y + w * 0.06f), w * 0.04f)
        }
        // Star on the stub
        drawCircle(Color.White.copy(alpha = 0.9f), w * 0.07f, Offset(w * 0.36f, w * 0.5f))
    }
}

private fun DrawScope.phone(color: Color, t: Float) {
    val w = size.width
    drawRoundRect(color, Offset(w * 0.26f, w * 0.08f), Size(w * 0.48f, w * 0.84f), CornerRadius(w * 0.1f))
    val glow = 0.45f + 0.45f * sin(t * 2 * PI.toFloat()).coerceAtLeast(0f)
    drawRoundRect(Color.White.copy(alpha = glow), Offset(w * 0.32f, w * 0.18f), Size(w * 0.36f, w * 0.56f), CornerRadius(w * 0.04f))
    drawCircle(Color.White, w * 0.04f, Offset(w * 0.5f, w * 0.83f))
    // Signal arcs pulsing out
    val p = t
    drawArc(
        color.copy(alpha = (1f - p) * 0.8f), -60f, 120f, false,
        Offset(w * (0.62f - p * 0.1f), w * (0.2f - p * 0.1f)), Size(w * (0.3f + p * 0.2f), w * (0.3f + p * 0.2f)),
        style = Stroke(w * 0.05f, cap = StrokeCap.Round),
    )
}

private fun DrawScope.sparkle(color: Color, t: Float) {
    val w = size.width
    fun star(cx: Float, cy: Float, r: Float, c: Color) {
        val path = Path().apply {
            moveTo(cx, cy - r)
            quadraticTo(cx, cy, cx + r, cy)
            quadraticTo(cx, cy, cx, cy + r)
            quadraticTo(cx, cy, cx - r, cy)
            quadraticTo(cx, cy, cx, cy - r)
            close()
        }
        drawPath(path, c)
    }
    val s = 0.75f + 0.25f * sin(t * 2 * PI.toFloat())
    star(w * 0.45f, w * 0.55f, w * 0.34f * s, color)
    val s2 = 0.6f + 0.4f * sin((t + 0.5f) * 2 * PI.toFloat())
    star(w * 0.8f, w * 0.2f, w * 0.14f * s2, color.copy(alpha = 0.8f))
}

private fun DrawScope.grid(color: Color, b: Float) {
    val w = size.width
    val gap = w * 0.1f
    val cell = (w - gap * 3) / 2
    for (r in 0..1) for (c in 0..1) {
        val lift = if ((r + c) % 2 == 0) b * w * 0.05f else -b * w * 0.05f
        drawRoundRect(
            color.copy(alpha = if ((r + c) % 2 == 0) 1f else 0.6f),
            Offset(gap + c * (cell + gap), gap + r * (cell + gap) + lift), Size(cell, cell), CornerRadius(w * 0.08f),
        )
    }
}
