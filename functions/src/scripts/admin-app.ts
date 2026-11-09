import {readFileSync} from "node:fs";
import {join} from "node:path";
import {initializeApp} from "firebase-admin/app";

/** Initialises firebase-admin for local scripts using application default credentials. */
export function initScriptApp() {
  let projectId = process.env.GCLOUD_PROJECT ?? process.env.GOOGLE_CLOUD_PROJECT;
  if (!projectId) {
    try {
      projectId = JSON.parse(readFileSync(join(__dirname, "../../../.firebaserc"), "utf8")).projects?.default;
    } catch {
      // Fall through to the error below.
    }
  }
  if (!projectId) throw new Error("Run `firebase use <project-id>` or set GCLOUD_PROJECT first");
  process.env.GCLOUD_PROJECT = projectId;
  initializeApp({projectId});
  return projectId;
}
