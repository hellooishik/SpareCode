import {writeFileSync} from "node:fs";
import {join} from "node:path";
import {initScriptApp} from "./admin-app";

const projectId = initScriptApp();

// Imported after init so common.ts reuses the script's app.
const {brands, codeHashes, db, demoCodes, listingSecrets, listings} = require("../common") as typeof import("../common");
const {codeHashId} = require("../listings") as typeof import("../listings");
// eslint-disable-next-line @typescript-eslint/no-require-imports
const {Timestamp} = require("firebase-admin/firestore") as typeof import("firebase-admin/firestore");

const LISTINGS = 200;
const SPARE_CODES_PER_BRAND = 5;
const DAY = 24 * 60 * 60 * 1000;
const SELLERS = ["Priya", "Rahul", "Ananya", "Arjun", "Sneha", "Vikram", "Meera", "Karan", "Isha", "Rohan", "Diya", "Aditya"];

/** [title, price] offers per brand. Prices sit well below the discount each gives. */
const OFFERS: Record<string, Array<[string, number]>> = {
  swiggy: [["₹125 off on orders above ₹399", 39], ["Free delivery on 5 orders", 29], ["60% off up to ₹120 on first order", 35], ["₹200 off on Instamart above ₹999", 59]],
  zomato: [["₹150 off on orders above ₹499", 45], ["Flat 50% off up to ₹100", 29], ["Zomato Gold 3 months", 149], ["₹100 off on dining bills above ₹1,000", 39]],
  myntra: [["Flat 30% off on new arrivals", 99], ["₹500 off on orders above ₹2,499", 129], ["Extra 20% off on sneakers", 79], ["₹300 off on first order", 69]],
  amazon: [["₹250 off on groceries above ₹1,500", 59], ["10% off on electronics up to ₹1,500", 199], ["₹100 off on Amazon Fresh", 25], ["Prime Video 1 month", 79]],
  flipkart: [["₹1,000 off on phones above ₹15,000", 249], ["Extra 10% off on fashion", 49], ["₹200 off on Flipkart Minutes", 45], ["₹750 off on appliances above ₹10,000", 189]],
  ajio: [["Flat 40% off on brands", 89], ["₹400 off on orders above ₹1,999", 99], ["Extra ₹250 off on footwear", 59]],
  nykaa: [["₹300 off on orders above ₹1,499", 79], ["Buy 1 Get 1 on lipsticks", 69], ["20% off on skincare", 59], ["Free gift on orders above ₹999", 39]],
  bigbasket: [["₹150 off on orders above ₹1,200", 39], ["Free delivery for a month", 49], ["₹100 off on fruits and vegetables", 25]],
  blinkit: [["₹75 off on orders above ₹499", 19], ["Free delivery on 3 orders", 25], ["₹150 off on orders above ₹999", 39]],
  zepto: [["₹100 off on orders above ₹599", 25], ["Zepto Pass 1 month", 49], ["₹50 off on first 3 orders", 29]],
  makemytrip: [["Flat ₹1,500 off domestic flights", 349], ["15% off on hotels up to ₹3,000", 399], ["₹700 off on bus tickets", 149], ["₹2,500 off international flights", 599]],
  uber: [["50% off on 3 rides up to ₹75", 49], ["₹100 off on Uber Intercity", 35], ["Uber One 1 month", 59]],
  ola: [["₹75 off on 2 rides", 29], ["Flat 25% off on Ola Rentals", 59], ["₹150 off on outstation trips", 49]],
  bookmyshow: [["Buy 1 Get 1 on movie tickets", 129], ["₹150 off on 2 tickets", 49], ["₹200 off on concert tickets", 79], ["Free popcorn combo", 59]],
  dominos: [["Buy 1 Get 1 on medium pizzas", 89], ["Flat ₹150 off on ₹599", 45], ["Free garlic bread on ₹399", 25]],
  "pizza-hut": [["Buy 1 Get 1 on pan pizzas", 99], ["₹200 off on orders above ₹699", 59], ["Free dessert on ₹499", 29]],
  kfc: [["₹100 off on buckets", 35], ["Free Pepsi with any meal", 19], ["20% off on orders above ₹499", 39]],
  croma: [["₹2,000 off on laptops above ₹40,000", 499], ["₹1,000 off on headphones above ₹5,000", 249], ["₹500 off on smartwatches", 129], ["₹3,000 off on TVs above ₹50,000", 699]],
  "tata-cliq": [["₹1,000 off on electronics above ₹10,000", 249], ["Extra 15% off on watches", 99], ["₹500 off on luxury brands", 149]],
  lenskart: [["Buy 1 Get 1 on eyeglasses", 299], ["₹500 off on sunglasses", 129], ["Gold membership 1 year", 199]],
  other: [["₹200 off at Urban Company", 59], ["Cult.fit 1 week free", 99], ["₹300 off at Pepperfry", 89], ["Spotify Premium 1 month", 59]],
};

