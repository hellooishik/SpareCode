import {initScriptApp} from "./admin-app";

const projectId = initScriptApp();

// Imported after init so common.ts reuses the script's app.
const {brands, faviconFor} = require("../common") as typeof import("../common");

type Seed = [id: string, name: string, domain: string, category: string, color: string, featured: boolean];

const seeds: Seed[] = [
  ["swiggy", "Swiggy", "swiggy.com", "Food", "#FC8019", true],
  ["zomato", "Zomato", "zomato.com", "Food", "#E23744", true],
  ["myntra", "Myntra", "myntra.com", "Shopping", "#FF3F6C", true],
  ["amazon", "Amazon", "amazon.in", "Shopping", "#FF9900", true],
  ["flipkart", "Flipkart", "flipkart.com", "Shopping", "#2874F0", true],
  ["ajio", "AJIO", "ajio.com", "Shopping", "#2C4152", false],
  ["nykaa", "Nykaa", "nykaa.com", "Shopping", "#FC2779", true],
  ["bigbasket", "BigBasket", "bigbasket.com", "Food", "#84C225", false],
  ["blinkit", "Blinkit", "blinkit.com", "Food", "#F8CB46", true],
  ["zepto", "Zepto", "zeptonow.com", "Food", "#5A189A", false],
  ["makemytrip", "MakeMyTrip", "makemytrip.com", "Travel", "#E7322B", true],
  ["uber", "Uber", "uber.com", "Travel", "#000000", false],
  ["ola", "Ola", "olacabs.com", "Travel", "#B5D334", false],
  ["bookmyshow", "BookMyShow", "bookmyshow.com", "Entertainment", "#F84464", false],
  ["dominos", "Domino's", "dominos.co.in", "Food", "#006491", false],
  ["pizza-hut", "Pizza Hut", "pizzahut.co.in", "Food", "#C8102E", false],
  ["kfc", "KFC", "online.kfc.co.in", "Food", "#A3080C", false],
  ["croma", "Croma", "croma.com", "Electronics", "#00A99D", false],
  ["tata-cliq", "Tata CLiQ", "tatacliq.com", "Shopping", "#DA1C5C", false],
  ["lenskart", "Lenskart", "lenskart.com", "Shopping", "#000042", false],
];

async function main() {
  const writes = seeds.map(([id, name, domain, category, color, featured]) =>
    brands.doc(id).set({
      name,
      logoUrl: faviconFor(domain),
      color,
      category,
      website: `https://${domain}`,
      featured,
      verifier: "none",
      verifierUrl: null,
    }, {merge: true}));
  // Catch-all so sellers can list brands that aren't in the catalog yet.
  writes.push(brands.doc("other").set({
    name: "Other brand",
    logoUrl: "",
    color: "#6B6880",
    category: "Other",
    website: "",
    featured: false,
    verifier: "none",
    verifierUrl: null,
  }, {merge: true}));
  writes.push(brands.doc("sparecode-demo").set({
    name: "SpareCode Demo",
    logoUrl: "",
    color: "#6750A4",
    category: "Other",
    website: "",
    featured: false,
    verifier: "demo",
    verifierUrl: null,
  }, {merge: true}));
  await Promise.all(writes);
  // Only add adminUids where missing so re-seeding keeps brand admins.
  const snap = await brands.get();
  await Promise.all(snap.docs.filter((d) => !d.data().adminUids).map((d) => d.ref.update({adminUids: []})));
  console.log(`Seeded ${writes.length} brands into ${projectId}`);
}

main().catch((e) => {
  console.error(e);
  process.exit(1);
});
