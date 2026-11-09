package com.sparecode.app.ui.ai

import android.content.ClipData
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sparecode.app.data.AiSearchResult
import com.sparecode.app.data.WebDeal
import com.sparecode.app.ui.MarketViewModel
import com.sparecode.app.ui.SearchMemory
import com.sparecode.app.ui.localSearch
import com.sparecode.app.ui.suggestionsFor
import com.sparecode.app.ui.components.AiOrb
import com.sparecode.app.ui.components.CategoryIcon
import com.sparecode.app.ui.components.InfoCard
import com.sparecode.app.ui.components.MiniCoupon
import com.sparecode.app.ui.components.categoryColor
import com.sparecode.app.ui.components.enterUp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val Suggestions = listOf("food", "flights", "movie tickets", "pizza under ₹100", "laptops", "clothes", "cabs", "groceries")

/** Natural-language search: "food", "flights under ₹300", "Swiggy". Also finds offers on other sites. */
@Composable
fun AiSearchScreen(vm: MarketViewModel, initialQuery: String?, onOpenListing: (String) -> Unit) {
    val listings by vm.listings.collectAsStateWithLifecycle()
    val brands by vm.brands.collectAsStateWithLifecycle()
    var query by rememberSaveable { mutableStateOf(initialQuery.orEmpty()) }
    var asked by rememberSaveable { mutableStateOf<String?>(null) }
    var aiResult by remember { mutableStateOf<Pair<String, AiSearchResult>?>(null) }
    var thinking by remember { mutableStateOf(false) }
    val keyboard = LocalSoftwareKeyboardController.current
    val focus = remember { FocusRequester() }
    val typed = query.trim()
    val context = LocalContext.current
    val memory = remember { SearchMemory(context) }

    // Instant results while typing, matched on the phone; no need to press search.
    val live = remember(query, listings) {
        if (typed.length < 2) null else localSearch(query, listings.orEmpty(), memory)
    }
    val completions = remember(query, brands) { suggestionsFor(query, brands.map { it.name }, memory) }
    // Remember what people open after a search so similar searches rank it higher next time.
    val open: (String) -> Unit = { id ->
        listings.orEmpty().firstOrNull { it.id == id }?.let { memory.record(typed, it) }
        onOpenListing(id)
    }

    fun ask(q: String, hideKeyboard: Boolean = true) {
        val text = q.trim()
        if (text.isBlank()) return
        query = q
        asked = text
        if (hideKeyboard) keyboard?.hide()
    }

    // Once typing pauses, ask the full SpareCode AI (which can also search other sites).
    LaunchedEffect(typed) {
        if (typed.length < 3 || typed == aiResult?.first) return@LaunchedEffect
        delay(900)
        asked = typed
    }
    LaunchedEffect(asked) {
        val q = asked ?: return@LaunchedEffect
        if (q == aiResult?.first) return@LaunchedEffect
        thinking = true
        aiResult = q to vm.aiSearch(q)
        thinking = false
    }

    LaunchedEffect(Unit) {
        if (initialQuery.isNullOrBlank()) focus.requestFocus() else ask(initialQuery)
    }

    // Prefer the AI's answer for exactly what's typed; otherwise show the instant matches.
    val result = aiResult?.takeIf { it.first == typed }?.second ?: live
    val byId = listings.orEmpty().associateBy { it.id }
    val found = result?.listingIds.orEmpty().mapNotNull { byId[it] }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            OutlinedTextField(
                value = query, onValueChange = { query = it },
                placeholder = { Text("Type food, flights, Swiggy…") },
                leadingIcon = { AiOrb(26.dp, thinking = thinking) },
                trailingIcon = { IconButton(onClick = { ask(query) }) { Icon(Icons.AutoMirrored.Filled.Send, "Search", tint = MaterialTheme.colorScheme.primary) } },
                singleLine = true,
                shape = MaterialTheme.shapes.large,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { ask(query) }),
                colors = OutlinedTextFieldDefaults.colors(
                    unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                    focusedContainerColor = MaterialTheme.colorScheme.surface,
                    unfocusedBorderColor = MaterialTheme.colorScheme.outline,
                ),
                modifier = Modifier.fillMaxWidth().focusRequester(focus),
            )
        }

        if (completions.isNotEmpty()) {
            item {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    completions.forEach { c ->
                        val tint = c.category?.let(::categoryColor) ?: MaterialTheme.colorScheme.primary
                        Row(
                            Modifier.clip(RoundedCornerShape(50)).background(tint.copy(alpha = 0.12f))
                                .clickable { ask(c.query) }.padding(start = 10.dp, end = 14.dp, top = 6.dp, bottom = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            c.category?.let {
                                CategoryIcon(it, size = 20.dp)
                                Spacer(Modifier.width(6.dp))
                            }
                            Text(c.label, style = MaterialTheme.typography.labelLarge, color = tint)
                        }
                    }
                }
            }
        }

        if (typed.length < 2) {
            item { Intro() }
            item { SuggestionChips(::ask) }
        }

        if (thinking && result == null) item { Thinking(asked.orEmpty()) }

        result?.let { r ->
            item { Answer(r) }
            val rows = found.chunked(3)
            itemsIndexed(rows, key = { _, row -> row.joinToString { it.id } }) { i, row ->
                Row(Modifier.enterUp(i), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    row.forEach { MiniCoupon(it, onClick = { open(it.id) }, modifier = Modifier.weight(1f)) }
                    repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
            if (r.web.isNotEmpty()) {
                item {
                    Text("From around the web", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(top = 12.dp))
                    Text(
                        "Public offers SpareCode AI found on other sites. They aren't sold or checked by SpareCode.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                itemsIndexed(r.web) { i, deal -> WebDealCard(deal, Modifier.enterUp(i)) }
            }
            if (found.isEmpty() && r.web.isEmpty()) item { SuggestionChips(::ask) }
        }
    }
}

@Composable
private fun Intro() {
    Column(Modifier.fillMaxWidth().padding(vertical = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        AiOrb(88.dp)
        Spacer(Modifier.height(16.dp))
        Text("SpareCode AI", style = MaterialTheme.typography.headlineMedium)
        Text(
            "Just say what you need. I'll find matching coupons here, and offers on other sites if we don't have them.",
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun SuggestionChips(onPick: (String) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Suggestions.forEachIndexed { i, s ->
            Text(
                s, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.enterUp(i, distance = 10.dp).clip(RoundedCornerShape(50))
                    .background(MaterialTheme.colorScheme.primaryContainer).clickable { onPick(s) }
                    .padding(horizontal = 14.dp, vertical = 8.dp),
            )
        }
    }
}

@Composable
private fun Thinking(query: String) {
    val dots by produceState(0) { while (true) { delay(350); value = (value + 1) % 4 } }
    Row(Modifier.padding(vertical = 24.dp), verticalAlignment = Alignment.CenterVertically) {
        AiOrb(44.dp, thinking = true)
        Spacer(Modifier.width(14.dp))
        Text("Looking for \"$query\"${".".repeat(dots)}", style = MaterialTheme.typography.titleMedium)
    }
}

/** The AI's one-line answer, typed out word by word, plus the categories it understood. */
@Composable
private fun Answer(result: AiSearchResult) {
    val words = remember(result) { result.answer.split(" ") }
    val shown by produceState(0, result) { while (value < words.size) { delay(45); value++ } }
    InfoCard(container = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)) {
        Column {
            Row(verticalAlignment = Alignment.Top) {
                AiOrb(28.dp)
                Spacer(Modifier.width(10.dp))
                Text(words.take(shown).joinToString(" "), style = MaterialTheme.typography.bodyLarge)
            }
            if (result.categories.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    result.categories.forEach { c ->
                        Row(
                            Modifier.clip(RoundedCornerShape(50)).background(categoryColor(c).copy(alpha = 0.14f))
                                .padding(start = 6.dp, end = 10.dp, top = 4.dp, bottom = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            CategoryIcon(c, size = 18.dp)
                            Spacer(Modifier.width(4.dp))
                            Text(c, style = MaterialTheme.typography.labelMedium, color = categoryColor(c))
                        }
                    }
                }
            }
            if (result.offline) {
                Spacer(Modifier.height(6.dp))
                Text("Quick match mode: AI is offline right now.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun WebDealCard(deal: WebDeal, modifier: Modifier) {
    val uri = LocalUriHandler.current
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    var copied by remember { mutableStateOf(false) }
    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(deal.brand.ifBlank { deal.source }, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            Text(deal.title, style = MaterialTheme.typography.titleSmall)
            if (deal.description.isNotBlank()) {
                Text(deal.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 3)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                deal.code?.let { code ->
                    Box(
                        Modifier.clip(MaterialTheme.shapes.small).background(MaterialTheme.colorScheme.primaryContainer)
                            .clickable {
                                scope.launch {
                                    clipboard.setClipEntry(ClipEntry(ClipData.newPlainText("Coupon code", code)))
                                    copied = true
                                }
                            }
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                    ) { Text(if (copied) "Copied!" else code, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.labelLarge) }
                    Spacer(Modifier.width(8.dp))
                }
                Text("via ${deal.source}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                if (deal.url.isNotBlank()) TextButton(onClick = { runCatching { uri.openUri(deal.url) } }) { Text("Open") }
            }
        }
    }
}

