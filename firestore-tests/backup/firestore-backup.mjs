import { mkdir, writeFile } from "node:fs/promises";
import { dirname, resolve } from "node:path";
import { applicationDefault, initializeApp } from "firebase-admin/app";
import { getFirestore, Timestamp, GeoPoint } from "firebase-admin/firestore";

const projectId = process.env.FIREBASE_PROJECT_ID;
const outputPath = resolve(process.argv[2] || `splitstay-firestore-backup-${new Date().toISOString().replaceAll(":", "-")}.json`);

if (!projectId) {
    throw new Error("Set FIREBASE_PROJECT_ID to the Firebase project you intend to back up.");
}

initializeApp({
    credential: applicationDefault(),
    projectId
});
const db = getFirestore();

function encode(value) {
    if (value instanceof Timestamp) {
        return { __splitstayType: "timestamp", seconds: value.seconds, nanoseconds: value.nanoseconds };
    }
    if (value instanceof GeoPoint) {
        return { __splitstayType: "geopoint", latitude: value.latitude, longitude: value.longitude };
    }
    if (value && typeof value.path === "string" && typeof value.get === "function") {
        return { __splitstayType: "reference", path: value.path };
    }
    if (Buffer.isBuffer(value)) {
        return { __splitstayType: "bytes", base64: value.toString("base64") };
    }
    if (Array.isArray(value)) return value.map(encode);
    if (value && typeof value === "object") {
        return Object.fromEntries(Object.entries(value).map(([key, child]) => [key, encode(child)]));
    }
    return value;
}

async function exportCollection(collectionRef) {
    const snapshot = await collectionRef.get();
    const documents = [];

    for (const document of snapshot.docs) {
        const subcollections = await document.ref.listCollections();
        const exportedSubcollections = [];
        for (const subcollection of subcollections) {
            exportedSubcollections.push(await exportCollection(subcollection));
        }

        documents.push({
            path: document.ref.path,
            data: encode(document.data()),
            subcollections: exportedSubcollections
        });
    }

    return {
        path: collectionRef.path,
        documents
    };
}

const collections = await db.listCollections();
const exportedCollections = [];
for (const collection of collections) {
    exportedCollections.push(await exportCollection(collection));
}

const backup = {
    format: "splitstay-firestore-backup-v1",
    projectId,
    exportedAt: new Date().toISOString(),
    rootCollections: exportedCollections
};

await mkdir(dirname(outputPath), { recursive: true });
await writeFile(outputPath, JSON.stringify(backup, null, 2), { mode: 0o600 });
console.log(`Backup complete: ${outputPath}`);
console.log(`Project: ${projectId}; top-level collections: ${exportedCollections.length}`);
