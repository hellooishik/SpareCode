package com.sparecode.app.ui.profile

import com.sparecode.app.ui.components.ConfirmDialog
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.AccountBox
import androidx.compose.material.icons.filled.AddCircle
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.sparecode.app.BuildConfig
import com.sparecode.app.R
import com.sparecode.app.data.OrderStatus
import com.sparecode.app.ui.MarketViewModel
import com.sparecode.app.ui.components.AppTextField
import com.sparecode.app.ui.components.enterUp
import com.sparecode.app.ui.components.pressScale
import com.sparecode.app.ui.formatPrice
import com.sparecode.app.ui.theme.LocalExtraColors
import com.sparecode.app.ui.theme.Tangerine
import com.sparecode.app.ui.theme.TangerineDeep

@Composable
fun ProfileScreen(
    vm: MarketViewModel,
    onBuy: () -> Unit,
    onSell: () -> Unit,
    onPayouts: () -> Unit,
    onBrandPartner: () -> Unit,
    onAdmin: () -> Unit,
    onSignOut: () -> Unit,
) {
    val isAdmin by vm.isAdmin.collectAsStateWithLifecycle()
    val profile by vm.profile.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> uri?.let(vm::updateAvatar) }
    val brands by vm.brands.collectAsStateWithLifecycle()
    val purchases by vm.purchases.collectAsStateWithLifecycle()
    val myListings by vm.myListings.collectAsStateWithLifecycle()
    val sales by vm.sales.collectAsStateWithLifecycle()
    val uri = LocalUriHandler.current
    val privacyUrl = stringResource(R.string.privacy_policy_url)
    val termsUrl = stringResource(R.string.terms_url)
    val supportEmail = stringResource(R.string.support_email)
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    var confirmSignOut by rememberSaveable { mutableStateOf(false) }
    var editing by rememberSaveable { mutableStateOf(false) }
    val name = profile?.name?.ifBlank { null } ?: vm.displayName.ifBlank { "SpareCode member" }
    val payout = profile?.payout
    val isPartner = brands.any { vm.currentUid in it.adminUids }
    val extra = LocalExtraColors.current
    val earned = sales.filter { it.status == OrderStatus.RELEASED }.sumOf { it.sellerAmount }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Section(Modifier.enterUp(0)) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(16.dp)) {
                Avatar(name, profile?.photoUrl.orEmpty(), uploading = busy) { photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f)) {
                    Text(name, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(vm.email, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    profile?.phone?.ifBlank { null }?.let {
                        Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                FilledTonalIconButton(onClick = { editing = true }) { Icon(Icons.Filled.Edit, "Edit profile") }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outline)
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).padding(vertical = 12.dp)) {
                Stat("${purchases.size}", "Bought", Modifier.weight(1f))
                VerticalDivider(Modifier.fillMaxHeight(), color = MaterialTheme.colorScheme.outline)
                Stat("${myListings.size}", "Listed", Modifier.weight(1f))
                VerticalDivider(Modifier.fillMaxHeight(), color = MaterialTheme.colorScheme.outline)
                Stat(formatPrice(earned), "Earned", Modifier.weight(1f))
            }
        }

        BigAction(
            Icons.Filled.ShoppingCart, "Buy",
            if (purchases.isEmpty()) "Your purchased coupons and codes" else "${purchases.size} coupon${if (purchases.size == 1) "" else "s"} bought",
            Brush.linearGradient(listOf(extra.heroStart, extra.heroEnd)),
            Modifier.enterUp(1), onBuy,
        )
        BigAction(
            Icons.Filled.AddCircle, "Sell",
            when {
                earned > 0 -> "${formatPrice(earned)} earned · ${myListings.size} listed"
                myListings.isNotEmpty() -> "${myListings.size} coupon${if (myListings.size == 1) "" else "s"} listed"
                else -> "Turn unused coupons into cash"
            },
            Brush.linearGradient(listOf(Tangerine, TangerineDeep)),
            Modifier.enterUp(2), onSell,
        )

        SectionTitle("Payments", Modifier.enterUp(3))
        Section(Modifier.enterUp(3)) {
            Item(
                Icons.Filled.AccountBox, "UPI for payouts",
                when {
                    payout?.isSet != true -> "Add the UPI ID where you get paid"
                    payout.status == "active" -> payout.upiId
                    else -> "${payout.upiId} · not yet verified"
                },
                onClick = onPayouts,
            )
            Divider()
            Item(
                Icons.Filled.Star, if (isPartner) "Brand dashboard" else "Become a brand partner",
                if (isPartner) "Manage official vouchers" else "Sell official vouchers for your brand",
                onClick = onBrandPartner,
            )
            if (isAdmin) {
                Divider()
                Item(Icons.Filled.Build, "Admin console", "Add coupons, settle disputes, review brands", onClick = onAdmin)
            }
        }

        SectionTitle("Help and legal", Modifier.enterUp(4))
        Section(Modifier.enterUp(4)) {
            Item(Icons.Filled.Email, "Contact support", supportEmail) { uri.openUri("mailto:$supportEmail") }
            Divider()
            Item(Icons.Filled.Lock, "Privacy policy", null) { uri.openUri(privacyUrl) }
            Divider()
            Item(Icons.Filled.Info, "Terms of service", null) { uri.openUri(termsUrl) }
        }

        SectionTitle("Account", Modifier.enterUp(5))
        Section(Modifier.enterUp(5)) {
            Item(Icons.AutoMirrored.Filled.ExitToApp, "Sign out", null) { confirmSignOut = true }
            Divider()
            Item(Icons.Filled.Delete, "Delete account", null, danger = true) { confirmDelete = true }
        }

        Text(
            "SpareCode ${BuildConfig.VERSION_NAME}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.align(Alignment.CenterHorizontally),
        )
        Spacer(Modifier.height(8.dp))
    }

    if (editing) {
        EditProfileDialog(
            name = profile?.name?.ifBlank { null } ?: vm.displayName,
            phone = profile?.phone.orEmpty(),
            busy = busy,
            onDismiss = { editing = false },
            onSave = { n, p -> vm.updateProfile(n, p) { editing = false } },
        )
    }

    if (confirmSignOut) {
        ConfirmDialog(
            title = "Sign out?",
            text = "You can sign back in any time to see your coupons.",
            confirmLabel = "Sign out",
            onConfirm = { confirmSignOut = false; onSignOut() },
            onDismiss = { confirmSignOut = false },
            destructive = true,
        )
    }

    if (confirmDelete) {
        ConfirmDialog(
            title = "Delete your account?",
            text = "Your unsold listings are removed and you're signed out. Records of completed orders are kept as required by law.",
            confirmLabel = "Delete account",
            onConfirm = { confirmDelete = false; vm.deleteAccount(onSignOut) },
            onDismiss = { confirmDelete = false },
            icon = Icons.Filled.Delete,
            destructive = true,
        )
    }
}

