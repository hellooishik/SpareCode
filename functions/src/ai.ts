import Anthropic from "@anthropic-ai/sdk";
import {logger} from "firebase-functions";
import {Timestamp} from "firebase-admin/firestore";
import {defineSecret} from "firebase-functions/params";
import {HttpsError, onCall} from "firebase-functions/v2/https";
import {Brand, Categories, Listing, ListingStatus, brands, db, listings, requireAuth, text, users} from "./common";

export const ANTHROPIC_API_KEY = defineSecret("ANTHROPIC_API_KEY");

const MODEL = "claude-opus-5-5";
// Re-runs a request on Anthropic's recommended model if a safety classifier declines it.
const FALLBACK_BETA = "server-side-fallback-2026-07-01";
// The app asks automatically when typing pauses, so allow a few more searches.
const SEARCHES_PER_HOUR = 60;
const MAX_RESULTS = 60;
const MAX_WEB = 6;

interface Intent {
  categories: string[];
  brandIds: string[];
  keywords: string[];
  maxPrice: number | null;
}

interface WebDeal {
  title: string;
  brand: string;
  code: string | null;
  description: string;
  url: string;
  source: string;
}

// Used when Claude is unavailable, and merged with Claude's answer so obvious words always match.
const SYNONYMS: Record<string, string[]> = {
  Food: ["food", "pizza", "biryani", "burger", "grocery", "groceries", "restaurant", "dinner", "lunch", "snacks", "delivery", "meal"],
  Travel: ["flight", "flights", "hotel", "hotels", "cab", "cabs", "trip", "travel", "train", "bus", "holiday", "ride"],
  Entertainment: ["movie", "movies", "ott", "cinema", "show", "concert", "tickets", "streaming", "games"],
  Electronics: ["phone", "phones", "mobile", "laptop", "laptops", "tv", "headphones", "electronics", "gadget", "gadgets"],
  Shopping: ["clothes", "fashion", "shoes", "beauty", "makeup", "shopping", "dress", "glasses", "apparel"],
};

const INTENT_SCHEMA = {
  type: "object",
  properties: {
    categories: {type: "array", items: {type: "string", enum: Categories}},
    brandIds: {type: "array", items: {type: "string"}},
    keywords: {type: "array", items: {type: "string"}},
    maxPrice: {type: "integer", description: "Highest price in rupees the user mentioned, or 0 if none"},
  },
  required: ["categories", "brandIds", "keywords", "maxPrice"],
  additionalProperties: false,
};

function client(): Anthropic {
  return new Anthropic({apiKey: ANTHROPIC_API_KEY.value(), timeout: 20_000, maxRetries: 1});
}

function firstText(content: Anthropic.Beta.BetaContentBlock[]): string {
  return content.filter((b): b is Anthropic.Beta.BetaTextBlock => b.type === "text").map((b) => b.text).join("");
}

function localIntent(query: string, brandList: Array<{id: string; name: string}>): Intent {
  const q = query.toLowerCase();
  const words = q.split(/[^a-z0-9₹]+/).filter((w) => w.length > 1);
  const categories = Object.entries(SYNONYMS).filter(([, list]) => list.some((w) => words.includes(w))).map(([c]) => c);
  const brandIds = brandList.filter((b) => q.includes(b.name.toLowerCase())).map((b) => b.id);
  const price = q.match(/(?:under|below|less than|upto|up to|₹)\s*₹?\s*(\d{2,6})/);
  return {categories, brandIds, keywords: words.filter((w) => w.length > 2), maxPrice: price ? Number(price[1]) : null};
}

async function aiIntent(query: string, brandList: Array<{id: string; name: string; category: string}>): Promise<Intent> {
  const response = await client().beta.messages.create({
    model: MODEL,
    max_tokens: 1024,
    betas: [FALLBACK_BETA],
    fallbacks: "default",
    output_config: {effort: "low", format: {type: "json_schema", schema: INTENT_SCHEMA}},
    system:
      "You turn a shopper's search on SpareCode, an Indian marketplace for resold coupons and vouchers, " +
      "into search filters. Pick every category that fits (food, pizza, biryani and groceries are Food; flights, " +
      "hotels, cabs and trips are Travel; movies and OTT are Entertainment; phones and laptops are Electronics; " +
      "clothes, fashion and beauty are Shopping). Only use brand ids from the list. Keywords are short lowercase " +
      "words worth matching in coupon titles. maxPrice is 0 unless the user set a budget.\n\nBrands (id: name, category):\n" +
      brandList.map((b) => `${b.id}: ${b.name}, ${b.category}`).join("\n"),
    messages: [{role: "user", content: query}],
  });
  if (response.stop_reason === "refusal") throw new Error("Intent request declined");
  const parsed = JSON.parse(firstText(response.content)) as {categories: string[]; brandIds: string[]; keywords: string[]; maxPrice: number};
  const known = new Set(brandList.map((b) => b.id));
  return {
    categories: parsed.categories.filter((c) => Categories.includes(c)),
    brandIds: parsed.brandIds.filter((id) => known.has(id)),
    keywords: parsed.keywords.map((k) => k.toLowerCase().trim()).filter(Boolean).slice(0, 10),
    maxPrice: parsed.maxPrice > 0 ? parsed.maxPrice : null,
  };
}

