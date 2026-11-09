package com.sparecode.app.ui.activity

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sparecode.app.data.ListingStatus
import com.sparecode.app.data.Order
import com.sparecode.app.data.OrderStatus
import com.sparecode.app.data.PayoutStatus
import com.sparecode.app.ui.MarketViewModel
import com.sparecode.app.ui.UiState
import com.sparecode.app.ui.components.ErrorState
import com.sparecode.app.ui.components.BrandLogo
import com.sparecode.app.ui.components.CountUpText
import com.sparecode.app.ui.components.CouponTicket
import com.sparecode.app.ui.components.EmptyState
import com.sparecode.app.ui.components.Pill
import com.sparecode.app.ui.components.PrimaryButton
import com.sparecode.app.ui.components.SecondaryButton
import com.sparecode.app.ui.components.enterUp
import com.sparecode.app.ui.components.pressScale
import com.sparecode.app.ui.formatDate
import com.sparecode.app.ui.formatPrice
import com.sparecode.app.ui.theme.LocalExtraColors

/** "Buy" in the profile: everything the user has bought, with their codes. */
@Composable
fun PurchasesScreen(vm: MarketViewModel, onOpenOrder: (String) -> Unit, onBrowse: () -> Unit) {
    val state by vm.purchasesState.collectAsStateWithLifecycle()
    val purchases = (state as? UiState.Data)?.value.orEmpty()
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { PrimaryButton("Browse coupons", onClick = onBrowse, modifier = Modifier.enterUp(0)) }
        (state as? UiState.Error)?.let { e -> item { ErrorState(e.message, e.retry) } }
        if (state is UiState.Data && purchases.isEmpty()) {
            item { EmptyState(Icons.Filled.ShoppingCart, "No purchases yet", "Coupons you buy show up here with their codes.", Modifier.padding(top = 40.dp)) }
        }
        itemsIndexed(purchases, key = { _, it -> it.id }) { i, order ->
            OrderRow(order, Modifier.animateItem().enterUp(i + 1), onClick = { onOpenOrder(order.id) })
        }
    }
}

/** "Sell" in the profile: start a new listing, see earnings and everything listed. */
@Composable
fun SellingScreen(
    vm: MarketViewModel,
    onSellNew: () -> Unit,
    onOpenListing: (String) -> Unit,
    onOpenOrder: (String) -> Unit,
    onPayouts: () -> Unit,
) {
    val listingsState by vm.myListingsState.collectAsStateWithLifecycle()
    val myListings = (listingsState as? UiState.Data)?.value.orEmpty()
    val sales by vm.sales.collectAsStateWithLifecycle()
    val profile by vm.profile.collectAsStateWithLifecycle()
    val paidOut = sales.filter { it.payoutStatus == PayoutStatus.PAID || it.payoutStatus == PayoutStatus.PROCESSING }.sumOf { it.sellerAmount }
    val coming = sales.filter {
        it.status == OrderStatus.HELD || it.status == OrderStatus.DISPUTED || it.status == OrderStatus.RESOLVING ||
            it.payoutStatus == PayoutStatus.AWAITING_UPI
    }.sumOf { it.sellerAmount }
    val needsUpi = profile?.payout?.isSet != true &&
        sales.any { it.payoutStatus == PayoutStatus.AWAITING_UPI || it.status == OrderStatus.HELD }
    val salesById = sales.associateBy { it.id }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { PrimaryButton("Sell a coupon", onClick = onSellNew, modifier = Modifier.enterUp(0)) }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.enterUp(1)) {
                Stat("Paid out", paidOut, Modifier.weight(1f))
                Stat("Coming to you", coming, Modifier.weight(1f))
            }
        }
        if (needsUpi) {
            item { SecondaryButton("Add your UPI ID to get paid", onClick = onPayouts, modifier = Modifier.enterUp(2)) }
        }
        (listingsState as? UiState.Error)?.let { e -> item { ErrorState(e.message, e.retry) } }
        if (listingsState is UiState.Data && myListings.isEmpty()) {
            item { EmptyState(Icons.Filled.Star, "Nothing listed yet", "Turn the coupons you won't use into cash.", Modifier.padding(top = 32.dp)) }
        }
        itemsIndexed(myListings, key = { _, it -> it.id }) { i, listing ->
            val sale = salesById[listing.id]
            Column(Modifier.animateItem().enterUp(i + 2)) {
                CouponTicket(
                    listing,
                    onClick = { if (sale != null) onOpenOrder(listing.id) else onOpenListing(listing.id) },
                    footer = when {
                        sale != null -> "Sold · ${payoutLabel(sale)}"
                        listing.status == ListingStatus.REMOVED -> "Removed"
                        listing.status == ListingStatus.RESERVED -> "Someone is paying for this"
                        listing.isExpired -> "Expired unsold"
                        else -> "Live until ${formatDate(listing.expiresAt)}"
                    },
                )
            }
        }
    }
}

@Composable
private fun Stat(label: String, value: Long, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
    ) {
        Column(Modifier.padding(16.dp)) {
            Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            CountUpText(value, MaterialTheme.typography.titleLarge, prefix = "₹")
        }
    }
}

@Composable
private fun OrderRow(order: Order, modifier: Modifier, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    Surface(
        onClick = onClick,
        interactionSource = interaction,
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = modifier.pressScale(interaction),
    ) {
        Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            BrandLogo(order.brandName, order.brandLogoUrl, "", 44.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(order.title, style = MaterialTheme.typography.titleSmall, maxLines = 1)
                Text(
                    "${order.brandName} · ${formatPrice(order.price)}",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            StatusPill(order.status)
        }
    }
}

@Composable
fun StatusPill(status: String) {
    val extra = LocalExtraColors.current
    val (bg, fg) = when (status) {
        OrderStatus.HELD -> MaterialTheme.colorScheme.secondaryContainer to MaterialTheme.colorScheme.onSecondaryContainer
        OrderStatus.RELEASED -> extra.successSoft to extra.success
        OrderStatus.DISPUTED, OrderStatus.RESOLVING -> MaterialTheme.colorScheme.error.copy(alpha = 0.12f) to MaterialTheme.colorScheme.error
        else -> MaterialTheme.colorScheme.surfaceVariant to MaterialTheme.colorScheme.onSurfaceVariant
    }
    Pill(statusLabel(status), bg, fg)
}

fun statusLabel(status: String) = when (status) {
    OrderStatus.HELD -> "On hold"
    OrderStatus.RELEASED -> "Completed"
    OrderStatus.DISPUTED -> "In review"
    OrderStatus.RESOLVING -> "Under review"
    OrderStatus.REFUNDED -> "Refunded"
    else -> status
}

/** What the seller should know about their money for a sale. */
fun payoutLabel(order: Order) = when {
    order.status == OrderStatus.HELD -> "payment on hold"
    order.status == OrderStatus.DISPUTED -> "buyer reported a problem"
    order.status == OrderStatus.RESOLVING -> "under review"
    order.payoutStatus == PayoutStatus.AWAITING_UPI -> "add UPI to get paid"
    order.payoutStatus == PayoutStatus.PROCESSING -> "paying to your UPI"
    order.payoutStatus == PayoutStatus.PAID -> "paid to your UPI"
    order.payoutStatus == PayoutStatus.FAILED -> "payout failed, check your UPI"
    order.payoutStatus == PayoutStatus.REFUNDED -> "refunded to buyer"
    else -> statusLabel(order.status)
}
