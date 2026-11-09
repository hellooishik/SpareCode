package com.sparecode.app.ui.home

import com.sparecode.app.ui.theme.VioletNight
import com.sparecode.app.ui.components.reducedMotion
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.sparecode.app.data.Brand
import com.sparecode.app.data.Listing
import com.sparecode.app.ui.components.BrandLogo
import com.sparecode.app.ui.components.CategoryIcon
import com.sparecode.app.ui.components.OfficialBadge
import com.sparecode.app.ui.components.PulsingDot
import com.sparecode.app.ui.components.VerifiedBadge
import com.sparecode.app.ui.components.brandColor
import com.sparecode.app.ui.components.categoryColor
import com.sparecode.app.ui.components.enterUp
import com.sparecode.app.ui.components.pressScale
import com.sparecode.app.ui.components.rememberCountdown
import com.sparecode.app.ui.formatPrice
import com.sparecode.app.ui.theme.Mint
import com.sparecode.app.ui.theme.Tangerine
import kotlinx.coroutines.delay
import kotlin.math.absoluteValue
import kotlin.math.cos
import kotlin.math.sin

/** Animated "aurora": soft glowing blobs drifting over the hero gradient. */
@Composable
fun BoxScope.AuroraGlow() {
    val reduced = reducedMotion()
    val drift by rememberInfiniteTransition(label = "aurora").animateFloat(
        0f, (2 * Math.PI).toFloat(), infiniteRepeatable(tween(14000, easing = LinearEasing)), label = "auroraT",
    )
    val t = if (reduced) 0f else drift
    Canvas(Modifier.matchParentSize()) {
        val w = size.width
        val h = size.height
        fun blob(color: Color, cx: Float, cy: Float, r: Float) =
            drawCircle(Brush.radialGradient(listOf(color, Color.Transparent), Offset(cx, cy), r), r, Offset(cx, cy))
        blob(Tangerine.copy(alpha = 0.45f), w * (0.85f + 0.12f * cos(t)), h * (0.15f + 0.1f * sin(t * 2)), w * 0.45f)
        blob(Mint.copy(alpha = 0.28f), w * (0.1f + 0.1f * sin(t)), h * (0.75f + 0.1f * cos(t)), w * 0.5f)
        blob(Color(0xFFFF3F6C).copy(alpha = 0.25f), w * (0.5f + 0.25f * cos(t + 2f)), h * (0.5f + 0.2f * sin(t + 1f)), w * 0.35f)
    }
}

/** Big swipeable "Deal of the day" cards that advance on their own until the user takes over. */
@Composable
fun FeaturedCarousel(deals: List<Listing>, onOpen: (String) -> Unit) {
    if (deals.isEmpty()) return
    val pager = rememberPagerState { deals.size }
    val dragged by pager.interactionSource.collectIsDraggedAsState()
    LaunchedEffect(dragged, deals.size) {
        if (dragged) return@LaunchedEffect
        while (true) {
            delay(4500)
            pager.animateScrollToPage((pager.currentPage + 1) % deals.size, animationSpec = tween(700))
        }
    }
    Column {
        HorizontalPager(
            pager,
            contentPadding = PaddingValues(horizontal = 28.dp),
            pageSpacing = 12.dp,
            key = { deals[it].id },
        ) { page ->
            val offset = ((pager.currentPage - page) + pager.currentPageOffsetFraction).absoluteValue.coerceIn(0f, 1f)
            FeaturedCard(
                deals[page],
                Modifier.graphicsLayer {
                    // Neighbours shrink and fade, giving depth as you swipe.
                    val s = lerp(0.88f, 1f, 1f - offset)
                    scaleX = s; scaleY = s
                    alpha = lerp(0.6f, 1f, 1f - offset)
                },
            ) { onOpen(deals[page].id) }
        }
        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
            deals.indices.forEach { i ->
                val selected = i == pager.currentPage
                val width by animateDpAsState(if (selected) 22.dp else 7.dp, label = "dotWidth")
                val color by animateColorAsState(
                    if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline, label = "dotColor",
                )
                Box(Modifier.padding(horizontal = 3.dp).height(7.dp).width(width).clip(CircleShape).background(color))
            }
        }
    }
}