/** Asks Claude to find public coupon offers on other sites. Only keeps links the search actually returned. */
async function webDeals(query: string): Promise<WebDeal[]> {
  const response = await client().beta.messages.create({
    model: MODEL,
    max_tokens: 2048,
    betas: [FALLBACK_BETA],
    fallbacks: "default",
    output_config: {effort: "low"},
    tools: [{
      type: "web_search_20260209", name: "web_search", max_uses: 3,
      user_location: {type: "approximate", country: "IN"},
    }],
    system:
      "You find coupon codes and offers currently advertised on public websites in India. Never invent a code: " +
      "use null unless the exact code appears in a search result. Reply with only a JSON array (max 6 items) of " +
      "{\"title\", \"brand\", \"code\", \"description\", \"url\"} where url is the page you found it on.",
    messages: [{role: "user", content: `Find current coupons or offers for: ${query}`}],
  });
  if (response.stop_reason === "refusal") return [];

  const seen = new Set<string>();
  for (const block of response.content) {
    if (block.type === "web_search_tool_result" && Array.isArray(block.content)) {
      for (const r of block.content) if (r.type === "web_search_result") seen.add(r.url);
    }
  }
  const raw = firstText(response.content);
  const json = raw.slice(raw.indexOf("["), raw.lastIndexOf("]") + 1);
  if (!json) return [];
  const items = JSON.parse(json) as Array<Partial<WebDeal>>;
  return items
    .filter((i) => typeof i.url === "string" && seen.has(i.url))
    .slice(0, MAX_WEB)
    .map((i) => ({
      title: String(i.title ?? "").slice(0, 140),
      brand: String(i.brand ?? "").slice(0, 60),
      code: typeof i.code === "string" && /^[A-Za-z0-9-]{3,30}$/.test(i.code) ? i.code.toUpperCase() : null,
      description: String(i.description ?? "").slice(0, 300),
      url: i.url as string,
      source: new URL(i.url as string).hostname.replace(/^www\./, ""),
    }));
}

function score(l: Listing, intent: Intent): number {
  const title = `${l.title} ${l.description} ${l.brandName}`.toLowerCase();
  let s = 0;
  if (intent.brandIds.includes(l.brandId)) s += 100;
  if (intent.categories.includes(l.category)) s += 40;
  s += intent.keywords.filter((k) => title.includes(k)).length * 10;
  return s;
}

async function rateLimit(uid: string) {
  const ref = users.doc(uid).collection("meta").doc("aiSearchLimits");
  await db.runTransaction(async (tx) => {
    const now = Date.now();
    const data = (await tx.get(ref)).data();
    const windowStart = data?.windowStart?.toMillis?.() ?? 0;
    const count = now - windowStart < 60 * 60 * 1000 ? (data?.count ?? 0) : 0;
    if (count >= SEARCHES_PER_HOUR) throw new HttpsError("resource-exhausted", "You've searched a lot. Try again in an hour");
    tx.set(ref, {count: count + 1, windowStart: count === 0 ? Timestamp.fromMillis(now) : data?.windowStart});
  });
}

/** SpareCode AI: understands what the shopper wants, finds our listings, and searches the web when we have few. */
export const aiSearch = onCall({secrets: [ANTHROPIC_API_KEY], timeoutSeconds: 60}, async (req) => {
  const uid = requireAuth(req);
  const query = text(req.data?.query, "Search", 1, 200);
  await rateLimit(uid);

  const brandSnap = await brands.get();
  const brandList = brandSnap.docs.map((d) => ({id: d.id, name: (d.data() as Brand).name, category: (d.data() as Brand).category}));
  const local = localIntent(query, brandList);

  let intent = local;
  let usedAi = true;
  try {
    const ai = await aiIntent(query, brandList);
    intent = {
      categories: [...new Set([...ai.categories, ...local.categories])],
      brandIds: [...new Set([...ai.brandIds, ...local.brandIds])],
      keywords: [...new Set([...ai.keywords, ...local.keywords])],
      maxPrice: ai.maxPrice ?? local.maxPrice,
    };
  } catch (e) {
    usedAi = false;
    logger.warn("aiSearch intent fell back to keywords", {error: String(e)});
  }

  const now = Date.now();
  const snap = await listings.where("status", "==", ListingStatus.ACTIVE).get();
  const ranked = snap.docs
    .map((d) => ({id: d.id, l: d.data() as Listing}))
    .filter(({l}) => l.expiresAt.toMillis() > now && (intent.maxPrice == null || l.price <= intent.maxPrice))
    .map((x) => ({...x, s: score(x.l, intent)}))
    .filter((x) => x.s > 0)
    .sort((a, b) => b.s - a.s || a.l.price - b.l.price)
    .slice(0, MAX_RESULTS);

  let web: WebDeal[] = [];
  if (usedAi && ranked.length < 3) {
    try {
      web = await webDeals(query);
    } catch (e) {
      logger.warn("aiSearch web search failed", {error: String(e)});
    }
  }

  const names = [...new Set(ranked.map((x) => x.l.brandName))].slice(0, 2);
  const answer = !usedAi ? `Showing matches for "${query}"` :
    ranked.length > 0 ?
      `Here ${ranked.length === 1 ? "is 1 deal" : `are ${ranked.length} deals`}${names.length ? `, including ${names.join(" and ")}` : ""}.` :
      web.length > 0 ? `Nothing on SpareCode yet, but I found ${web.length} offer${web.length === 1 ? "" : "s"} on other sites.` :
        `No deals for "${query}" right now. Check back soon.`;

  return {
    answer,
    categories: intent.categories,
    brandIds: intent.brandIds,
    keywords: intent.keywords,
    maxPrice: intent.maxPrice,
    listingIds: ranked.map((x) => x.id),
    web,
  };
});
