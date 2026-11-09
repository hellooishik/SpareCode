package com.sparecode.app.ui.intro

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.sparecode.app.R
import com.sparecode.app.ui.components.StatusBarIcons
import com.sparecode.app.ui.theme.Tangerine
import com.sparecode.app.ui.theme.VioletNight
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val Name = "SpareCode"

/** Launch screen: the SpareCode logo and name animate in, then the app opens. */
@Composable
fun IntroScreen(onFinished: () -> Unit) {
    val finish by rememberUpdatedState(onFinished)
    StatusBarIcons(onDark = true)
    LaunchedEffect(Unit) {
        delay(2_200)
        finish()
    }
    Box(Modifier.fillMaxSize().background(VioletNight)) {
        LogoReveal(Modifier.align(Alignment.Center))
    }
}

@Composable
private fun LogoReveal(modifier: Modifier) {
    val logo = remember { Animatable(0f) }
    val glow = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        launch { glow.animateTo(1f, tween(700)) }
        logo.animateTo(1f, spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessLow))
    }
    Box(modifier, contentAlignment = Alignment.Center) {
        Box(
            Modifier.size(320.dp).graphicsLayer { alpha = glow.value; scaleX = 0.6f + glow.value * 0.4f; scaleY = scaleX }
                .background(Brush.radialGradient(listOf(Color(0xFF6E52FF).copy(alpha = 0.55f), Color.Transparent))),
        )
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(
                Modifier.size(104.dp)
                    .graphicsLayer { scaleX = logo.value; scaleY = logo.value; alpha = logo.value.coerceIn(0f, 1f); rotationZ = (1f - logo.value) * -20f }
                    .background(Brush.linearGradient(listOf(Color(0xFF6E52FF), Color(0xFF3A22C4))), RoundedCornerShape(30.dp)),
                contentAlignment = Alignment.Center,
            ) { Icon(painterResource(R.drawable.ic_launcher_foreground), null, tint = Color.Unspecified, modifier = Modifier.size(120.dp)) }
            Spacer(Modifier.height(22.dp))
            Row(horizontalArrangement = Arrangement.Center) {
                Name.forEachIndexed { i, c -> RevealLetter(c, i) }
            }
            Spacer(Modifier.height(8.dp))
            var tagline by remember { mutableStateOf(false) }
            LaunchedEffect(Unit) { delay(650); tagline = true }
            AnimatedVisibility(tagline, enter = fadeIn(tween(500)) + slideInVertically(tween(500)) { it / 2 }) {
                Text("Unused coupons, new owners", style = MaterialTheme.typography.titleMedium, color = Color.White.copy(alpha = 0.8f))
            }
        }
    }
}

/** One letter of the name, rising in shortly after the previous one. "Code" is in tangerine. */
@Composable
private fun RevealLetter(c: Char, index: Int) {
    val p = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        delay(200L + index * 45L)
        p.animateTo(1f, spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMediumLow))
    }
    Text(
        c.toString(),
        style = MaterialTheme.typography.displaySmall,
        color = if (index >= 5) Tangerine else Color.White,
        modifier = Modifier.graphicsLayer {
            alpha = p.value.coerceIn(0f, 1f)
            translationY = (1f - p.value) * 40.dp.toPx()
        },
    )
}
