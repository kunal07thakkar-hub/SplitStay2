package com.splitstay.app.rent.data

import com.google.firebase.Timestamp
import java.time.LocalDate

object RentCycleStatus {
    const val DUE = "DUE"
    const val PARTIALLY_PAID = "PARTIALLY_PAID"
    const val PAID = "PAID"
}

object RentPaymentStatus {
    const val SUBMITTED = "SUBMITTED"
    const val VERIFIED = "VERIFIED"
    const val REJECTED = "REJECTED"
}

data class RentCycle(
    val id: String = "",
    val bookingId: String = "",
    val studentId: String = "",
    val studentName: String = "",
    val ownerId: String = "",
    val propertyId: String = "",
    val propertyName: String = "",
    val month: String = "",
    val periodStart: String = "",
    val periodEnd: String = "",
    val dueDate: String = "",
    val graceEndDate: String = "",
    val monthlyRent: Double = 0.0,
    val amountDue: Double = 0.0,
    val tokenCreditApplied: Double = 0.0,
    val amountPaid: Double = 0.0,
    val balance: Double = 0.0,
    val creditAmount: Double = 0.0,
    val status: String = RentCycleStatus.DUE,
    val adjustmentReason: String = "",
    val lastPaymentAttemptId: String = "",
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null
) {
    fun displayStatus(today: LocalDate = LocalDate.now()): String {
        if (status == "VOIDED") return "VOIDED"
        if (creditAmount > 0.009 && balance <= 0.009) return "CREDIT"
        if (balance <= 0.009) return RentCycleStatus.PAID
        if (amountPaid > 0.009) {
            return if (isPastGrace(today)) "OVERDUE" else RentCycleStatus.PARTIALLY_PAID
        }
        return if (isPastGrace(today)) "OVERDUE" else RentCycleStatus.DUE
    }

    fun isPastGrace(today: LocalDate = LocalDate.now()): Boolean {
        val graceDate = runCatching { LocalDate.parse(graceEndDate) }.getOrNull()
            ?: return false
        return today.isAfter(graceDate)
    }
}

data class RentPaymentAttempt(
    val id: String = "",
    val attemptId: String = "",
    val bookingId: String = "",
    val cycleId: String = "",
    val studentId: String = "",
    val ownerId: String = "",
    val amount: Double = 0.0,
    val utr: String = "",
    val status: String = RentPaymentStatus.SUBMITTED,
    val submittedAt: Timestamp? = null,
    val verifiedAt: Timestamp? = null,
    val verifiedBy: String? = null,
    val rejectionReason: String? = null
)

data class RentCycleDraft(
    val cycleId: String,
    val month: String,
    val periodStart: String,
    val periodEnd: String,
    val dueDate: String,
    val graceEndDate: String,
    val monthlyRent: Double,
    val amountDue: Double,
    val tokenCreditApplied: Double
)