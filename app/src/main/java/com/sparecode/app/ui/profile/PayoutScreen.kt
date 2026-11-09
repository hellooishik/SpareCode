package com.sparecode.app.ui.profile

import com.sparecode.app.ui.components.UpiTextField
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sparecode.app.ui.MarketViewModel
import com.sparecode.app.ui.UpiPattern
import com.sparecode.app.ui.components.AppTextField
import com.sparecode.app.ui.components.InfoCard
import com.sparecode.app.ui.components.PrimaryButton
import com.sparecode.app.ui.components.enterUp

/** Where sales money is sent. With [brandId], it's the brand's UPI ID instead of the user's. */
@Composable
fun PayoutScreen(vm: MarketViewModel, brandId: String?, onDone: () -> Unit) {
    val busy by vm.busy.collectAsStateWithLifecycle()
    val profile by vm.profile.collectAsStateWithLifecycle()
    val brands by vm.brands.collectAsStateWithLifecycle()
    val current = if (brandId != null) brands.firstOrNull { it.id == brandId }?.payout else profile?.payout
    var upi by rememberSaveable { mutableStateOf("") }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text(if (brandId != null) "Brand UPI ID" else "Get paid by UPI", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.enterUp(0))
        Text(
            "Money from your sales is sent to this UPI ID 48 hours after each sale, or sooner when the buyer confirms. " +
                "The SpareCode fee is taken out first.",
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.enterUp(1),
        )
        current?.takeIf { it.isSet }?.let {
            InfoCard(Modifier.enterUp(2), container = MaterialTheme.colorScheme.primaryContainer) {
                Column {
                    Text("Currently paying to", style = MaterialTheme.typography.bodySmall)
                    Text(it.upiId, style = MaterialTheme.typography.titleMedium)
                    Text(
                        if (it.status == "active") "Verified${it.name?.let { n -> " · $n" }.orEmpty()}" else "Saved, not yet verified",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        }
        UpiTextField(
            upi, { upi = it.trim().lowercase() }, if (current?.isSet == true) "New UPI ID" else "UPI ID",
            Modifier.enterUp(3),
            onDone = { if (!busy) vm.registerUpi(upi, brandId, onDone) },
        )
        PrimaryButton(
            "Save UPI ID", loading = busy, enabled = UpiPattern.matches(upi),
            onClick = { vm.registerUpi(upi, brandId, onDone) },
            modifier = Modifier.enterUp(4),
        )
    }
}
