package com.sparecode.app.ui.sell

import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.material3.LocalTextStyle
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.ImeAction
import com.sparecode.app.ui.components.UpiTextField
import com.sparecode.app.ui.components.ConfirmDialog
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.google.firebase.Timestamp
import com.sparecode.app.data.Brand
import com.sparecode.app.data.Categories
import com.sparecode.app.data.CouponCheck
import com.sparecode.app.data.CouponCheckResult
import com.sparecode.app.data.CouponDraft
import com.sparecode.app.ui.MarketViewModel
import com.sparecode.app.ui.UpiPattern
import com.sparecode.app.ui.components.AppTextField
import com.sparecode.app.ui.components.BrandLogo
import com.sparecode.app.ui.components.InfoCard
import com.sparecode.app.ui.components.PrimaryButton
import com.sparecode.app.ui.components.SecondaryButton
import com.sparecode.app.ui.formatDate
import com.sparecode.app.ui.theme.LocalExtraColors
import kotlinx.coroutines.delay
import java.util.Date
import java.util.concurrent.TimeUnit

private val Steps = listOf("Coupon details", "Proof", "Coupon checker", "Get paid")

/** Keeps the draft across rotation and process death. */
private val DraftSaver = listSaver<CouponDraft, Any?>(
    save = { listOf(it.brandId, it.title, it.description, it.category, it.code, it.price, it.expiresAt?.time) },
    restore = {
        CouponDraft(
            brandId = it[0] as String?, title = it[1] as String, description = it[2] as String, category = it[3] as String,
            code = it[4] as String, price = it[5] as String, expiresAt = (it[6] as Long?)?.let(::Date),
        )
    },
)

/** Sell flow: details first, then proof, the checker, and finally where to get paid. */
@Composable
fun SellScreen(vm: MarketViewModel, presetBrandId: String?, onListed: () -> Unit, onDiscard: () -> Unit) {
    val brands by vm.brands.collectAsStateWithLifecycle()
    var step by rememberSaveable { mutableIntStateOf(0) }
    var draft by rememberSaveable(stateSaver = DraftSaver) { mutableStateOf(CouponDraft(brandId = presetBrandId)) }
    var proof by rememberSaveable { mutableStateOf<Uri?>(null) }
    var declared by rememberSaveable { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val brand = brands.firstOrNull { it.id == draft.brandId }
    var confirmDiscard by rememberSaveable { mutableStateOf(false) }
    val dirty = draft != CouponDraft(brandId = presetBrandId) || proof != null
    BackHandler(enabled = dirty) { confirmDiscard = true }
    if (confirmDiscard) {
        ConfirmDialog(
            title = "Discard this listing?",
            text = "The details you've entered will be lost.",
            confirmLabel = "Discard",
            onConfirm = { confirmDiscard = false; onDiscard() },
            onDismiss = { confirmDiscard = false },
            dismissLabel = "Keep editing",
            destructive = true,
        )
    }

    Column(Modifier.fillMaxSize()) {
        StepHeader(step)
        AnimatedContent(
            step,
            transitionSpec = {
                val dir = if (targetState > initialState) 1 else -1
                (slideInHorizontally(tween(300)) { it / 4 * dir } + fadeIn(tween(300))) togetherWith
                    (slideOutHorizontally(tween(250)) { -it / 4 * dir } + fadeOut(tween(200)))
            },
            label = "sellStep",
            modifier = Modifier.weight(1f),
        ) { current ->
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                when (current) {
                    0 -> DetailsStep(draft, brand, brands, isBrandAdmin = brand?.adminUids?.contains(vm.currentUid) == true, error = error) {
                        draft = it
                        error = null
                    }
                    1 -> ProofStep(proof, { proof = it }, declared, { declared = it })
                    2 -> CheckerStep(vm, draft, brand, onEdit = { step = 0 }, onPassed = { step = 3 })
                    else -> PayStep(vm, brand) { upi ->
                        proof?.let { image ->
                            val submit = { vm.submitListing(draft, image, onListed) }
                            if (upi != null) vm.registerUpi(upi, null, submit) else submit()
                        }
                    }
                }
                // Errors that belong to a text field show on that field; the rest (brand, expiry) show here.
                error?.takeIf { it !in FieldErrors }?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                Spacer(Modifier.height(4.dp))
                when (current) {
                    0 -> PrimaryButton("Next: add proof", onClick = {
                        error = vm.validateDraft(draft)
                        if (error == null) step = 1
                    })
                    1 -> {
                        PrimaryButton("Next: check my coupon", enabled = proof != null && declared, onClick = { step = 2 })
                        TextButton(onClick = { step = 0 }, modifier = Modifier.align(Alignment.CenterHorizontally)) { Text("Back") }
                    }
                    2 -> TextButton(onClick = { step = 1 }, modifier = Modifier.align(Alignment.CenterHorizontally)) { Text("Back") }
                    else -> TextButton(onClick = { step = 2 }, modifier = Modifier.align(Alignment.CenterHorizontally)) { Text("Back") }
                }
            }
        }
    }
}

