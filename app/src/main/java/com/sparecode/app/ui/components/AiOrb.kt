package com.sparecode.app.ui.components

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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.Dp
import com.sparecode.app.ui.theme.Mint
import com.sparecode.app.ui.theme.Tangerine
import com.sparecode.app.ui.theme.Violet

/** SpareCode AI's mark: a glowing swirl that spins faster and breathes while [thinking]. */
@Composable
fun AiOrb(size: Dp, modifier: Modifier = Modifier, thinking: Boolean = false) {
    val transition = rememberInfiniteTransition(label = "orb")
    val spin by transition.animateFloat(
        0f, 360f, infiniteRepeatable(tween(if (thinking) 1100 else 4000, easing = LinearEasing)), label = "orbSpin",
    )
    val breathe by transition.animateFloat(
        0.88f, 1f, infiniteRepeatable(tween(if (thinking) 500 else 1600), RepeatMode.Reverse), label = "orbBreathe",
    )
    // Under reduced motion the idle orb is still; while thinking it keeps moving because it signals work.
    val still = reducedMotion() && !thinking
    val angle = if (still) 0f else spin
    val scale = if (still) 1f else breathe
    Canvas(modifier.size(size)) {
        val r = this.size.minDimension / 2
        val c = Offset(r, r)
        drawCircle(Brush.radialGradient(listOf(Violet.copy(alpha = 0.35f), Color.Transparent), c, r), r, c)
        rotate(angle, c) {
            drawCircle(Brush.sweepGradient(listOf(Violet, Tangerine, Mint, Violet), c), r * 0.78f * scale, c)
        }
        drawCircle(Color.White.copy(alpha = 0.85f), r * 0.28f * scale, Offset(c.x - r * 0.12f, c.y - r * 0.12f))
    }
}
