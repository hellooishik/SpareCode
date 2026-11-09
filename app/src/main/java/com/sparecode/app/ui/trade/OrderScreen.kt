package com.sparecode.app.ui.trade

import android.content.ClipData
import android.content.ClipDescription
import android.content.Intent
import android.os.PersistableBundle
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sparecode.app.data.Order
import com.sparecode.app.data.OrderStatus
import com.sparecode.app.ui.MarketViewModel
import com.sparecode.app.ui.UiState
import com.sparecode.app.ui.components.ErrorState
import com.sparecode.app.ui.components.NotFoundState
import com.sparecode.app.ui.activity.payoutLabel
import com.sparecode.app.ui.components.AppTextField
import com.sparecode.app.ui.components.BrandLogo
import com.sparecode.app.ui.components.InfoCard
import com.sparecode.app.ui.components.PrimaryButton
import com.sparecode.app.ui.components.SecondaryButton
import com.sparecode.app.ui.components.scrambledText
import com.sparecode.app.ui.formatDateTime
import com.sparecode.app.ui.formatPrice
import com.sparecode.app.ui.theme.LocalExtraColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Date

@Composable
fun OrderScreen(vm: MarketViewModel, id: String, pending: Boolean, onBack: () -> Unit) {
    // Bumped to re-read the order while a just-paid order is still being confirmed.
    var reload by remember { mutableIntStateOf(0) }
    val order by remember(id, reload) { vm.order(id) }.collectAsStateWithLifecycle(UiState.Loading)
    val loaded = order is UiState.Data
    var codeAttempt by remember { mutableIntStateOf(0) }
    val codeState by produceState<UiState<String>>(UiState.Loading, id, loaded, codeAttempt) {
        value = if (loaded) vm.revealCode(id) { codeAttempt++ } else UiState.Loading
    }
    val code = (codeState as? UiState.Data)?.value
    val codeFailed = codeState is UiState.Error || codeState is UiState.NotFound
    val busy by vm.busy.collectAsStateWithLifecycle()
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    var disputing by rememberSaveable { mutableStateOf(false) }
    var gifting by rememberSaveable { mutableStateOf(false) }
    var confirmWorked by rememberSaveable { mutableStateOf(false) }
    val context = LocalContext.current
    if (pending && order == UiState.NotFound) {
        // The order doesn't exist (or isn't readable) until the payment is confirmed. Check again shortly.
        LaunchedEffect(reload) {
            delay(5_000)
            reload++
        }
    }
    // Also covers the reloads, so the screen doesn't flash a spinner every few seconds.
    if (pending && (order == UiState.NotFound || order == UiState.Loading && reload > 0)) {
        return Box(Modifier.fillMaxSize().padding(16.dp), contentAlignment = Alignment.Center) {
            InfoCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.5.dp)
                    Spacer(Modifier.width(12.dp))
                    Text("Payment received. We're confirming it, your code will appear here shortly.")
                }
            }
        }
    }
    val item = when (val state = order) {
        is UiState.Data -> state.value
        is UiState.Error -> return ErrorState(state.message, state.retry)
        UiState.NotFound -> return NotFoundState("We couldn't find this order.", onBack)
        UiState.Loading -> return Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
    }
    val isBuyer = item.buyerId == vm.currentUid
    val canRespond = isBuyer && item.status == OrderStatus.HELD && item.releaseAt.toDate().after(Date())

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BrandLogo(item.brandName, item.brandLogoUrl, "", 52.dp)
            Spacer(Modifier.width(14.dp))
            Column {
                Text(item.brandName, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                Text(item.title, style = MaterialTheme.typography.titleLarge)
            }
        }

        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.primaryContainer,
            border = BorderStroke(2.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(Modifier.padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("YOUR COUPON CODE", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onPrimaryContainer)
                Spacer(Modifier.height(10.dp))
                if (codeFailed) Text(
                    "Couldn't load your code", style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                ) else Text(
                    scrambledText(code),
                    fontFamily = FontFamily.Monospace,
                    fontSize = 28.sp,
                    letterSpacing = 3.sp,
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                )
                Spacer(Modifier.height(14.dp))
                if (codeFailed) TextButton(onClick = { codeAttempt++ }) { Text("Retry") }
                else TextButton(
                    onClick = {
                        scope.launch {
                            val clip = ClipData.newPlainText("Coupon code", code)
                            // Keeps the code out of clipboard previews (API 33+; ignored before).
                            clip.description.extras = PersistableBundle().apply { putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true) }
                            clipboard.setClipEntry(ClipEntry(clip))
                            vm.showMessage("Code copied")
                        }
                    },
                    enabled = code != null,
                ) { Text("Copy code") }
            }
        }

        item.giftedFrom?.takeIf { isBuyer }?.let { from ->
            InfoCard(container = MaterialTheme.colorScheme.secondaryContainer) {
                Text("A gift from $from", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSecondaryContainer)
            }
        }
        item.pendingGiftTo?.takeIf { isBuyer }?.let { to ->
            InfoCard(container = MaterialTheme.colorScheme.secondaryContainer) {
                Text("Gift waiting for $to to join SpareCode. It moves to their account when they sign up.")
            }
        }

        StatusCard(item, isBuyer)

        // Buyers can pass a coupon on: gift moves it to a friend's account, share sends the code anywhere.
        val canGift = isBuyer && item.pendingGiftTo == null && (item.status == OrderStatus.HELD || item.status == OrderStatus.RELEASED)
        if (isBuyer) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                SecondaryButton("Gift", onClick = { gifting = true }, enabled = canGift && !busy, modifier = Modifier.weight(1f))
                SecondaryButton(
                    "Share code", enabled = code != null, modifier = Modifier.weight(1f),
                    onClick = {
                        val text = "Here's a ${item.brandName} coupon for you: ${item.title}\nCode: $code\n\nGot it on SpareCode"
                        context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), null))
                    },
                )
            }
        }

        InfoCard {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Line("Paid", formatPrice(item.price))
                if (!isBuyer) {
                    Line("SpareCode fee", "− ${formatPrice(item.platformFee)}")
                    Line("You receive", formatPrice(item.sellerAmount))
                }
                Line("Purchased", formatDateTime(item.createdAt))
            }
        }

        if (canRespond) {
            PrimaryButton("The code worked", onClick = { confirmWorked = true }, loading = busy)
            SecondaryButton("Report a problem", onClick = { disputing = true }, enabled = !busy)
        }
    }

    if (gifting) GiftDialog(
        onDismiss = { gifting = false },
        onSend = { email, note -> vm.giftOrder(id, email, note) { gifting = false } },
    )
    if (confirmWorked) AlertDialog(
        onDismissRequest = { confirmWorked = false },
        title = { Text("The code worked?") },
        text = { Text("This pays the seller now and ends your refund window.") },
        confirmButton = { TextButton(onClick = { confirmWorked = false; vm.confirmOrder(id) }) { Text("Yes, pay the seller") } },
        dismissButton = { TextButton(onClick = { confirmWorked = false }) { Text("Cancel") } },
    )
    if (disputing) DisputeDialog(onDismiss = { disputing = false }, onSubmit = { vm.disputeOrder(id, it); disputing = false })
}

