
import { readFileSync } from "node:fs";
import { resolve } from "node:path";
import {
    before,
    after,
    beforeEach,
    describe,
    it
} from "node:test";
import assert from "node:assert/strict";

import {
    initializeTestEnvironment,
    assertSucceeds,
    assertFails
} from "@firebase/rules-unit-testing";

import {
    doc,
    setDoc,
    writeBatch,
    serverTimestamp,
    Timestamp,
    deleteField
} from "firebase/firestore";

const PROJECT_ID = "demo-splitstay";

const STUDENT_ID = "student-1";
const OTHER_STUDENT_ID = "student-2";
const OWNER_ID = "owner-1";

const BOOKING_ID = "booking-1";
const PROPERTY_ID = "property-1";
const ROOM_ID = "room-1";
const BED_ID = "bed-1";
const ATTEMPT_ID = "token-attempt-1";

const bookingPath = `bookings/${BOOKING_ID}`;
const bedPath =
    `properties/${PROPERTY_ID}/rooms/${ROOM_ID}/beds/${BED_ID}`;
const attemptPath =
    `${bookingPath}/paymentAttempts/${ATTEMPT_ID}`;

let testEnv;

const rulesPath = resolve(
    process.cwd(),
    "..",
    "firestore.rules"
);

const rules = readFileSync(rulesPath, "utf8");

function studentContext(uid = STUDENT_ID) {
    return testEnv.authenticatedContext(uid, {
        email_verified: true
    });
}

function ownerContext() {
    return testEnv.authenticatedContext(OWNER_ID, {
        email_verified: true
    });
}

function futureDate(days = 10) {
    return Timestamp.fromDate(
        new Date(Date.now() + days * 24 * 60 * 60 * 1000)
    );
}

function pastDate() {
    return Timestamp.fromDate(
        new Date(Date.now() - 60 * 1000)
    );
}

async function seedScenario({
    bookingStatus = "PENDING",
    tokenPaymentStatus = "PENDING",
    attemptStatus = "NONE",
    bedStatus = "LOCKED",
    moveInDateAt = futureDate(),
    retryCount = 0
} = {}) {
    await testEnv.withSecurityRulesDisabled(async (context) => {
        const db = context.firestore();

        await setDoc(doc(db, `users/${STUDENT_ID}`), {
            uid: STUDENT_ID,
            role: "STUDENT",
            accountStatus: "ACTIVE"
        });

        await setDoc(doc(db, `users/${OTHER_STUDENT_ID}`), {
            uid: OTHER_STUDENT_ID,
            role: "STUDENT",
            accountStatus: "ACTIVE"
        });

        await setDoc(doc(db, `users/${OWNER_ID}`), {
            uid: OWNER_ID,
            role: "OWNER",
            accountStatus: "APPROVED"
        });

        await setDoc(doc(db, bedPath), {
            ownerUid: OWNER_ID,
            status: bedStatus,
            activeBookingId: BOOKING_ID,
            ...(bedStatus === "LOCKED"
                ? { lockedByStudentId: STUDENT_ID }
                : {}),
            expectedAvailableDate: "",
            expectedAvailableAt: null,
            updatedAt: Timestamp.now()
        });

        await setDoc(doc(db, bookingPath), {
            studentId: STUDENT_ID,
            ownerId: OWNER_ID,
            propertyId: PROPERTY_ID,
            roomId: ROOM_ID,
            bedId: BED_ID,

            status: bookingStatus,
            ownerDecisionStatus: "APPROVED",

            tokenAmount: 1000,
            tokenPaymentStatus,
            tokenPaymentAttemptStatus: attemptStatus,
            tokenPaymentRetryCount: retryCount,
            tokenPaymentRetryDeadline:
                retryCount === 1
                    ? Timestamp.fromDate(
                        new Date(Date.now() + 15 * 60 * 1000)
                    )
                    : null,
            lastPaymentAttemptId:
                attemptStatus === "NONE" ? "" : ATTEMPT_ID,

            tokenPaidAt:
                tokenPaymentStatus === "VERIFIED"
                    ? Timestamp.now()
                    : null,

            moveInDateAt,
            updatedAt: Timestamp.now(),

            actualVacatedDate: "",
            moveOutRequestStatus: "NONE",
            requestedMoveOutDate: "",
            approvedMoveOutDate: "",
            bedAvailableFrom: "",
            bedAvailableAt: null
        });

        if (attemptStatus !== "NONE") {
            await setDoc(doc(db, attemptPath), {
                attemptId: ATTEMPT_ID,
                bookingId: BOOKING_ID,
                studentId: STUDENT_ID,
                ownerId: OWNER_ID,
                amount: 1000,
                utr: "ABC123456789",
                proofImageUrl: null,
                status: attemptStatus,
                submittedAt: Timestamp.now(),
                verifiedAt:
                    attemptStatus === "SUBMITTED"
                        ? null
                        : Timestamp.now(),
                verifiedBy:
                    attemptStatus === "SUBMITTED"
                        ? null
                        : OWNER_ID,
                rejectionReason:
                    attemptStatus === "REJECTED"
                        ? "Payment details could not be verified"
                        : null
            });
        }
    });
}

