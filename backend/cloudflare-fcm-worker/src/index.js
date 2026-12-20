const allowedRoutes = new Set([
  "", "STUDENT_BOOKINGS", "OWNER_BOOKINGS", "STUDENT_RENT",
  "OWNER_RENT", "STUDENT_INQUIRIES", "OWNER_INQUIRIES", "OWNER_PROPERTIES"
]);

function base64Url(value) {
  const bytes = typeof value === "string" ? new TextEncoder().encode(value) : new Uint8Array(value);
  let binary = "";
  for (const byte of bytes) binary += String.fromCharCode(byte);
  return btoa(binary).replace(/=/g, "").replace(/\+/g, "-").replace(/\//g, "_");
}

function pemToArrayBuffer(pem) {
  const body = pem.replace(/-----BEGIN PRIVATE KEY-----/g, "")
    .replace(/-----END PRIVATE KEY-----/g, "").replace(/\s/g, "");
  const binary = atob(body);
  const bytes = new Uint8Array(binary.length);
  for (let i = 0; i < binary.length; i++) bytes[i] = binary.charCodeAt(i);
  return bytes.buffer;
}

async function accessToken(serviceAccount) {
  const now = Math.floor(Date.now() / 1000);
  const header = base64Url(JSON.stringify({ alg: "RS256", typ: "JWT" }));
  const claim = base64Url(JSON.stringify({
    iss: serviceAccount.client_email,
    scope: "https://www.googleapis.com/auth/firebase.messaging https://www.googleapis.com/auth/datastore",
    aud: serviceAccount.token_uri,
    iat: now,
    exp: now + 3600
  }));
  const unsigned = header + "." + claim;
  const key = await crypto.subtle.importKey(
    "pkcs8",
    pemToArrayBuffer(serviceAccount.private_key),
    { name: "RSASSA-PKCS1-v1_5", hash: "SHA-256" },
    false,
    ["sign"]
  );
  const signature = await crypto.subtle.sign("RSASSA-PKCS1-v1_5", key, new TextEncoder().encode(unsigned));
  const assertion = unsigned + "." + base64Url(signature);
  const response = await fetch(serviceAccount.token_uri, {
    method: "POST",
    headers: { "content-type": "application/x-www-form-urlencoded" },
    body: new URLSearchParams({
      grant_type: "urn:ietf:params:oauth:grant-type:jwt-bearer",
      assertion
    })
  });
  if (!response.ok) throw new Error("Google OAuth token exchange failed: " + response.status);
  return (await response.json()).access_token;
}

async function firestoreRequest(url, token, options = {}) {
  const response = await fetch(url, {
    ...options,
    headers: {
      authorization: "Bearer " + token,
      "content-type": "application/json",
      ...(options.headers || {})
    }
  });
  if (!response.ok) throw new Error("Firestore request failed: " + response.status + " " + await response.text());
  return response.status === 204 ? null : response.json();
}

async function sendNotification(request, env) {
  const body = await request.json();
  const recipientUid = String(body.recipientUid || "");
  const title = String(body.title || "").trim().slice(0, 100);
  const messageBody = String(body.body || "").trim().slice(0, 500);
  const type = String(body.type || "GENERAL");
  const route = String(body.route || "");

  if (!recipientUid || recipientUid.length > 128 || !title || !messageBody ||
      !["BOOKING_UPDATE", "PAYMENT_UPDATE", "RENT_UPDATE", "PROPERTY_UPDATE", "GENERAL"].includes(type) ||
      !allowedRoutes.has(route)) {
    return Response.json({ error: "Invalid notification payload." }, { status: 400 });
  }

  const serviceAccount = JSON.parse(env.FIREBASE_SERVICE_ACCOUNT_JSON);
  const projectId = env.FIREBASE_PROJECT_ID || serviceAccount.project_id;
  if (projectId !== serviceAccount.project_id) {
    return Response.json({ error: "Firebase project configuration mismatch." }, { status: 500 });
  }
  const token = await accessToken(serviceAccount);
  const base = "https://firestore.googleapis.com/v1/projects/" + projectId +
    "/databases/(default)/documents";
  const deviceCollection = base + "/users/" + encodeURIComponent(recipientUid) + "/devices";
  const devices = await firestoreRequest(deviceCollection + "?pageSize=100", token);
  const notificationId = crypto.randomUUID();
  const notificationUrl = base + "/users/" + encodeURIComponent(recipientUid) +
    "/notifications?documentId=" + notificationId;
  await firestoreRequest(notificationUrl, token, {
    method: "POST",
    body: JSON.stringify({
      fields: {
        title: { stringValue: title },
        body: { stringValue: messageBody },
        type: { stringValue: type },
        route: { stringValue: route },
        read: { booleanValue: false },
        createdAt: { timestampValue: new Date().toISOString() }
      }
    })
  });

  const tokens = (devices.documents || []).map(document => ({
    name: document.name,
    token: document.fields?.token?.stringValue
  })).filter(device => device.token);
  const results = await Promise.all(tokens.map(async device => {
    const response = await fetch(
      "https://fcm.googleapis.com/v1/projects/" + projectId + "/messages:send",
      {
        method: "POST",
        headers: {
          authorization: "Bearer " + token,
          "content-type": "application/json"
        },
        body: JSON.stringify({
          message: {
            token: device.token,
            data: { title, body: messageBody, type, route },
            android: { priority: "HIGH" }
          }
        })
      }
    );
    if (!response.ok) {
      const errorText = await response.text();
      if (response.status === 404 || errorText.includes("UNREGISTERED")) {
        await firestoreRequest("https://firestore.googleapis.com/v1/" + device.name, token, { method: "DELETE" });
      }
      return { success: false, status: response.status };
    }
    return { success: true };
  }));

  return Response.json({
    notificationId,
    registeredDevices: tokens.length,
    sent: results.filter(result => result.success).length,
    failed: results.filter(result => !result.success).length
  });
}

async function pollBookingChanges(env) {
  const serviceAccount = JSON.parse(env.FIREBASE_SERVICE_ACCOUNT_JSON);
  const projectId = env.FIREBASE_PROJECT_ID || serviceAccount.project_id;
  const token = await accessToken(serviceAccount);
  const base = "https://firestore.googleapis.com/v1/projects/" + projectId +
    "/databases/(default)/documents";
  let deploymentStartedAt = await env.BOOKING_STATE.get("deployment-started-at");
  if (!deploymentStartedAt) {
    deploymentStartedAt = new Date().toISOString();
    await env.BOOKING_STATE.put("deployment-started-at", deploymentStartedAt);
  }
  let pageToken = "";
  let scanned = 0;

  do {
    const url = base + "/bookings?pageSize=500" +
      (pageToken ? "&pageToken=" + encodeURIComponent(pageToken) : "");
    const page = await firestoreRequest(url, token);
    for (const document of page.documents || []) {
      const fields = document.fields || {};
      const read = name => fields[name]?.stringValue || "";
      const bookingId = document.name.split("/").pop();
      const studentId = read("studentId");
      const ownerId = read("ownerId");
      if (!bookingId || !studentId || !ownerId) continue;

      const state = {
        status: read("status"),
        ownerDecisionStatus: read("ownerDecisionStatus"),
        tokenPaymentStatus: read("tokenPaymentStatus"),
        tokenPaymentAttemptStatus: read("tokenPaymentAttemptStatus"),
        moveOutRequestStatus: read("moveOutRequestStatus"),
        extensionRequestStatus: read("extensionRequestStatus")
      };
      const stateKey = "booking:" + bookingId;
      const previousJson = await env.BOOKING_STATE.get(stateKey);
      if (!previousJson) {
        const createdAt = fields.createdAt?.timestampValue || "";
        if (createdAt && createdAt >= deploymentStartedAt &&
            state.status === "PENDING" && state.ownerDecisionStatus === "PENDING") {
          const result = await sendNotification(
            new Request("https://internal/send", {
              method: "POST",
              headers: { authorization: "Bearer " + env.SPLITSTAY_WEBHOOK_SECRET, "content-type": "application/json" },
              body: JSON.stringify({
                recipientUid: ownerId,
                title: "New booking request",
                body: "A student submitted a booking request. Review it in Booking Requests.",
                type: "BOOKING_UPDATE",
                route: "OWNER_BOOKINGS"
              })
            }),
            env
          );
          if (!result.ok) throw new Error("Could not deliver new booking notification for " + bookingId);
        }
        await env.BOOKING_STATE.put(stateKey, JSON.stringify(state));
        scanned++;
        continue;
      }
      const previous = JSON.parse(previousJson);
      const changed = [];
      if (previous.ownerDecisionStatus !== state.ownerDecisionStatus &&
          ["APPROVED", "REJECTED"].includes(state.ownerDecisionStatus)) {
        changed.push({
          recipientUid: studentId,
          title: state.ownerDecisionStatus === "APPROVED" ? "Booking approved" : "Booking request declined",
          body: state.ownerDecisionStatus === "APPROVED"
            ? "The property owner approved your booking. Complete the token payment to confirm your stay."
            : "The property owner declined your booking request.",
          type: "BOOKING_UPDATE",
          route: "STUDENT_BOOKINGS"
        });
      }
      if (previous.tokenPaymentAttemptStatus !== state.tokenPaymentAttemptStatus &&
          ["SUBMITTED", "UNDER_REVIEW"].includes(state.tokenPaymentAttemptStatus)) {
        changed.push({
          recipientUid: ownerId,
          title: "Token payment submitted",
          body: "A student submitted token payment details for a booking. Review the payment in Booking Requests.",
          type: "PAYMENT_UPDATE",
          route: "OWNER_BOOKINGS"
        });
      }
      if (previous.tokenPaymentStatus !== state.tokenPaymentStatus &&
          ["VERIFIED", "FAILED", "EXPIRED"].includes(state.tokenPaymentStatus)) {
        changed.push({
          recipientUid: studentId,
          title: state.tokenPaymentStatus === "VERIFIED" ? "Token payment verified" : "Token payment update",
          body: state.tokenPaymentStatus === "VERIFIED"
            ? "Your token payment has been verified. Your booking is confirmed."
            : "Your token payment needs attention. Open your bookings for details.",
          type: "PAYMENT_UPDATE",
          route: "STUDENT_BOOKINGS"
        });
      }
      if (previous.moveOutRequestStatus !== state.moveOutRequestStatus &&
          state.moveOutRequestStatus === "PENDING") {
        changed.push({
          recipientUid: ownerId,
          title: "Move-out request",
          body: "A student submitted a move-out request. Review it in Booking Requests.",
          type: "BOOKING_UPDATE",
          route: "OWNER_BOOKINGS"
        });
      }
      if (previous.extensionRequestStatus !== state.extensionRequestStatus &&
          state.extensionRequestStatus === "PENDING") {
        changed.push({
          recipientUid: ownerId,
          title: "Extension request",
          body: "A student requested to extend their stay. Review it in Booking Requests.",
          type: "BOOKING_UPDATE",
          route: "OWNER_BOOKINGS"
        });
      }
      if (previous.extensionRequestStatus !== state.extensionRequestStatus &&
          ["APPROVED", "REJECTED"].includes(state.extensionRequestStatus)) {
        changed.push({
          recipientUid: studentId,
          title: state.extensionRequestStatus === "APPROVED" ? "Extension approved" : "Extension declined",
          body: state.extensionRequestStatus === "APPROVED"
            ? "Your stay extension was approved."
            : "Your stay extension was declined.",
          type: "BOOKING_UPDATE",
          route: "STUDENT_BOOKINGS"
        });
      }
      if (previous.status !== state.status &&
          ["CANCELLED", "COMPLETED"].includes(state.status)) {
        const body = state.status === "CANCELLED"
          ? "A booking has been cancelled. Open SplitStay to review the latest status."
          : "A booking has been marked completed.";
        changed.push(
          { recipientUid: studentId, title: "Booking status updated", body, type: "BOOKING_UPDATE", route: "STUDENT_BOOKINGS" },
          { recipientUid: ownerId, title: "Booking status updated", body, type: "BOOKING_UPDATE", route: "OWNER_BOOKINGS" }
        );
      }

      for (const notification of changed) {
        const result = await sendNotification(
          new Request("https://internal/send", {
            method: "POST",
            headers: { authorization: "Bearer " + env.SPLITSTAY_WEBHOOK_SECRET, "content-type": "application/json" },
            body: JSON.stringify(notification)
          }),
          env
        );
        if (!result.ok) throw new Error("Could not deliver booking notification for " + bookingId);
      }
      await env.BOOKING_STATE.put(stateKey, JSON.stringify(state));
      scanned++;
    }
    pageToken = page.nextPageToken || "";
  } while (pageToken);

  const rentQuery = await fetch(base + ":runQuery", {
    method: "POST",
    headers: {
      authorization: "Bearer " + token,
      "content-type": "application/json"
    },
    body: JSON.stringify({
      structuredQuery: {
        from: [{ collectionId: "rentCycles", allDescendants: true }],
        limit: 500
      }
    })
  });
  if (!rentQuery.ok) throw new Error("Could not poll rent cycles: " + rentQuery.status);
  const rentRows = await rentQuery.json();
  for (const row of rentRows) {
    const document = row.document;
    if (!document) continue;
    const fields = document.fields || {};
    const read = name => fields[name]?.stringValue || "";
    const amount = name => Number(
      fields[name]?.doubleValue ?? fields[name]?.integerValue ?? 0
    );
    const studentId = read("studentId");
    const ownerId = read("ownerId");
    if (!studentId || !ownerId) continue;
    const state = {
      status: read("status"),
      amountPaid: amount("amountPaid"),
      balance: amount("balance")
    };
    const stateKey = "rentcycle:" + document.name;
    const previousJson = await env.BOOKING_STATE.get(stateKey);
    if (!previousJson) {
      await env.BOOKING_STATE.put(stateKey, JSON.stringify(state));
      continue;
    }
    const previous = JSON.parse(previousJson);
    const paymentIncreased = state.amountPaid > previous.amountPaid;
    const statusChanged = state.status !== previous.status;
    if (paymentIncreased || statusChanged) {
      const body = state.status === "PAID"
        ? "A rent cycle has been marked paid. Open SplitStay to review the payment record."
        : paymentIncreased
          ? "A rent payment record was updated. Open SplitStay to review the latest balance."
          : "Your rent status has changed. Open SplitStay to review the latest balance.";
      const recipients = [
        { recipientUid: studentId, route: "STUDENT_RENT" },
        { recipientUid: ownerId, route: "OWNER_RENT" }
      ];
      for (const recipient of recipients) {
        const result = await sendNotification(
          new Request("https://internal/send", {
            method: "POST",
            headers: { authorization: "Bearer " + env.SPLITSTAY_WEBHOOK_SECRET, "content-type": "application/json" },
            body: JSON.stringify({
              ...recipient,
              title: "Rent payment update",
              body,
              type: "RENT_UPDATE"
            })
          }),
          env
        );
        if (!result.ok) throw new Error("Could not deliver rent notification for " + document.name);
      }
    }
    await env.BOOKING_STATE.put(stateKey, JSON.stringify(state));
  }

  return scanned;
}

export default {
  async scheduled(controller, env, ctx) {
    ctx.waitUntil(pollBookingChanges(env));
  },
  async fetch(request, env) {
    if (request.method === "GET" && new URL(request.url).pathname === "/health") {
      return Response.json({ service: "SplitStay FCM sender", status: "ok" });
    }
    if (request.method !== "POST" || new URL(request.url).pathname !== "/send") {
      return new Response("Not found", { status: 404 });
    }
    if (!env.SPLITSTAY_WEBHOOK_SECRET ||
        request.headers.get("authorization") !== "Bearer " + env.SPLITSTAY_WEBHOOK_SECRET) {
      return new Response("Unauthorized", { status: 401 });
    }
    try {
      return await sendNotification(request, env);
    } catch (error) {
      return Response.json({ error: error.message || "Notification delivery failed." }, { status: 500 });
    }
  }
};
