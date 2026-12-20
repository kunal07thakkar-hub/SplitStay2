# SplitStay trusted FCM sender

This Worker is an optional, Firebase-Spark-compatible external sender. It uses Firebase Cloud Messaging HTTP v1 and Firestore REST with a Google service account. No service-account key or FCM server credential is shipped in the Android app.

## What it does

- Accepts a server-to-server request at POST /send protected by SPLITSTAY_WEBHOOK_SECRET.
- Writes the notification to users/{recipientUid}/notifications so it appears in the app inbox.
- Reads that user's registered Android device tokens from users/{recipientUid}/devices.
- Sends data-only FCM messages so SplitStayFirebaseMessagingService can display the push.
- Removes device-token documents when FCM reports an unregistered token.
- A one-minute Cloudflare Cron Trigger checks booking state changes and sends notifications for owner decisions, token-payment updates, move-out requests, extension requests, cancellations, completions and rent-cycle payment/status changes. The first poll records a baseline; later changes generate notifications.

## Deploy

1. Create a Cloudflare account and install Wrangler.
2. In Google Cloud for Firebase project splitstay-7b551, enable the Firebase Cloud Messaging API and Cloud Firestore API.
3. Create a dedicated service account. Grant only the permissions needed to read Firestore device-token documents, create notification documents, and send FCM messages (Cloud Datastore/Firestore access plus Firebase Cloud Messaging API Admin).
4. Store the complete service-account JSON as a Worker secret:
   `wrangler secret put FIREBASE_SERVICE_ACCOUNT_JSON`
5. Create a long random webhook secret and store it:
   `wrangler secret put SPLITSTAY_WEBHOOK_SECRET`
6. Create a Cloudflare KV namespace with `wrangler kv namespace create BOOKING_STATE` and replace `REPLACE_WITH_KV_NAMESPACE_ID` in `wrangler.toml` with the returned namespace ID.
7. From this folder run `wrangler deploy`.
8. Keep both secrets private. Never add them to GitHub, app resources, BuildConfig, or the Android client.

## Request

Only a trusted server-side event processor should call this endpoint. Do not call it directly from the Android app or embed the webhook secret in the APK.

```http
POST /send
Authorization: Bearer <SPLITSTAY_WEBHOOK_SECRET>
Content-Type: application/json

{
  "recipientUid": "Firebase-user-uid",
  "title": "Booking update",
  "body": "Your booking status has changed.",
  "type": "BOOKING_UPDATE",
  "route": "STUDENT_BOOKINGS"
}
```

Allowed types: BOOKING_UPDATE, PAYMENT_UPDATE, RENT_UPDATE, PROPERTY_UPDATE, GENERAL.

Allowed routes: STUDENT_BOOKINGS, OWNER_BOOKINGS, STUDENT_RENT, OWNER_RENT, STUDENT_INQUIRIES, OWNER_INQUIRIES, OWNER_PROPERTIES, or an empty route.

## Important integration boundary

The scheduled booking poller uses the dedicated KV namespace to remember each booking's last notification-relevant state. It does not require Firebase Cloud Functions and is compatible with Firebase Spark. It monitors booking/token-payment state fields and rent-cycle payment/status changes. The manual `/send` endpoint remains restricted to trusted server-side callers. Do not embed the webhook secret in the Android app.