// Deterministic so re-running produces the same listings and codes.
function rng(seed: number) {
  let a = seed;
  return () => {
    a = (a + 0x6D2B79F5) | 0;
    let t = Math.imul(a ^ (a >>> 15), 1 | a);
    t = (t + Math.imul(t ^ (t >>> 7), 61 | t)) ^ t;
    return ((t ^ (t >>> 14)) >>> 0) / 4294967296;
  };
}
const rand = rng(20261023);
const pick = <T>(list: T[]) => list[Math.floor(rand() * list.length)];
const ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
const suffix = (n: number) => Array.from({length: n}, () => pick([...ALPHABET])).join("");
const prefixFor = (id: string) => id.replace(/[^a-z]/g, "").toUpperCase().slice(0, 6);

async function commit(writes: Array<(b: FirebaseFirestore.WriteBatch) => void>) {
  for (let i = 0; i < writes.length; i += 400) {
    const batch = db.batch();
    writes.slice(i, i + 400).forEach((w) => w(batch));
    await batch.commit();
  }
}

async function main() {
  const brandDocs = (await brands.get()).docs.filter((d) => d.id !== "sparecode-demo" && OFFERS[d.id]);
  const now = Date.now();
  const writes: Array<(b: FirebaseFirestore.WriteBatch) => void> = [];

  // Retire the four earliest hand-made demo listings so everything comes from this script.
  for (const old of ["demo-swiggy", "demo-myntra", "demo-makemytrip", "demo-bookmyshow"]) {
    writes.push((b) => b.delete(listings.doc(old)));
    writes.push((b) => b.delete(listingSecrets.doc(old)));
  }

  const perCategory: Record<string, number> = {};
  let endingSoon = 0;
  for (let n = 1; n <= LISTINGS; n++) {
    const doc = brandDocs[(n - 1) % brandDocs.length];
    const brand = doc.data();
    const [title, price] = pick(OFFERS[doc.id]);
    // The first dozen expire within 72 hours so "Ending soon" has content.
    const expiresIn = n <= 12 ? (6 + rand() * 60) * 60 * 60 * 1000 : (3 + rand() * 42) * DAY;
    if (expiresIn < 3 * DAY) endingSoon++;
    const code = `${prefixFor(doc.id)}${suffix(5)}`;
    const id = `demo-${n}`;
    perCategory[brand.category] = (perCategory[brand.category] ?? 0) + 1;
    const listing = {
      sellerId: "demo-seller",
      sellerName: pick(SELLERS),
      brandId: doc.id,
      brandName: brand.name,
      brandLogoUrl: brand.logoUrl ?? "",
      brandColor: brand.color ?? "",
      official: false,
      verified: rand() < 0.25,
      isTest: true,
      title,
      description: "Single use. Valid on the brand's app or website. Not valid with other offers.",
      category: brand.category,
      price: Math.max(19, Math.min(1499, Math.round(price * (0.85 + rand() * 0.3)))),
      expiresAt: Timestamp.fromMillis(now + expiresIn),
      status: "ACTIVE",
      buyerId: null,
      reservedBy: null,
      reservedUntil: null,
      razorpayOrderId: null,
      createdAt: Timestamp.fromMillis(now - rand() * 7 * DAY),
    };
    const hash = codeHashId(doc.id, code);
    writes.push((b) => b.set(listings.doc(id), listing));
    writes.push((b) => b.set(listingSecrets.doc(id), {code, sellerId: "demo-seller", proofPath: ""}));
    writes.push((b) => b.set(codeHashes.doc(hash), {listingId: id, createdAt: Timestamp.now()}));
    writes.push((b) => b.set(demoCodes.doc(hash), {brandId: doc.id, code, used: true}));
  }

  // Unused genuine codes testers can try in the sell flow.
  const spare: Array<[string, string, string]> = [];
  for (const doc of brandDocs) {
    for (let i = 1; i <= SPARE_CODES_PER_BRAND; i++) spare.push([doc.id, doc.data().name, `${prefixFor(doc.id)}TRY${i}${suffix(3)}`]);
  }
  // Only create missing ones, so re-running never revives a code a tester already used.
  const existing = await db.getAll(...spare.map(([id, , code]) => demoCodes.doc(codeHashId(id, code))));
  spare.forEach(([id, , code], i) => {
    if (!existing[i].exists) writes.push((b) => b.set(demoCodes.doc(codeHashId(id, code)), {brandId: id, code, used: false}));
  });
  await commit(writes);

  const table = spare.map(([, brand, code]) => `| ${brand} | \`${code}\` |`).join("\n");
  writeFileSync(join(__dirname, "../../../DEMO_CODES.md"),
    "# Demo coupon codes\n\n" +
    "Use these to try the sell flow. Each works once; after it's listed it counts as used. " +
    "Any other code is rejected by the coupon checker as fake.\n\n| Brand | Code |\n|---|---|\n" + table + "\n");

  const live = await listings.where("status", "==", "ACTIVE").get();
  const unused = await demoCodes.where("used", "==", false).get();
  console.log(JSON.stringify({projectId, seeded: LISTINGS, perCategory, endingSoon, activeListings: live.size, unusedDemoCodes: unused.size}));
}

main().catch((e) => {
  console.error(e);
  process.exit(1);
});
