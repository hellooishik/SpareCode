package com.sparecode.app.ui.reels

import com.sparecode.app.ui.components.reducedMotion
import android.content.Intent
import androidx.annotation.RawRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sparecode.app.R
import com.sparecode.app.data.Listing
import com.sparecode.app.ui.MarketViewModel
import com.sparecode.app.ui.components.BrandLogo
import com.sparecode.app.ui.components.EmptyState
import com.sparecode.app.ui.components.OfficialBadge
import com.sparecode.app.ui.components.PrimaryButton
import com.sparecode.app.ui.components.PulsingDot
import com.sparecode.app.ui.components.StatusBarIcons
import com.sparecode.app.ui.components.LoopingVideo
import com.sparecode.app.ui.components.VerifiedBadge
import com.sparecode.app.ui.components.brandColor
import com.sparecode.app.ui.components.rememberCountdown
import com.sparecode.app.ui.formatPrice
import com.sparecode.app.ui.theme.Tangerine
import kotlinx.coroutines.launch

@RawRes
fun reelVideoFor(category: String): Int = when (category) {
    "Food" -> R.raw.reel_food
    "Shopping" -> R.raw.reel_shopping
    "Travel" -> R.raw.reel_travel
    "Entertainment" -> R.raw.reel_entertainment
    else -> R.raw.reel_deals
}

/** Full-screen vertical feed: a motion video per category with the live voucher on top. */
@Composable
fun ReelsScreen(vm: MarketViewModel, startId: String?, onOpenListing: (String) -> Unit, onBack: () -> Unit) {
    val loaded by vm.listings.collectAsStateWithLifecycle()
    StatusBarIcons(onDark = true)
    val reels = loaded ?: return Box(Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
        CircularProgressIndicator(color = Color.White)
    }
    // Keep the order stable while watching, even if new listings arrive.
    val items = remember(reels.isEmpty()) { reels.take(20) }
    if (items.isEmpty()) {
        Box(Modifier.fillMaxSize()) { EmptyState(Icons.Filled.Favorite, "No reels yet", "New deals show up here as reels.") }
        return
    }
    val start = items.indexOfFirst { it.id == startId }.coerceAtLeast(0)
    val pager = rememberPagerState(initialPage = start) { items.size }
    val liked = rememberSaveable(saver = LikedSaver, init = { mutableStateListOf<String>() })

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        VerticalPager(pager, beyondViewportPageCount = 0, key = { items[it].id }) { page ->
            Reel(
                listing = items[page],
                current = pager.settledPage == page,
                liked = items[page].id in liked,
                onLike = { id -> if (id in liked) liked.remove(id) else liked.add(id) },
                onBuy = { onOpenListing(items[page].id) },
                showSwipeHint = page == start && page < items.lastIndex,
            )
        }
        Row(
            Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = Color.White) }
            Text("Deal reels", style = MaterialTheme.typography.titleLarge, color = Color.White, modifier = Modifier.weight(1f))
            Text(
                "${pager.currentPage + 1}/${items.size}", style = MaterialTheme.typography.labelLarge,
                color = Color.White.copy(alpha = 0.8f), modifier = Modifier.padding(end = 12.dp),
            )
        }
    }
}

@Composable
private fun Reel(
    listing: Listing,
    current: Boolean,
    liked: Boolean,
    onLike: (String) -> Unit,
    onBuy: () -> Unit,
    showSwipeHint: Boolean,
) {
    val tint = brandColor(listing.brandColor, MaterialTheme.colorScheme.primary)
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val burst = remember { Animatable(0f) }
    var shownOnce by remember { mutableStateOf(false) }
    LaunchedEffect(current) { if (current) shownOnce = true }

    fun like() {
        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        if (!liked) onLike(listing.id)
        scope.launch {
            burst.snapTo(0f)
            burst.animateTo(1f, tween(700))
            burst.snapTo(0f)
        }
    }

    Box(
        Modifier.fillMaxSize()
            .background(Brush.verticalGradient(listOf(tint.copy(alpha = 0.6f), Color.Black)))
            .pointerInput(listing.id, liked) { detectTapGestures(onDoubleTap = { like() }) },
    ) {
        LoopingVideo(reelVideoFor(listing.category), Modifier.fillMaxSize(), playing = current)
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.35f), 0.25f to Color.Transparent, 0.55f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.85f)),
            ),
        )

        // Double-tap heart that pops and floats away.
        if (burst.value > 0f) {
            val p = burst.value
            Icon(
                Icons.Filled.Favorite, null, tint = Color.White,
                modifier = Modifier.align(Alignment.Center).size(120.dp).graphicsLayer {
                    val s = if (p < 0.3f) p / 0.3f * 1.2f else 1.2f - (p - 0.3f) * 0.3f
                    scaleX = s; scaleY = s
                    alpha = if (p < 0.7f) 1f else (1f - p) / 0.3f
                    translationY = -p * 80f
                },
            )
        }

        Column(
            Modifier.align(Alignment.CenterEnd).padding(end = 12.dp, bottom = 120.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            LikeButton(liked) { if (liked) onLike(listing.id) else like() }
            ShareButton(listing)
        }

        AnimatedVisibility(
            visible = shownOnce,
            enter = slideInVertically(spring(dampingRatio = Spring.DampingRatioLowBouncy, stiffness = Spring.StiffnessLow)) { it / 3 } + fadeIn(tween(400)),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.BottomStart),
        ) {
            ReelInfo(listing, onBuy, showSwipeHint)
        }
    }
}