@Composable
private fun EditProfileDialog(name: String, phone: String, busy: Boolean, onDismiss: () -> Unit, onSave: (String, String) -> Unit) {
    var newName by rememberSaveable { mutableStateOf(name) }
    var newPhone by rememberSaveable { mutableStateOf(phone) }
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Filled.Edit, null) },
        title = { Text("Edit profile") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                AppTextField(newName, { newName = it.take(100) }, "Name")
                AppTextField(
                    newPhone, { newPhone = it.take(16) }, "Phone (optional)",
                    keyboardType = KeyboardType.Phone,
                    trailing = { Icon(Icons.Filled.Phone, null) },
                )
            }
        },
        confirmButton = { TextButton(onClick = { onSave(newName, newPhone) }, enabled = !busy) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun Stat(value: String, label: String, modifier: Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, style = MaterialTheme.typography.titleMedium, maxLines = 1)
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun SectionTitle(text: String, modifier: Modifier) =
    Text(text, style = MaterialTheme.typography.titleMedium, modifier = modifier.padding(top = 8.dp))

/** Profile photo with an edit badge; tapping it picks a new photo. */
@Composable
private fun Avatar(name: String, photoUrl: String, uploading: Boolean, onEdit: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    Box(Modifier.pressScale(interaction, 0.92f).clickable(interaction, indication = null, onClick = onEdit)) {
        Box(
            Modifier.size(76.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary),
            contentAlignment = Alignment.Center,
        ) {
            Text(name.take(1).uppercase(), style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.onPrimary)
            if (photoUrl.isNotBlank()) {
                AsyncImage(photoUrl, contentDescription = "Profile photo", contentScale = ContentScale.Crop, modifier = Modifier.size(76.dp))
            }
            if (uploading) CircularProgressIndicator(Modifier.size(76.dp), color = MaterialTheme.colorScheme.onPrimary, strokeWidth = 3.dp)
        }
        Box(
            Modifier.align(Alignment.BottomEnd).size(26.dp).clip(CircleShape)
                .background(MaterialTheme.colorScheme.surface).padding(2.dp).clip(CircleShape)
                .background(Tangerine),
            contentAlignment = Alignment.Center,
        ) { Icon(Icons.Filled.Edit, "Change photo", tint = Color.White, modifier = Modifier.size(14.dp)) }
    }
}

/** Large gradient card used for the two main actions, Buy and Sell. */
@Composable
private fun BigAction(icon: ImageVector, title: String, subtitle: String, brush: Brush, modifier: Modifier, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    Surface(
        onClick = onClick,
        interactionSource = interaction,
        shape = MaterialTheme.shapes.extraLarge,
        modifier = modifier.fillMaxWidth().heightIn(min = 132.dp).pressScale(interaction),
    ) {
        Box(Modifier.background(brush).padding(22.dp)) {
            Column(Modifier.align(Alignment.CenterStart)) {
                Text(title, style = MaterialTheme.typography.headlineLarge, color = Color.White)
                Spacer(Modifier.height(4.dp))
                Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(alpha = 0.85f))
            }
            Box(
                Modifier.align(Alignment.CenterEnd).size(64.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.18f)),
                contentAlignment = Alignment.Center,
            ) { Icon(icon, null, tint = Color.White, modifier = Modifier.size(32.dp)) }
        }
    }
}

@Composable
private fun Section(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
    ) { Column { content() } }
}

@Composable
private fun Divider() = HorizontalDivider(Modifier.padding(start = 56.dp), color = MaterialTheme.colorScheme.outline)

@Composable
private fun Item(icon: ImageVector, title: String, subtitle: String?, danger: Boolean = false, onClick: () -> Unit) {
    val tint = if (danger) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
    Surface(onClick = onClick, color = Color.Transparent) {
        ListItem(
            headlineContent = { Text(title, color = if (danger) tint else MaterialTheme.colorScheme.onSurface) },
            supportingContent = subtitle?.let { { Text(it) } },
            leadingContent = { Icon(icon, null, tint = tint) },
            trailingContent = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null) },
            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}