@Composable
private fun FeaturedCard(listing: Listing, modifier: Modifier, onClick: () -> Unit) {
    val tint = brandColor(listing.brandColor, MaterialTheme.colorScheme.primary)
    val countdown = rememberCountdown(listing.expiresAt.toDate().time)
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier.fillMaxWidth().height(210.dp).pressScale(interaction).clip(MaterialTheme.shapes.extraLarge)
            .background(Brush.linearGradient(listOf(tint, tint.copy(alpha = 0.75f), VioletNight)))
            .clickable(interaction, indication = null, onClick = onClick),
    ) {
        // Big faint coupon-ticket notches give it a voucher feel.
        Box(Modifier.align(Alignment.CenterStart).padding(start = 0.dp).size(28.dp).graphicsLayer { translationX = -size.width / 2 }
            .clip(CircleShape).background(MaterialTheme.colorScheme.background))
        Box(Modifier.align(Alignment.CenterEnd).size(28.dp).graphicsLayer { translationX = size.width / 2 }
            .clip(CircleShape).background(MaterialTheme.colorScheme.background))
        Canvas(Modifier.matchParentSize()) {
            drawCircle(Color.White.copy(alpha = 0.08f), size.height * 0.9f, Offset(size.width * 0.95f, size.height * 0.05f))
            drawCircle(Color.White.copy(alpha = 0.06f), size.height * 0.5f, Offset(size.width * 0.8f, size.height * 1.05f))
        }
        Column(Modifier.fillMaxSize().padding(20.dp), verticalArrangement = Arrangement.SpaceBetween) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                BrandLogo(listing.brandName, listing.brandLogoUrl, listing.brandColor, 44.dp)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text("DEAL OF THE DAY", style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.8f))
                    Text(listing.brandName, style = MaterialTheme.typography.titleMedium, color = Color.White)
                }
                if (listing.official) OfficialBadge() else if (listing.verified) VerifiedBadge()
            }
            Text(
                listing.title, style = MaterialTheme.typography.headlineSmall, color = Color.White,
                maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    formatPrice(listing.price), style = MaterialTheme.typography.titleLarge, color = tint,
                    modifier = Modifier.clip(RoundedCornerShape(50)).background(Color.White).padding(horizontal = 14.dp, vertical = 4.dp),
                )
                Spacer(Modifier.width(10.dp))
                PulsingDot(Color.White, 5.dp, animated = false)
                Text(" $countdown", style = MaterialTheme.typography.labelLarge, color = Color.White, modifier = Modifier.weight(1f))
                Box(
                    Modifier.size(40.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.2f)),
                    contentAlignment = Alignment.Center,
                ) { Icon(Icons.AutoMirrored.Filled.ArrowForward, "Open deal", tint = Color.White) }
            }
        }
    }
}

/** What a category tile shows: how many deals, the cheapest, a few brand logos and how many end soon. */
data class CategoryStat(
    val count: Int = 0,
    val fromPrice: Long? = null,
    val logos: List<Listing> = emptyList(),
    val endingSoon: Int = 0,
)

fun categoryStats(listings: List<Listing>, endingWindowMillis: Long): Map<String, CategoryStat> {
    val now = System.currentTimeMillis()
    return listings.groupBy { it.category }.mapValues { (_, items) ->
        CategoryStat(
            count = items.size,
            fromPrice = items.minOfOrNull { it.price },
            logos = items.distinctBy { it.brandName }.sortedByDescending { b -> items.count { it.brandName == b.brandName } }.take(3),
            endingSoon = items.count { it.expiresAt.toDate().time - now < endingWindowMillis },
        )
    }
}

/** Bento grid of categories: one tall tile, two stacked, then a row of three. */
@Composable
fun CategoryBento(stats: Map<String, CategoryStat>, onPick: (String) -> Unit) {
    // Static light sweep; the home screen keeps motion to the header and the "Ending soon" dot.
    val sheen = 0.35f
    Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(Modifier.height(232.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            BentoTile("Food", stats["Food"], 54.dp, large = true, sheen, Modifier.weight(1.1f).fillMaxHeight().enterUp(0), onPick)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                BentoTile("Shopping", stats["Shopping"], 30.dp, large = false, sheen, Modifier.weight(1f).fillMaxWidth().enterUp(1), onPick)
                BentoTile("Travel", stats["Travel"], 30.dp, large = false, sheen, Modifier.weight(1f).fillMaxWidth().enterUp(2), onPick)
            }
        }
        Row(Modifier.height(120.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            listOf("Entertainment", "Electronics", "Other").forEachIndexed { i, c ->
                BentoTile(c, stats[c], 26.dp, large = false, sheen, Modifier.weight(1f).fillMaxHeight().enterUp(3 + i), onPick, compact = true)
            }
        }
    }
}

