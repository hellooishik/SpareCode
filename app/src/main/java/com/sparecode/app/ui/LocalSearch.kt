package com.sparecode.app.ui

import android.content.Context
import com.sparecode.app.data.AiSearchResult
import com.sparecode.app.data.Listing
import kotlin.math.min

/** Everyday words people type, mapped to our categories. Category names count too. */
private val Synonyms = mapOf(
    "Food" to listOf(
        "food", "eat", "pizza", "burger", "biryani", "lunch", "dinner", "breakfast", "grocery", "groceries", "restaurant",
        "meal", "coffee", "snack", "snacks", "chicken", "dessert", "cake", "ice cream", "delivery", "dominos", "kfc",
    ),
    "Travel" to listOf(
        "travel", "flight", "flights", "fly", "airline", "hotel", "hotels", "trip", "trips", "cab", "cabs", "ride", "rides",
        "bus", "train", "trains", "holiday", "vacation", "tour", "stay", "airport", "taxi", "booking",
    ),
    "Shopping" to listOf(
        "shopping", "shop", "clothes", "clothing", "fashion", "shoes", "sneakers", "beauty", "makeup", "dress", "shirt",
        "jeans", "skincare", "glasses", "lenses", "kurta", "saree", "watch", "bag", "bags",
    ),
    "Entertainment" to listOf(
        "entertainment", "movie", "movies", "film", "cinema", "show", "shows", "concert", "ott", "ticket", "tickets",
        "event", "events", "games", "gaming", "music", "streaming", "comedy",
    ),
    "Electronics" to listOf(
        "electronics", "phone", "phones", "mobile", "laptop", "laptops", "tv", "headphones", "earbuds", "gadget",
        "gadgets", "appliance", "appliances", "camera", "tablet", "charger", "speaker",
    ),
)

/** Every vocabulary word with the category it points to. */
private val Vocabulary: List<Pair<String, String>> =
    Synonyms.flatMap { (category, words) -> words.map { it to category } }

private val PriceCap = Regex("""(?:under|below|less than|upto|up to|within|max|cheaper than|<)\s*(?:rs\.?|₹|inr)?\s*(\d+)""")

/** What the engine understood from a query. Weights are 0..1. */
data class SearchIntent(
    val categories: Map<String, Float>,
    val brands: Set<String>,
    val words: List<String>,
    val maxPrice: Long?,
    val partial: String?,
)

/**
 * Reads a query the way a person means it: partial words ("tra" → Travel), small typos
 * ("flihgts" → flights), synonyms ("biryani" → Food), brand names and "under ₹200".
 */
fun understand(query: String, brandNames: Collection<String>): SearchIntent {
    val q = query.lowercase()
    val maxPrice = PriceCap.find(q)?.groupValues?.get(1)?.toLongOrNull()
    val cleaned = PriceCap.replace(q, " ")
    val tokens = cleaned.split(Regex("[^a-z0-9]+")).filter { it.isNotEmpty() && it !in StopWords }
    // The last word is probably still being typed unless the query ends with a space.
    val partial = tokens.lastOrNull()?.takeIf { !q.endsWith(" ") }

    val categories = mutableMapOf<String, Float>()
    fun note(category: String, weight: Float) {
        categories[category] = maxOf(categories[category] ?: 0f, weight)
    }
    for (token in tokens) {
        val isPartial = token == partial
        for ((word, category) in Vocabulary) {
            when {
                word == token -> note(category, 1f)
                isPartial && token.length >= 2 && word.startsWith(token) && word == category.lowercase() -> note(category, 0.9f)
                isPartial && token.length >= 3 && word.startsWith(token) -> note(category, 0.75f)
                token.length >= 4 && closeEnough(token, word) -> note(category, 0.6f)
            }
        }
    }

    val brands = brandNames.filter { name ->
        val n = name.lowercase()
        val parts = n.split(Regex("[^a-z0-9]+")).filter { it.isNotEmpty() }
        tokens.any { t ->
            (t.length >= 2 && (n.startsWith(t) || parts.any { it.startsWith(t) })) ||
                (t.length >= 4 && (closeEnough(t, n.replace(Regex("[^a-z0-9]"), "")) || parts.any { closeEnough(t, it) }))
        }
    }.toSet()

    return SearchIntent(categories, brands, tokens, maxPrice, partial)
}

