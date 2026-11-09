package com.sparecode.app.ui.home

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.sparecode.app.ui.components.AiOrb
import com.sparecode.app.ui.components.CategoryIcon
import com.sparecode.app.ui.components.pressScale
import com.sparecode.app.ui.formatPrice
import kotlinx.coroutines.delay
import kotlin.math.absoluteValue
import kotlin.math.sin

/** What tapping a banner does. */
sealed interface BannerAction {
    data class Search(val query: String) : BannerAction
    data object Sell : BannerAction
    data object Ai : BannerAction
}

private data class Banner(
    val eyebrow: String,
    val title: String,
    val subtitle: String,
    val cta: String,
    val colors: List<Color>,
    /** A category icon to feature, or null for the SpareCode AI orb. */
    val icon: String?,
    val action: BannerAction,
)

/** Six promotion banners. Counts and prices come from live listings, so claims stay true. */
private fun banners(stats: Map<String, CategoryStat>): List<Banner> {
    fun line(category: String, fallback: String): String {
        val s = stats[category] ?: return fallback
        return if (s.count == 0) fallback else "${s.count} deals" + (s.fromPrice?.let { " from ${formatPrice(it)}" } ?: "")
    }
    return listOf(
        Banner(
            "FOOD FEST", "Eat more,\npay less", line("Food", "Swiggy, Zomato & more"), "Grab a deal",
            listOf(Color(0xFFFF7A45), Color(0xFFE5484D)), "Food", BannerAction.Search("food"),
        ),
        Banner(
            "TRAVEL", "Fly for less\nthis season", line("Travel", "Flights, cabs & hotels"), "Explore trips",
            listOf(Color(0xFF2874F0), Color(0xFF14286B)), "Travel", BannerAction.Search("flights"),
        ),
        Banner(
            "MOVIE NIGHTS", "Tickets & OTT\nfor less", line("Entertainment", "Movies, shows & events"), "See offers",
            listOf(Color(0xFFF84464), Color(0xFF6B1F7A)), "Entertainment", BannerAction.Search("movie tickets"),
        ),
        Banner(
            "GADGETS", "Upgrade your\ntech for less", line("Electronics", "Phones, laptops & audio"), "Shop gadgets",
            listOf(Color(0xFF14B88A), Color(0xFF0B5A4A)), "Electronics", BannerAction.Search("electronics"),
        ),
        Banner(
            "SELL ON SPARECODE", "Unused coupon?\nTurn it into cash", "List it in 2 minutes, get paid by UPI", "Start selling",
            listOf(Color(0xFF5B3DF5), Color(0xFFFF7A45)), "Shopping", BannerAction.Sell,
        ),
        Banner(
            "NEW · SPARECODE AI", "Just say what\nyou want", "\"pizza under ₹100\", \"flights\", \"Swiggy\"", "Ask AI",
            listOf(Color(0xFF2A1F66), Color(0xFF5B3DF5)), null, BannerAction.Ai,
        ),
    )
}

/** Auto-sliding banner carousel shown at the top of home. */
@Composable
fun PromoBanners(stats: Map<String, CategoryStat>, onAction: (BannerAction) -> Unit) {
    val items = remember(stats) { banners(stats) }
    val pager = rememberPagerState { items.size }
    val dragged by pager.interactionSource.collectIsDraggedAsState()
    LaunchedEffect(dragged) {
        if (dragged) return@LaunchedEffect
        while (true) {
            delay(4000)
            pager.animateScrollToPage((pager.currentPage + 1) % items.size, animationSpec = tween(650))
        }
    }
    Column {
        HorizontalPager(pager, contentPadding = PaddingValues(horizontal = 16.dp), pageSpacing = 10.dp) { page ->
            val offset = (pager.currentPage - page) + pager.currentPageOffsetFraction
            BannerCard(items[page], parallax = offset) { onAction(items[page].action) }
        }
        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
            items.indices.forEach { i ->
                val selected = i == pager.currentPage
                val width by animateDpAsState(if (selected) 18.dp else 6.dp, label = "bannerDot")
                val color by animateColorAsState(
                    if (selected) items[i].colors.first() else MaterialTheme.colorScheme.outline, label = "bannerDotColor",
                )
                Box(Modifier.padding(horizontal = 3.dp).height(6.dp).width(width).clip(CircleShape).background(color))
            }
        }
    }
}

@Composable
private fun BannerCard(banner: Banner, parallax: Float, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    // Decoration is drawn at rest; motion on home is kept to the header and one accent.
    val t = 0f
    Box(
        Modifier.fillMaxWidth().aspectRatio(2.1f).pressScale(interaction, 0.97f)
            .clip(MaterialTheme.shapes.extraLarge)
            .background(Brush.linearGradient(banner.colors))
            .clickable(interaction, indication = null, onClick = onClick),
    ) {
        // Decoration: big soft circles, floating mini coupons and a dotted arc.
        Canvas(Modifier.fillMaxWidth().fillMaxHeight()) {
            val w = size.width
            val h = size.height
            drawCircle(Color.White.copy(alpha = 0.10f), h * 0.9f, Offset(w * 0.86f, h * 0.5f))
            drawCircle(Color.White.copy(alpha = 0.07f), h * 0.55f, Offset(w * 0.62f, h * 1.05f))
            val bob = sin(t * 2 * Math.PI.toFloat()) * h * 0.04f
            listOf(Triple(0.58f, 0.18f, -14f), Triple(0.95f, 0.82f, 18f), Triple(0.70f, 0.78f, -8f)).forEachIndexed { i, (x, y, a) ->
                rotate(a + bob, Offset(w * x, h * y)) {
                    drawRoundRect(
                        Color.White.copy(alpha = 0.16f),
                        Offset(w * x - h * 0.13f, h * y - h * 0.07f + if (i % 2 == 0) bob else -bob),
                        Size(h * 0.26f, h * 0.14f), CornerRadius(h * 0.03f),
                    )
                }
            }
        }
        // Featured icon, drifting slightly against the swipe for depth.
        Box(
            Modifier.align(Alignment.CenterEnd).padding(end = 22.dp)
                .graphicsLayer { translationX = parallax.absoluteValue.coerceAtMost(1f) * 60f * if (parallax < 0) -1 else 1 }
                .size(88.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.18f)),
            contentAlignment = Alignment.Center,
        ) {
            if (banner.icon != null) CategoryIcon(banner.icon, size = 52.dp, color = Color.White, animate = false)
            else AiOrb(70.dp)
        }
        Column(
            Modifier.align(Alignment.CenterStart).padding(start = 20.dp, end = 118.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(banner.eyebrow, style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.85f))
            Text(banner.title, style = MaterialTheme.typography.titleLarge, color = Color.White, fontWeight = FontWeight.ExtraBold, maxLines = 2)
            Text(banner.subtitle, style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.9f), maxLines = 1)
            Spacer(Modifier.height(4.dp))
            Text(
                "${banner.cta}  →", style = MaterialTheme.typography.labelLarge, color = banner.colors.first(),
                modifier = Modifier.clip(RoundedCornerShape(50)).background(Color.White).padding(horizontal = 12.dp, vertical = 6.dp),
            )
        }
    }
}
