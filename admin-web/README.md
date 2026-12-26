# SplitStay Admin Web

Separate React + TypeScript admin console using Firebase Auth and Firestore. No Cloud Functions or Android runtime changes.

Modules: overview; users with reasoned suspend/reactivate; owner KYC review; property inventory; booking oversight; read-only token/rent payment attempts; rent cycles; support triage; announcements; CSV reports; append-only audit log.

## Spark limitation
Cloud Storage for Firebase requires Blaze. This project remains on Spark, so the portal does not upload PAN/Aadhaar or property documents. It warns reviewers not to approve based on Android file-picker indicators. Do not store document bytes in Firestore as a workaround. A separate storage provider requires a privacy/security/retention review.

## Setup
1. Register a separate Web App in Firebase Console for project splitstay-7b551; do not replace the Android app.
2. Copy its config into admin-web/.env.local using .env.example. Keep .env.local private.
3. Manually provision users/{AUTH_UID} with role ADMIN and accountStatus ACTIVE after verifying admin email.
4. Deploy this branch's Firestore rules before using the portal.
5. Run npm install and npm run dev from admin-web. Build with npm run build.
6. Build then run firebase deploy --only hosting from repository root. Firebase Hosting uses Spark quotas.

Security: verified Firebase email and ADMIN profile required; Firestore rules independently authorize access. Admin actions require reasons and create audit records. No service-account credential is shipped to browser. Booking/payment/rent are read-only. CSV files contain personal data and must be protected.

Integration boundaries: Android still needs announcement inbox and complaint submission UI for end-to-end use. Property moderation is inspection-only because Android listing does not consume moderation state. CSV exports are bounded to latest loaded records.
