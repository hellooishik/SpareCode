package com.sparecode.app.ui.trade

import androidx.compose.material.icons.filled.Delete
import com.sparecode.app.ui.components.ConfirmDialog
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sparecode.app.data.ListingStatus
import com.sparecode.app.payments.RazorpayCheckout
import com.sparecode.app.ui.MarketViewModel
import com.sparecode.app.ui.UiState
import com.sparecode.app.ui.components.ErrorState
import com.sparecode.app.ui.components.NotFoundState
import com.sparecode.app.ui.components.BrandLogo
import com.sparecode.app.ui.components.DashedLine
import com.sparecode.app.ui.components.InfoCard
import com.sparecode.app.ui.components.OfficialBadge
import com.sparecode.app.ui.components.TestBadge
import com.sparecode.app.ui.components.PrimaryButton
import com.sparecode.app.ui.components.SecondaryButton
import com.sparecode.app.ui.components.VerifiedBadge
import com.sparecode.app.ui.components.brandColor
import com.sparecode.app.ui.components.enterUp
import com.sparecode.app.ui.components.rememberAppeared
import com.sparecode.app.ui.expiryLabel
import com.sparecode.app.ui.formatDate
import com.sparecode.app.ui.formatPrice

@Composable
fun ListingDetailScreen(vm: MarketViewModel, id: String, onRemoved: () -> Unit, onBack: () -> Unit) {
    val listing by remember(id) { vm.listing(id) }.collectAsStateWithLifecycle(UiState.Loading)
    val busy by vm.busy.collectAsStateWithLifecycle()
    val activity = LocalActivity.current
    // Warm up Razorpay's WebView here rather than at app start, so launch stays fast.
    LaunchedEffect(Unit) { activity?.let(RazorpayCheckout::preload) }
    var confirmRemove by rememberSaveable { mutableStateOf(false) }
    val item = when (val state = listing) {
        is UiState.Data -> state.value
        is UiState.Error -> return ErrorState(state.message, state.retry)
        UiState.NotFound -> return NotFoundState("This coupon is no longer available.", onBack)
        UiState.Loading -> return Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
    }
    val isMine = item.sellerId == vm.currentUid
    val tint = brandColor(item.brandColor, MaterialTheme.colorScheme.primary)

    Column(Modifier.fillMaxSize()) {
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Surface(
                modifier = Modifier.enterUp(0),
                shape = MaterialTheme.shapes.extraLarge,
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            ) {
                Column {
                    Column(
                        Modifier.fillMaxWidth().background(tint.copy(alpha = 0.12f)).padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        val logoScale by animateFloatAsState(
                            if (rememberAppeared(150)) 1f else 0.5f,
                            spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessLow),
                            label = "logo",
                        )
                        Box(Modifier.graphicsLayer { scaleX = logoScale; scaleY = logoScale }) {
                            BrandLogo(item.brandName, item.brandLogoUrl, item.brandColor, 72.dp)
                        }
                        Spacer(Modifier.height(12.dp))
                        Text(item.brandName, style = MaterialTheme.typography.titleMedium, color = tint)
                        Spacer(Modifier.height(4.dp))
                        Text(item.title, style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
                        if (item.official || item.verified || item.isTest) {
                            Spacer(Modifier.height(12.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (item.isTest) TestBadge()
                                if (item.official) OfficialBadge()
                                if (item.verified) VerifiedBadge()
                            }
                        }
                    }
                    DashedLine(Modifier.fillMaxWidth().padding(horizontal = 20.dp), horizontal = true)
                    Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Detail("Valid until", "${formatDate(item.expiresAt)} · ${expiryLabel(item.expiresAt)}")
                        Detail("Category", item.category)
                        Detail("Sold by", if (item.official) "${item.brandName} (official)" else item.sellerName.ifBlank { "SpareCode member" })
                        Detail("Code", "Revealed after payment")
                        if (item.description.isNotBlank()) Detail("Terms", item.description)
                    }
                }
            }

            InfoCard(Modifier.enterUp(2)) {
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Text("Buyer protection", style = MaterialTheme.typography.titleMedium)
                    Step(Icons.Filled.Lock, "Pay securely", "UPI, cards and netbanking via Razorpay.")
                    Step(Icons.Filled.CheckCircle, "Get the code instantly", "It appears in My activity right after payment.")
                    Step(Icons.Filled.ThumbUp, "48 hours to check it", "If the code doesn't work, report it and you get a full refund.")
                }
            }
        }

        Surface(color = MaterialTheme.colorScheme.surface, shadowElevation = 12.dp) {
            Row(
                Modifier.fillMaxWidth().padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Price", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(formatPrice(item.price), style = MaterialTheme.typography.headlineMedium)
                }
                Box(Modifier.weight(1.4f)) {
                    when {
                        isMine && item.status == ListingStatus.ACTIVE ->
                            SecondaryButton("Remove", onClick = { confirmRemove = true }, enabled = !busy)
                        isMine -> Text("Status: ${item.status.lowercase()}", style = MaterialTheme.typography.titleMedium)
                        item.isAvailable -> PrimaryButton("Buy now", onClick = { vm.buy(id) }, loading = busy)
                        else -> Text("No longer available", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.titleMedium)
                    }
                }
            }
        }
    }

    if (confirmRemove) {
        ConfirmDialog(
            title = "Remove this listing?",
            text = "Buyers won't see it any more.",
            confirmLabel = "Remove",
            onConfirm = { confirmRemove = false; vm.removeListing(id, onRemoved) },
            onDismiss = { confirmRemove = false },
            icon = Icons.Filled.Delete,
            destructive = true,
        )
    }
}

@Composable
private fun Detail(label: String, value: String) {
    Row {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.width(96.dp))
        Text(value, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
    }
}

@Composable
private fun Step(icon: ImageVector, title: String, body: String) {
    Row(verticalAlignment = Alignment.Top) {
        Box(
            Modifier.size(36.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center,
        ) { Icon(icon, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp)) }
        Spacer(Modifier.width(12.dp))
        Column {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