// Messages from MarketViewModel.validateDraft that map to a single text field.
private const val TitleError = "Describe the offer"
private const val CodeError = "Enter the coupon code"
private const val PriceError = "Enter a valid price"
private val FieldErrors = setOf(TitleError, CodeError, PriceError)

@Composable
private fun StepHeader(step: Int) {
    Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Steps.indices.forEach { i ->
                val color by animateColorAsState(
                    if (i <= step) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                    tween(400), label = "stepColor",
                )
                Box(Modifier.weight(1f).height(5.dp).clip(RoundedCornerShape(50)).background(color))
            }
        }
        Spacer(Modifier.height(12.dp))
        Text("Step ${step + 1} of ${Steps.size}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
        AnimatedContent(Steps[step], label = "stepTitle") {
            Text(it, style = MaterialTheme.typography.headlineMedium)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DetailsStep(
    draft: CouponDraft,
    brand: Brand?,
    brands: List<Brand>,
    isBrandAdmin: Boolean,
    error: String?,
    onChange: (CouponDraft) -> Unit,
) {
    var pickingBrand by rememberSaveable { mutableStateOf(false) }
    var pickingDate by rememberSaveable { mutableStateOf(false) }

    Text(
        "Tell buyers what they're getting. Your code stays hidden until someone pays.",
        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    PickerRow(
        onClick = { pickingBrand = true },
        leading = {
            if (brand != null) BrandLogo(brand.name, brand.logoUrl, brand.color, 40.dp)
            else Icon(Icons.Filled.Search, null, tint = MaterialTheme.colorScheme.primary)
        },
        title = brand?.name ?: "Choose a brand",
        subtitle = if (brand == null) null else if (isBrandAdmin) "Listing as official partner" else brand.category,
    )
    AppTextField(
        draft.title, { onChange(draft.copy(title = it)) }, "Offer", supportingText = "e.g. ₹200 off on orders above ₹999",
        isError = error == TitleError, errorText = error, imeAction = ImeAction.Next,
        capitalization = KeyboardCapitalization.Sentences,
    )
    AppTextField(
        draft.description, { onChange(draft.copy(description = it)) }, "Description and terms", singleLine = false,
        capitalization = KeyboardCapitalization.Sentences,
    )
    PickerRow(
        onClick = { pickingDate = true },
        leading = { Icon(Icons.Filled.DateRange, null, tint = MaterialTheme.colorScheme.primary) },
        title = draft.expiresAt?.let { "Expires ${formatDate(Timestamp(it))}" } ?: "Expiry date",
        subtitle = null,
    )
    AppTextField(
        draft.price, { new -> onChange(draft.copy(price = new.filter(Char::isDigit).take(6))) }, "Your price (₹)",
        keyboardType = KeyboardType.Number, supportingText = "Tip: price it well below the discount it gives",
        isError = error == PriceError, errorText = error, imeAction = ImeAction.Next,
    )
    AppTextField(
        draft.code, { onChange(draft.copy(code = it.trim())) }, "Coupon code", supportingText = "Only the buyer will see this",
        isError = error == CodeError, errorText = error, imeAction = ImeAction.Done,
        capitalization = KeyboardCapitalization.Characters, autoCorrect = false,
        textStyle = LocalTextStyle.current.copy(fontFamily = FontFamily.Monospace, letterSpacing = 1.sp),
    )
    Text("Category", style = MaterialTheme.typography.titleSmall)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Categories.forEach { c ->
            FilterChip(
                selected = draft.category == c, onClick = { onChange(draft.copy(category = c)) }, label = { Text(c) },
                shape = RoundedCornerShape(50),
                colors = FilterChipDefaults.filterChipColors(selectedContainerColor = MaterialTheme.colorScheme.primaryContainer),
            )
        }
    }

    if (pickingBrand) {
        ModalBottomSheet(onDismissRequest = { pickingBrand = false }) {
            BrandPicker(brands, onPick = {
                onChange(draft.copy(brandId = it.id, category = it.category.takeIf { c -> c in Categories } ?: draft.category))
                pickingBrand = false
            })
        }
    }
    if (pickingDate) {
        // The server needs at least 72 hours of validity; a day counts until its end.
        val earliest = System.currentTimeMillis() + TimeUnit.HOURS.toMillis(72)
        val state = rememberDatePickerState(selectableDates = object : SelectableDates {
            override fun isSelectableDate(utcTimeMillis: Long) = utcTimeMillis + TimeUnit.DAYS.toMillis(1) - 1 >= earliest
        })
        DatePickerDialog(
            onDismissRequest = { pickingDate = false },
            confirmButton = {
                TextButton(onClick = {
                    // Coupon stays valid until the end of the chosen day.
                    state.selectedDateMillis?.let { onChange(draft.copy(expiresAt = Date(it + TimeUnit.DAYS.toMillis(1) - 1))) }
                    pickingDate = false
                }) { Text("OK") }
            },
            dismissButton = { TextButton(onClick = { pickingDate = false }) { Text("Cancel") } },
        ) { DatePicker(state) }
    }
}

@Composable
private fun ProofStep(proof: Uri?, onProof: (Uri) -> Unit, declared: Boolean, onDeclared: (Boolean) -> Unit) {
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> uri?.let(onProof) }
    Text(
        "Add a screenshot of the coupon from the brand's app, email or SMS. Only our team sees it, to settle any dispute.",
        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Surface(
        onClick = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f),
        border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)),
        modifier = Modifier.fillMaxWidth().height(220.dp),
    ) {
        if (proof != null) {
            Box {
                AsyncImage(proof, "Coupon screenshot", contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                Text(
                    "Tap to change", style = MaterialTheme.typography.labelLarge, color = Color.White,
                    modifier = Modifier.align(Alignment.BottomCenter).padding(12.dp)
                        .clip(RoundedCornerShape(50)).background(Color.Black.copy(alpha = 0.5f))
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                )
            }
        } else {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                Box(Modifier.size(56.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary), contentAlignment = Alignment.Center) {
                    Icon(Icons.Filled.Add, null, tint = MaterialTheme.colorScheme.onPrimary)
                }
                Spacer(Modifier.height(10.dp))
                Text("Upload coupon screenshot", style = MaterialTheme.typography.titleMedium)
                Text("JPG or PNG, up to 5 MB", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
    Row(
        Modifier.clip(MaterialTheme.shapes.medium).clickable { onDeclared(!declared) }.padding(vertical = 4.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Checkbox(declared, onDeclared)
        Text(
            "I confirm this coupon is unused, original, mine to sell, and not shared or sold anywhere else. " +
                "I understand a fake or used code means the buyer is refunded and my account can be banned.",
            style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 12.dp),
        )
    }
}

/** Runs the server checks and reveals each result one after another. */
@Composable
private fun CheckerStep(vm: MarketViewModel, draft: CouponDraft, brand: Brand?, onEdit: () -> Unit, onPassed: () -> Unit) {
    var result by remember { mutableStateOf<CouponCheckResult?>(null) }
    var failure by remember { mutableStateOf<String?>(null) }
    var revealed by remember { mutableIntStateOf(0) }
    val local = listOf(
        CouponCheck("proof", "Proof screenshot", "pass", "Attached for our review team"),
        CouponCheck("declaration", "Seller declaration", "pass", "You confirmed the coupon is unused and original"),
    )
    val rows = result?.checks.orEmpty() + local

    LaunchedEffect(Unit) {
        vm.checkCoupon(draft).onSuccess { result = it }.onFailure { failure = it.message ?: "Couldn't run the checks" }
    }
    LaunchedEffect(result) {
        if (result == null) return@LaunchedEffect
        while (revealed < rows.size) {
            delay(450)
            revealed++
        }
    }

    Text(
        "We check every coupon before it goes live, and the buyer's money is held for 48 hours as a final safety net.",
        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    InfoCard {
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            if (result == null && failure == null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.5.dp)
                    Spacer(Modifier.width(12.dp))
                    Text("Checking with ${brand?.name ?: "the brand"}…", style = MaterialTheme.typography.titleSmall)
                }
            }
            rows.forEachIndexed { i, check -> CheckRow(check, revealed > i) }
            failure?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        }
    }

    val done = result != null && revealed >= rows.size
    when {
        failure != null -> SecondaryButton("Edit details", onClick = onEdit)
        done && result?.ok == true -> {
            PassedBanner(result?.verified == true, brand?.name)
            PrimaryButton("Continue", onClick = onPassed)
        }
        done -> {
            InfoCard(container = MaterialTheme.colorScheme.error.copy(alpha = 0.08f)) {
                Text("This coupon can't be listed. Fix the details above or try a different coupon.", color = MaterialTheme.colorScheme.error)
            }
            SecondaryButton("Edit details", onClick = onEdit)
        }
    }
}

@Composable
private fun CheckRow(check: CouponCheck, revealed: Boolean) {
    val extra = LocalExtraColors.current
    val (icon, color) = when {
        !revealed -> null to MaterialTheme.colorScheme.outline
        check.passed -> Icons.Filled.Check to extra.success
        check.failed -> Icons.Filled.Close to MaterialTheme.colorScheme.error
        else -> Icons.Filled.Info to MaterialTheme.colorScheme.onSurfaceVariant
    }
    val pop = remember { Animatable(0f) }
    LaunchedEffect(revealed) {
        if (revealed) pop.animateTo(1f, spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium))
    }
    Row(verticalAlignment = Alignment.Top) {
        Box(Modifier.size(28.dp).clip(CircleShape).background(color.copy(alpha = 0.15f)), contentAlignment = Alignment.Center) {
            if (icon == null) {
                CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.primary)
            } else {
                Icon(icon, null, tint = color, modifier = Modifier.size(16.dp).graphicsLayer { scaleX = pop.value; scaleY = pop.value })
            }
        }
        Spacer(Modifier.width(12.dp))
        Column {
            Text(check.label, style = MaterialTheme.typography.titleSmall)
            if (revealed && check.message.isNotBlank()) {
                Text(check.message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun PassedBanner(verified: Boolean, brandName: String?) {
    val extra = LocalExtraColors.current
    val scale = remember { Animatable(0.6f) }
    LaunchedEffect(Unit) { scale.animateTo(1f, spring(dampingRatio = Spring.DampingRatioMediumBouncy)) }
    InfoCard(Modifier.graphicsLayer { scaleX = scale.value; scaleY = scale.value }, container = extra.successSoft) {
        Column {
            Text("All checks passed", style = MaterialTheme.typography.titleMedium, color = extra.success)
            Text(
                if (verified) "Confirmed directly by $brandName. Your listing gets a Verified badge."
                else "Ready to list. Buyers are protected by our 48-hour refund guarantee.",
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}

/** Last step: where the seller gets paid. They can list now and add a UPI ID later. */
@Composable
private fun PayStep(vm: MarketViewModel, brand: Brand?, onListNow: (String?) -> Unit) {
    val profile by vm.profile.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val official = brand?.adminUids?.contains(vm.currentUid) == true
    val existing = if (official) brand.payout else profile?.payout
    var upi by rememberSaveable { mutableStateOf("") }
    var changing by rememberSaveable { mutableStateOf(false) }

    Text(
        "We pay you by UPI 48 hours after a sale, or sooner when the buyer confirms the code worked.",
        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    if (existing?.isSet == true && !changing) {
        InfoCard(container = MaterialTheme.colorScheme.primaryContainer) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Paying to", style = MaterialTheme.typography.bodySmall)
                    Text(existing.upiId, style = MaterialTheme.typography.titleMedium)
                    existing.name?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                }
                if (!official) TextButton(onClick = { changing = true }) { Text("Change") }
            }
        }
        PrimaryButton("List my coupon", loading = busy, onClick = { onListNow(null) })
    } else {
        UpiTextField(upi, { upi = it.trim().lowercase() }, "Your UPI ID")
        PrimaryButton("Save UPI and list", loading = busy, enabled = UpiPattern.matches(upi), onClick = { onListNow(upi) })
        if (!changing) {
            TextButton(onClick = { onListNow(null) }, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                Text("List now, add UPI later")
            }
        }
    }
}

@Composable
internal fun PickerRow(onClick: () -> Unit, leading: @Composable () -> Unit, title: String, subtitle: String?) {
    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
    ) {
        Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            leading()
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                subtitle?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
        }
    }
}

@Composable
internal fun BrandPicker(brands: List<Brand>, onPick: (Brand) -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    val shown = brands.filter { it.name.contains(query.trim(), ignoreCase = true) }
    Column(Modifier.padding(horizontal = 20.dp)) {
        Text("Choose a brand", style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(12.dp))
        AppTextField(query, { query = it }, "Search brands")
        Spacer(Modifier.height(8.dp))
        LazyColumn(Modifier.heightIn(max = 480.dp)) {
            items(shown, key = { it.id }) { brand ->
                Row(
                    Modifier.fillMaxWidth().clickable { onPick(brand) }.padding(vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    BrandLogo(brand.name, brand.logoUrl, brand.color, 40.dp)
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text(brand.name, style = MaterialTheme.typography.titleMedium)
                        Text(brand.category, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            if (shown.isEmpty()) item {
                Text(
                    "Can't find it? Pick \"Other brand\" for now, or apply as a brand partner from your profile.",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 16.dp),
                )
            }
            item { Spacer(Modifier.size(24.dp)) }
        }
    }
}
