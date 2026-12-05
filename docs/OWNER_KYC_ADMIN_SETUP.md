# Owner KYC review setup

The owner application metadata is stored in Firestore. This workflow does not upload identity documents or property photos; the Android file picker currently selects files on the owner's device only. Reviewers must not treat the selection flags or photo count as proof of identity or property ownership.

## Provision the first administrator

There is intentionally no client-side admin registration.

1. In Firebase Console, create the administrator's email/password account in Authentication.
2. Verify that administrator's email address, then copy the Firebase Authentication user's UID.
3. In Firestore, create `users/{UID}` manually with these fields:

| Field | Value |
|---|---|
| `uid` | The exact Authentication UID |
| `email` | The administrator's email |
| `fullName` | Administrator's display name |
| `phoneNumber` | Empty string or verified contact number |
| `role` | `ADMIN` |
| `accountStatus` | `ACTIVE` |
| `propertyName` | Empty string |

4. Publish the repository's Firestore rules.
5. Sign in through the normal email/password login screen. The app recognizes the protected `ADMIN` profile and opens the review dashboard.

Do not create an admin profile through the app. Firestore rules reject client registration with the `ADMIN` role and deny client writes to an existing admin profile.

## Owner review flow

- An email-verified owner submits the application metadata and their profile moves to `PENDING_APPROVAL` in the same Firestore batch.
- Only an enabled admin profile can list pending applications.
- Approval/rejection and the owner's `accountStatus` update must succeed atomically.
- Approved owners become `APPROVED`; rejected owners become `REJECTED`.
- Owners can read only their own application. Administrators can list and review applications.

## Important limitation

The app does not currently upload the selected PAN/Aadhaar file or property images. The KYC dashboard displays this limitation prominently. Do not approve an owner based only on the metadata in the app. A secure in-app document upload and review flow is a separate feature and must be evaluated against the project's Firebase Spark/storage constraints before implementation.
