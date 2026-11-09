package com.sparecode.app.ui.admin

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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.google.firebase.Timestamp
import com.sparecode.app.data.BrandApplication
import com.sparecode.app.data.CouponDraft
import com.sparecode.app.data.Dispute
import com.sparecode.app.data.Listing
import com.sparecode.app.ui.MarketViewModel
import com.sparecode.app.ui.UiState
import com.sparecode.app.ui.components.AppTextField
import com.sparecode.app.ui.components.BrandLogo
import com.sparecode.app.ui.components.ConfirmDialog
import com.sparecode.app.ui.components.EmptyState
import com.sparecode.app.ui.components.ErrorState
import com.sparecode.app.ui.components.InfoCard
import com.sparecode.app.ui.components.PrimaryButton
import com.sparecode.app.ui.components.SecondaryButton
import com.sparecode.app.ui.components.TestBadge
import com.sparecode.app.ui.formatDate
import com.sparecode.app.ui.formatPrice
import com.sparecode.app.ui.sell.BrandPicker
import com.sparecode.app.ui.sell.PickerRow
import com.sparecode.app.ui.theme.Spacing
import java.util.Date
import java.util.concurrent.TimeUnit

private val Tabs = listOf("Add coupon", "Disputes", "Brands", "Listings")

/** Admin-only tools. Reachable from Profile when the ID token has the admin claim; the server checks it again. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdminScreen(vm: MarketViewModel, onOpenListing: (String) -> Unit) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    Column(Modifier.fillMaxSize()) {
        PrimaryScrollableTabRow(selectedTabIndex = tab, edgePadding = Spacing.lg, containerColor = MaterialTheme.colorScheme.background) {
            Tabs.forEachIndexed { i, title ->
                Tab(selected = tab == i, onClick = { tab = i }, text = { Text(title) })
            }
        }
        when (tab) {
            0 -> AddCouponTab(vm)
            1 -> DisputesTab(vm)
            2 -> BrandsTab(vm)
            else -> ListingsTab(vm, onOpenListing)
        }
    }
}

// Messages from MarketViewModel.validateDraft that belong to a text field.
private const val TitleError = "Describe the offer"
private const val CodeError = "Enter the coupon code"
private const val PriceError = "Enter a valid price"
private val FieldErrors = setOf(TitleError, CodeError, PriceError)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AddCouponTab(vm: MarketViewModel) {
    val brands by vm.brands.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    // Not saved across process death; an admin form is quick to refill.
    var draft by remember { mutableStateOf(CouponDraft()) }
    var isTest by rememberSaveable { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var pickingBrand by rememberSaveable { mutableStateOf(false) }
    var pickingDate by rememberSaveable { mutableStateOf(false) }
    val brand = brands.firstOrNull { it.id == draft.brandId }
    fun change(new: CouponDraft) { draft = new; error = null }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(Spacing.lg),
        verticalArrangement = Arrangement.spacedBy(Spacing.md),
    ) {
        Text(
            "Lists an official coupon sold by the brand. Payouts go to the brand's UPI ID.",
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        PickerRow(
            onClick = { pickingBrand = true },
            leading = {
                if (brand != null) BrandLogo(brand.name, brand.logoUrl, brand.color, 40.dp)
                else Icon(Icons.Filled.Search, null, tint = MaterialTheme.colorScheme.primary)
            },
            title = brand?.name ?: "Choose a brand",
            subtitle = brand?.let { if (it.payout?.isSet == true) "Paid to ${it.payout.upiId}" else "No payout UPI yet" },
        )
        AppTextField(
            draft.title, { change(draft.copy(title = it)) }, "Offer",
            isError = error == TitleError, errorText = error, imeAction = ImeAction.Next,
            capitalization = KeyboardCapitalization.Sentences,
        )
        AppTextField(
            draft.code, { change(draft.copy(code = it.trim())) }, "Coupon code",
            isError = error == CodeError, errorText = error, imeAction = ImeAction.Next,
            capitalization = KeyboardCapitalization.Characters, autoCorrect = false,
            textStyle = LocalTextStyle.current.copy(fontFamily = FontFamily.Monospace),
        )
        AppTextField(
            draft.price, { new -> change(draft.copy(price = new.filter(Char::isDigit).take(6))) }, "Price (₹)",
            keyboardType = KeyboardType.Number, isError = error == PriceError, errorText = error, imeAction = ImeAction.Done,
        )
        PickerRow(
            onClick = { pickingDate = true },
            leading = { Icon(Icons.Filled.DateRange, null, tint = MaterialTheme.colorScheme.primary) },
            title = draft.expiresAt?.let { "Expires ${formatDate(Timestamp(it))}" } ?: "Expiry date",
            subtitle = null,
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Test coupon", style = MaterialTheme.typography.titleSmall)
                Text(
                    "Shows a TEST badge and can be bulk removed",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(isTest, { isTest = it })
        }
        // Errors that belong to a text field show on that field; the rest (brand, expiry) show here.
        error?.takeIf { it !in FieldErrors }?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        PrimaryButton("List coupon", loading = busy, onClick = {
            error = vm.validateDraft(draft)
            if (error == null) vm.adminCreateListing(draft, isTest) { draft = CouponDraft(brandId = draft.brandId) }
        })
    }

    if (pickingBrand) {
        ModalBottomSheet(onDismissRequest = { pickingBrand = false }) {
            BrandPicker(brands, onPick = { change(draft.copy(brandId = it.id)); pickingBrand = false })
        }
    }
    if (pickingDate) {
        // Same rule as the sell flow: valid for at least 72 hours, a day counts until its end.
        val earliest = System.currentTimeMillis() + TimeUnit.HOURS.toMillis(72)
        val state = rememberDatePickerState(selectableDates = object : SelectableDates {
            override fun isSelectableDate(utcTimeMillis: Long) = utcTimeMillis + TimeUnit.DAYS.toMillis(1) - 1 >= earliest
        })
        DatePickerDialog(
            onDismissRequest = { pickingDate = false },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let { change(draft.copy(expiresAt = Date(it + TimeUnit.DAYS.toMillis(1) - 1))) }
                    pickingDate = false
                }) { Text("OK") }
            },
            dismissButton = { TextButton(onClick = { pickingDate = false }) { Text("Cancel") } },
        ) { DatePicker(state) }
    }
}

/** Shows loading, error with retry, an empty state, or the list. */
@Composable
private fun <T> StateList(
    state: UiState<List<T>>,
    emptyTitle: String,
    emptySubtitle: String,
    key: (T) -> String,
    item: @Composable (T) -> Unit,
) {
    when (state) {
        is UiState.Data -> if (state.value.isEmpty()) {
            EmptyState(Icons.Filled.CheckCircle, emptyTitle, emptySubtitle)
        } else {
            LazyColumn(
                contentPadding = PaddingValues(Spacing.lg),
                verticalArrangement = Arrangement.spacedBy(Spacing.md),
            ) { items(state.value, key = key) { item(it) } }
        }
        is UiState.Error -> ErrorState(state.message, state.retry)
        else -> Column(Modifier.fillMaxSize(), Arrangement.Center, Alignment.CenterHorizontally) { CircularProgressIndicator() }
    }
}

