package com.sparecode.app.ui.components

import android.app.Activity
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import coil3.compose.SubcomposeAsyncImage
import com.sparecode.app.data.Listing
import com.sparecode.app.ui.expiryLabel
import com.sparecode.app.ui.formatPrice
import com.sparecode.app.ui.theme.LocalExtraColors
import java.util.concurrent.TimeUnit

fun brandColor(hex: String, fallback: Color): Color =
    runCatching { Color(android.graphics.Color.parseColor(hex)) }.getOrDefault(fallback)

/** Rounded rectangle with two half-circle bites at [notchX], like a tear-off coupon. */
class TicketShape(private val notchX: Dp, private val notchRadius: Dp = 10.dp, private val corner: Dp = 20.dp) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val r = with(density) { notchRadius.toPx() }
        val x = with(density) { notchX.toPx() }
        val c = with(density) { corner.toPx() }
        val body = Path().apply { addRoundRect(RoundRect(Rect(Offset.Zero, size), CornerRadius(c))) }
        val notches = Path().apply {
            addOval(Rect(Offset(x, 0f), r))
            addOval(Rect(Offset(x, size.height), r))
        }
        return Outline.Generic(Path().apply { op(body, notches, PathOperation.Difference) })
    }
}

@Composable
fun BrandLogo(name: String, logoUrl: String, color: String, size: Dp = 48.dp) {
    val tint = brandColor(color, MaterialTheme.colorScheme.primary)
    Box(
        Modifier.size(size).clip(CircleShape).background(Color.White),
        contentAlignment = Alignment.Center,
    ) {
        SubcomposeAsyncImage(
            model = logoUrl.ifBlank { null },
            contentDescription = name,
            contentScale = ContentScale.Fit,
            modifier = Modifier.size(size * 0.62f),
            error = { Initial(name, tint, size) },
            loading = { Initial(name, tint, size) },
        )
    }
}

@Composable
private fun Initial(name: String, tint: Color, size: Dp) {
    Box(Modifier.size(size).background(tint.copy(alpha = 0.15f)), contentAlignment = Alignment.Center) {
        Text(
            name.take(1).uppercase(),
            color = tint,
            style = if (size > 40.dp) MaterialTheme.typography.titleLarge else MaterialTheme.typography.titleSmall,
        )
    }
}

private val StubWidth = 92.dp

@Composable
fun CouponTicket(listing: Listing, onClick: () -> Unit, footer: String? = null) {
    val tint = brandColor(listing.brandColor, MaterialTheme.colorScheme.primary)
    val interaction = remember { MutableInteractionSource() }
    Surface(
        onClick = onClick,
        interactionSource = interaction,
        shape = TicketShape(StubWidth),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier.fillMaxWidth().height(124.dp).pressScale(interaction),
    ) {
        Row {
            Column(
                Modifier.width(StubWidth).fillMaxHeight().background(tint.copy(alpha = 0.10f)).padding(8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                BrandLogo(listing.brandName, listing.brandLogoUrl, listing.brandColor, 44.dp)
                Spacer(Modifier.height(8.dp))
                Text(
                    listing.brandName, style = MaterialTheme.typography.labelMedium,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurface,
                )
            }
            DashedLine(Modifier.fillMaxHeight().padding(vertical = 14.dp))
            Column(Modifier.weight(1f).fillMaxHeight().padding(14.dp), verticalArrangement = Arrangement.SpaceBetween) {
                Column {
                    Text(listing.title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        footer ?: expiryLabel(listing.expiresAt),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        formatPrice(listing.price), style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.primary, modifier = Modifier.weight(1f),
                    )
                    if (listing.official) OfficialBadge() else if (listing.verified) VerifiedBadge()
                }
            }
        }
    }
}

@Composable
fun DashedLine(modifier: Modifier = Modifier, horizontal: Boolean = false) {
    val color = MaterialTheme.colorScheme.outline
    Canvas(if (horizontal) modifier.height(1.dp) else modifier.width(1.dp)) {
        val end = if (horizontal) Offset(size.width, 0f) else Offset(0f, size.height)
        drawLine(color, Offset.Zero, end, strokeWidth = 2f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f)))
    }
}

