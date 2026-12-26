import { readFile } from "node:fs/promises";
import { resolve } from "node:path";
import { applicationDefault, initializeApp } from "firebase-admin/app";
import { getFirestore, Timestamp, GeoPoint } from "firebase-admin/firestore";

const backupPath = resolve(process.argv[2] || "");
const projectId = process.env.FIREBASE_PROJECT_ID;
const allowRestore = process.env.ALLOW_RESTORE === "YES";
const allowProductionRestore = process.env.ALLOW_PRODUCTION_RESTORE === "YES";
const productionProjectId = "splitstay-7b551";

if (!process.argv[2]) {
    throw new Error("Usage: npm run restore -- <backup-file>. Set FIREBASE_PROJECT_ID to the restore target.");
}
if (!projectId) {
    throw new Error("Set FIREBASE_PROJECT_ID to the Firebase project you intend to restore into.");
}
if (!allowRestore) {
    throw new Error("Restore is disabled by default. Set ALLOW_RESTORE=YES after verifying the target project.");
}
if (projectId === productionProjectId && !allowProductionRestore) {
    throw new Error("Restoring into production is blocked. Use a separate test project or explicitly set ALLOW_PRODUCTION_RESTORE=YES.");
}

const backup = JSON.parse(await readFile(backupPath, "utf8"));
if (backup.format !== "splitstay-firestore-backup-v1" ||
    !Array.isArray(backup.rootCollections)) {
    throw new Error("The selected file is not a supported SplitStay Firestore backup.");
}

initializeApp({
    credential: applicationDefault(),
    projectId
});
const db = getFirestore();

function decode(value) {
    if (Array.isArray(value)) return value.map(decode);
    if (value && typeof value === "object") {
        switch (value.__splitstayType) {
            case "timestamp":
                return new Timestamp(value.seconds, value.nanoseconds);
            case "geopoint":
                return new GeoPoint(value.latitude, value.longitude);
            case "reference":
                return db.doc(value.path);
            case "bytes":
                return Buffer.from(value.base64, "base64");
            default:
                return Object.fromEntries(
                    Object.entries(value).map(([key, child]) => [key, decode(child)])
                );
        }
    }
    return value;
}

let written = 0;
async function restoreCollection(collection) {
    for (const document of collection.documents || []) {
        await db.doc(document.path).set(decode(document.data));
        written += 1;
        for (const subcollection of document.subcollections || []) {
            await restoreCollection(subcollection);
        }
    }
}

console.log(`Restore source: ${backup.projectId}`);
console.log(`Restore target: ${projectId}`);
console.log("Restore writes documents; it does not delete target documents absent from the backup.");
for (const collection of backup.rootCollections) {
    await restoreCollection(collection);
}
console.log(`Restore complete. Documents written: ${written}`);