@Composable
private fun DisputesTab(vm: MarketViewModel) {
    val state by vm.openDisputes.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    var confirm by remember { mutableStateOf<Pair<String, Boolean>?>(null) }
    StateList(state, "No open disputes", "Reports from buyers show up here.", key = { it.id }) {
        DisputeCard(vm, it, busy, onResolve = { refund -> confirm = it.id to refund })
    }
    confirm?.let { (orderId, refund) ->
        ConfirmDialog(
            title = if (refund) "Refund the buyer?" else "Pay the seller?",
            text = if (refund) "The full amount goes back to the buyer. The seller can never be paid for this order."
            else "The held payment is released to the seller's UPI ID.",
            confirmLabel = if (refund) "Refund buyer" else "Pay seller",
            onConfirm = { confirm = null; vm.resolveDispute(orderId, refund) },
            onDismiss = { confirm = null },
            destructive = refund,
        )
    }
}

@Composable
private fun DisputeCard(vm: MarketViewModel, dispute: Dispute, busy: Boolean, onResolve: (refund: Boolean) -> Unit) {
    val order by remember(dispute.id) { vm.order(dispute.id) }.collectAsState(UiState.Loading)
    InfoCard {
        Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            when (val o = order) {
                is UiState.Data -> {
                    Text("${o.value.brandName} · ${o.value.title}", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "${formatPrice(o.value.price)} · bought ${formatDate(o.value.createdAt)} · ${o.value.status}",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                is UiState.Error -> Text(o.message, color = MaterialTheme.colorScheme.error)
                else -> Text("Order ${dispute.id}", style = MaterialTheme.typography.titleMedium)
            }
            Text("“${dispute.reason}”", style = MaterialTheme.typography.bodyMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                SecondaryButton("Refund buyer", onClick = { onResolve(true) }, enabled = !busy, modifier = Modifier.weight(1f))
                SecondaryButton("Pay seller", onClick = { onResolve(false) }, enabled = !busy, modifier = Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun BrandsTab(vm: MarketViewModel) {
    val state by vm.pendingApplications.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    var confirm by remember { mutableStateOf<Pair<BrandApplication, Boolean>?>(null) }
    StateList(state, "No applications", "New brand partner applications show up here.", key = { it.id }) { app ->
        InfoCard {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                Text(app.brandName, style = MaterialTheme.typography.titleMedium)
                Text(
                    "${app.website} · ${app.contactName} · ${app.contactEmail}",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (app.message.isNotBlank()) Text(app.message, style = MaterialTheme.typography.bodyMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                    SecondaryButton("Reject", onClick = { confirm = app to false }, enabled = !busy, modifier = Modifier.weight(1f))
                    SecondaryButton("Approve", onClick = { confirm = app to true }, enabled = !busy, modifier = Modifier.weight(1f))
                }
            }
        }
    }
    confirm?.let { (app, approve) ->
        ConfirmDialog(
            title = if (approve) "Approve ${app.brandName}?" else "Reject ${app.brandName}?",
            text = if (approve) "Creates the brand and makes the applicant its admin." else "The applicant can apply again later.",
            confirmLabel = if (approve) "Approve" else "Reject",
            onConfirm = { confirm = null; vm.reviewBrandApplication(app.id, approve) },
            onDismiss = { confirm = null },
            destructive = !approve,
        )
    }
}

@Composable
private fun ListingsTab(vm: MarketViewModel, onOpenListing: (String) -> Unit) {
    val listings by vm.listings.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    var query by rememberSaveable { mutableStateOf("") }
    var removing by remember { mutableStateOf<Listing?>(null) }
    var confirmPurge by rememberSaveable { mutableStateOf(false) }
    val q = query.trim()
    val shown = listings.orEmpty().filter {
        q.isEmpty() || it.title.contains(q, true) || it.brandName.contains(q, true) || it.id == q
    }

    LazyColumn(contentPadding = PaddingValues(Spacing.lg), verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
        item {
            AppTextField(
                query, { query = it }, "Search live listings", imeAction = ImeAction.Search, trailing = { Icon(Icons.Filled.Search, null) },
            )
        }
        item {
            PrimaryButton(
                "Remove all test coupons", onClick = { confirmPurge = true }, loading = busy,
                containerColor = MaterialTheme.colorScheme.error,
            )
        }
        items(shown, key = { it.id }) { listing ->
            InfoCard(Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    BrandLogo(listing.brandName, listing.brandLogoUrl, listing.brandColor, 40.dp)
                    Spacer(Modifier.width(Spacing.md))
                    Column(Modifier.weight(1f)) {
                        Text(listing.title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(
                            "${listing.brandName} · ${formatPrice(listing.price)} · ${listing.sellerName}",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                            if (listing.isTest) TestBadge()
                            if (listing.official) Icon(Icons.Filled.Star, "Official", tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                    TextButton(onClick = { onOpenListing(listing.id) }) { Text("View") }
                    TextButton(onClick = { removing = listing }, enabled = !busy) {
                        Text("Remove", color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }
        if (listings != null && shown.isEmpty()) item {
            Text("No live listings match.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }

    removing?.let { listing ->
        ConfirmDialog(
            title = "Remove this listing?",
            text = "“${listing.title}” from ${listing.brandName} is taken off sale. Its code can be listed again.",
            confirmLabel = "Remove",
            onConfirm = { removing = null; vm.adminRemoveListing(listing.id) },
            onDismiss = { removing = null },
            destructive = true,
        )
    }
    if (confirmPurge) {
        val count = listings.orEmpty().count { it.isTest }
        ConfirmDialog(
            title = "Remove all test coupons?",
            text = "Takes every live coupon marked TEST off sale ($count shown right now). Reserved and sold ones are kept.",
            confirmLabel = "Remove all",
            onConfirm = { confirmPurge = false; vm.adminPurgeTestListings() },
            onDismiss = { confirmPurge = false },
            destructive = true,
        )
    }
}