@Composable
fun Pill(text: String, container: Color, content: Color, icon: ImageVector? = null) {
    Row(
        Modifier.clip(RoundedCornerShape(50)).background(container).padding(horizontal = 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (icon != null) Icon(icon, null, tint = content, modifier = Modifier.size(14.dp))
        Text(text, style = MaterialTheme.typography.labelMedium, color = content)
    }
}

@Composable
fun VerifiedBadge() {
    val extra = LocalExtraColors.current
    Pill("Verified", extra.successSoft, extra.success, Icons.Filled.CheckCircle)
}

@Composable
fun OfficialBadge() =
    Pill("Official", MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.onPrimaryContainer, Icons.Filled.Star)

@Composable
fun PrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    loading: Boolean = false,
    containerColor: Color = MaterialTheme.colorScheme.primary,
) {
    Button(
        onClick = onClick,
        enabled = enabled && !loading,
        modifier = modifier.fillMaxWidth().height(56.dp),
        shape = RoundedCornerShape(16.dp),
        colors = ButtonDefaults.buttonColors(containerColor = containerColor),
    ) {
        if (loading) {
            CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.5.dp, color = MaterialTheme.colorScheme.onPrimary)
        } else {
            Text(text, style = MaterialTheme.typography.titleMedium)
        }
    }
}

@Composable
fun SecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    leading: @Composable RowScope.() -> Unit = {},
) {
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.fillMaxWidth().height(56.dp),
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        contentPadding = PaddingValues(horizontal = 16.dp),
    ) {
        leading()
        Text(text, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
    }
}

@Composable
fun AppTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    singleLine: Boolean = true,
    keyboardType: KeyboardType = KeyboardType.Text,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    supportingText: String? = null,
    trailing: @Composable (() -> Unit)? = null,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        singleLine = singleLine,
        minLines = if (singleLine) 1 else 3,
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
        visualTransformation = visualTransformation,
        supportingText = supportingText?.let { { Text(it) } },
        trailingIcon = trailing,
        colors = OutlinedTextFieldDefaults.colors(
            unfocusedContainerColor = MaterialTheme.colorScheme.surface,
            focusedContainerColor = MaterialTheme.colorScheme.surface,
            unfocusedBorderColor = MaterialTheme.colorScheme.outline,
        ),
    )
}

@Composable
fun SectionHeader(title: String, modifier: Modifier = Modifier, action: (@Composable () -> Unit)? = null) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
        action?.invoke()
    }
}