@Composable
private fun ReelInfo(listing: Listing, onBuy: () -> Unit, showSwipeHint: Boolean) {
    val countdown = rememberCountdown(listing.expiresAt.toDate().time)
    Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(start = 20.dp, end = 76.dp, bottom = 24.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BrandLogo(listing.brandName, listing.brandLogoUrl, listing.brandColor, 40.dp)
            Spacer(Modifier.width(10.dp))
            Text(listing.brandName, style = MaterialTheme.typography.titleMedium, color = Color.White)
            Spacer(Modifier.width(8.dp))
            if (listing.official) OfficialBadge() else if (listing.verified) VerifiedBadge()
        }
        Spacer(Modifier.height(12.dp))
        Text(listing.title, style = MaterialTheme.typography.headlineMedium, color = Color.White)
        Spacer(Modifier.height(10.dp))
        Row(
            Modifier.clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.15f)).padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PulsingDot(Tangerine, 6.dp)
            Spacer(Modifier.width(4.dp))
            Text("Expires in $countdown", style = MaterialTheme.typography.labelLarge, color = Color.White)
        }
        Spacer(Modifier.height(16.dp))
        PrimaryButton("Buy for ${formatPrice(listing.price)}", onClick = onBuy, containerColor = Tangerine)
        if (showSwipeHint) SwipeHint()
    }
}

@Composable
private fun SwipeHint() {
    val still = reducedMotion()
    val y by rememberInfiniteTransition(label = "hint").animateFloat(
        0f, -10f, infiniteRepeatable(tween(700), RepeatMode.Reverse), label = "hintY",
    )
    Row(
        Modifier.fillMaxWidth().padding(top = 12.dp).graphicsLayer { translationY = if (still) 0f else y },
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Filled.KeyboardArrowUp, null, tint = Color.White.copy(alpha = 0.8f))
        Text("Swipe up for more deals", style = MaterialTheme.typography.labelMedium, color = Color.White.copy(alpha = 0.8f))
    }
}

@Composable
private fun LikeButton(liked: Boolean, onClick: () -> Unit) {
    val scale = remember { Animatable(1f) }
    LaunchedEffect(liked) {
        if (liked) {
            scale.snapTo(0.6f)
            scale.animateTo(1f, spring(dampingRatio = Spring.DampingRatioHighBouncy, stiffness = Spring.StiffnessMedium))
        }
    }
    ReelAction(
        if (liked) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
        if (liked) "Liked" else "Like",
        if (liked) Color(0xFFFF4D6D) else Color.White,
        Modifier.graphicsLayer { scaleX = scale.value; scaleY = scale.value },
        onClick,
    )
}

@Composable
private fun ShareButton(listing: Listing) {
    val context = LocalContext.current
    ReelAction(Icons.Filled.Share, "Share", Color.White) {
        val text = "${listing.brandName}: ${listing.title} for just ${formatPrice(listing.price)} on SpareCode"
        context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), null))
    }
}

@Composable
private fun ReelAction(icon: ImageVector, label: String, tint: Color, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier.size(48.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.3f)).clickable(onClick = onClick),
            contentAlignment = Alignment.Center,
        ) { Icon(icon, label, tint = tint, modifier = modifier.size(26.dp)) }
        Spacer(Modifier.height(4.dp))
        Text(label, style = MaterialTheme.typography.labelSmall, color = Color.White)
    }
}

private val LikedSaver = listSaver<SnapshotStateList<String>, String>(
    save = { it.toList() },
    restore = { mutableStateListOf(*it.toTypedArray()) },
)
