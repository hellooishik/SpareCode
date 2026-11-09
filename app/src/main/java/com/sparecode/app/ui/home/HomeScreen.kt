package com.sparecode.app.ui.home

import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.minimumInteractiveComponentSize
import com.sparecode.app.ui.theme.TangerineDeep
import com.sparecode.app.ui.theme.VioletDeep
import com.sparecode.app.ui.theme.VioletBright
import com.sparecode.app.ui.theme.Violet
import com.sparecode.app.ui.theme.Love
import com.sparecode.app.ui.theme.Spacing
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.ui.res.painterResource
import com.sparecode.app.R
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.rememberCoroutineScope
import com.sparecode.app.ui.components.SecondaryButton
import com.sparecode.app.ui.components.StatusBarIcons
import kotlinx.coroutines.launch
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.sparecode.app.data.Brand
import com.sparecode.app.data.Categories
import com.sparecode.app.data.Listing
import com.sparecode.app.data.LocalAppConfig
import com.sparecode.app.ui.MarketViewModel
import com.sparecode.app.ui.UiState
import com.sparecode.app.ui.components.ErrorState
import com.sparecode.app.ui.components.BrandLogo
import com.sparecode.app.ui.components.CountUpText
import com.sparecode.app.ui.components.AiOrb
import com.sparecode.app.ui.components.CategoryIcon
import com.sparecode.app.ui.components.MiniCoupon
import com.sparecode.app.ui.components.categoryColor
import com.sparecode.app.ui.components.EmptyState
import com.sparecode.app.ui.components.PulsingDot
import com.sparecode.app.ui.components.SectionHeader
import com.sparecode.app.ui.components.brandColor
import com.sparecode.app.ui.components.enterUp
import com.sparecode.app.ui.components.pressScale
import com.sparecode.app.ui.components.rememberAppeared
import com.sparecode.app.ui.components.rememberCountdown
import com.sparecode.app.ui.components.rememberDrift
import com.sparecode.app.ui.components.shimmer
import com.sparecode.app.ui.formatPrice
import com.sparecode.app.ui.theme.LocalExtraColors
import com.sparecode.app.ui.theme.Tangerine
import kotlinx.coroutines.delay
import java.util.Calendar
import java.util.concurrent.TimeUnit
import kotlin.math.cos
import kotlin.math.sin