@Composable
fun EmptyState(icon: ImageVector, title: String, subtitle: String, modifier: Modifier = Modifier) {
    Column(
        modifier.fillMaxSize().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(
            Modifier.size(72.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center,
        ) { Icon(icon, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(32.dp)) }
        Spacer(Modifier.height(16.dp))
        Text(title, style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(4.dp))
        Text(
            subtitle, style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
fun InfoCard(modifier: Modifier = Modifier, container: Color = MaterialTheme.colorScheme.surface, content: @Composable () -> Unit) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = container,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
    ) { Box(Modifier.padding(16.dp)) { content() } }
}

/** White status bar icons while [onDark] is true, e.g. over the violet hero. */
@Composable
fun StatusBarIcons(onDark: Boolean) {
    val view = LocalView.current
    val dark = isSystemInDarkTheme()
    if (view.isInEditMode) return
    DisposableEffect(onDark, dark) {
        val window = (view.context as? Activity)?.window
        val controller = window?.let { WindowCompat.getInsetsController(it, view) }
        controller?.isAppearanceLightStatusBars = !onDark && !dark
        onDispose { }
    }
}

/**
 * Compact vertical coupon for three-per-row grids: striped brand band, logo on the band's edge,
 * a NEW ribbon for deals under a day old, offer, price pill and a countdown that turns red near expiry.
 */
@Composable
fun MiniCoupon(listing: Listing, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val tint = brandColor(listing.brandColor, MaterialTheme.colorScheme.primary)
    val interaction = remember { MutableInteractionSource() }
    val now = System.currentTimeMillis()
    val isNew = now - listing.createdAt.toDate().time < TimeUnit.DAYS.toMillis(1)
    val left = listing.expiresAt.toDate().time - now
    val urgent = left < TimeUnit.DAYS.toMillis(1)
    Surface(
        onClick = onClick,
        interactionSource = interaction,
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        shadowElevation = 2.dp,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f)),
        modifier = modifier.height(196.dp).pressScale(interaction, 0.94f),
    ) {
        Column {
            Box(Modifier.fillMaxWidth().height(52.dp)) {
                Canvas(Modifier.fillMaxSize()) {
                    drawRect(Brush.linearGradient(listOf(tint, tint.copy(alpha = 0.7f))))
                    // Diagonal stripes for a voucher feel.
                    var x = -size.height
                    while (x < size.width) {
                        drawLine(Color.White.copy(alpha = 0.12f), Offset(x, size.height), Offset(x + size.height, 0f), strokeWidth = 6f)
                        x += 18f
                    }
                }
                if (isNew) {
                    Text(
                        "NEW", style = MaterialTheme.typography.labelSmall, color = tint,
                        modifier = Modifier.align(Alignment.TopStart).padding(6.dp)
                            .clip(RoundedCornerShape(50)).background(Color.White).padding(horizontal = 6.dp, vertical = 1.dp),
                    )
                }
                if (listing.official || listing.verified) {
                    Box(
                        Modifier.align(Alignment.TopEnd).padding(6.dp).size(18.dp).clip(CircleShape).background(Color.White),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            if (listing.official) Icons.Filled.Star else Icons.Filled.CheckCircle, null,
                            tint = if (listing.official) MaterialTheme.colorScheme.primary else LocalExtraColors.current.success,
                            modifier = Modifier.size(14.dp),
                        )
                    }
                }
            }
            // Logo sits on the edge of the band.
            Box(
                Modifier.padding(start = 10.dp).graphicsLayer { translationY = -20.dp.toPx() }
                    .size(40.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surface).padding(2.dp),
            ) { BrandLogo(listing.brandName, listing.brandLogoUrl, listing.brandColor, 36.dp) }
            Column(
                Modifier.fillMaxSize().padding(start = 10.dp, end = 10.dp, bottom = 10.dp).graphicsLayer { translationY = -14.dp.toPx() },
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                Column {
                    Text(
                        listing.brandName, style = MaterialTheme.typography.labelMedium, color = tint,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                    Text(listing.title, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                Column {
                    Text(
                        if (left <= 0) "Expired" else shortLeft(left),
                        style = MaterialTheme.typography.labelSmall,
                        color = if (urgent) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        formatPrice(listing.price), style = MaterialTheme.typography.titleSmall, color = Color.White,
                        modifier = Modifier.clip(RoundedCornerShape(50)).background(MaterialTheme.colorScheme.primary)
                            .padding(horizontal = 10.dp, vertical = 3.dp),
                    )
                }
            }
        }
    }
}

private fun shortLeft(millis: Long): String {
    val days = TimeUnit.MILLISECONDS.toDays(millis)
    val hours = TimeUnit.MILLISECONDS.toHours(millis)
    return when {
        days >= 1 -> "${days}d left"
        hours >= 1 -> "${hours}h left"
        else -> "${TimeUnit.MILLISECONDS.toMinutes(millis).coerceAtLeast(1)}m left"
    }
}

/** Shown when something couldn't load; [onRetry] tries again. */
@Composable
fun ErrorState(message: String, onRetry: () -> Unit, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxSize().padding(16.dp), contentAlignment = Alignment.Center) {
        InfoCard {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(message, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
                SecondaryButton("Retry", onClick = onRetry)
            }
        }
    }
}

/** Shown when the thing the user opened no longer exists. */
@Composable
fun NotFoundState(message: String, onBack: () -> Unit, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxSize().padding(16.dp), contentAlignment = Alignment.Center) {
        InfoCard {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(message, style = MaterialTheme.typography.bodyMedium)
                SecondaryButton("Back", onClick = onBack)
            }
        }
    }
}
