# SplitStay Firebase release readiness

This guide records the Firebase setup that must be completed in the Firebase / Google Play consoles. The app code alone cannot complete these account-owned steps.

## Current Firebase project and plan

- Current project alias: `default`
- Current project ID: `splitstay-7b551`
- The app is designed to remain compatible with the Firebase Spark plan.
- Do not add scheduled Cloud Functions or upgrade the Firebase plan as part of this release.

## App Check

The Android app now installs App Check before the app's Firebase features are used:

- Debug builds use the App Check debug provider.
- Non-debug builds use the Play Integrity provider.
- App Check enforcement is intentionally not enabled by this code change.

Before enabling enforcement:

1. In Google Play Console, link the app to the same Google Cloud project used by Firebase and enable the Play Integrity API.
2. In Firebase Console, open **Security > App Check** and register the Android app with the Play Integrity provider.
3. Match the Play Integrity verdict requirements to the distribution channel. For an APK distributed only outside Google Play, do not require the `PLAY_RECOGNIZED` or `LICENSED` labels; choose an appropriate device-integrity policy instead. The default Play-recognition requirement can block legitimate sideloaded installs.
4. Register the SHA-256 fingerprints for the actual debug and release signing certificates.
5. Install a debug build, read its App Check debug token from Logcat, and register that token in the Firebase App Check debug-token settings.
6. Test sign-in, Firestore reads/writes, booking, rent, and payment verification with enforcement still disabled.
7. Test a release-signed APK/AAB distributed through the intended channel.
8. Enable enforcement for one Firebase product at a time only after the above tests pass. Keep a rollback path.

Do not enable enforcement before registering the real signing fingerprints and debug token. A missing or mismatched registration can block legitimate app traffic.

## Crashlytics

Crashlytics SDK and Gradle plugin integration are included in the Android app. To start receiving reports:

1. Open Firebase Console for `splitstay-7b551`.
2. Enable Crashlytics for the Android app.
3. Build and install a release-signed build with network access.
4. Trigger and verify a test crash only in a dedicated test build/device, never in a production user's session.
5. Confirm the crash appears in the Crashlytics dashboard before treating monitoring as operational.

Analytics is not added solely for Crashlytics; breadcrumb analytics can be considered separately if the project later chooses to enable Google Analytics.

## Separate development and production Firebase environments

The repository currently points at the production project and contains its Google Services configuration. A real staging environment requires a second Firebase project and a separately registered Android app. Those resources cannot safely be fabricated in source control.

Before enabling Gradle environment flavors:

1. Create a separate Firebase project for development/testing.
2. Register `com.splitstay.app.dev` in that project and download its `google-services.json`.
3. Keep the existing production app registration and configuration unchanged.
4. Store the development configuration at `app/src/dev/google-services.json` and the production configuration at `app/src/prod/google-services.json`.
5. Add matching Firebase CLI aliases to `.firebaserc` only after the project IDs are known.
6. Keep Firestore rules and indexes deployed independently to each project and run the security test suite against the emulator before deployment.

Do not point test builds at production data. Do not commit service-account keys or other private credentials.

## Owner UPI profile verification

The current app validates UPI ID shape and stores owner-entered payee/QR details. That is **not bank-account or VPA ownership verification**. Genuine verification requires a supported UPI/PSP/bank verification provider and credentials. Do not label a profile "verified" based only on a syntactically valid UPI ID or an uploaded QR image.

Until a provider is selected, students should treat the UPI details as owner-provided and confirm the payee name before paying.

## Backups and recovery on Spark

No scheduled Cloud Function or paid scheduled export is introduced. A backup must be performed manually by an authorized operator using a secure local environment and an appropriately scoped Firebase Admin credential. Keep the credential outside the repository, encrypt the resulting backup, restrict access, and periodically test restoring into a separate non-production project.

A recursive local backup and guarded restore utility is included under `firestore-tests/backup`. It uses Firebase Admin credentials supplied by the operator; no service-account key is stored in the repository.

PowerShell example for a backup:

```powershell
cd .\firestore-tests
npm install
$env:FIREBASE_PROJECT_ID = "splitstay-7b551"
$env:GOOGLE_APPLICATION_CREDENTIALS = "C:\\secure\\splitstay-admin.json"
npm run backup -- ..\\backups\\splitstay-manual-backup.json
```

Restore only into a separate test/staging project after checking the backup and target:

```powershell
$env:FIREBASE_PROJECT_ID = "<your-staging-project-id>"
$env:ALLOW_RESTORE = "YES"
npm run restore -- ..\\backups\\splitstay-manual-backup.json
```

The restore utility refuses the production project by default. It upserts documents at their original paths and does not delete target documents absent from the backup. A restore test should confirm the important top-level collections and nested booking subcollections (payment attempts, rent cycles, and rent payment attempts). Never test restore against the production project. Keep credentials outside the repository, encrypt backup files, restrict access, and use a least-privilege service account.

## Device and release validation

Automated CI cannot replace tests on the actual Android devices and real Firebase project. Before release, test:

- Student and owner sign-in, email verification, and role restrictions.
- Booking request, owner approval/rejection, token deadline expiry, retry deadline expiry, and submitted-payment review.
- Confirm that submitted or unresolved payments never trigger automatic bed release.
- Student cancellation and retry of a partially completed bed release.
- Rent-cycle generation, token credit, carry-forward, rent payment submission/rejection/verification, and payment history.
- UPI QR rendering on real devices and invalid/unavailable QR URLs.
- Offline/poor-network recovery and app relaunch after interrupted operations.
- App Check debug and release provider behavior before enabling enforcement.
- Crashlytics report arrival from a test crash.

Push notifications and embedded in-app property maps remain outside the current release scope.
