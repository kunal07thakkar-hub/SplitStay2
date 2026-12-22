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
    collection,
    setDoc,
    getDoc,
    getDocs,
    updateDoc,
    collectionGroup,
    query,
    where,
    writeBatch,
    serverTimestamp,
    Timestamp,
    deleteField
} from "firebase/firestore";

const PROJECT_ID = "demo-splitstay";

const STUDENT_ID = "student-1";
const OTHER_STUDENT_ID = "student-2";
const OWNER_ID = "owner-1";
const ADMIN_ID = "admin-1";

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
        email_verified: true,
        email: "owner@example.com"
    });
}

function adminContext() {
    return testEnv.authenticatedContext(ADMIN_ID, {
        email_verified: true,
        email: "admin@example.com"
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

async function seedBed(
    context,
    status = "LOCKED",
    activeBookingId = BOOKING_ID
) {
    const db = context.firestore();
    await setDoc(doc(db, bedPath), {
        ownerUid: OWNER_ID,
        status,
        activeBookingId,
        ...(status === "LOCKED"
            ? { lockedByStudentId: STUDENT_ID }
            : {}),
        expectedAvailableDate: "",
        expectedAvailableAt: null,
        updatedAt: Timestamp.now()
    });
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
            ...(bedStatus === "AVAILABLE" ? {} : { activeBookingId: BOOKING_ID }),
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
            tokenPaymentDeadline: futureDate(1),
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
            moveInDate: moveInDateAt.toDate().toISOString().slice(0, 10),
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

async function studentExpiresTokenPayment() {
    const db = studentContext().firestore();
    await updateDoc(doc(db, bookingPath), {
        status: "REJECTED",
        tokenPaymentStatus: "EXPIRED",
        tokenPaymentDeadline: null,
        tokenPaymentRetryDeadline: null,
        updatedAt: serverTimestamp()
    });
}

async function studentExpiredTokenBedRelease() {
    const db = studentContext().firestore();
    await updateDoc(doc(db, bedPath), {
        status: "AVAILABLE",
        activeBookingId: deleteField(),
        lockedByStudentId: deleteField(),
        expectedAvailableDate: "",
        expectedAvailableAt: null,
        updatedAt: serverTimestamp()
    });
}

async function studentBookingOnlyCancellation(uid = STUDENT_ID) {
    const db = studentContext(uid).firestore();
    const batch = writeBatch(db);

    batch.update(doc(db, bookingPath), {
        status: "CANCELLED",
        updatedAt: serverTimestamp()
    });

    await batch.commit();
}

async function studentBedOnlyRelease(uid = STUDENT_ID) {
    const db = studentContext(uid).firestore();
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

async function readBookingAndBed() {
    let result;

    await testEnv.withSecurityRulesDisabled(async (context) => {
        const db = context.firestore();
        const [bookingSnapshot, bedSnapshot] = await Promise.all([
            getDoc(doc(db, bookingPath)),
            getDoc(doc(db, bedPath))
        ]);

        result = {
            booking: bookingSnapshot.exists()
                ? bookingSnapshot.data()
                : null,
            bed: bedSnapshot.exists()
                ? bedSnapshot.data()
                : null
        };
    });

    return result;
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
        activeBookingId: BOOKING_ID,
        lockedByStudentId: STUDENT_ID,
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

async function studentSubmitsTokenPayment(utr, targetBookingId = BOOKING_ID) {
    const db = studentContext().firestore();
    const targetBookingPath = `bookings/${targetBookingId}`;
    const batch = writeBatch(db);

    batch.set(doc(db, `paymentUtrClaims/${utr}`), {
        utr,
        bookingId: targetBookingId,
        attemptId: utr,
        studentId: STUDENT_ID,
        createdAt: serverTimestamp()
    });
    batch.set(doc(db, `${targetBookingPath}/paymentAttempts/${utr}`), {
        attemptId: utr,
        bookingId: targetBookingId,
        studentId: STUDENT_ID,
        ownerId: OWNER_ID,
        amount: 1000,
        utr,
        proofImageUrl: null,
        status: "SUBMITTED",
        submittedAt: serverTimestamp(),
        verifiedAt: null,
        verifiedBy: null,
        rejectionReason: null
    });
    batch.update(doc(db, targetBookingPath), {
        tokenPaymentAttemptStatus: "SUBMITTED",
        lastPaymentAttemptId: utr,
        tokenPaymentRetryDeadline: null,
        updatedAt: serverTimestamp()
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


describe("SplitStay in-app notification security", () => {
    it("allows a student to notify the owner on their own booking", async () => {
        await seedScenario();
        const db = studentContext().firestore();
        await assertSucceeds(setDoc(
            doc(db, `users/${OWNER_ID}/notifications/booking-request-1`),
            {
                senderId: STUDENT_ID,
                recipientId: OWNER_ID,
                bookingId: BOOKING_ID,
                ownerId: OWNER_ID,
                studentId: STUDENT_ID,
                propertyId: PROPERTY_ID,
                propertyName: "Test Property",
                title: "New booking request",
                body: "A student has requested a bed at your property.",
                type: "BOOKING_REQUEST",
                route: "OWNER_BOOKINGS",
                createdAt: serverTimestamp(),
                read: false,
                readAt: null
            }
        ));
    });

    it("allows an owner to notify the student on their own booking", async () => {
        await seedScenario();
        const db = ownerContext().firestore();
        await assertSucceeds(setDoc(
            doc(db, `users/${STUDENT_ID}/notifications/booking-approved-1`),
            {
                senderId: OWNER_ID,
                recipientId: STUDENT_ID,
                bookingId: BOOKING_ID,
                ownerId: OWNER_ID,
                studentId: STUDENT_ID,
                propertyId: PROPERTY_ID,
                propertyName: "Test Property",
                title: "Booking request approved",
                body: "Your booking request was approved.",
                type: "BOOKING_STATUS",
                route: "STUDENT_BOOKINGS",
                createdAt: serverTimestamp(),
                read: false,
                readAt: null
            }
        ));
    });

    it("blocks an unrelated student from writing into the owner's inbox", async () => {
        await seedScenario();
        const db = studentContext(OTHER_STUDENT_ID).firestore();
        await assertFails(setDoc(
            doc(db, `users/${OWNER_ID}/notifications/unrelated-1`),
            {
                senderId: OTHER_STUDENT_ID,
                recipientId: OWNER_ID,
                bookingId: BOOKING_ID,
                ownerId: OWNER_ID,
                studentId: OTHER_STUDENT_ID,
                propertyId: PROPERTY_ID,
                propertyName: "Test Property",
                title: "Fake request",
                body: "This user is not part of this booking.",
                type: "BOOKING_REQUEST",
                route: "OWNER_BOOKINGS",
                createdAt: serverTimestamp(),
                read: false,
                readAt: null
            }
        ));
    });
});

describe("SplitStay owner property editing security", () => {
    const propertyDocPath = `properties/${PROPERTY_ID}`;

    async function seedProperty() {
        await testEnv.withSecurityRulesDisabled(async (context) => {
            const db = context.firestore();
            await setDoc(doc(db, `users/${OWNER_ID}`), {
                uid: OWNER_ID,
                role: "OWNER",
                accountStatus: "APPROVED"
            });
            await setDoc(doc(db, propertyDocPath), {
                ownerUid: OWNER_ID,
                propertyName: "Original PG",
                propertyType: "PG",
                genderPreference: "Boys",
                address: "12 Main Road",
                city: "Ahmedabad",
                pincode: "380001",
                description: "Original description",
                monthlyRent: 7000,
                amenities: ["Free Wi-Fi"],
                createdAt: Timestamp.now()
            });
        });
    }

    it("allows an approved owner to edit their own property details", async () => {
        await seedProperty();
        const db = ownerContext().firestore();
        await assertSucceeds(updateDoc(doc(db, propertyDocPath), {
            propertyName: "Updated PG",
            monthlyRent: 8500
        }));
    });

    it("allows secure cover-photo URLs and a bounded amenities list", async () => {
        await seedProperty();
        const db = ownerContext().firestore();
        await assertSucceeds(updateDoc(doc(db, propertyDocPath), {
            coverImageUrl: "https://images.example.com/pg-front.jpg",
            amenities: [
                "Free Wi-Fi", "Late-night entry", "Car parking", "24×7 electricity",
                "Laundry", "Cooking allowed", "Air conditioning", "24×7 water",
                "Fridge", "Geyser", "Police verification", "CCTV",
                "Two-wheeler parking", "Electricity included", "Temple nearby",
                "Balcony", "Shop nearby", "RO water", "Washing machine",
                "Study table", "Wardrobe / locker", "Housekeeping", "Common lounge",
                "Fire safety"
            ],
            latitude: 23.0225,
            longitude: 72.5714
        }));
    });
    it("allows an approved owner to create a property with all 24 selectable amenities", async () => {
        await seedProperty();
        const db = ownerContext().firestore();
        await assertSucceeds(setDoc(doc(db, "properties/property-with-amenities"), {
            ownerUid: OWNER_ID,
            propertyName: "Amenity Test PG",
            propertyType: "PG",
            genderPreference: "Unisex",
            address: "12 Main Road",
            city: "Ahmedabad",
            pincode: "380001",
            description: "Test property",
            monthlyRent: 7000,
            coverImageUrl: "",
            amenities: [
                "Free Wi-Fi", "Late-night entry", "Car parking", "24×7 electricity",
                "Laundry", "Cooking allowed", "Air conditioning", "24×7 water",
                "Fridge", "Geyser", "Police verification", "CCTV",
                "Two-wheeler parking", "Electricity included", "Temple nearby",
                "Balcony", "Shop nearby", "RO water", "Washing machine",
                "Study table", "Wardrobe / locker", "Housekeeping", "Common lounge",
                "Fire safety"
            ],
            latitude: 23.0225,
            longitude: 72.5714,
            createdAt: Timestamp.now()
        }));
    });


    it("rejects insecure cover-photo URLs and oversized amenities lists", async () => {
        await seedProperty();
        const db = ownerContext().firestore();
        await assertFails(updateDoc(doc(db, propertyDocPath), {
            coverImageUrl: "http://images.example.com/pg-front.jpg"
        }));
        await assertFails(updateDoc(doc(db, propertyDocPath), {
            amenities: []
        }));
        await assertFails(updateDoc(doc(db, propertyDocPath), {
            amenities: Array.from({ length: 25 }, (_, index) => "Amenity " + index)
        }));
        await assertFails(updateDoc(doc(db, propertyDocPath), {
            latitude: 120.0,
            longitude: 72.5714
        }));
        await assertFails(updateDoc(doc(db, propertyDocPath), {
            latitude: 23.0225,
            longitude: -200.0
        }));
    });

    it("denies an owner from changing property ownership or creation metadata", async () => {
        await seedProperty();
        const db = ownerContext().firestore();
        await assertFails(updateDoc(doc(db, propertyDocPath), {
            ownerUid: OTHER_STUDENT_ID
        }));
        await assertFails(updateDoc(doc(db, propertyDocPath), {
            createdAt: Timestamp.now()
        }));
    });

    it("denies students from editing properties", async () => {
        await seedProperty();
        const db = studentContext().firestore();
        await assertFails(updateDoc(doc(db, propertyDocPath), {
            propertyName: "Student edited this"
        }));
    });

    it("denies an owner from editing another owner's property", async () => {
        await seedProperty();
        await testEnv.withSecurityRulesDisabled(async (context) => {
            await setDoc(doc(context.firestore(), "users/owner-2"), {
                uid: "owner-2",
                role: "OWNER",
                accountStatus: "APPROVED"
            });
        });
        const otherOwnerDb = testEnv.authenticatedContext("owner-2", {
            email_verified: true
        }).firestore();
        await assertFails(updateDoc(doc(otherOwnerDb, propertyDocPath), {
            propertyName: "Not my property"
        }));
    });
});

describe("SplitStay booking payment-attempt read access", () => {
    it("allows the booking student to read existing and missing attempt documents", async () => {
        await seedScenario({ attemptStatus: "SUBMITTED" });
        const db = studentContext().firestore();
        await assertSucceeds(getDoc(doc(db, attemptPath)));
        await assertSucceeds(getDoc(doc(db, `${bookingPath}/paymentAttempts/new-attempt`)));
    });

    it("allows the booking owner to read submitted payment attempts", async () => {
        await seedScenario({ attemptStatus: "SUBMITTED" });
        const db = ownerContext().firestore();
        await assertSucceeds(getDoc(doc(db, attemptPath)));
    });

    it("denies unrelated students and owners from reading payment attempts", async () => {
        await seedScenario({ attemptStatus: "SUBMITTED" });
        await testEnv.withSecurityRulesDisabled(async (context) => {
            await setDoc(doc(context.firestore(), "users/owner-2"), {
                uid: "owner-2",
                role: "OWNER",
                accountStatus: "APPROVED"
            });
        });
        await assertFails(getDoc(doc(studentContext(OTHER_STUDENT_ID).firestore(), attemptPath)));
        const otherOwnerDb = testEnv.authenticatedContext("owner-2", {
            email_verified: true
        }).firestore();
        await assertFails(getDoc(doc(otherOwnerDb, attemptPath)));
    });
});

describe("SplitStay booking creation date security", () => {
    async function createBooking(moveInDateAt) {
        await testEnv.withSecurityRulesDisabled(async (context) => {
            const db = context.firestore();
            await setDoc(doc(db, `users/${STUDENT_ID}`), {
                uid: STUDENT_ID,
                fullName: "Student One",
                phoneNumber: "9999999999",
                role: "STUDENT",
                accountStatus: "ACTIVE"
            });
            await setDoc(doc(db, `users/${OWNER_ID}`), {
                uid: OWNER_ID,
                role: "OWNER",
                accountStatus: "APPROVED"
            });
            await setDoc(doc(db, `properties/${PROPERTY_ID}`), {
                ownerUid: OWNER_ID,
                propertyName: "Example PG"
            });
            await setDoc(doc(db, `properties/${PROPERTY_ID}/rooms/${ROOM_ID}`), {
                ownerUid: OWNER_ID,
                roomNumber: "101",
                roomType: "Shared",
                capacity: 1
            });
            await setDoc(doc(db, bedPath), {
                ownerUid: OWNER_ID,
                bedNumber: "BED-1",
                monthlyRent: 8000,
                status: "AVAILABLE",
                expectedAvailableDate: "",
                expectedAvailableAt: null
            });
        });

        const email = "student@example.com";
        const db = testEnv.authenticatedContext(STUDENT_ID, {
            email,
            email_verified: true
        }).firestore();
        const batch = writeBatch(db);
        const now = Timestamp.now();

        batch.set(doc(db, bookingPath), {
            studentId: STUDENT_ID,
            studentName: "Student One",
            studentEmail: email,
            studentPhone: "9999999999",
            ownerId: OWNER_ID,
            propertyId: PROPERTY_ID,
            propertyName: "Example PG",
            roomId: ROOM_ID,
            roomNumber: "101",
            bedId: BED_ID,
            bedNumber: "BED-1",
            monthlyRent: 8000,
            status: "PENDING",
            moveInDate: moveInDateAt.toDate().toISOString().slice(0, 10),
            moveInDateAt,
            ownerDecisionStatus: "PENDING",
            tokenAmount: 1000,
            tokenPaymentStatus: "NOT_STARTED",
            tokenPaymentDeadline: null,
            tokenPaymentRetryDeadline: null,
            tokenPaymentRetryCount: 0,
            tokenPaymentAttemptStatus: "NONE",
            tokenPaidAt: null,
            lastPaymentAttemptId: "",
            requestedMoveOutDate: "",
            moveOutRequestStatus: "NONE",
            approvedMoveOutDate: "",
            requestedExtensionMoveOutDate: "",
            requestedExtensionDays: 0,
            extensionRequestStatus: "NONE",
            actualVacatedDate: "",
            bedAvailableFrom: "",
            bedAvailableAt: null,
            createdAt: now,
            updatedAt: now
        });
        await batch.commit();
    }

    it("allows a booking with a future move-in timestamp without locking the bed", async () => {
        await assertSucceeds(createBooking(futureDate()));
        const db = studentContext().firestore();
        const bed = await getDoc(doc(db, bedPath));
        assert.equal(bed.data().status, "AVAILABLE");
        assert.equal("activeBookingId" in bed.data(), false);
    });

});

describe("SplitStay account registration security", () => {
    it("allows an owner to create a pending-KYC profile and public profile", async () => {
        const email = "owner-registration@example.com";
        const db = testEnv.authenticatedContext("new-owner", {
            email,
            email_verified: true
        }).firestore();

        const batch = writeBatch(db);
        batch.set(doc(db, "users/new-owner"), {
            uid: "new-owner",
            email,
            fullName: "New Owner",
            phoneNumber: "9999999999",
            role: "OWNER",
            accountStatus: "PENDING_KYC",
            propertyName: "Example PG"
        });
        batch.set(doc(db, "publicProfiles/new-owner"), {
            uid: "new-owner",
            fullName: "New Owner",
            role: "OWNER"
        });

        await assertSucceeds(batch.commit());
    });

    it("denies an owner from self-assigning approved status during registration", async () => {
        const email = "self-approved@example.com";
        const db = testEnv.authenticatedContext("self-approved-owner", {
            email,
            email_verified: true
        }).firestore();

        await assertFails(setDoc(doc(db, "users/self-approved-owner"), {
            uid: "self-approved-owner",
            email,
            fullName: "Unapproved Owner",
            phoneNumber: "9999999999",
            role: "OWNER",
            accountStatus: "APPROVED",
            propertyName: ""
        }));
    });

    it("allows a student to register only with active status", async () => {
        const email = "new-student@example.com";
        const db = testEnv.authenticatedContext("new-student", {
            email,
            email_verified: true
        }).firestore();

        await assertSucceeds(setDoc(doc(db, "users/new-student"), {
            uid: "new-student",
            email,
            fullName: "New Student",
            phoneNumber: "9999999999",
            role: "STUDENT",
            accountStatus: "ACTIVE",
            propertyName: ""
        }));
    });

    it("allows a student to update only their own display name", async () => {
        const uid = "profile-edit-student";
        const email = "profile-edit-student@example.com";
        await testEnv.withSecurityRulesDisabled(async (context) => {
            const db = context.firestore();
            await setDoc(doc(db, `users/${uid}`), {
                uid, email, fullName: "Old Name", phoneNumber: "+919999999999",
                role: "STUDENT", accountStatus: "ACTIVE", propertyName: ""
            });
            await setDoc(doc(db, `publicProfiles/${uid}`), {
                uid, fullName: "Old Name", role: "STUDENT"
            });
        });
        const db = testEnv.authenticatedContext(uid, {
            email, email_verified: true
        }).firestore();
        const batch = writeBatch(db);
        batch.update(doc(db, `users/${uid}`), {
            fullName: "Updated Name",
            updatedAt: serverTimestamp()
        });
        batch.update(doc(db, `publicProfiles/${uid}`), {
            fullName: "Updated Name"
        });
        await assertSucceeds(batch.commit());
    });

    it("denies students from changing their registered mobile number", async () => {
        const uid = "profile-mobile-locked";
        const email = "profile-mobile-locked@example.com";
        await testEnv.withSecurityRulesDisabled(async (context) => {
            await setDoc(doc(context.firestore(), `users/${uid}`), {
                uid, email, fullName: "Student", phoneNumber: "+919999999999",
                role: "STUDENT", accountStatus: "ACTIVE", propertyName: ""
            });
        });
        const db = testEnv.authenticatedContext(uid, {
            email, email_verified: true
        }).firestore();
        await assertFails(updateDoc(doc(db, `users/${uid}`), {
            phoneNumber: "+919876543210",
            updatedAt: serverTimestamp()
        }));
    });

    it("denies students from changing their registered email address", async () => {
        const uid = "profile-email-locked";
        const email = "profile-email-locked@example.com";
        await testEnv.withSecurityRulesDisabled(async (context) => {
            await setDoc(doc(context.firestore(), `users/${uid}`), {
                uid, email, fullName: "Student", phoneNumber: "+919999999999",
                role: "STUDENT", accountStatus: "ACTIVE", propertyName: ""
            });
        });
        const db = testEnv.authenticatedContext(uid, {
            email, email_verified: true
        }).firestore();
        await assertFails(updateDoc(doc(db, `users/${uid}`), {
            email: "changed@example.com",
            updatedAt: serverTimestamp()
        }));
    });
    it("denies profile edits that attempt to change account role or approval status", async () => {
        const uid = "profile-edit-protected";
        const email = "profile-edit-protected@example.com";
        await testEnv.withSecurityRulesDisabled(async (context) => {
            await setDoc(doc(context.firestore(), `users/${uid}`), {
                uid, email, fullName: "Student", phoneNumber: "+919999999999",
                role: "STUDENT", accountStatus: "ACTIVE", propertyName: ""
            });
        });
        const db = testEnv.authenticatedContext(uid, {
            email, email_verified: true
        }).firestore();
        await assertFails(updateDoc(doc(db, `users/${uid}`), {
            role: "OWNER",
            accountStatus: "APPROVED"
        }));
    });

    it("denies a student from registering with owner-pending status", async () => {
        const email = "invalid-student@example.com";
        const db = testEnv.authenticatedContext("invalid-student", {
            email,
            email_verified: true
        }).firestore();

        await assertFails(setDoc(doc(db, "users/invalid-student"), {
            uid: "invalid-student",
            email,
            fullName: "Invalid Student",
            phoneNumber: "9999999999",
            role: "STUDENT",
            accountStatus: "PENDING_KYC",
            propertyName: ""
        }));
    });
});


describe("SplitStay owner KYC workflow security", () => {
    const ownerUid = "kyc-owner";
    const adminUid = "kyc-admin";
    const ownerApplicationPath = `ownerApplications/${ownerUid}`;

    async function seedOwner(status = "PENDING_KYC") {
        await testEnv.withSecurityRulesDisabled(async (context) => {
            await setDoc(doc(context.firestore(), `users/${ownerUid}`), {
                uid: ownerUid,
                email: "owner@example.com",
                fullName: "KYC Owner",
                phoneNumber: "+919999999999",
                role: "OWNER",
                accountStatus: status,
                propertyName: "Sunrise PG"
            });
        });
    }

    function validApplication() {
        return {
            ownerId: ownerUid,
            ownerName: "KYC Owner",
            email: "owner@example.com",
            phoneNumber: "+919999999999",
            propertyName: "Sunrise PG",
            propertyType: "PG",
            propertyAddress: "12 Example Road, Ahmedabad",
            city: "Ahmedabad",
            pincode: "380001",
            identityType: "PAN Card",
            identityDocumentSelected: true,
            propertyPhotoCount: 3,
            status: "PENDING_REVIEW",
            rejectionReason: "",
            submittedAt: serverTimestamp(),
            updatedAt: serverTimestamp()
        };
    }

    it("allows owner submission and pending status as one atomic batch", async () => {
        await seedOwner();
        const db = testEnv.authenticatedContext(ownerUid, {
            email: "owner@example.com",
            email_verified: true
        }).firestore();
        const batch = writeBatch(db);
        batch.set(doc(db, ownerApplicationPath), validApplication());
        batch.update(doc(db, `users/${ownerUid}`), {
            accountStatus: "PENDING_APPROVAL"
        });
        await assertSucceeds(batch.commit());
    });

    it("denies an owner from approving their own account", async () => {
        await seedOwner();
        const db = studentContext(ownerUid).firestore();
        await assertFails(setDoc(doc(db, `users/${ownerUid}`), {
            uid: ownerUid,
            email: "owner@example.com",
            fullName: "KYC Owner",
            phoneNumber: "+919999999999",
            role: "ADMIN",
            accountStatus: "ACTIVE",
            propertyName: ""
        }));
        const batch = writeBatch(db);
        batch.update(doc(db, `users/${ownerUid}`), {
            accountStatus: "APPROVED"
        });
        await assertFails(batch.commit());
    });

    it("denies an owner from changing to pending approval without an application", async () => {
        await seedOwner();
        const db = studentContext(ownerUid).firestore();
        const batch = writeBatch(db);
        batch.update(doc(db, `users/${ownerUid}`), {
            accountStatus: "PENDING_APPROVAL"
        });
        await assertFails(batch.commit());
    });

    it("allows an enabled admin to approve an application and owner together", async () => {
        await seedOwner("PENDING_APPROVAL");
        await testEnv.withSecurityRulesDisabled(async (context) => {
            const db = context.firestore();
            await setDoc(doc(db, `users/${adminUid}`), {
                uid: adminUid,
                email: "admin@example.com",
                fullName: "SplitStay Admin",
                phoneNumber: "",
                role: "ADMIN",
                accountStatus: "ACTIVE",
                propertyName: ""
            });
            await setDoc(doc(db, ownerApplicationPath), {
                ...validApplication(),
                status: "PENDING_REVIEW",
                submittedAt: Timestamp.now(),
                updatedAt: Timestamp.now()
            });
        });
        const db = testEnv.authenticatedContext(adminUid, {
            email_verified: true
        }).firestore();
        const batch = writeBatch(db);
        batch.update(doc(db, ownerApplicationPath), {
            status: "APPROVED",
            rejectionReason: "",
            reviewedAt: serverTimestamp(),
            reviewedBy: adminUid,
            updatedAt: serverTimestamp()
        });
        batch.update(doc(db, `users/${ownerUid}`), {
            accountStatus: "APPROVED"
        });
        await assertSucceeds(batch.commit());
    });

    it("denies an unregistered user from reviewing owner applications", async () => {
        await seedOwner("PENDING_APPROVAL");
        await testEnv.withSecurityRulesDisabled(async (context) => {
            await setDoc(doc(context.firestore(), ownerApplicationPath), {
                ...validApplication(),
                status: "PENDING_REVIEW",
                submittedAt: Timestamp.now(),
                updatedAt: Timestamp.now()
            });
        });
        const db = studentContext(OTHER_STUDENT_ID).firestore();
        const batch = writeBatch(db);
        batch.update(doc(db, ownerApplicationPath), {
            status: "APPROVED",
            rejectionReason: "",
            reviewedAt: serverTimestamp(),
            reviewedBy: OTHER_STUDENT_ID,
            updatedAt: serverTimestamp()
        });
        await assertFails(batch.commit());
    });
});




describe("SplitStay owner KYC application workflow", () => {
    const applicationPath = `ownerApplications/${OWNER_ID}`;

    async function seedKycAccounts() {
        await testEnv.withSecurityRulesDisabled(async (context) => {
            const db = context.firestore();
            await setDoc(doc(db, `users/${OWNER_ID}`), {
                uid: OWNER_ID,
                email: "owner@example.com",
                fullName: "Owner One",
                phoneNumber: "+919876543210",
                role: "OWNER",
                accountStatus: "PENDING_KYC",
                propertyName: "Example PG"
            });
            await setDoc(doc(db, `users/${STUDENT_ID}`), {
                uid: STUDENT_ID,
                role: "STUDENT",
                accountStatus: "ACTIVE"
            });
            await setDoc(doc(db, `users/${ADMIN_ID}`), {
                uid: ADMIN_ID,
                email: "admin@example.com",
                fullName: "Admin",
                phoneNumber: "",
                role: "ADMIN",
                accountStatus: "ACTIVE"
            });
        });
    }

    function validApplication() {
        return {
            ownerId: OWNER_ID,
            ownerName: "Owner One",
            email: "owner@example.com",
            phoneNumber: "+919876543210",
            propertyName: "Example PG",
            propertyType: "PG",
            propertyAddress: "123 Main Street, Ahmedabad",
            city: "Ahmedabad",
            pincode: "380001",
            identityType: "PAN Card",
            identityDocumentSelected: true,
            propertyPhotoCount: 2,
            status: "PENDING_REVIEW",
            rejectionReason: "",
            submittedAt: serverTimestamp(),
            updatedAt: serverTimestamp()
        };
    }

    async function submitAsOwner() {
        const db = ownerContext().firestore();
        const batch = writeBatch(db);
        batch.set(doc(db, applicationPath), validApplication());
        batch.update(doc(db, `users/${OWNER_ID}`), {
            accountStatus: "PENDING_APPROVAL"
        });
        await assertSucceeds(batch.commit());
    }

    it("allows an owner to submit metadata and move to pending approval atomically", async () => {
        await seedKycAccounts();
        await submitAsOwner();
        const db = ownerContext().firestore();
        const application = await assertSucceeds(getDoc(doc(db, applicationPath)));
        assert.equal(application.data().status, "PENDING_REVIEW");
        const profile = await assertSucceeds(getDoc(doc(db, `users/${OWNER_ID}`)));
        assert.equal(profile.data().accountStatus, "PENDING_APPROVAL");
    });

    it("denies an owner from approving their own KYC application", async () => {
        await seedKycAccounts();
        await submitAsOwner();
        const db = ownerContext().firestore();
        await assertFails(updateDoc(doc(db, applicationPath), {
            status: "APPROVED",
            rejectionReason: "",
            reviewedAt: serverTimestamp(),
            reviewedBy: OWNER_ID,
            updatedAt: serverTimestamp()
        }));
    });

    it("allows only an admin to list pending owner applications", async () => {
        await seedKycAccounts();
        await submitAsOwner();
        const adminDb = adminContext().firestore();
        const result = await assertSucceeds(getDocs(query(
            collection(adminDb, "ownerApplications"),
            where("status", "==", "PENDING_REVIEW")
        )));
        assert.equal(result.size, 1);

        const studentDb = studentContext().firestore();
        await assertFails(getDocs(query(
            collection(studentDb, "ownerApplications"),
            where("status", "==", "PENDING_REVIEW")
        )));
    });

    it("allows an admin to approve an owner and update the profile atomically", async () => {
        await seedKycAccounts();
        await submitAsOwner();
        const db = adminContext().firestore();
        const batch = writeBatch(db);
        batch.update(doc(db, applicationPath), {
            status: "APPROVED",
            rejectionReason: "",
            reviewedAt: serverTimestamp(),
            reviewedBy: ADMIN_ID,
            updatedAt: serverTimestamp()
        });
        batch.update(doc(db, `users/${OWNER_ID}`), {
            accountStatus: "APPROVED"
        });
        await assertSucceeds(batch.commit());
    });

    it("allows an admin to reject an owner with a reason and update the profile atomically", async () => {
        await seedKycAccounts();
        await submitAsOwner();
        const db = adminContext().firestore();
        const batch = writeBatch(db);
        batch.update(doc(db, applicationPath), {
            status: "REJECTED",
            rejectionReason: "Please provide a clearer property address.",
            reviewedAt: serverTimestamp(),
            reviewedBy: ADMIN_ID,
            updatedAt: serverTimestamp()
        });
        batch.update(doc(db, `users/${OWNER_ID}`), {
            accountStatus: "REJECTED"
        });
        await assertSucceeds(batch.commit());
    });

    it("denies an owner from reading another owner's application", async () => {
        await seedKycAccounts();
        await testEnv.withSecurityRulesDisabled(async (context) => {
            await setDoc(doc(context.firestore(), "ownerApplications/owner-2"), {
                ownerId: "owner-2",
                status: "PENDING_REVIEW"
            });
        });
        await assertFails(getDoc(doc(ownerContext().firestore(), "ownerApplications/owner-2")));
    });
});

describe("SplitStay transactional room bed counters", () => {
    const roomDocumentPath = `properties/${PROPERTY_ID}/rooms/${ROOM_ID}`;
    const roomBedsPath = `${roomDocumentPath}/beds`;

    async function seedRoom({ bedCount = 0, includeCounter = true, bedIds = [] } = {}) {
        await testEnv.withSecurityRulesDisabled(async (context) => {
            const db = context.firestore();
            await setDoc(doc(db, `users/${OWNER_ID}`), {
                uid: OWNER_ID,
                role: "OWNER",
                accountStatus: "APPROVED"
            });
            await setDoc(doc(db, `properties/${PROPERTY_ID}`), {
                ownerUid: OWNER_ID,
                propertyName: "Example PG"
            });
            await setDoc(doc(db, roomDocumentPath), {
                ownerUid: OWNER_ID,
                roomNumber: "101",
                floor: "1",
                roomType: "Shared",
                capacity: 4,
                description: "",
                ...(includeCounter ? {
                    bedCount,
                    lastBedMutation: { type: "NONE", bedId: "" }
                } : {}),
                createdAt: Timestamp.now(),
                updatedAt: Timestamp.now()
            });
            for (const bedId of bedIds) {
                await setDoc(doc(db, `${roomBedsPath}/${bedId}`), {
                    ownerUid: OWNER_ID,
                    bedNumber: bedId,
                    status: "AVAILABLE",
                    monthlyRent: 8000,
                    expectedAvailableDate: "",
                    expectedAvailableAt: null,
                    createdAt: Timestamp.now(),
                    updatedAt: Timestamp.now()
                });
            }
        });
    }

    it("allows adding a bed only with an atomic room counter increment", async () => {
        await seedRoom();
        const db = ownerContext().firestore();
        const batch = writeBatch(db);
        batch.update(doc(db, roomDocumentPath), {
            bedCount: 1,
            lastBedMutation: { type: "ADD", bedId: "BED-2" },
            updatedAt: Timestamp.now()
        });
        batch.set(doc(db, `${roomBedsPath}/BED-2`), {
            ownerUid: OWNER_ID,
            bedNumber: "BED-2",
            status: "AVAILABLE",
            monthlyRent: 8000,
            expectedAvailableDate: "",
            expectedAvailableAt: null,
            createdAt: Timestamp.now(),
            updatedAt: Timestamp.now()
        });
        await assertSucceeds(batch.commit());
    });

    it("allows normal room edits after a previous bed add or delete", async () => {
        await seedRoom({ bedCount: 1, bedIds: ["BED-1"] });
        await testEnv.withSecurityRulesDisabled(async (context) => {
            const db = context.firestore();
            await updateDoc(doc(db, roomDocumentPath), {
                lastBedMutation: { type: "ADD", bedId: "BED-1" }
            });
        });

        const db = ownerContext().firestore();
        await assertSucceeds(updateDoc(doc(db, roomDocumentPath), {
            description: "Updated after bed add",
            updatedAt: Timestamp.now()
        }));

        await testEnv.withSecurityRulesDisabled(async (context) => {
            const adminDb = context.firestore();
            await updateDoc(doc(adminDb, roomDocumentPath), {
                lastBedMutation: { type: "DELETE", bedId: "BED-1" }
            });
        });

        await assertSucceeds(updateDoc(doc(db, roomDocumentPath), {
            description: "Updated after bed delete",
            updatedAt: Timestamp.now()
        }));
    });

    it("denies bed creation without the matching room counter increment", async () => {
        await seedRoom();
        const db = ownerContext().firestore();
        await assertFails(setDoc(doc(db, `${roomBedsPath}/BED-2`), {
            ownerUid: OWNER_ID,
            bedNumber: "BED-2",
            status: "AVAILABLE",
            monthlyRent: 8000,
            expectedAvailableDate: "",
            expectedAvailableAt: null,
            createdAt: Timestamp.now(),
            updatedAt: Timestamp.now()
        }));
    });

    it("allows deleting an available bed only with an atomic counter decrement", async () => {
        await seedRoom({ bedCount: 1, bedIds: ["BED-1"] });
        const db = ownerContext().firestore();
        const batch = writeBatch(db);
        batch.update(doc(db, roomDocumentPath), {
            bedCount: 0,
            lastBedMutation: { type: "DELETE", bedId: "BED-1" },
            updatedAt: Timestamp.now()
        });
        batch.delete(doc(db, `${roomBedsPath}/BED-1`));
        await assertSucceeds(batch.commit());
    });

    it("denies deleting a room while its bed counter is nonzero", async () => {
        await seedRoom({ bedCount: 1, bedIds: ["BED-1"] });
        const db = ownerContext().firestore();
        const batch = writeBatch(db);
        batch.delete(doc(db, roomDocumentPath));
        await assertFails(batch.commit());
    });

    it("allows deleting a room only after its counter reaches zero", async () => {
        await seedRoom();
        const db = ownerContext().firestore();
        const batch = writeBatch(db);
        batch.delete(doc(db, roomDocumentPath));
        await assertSucceeds(batch.commit());
    });

    it("allows one-time counter migration for an existing legacy room", async () => {
        await seedRoom({ includeCounter: false, bedIds: ["BED-1"] });
        const db = ownerContext().firestore();
        await assertSucceeds(updateDoc(doc(db, roomDocumentPath), {
            bedCount: 1,
            lastBedMutation: { type: "NONE", bedId: "" },
            updatedAt: Timestamp.now()
        }));
        const batch = writeBatch(db);
        batch.delete(doc(db, roomDocumentPath));
        await assertFails(batch.commit());
    });

    it("denies deleting a bed without the matching room counter decrement", async () => {
        await seedRoom({ bedCount: 1, bedIds: ["BED-1"] });
        const db = ownerContext().firestore();
        const batch = writeBatch(db);
        batch.delete(doc(db, `${roomBedsPath}/BED-1`));
        await assertFails(batch.commit());
    });

    it("denies an owner from changing the counter without a bed mutation", async () => {
        await seedRoom({ bedCount: 1, bedIds: ["BED-1"] });
        const db = ownerContext().firestore();
        await assertFails(updateDoc(doc(db, roomDocumentPath), {
            bedCount: 0,
            lastBedMutation: { type: "NONE", bedId: "" },
            updatedAt: Timestamp.now()
        }));
    });
});

describe("SplitStay rent-cycle collection-group access", () => {
    const cyclePath = `bookings/${BOOKING_ID}/rentCycles/2026-12`;

    async function seedRentCycle() {
        await testEnv.withSecurityRulesDisabled(async (context) => {
            const db = context.firestore();
            await setDoc(doc(db, `users/${STUDENT_ID}`), {
                uid: STUDENT_ID,
                role: "STUDENT",
                accountStatus: "ACTIVE"
            });
            await setDoc(doc(db, `users/${OWNER_ID}`), {
                uid: OWNER_ID,
                role: "OWNER",
                accountStatus: "APPROVED"
            });
            await setDoc(doc(db, bookingPath), {
                studentId: STUDENT_ID,
                ownerId: OWNER_ID,
                status: "APPROVED",
                tokenPaymentStatus: "VERIFIED",
                monthlyRent: 10000,
                tokenAmount: 1000,
                propertyId: PROPERTY_ID,
                propertyName: "Example PG",
                studentName: "Student One"
            });
            await setDoc(doc(db, cyclePath), {
                bookingId: BOOKING_ID,
                studentId: STUDENT_ID,
                ownerId: OWNER_ID,
                month: "2026-12",
                periodStart: "2026-12-01",
                periodEnd: "2026-12-31",
                dueDate: "2026-12-01",
                graceEndDate: "2026-12-05",
                monthlyRent: 10000,
                amountDue: 10000,
                tokenCreditApplied: 0,
                amountPaid: 0,
                balance: 10000,
                creditAmount: 0,
                status: "DUE",
                adjustmentReason: "",
                lastPaymentAttemptId: "",
                updatedAt: Timestamp.now()
            });
        });
    }


    function addRentUtrClaim(batch, db, attemptId, cycleId = "2026-12") {
        batch.set(doc(db, `rentPaymentUtrClaims/${attemptId}`), {
            utr: attemptId,
            bookingId: BOOKING_ID,
            cycleId,
            attemptId,
            studentId: STUDENT_ID,
            createdAt: Timestamp.now()
        });
    }

    it("allows only the owner to create a valid rent cycle for a verified booking", async () => {
        await seedRentCycle();
        const ownerDb = ownerContext().firestore();
        const now = Timestamp.now();
        await assertSucceeds(setDoc(
            doc(ownerDb, `bookings/${BOOKING_ID}/rentCycles/2027-01`),
            {
                bookingId: BOOKING_ID,
                studentId: STUDENT_ID,
                studentName: "Student One",
                ownerId: OWNER_ID,
                propertyId: PROPERTY_ID,
                propertyName: "Example PG",
                month: "2027-01",
                periodStart: "2027-01-01",
                periodEnd: "2027-01-31",
                dueDate: "2027-01-01",
                graceEndDate: "2027-01-05",
                monthlyRent: 10000,
                amountDue: 10000,
                tokenCreditApplied: 0,
                amountPaid: 0,
                balance: 10000,
                creditAmount: 0,
                status: "DUE",
                adjustmentReason: "",
                lastPaymentAttemptId: "",
                createdAt: now,
                updatedAt: now
            }
        ));

        const studentDb = studentContext().firestore();
        await assertFails(setDoc(
            doc(studentDb, `bookings/${BOOKING_ID}/rentCycles/2027-02`),
            {
                bookingId: BOOKING_ID,
                studentId: STUDENT_ID,
                studentName: "Student One",
                ownerId: OWNER_ID,
                propertyId: PROPERTY_ID,
                propertyName: "Example PG",
                month: "2027-02",
                periodStart: "2027-02-01",
                periodEnd: "2027-02-28",
                dueDate: "2027-02-01",
                graceEndDate: "2027-02-05",
                monthlyRent: 10000,
                amountDue: 10000,
                tokenCreditApplied: 0,
                amountPaid: 0,
                balance: 10000,
                creditAmount: 0,
                status: "DUE",
                adjustmentReason: "",
                lastPaymentAttemptId: "",
                createdAt: now,
                updatedAt: now
            }
        ));
    });

    it("allows a student to query their rent cycles across bookings", async () => {
        await seedRentCycle();
        const db = studentContext().firestore();
        const result = await assertSucceeds(
            getDocs(query(
                collectionGroup(db, "rentCycles"),
                where("studentId", "==", STUDENT_ID)
            ))
        );
        assert.equal(result.size, 1);
        assert.equal(result.docs[0].id, "2026-12");
    });

    it("allows an owner to query rent cycles for their bookings", async () => {
        await seedRentCycle();
        const db = ownerContext().firestore();
        const result = await assertSucceeds(
            getDocs(query(
                collectionGroup(db, "rentCycles"),
                where("ownerId", "==", OWNER_ID)
            ))
        );
        assert.equal(result.size, 1);
        assert.equal(result.docs[0].id, "2026-12");
    });


    it("allows a student rent submission and owner verification as one atomic batch", async () => {
        await seedRentCycle();
        const attemptId = "UTR123456";
        const studentDb = studentContext().firestore();
        const attemptRef = doc(studentDb, `${cyclePath}/paymentAttempts/${attemptId}`);
        const submitBatch1 = writeBatch(studentDb);
        submitBatch1.set(doc(studentDb, `${cyclePath}/paymentAttempts/_pending`), {

            attemptId: attemptId,

            status: "SUBMITTED",

            updatedAt: Timestamp.now()

        });
        addRentUtrClaim(submitBatch1, studentDb, attemptId);
        submitBatch1.set(doc(studentDb, `${cyclePath}/paymentAttempts/${attemptId}`), {
            attemptId,
            bookingId: BOOKING_ID,
            cycleId: "2026-12",
            studentId: STUDENT_ID,
            ownerId: OWNER_ID,
            amount: 500,
            utr: attemptId,
            status: "SUBMITTED",
            submittedAt: Timestamp.now(),
            verifiedAt: null,
            verifiedBy: null,
            rejectionReason: null
        });
        await assertSucceeds(submitBatch1.commit());

        const ownerDb = ownerContext().firestore();
        const batch = writeBatch(ownerDb);
        batch.update(doc(ownerDb, cyclePath), {
            amountPaid: 500,
            balance: 9500,
            status: "PARTIALLY_PAID",
            lastPaymentAttemptId: attemptId,
            updatedAt: Timestamp.now()
        });
        batch.update(doc(ownerDb, `${cyclePath}/paymentAttempts/_pending`), {
            status: "VERIFIED",
            updatedAt: Timestamp.now()
        });
        batch.update(doc(ownerDb, `${cyclePath}/paymentAttempts/${attemptId}`), {
            status: "VERIFIED",
            verifiedAt: Timestamp.now(),
            verifiedBy: OWNER_ID,
            rejectionReason: null
        });
        await assertSucceeds(batch.commit());
    });

    it("denies reuse of a rent payment UTR across different rent cycles", async () => {
        await seedRentCycle();
        const studentDb = studentContext().firestore();
        const attemptId = "UTRGLOBAL1";
        const firstBatch = writeBatch(studentDb);
        firstBatch.set(doc(studentDb, `${cyclePath}/paymentAttempts/_pending`), {
            attemptId, status: "SUBMITTED", updatedAt: Timestamp.now()
        });
        addRentUtrClaim(firstBatch, studentDb, attemptId, "2026-12");
        firstBatch.set(doc(studentDb, `${cyclePath}/paymentAttempts/${attemptId}`), {
            attemptId, bookingId: BOOKING_ID, cycleId: "2026-12",
            studentId: STUDENT_ID, ownerId: OWNER_ID, amount: 500,
            utr: attemptId, status: "SUBMITTED", submittedAt: Timestamp.now(),
            verifiedAt: null, verifiedBy: null, rejectionReason: null
        });
        await assertSucceeds(firstBatch.commit());

        const secondCyclePath = `bookings/${BOOKING_ID}/rentCycles/2027-01`;
        await testEnv.withSecurityRulesDisabled(async (context) => {
            await setDoc(doc(context.firestore(), secondCyclePath), {
                bookingId: BOOKING_ID, studentId: STUDENT_ID, ownerId: OWNER_ID,
                month: "2027-01", amountDue: 10000, amountPaid: 0, balance: 10000,
                tokenCreditApplied: 0, creditAmount: 0, status: "DUE",
                adjustmentReason: "", lastPaymentAttemptId: ""
            });
        });

        const secondBatch = writeBatch(studentDb);
        secondBatch.set(doc(studentDb, `${secondCyclePath}/paymentAttempts/_pending`), {
            attemptId, status: "SUBMITTED", updatedAt: Timestamp.now()
        });
        addRentUtrClaim(secondBatch, studentDb, attemptId, "2027-01");
        secondBatch.set(doc(studentDb, `${secondCyclePath}/paymentAttempts/${attemptId}`), {
            attemptId, bookingId: BOOKING_ID, cycleId: "2027-01",
            studentId: STUDENT_ID, ownerId: OWNER_ID, amount: 500,
            utr: attemptId, status: "SUBMITTED", submittedAt: Timestamp.now(),
            verifiedAt: null, verifiedBy: null, rejectionReason: null
        });
        await assertFails(secondBatch.commit());
    });

    it("denies a second rent payment attempt while one is pending", async () => {
        await seedRentCycle();
        const studentDb = studentContext().firestore();
        const firstId = "UTR111111";
        const secondId = "UTR222222";
        const batch = writeBatch(studentDb);
        batch.set(doc(studentDb, `${cyclePath}/paymentAttempts/_pending`), {

            attemptId: firstId,

            status: "SUBMITTED",

            updatedAt: Timestamp.now()

        });
        addRentUtrClaim(batch, studentDb, firstId);
        batch.set(doc(studentDb, `${cyclePath}/paymentAttempts/${firstId}`), {
            attemptId: firstId,
            bookingId: BOOKING_ID,
            cycleId: "2026-12",
            studentId: STUDENT_ID,
            ownerId: OWNER_ID,
            amount: 500,
            utr: firstId,
            status: "SUBMITTED",
            submittedAt: Timestamp.now(),
            verifiedAt: null,
            verifiedBy: null,
            rejectionReason: null
        });
        await assertSucceeds(batch.commit());

        await assertFails(setDoc(doc(studentDb, `${cyclePath}/paymentAttempts/${secondId}`), {
            attemptId: secondId,
            bookingId: BOOKING_ID,
            cycleId: "2026-12",
            studentId: STUDENT_ID,
            ownerId: OWNER_ID,
            amount: 500,
            utr: secondId,
            status: "SUBMITTED",
            submittedAt: Timestamp.now(),
            verifiedAt: null,
            verifiedBy: null,
            rejectionReason: null
        }));
    });

    it("allows an owner to reject a rent payment submission", async () => {
        await seedRentCycle();
        const attemptId = "UTR654321";
        const studentDb = studentContext().firestore();
        const submitBatch2 = writeBatch(studentDb);
        submitBatch2.set(doc(studentDb, `${cyclePath}/paymentAttempts/_pending`), {

            attemptId: attemptId,

            status: "SUBMITTED",

            updatedAt: Timestamp.now()

        });
        addRentUtrClaim(submitBatch2, studentDb, attemptId);
        submitBatch2.set(doc(studentDb, `${cyclePath}/paymentAttempts/${attemptId}`), {
            attemptId,
            bookingId: BOOKING_ID,
            cycleId: "2026-12",
            studentId: STUDENT_ID,
            ownerId: OWNER_ID,
            amount: 500,
            utr: attemptId,
            status: "SUBMITTED",
            submittedAt: Timestamp.now(),
            verifiedAt: null,
            verifiedBy: null,
            rejectionReason: null
        });
        await assertSucceeds(submitBatch2.commit());

        const ownerDb = ownerContext().firestore();
        const rejectBatch = writeBatch(ownerDb);
        rejectBatch.update(doc(ownerDb, `${cyclePath}/paymentAttempts/_pending`), {
            status: "REJECTED",
            updatedAt: Timestamp.now()
        });
        rejectBatch.update(doc(ownerDb, `${cyclePath}/paymentAttempts/${attemptId}`), {
            status: "REJECTED",
            verifiedAt: Timestamp.now(),
            verifiedBy: OWNER_ID,
            rejectionReason: "UTR does not match the bank transaction."
        });
        await assertSucceeds(rejectBatch.commit());

        const retryId = "UTR654322";
        const retryBatch = writeBatch(studentDb);
        retryBatch.update(doc(studentDb, `${cyclePath}/paymentAttempts/_pending`), {
            attemptId: retryId,
            status: "SUBMITTED",
            updatedAt: Timestamp.now()
        });
        addRentUtrClaim(retryBatch, studentDb, retryId);
        retryBatch.set(doc(studentDb, `${cyclePath}/paymentAttempts/${retryId}`), {
            attemptId: retryId,
            bookingId: BOOKING_ID,
            cycleId: "2026-12",
            studentId: STUDENT_ID,
            ownerId: OWNER_ID,
            amount: 500,
            utr: retryId,
            status: "SUBMITTED",
            submittedAt: Timestamp.now(),
            verifiedAt: null,
            verifiedBy: null,
            rejectionReason: null
        });
        await assertSucceeds(retryBatch.commit());
    });

    it("denies a student from verifying their own rent payment", async () => {
        await seedRentCycle();
        const attemptId = "UTR987654";
        const studentDb = studentContext().firestore();
        const attemptRef = doc(studentDb, `${cyclePath}/paymentAttempts/${attemptId}`);
        const submitBatch3 = writeBatch(studentDb);
        submitBatch3.set(doc(studentDb, `${cyclePath}/paymentAttempts/_pending`), {

            attemptId: attemptId,

            status: "SUBMITTED",

            updatedAt: Timestamp.now()

        });
        addRentUtrClaim(submitBatch3, studentDb, attemptId);
        submitBatch3.set(doc(studentDb, `${cyclePath}/paymentAttempts/${attemptId}`), {
            attemptId,
            bookingId: BOOKING_ID,
            cycleId: "2026-12",
            studentId: STUDENT_ID,
            ownerId: OWNER_ID,
            amount: 500,
            utr: attemptId,
            status: "SUBMITTED",
            submittedAt: Timestamp.now(),
            verifiedAt: null,
            verifiedBy: null,
            rejectionReason: null
        });
        await assertSucceeds(submitBatch3.commit());
        await assertFails(updateDoc(attemptRef, {
            status: "VERIFIED",
            verifiedAt: Timestamp.now(),
            verifiedBy: STUDENT_ID,
            rejectionReason: null
        }));
    });

    it("preserves verified rent and records overpayment as credit after move-out adjustment", async () => {
        await seedRentCycle();
        const db = ownerContext().firestore();
        const cycleRef = doc(db, cyclePath);
        await testEnv.withSecurityRulesDisabled(async (context) => {
            await updateDoc(doc(context.firestore(), cyclePath), {
                amountPaid: 5000,
                balance: 5000
            });
        });

        await assertSucceeds(updateDoc(cycleRef, {
            periodStart: "2026-12-01",
            periodEnd: "2026-12-10",
            dueDate: "2026-12-01",
            graceEndDate: "2026-12-05",
            amountDue: 4000,
            tokenCreditApplied: 1000,
            balance: 0,
            creditAmount: 2000,
            status: "CREDIT",
            adjustmentReason: "MOVE_OUT_OR_EXTENSION_RECALCULATION",
            updatedAt: Timestamp.now()
        }));
        const adjusted = await getDoc(cycleRef);
        assert.equal(adjusted.data().amountPaid, 5000);
        assert.equal(adjusted.data().creditAmount, 2000);
        assert.equal(adjusted.data().balance, 0);
    });

    it("denies rent-cycle recalculation while a payment is awaiting verification", async () => {
        await seedRentCycle();
        const studentDb = studentContext().firestore();
        const attemptId = "UTRLOCK1";
        const submit = writeBatch(studentDb);
        submit.set(doc(studentDb, `${cyclePath}/paymentAttempts/_pending`), {
            attemptId,
            status: "SUBMITTED",
            updatedAt: Timestamp.now()
        });
        addRentUtrClaim(submit, studentDb, attemptId);
        submit.set(doc(studentDb, `${cyclePath}/paymentAttempts/${attemptId}`), {
            attemptId,
            bookingId: BOOKING_ID,
            cycleId: "2026-12",
            studentId: STUDENT_ID,
            ownerId: OWNER_ID,
            amount: 500,
            utr: attemptId,
            status: "SUBMITTED",
            submittedAt: Timestamp.now(),
            verifiedAt: null,
            verifiedBy: null,
            rejectionReason: null
        });
        await assertSucceeds(submit.commit());

        const ownerDb = ownerContext().firestore();
        await assertFails(updateDoc(doc(ownerDb, cyclePath), {
            periodStart: "2026-12-01",
            periodEnd: "2026-12-10",
            dueDate: "2026-12-01",
            graceEndDate: "2026-12-05",
            amountDue: 4000,
            tokenCreditApplied: 1000,
            balance: 3000,
            creditAmount: 0,
            status: "DUE",
            adjustmentReason: "MOVE_OUT_OR_EXTENSION_RECALCULATION",
            updatedAt: Timestamp.now()
        }));
    });

    it("denies an owner from changing rent without the required adjustment reason", async () => {
        await seedRentCycle();
        const db = ownerContext().firestore();
        await assertFails(updateDoc(doc(db, cyclePath), {
            amountDue: 9000,
            balance: 9000,
            adjustmentReason: "MANUAL_EDIT",
            updatedAt: Timestamp.now()
        }));
    });

    it("denies another student from reading a rent cycle", async () => {
        await seedRentCycle();
        const db = studentContext(OTHER_STUDENT_ID).firestore();
        await assertFails(getDoc(doc(db, cyclePath)));
    });
});

describe("SplitStay actual vacancy date security", () => {
    async function seedOccupiedBooking(moveInDateAt) {
        await seedScenario({
            bookingStatus: "APPROVED",
            tokenPaymentStatus: "VERIFIED",
            bedStatus: "OCCUPIED",
            moveInDateAt
        });
    }

    it("denies an owner from confirming vacancy before the move-in date", async () => {
        const moveInAt = futureDate(10);
        await seedOccupiedBooking(moveInAt);
        const db = ownerContext().firestore();
        const batch = writeBatch(db);
        const yesterday = new Date(Date.now() - 86400000).toISOString().slice(0, 10);
        const todayAt = Timestamp.now();
        const today = new Date().toISOString().slice(0, 10);
        batch.update(doc(db, bookingPath), {
            actualVacatedDate: yesterday,
            earlyVacancyConfirmedAt: todayAt,
            bedAvailableFrom: today,
            bedAvailableAt: todayAt,
            status: "COMPLETED",
            updatedAt: todayAt
        });
        batch.update(doc(db, bedPath), {
            expectedAvailableDate: today,
            expectedAvailableAt: todayAt,
            updatedAt: todayAt
        });
        await assertFails(batch.commit());
    });

    it("allows an owner to confirm a vacancy on or after move-in", async () => {
        const moveInAt = pastDate();
        await seedOccupiedBooking(moveInAt);
        const db = ownerContext().firestore();
        const vacatedDate = moveInAt.toDate().toISOString().slice(0, 10);
        const availableAt = Timestamp.fromDate(
            new Date(moveInAt.toDate().getTime() + 24 * 60 * 60 * 1000)
        );
        const availableDate = availableAt.toDate().toISOString().slice(0, 10);
        const batch = writeBatch(db);
        batch.update(doc(db, bookingPath), {
            actualVacatedDate: vacatedDate,
            earlyVacancyConfirmedAt: Timestamp.now(),
            bedAvailableFrom: availableDate,
            bedAvailableAt: availableAt,
            status: "COMPLETED",
            updatedAt: Timestamp.now()
        });
        batch.update(doc(db, bedPath), {
            expectedAvailableDate: availableDate,
            expectedAvailableAt: availableAt,
            updatedAt: Timestamp.now()
        });
        await assertSucceeds(batch.commit());
    });
});

describe("SplitStay two-step booking cancellation security", () => {
    it("denies booking cancellation while token payment is submitted", async () => {
        await seedScenario({
            attemptStatus: "SUBMITTED",
            tokenPaymentStatus: "PENDING"
        });

        await assertFails(studentBookingOnlyCancellation());
    });

    it("allows booking cancellation after token rejection without releasing the bed yet", async () => {
        await seedScenario({
            attemptStatus: "REJECTED",
            tokenPaymentStatus: "PENDING",
            retryCount: 1
        });

        await assertSucceeds(studentBookingOnlyCancellation());

        const { booking, bed } = await readBookingAndBed();
        assert.equal(booking.status, "CANCELLED");
        assert.equal(bed.status, "LOCKED");
        assert.equal(bed.activeBookingId, BOOKING_ID);
    });

    it("allows bed release as a separate operation after cancellation", async () => {
        await seedScenario({
            attemptStatus: "REJECTED",
            tokenPaymentStatus: "PENDING",
            retryCount: 1
        });

        await assertSucceeds(studentBookingOnlyCancellation());
        await assertSucceeds(studentBedOnlyRelease());

        const { booking, bed } = await readBookingAndBed();
        assert.equal(booking.status, "CANCELLED");
        assert.equal(bed.status, "AVAILABLE");
        assert.equal("activeBookingId" in bed, false);
        assert.equal("lockedByStudentId" in bed, false);
    });

    it("denies bed release before the booking has been cancelled", async () => {
        await seedScenario();

        await assertFails(studentBedOnlyRelease());

        const { booking, bed } = await readBookingAndBed();
        assert.equal(booking.status, "PENDING");
        assert.equal(bed.status, "LOCKED");
        assert.equal(bed.activeBookingId, BOOKING_ID);
    });

    it("denies cancellation and bed release by a different student", async () => {
        await seedScenario();

        await assertFails(
            studentBookingOnlyCancellation(OTHER_STUDENT_ID)
        );
        await assertFails(
            studentBedOnlyRelease(OTHER_STUDENT_ID)
        );

        const { booking, bed } = await readBookingAndBed();
        assert.equal(booking.status, "PENDING");
        assert.equal(bed.status, "LOCKED");
    });

    it("allows cancellation and separate release after token verification", async () => {
        await seedScenario({
            bookingStatus: "APPROVED",
            tokenPaymentStatus: "VERIFIED",
            attemptStatus: "VERIFIED",
            bedStatus: "OCCUPIED"
        });

        await assertSucceeds(studentBookingOnlyCancellation());
        await assertSucceeds(studentBedOnlyRelease());

        const { booking, bed } = await readBookingAndBed();
        assert.equal(booking.status, "CANCELLED");
        assert.equal(booking.tokenPaymentStatus, "VERIFIED");
        assert.equal(booking.tokenPaymentAttemptStatus, "VERIFIED");
        assert.equal(bed.status, "AVAILABLE");
    });

    it("denies cancellation when the move-in date has passed", async () => {
        await seedScenario({
            moveInDateAt: pastDate()
        });

        await assertFails(studentBookingOnlyCancellation());

        const { booking, bed } = await readBookingAndBed();
        assert.equal(booking.status, "PENDING");
        assert.equal(bed.status, "LOCKED");
    });

    it("can retry bed release after the first release attempt fails", async () => {
        await seedScenario({
            attemptStatus: "REJECTED",
            tokenPaymentStatus: "PENDING",
            retryCount: 1
        });

        await assertSucceeds(studentBookingOnlyCancellation());

        // Simulate a failed release caused by a stale bed-to-booking link.
        // The bed exists, but it points at a different booking, so the rules
        // must deny release without throwing a missing-resource evaluation error.
        await testEnv.withSecurityRulesDisabled(async (context) => {
            await seedBed(context, "LOCKED", "different-booking");
        });

        await assertFails(studentBedOnlyRelease());

        // Restore the correct link and retry the same two-step release.
        await testEnv.withSecurityRulesDisabled(async (context) => {
            await seedBed(context, "LOCKED", BOOKING_ID);
        });

        await assertSucceeds(studentBedOnlyRelease());

        const { booking, bed } = await readBookingAndBed();
        assert.equal(booking.status, "CANCELLED");
        assert.equal(bed.status, "AVAILABLE");
        assert.equal("activeBookingId" in bed, false);
    });

    it("expires an unpaid token booking after the original deadline and releases only its linked bed", async () => {
        await seedScenario();

        await testEnv.withSecurityRulesDisabled(async (context) => {
            await updateDoc(doc(context.firestore(), bookingPath), {
                tokenPaymentDeadline: pastDate()
            });
        });

        await assertSucceeds(studentExpiresTokenPayment());
        let { booking, bed } = await readBookingAndBed();
        assert.equal(booking.status, "REJECTED");
        assert.equal(booking.tokenPaymentStatus, "EXPIRED");
        assert.equal(bed.status, "LOCKED");

        await assertSucceeds(studentExpiredTokenBedRelease());
        ({ booking, bed } = await readBookingAndBed());
        assert.equal(booking.tokenPaymentStatus, "EXPIRED");
        assert.equal(bed.status, "AVAILABLE");
        assert.equal("activeBookingId" in bed, false);
        assert.equal("lockedByStudentId" in bed, false);
    });

    it("does not expire a submitted payment even when the original deadline has passed", async () => {
        await seedScenario({
            attemptStatus: "SUBMITTED",
            tokenPaymentStatus: "PENDING"
        });

        await testEnv.withSecurityRulesDisabled(async (context) => {
            await updateDoc(doc(context.firestore(), bookingPath), {
                tokenPaymentDeadline: pastDate()
            });
        });

        await assertFails(studentExpiresTokenPayment());
        const { booking, bed } = await readBookingAndBed();
        assert.equal(booking.status, "PENDING");
        assert.equal(booking.tokenPaymentAttemptStatus, "SUBMITTED");
        assert.equal(bed.status, "LOCKED");
    });

    it("expires a rejected token attempt only after its retry deadline", async () => {
        await seedScenario({
            attemptStatus: "REJECTED",
            tokenPaymentStatus: "PENDING",
            retryCount: 1
        });

        await testEnv.withSecurityRulesDisabled(async (context) => {
            await updateDoc(doc(context.firestore(), bookingPath), {
                tokenPaymentRetryDeadline: pastDate()
            });
        });

        await assertSucceeds(studentExpiresTokenPayment());
        const { booking, bed } = await readBookingAndBed();
        assert.equal(booking.status, "REJECTED");
        assert.equal(booking.tokenPaymentStatus, "EXPIRED");
        assert.equal(booking.tokenPaymentAttemptStatus, "REJECTED");
        assert.equal(bed.status, "LOCKED");
    });

    it("allows a rejected token-payment retry while its retry window is active after the original deadline", async () => {
        await seedScenario({
            attemptStatus: "REJECTED",
            tokenPaymentStatus: "PENDING",
            retryCount: 1
        });

        await testEnv.withSecurityRulesDisabled(async (context) => {
            await updateDoc(doc(context.firestore(), bookingPath), {
                tokenPaymentDeadline: Timestamp.fromDate(
                    new Date(Date.now() - 60 * 1000)
                )
            });
        });

        await assertSucceeds(
            studentSubmitsTokenPayment("RETRY123456")
        );
    });

    it("allows a student to submit a token payment with a unique UTR claim", async () => {
        await seedScenario();

        await assertSucceeds(studentSubmitsTokenPayment("ABC123456789"));
    });

    it("denies reuse of a token payment UTR across different bookings", async () => {
        await seedScenario();
        await assertSucceeds(studentSubmitsTokenPayment("ABC123456789"));

        await testEnv.withSecurityRulesDisabled(async (context) => {
            await setDoc(doc(context.firestore(), "bookings/booking-2"), {
                studentId: STUDENT_ID,
                ownerId: OWNER_ID,
                status: "PENDING",
                ownerDecisionStatus: "APPROVED",
                tokenPaymentStatus: "PENDING",
                tokenPaymentDeadline: futureDate(1),
                tokenPaymentAttemptStatus: "NONE",
                tokenPaymentRetryCount: 0,
                tokenPaymentRetryDeadline: null,
                lastPaymentAttemptId: "",
                tokenAmount: 1000,
                updatedAt: Timestamp.now()
            });
        });

        await assertFails(
            studentSubmitsTokenPayment("ABC123456789", "booking-2")
        );
    });

    it("denies a token UTR claim without a matching payment attempt", async () => {
        await seedScenario();
        const db = studentContext().firestore();

        await assertFails(setDoc(doc(db, "paymentUtrClaims/ABC123456789"), {
            utr: "ABC123456789",
            bookingId: BOOKING_ID,
            attemptId: "ABC123456789",
            studentId: STUDENT_ID,
            createdAt: serverTimestamp()
        }));
    });

    it("allows the owner to verify a submitted token payment and claim an available bed", async () => {
        await seedScenario({
            attemptStatus: "SUBMITTED",
            tokenPaymentStatus: "PENDING",
            bedStatus: "AVAILABLE"
        });

        await assertSucceeds(ownerVerifiesTokenPayment());
    });

    it("rejects competing pending requests when one student's token is verified", async () => {
        await seedScenario({
            attemptStatus: "SUBMITTED",
            tokenPaymentStatus: "PENDING",
            bedStatus: "AVAILABLE"
        });

        await testEnv.withSecurityRulesDisabled(async (context) => {
            await setDoc(doc(context.firestore(), "bookings/booking-2"), {
                studentId: OTHER_STUDENT_ID,
                ownerId: OWNER_ID,
                propertyId: PROPERTY_ID,
                roomId: ROOM_ID,
                bedId: BED_ID,
                status: "PENDING",
                ownerDecisionStatus: "APPROVED",
                tokenPaymentStatus: "PENDING",
                tokenPaymentDeadline: futureDate(1),
                tokenPaymentRetryDeadline: null,
                tokenPaymentRetryCount: 0,
                tokenPaymentAttemptStatus: "NONE",
                tokenPaidAt: null,
                lastPaymentAttemptId: "",
                updatedAt: Timestamp.now()
            });
        });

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
            activeBookingId: BOOKING_ID,
            lockedByStudentId: STUDENT_ID,
            updatedAt: serverTimestamp()
        });
        batch.update(doc(db, "bookings/booking-2"), {
            status: "REJECTED",
            ownerDecisionStatus: "REJECTED",
            tokenPaymentStatus: "EXPIRED",
            tokenPaymentAttemptStatus: "REJECTED",
            tokenPaymentDeadline: null,
            tokenPaymentRetryDeadline: null,
            rejectedByBookingId: BOOKING_ID,
            updatedAt: serverTimestamp()
        });

        await assertSucceeds(batch.commit());

        let losingBooking;
        await testEnv.withSecurityRulesDisabled(async (context) => {
            losingBooking = (await getDoc(
                doc(context.firestore(), "bookings/booking-2")
            )).data();
        });
        assert.equal(losingBooking.status, "REJECTED");
        assert.equal(losingBooking.tokenPaymentStatus, "EXPIRED");
    });

    it("allows users to register only their own Android FCM device token", async () => {
        const db = studentContext().firestore();
        await assertSucceeds(setDoc(doc(db, `users/${STUDENT_ID}/devices/device-1`), {
            token: "fcm-device-token-abcdefghijklmnopqrstuvwxyz",
            platform: "ANDROID",
            updatedAt: serverTimestamp()
        }));
        await assertFails(setDoc(doc(db, `users/${OTHER_STUDENT_ID}/devices/device-2`), {
            token: "fcm-device-token-abcdefghijklmnopqrstuvwxyz",
            platform: "ANDROID",
            updatedAt: serverTimestamp()
        }));
    });

    it("does not allow clients to forge trusted notification inbox records", async () => {
        const db = studentContext().firestore();
        await assertFails(setDoc(doc(db, `users/${STUDENT_ID}/notifications/fake`), {
            title: "Fake payment verified",
            body: "This must be created by a trusted sender.",
            type: "PAYMENT_UPDATE",
            route: "STUDENT_BOOKINGS",
            read: false,
            createdAt: serverTimestamp()
        }));
    });

    it("allows the owner to reject a submitted token payment without reserving the bed", async () => {
        await seedScenario({
            attemptStatus: "SUBMITTED",
            tokenPaymentStatus: "PENDING",
            bedStatus: "AVAILABLE"
        });

        await assertSucceeds(ownerRejectsTokenPayment());
        const { bed } = await readBookingAndBed();
        assert.equal(bed.status, "AVAILABLE");
        assert.equal("activeBookingId" in bed, false);
    });
});
