package com.splitstay.app.rent.data

import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.ListenerRegistration
import com.splitstay.app.booking.data.Booking
import com.splitstay.app.booking.data.OwnerUpiProfile
import com.splitstay.app.notifications.createBookingNotification
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.retryWhen
import kotlinx.coroutines.delay
import kotlinx.coroutines.tasks.await

class RentRepository(
    private val firestore: FirebaseFirestore,
    private val auth: FirebaseAuth
) {

    private suspend fun verifyUser(role: String, accountStatus: String): String {
        val user = auth.currentUser
            ?: throw IllegalStateException("Please sign in again.")

        user.reload().await()
        user.getIdToken(true).await()

        if (!user.isEmailVerified) {
            throw IllegalStateException("Please verify your email.")
        }

        val profile = firestore.collection("users").document(user.uid).get().await()
        if (profile.getString("role") != role ||
            profile.getString("accountStatus") != accountStatus
        ) {
            throw IllegalStateException("Your account is not authorized for this action.")
        }
        return user.uid
    }

    private suspend fun verifyStudent() = verifyUser("STUDENT", "ACTIVE")
    private suspend fun verifyOwner() = verifyUser("OWNER", "APPROVED")

    private fun bookingRef(bookingId: String) =
        firestore.collection("bookings").document(bookingId)

    private fun cycleRef(bookingId: String, cycleId: String) =
        bookingRef(bookingId).collection("rentCycles").document(cycleId)

    private fun attemptsRef(bookingId: String, cycleId: String) =
        cycleRef(bookingId, cycleId).collection("paymentAttempts")

    private fun pendingAttemptLockRef(bookingId: String, cycleId: String) =
        attemptsRef(bookingId, cycleId).document("_pending")

    private fun number(document: DocumentSnapshot, field: String): Double =
        (document.get(field) as? Number)?.toDouble() ?: 0.0

    private fun mapCycle(document: DocumentSnapshot) = RentCycle(
        id = document.id,
        bookingId = document.getString("bookingId").orEmpty(),
        studentId = document.getString("studentId").orEmpty(),
        studentName = document.getString("studentName").orEmpty(),
        ownerId = document.getString("ownerId").orEmpty(),
        propertyId = document.getString("propertyId").orEmpty(),
        propertyName = document.getString("propertyName").orEmpty(),
        month = document.getString("month").orEmpty(),
        periodStart = document.getString("periodStart").orEmpty(),
        periodEnd = document.getString("periodEnd").orEmpty(),
        dueDate = document.getString("dueDate").orEmpty(),
        graceEndDate = document.getString("graceEndDate").orEmpty(),
        monthlyRent = number(document, "monthlyRent"),
        amountDue = number(document, "amountDue"),
        tokenCreditApplied = number(document, "tokenCreditApplied"),
        amountPaid = number(document, "amountPaid"),
        balance = number(document, "balance"),
        creditAmount = number(document, "creditAmount"),
        status = document.getString("status") ?: RentCycleStatus.DUE,
        adjustmentReason = document.getString("adjustmentReason").orEmpty(),
        lastPaymentAttemptId = document.getString("lastPaymentAttemptId").orEmpty(),
        createdAt = document.getTimestamp("createdAt"),
        updatedAt = document.getTimestamp("updatedAt")
    )

    private fun mapAttempt(document: DocumentSnapshot) = RentPaymentAttempt(
        id = document.id,
        attemptId = document.getString("attemptId").orEmpty(),
        bookingId = document.getString("bookingId").orEmpty(),
        cycleId = document.getString("cycleId").orEmpty(),
        studentId = document.getString("studentId").orEmpty(),
        ownerId = document.getString("ownerId").orEmpty(),
        amount = number(document, "amount"),
        utr = document.getString("utr").orEmpty(),
        status = document.getString("status") ?: RentPaymentStatus.SUBMITTED,
        submittedAt = document.getTimestamp("submittedAt"),
        verifiedAt = document.getTimestamp("verifiedAt"),
        verifiedBy = document.getString("verifiedBy"),
        rejectionReason = document.getString("rejectionReason")
    )

    private fun mapBooking(document: DocumentSnapshot) = Booking(
        id = document.id,
        studentId = document.getString("studentId").orEmpty(),
        studentName = document.getString("studentName").orEmpty(),
        ownerId = document.getString("ownerId").orEmpty(),
        propertyId = document.getString("propertyId").orEmpty(),
        propertyName = document.getString("propertyName").orEmpty(),
        roomId = document.getString("roomId").orEmpty(),
        roomNumber = document.getString("roomNumber").orEmpty(),
        bedId = document.getString("bedId").orEmpty(),
        bedNumber = document.getString("bedNumber").orEmpty(),
        monthlyRent = number(document, "monthlyRent"),
        status = document.getString("status") ?: "PENDING",
        tokenAmount = (document.get("tokenAmount") as? Number)?.toDouble() ?: 1000.0,
        moveInDate = document.getString("moveInDate").orEmpty(),
        tokenPaymentStatus = document.getString("tokenPaymentStatus") ?: "NOT_STARTED",
        approvedMoveOutDate = document.getString("approvedMoveOutDate").orEmpty(),
        actualVacatedDate = document.getString("actualVacatedDate").orEmpty(),
        bedAvailableFrom = document.getString("bedAvailableFrom").orEmpty()
    )

    fun observeStudentCycles(): Flow<List<RentCycle>> = callbackFlow {
        var registration: ListenerRegistration? = null
        try {
            val uid = verifyStudent()
            registration = firestore.collectionGroup("rentCycles")
                .whereEqualTo("studentId", uid)
                .addSnapshotListener { snapshot, error ->
                    if (error != null) {
                        close(error)
                        return@addSnapshotListener
                    }
                    val unsortedCycles = snapshot?.documents.orEmpty().map(::mapCycle)
                    // Keep every booking's complete ledger, but order booking
                    // groups by when their rent ledger was first created. A
                    // newly verified booking therefore appears before older
                    // booking history, even when both bookings share a month.
                    val bookingOrder = unsortedCycles
                        .groupBy { it.bookingId }
                        .mapValues { (_, bookingCycles) ->
                            bookingCycles.maxOfOrNull {
                                it.createdAt?.toDate()?.time ?: 0L
                            } ?: 0L
                        }
                    val cycles = unsortedCycles.sortedWith(
                        compareByDescending<RentCycle> { bookingOrder[it.bookingId] ?: 0L }
                            .thenByDescending { it.month }
                    )
                    trySend(cycles)
                }
        } catch (e: Exception) {
            close(e)
        }
        awaitClose { registration?.remove() }
    }

    fun observeOwnerCycles(): Flow<List<RentCycle>> = callbackFlow {
        var registration: ListenerRegistration? = null
        try {
            val uid = verifyOwner()
            registration = firestore.collectionGroup("rentCycles")
                .whereEqualTo("ownerId", uid)
                .addSnapshotListener { snapshot, error ->
                    if (error != null) {
                        close(error)
                        return@addSnapshotListener
                    }
                    val cycles = snapshot?.documents.orEmpty()
                        .map(::mapCycle)
                        .sortedWith(compareByDescending<RentCycle> { it.month }
                            .thenBy { it.studentName.lowercase() })
                    trySend(cycles)
                }
        } catch (e: Exception) {
            close(e)
        }
        awaitClose { registration?.remove() }
    }.retryWhen { cause, attempt ->
        val firestoreError = cause as? FirebaseFirestoreException
        val isTemporary = firestoreError?.code in setOf(
            FirebaseFirestoreException.Code.UNAVAILABLE,
            FirebaseFirestoreException.Code.DEADLINE_EXCEEDED,
            FirebaseFirestoreException.Code.ABORTED
        )

        if (isTemporary) {
            val retryDelay = (1_000L * (1L shl attempt.coerceAtMost(5L).toInt()))
                .coerceAtMost(30_000L)
            delay(retryDelay)
        }

        isTemporary
    }

    fun observePaymentAttempts(
        bookingId: String,
        cycleId: String
    ): Flow<List<RentPaymentAttempt>> = callbackFlow {
        var registration: ListenerRegistration? = null
        try {
            val uid = auth.currentUser?.uid
                ?: throw IllegalStateException("Please sign in again.")
            val booking = bookingRef(bookingId).get().await()
            if (!booking.exists() ||
                (booking.getString("studentId") != uid && booking.getString("ownerId") != uid)
            ) {
                throw IllegalStateException("You cannot view these rent payment records.")
            }
            registration = attemptsRef(bookingId, cycleId)
                .addSnapshotListener { snapshot, error ->
                    if (error != null) {
                        close(error)
                        return@addSnapshotListener
                    }
                    val attempts = snapshot?.documents.orEmpty()
                        .filterNot { it.id == "_pending" }
                        .map(::mapAttempt)
                        .sortedByDescending { it.submittedAt?.toDate()?.time ?: 0L }
                    trySend(attempts)
                }
        } catch (e: Exception) {
            close(e)
        }
        awaitClose { registration?.remove() }
    }

    /**
     * Spark-compatible lazy billing. Missing calendar-month cycles are created
     * when the owner opens Rent Management; no scheduled backend is required.
     */
    suspend fun generateMissingCycles(): Int {
        val ownerUid = verifyOwner()
        val bookings = firestore.collection("bookings")
            .whereEqualTo("ownerId", ownerUid)
            .get()
            .await()

        var changedCount = 0
        for (document in bookings.documents) {
            val booking = mapBooking(document)
            if (booking.status == "CANCELLED") {
                changedCount += voidCancelledBookingCycles(document, ownerUid)
                continue
            }
            if (booking.status !in listOf("APPROVED", "COMPLETED") ||
                booking.tokenPaymentStatus != "VERIFIED"
            ) continue

            val drafts = RentCycleCalculator.calculateCycles(booking)
            val draftIds = drafts.map { it.cycleId }.toSet()
            val existingCycles = bookingRef(booking.id)
                .collection("rentCycles")
                .whereEqualTo("ownerId", ownerUid)
                .get()
                .await()

            // If an approved move-out date moves earlier, later unearned rent
            // cycles are voided while preserving any verified amount as credit.
            // Do not void old cycles for legacy completed bookings whose final
            // occupied date is missing and therefore cannot be calculated.
            if (drafts.isNotEmpty()) {
                val lastDraftMonth = drafts.last().cycleId
                for (oldCycleDocument in existingCycles.documents) {
                    val isAfterFinalMonth = oldCycleDocument.id > lastDraftMonth
                    if (oldCycleDocument.id !in draftIds && isAfterFinalMonth) {
                        val oldCycleReference = oldCycleDocument.reference
                        val voided = firestore.runTransaction { transaction ->
                            val current = transaction.get(oldCycleReference)
                            val pendingLock = transaction.get(
                                pendingAttemptLockRef(booking.id, oldCycleDocument.id)
                            )
                            if (!current.exists() ||
                                (pendingLock.exists() &&
                                    pendingLock.getString("status") == RentPaymentStatus.SUBMITTED) ||
                                (number(current, "amountDue") <= 0.009 &&
                                        current.getString("adjustmentReason") == "MOVE_OUT_OR_EXTENSION_RECALCULATION")
                            ) {
                                false
                            } else {
                                val paid = number(current, "amountPaid")
                                transaction.update(
                                    oldCycleReference,
                                    mapOf(
                                        "amountDue" to 0.0,
                                        "tokenCreditApplied" to 0.0,
                                        "balance" to 0.0,
                                        "creditAmount" to paid,
                                        "status" to if (paid > 0.009) "CREDIT" else "VOIDED",
                                        "adjustmentReason" to "MOVE_OUT_OR_EXTENSION_RECALCULATION",
                                        "updatedAt" to Timestamp.now()
                                    )
                                )
                                true
                            }
                        }.await()
                        if (voided) changedCount++
                    }
                }
            }

            for (draft in drafts) {
                val reference = cycleRef(booking.id, draft.cycleId)
                val changed = firestore.runTransaction { transaction ->
                    val existing = transaction.get(reference)
                    val pendingLock = transaction.get(
                        pendingAttemptLockRef(booking.id, draft.cycleId)
                    )
                    if (pendingLock.exists() &&
                        pendingLock.getString("status") == RentPaymentStatus.SUBMITTED
                    ) {
                        false
                    } else if (existing.exists()) {
                        val oldPeriodStart = existing.getString("periodStart").orEmpty()
                        val oldPeriodEnd = existing.getString("periodEnd").orEmpty()
                        val oldAmountDue = number(existing, "amountDue")
                        val oldDueDate = existing.getString("dueDate").orEmpty()
                        val oldGraceEndDate = existing.getString("graceEndDate").orEmpty()
                        val newAmountDue = draft.amountDue
                        val amountPaid = number(existing, "amountPaid")
                        val oldTokenApplied = number(existing, "tokenCreditApplied")
                        val newTokenApplied = draft.tokenCreditApplied
                        val tokenCreditChanged = kotlin.math.abs(oldTokenApplied - newTokenApplied) > 0.009
                        val amountChanged = kotlin.math.abs(oldAmountDue - newAmountDue) > 0.009
                        val datesChanged = oldPeriodStart != draft.periodStart ||
                                oldPeriodEnd != draft.periodEnd ||
                                oldDueDate != draft.dueDate ||
                                oldGraceEndDate != draft.graceEndDate

                        if (!amountChanged && !datesChanged && !tokenCreditChanged) {
                            false
                        } else {
                            val netDueAfterToken = (newAmountDue - newTokenApplied).coerceAtLeast(0.0)
                            val newBalance = (netDueAfterToken - amountPaid).coerceAtLeast(0.0)
                            val newCredit = (amountPaid - netDueAfterToken).coerceAtLeast(0.0)
                            val newStatus = when {
                                newBalance <= 0.009 && newCredit > 0.009 -> "CREDIT"
                                newBalance <= 0.009 -> RentCycleStatus.PAID
                                amountPaid > 0.009 -> RentCycleStatus.PARTIALLY_PAID
                                else -> RentCycleStatus.DUE
                            }
                            transaction.update(
                                reference,
                                mapOf(
                                    "periodStart" to draft.periodStart,
                                    "periodEnd" to draft.periodEnd,
                                    "dueDate" to draft.dueDate,
                                    "graceEndDate" to draft.graceEndDate,
                                    "amountDue" to newAmountDue,
                                    "tokenCreditApplied" to newTokenApplied,
                                    "balance" to newBalance,
                                    "creditAmount" to newCredit,
                                    "status" to newStatus,
                                    "adjustmentReason" to "MOVE_OUT_OR_EXTENSION_RECALCULATION",
                                    "updatedAt" to Timestamp.now()
                                )
                            )
                            true
                        }
                    } else {
                        val now = Timestamp.now()
                        val initialBalance = (draft.amountDue - draft.tokenCreditApplied).coerceAtLeast(0.0)
                        transaction.set(
                            reference,
                            mapOf(
                                "bookingId" to booking.id,
                                "studentId" to booking.studentId,
                                "studentName" to booking.studentName,
                                "ownerId" to booking.ownerId,
                                "propertyId" to booking.propertyId,
                                "propertyName" to booking.propertyName,
                                "month" to draft.month,
                                "periodStart" to draft.periodStart,
                                "periodEnd" to draft.periodEnd,
                                "dueDate" to draft.dueDate,
                                "graceEndDate" to draft.graceEndDate,
                                "monthlyRent" to draft.monthlyRent,
                                "amountDue" to draft.amountDue,
                                "tokenCreditApplied" to draft.tokenCreditApplied,
                                "amountPaid" to 0.0,
                                "balance" to initialBalance,
                                "creditAmount" to 0.0,
                                "status" to if (initialBalance <= 0.009) RentCycleStatus.PAID else RentCycleStatus.DUE,
                                "adjustmentReason" to "",
                                "lastPaymentAttemptId" to "",
                                "createdAt" to now,
                                "updatedAt" to now
                            )
                        )
                        true
                    }
                }.await()
                if (changed) changedCount++
            }
        }
        return changedCount
    }

    /**
     * A booking cancelled before its move-in timestamp must not leave rent due.
     * Any rent already verified remains visible as a historical credit. The
     * token payment is separate and is never refunded or added to rent paid.
     *
     * BookingRepository.cancelBooking() writes updatedAt at cancellation.
     * A cancelled booking cannot subsequently be modified through the allowed
     * booking update rules, so that timestamp remains the cancellation time.
     * We compare it with moveInDateAt rather than comparing moveInDateAt with
     * the current time. This also supports delayed owner-side rent cleanup.
     */
    private suspend fun voidCancelledBookingCycles(
        bookingDocument: DocumentSnapshot,
        ownerUid: String
    ): Int {
        val bookingId = bookingDocument.id
        val moveInAt = bookingDocument.getTimestamp("moveInDateAt") ?: return 0
        val cancelledAt = bookingDocument.getTimestamp("updatedAt") ?: return 0

        if (cancelledAt >= moveInAt) return 0

        if (bookingDocument.getString("status") != "CANCELLED" ||
            bookingDocument.getString("ownerId") != ownerUid
        ) return 0

        val cycles = bookingRef(bookingId)
            .collection("rentCycles")
            .whereEqualTo("ownerId", ownerUid)
            .get()
            .await()

        var changed = 0
        for (cycleDocument in cycles.documents) {
            val reference = cycleDocument.reference
            val updated = firestore.runTransaction { transaction ->
                val currentBooking = transaction.get(bookingRef(bookingId))
                val currentCycle = transaction.get(reference)
                val pendingLock = transaction.get(
                    pendingAttemptLockRef(bookingId, cycleDocument.id)
                )

                val currentMoveIn = currentBooking.getTimestamp("moveInDateAt")
                val currentCancelledAt = currentBooking.getTimestamp("updatedAt")

                if (!currentBooking.exists() || !currentCycle.exists() ||
                    currentBooking.getString("status") != "CANCELLED" ||
                    currentBooking.getString("ownerId") != ownerUid ||
                    currentMoveIn == null ||
                    currentCancelledAt == null ||
                    currentCancelledAt >= currentMoveIn ||
                    (pendingLock.exists() &&
                        pendingLock.getString("status") == RentPaymentStatus.SUBMITTED)
                ) {
                    false
                } else {
                    val alreadyVoided =
                        number(currentCycle, "amountDue") <= 0.009 &&
                                currentCycle.getString("adjustmentReason") ==
                                "BOOKING_CANCELLED_BEFORE_MOVE_IN"

                    if (alreadyVoided) {
                        false
                    } else {
                        val paid = number(currentCycle, "amountPaid")
                        transaction.update(
                            reference,
                            mapOf(
                                "amountDue" to 0.0,
                                "tokenCreditApplied" to 0.0,
                                "balance" to 0.0,
                                "creditAmount" to paid,
                                "status" to if (paid > 0.009) "CREDIT" else "VOIDED",
                                "adjustmentReason" to "BOOKING_CANCELLED_BEFORE_MOVE_IN",
                                "updatedAt" to Timestamp.now()
                            )
                        )
                        true
                    }
                }
            }.await()
            if (updated) changed++
        }
        return changed
    }

    suspend fun getOwnerUpiProfile(ownerId: String): OwnerUpiProfile? {
        val uid = auth.currentUser?.uid
            ?: throw IllegalStateException("Please sign in again.")
        val bookingOwner = firestore.collection("users").document(uid).get().await()
        val role = bookingOwner.getString("role").orEmpty()
        if (role == "STUDENT") {
            // The booking relationship is checked by the rent-cycle read rules.
        } else if (role != "OWNER" || uid != ownerId) {
            throw IllegalStateException("You cannot view these payment instructions.")
        }

        val document = firestore.collection("ownerUpiProfiles").document(ownerId).get().await()
        if (!document.exists()) return null
        return OwnerUpiProfile(
            ownerId = document.getString("ownerId").orEmpty(),
            upiId = document.getString("upiId").orEmpty(),
            payeeName = document.getString("payeeName").orEmpty(),
            qrImageUrl = document.getString("qrImageUrl"),
            updatedAt = document.getTimestamp("updatedAt")
        )
    }

    suspend fun submitPayment(
        bookingId: String,
        cycleId: String,
        amount: Double,
        utr: String
    ) {
        val studentUid = verifyStudent()
        val cleanUtr = utr.trim()
        require(cleanUtr.matches(Regex("^[A-Za-z0-9]{6,30}$"))) {
            "Enter a valid 6–30 character UTR/reference number."
        }
        require(amount > 0.0 && amount.isFinite()) {
            "Enter a valid payment amount."
        }

        val bookingReference = bookingRef(bookingId)
        val rentReference = cycleRef(bookingId, cycleId)
        val normalizedUtr = cleanUtr.uppercase()
        val attemptReference = attemptsRef(bookingId, cycleId).document(normalizedUtr)
        val pendingLockReference = pendingAttemptLockRef(bookingId, cycleId)
        val utrClaimReference = firestore.collection("rentPaymentUtrClaims").document(normalizedUtr)

        firestore.runTransaction { transaction ->
            val booking = transaction.get(bookingReference)
            val cycle = transaction.get(rentReference)
            val pendingLock = transaction.get(pendingLockReference)
            val existingAttempt = transaction.get(attemptReference)
            val existingUtrClaim = transaction.get(utrClaimReference)
            if (!booking.exists() || !cycle.exists()) {
                throw IllegalStateException("Rent record not found.")
            }
            if (existingAttempt.exists() || existingUtrClaim.exists()) {
                throw IllegalStateException("This UTR has already been used for a rent payment.")
            }
            if (booking.getString("studentId") != studentUid ||
                cycle.getString("studentId") != studentUid
            ) {
                throw IllegalStateException("This rent record does not belong to you.")
            }
            if (booking.getString("status") !in listOf("APPROVED", "COMPLETED") ||
                booking.getString("tokenPaymentStatus") != "VERIFIED"
            ) {
                throw IllegalStateException("Rent payment is unavailable for this booking.")
            }
            if (pendingLock.exists() &&
                pendingLock.getString("status") == RentPaymentStatus.SUBMITTED
            ) {
                throw IllegalStateException("A rent payment is already awaiting owner verification.")
            }
            val balance = number(cycle, "balance")
            if (cycle.getString("status") in listOf("VOIDED", "CREDIT") || balance <= 0.009) {
                throw IllegalStateException("This rent cycle is not accepting payments.")
            }
            if (amount > balance + 0.009) {
                throw IllegalStateException("Payment cannot be greater than the outstanding balance.")
            }

            val now = Timestamp.now()
            transaction.set(
                utrClaimReference,
                mapOf(
                    "utr" to normalizedUtr,
                    "bookingId" to bookingId,
                    "cycleId" to cycleId,
                    "attemptId" to attemptReference.id,
                    "studentId" to studentUid,
                    "createdAt" to now
                )
            )
            transaction.set(
                pendingLockReference,
                mapOf(
                    "attemptId" to attemptReference.id,
                    "status" to RentPaymentStatus.SUBMITTED,
                    "updatedAt" to now
                )
            )
            transaction.set(
                attemptReference,
                mapOf(
                    "attemptId" to attemptReference.id,
                    "bookingId" to bookingId,
                    "cycleId" to cycleId,
                    "studentId" to studentUid,
                    "ownerId" to booking.getString("ownerId").orEmpty(),
                    "amount" to roundMoney(amount),
                    "utr" to normalizedUtr,
                    "status" to RentPaymentStatus.SUBMITTED,
                    "submittedAt" to now,
                    "verifiedAt" to null,
                    "verifiedBy" to null,
                    "rejectionReason" to null
                )
            )
            true
        }.await()
        createBookingNotification(
            firestore, studentUid, bookingId,
            "Rent payment submitted",
            "A rent payment has been submitted for your review.",
            "RENT_PAYMENT",
            ownerRoute = "OWNER_RENT",
            studentRoute = "STUDENT_RENT"
        )
    }

    suspend fun verifyPayment(
        bookingId: String,
        cycleId: String,
        attemptId: String
    ) {
        val ownerUid = verifyOwner()
        val bookingReference = bookingRef(bookingId)
        val rentReference = cycleRef(bookingId, cycleId)
        val attemptReference = attemptsRef(bookingId, cycleId).document(attemptId)
        val pendingLockReference = pendingAttemptLockRef(bookingId, cycleId)

        firestore.runTransaction { transaction ->
            val booking = transaction.get(bookingReference)
            val cycle = transaction.get(rentReference)
            val attempt = transaction.get(attemptReference)
            val pendingLock = transaction.get(pendingLockReference)
            if (!booking.exists() || !cycle.exists() || !attempt.exists()) {
                throw IllegalStateException("Rent payment record not found.")
            }
            if (booking.getString("ownerId") != ownerUid ||
                cycle.getString("ownerId") != ownerUid
            ) {
                throw IllegalStateException("You cannot verify this rent payment.")
            }
            if (attempt.getString("status") != RentPaymentStatus.SUBMITTED) {
                throw IllegalStateException("This payment has already been reviewed.")
            }
            if (pendingLock.exists() &&
                (pendingLock.getString("status") != RentPaymentStatus.SUBMITTED ||
                    pendingLock.getString("attemptId") != attemptId)
            ) {
                throw IllegalStateException("A different payment is currently awaiting verification.")
            }

            val amount = number(attempt, "amount")
            val oldPaid = number(cycle, "amountPaid")
            val oldBalance = number(cycle, "balance")
            if (amount <= 0.0 || amount > oldBalance + 0.009) {
                throw IllegalStateException("The submitted amount no longer matches the outstanding balance.")
            }

            val newPaid = roundMoney(oldPaid + amount)
            val newBalance = roundMoney(oldBalance - amount).coerceAtLeast(0.0)
            val newStatus = if (newBalance <= 0.009) {
                RentCycleStatus.PAID
            } else {
                RentCycleStatus.PARTIALLY_PAID
            }
            val now = Timestamp.now()

            transaction.update(
                rentReference,
                mapOf(
                    "amountPaid" to newPaid,
                    "balance" to newBalance,
                    "status" to newStatus,
                    "lastPaymentAttemptId" to attemptId,
                    "updatedAt" to now
                )
            )
            transaction.set(
                pendingLockReference,
                mapOf(
                    "attemptId" to attemptId,
                    "status" to RentPaymentStatus.VERIFIED,
                    "updatedAt" to now
                )
            )
            transaction.update(
                attemptReference,
                mapOf(
                    "status" to RentPaymentStatus.VERIFIED,
                    "verifiedAt" to now,
                    "verifiedBy" to ownerUid,
                    "rejectionReason" to null
                )
            )
            true
        }.await()
        createBookingNotification(
            firestore, ownerUid, bookingId,
            "Rent payment verified",
            "The owner verified your rent payment and updated your rent balance.",
            "RENT_PAYMENT",
            ownerRoute = "OWNER_RENT",
            studentRoute = "STUDENT_RENT"
        )
    }

    suspend fun rejectPayment(
        bookingId: String,
        cycleId: String,
        attemptId: String,
        reason: String
    ) {
        val ownerUid = verifyOwner()
        val cleanReason = reason.trim()
        require(cleanReason.isNotBlank()) { "Enter a reason for rejecting this payment." }
        require(cleanReason.length <= 300) { "Rejection reason must be 300 characters or fewer." }

        val bookingReference = bookingRef(bookingId)
        val rentReference = cycleRef(bookingId, cycleId)
        val attemptReference = attemptsRef(bookingId, cycleId).document(attemptId)
        val pendingLockReference = pendingAttemptLockRef(bookingId, cycleId)

        firestore.runTransaction { transaction ->
            val booking = transaction.get(bookingReference)
            val cycle = transaction.get(rentReference)
            val attempt = transaction.get(attemptReference)
            val pendingLock = transaction.get(pendingLockReference)
            if (!booking.exists() || !cycle.exists() || !attempt.exists()) {
                throw IllegalStateException("Rent payment record not found.")
            }
            if (booking.getString("ownerId") != ownerUid ||
                cycle.getString("ownerId") != ownerUid
            ) {
                throw IllegalStateException("You cannot review this rent payment.")
            }
            if (attempt.getString("status") != RentPaymentStatus.SUBMITTED) {
                throw IllegalStateException("This payment has already been reviewed.")
            }
            if (pendingLock.exists() &&
                (pendingLock.getString("status") != RentPaymentStatus.SUBMITTED ||
                    pendingLock.getString("attemptId") != attemptId)
            ) {
                throw IllegalStateException("A different payment is currently awaiting verification.")
            }

            val now = Timestamp.now()
            transaction.set(
                pendingLockReference,
                mapOf(
                    "attemptId" to attemptId,
                    "status" to RentPaymentStatus.REJECTED,
                    "updatedAt" to now
                )
            )
            transaction.update(
                attemptReference,
                mapOf(
                    "status" to RentPaymentStatus.REJECTED,
                    "verifiedAt" to now,
                    "verifiedBy" to ownerUid,
                    "rejectionReason" to cleanReason
                )
            )
            true
        }.await()
        createBookingNotification(
            firestore, ownerUid, bookingId,
            "Rent payment rejected",
            "The owner rejected your rent payment submission. Open Rent to review the reason.",
            "RENT_PAYMENT",
            ownerRoute = "OWNER_RENT",
            studentRoute = "STUDENT_RENT"
        )
    }

    private fun roundMoney(value: Double): Double =
        kotlin.math.round(value * 100.0) / 100.0
}