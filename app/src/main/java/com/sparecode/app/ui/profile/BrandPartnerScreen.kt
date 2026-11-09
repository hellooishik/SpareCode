package com.sparecode.app.ui.profile

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sparecode.app.data.Brand
import com.sparecode.app.data.PartnerForm
import com.sparecode.app.ui.MarketViewModel
import com.sparecode.app.ui.components.AppTextField
import com.sparecode.app.ui.components.BrandLogo
import com.sparecode.app.ui.components.CouponTicket
import com.sparecode.app.ui.components.InfoCard
import com.sparecode.app.ui.components.Pill
import com.sparecode.app.ui.components.PrimaryButton
import com.sparecode.app.ui.components.SecondaryButton

/** Brand admins see their dashboard; everyone else sees the partner application. */
@Composable
fun BrandPartnerScreen(
    vm: MarketViewModel,
    onAddVoucher: (String) -> Unit,
    onBrandPayout: (String) -> Unit,
    onOpenListing: (String) -> Unit,
) {
    val brands by vm.brands.collectAsStateWithLifecycle()
    val mine = brands.filter { vm.currentUid in it.adminUids }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        if (mine.isEmpty()) {
            PartnerApplication(vm)
        } else {
            Text("Brand dashboard", style = MaterialTheme.typography.headlineMedium)
            mine.forEach { BrandPanel(vm, it, onAddVoucher, onBrandPayout, onOpenListing) }
        }
    }
}

@Composable
private fun BrandPanel(
    vm: MarketViewModel,
    brand: Brand,
    onAddVoucher: (String) -> Unit,
    onBrandPayout: (String) -> Unit,
    onOpenListing: (String) -> Unit,
) {
    val listings by remember(brand.id) { vm.brandListings(brand.id) }.collectAsStateWithLifecycle(emptyList())
    val official = listings.filter { it.official }
    InfoCard {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                BrandLogo(brand.name, brand.logoUrl, brand.color, 48.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(brand.name, style = MaterialTheme.typography.titleLarge)
                    Text(
                        "${official.size} official · ${listings.size - official.size} from members",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            when {
                brand.payout?.isSet != true -> SecondaryButton("Add brand UPI ID", onClick = { onBrandPayout(brand.id) })
                brand.payout?.status != "active" -> Pill("UPI ID not yet verified", MaterialTheme.colorScheme.secondaryContainer, MaterialTheme.colorScheme.onSecondaryContainer)
            }
            PrimaryButton("Add official voucher", onClick = { onAddVoucher(brand.id) })
            official.forEach { CouponTicket(it, onClick = { onOpenListing(it.id) }) }
        }
    }
}

@Composable
private fun PartnerApplication(vm: MarketViewModel) {
    val busy by vm.busy.collectAsStateWithLifecycle()
    val applications by vm.applications.collectAsStateWithLifecycle()
    var brandName by rememberSaveable { mutableStateOf("") }
    var website by rememberSaveable { mutableStateOf("") }
    var contactName by rememberSaveable { mutableStateOf(vm.displayName) }
    var contactEmail by rememberSaveable { mutableStateOf(vm.email) }
    var phone by rememberSaveable { mutableStateOf("") }
    var message by rememberSaveable { mutableStateOf("") }

    Text("Become a brand partner", style = MaterialTheme.typography.headlineMedium)
    Text(
        "Sell official vouchers and gift cards to deal hunters, get an Official badge, and verify " +
            "member-listed codes against your own API so buyers trust them.",
        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    applications.forEach {
        InfoCard(container = MaterialTheme.colorScheme.primaryContainer) {
            Text("${it.brandName}: application ${it.status.lowercase()}")
        }
    }
    AppTextField(brandName, { brandName = it }, "Brand name")
    AppTextField(website, { website = it }, "Website", keyboardType = KeyboardType.Uri)
    AppTextField(contactName, { contactName = it }, "Your name")
    AppTextField(contactEmail, { contactEmail = it }, "Work email", keyboardType = KeyboardType.Email)
    AppTextField(phone, { phone = it.filter(Char::isDigit).take(10) }, "Phone", keyboardType = KeyboardType.Phone)
    AppTextField(message, { message = it }, "What would you like to offer?", singleLine = false)
    Spacer(Modifier.height(4.dp))
    PrimaryButton(
        "Apply",
        loading = busy,
        onClick = {
            vm.applyBrandPartner(PartnerForm(brandName.trim(), website.trim(), contactName.trim(), contactEmail.trim(), phone, message.trim())) {
                brandName = ""; website = ""; message = ""
            }
        },
    )
}
