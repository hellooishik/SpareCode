package com.sparecode.app.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import android.content.Context
import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import java.util.concurrent.TimeUnit

/**
 * Overrides the system reduced-motion check (e.g. in previews or tests). Null means "ask the system".
 */
val LocalReducedMotion = compositionLocalOf<Boolean?> { null }

/** True when the user turned animations off (Developer options or Accessibility > Remove animations). */
fun isAnimationDisabled(context: Context): Boolean =
    runCatching {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    }.getOrDefault(false)

/** Whether decorative and entrance motion should be skipped. Read once per composition host. */
@Composable
fun reducedMotion(): Boolean {
    LocalReducedMotion.current?.let { return it }
    val context = LocalContext.current
    return remember(context) { isAnimationDisabled(context) }
}

/** Shrinks slightly while pressed, like modern app cards. Pass the same source to the clickable. */
fun Modifier.pressScale(interaction: MutableInteractionSource, pressed: Float = 0.96f): Modifier = composed {
    val isPressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        if (isPressed) pressed else 1f,
        spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
        label = "pressScale",
    )
    graphicsLayer { scaleX = scale; scaleY = scale }
}

/** Fades and slides content up the first time it appears, delayed by [index] for a staggered list. */
fun Modifier.enterUp(index: Int = 0, distance: Dp = 24.dp, stepMillis: Int = 60): Modifier = composed {
    if (reducedMotion()) return@composed Modifier
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        delay((index.coerceAtMost(8) * stepMillis).toLong())
        progress.animateTo(1f, tween(450, easing = FastOutSlowInEasing))
    }
    graphicsLayer {
        alpha = progress.value
        translationY = (1f - progress.value) * distance.toPx()
    }
}

/** Moving highlight for skeleton placeholders while content loads. */
fun Modifier.shimmer(): Modifier = composed {
    val base = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)
    val highlight = MaterialTheme.colorScheme.surface
    if (reducedMotion()) return@composed drawWithContent { drawRect(base) }
    val x by rememberInfiniteTransition(label = "shimmer").animateFloat(
        -1f, 2f, infiniteRepeatable(tween(1300, easing = LinearEasing)), label = "shimmerX",
    )
    drawWithContent {
        val w = size.width
        drawRect(
            Brush.linearGradient(
                listOf(base, highlight, base),
                start = Offset(w * x - w / 2, 0f),
                end = Offset(w * x + w / 2, size.height),
            ),
        )
    }
}

@Composable
fun PulsingDot(color: Color, size: Dp = 8.dp, animated: Boolean = true) {
    if (!animated || reducedMotion()) {
        Box(Modifier.size(size * 2.4f), contentAlignment = Alignment.Center) {
            Box(Modifier.size(size).clip(CircleShape).background(color))
        }
        return
    }
    val pulse by rememberInfiniteTransition(label = "pulse").animateFloat(
        1f, 2.4f, infiniteRepeatable(tween(1100, easing = FastOutSlowInEasing), RepeatMode.Restart), label = "pulseScale",
    )
    Box(Modifier.size(size * 2.4f), contentAlignment = Alignment.Center) {
        Box(
            Modifier.size(size).graphicsLayer { scaleX = pulse; scaleY = pulse; alpha = (2.4f - pulse) / 1.4f }
                .clip(CircleShape).background(color.copy(alpha = 0.5f)),
        )
        Box(Modifier.size(size).clip(CircleShape).background(color))
    }
}

/** Live "2d 04:12:09" countdown to [endMillis], ticking every second. */
@Composable
fun rememberCountdown(endMillis: Long): String {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(endMillis) {
        while (now < endMillis) {
            delay(1000)
            now = System.currentTimeMillis()
        }
    }
    val left = (endMillis - now).coerceAtLeast(0)
    val days = TimeUnit.MILLISECONDS.toDays(left)
    val h = TimeUnit.MILLISECONDS.toHours(left) % 24
    val m = TimeUnit.MILLISECONDS.toMinutes(left) % 60
    val s = TimeUnit.MILLISECONDS.toSeconds(left) % 60
    return if (days > 0) "%dd %02d:%02d:%02d".format(days, h, m, s) else "%02d:%02d:%02d".format(h, m, s)
}

/** Number that counts up from 0 when first shown. */
@Composable
fun CountUpText(value: Long, style: TextStyle, color: Color = Color.Unspecified, prefix: String = "", modifier: Modifier = Modifier) {
    val reduced = reducedMotion()
    val anim = remember { Animatable(if (reduced) value.toFloat() else 0f) }
    LaunchedEffect(value) { if (reduced) anim.snapTo(value.toFloat()) else anim.animateTo(value.toFloat(), tween(900, easing = FastOutSlowInEasing)) }
    Text("$prefix${anim.value.toLong()}", style = style, color = color, modifier = modifier)
}

/** Cycles random characters before settling on [text], for a satisfying code reveal. */
@Composable
fun scrambledText(text: String?, durationMillis: Long = 900): String {
    val chars = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
    if (reducedMotion()) return text ?: "••••••"
    val shown by produceState(initialValue = text?.map { chars.random() }?.joinToString("") ?: "••••••", text) {
        if (text == null) return@produceState
        val start = System.currentTimeMillis()
        while (true) {
            val p = ((System.currentTimeMillis() - start).toFloat() / durationMillis).coerceAtMost(1f)
            val settled = (p * text.length).toInt()
            value = text.mapIndexed { i, c -> if (i < settled || !c.isLetterOrDigit()) c else chars.random() }.joinToString("")
            if (p >= 1f) break
            delay(40)
        }
    }
    return shown
}

/** Slowly drifting angle, for animated gradients. */
@Composable
fun rememberDrift(periodMillis: Int = 8000): Float {
    if (reducedMotion()) return 0f
    val t by rememberInfiniteTransition(label = "drift").animateFloat(
        0f, 1f, infiniteRepeatable(tween(periodMillis, easing = LinearEasing)), label = "driftT",
    )
    return t
}

/** One-shot flag that flips true after [delayMillis], for timed entrances. */
@Composable
fun rememberAppeared(delayMillis: Long = 0): Boolean {
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { delay(delayMillis); shown = true }
    return shown
}