@Composable
fun HomeScreen(
    vm: MarketViewModel,
    onOpenListing: (String) -> Unit,
    onOpenBrand: (String) -> Unit,
    onOpenReels: (String?) -> Unit,
    onOpenProfile: () -> Unit,
    onOpenAi: () -> Unit,
    onSearch: (String) -> Unit,
    onSell: () -> Unit,
) {
    val loaded by vm.listings.collectAsStateWithLifecycle()
    val loadState by vm.listingsState.collectAsStateWithLifecycle()
    val brands by vm.brands.collectAsStateWithLifecycle()
    val profile by vm.profile.collectAsStateWithLifecycle()
    val listings = loaded.orEmpty()
    var category by rememberSaveable { mutableStateOf<String?>(null) }
    var sort by rememberSaveable { mutableStateOf(DealSort.Newest) }
    val shown = listings.filter { category == null || it.category == category }.let { list ->
        when (sort) {
            DealSort.Newest -> list.sortedByDescending { it.createdAt }
            DealSort.Cheapest -> list.sortedBy { it.price }
            DealSort.EndingSoon -> list.sortedBy { it.expiresAt }
            DealSort.Verified -> list.filter { it.verified || it.official }.sortedByDescending { it.createdAt }
        }
    }
    // Show deals a page at a time; resets when the filter or sort changes.
    var visible by rememberSaveable(category, sort) { mutableIntStateOf(PageSize) }
    val now = System.currentTimeMillis()
    val config = LocalAppConfig.current
    val endingWindow = TimeUnit.HOURS.toMillis(config.endingSoonHours)
    val endingSoon = listings.filter { it.expiresAt.toDate().time - now < endingWindow }.sortedBy { it.expiresAt }
    val featured = listings.sortedWith(
        compareByDescending<Listing> { it.official || it.verified }.thenByDescending { it.price },
    ).take(6)
    val stats = categoryStats(listings, endingWindow)
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val showReels = listings.isNotEmpty() && config.reelsEnabled

    // Index of the filter row, so bento taps can glide straight to the deals.
    val filtersIndex = 1 + listOf(
        config.announcement.isNotBlank(), listings.isNotEmpty(), featured.isNotEmpty(), showReels, endingSoon.isNotEmpty(), true, brands.isNotEmpty(),
    ).count { it }
    val showCompact by remember { derivedStateOf { listState.firstVisibleItemIndex > 0 } }
    val pastFilters by remember(filtersIndex) { derivedStateOf { listState.firstVisibleItemIndex > filtersIndex } }
    val showTop by remember { derivedStateOf { listState.firstVisibleItemIndex > 4 } }
    StatusBarIcons(onDark = !showCompact)

    fun pick(c: String?) {
        category = c
        scope.launch { listState.glideTo(filtersIndex) }
    }

    Box(Modifier.fillMaxSize()) {
    LazyColumn(Modifier.fillMaxSize(), state = listState, contentPadding = PaddingValues(bottom = 96.dp)) {
        item(key = "header") {
            Header(vm.displayName, profile?.photoUrl.orEmpty(), listings.size, endingSoon.size, onOpenProfile, onOpenAi)
        }

        (loadState as? UiState.Error)?.let { e ->
            item(key = "error") { ErrorState(e.message, e.retry) }
            return@LazyColumn
        }
        if (loaded == null) {
            item(key = "loading") { LoadingSkeleton() }
            return@LazyColumn
        }

        if (config.announcement.isNotBlank()) {
            item(key = "announcement") { Announcement(config.announcement, config.announcementUrl) }
        }

        if (listings.isNotEmpty()) {
            item(key = "banners") {
                Spacer(Modifier.height(20.dp))
                PromoBanners(stats) { action ->
                    when (action) {
                        is BannerAction.Search -> onSearch(action.query)
                        BannerAction.Sell -> onSell()
                        BannerAction.Ai -> onOpenAi()
                    }
                }
            }
        }

        if (featured.isNotEmpty()) {
            item(key = "featured") {
                SectionHeader("Deal of the day", Modifier.padding(start = 20.dp, end = 20.dp, top = 24.dp, bottom = 12.dp))
                FeaturedCarousel(featured, onOpenListing)
            }
        }

        if (showReels) {
            item(key = "reels") {
                SectionHeader("Deal reels", Modifier.padding(start = 20.dp, end = 20.dp, top = 24.dp, bottom = 12.dp)) {
                    WatchAllChip { onOpenReels(null) }
                }
                LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    itemsIndexed(listings.take(10), key = { _, it -> it.id }) { i, listing ->
                        ReelBubble(listing, Modifier.enterUp(i, distance = 12.dp)) { onOpenReels(listing.id) }
                    }
                }
            }
        }

        if (endingSoon.isNotEmpty()) {
            item(key = "ending") {
                SectionHeader("Ending soon", Modifier.padding(start = 20.dp, end = 20.dp, top = 24.dp, bottom = 12.dp)) {
                    PulsingDot(MaterialTheme.colorScheme.error)
                }
                LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    itemsIndexed(endingSoon, key = { _, it -> it.id }) { i, listing ->
                        EndingSoonCard(listing, Modifier.enterUp(i)) { onOpenListing(listing.id) }
                    }
                }
            }
        }

        item(key = "bento") {
            SectionHeader("Shop by category", Modifier.padding(start = 20.dp, end = 20.dp, top = 24.dp, bottom = 12.dp))
            CategoryBento(stats, onPick = ::pick)
        }

        if (brands.isNotEmpty()) {
            item(key = "brands") {
                SectionHeader("Brands on SpareCode", Modifier.padding(start = 20.dp, end = 20.dp, top = 24.dp, bottom = 12.dp))
                BrandMarquee(brands.filter { it.logoUrl.isNotBlank() }) { onOpenBrand(it) }
            }
        }

        item(key = "filters") {
            CategoryChips(category, ::pick, Modifier.padding(vertical = 20.dp))
            Row(Modifier.padding(horizontal = 20.dp), verticalAlignment = Alignment.Bottom) {
                Text(category?.let { "$it deals" } ?: "Fresh deals", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                AnimatedContent(shown.size, label = "dealCount") { n ->
                    Text("$n deals", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            SortPills(sort, onSort = { sort = it }, Modifier.padding(top = 12.dp, bottom = 14.dp))
        }

        if (shown.isEmpty()) {
            item(key = "empty") {
                Box(Modifier.fillMaxWidth().height(280.dp)) {
                    EmptyState(Icons.Filled.Search, "No coupons here yet", "Try another brand or category, or list one of your own.")
                }
            }
        } else {
            // Two coupons per row: room for brand, title and price at a readable size.
            val rows = shown.take(visible).chunked(2)
            itemsIndexed(rows, key = { _, row -> "row:" + row.joinToString { it.id } }) { i, row ->
                Row(
                    Modifier.animateItem().padding(horizontal = Spacing.lg, vertical = 6.dp).enterUp(i),
                    horizontalArrangement = Arrangement.spacedBy(Spacing.md),
                ) {
                    row.forEach { listing -> MiniCoupon(listing, onClick = { onOpenListing(listing.id) }, modifier = Modifier.weight(1f)) }
                    repeat(2 - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }

        if (shown.size > visible) {
            item(key = "more") {
                SecondaryButton(
                    "Show more deals (${shown.size - visible} left)",
                    onClick = { visible += PageSize },
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
                )
            }
        }

        item(key = "footer") { MadeInIndiaFooter() }
    }

    // Compact bar slides down once the hero scrolls away; shows filters while browsing deals.
    AnimatedVisibility(
        showCompact,
        enter = slideInVertically { -it } + fadeIn(),
        exit = slideOutVertically { -it } + fadeOut(),
    ) {
        CompactBar(vm.displayName, profile?.photoUrl.orEmpty(), pastFilters, category, ::pick, onOpenAi, onOpenProfile)
    }

    AnimatedVisibility(
        showTop,
        enter = scaleIn(spring(dampingRatio = Spring.DampingRatioMediumBouncy)) + fadeIn(),
        exit = scaleOut() + fadeOut(),
        modifier = Modifier.align(Alignment.BottomEnd).navigationBarsPadding().padding(20.dp),
    ) {
        SmallFloatingActionButton(
            onClick = { scope.launch { listState.animateScrollToItem(0) } },
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
            shape = CircleShape,
        ) { Icon(Icons.Filled.KeyboardArrowUp, "Back to top") }
    }
    }
}

private const val PageSize = 30

private enum class DealSort(val label: String) { Newest("Newest"), Cheapest("Lowest price"), EndingSoon("Ending soon"), Verified("Verified") }

/** Sort options as pills; the selected one fills with violet. */
@Composable
private fun SortPills(selected: DealSort, onSort: (DealSort) -> Unit, modifier: Modifier = Modifier) {
    LazyRow(modifier, contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(DealSort.entries) { option ->
            val active = option == selected
            val bg by animateColorAsState(
                if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f),
                tween(250), label = "sortBg",
            )
            val fg by animateColorAsState(
                if (active) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.primary, tween(250), label = "sortFg",
            )
            val interaction = remember { MutableInteractionSource() }
            Text(
                option.label, style = MaterialTheme.typography.labelLarge, color = fg,
                modifier = Modifier.minimumInteractiveComponentSize()
                    .pressScale(interaction, 0.92f).clip(CircleShape).background(bg)
                    .selectable(active, interaction, indication = null, role = Role.RadioButton) { onSort(option) }
                    .padding(horizontal = 14.dp, vertical = 8.dp),
            )
        }
    }
}

/** Sign-off at the very bottom of home. */
@Composable
private fun MadeInIndiaFooter() {
    Column(
        Modifier.fillMaxWidth().padding(top = 40.dp, bottom = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier.size(56.dp).clip(MaterialTheme.shapes.medium)
                .background(Brush.linearGradient(listOf(VioletBright, VioletDeep))),
            contentAlignment = Alignment.Center,
        ) { Icon(painterResource(R.drawable.ic_launcher_foreground), null, tint = Color.Unspecified, modifier = Modifier.size(64.dp)) }
        Spacer(Modifier.height(10.dp))
        Row {
            Text("Spare", style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.onBackground)
            Text("Code", style = MaterialTheme.typography.headlineSmall, color = Tangerine)
        }
        Spacer(Modifier.height(6.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Made with ", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Icon(
                Icons.Filled.Favorite, "love", tint = Love,
                modifier = Modifier.size(16.dp),
            )
            Text(" in India", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun CompactBar(
    name: String,
    photoUrl: String,
    showFilters: Boolean,
    category: String?,
    onPick: (String?) -> Unit,
    onOpenAi: () -> Unit,
    onOpenProfile: () -> Unit,
) {
    Surface(color = MaterialTheme.colorScheme.background.copy(alpha = 0.97f), shadowElevation = 6.dp) {
        Column(Modifier.statusBarsPadding().padding(top = 8.dp, bottom = 8.dp)) {
            Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Row(
                    Modifier.weight(1f).clip(CircleShape).background(MaterialTheme.colorScheme.surface)
                        .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape)
                        .clickable(onClick = onOpenAi).padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    AiOrb(22.dp)
                    Spacer(Modifier.width(8.dp))
                    Text("Ask SpareCode AI", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Spacer(Modifier.width(10.dp))
                Box(
                    Modifier.size(48.dp).clip(CircleShape).clickable(onClickLabel = "Open profile", onClick = onOpenProfile),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        Modifier.size(42.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(name.take(1).uppercase().ifBlank { "S" }, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onPrimary)
                        if (photoUrl.isNotBlank()) AsyncImage(photoUrl, "Profile", contentScale = ContentScale.Crop, modifier = Modifier.size(42.dp))
                    }
                }
            }
            AnimatedVisibility(showFilters) {
                CategoryChips(category, onPick, Modifier.padding(top = 8.dp))
            }
        }
    }
}

@Composable
private fun CategoryChips(category: String?, onPick: (String?) -> Unit, modifier: Modifier = Modifier) {
    LazyRow(modifier, contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        item { CategoryChip("All", category == null) { onPick(null) } }
        items(Categories) { c -> CategoryChip(c, category == c) { onPick(if (category == c) null else c) } }
    }
}

@Composable
private fun Header(name: String, photoUrl: String, liveCount: Int, endingCount: Int, onOpenProfile: () -> Unit, onOpenAi: () -> Unit) {
    val config = LocalAppConfig.current
    val extra = LocalExtraColors.current
    val t = rememberDrift(9000)
    val angle = t * 2 * Math.PI.toFloat()
    // Gradient direction slowly orbits so the header feels alive without being distracting.
    val brush = Brush.linearGradient(
        listOf(extra.heroStart, extra.heroEnd, extra.heroStart.copy(alpha = 0.9f)),
        start = Offset(500f + 500f * cos(angle), 300f * sin(angle)),
        end = Offset(500f - 500f * cos(angle), 600f - 300f * sin(angle)),
    )
    // First example query, shown at rest. Home keeps motion to this header and the "Ending soon" dot.
    val hint = 0

    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(bottomStart = 36.dp, bottomEnd = 36.dp)).background(brush)) {
    AuroraGlow()
    Column(
        Modifier.fillMaxWidth()
            .statusBarsPadding()
            .padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 28.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    "${greeting()}, ${name.substringBefore(' ').ifBlank { "there" }}",
                    style = MaterialTheme.typography.bodyLarge, color = Color.White.copy(alpha = 0.8f),
                    modifier = Modifier.enterUp(0),
                )
                Text(
                    config.homeHeadline, style = MaterialTheme.typography.headlineMedium, color = Color.White,
                    modifier = Modifier.enterUp(1),
                )
            }
            ProfileButton(name, photoUrl, onOpenProfile)
        }
        Spacer(Modifier.height(16.dp))
        AiSearchBar(config.searchHints[hint % config.searchHints.size], onOpenAi, Modifier.enterUp(2))
        Spacer(Modifier.height(14.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.enterUp(3)) {
            Stat(liveCount.toLong(), "live deals")
            if (endingCount > 0) Stat(endingCount.toLong(), "ending soon", accent = true)
        }
    }
    }
}

/** Team announcement from Remote Config, e.g. a festival sale. Opens its link when tapped. */
@Composable
private fun Announcement(text: String, url: String) {
    val uri = LocalUriHandler.current
    Row(
        Modifier.padding(start = 20.dp, end = 20.dp, top = 16.dp).fillMaxWidth().enterUp(0)
            .clip(MaterialTheme.shapes.medium)
            .background(Brush.horizontalGradient(listOf(Tangerine, TangerineDeep)))
            .clickable(enabled = url.isNotBlank()) { runCatching { uri.openUri(url) } }
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PulsingDot(Color.White, 6.dp, animated = false)
        Spacer(Modifier.width(8.dp))
        Text(text, style = MaterialTheme.typography.titleSmall, color = Color.White, modifier = Modifier.weight(1f))
    }
}

/** The only navigation on home: opens the profile, where Buy and Sell live. */
@Composable
private fun ProfileButton(name: String, photoUrl: String, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val scale by animateFloatAsState(
        if (rememberAppeared(300)) 1f else 0f,
        spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessLow), label = "profileBtn",
    )
    Box(
        Modifier.graphicsLayer { scaleX = scale; scaleY = scale }
            .pressScale(interaction, 0.88f)
            .size(48.dp).clip(CircleShape)
            .background(Color.White.copy(alpha = 0.18f))
            .border(2.dp, Color.White.copy(alpha = 0.5f), CircleShape)
            .clickable(interaction, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        if (name.isBlank()) Icon(Icons.Filled.Person, "Profile", tint = Color.White)
        else Text(name.take(1).uppercase(), style = MaterialTheme.typography.titleLarge, color = Color.White)
        if (photoUrl.isNotBlank()) AsyncImage(photoUrl, "Profile", contentScale = ContentScale.Crop, modifier = Modifier.size(48.dp))
    }
}

@Composable
private fun Stat(value: Long, label: String, accent: Boolean = false) {
    Row(
        Modifier.clip(CircleShape).background(Color.White.copy(alpha = 0.14f)).padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (accent) {
            PulsingDot(Tangerine, 6.dp)
            Spacer(Modifier.width(4.dp))
        }
        CountUpText(value, MaterialTheme.typography.labelLarge, Color.White)
        Text(" $label", style = MaterialTheme.typography.labelLarge, color = Color.White.copy(alpha = 0.85f))
    }
}

@Composable
private fun WatchAllChip(onClick: () -> Unit) {
    Row(
        Modifier.minimumInteractiveComponentSize()
            .clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer)
            .clickable(onClickLabel = "Watch all deal reels", role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Filled.PlayArrow, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
        Text("Watch", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onPrimaryContainer)
    }
}

/** Story-style bubble with a slowly spinning gradient ring, like unseen stories. */
@Composable
private fun ReelBubble(listing: Listing, modifier: Modifier, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val tint = brandColor(listing.brandColor, MaterialTheme.colorScheme.primary)
    Column(
        modifier.width(72.dp).pressScale(interaction, 0.9f).clickable(interaction, indication = null, onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(contentAlignment = Alignment.Center) {
            Box(
                Modifier.size(70.dp).clip(CircleShape)
                    .background(Brush.sweepGradient(listOf(Tangerine, MaterialTheme.colorScheme.primary, tint, Tangerine))),
            )
            Box(Modifier.size(64.dp).clip(CircleShape).background(MaterialTheme.colorScheme.background))
            BrandLogo(listing.brandName, listing.brandLogoUrl, listing.brandColor, 58.dp)
        }
        Spacer(Modifier.height(6.dp))
        Text(
            formatPrice(listing.price), style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary, maxLines = 1,
        )
    }
}

@Composable
private fun EndingSoonCard(listing: Listing, modifier: Modifier, onClick: () -> Unit) {
    val countdown = rememberCountdown(listing.expiresAt.toDate().time)
    val tint = brandColor(listing.brandColor, MaterialTheme.colorScheme.primary)
    val interaction = remember { MutableInteractionSource() }
    Surface(
        onClick = onClick,
        interactionSource = interaction,
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = modifier.width(240.dp).pressScale(interaction),
    ) {
        Column(Modifier.background(Brush.verticalGradient(listOf(tint.copy(alpha = 0.14f), Color.Transparent))).padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                BrandLogo(listing.brandName, listing.brandLogoUrl, listing.brandColor, 36.dp)
                Spacer(Modifier.width(10.dp))
                Text(listing.brandName, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f), maxLines = 1)
                Text(formatPrice(listing.price), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
            }
            Spacer(Modifier.height(10.dp))
            Text(listing.title, style = MaterialTheme.typography.bodyMedium, maxLines = 2, minLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.heightIn(min = 40.dp))
            Spacer(Modifier.height(10.dp))
            Row(
                Modifier.clip(CircleShape).background(MaterialTheme.colorScheme.error.copy(alpha = 0.1f))
                    .padding(horizontal = 10.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Ends in ", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.error)
                Text(countdown, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.error)
            }
        }
    }
}

@Composable
private fun CategoryChip(label: String, selected: Boolean, onClick: () -> Unit) {
    val tint = categoryColor(label)
    val container by animateColorAsState(
        if (selected) tint else MaterialTheme.colorScheme.surface, tween(250), label = "chipBg",
    )
    val content by animateColorAsState(
        if (selected) Color.White else MaterialTheme.colorScheme.onSurface, tween(250), label = "chipFg",
    )
    val interaction = remember { MutableInteractionSource() }
    Row(
        Modifier.minimumInteractiveComponentSize()
            .pressScale(interaction, 0.92f).clip(CircleShape).background(container)
            .border(1.dp, if (selected) Color.Transparent else MaterialTheme.colorScheme.outline, CircleShape)
            .selectable(selected, interaction, indication = null, role = Role.Tab, onClick = onClick)
            .padding(start = 8.dp, end = 14.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(30.dp).clip(CircleShape).background(if (selected) Color.White.copy(alpha = 0.25f) else tint.copy(alpha = 0.12f)),
            contentAlignment = Alignment.Center,
        ) { CategoryIcon(label, size = 20.dp, color = if (selected) Color.White else tint, animate = false) }
        Spacer(Modifier.width(8.dp))
        Text(label, style = MaterialTheme.typography.labelLarge, color = content)
    }
}

/** Looks like a search box; opens SpareCode AI. */
@Composable
private fun AiSearchBar(hint: String, onClick: () -> Unit, modifier: Modifier) {
    val interaction = remember { MutableInteractionSource() }
    Row(
        modifier.fillMaxWidth().pressScale(interaction, 0.97f).clip(MaterialTheme.shapes.medium)
            .background(MaterialTheme.colorScheme.surface)
            .clickable(interaction, indication = null, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AiOrb(28.dp)
        Spacer(Modifier.width(10.dp))
        Text("Ask SpareCode AI: ", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        AnimatedContent(
            hint,
            transitionSpec = { (slideInVertically { it } + fadeIn()) togetherWith (slideOutVertically { -it } + fadeOut()) },
            label = "hint",
            modifier = Modifier.weight(1f),
        ) { Text(it, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface, maxLines = 1) }
        Text(
            "AI", style = MaterialTheme.typography.labelSmall, color = Color.White,
            modifier = Modifier.clip(CircleShape)
                .background(Brush.horizontalGradient(listOf(Tangerine, Violet)))
                .padding(horizontal = 8.dp, vertical = 3.dp),
        )
    }
}

@Composable
private fun LoadingSkeleton() {
    Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            repeat(4) { Box(Modifier.size(64.dp).clip(CircleShape).shimmer()) }
        }
        repeat(3) { Box(Modifier.fillMaxWidth().height(124.dp).clip(MaterialTheme.shapes.large).shimmer()) }
    }
}

private fun greeting(): String = when (Calendar.getInstance().get(Calendar.HOUR_OF_DAY)) {
    in 5..11 -> "Good morning"
    in 12..16 -> "Good afternoon"
    else -> "Good evening"
}