@Composable
private fun BentoTile(
    category: String,
    stat: CategoryStat?,
    iconSize: Dp,
    large: Boolean,
    sheen: Float,
    modifier: Modifier,
    onPick: (String) -> Unit,
    compact: Boolean = false,
) {
    val color = categoryColor(category)
    val interaction = remember { MutableInteractionSource() }
    val s = stat ?: CategoryStat()
    Box(
        modifier.pressScale(interaction, 0.95f).clip(MaterialTheme.shapes.extraLarge)
            .background(Brush.linearGradient(listOf(color, color.copy(alpha = 0.72f), VioletNight.copy(alpha = 0.55f))))
            .clickable(interaction, indication = null) { onPick(category) }
            .padding(if (compact) 12.dp else 14.dp),
    ) {
        Canvas(Modifier.matchParentSize()) {
            // Soft circles and a light sweep across the tile.
            drawCircle(Color.White.copy(alpha = 0.12f), size.minDimension * 0.7f, Offset(size.width, 0f))
            drawCircle(Color.White.copy(alpha = 0.06f), size.minDimension * 0.5f, Offset(0f, size.height))
            val x = size.width * sheen
            drawRect(
                Brush.linearGradient(
                    listOf(Color.Transparent, Color.White.copy(alpha = 0.16f), Color.Transparent),
                    start = Offset(x - size.width * 0.3f, 0f), end = Offset(x + size.width * 0.3f, size.height),
                ),
            )
        }
        Row(Modifier.align(Alignment.TopStart).fillMaxWidth(), verticalAlignment = Alignment.Top) {
            Box(
                Modifier.size(iconSize + 14.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.22f)),
                contentAlignment = Alignment.Center,
            ) { CategoryIcon(category, size = iconSize, color = Color.White, animate = false) }
            Spacer(Modifier.weight(1f))
            if (s.endingSoon > 0 && !compact) {
                Text(
                    "${s.endingSoon} ending", style = MaterialTheme.typography.labelSmall, color = Color.White,
                    modifier = Modifier.clip(RoundedCornerShape(50)).background(Tangerine).padding(horizontal = 8.dp, vertical = 3.dp),
                )
            }
        }
        Column(Modifier.align(Alignment.BottomStart).fillMaxWidth()) {
            if (s.logos.isNotEmpty() && !compact) {
                LogoStack(s.logos, if (large) 30.dp else 24.dp)
                Spacer(Modifier.height(if (large) 10.dp else 6.dp))
            }
            Text(
                if (category == "Entertainment") "Movies & fun" else category,
                style = if (large) MaterialTheme.typography.titleLarge else MaterialTheme.typography.titleSmall,
                color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            Text(
                buildString {
                    append("${s.count} deals")
                    if (!compact) s.fromPrice?.let { append(" · from ${formatPrice(it)}") }
                },
                style = MaterialTheme.typography.labelMedium, color = Color.White.copy(alpha = 0.88f), maxLines = 1,
            )
        }
    }
}

/** Overlapping brand logos, like avatars in a group chat. */
@Composable
private fun LogoStack(listings: List<Listing>, size: Dp) {
    Box(Modifier.height(size).width(size + (size * 0.65f) * (listings.size - 1))) {
        listings.forEachIndexed { i, l ->
            Box(
                Modifier.padding(start = size * 0.65f * i).size(size).clip(CircleShape).background(Color.White).padding(1.5.dp),
            ) { BrandLogo(l.brandName, l.brandLogoUrl, l.brandColor, size - 3.dp) }
        }
    }
}

/** Brand logos gliding past continuously; tap one to open the brand. */
@Composable
fun BrandMarquee(brands: List<Brand>, onOpen: (String) -> Unit) {
    if (brands.isEmpty()) return
    Row(
        Modifier.fillMaxWidth().basicMarquee(iterations = Int.MAX_VALUE, velocity = 28.dp, initialDelayMillis = 0, repeatDelayMillis = 0),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        brands.forEach { brand ->
            Row(
                Modifier.clip(RoundedCornerShape(50)).background(MaterialTheme.colorScheme.surface)
                    .clickable { onOpen(brand.id) }.padding(start = 6.dp, end = 14.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BrandLogo(brand.name, brand.logoUrl, brand.color, 30.dp)
                Spacer(Modifier.width(8.dp))
                Text(brand.name, style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

/** Smoothly scrolls the list so item [index] sits at the top. */
internal suspend fun androidx.compose.foundation.lazy.LazyListState.glideTo(index: Int) {
    val target = layoutInfo.visibleItemsInfo.firstOrNull { it.index == index }
    if (target != null) animateScrollBy(target.offset.toFloat(), tween(500)) else animateScrollToItem(index)
}