async function cancelBooking(context) {
    const db = context.firestore();
    const batch = writeBatch(db);

    batch.update(doc(db, bookingPath), {
        status: "CANCELLED",
        updatedAt: serverTimestamp()
    });

    batch.update(doc(db, bedPath), {
        status: "AVAILABLE",
        activeBookingId: deleteField(),
        lockedByStudentId: deleteField(),
        expectedAvailableDate: "",
        expectedAvailableAt: null,
        updatedAt: serverTimestamp()
    });

    await batch.commit();
}

async function studentBookingOnlyCancellation() {
    const db = studentContext().firestore();
    const batch = writeBatch(db);

    batch.update(doc(db, bookingPath), {
        status: "CANCELLED",
        updatedAt: serverTimestamp()
    });

    await batch.commit();
}

async function studentBedOnlyRelease() {
    const db = studentContext().firestore();
    const batch = writeBatch(db);

    batch.update(doc(db, bedPath), {
        status: "AVAILABLE",
        activeBookingId: deleteField(),
        lockedByStudentId: deleteField(),
        expectedAvailableDate: "",
        expectedAvailableAt: null,
        updatedAt: serverTimestamp()
    });

    await batch.commit();
}

async function ownerVerifiesTokenPayment() {
    const db = ownerContext().firestore();
    const batch = writeBatch(db);

    batch.update(doc(db, bookingPath), {
        status: "APPROVED",
        tokenPaymentStatus: "VERIFIED",
        tokenPaymentAttemptStatus: "VERIFIED",
        tokenPaymentRetryDeadline: null,
        tokenPaidAt: serverTimestamp(),
        updatedAt: serverTimestamp()
    });

    batch.update(doc(db, attemptPath), {
        status: "VERIFIED",
        verifiedAt: serverTimestamp(),
        verifiedBy: OWNER_ID,
        rejectionReason: null
    });

    batch.update(doc(db, bedPath), {
        status: "OCCUPIED",
        updatedAt: serverTimestamp()
    });

    await batch.commit();
}

async function ownerRejectsTokenPayment() {
    const db = ownerContext().firestore();
    const batch = writeBatch(db);

    batch.update(doc(db, bookingPath), {
        status: "PENDING",
        tokenPaymentStatus: "PENDING",
        tokenPaymentAttemptStatus: "REJECTED",
        tokenPaymentRetryCount: 1,
        tokenPaymentRetryDeadline: Timestamp.fromDate(
            new Date(Date.now() + 15 * 60 * 1000)
        ),
        updatedAt: serverTimestamp()
    });

    batch.update(doc(db, attemptPath), {
        status: "REJECTED",
        verifiedAt: serverTimestamp(),
        verifiedBy: OWNER_ID,
        rejectionReason: "Incorrect payment details"
    });

    await batch.commit();
}

before(async () => {
    testEnv = await initializeTestEnvironment({
        projectId: PROJECT_ID,
        firestore: {
            host: "127.0.0.1",
            port: 8080,
            rules
        }
    });
});

beforeEach(async () => {
    await testEnv.clearFirestore();
});

after(async () => {
    await testEnv.cleanup();
});

describe("SplitStay booking cancellation security", () => {
    it("denies cancellation while token payment is submitted", async () => {
        await seedScenario({
            attemptStatus: "SUBMITTED",
            tokenPaymentStatus: "PENDING"
        });

        await assertFails(
            cancelBooking(studentContext())
        );
    });

    it("diagnostic: isolates the booking update rule", async () => {
        await seedScenario({
            attemptStatus: "SUBMITTED",
            tokenPaymentStatus: "PENDING"
        });

        await assertFails(
            studentBookingOnlyCancellation()
        );
    });

    it("diagnostic: isolates the bed update rule", async () => {
        await seedScenario({
            attemptStatus: "SUBMITTED",
            tokenPaymentStatus: "PENDING"
        });

        await assertFails(
            studentBedOnlyRelease()
        );
    });

    it("allows the owner to verify a submitted token payment", async () => {
        await seedScenario({
            attemptStatus: "SUBMITTED",
            tokenPaymentStatus: "PENDING"
        });

        await assertSucceeds(
            ownerVerifiesTokenPayment()
        );
    });

    it("allows the owner to reject a submitted token payment", async () => {
        await seedScenario({
            attemptStatus: "SUBMITTED",
            tokenPaymentStatus: "PENDING"
        });

        await assertSucceeds(
            ownerRejectsTokenPayment()
        );
    });

    it("allows cancellation after token payment rejection and before move-in", async () => {
        await seedScenario({
            attemptStatus: "REJECTED",
            tokenPaymentStatus: "PENDING",
            retryCount: 1
        });

        await assertSucceeds(
            cancelBooking(studentContext())
        );
    });

    it("allows cancellation after token verification and before move-in", async () => {
        await seedScenario({
            bookingStatus: "APPROVED",
            tokenPaymentStatus: "VERIFIED",
            attemptStatus: "VERIFIED",
            bedStatus: "OCCUPIED"
        });

        await assertSucceeds(
            cancelBooking(studentContext())
        );
    });

    it("denies cancellation when the move-in date has passed", async () => {
        await seedScenario({
            moveInDateAt: pastDate()
        });

        await assertFails(
            cancelBooking(studentContext())
        );
    });

    it("denies cancellation by a different student", async () => {
        await seedScenario();

        await assertFails(
            cancelBooking(studentContext(OTHER_STUDENT_ID))
        );
    });
});
