import {getAuth} from "firebase-admin/auth";
import {initScriptApp} from "./admin-app";

async function main() {
  const email = process.argv[2];
  if (!email) throw new Error("Usage: npm run make-admin -- <email>");
  initScriptApp();
  const user = await getAuth().getUserByEmail(email);
  await getAuth().setCustomUserClaims(user.uid, {...user.customClaims, admin: true});
  console.log(`${email} is now an admin. They need to sign out and back in.`);
}

main().catch((e) => {
  console.error(e.message ?? e);
  process.exit(1);
});
