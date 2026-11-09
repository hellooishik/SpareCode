package com.sparecode.app.ui.trade

import android.content.ClipData
import android.content.Intent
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
import androidx.compose.runtime.getValue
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
import kotlinx.coroutines.launch
import java.util.Date

@Composable
fun OrderScreen(vm: MarketViewModel, id: String) {
    val order by remember(id) { vm.order(id) }.collectAsStateWithLifecycle(null)
    val code by produceState<String?>(null, id) { value = vm.revealCode(id) }
    val busy by vm.busy.collectAsStateWithLifecycle()
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    var disputing by rememberSaveable { mutableStateOf(false) }
    var gifting by rememberSaveable { mutableStateOf(false) }
    val context = LocalContext.current
    val item = order ?: return Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        CircularProgressIndicator()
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
                Text(
                    scrambledText(code),
                    fontFamily = FontFamily.Monospace,
                    fontSize = 28.sp,
                    letterSpacing = 3.sp,
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                )
                Spacer(Modifier.height(14.dp))
                TextButton(
                    onClick = {
                        scope.launch {
                            clipboard.setClipEntry(ClipEntry(ClipData.newPlainText("Coupon code", code)))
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
            PrimaryButton("The code worked", onClick = { vm.confirmOrder(id) }, loading = busy)
            SecondaryButton("Report a problem", onClick = { disputing = true }, enabled = !busy)
        }
    }

    if (gifting) GiftDialog(
        onDismiss = { gifting = false },
        onSend = { email, note -> vm.giftOrder(id, email, note) { gifting = false } },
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
        OrderStatus.DISPUTED -> Triple(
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