@Composable
private fun StatusCard(order: Order, isBuyer: Boolean) {
    val extra = LocalExtraColors.current
    val (title, body, tint) = when (order.status) {
        OrderStatus.HELD -> Triple(
            "Payment on hold",
            if (isBuyer) "Try the code. Confirm it worked, or report a problem before ${formatDateTime(order.releaseAt)}."
            else "Paid to your UPI ID on ${formatDateTime(order.releaseAt)}, or sooner if the buyer confirms.",
            MaterialTheme.colorScheme.secondary,
        )
        OrderStatus.RELEASED -> Triple("Completed", if (isBuyer) "Enjoy your discount!" else "Sale complete: ${payoutLabel(order)}.", extra.success)
        OrderStatus.DISPUTED, OrderStatus.RESOLVING -> Triple(
            "Under review",
            "We're looking into the reported problem. Payment stays on hold until it's resolved.",
            MaterialTheme.colorScheme.error,
        )
        OrderStatus.REFUNDED -> Triple("Refunded", "The buyer was refunded in full.", MaterialTheme.colorScheme.onSurfaceVariant)
        else -> Triple(order.status, "", MaterialTheme.colorScheme.onSurfaceVariant)
    }
    InfoCard(container = tint.copy(alpha = 0.08f)) {
        Column {
            Text(title, style = MaterialTheme.typography.titleMedium, color = tint)
            if (body.isNotEmpty()) Text(body, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun Line(label: String, value: String) {
    Row {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
        Text(value, style = MaterialTheme.typography.titleSmall)
    }
}

@Composable
private fun DisputeDialog(onDismiss: () -> Unit, onSubmit: (String) -> Unit) {
    var reason by rememberSaveable { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("What went wrong?") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Your payment stays on hold while we check. If the code is invalid, you get a full refund.")
                AppTextField(reason, { reason = it }, "e.g. code already used", singleLine = false)
            }
        },
        confirmButton = { TextButton(onClick = { onSubmit(reason) }, enabled = reason.trim().length >= 5) { Text("Report") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun GiftDialog(onDismiss: () -> Unit, onSend: (String, String) -> Unit) {
    var email by rememberSaveable { mutableStateOf("") }
    var note by rememberSaveable { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Gift this coupon") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("It moves to their SpareCode account with the code. If they haven't joined yet, they get it when they sign up with this email.")
                AppTextField(email, { email = it.trim() }, "Friend's email", keyboardType = KeyboardType.Email)
                AppTextField(note, { note = it }, "Message (optional)", singleLine = false)
            }
        },
        confirmButton = { TextButton(onClick = { onSend(email, note) }, enabled = email.contains('@')) { Text("Send gift") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