/** Ranks listings for a query, boosted by what this user opened after similar searches. */
fun localSearch(query: String, listings: List<Listing>, memory: SearchMemory? = null): AiSearchResult {
    val intent = understand(query, listings.map { it.brandName }.toSet())
    val scored = listings.mapNotNull { l ->
        if (intent.maxPrice != null && l.price > intent.maxPrice) return@mapNotNull null
        var score = 0f
        if (l.brandName in intent.brands) score += 6f
        score += (intent.categories[l.category] ?: 0f) * 4f
        val titleWords = (l.title + " " + l.description).lowercase().split(Regex("[^a-z0-9]+"))
        for (t in intent.words) {
            score += when {
                titleWords.any { it == t } -> 2f
                t.length >= 2 && titleWords.any { it.startsWith(t) } -> 1.5f
                t.length >= 4 && titleWords.any { closeEnough(t, it) } -> 0.8f
                else -> 0f
            }
        }
        // A price cap on its own ("under 100") still lists everything that fits.
        if (score == 0f && intent.maxPrice != null && intent.words.isEmpty()) score = 0.1f
        if (score > 0f) score += memory?.boost(query, l) ?: 0f
        if (score > 0f) l to score else null
    }.sortedWith(compareByDescending<Pair<Listing, Float>> { it.second }.thenBy { it.first.price })

    val found = scored.map { it.first.id }.take(60)
    val topCategories = intent.categories.filterValues { it >= 0.6f }.keys.toList()
    val what = when {
        intent.brands.isNotEmpty() -> intent.brands.joinToString(" and ")
        topCategories.isNotEmpty() -> topCategories.joinToString(" and ") { it.lowercase() }
        else -> "\"${query.trim()}\""
    }
    return AiSearchResult(
        answer = if (found.isEmpty()) "No deals for $what right now. Try another word or check back soon."
        else "Found ${found.size} deal${if (found.size == 1) "" else "s"} for $what${intent.maxPrice?.let { " under ₹$it" }.orEmpty()}.",
        listingIds = found,
        categories = topCategories,
        offline = true,
    )
}

/** A tappable suggestion shown while typing. [category] is set for category suggestions. */
data class SearchSuggestion(val label: String, val query: String, val category: String? = null)

/** Category, brand and past-search suggestions for what's typed so far. */
fun suggestionsFor(query: String, brandNames: Collection<String>, memory: SearchMemory?): List<SearchSuggestion> {
    val q = query.trim().lowercase()
    if (q.isEmpty()) return emptyList()
    val intent = understand(query, brandNames)
    val categories = intent.categories.entries.sortedByDescending { it.value }.map { (c, _) ->
        SearchSuggestion("$c deals", c.lowercase(), c)
    }
    val brands = intent.brands.sorted().map { SearchSuggestion(it, it) }
    val past = memory?.recentQueries().orEmpty()
        .filter { it.startsWith(q) && it != q }
        .map { SearchSuggestion(it, it) }
    return (categories + brands + past).distinctBy { it.query.lowercase() }.take(6)
}

private val StopWords = setOf("for", "the", "a", "an", "and", "of", "on", "in", "to", "me", "show", "find", "deals", "deal", "coupon", "coupons", "offer", "offers", "some", "any", "i", "want", "need")

/** True when [a] is one or two typos away from [b] (by length), e.g. "flihgts" vs "flights". */
private fun closeEnough(a: String, b: String): Boolean {
    if (b.length < 4) return false
    val allowed = if (min(a.length, b.length) >= 7) 2 else 1
    if (kotlin.math.abs(a.length - b.length) > allowed) return false
    return editDistance(a, b) <= allowed
}

private fun editDistance(a: String, b: String): Int {
    var prev = IntArray(b.length + 1) { it }
    for (i in 1..a.length) {
        val cur = IntArray(b.length + 1)
        cur[0] = i
        for (j in 1..b.length) {
            val cost = if (a[i - 1] == b[j - 1]) 0 else 1
            cur[j] = minOf(prev[j] + 1, cur[j - 1] + 1, prev[j - 1] + cost)
            // Treat swapped neighbours ("fihg" vs "figh") as one typo.
            if (i > 1 && j > 1 && a[i - 1] == b[j - 2] && a[i - 2] == b[j - 1]) cur[j] = minOf(cur[j], prev[j - 1])
        }
        prev = cur
    }
    return prev[b.length]
}

/**
 * Learns, on this phone, which categories and brands a user opens after typing a search,
 * so the same start of a search ranks those first next time.
 */
class SearchMemory(context: Context) {
    private val prefs = context.getSharedPreferences("search_memory", Context.MODE_PRIVATE)

    fun record(query: String, listing: Listing) {
        val q = normalise(query)
        if (q.length < 2) return
        val edit = prefs.edit()
        for (p in prefixes(q)) {
            edit.putInt("c|$p|${listing.category}", prefs.getInt("c|$p|${listing.category}", 0) + 1)
            edit.putInt("b|$p|${listing.brandName}", prefs.getInt("b|$p|${listing.brandName}", 0) + 1)
        }
        val recent = (listOf(q) + recentQueries().filter { it != q }).take(20)
        edit.putString("recent", recent.joinToString("\n"))
        edit.apply()
    }

    fun boost(query: String, listing: Listing): Float {
        val p = prefixes(normalise(query)).lastOrNull() ?: return 0f
        val c = prefs.getInt("c|$p|${listing.category}", 0)
        val b = prefs.getInt("b|$p|${listing.brandName}", 0)
        return min(3f, c * 0.5f + b * 1f)
    }

    fun recentQueries(): List<String> = prefs.getString("recent", "").orEmpty().split("\n").filter { it.isNotBlank() }

    private fun normalise(q: String) = q.trim().lowercase().replace(Regex("\\s+"), " ")

    // Learn against the first few letters too, so "tra" benefits from earlier "travel" searches.
    private fun prefixes(q: String) = (2..min(q.length, 6)).map { q.take(it) }
}
