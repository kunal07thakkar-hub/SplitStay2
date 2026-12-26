package com.splitstay.app.booking.data

import com.google.firebase.Timestamp

enum class BookingStatus {
    PENDING,
    APPROVED,
    REJECTED,
    CANCELLED,
    COMPLETED
}

enum class MoveOutRequestStatus {
    NONE,
    PENDING,
    APPROVED,
    REJECTED
}

enum class ExtensionRequestStatus {
    NONE,
    PENDING,
    APPROVED,
    REJECTED
}

enum class OwnerDecisionStatus {
    PENDING,
    APPROVED,
    REJECTED
}

enum class TokenPaymentStatus {
    NOT_STARTED,
    PENDING,
    VERIFIED,
    EXPIRED
}

enum class TokenPaymentAttemptStatus {
    NONE,
    SUBMITTED,
    VERIFIED,
    REJECTED
}

data class Booking(
    val id: String = "",
    val studentId: String = "",
    val studentName: String = "",
    val studentEmail: String = "",
    val studentPhone: String = "",
    val ownerId: String = "",
    val propertyId: String = "",
    val propertyName: String = "",
    val roomId: String = "",
    val roomNumber: String = "",
    val bedId: String = "",
    val bedNumber: String = "",
    val monthlyRent: Double = 0.0,

    val status: String = BookingStatus.PENDING.name,
    val moveInDate: String = "",

    // Canonical move-in cutoff timestamp.
    // Nullable for compatibility with older booking documents.
    val moveInDateAt: Timestamp? = null,

    // Owner booking decision
    val ownerDecisionStatus: String = OwnerDecisionStatus.PENDING.name,

    // Token payment details
    val tokenAmount: Double = 1000.0,
    val tokenPaymentStatus: String = TokenPaymentStatus.NOT_STARTED.name,
    val tokenPaymentDeadline: Timestamp? = null,
    val tokenPaymentRetryDeadline: Timestamp? = null,
    val tokenPaymentRetryCount: Int = 0,
    val tokenPaymentAttemptStatus: String =
        TokenPaymentAttemptStatus.NONE.name,
    val tokenPaidAt: Timestamp? = null,

    // Links booking to the latest submitted payment attempt
    val lastPaymentAttemptId: String = "",

    // Original move-out request
    val requestedMoveOutDate: String = "",
    val moveOutRequestStatus: String = MoveOutRequestStatus.NONE.name,
    val moveOutRequestedAt: Timestamp? = null,
    val approvedMoveOutDate: String = "",

    // Extension request
    val requestedExtensionMoveOutDate: String = "",
    val requestedExtensionDays: Int = 0,
    val extensionRequestStatus: String = ExtensionRequestStatus.NONE.name,
    val extensionRequestedAt: Timestamp? = null,
    val extensionApprovedAt: Timestamp? = null,

    // Early vacancy confirmation by owner
    val actualVacatedDate: String = "",
    val earlyVacancyConfirmedAt: Timestamp? = null,

    // Date and timestamp when the bed becomes available
    val bedAvailableFrom: String = "",
    val bedAvailableAt: Timestamp? = null,

    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null
)