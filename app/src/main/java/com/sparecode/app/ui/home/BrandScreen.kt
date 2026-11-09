package com.sparecode.app.ui.home

import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sparecode.app.ui.MarketViewModel
import com.sparecode.app.ui.components.BrandLogo
import com.sparecode.app.ui.components.CouponTicket
import com.sparecode.app.ui.components.EmptyState
import com.sparecode.app.ui.components.Pill
import com.sparecode.app.ui.components.brandColor

@Composable
fun BrandScreen(vm: MarketViewModel, brandId: String, onOpenListing: (String) -> Unit) {
    val brands by vm.brands.collectAsStateWithLifecycle()
    val listings by remember(brandId) { vm.brandListings(brandId) }.collectAsStateWithLifecycle(emptyList())
    val brand = brands.firstOrNull { it.id == brandId }
    val tint = brandColor(brand?.color.orEmpty(), MaterialTheme.colorScheme.primary)

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
        item {
            Column(
                Modifier.fillMaxWidth().padding(16.dp).clip(MaterialTheme.shapes.extraLarge)
                    .background(Brush.linearGradient(listOf(tint, tint.copy(alpha = 0.7f))))
                    .padding(20.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    BrandLogo(brand?.name.orEmpty(), brand?.logoUrl.orEmpty(), brand?.color.orEmpty(), 64.dp)
                    Spacer(Modifier.width(16.dp))
                    Column {
                        Text(brand?.name.orEmpty(), style = MaterialTheme.typography.headlineSmall, color = Color.White)
                        Text(brand?.category.orEmpty(), style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(alpha = 0.85f))
                    }
                }
                Spacer(Modifier.height(16.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Pill("${listings.size} available", Color.White.copy(alpha = 0.2f), Color.White)
                    if (brand?.adminUids?.isNotEmpty() == true) Pill("Official partner", Color.White, tint)
                    if (brand?.verifier == "http") Pill("Codes verified", Color.White.copy(alpha = 0.2f), Color.White)
                }
            }
        }
        if (listings.isEmpty()) {
            item {
                Box(Modifier.fillMaxWidth().height(320.dp)) {
                    EmptyState(Icons.Filled.ShoppingCart, "Nothing listed yet", "Check back soon, or list your own ${brand?.name.orEmpty()} coupon.")
                }
            }
        } else {
            items(listings, key = { it.id }) {
                Box(Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) { CouponTicket(it, onClick = { onOpenListing(it.id) }) }
            }
        }
    }
}
