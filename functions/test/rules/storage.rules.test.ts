import {readFileSync} from "node:fs";
import {resolve} from "node:path";
import {
  RulesTestEnvironment, assertFails, assertSucceeds, initializeTestEnvironment,
} from "@firebase/rules-unit-testing";
import {getBytes, ref, uploadBytes} from "firebase/storage";
import {afterAll, beforeAll, beforeEach, describe, it} from "vitest";

let env: RulesTestEnvironment;
const OWNER = "owner1";
const OTHER = "other1";
const small = new Uint8Array([1, 2, 3]);
const jpeg = {contentType: "image/jpeg"};

const storage = (uid?: string) => (uid ? env.authenticatedContext(uid) : env.unauthenticatedContext()).storage();

beforeAll(async () => {
  env = await initializeTestEnvironment({
    projectId: "demo-sparecode",
    storage: {rules: readFileSync(resolve(__dirname, "../../../storage.rules"), "utf8")},
  });
});
afterAll(() => env.cleanup());

beforeEach(async () => {
  await env.clearStorage();
  await env.withSecurityRulesDisabled(async (ctx) => {
    await uploadBytes(ref(ctx.storage(), `proofs/${OWNER}/coupon.jpg`), small, jpeg);
    await uploadBytes(ref(ctx.storage(), `avatars/${OWNER}.jpg`), small, jpeg);
    await uploadBytes(ref(ctx.storage(), "updates/app.apk"), small, {contentType: "application/octet-stream"});
  });
});

describe("proofs", () => {
  it("owner can upload and read their proof", async () => {
    await assertSucceeds(uploadBytes(ref(storage(OWNER), `proofs/${OWNER}/new.jpg`), small, jpeg));
    await assertSucceeds(getBytes(ref(storage(OWNER), `proofs/${OWNER}/coupon.jpg`)));
  });
  it("others and anonymous cannot read or write someone's proofs", async () => {
    await assertFails(getBytes(ref(storage(OTHER), `proofs/${OWNER}/coupon.jpg`)));
    await assertFails(getBytes(ref(storage(), `proofs/${OWNER}/coupon.jpg`)));
    await assertFails(uploadBytes(ref(storage(OTHER), `proofs/${OWNER}/x.jpg`), small, jpeg));
    await assertFails(uploadBytes(ref(storage(), `proofs/${OWNER}/x.jpg`), small, jpeg));
  });
  it("rejects non-images", async () => {
    await assertFails(uploadBytes(ref(storage(OWNER), `proofs/${OWNER}/x.pdf`), small, {contentType: "application/pdf"}));
  });
  it("rejects files of 5 MB or more", async () => {
    const big = new Uint8Array(5 * 1024 * 1024);
    await assertFails(uploadBytes(ref(storage(OWNER), `proofs/${OWNER}/big.jpg`), big, jpeg));
  });
});

describe("avatars", () => {
  it("any signed-in user can read, anonymous cannot", async () => {
    await assertSucceeds(getBytes(ref(storage(OTHER), `avatars/${OWNER}.jpg`)));
    await assertFails(getBytes(ref(storage(), `avatars/${OWNER}.jpg`)));
  });
  it("owner can write {uid}.jpg and files under avatars/{uid}/", async () => {
    await assertSucceeds(uploadBytes(ref(storage(OWNER), `avatars/${OWNER}.jpg`), small, jpeg));
    await assertSucceeds(uploadBytes(ref(storage(OWNER), `avatars/${OWNER}/v2.jpg`), small, jpeg));
  });
  it("cannot overwrite someone else's avatar", async () => {
    await assertFails(uploadBytes(ref(storage(OTHER), `avatars/${OWNER}.jpg`), small, jpeg));
    await assertFails(uploadBytes(ref(storage(OTHER), `avatars/${OWNER}/v2.jpg`), small, jpeg));
  });
  it("rejects non-images and files of 3 MB or more", async () => {
    await assertFails(uploadBytes(ref(storage(OWNER), `avatars/${OWNER}.jpg`), small, {contentType: "text/html"}));
    const big = new Uint8Array(3 * 1024 * 1024);
    await assertFails(uploadBytes(ref(storage(OWNER), `avatars/${OWNER}.jpg`), big, jpeg));
  });
});

describe("updates", () => {
  it("anyone can download, nobody can upload", async () => {
    await assertSucceeds(getBytes(ref(storage(), "updates/app.apk")));
    await assertFails(uploadBytes(ref(storage(OWNER), "updates/evil.apk"), small));
  });
});
