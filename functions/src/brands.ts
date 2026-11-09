import {FieldValue} from "firebase-admin/firestore";
import {HttpsError, onCall} from "firebase-functions/v2/https";
import {EMAIL, brands, db, faviconFor, matches, optionalText, requireAdmin, requireAuth, text} from "./common";

const applications = db.collection("brandApplications");

export const slugify = (name: string) =>
  name.toLowerCase().replace(/['’]/g, "").replace(/&/g, "and").replace(/[^a-z0-9]+/g, "-").replace(/^-+|-+$/g, "").slice(0, 60);

export const applyBrandPartner = onCall(async (req) => {
  const uid = requireAuth(req);
  const d = req.data ?? {};
  const application = {
    uid,
    brandName: text(d.brandName, "Brand name", 2, 80),
    website: matches(d.website, /^(https?:\/\/)?[\w.-]+\.[a-z]{2,}(\/.*)?$/i, "Enter a valid website"),
    contactName: text(d.contactName, "Contact name", 2, 100),
    contactEmail: matches(d.contactEmail, EMAIL, "Enter a valid email"),
    phone: matches(d.phone, /^\+?[\d\s-]{8,16}$/, "Enter a valid phone number"),
    message: optionalText(d.message, "Message", 1000),
    status: "PENDING",
    createdAt: FieldValue.serverTimestamp(),
  };
  const pending = await applications.where("uid", "==", uid).where("status", "==", "PENDING").limit(1).get();
  if (!pending.empty) throw new HttpsError("already-exists", "You already have an application under review");
  const ref = await applications.add(application);
  return {applicationId: ref.id};
});

export const approveBrandApplication = onCall(async (req) => {
  requireAdmin(req);
  const applicationId = text(req.data?.applicationId, "applicationId", 1, 128);
  const approve = req.data?.approve === true;
  const ref = applications.doc(applicationId);
  const app = (await ref.get()).data();
  if (!app) throw new HttpsError("not-found", "Application not found");
  if (app.status !== "PENDING") throw new HttpsError("failed-precondition", "Application already reviewed");

  let brandId: string | null = null;
  if (approve) {
    brandId = slugify(app.brandName);
    const brandRef = brands.doc(brandId);
    // Never hand an existing brand to an applicant; that brand's admins must add people themselves.
    if ((await brandRef.get()).exists) {
      throw new HttpsError("already-exists", `A brand with the id "${brandId}" already exists. Reject this application or rename the brand first.`);
    }
    const website = /^https?:\/\//.test(app.website) ? app.website : `https://${app.website}`;
    await brandRef.create({
      name: app.brandName,
      logoUrl: faviconFor(website),
      color: "",
      category: "Other",
      website,
      featured: false,
      verifier: "none",
      verifierUrl: null,
      adminUids: [app.uid],
    });
  }
  await ref.update({status: approve ? "APPROVED" : "REJECTED", brandId, reviewedAt: FieldValue.serverTimestamp()});
  return {brandId};
});
