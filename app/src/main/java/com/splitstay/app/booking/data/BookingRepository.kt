
    package com.splitstay.app.booking.data

    import com.google.firebase.Timestamp
    import com.google.firebase.auth.FirebaseAuth
    import com.google.firebase.firestore.FieldValue
    import com.google.firebase.firestore.FirebaseFirestore
    import com.google.firebase.firestore.ListenerRegistration
    import kotlinx.coroutines.channels.awaitClose
    import kotlinx.coroutines.flow.Flow
    import kotlinx.coroutines.flow.callbackFlow
    import kotlinx.coroutines.launch
    import kotlinx.coroutines.tasks.await
    import com.splitstay.app.notifications.createBookingNotification
    import java.time.LocalDate
    import java.time.ZoneId
    import java.util.Date


    internal enum class CancelledBookingBedAction {
        ALREADY_RELEASED,
        RELEASE,
        REFUSE
    }

    internal fun decideCancelledBookingBedAction(
        bedExists: Boolean,
        bedStatus: String?,
        activeBookingId: String?,
        bedOwnerId: String?,
        expectedOwnerId: String,
        lockedByStudentId: String?,
        expectedStudentId: String,
        bookingId: String
    ): CancelledBookingBedAction {
        if (!bedExists ||
            bookingId.isBlank() ||
            expectedOwnerId.isBlank() ||
            expectedStudentId.isBlank() ||
            bedOwnerId != expectedOwnerId
        ) {
            return CancelledBookingBedAction.REFUSE
        }

        // A genuinely available, unlinked bed needs no further update.
        if (bedStatus == "AVAILABLE" &&
            activeBookingId == null &&
            lockedByStudentId == null
        ) {
            return CancelledBookingBedAction.ALREADY_RELEASED
        }

        // Never touch a bed belonging to another booking.
        if (activeBookingId != bookingId) {
            return CancelledBookingBedAction.REFUSE
        }

        if (bedStatus !in listOf("LOCKED", "OCCUPIED")) {
            return CancelledBookingBedAction.REFUSE
        }

        if (bedStatus == "LOCKED" &&
            lockedByStudentId != expectedStudentId
        ) {
            return CancelledBookingBedAction.REFUSE
        }

        return CancelledBookingBedAction.RELEASE
    }
    data class PaymentAttempt(
        val id: String = "",
        val attemptId: String = "",
        val bookingId: String = "",
        val studentId: String = "",
        val ownerId: String = "",
        val amount: Double = 0.0,
        val utr: String = "",
        val proofImageUrl: String? = null,
        val status: String = "SUBMITTED",
        val submittedAt: Timestamp? = null,
        val verifiedAt: Timestamp? = null,
        val verifiedBy: String? = null,
        val rejectionReason: String? = null
    )

    data class OwnerUpiProfile(
        val ownerId: String = "",
        val upiId: String = "",
        val payeeName: String = "",
        val qrImageUrl: String? = null,
        val updatedAt: Timestamp? = null
    )

    class BookingRepository(
        private val firestore: FirebaseFirestore,
        private val auth: FirebaseAuth
    ) {
        companion object {
            private const val TOKEN_AMOUNT = 1000.0
            private const val PAYMENT_WINDOW_HOURS = 24L
            private const val RETRY_WINDOW_MINUTES = 30L
            private const val MAX_PAYMENT_RETRIES = 1
        }

        private fun currentUid(): String =
            auth.currentUser?.uid
                ?: throw IllegalStateException("Please sign in again.")

        private suspend fun verifyUser(
            role: String,
            accountStatus: String
        ): String {
            val user = auth.currentUser
                ?: throw IllegalStateException("Please sign in again.")

            user.reload().await()
            user.getIdToken(true).await()

            if (!user.isEmailVerified) {
                throw IllegalStateException("Please verify your email.")
            }

            val profile = firestore.collection("users")
                .document(user.uid)
                .get()
                .await()

            if (profile.getString("role") != role ||
                profile.getString("accountStatus") != accountStatus
            ) {
                throw IllegalStateException(
                    "Your account is not authorized for this action."
                )
            }

            return user.uid
        }

        private suspend fun verifyStudent() =
            verifyUser("STUDENT", "ACTIVE")

        private suspend fun verifyOwner() =
            verifyUser("OWNER", "APPROVED")

        private fun bedReference(
            propertyId: String,
            roomId: String,
            bedId: String
        ) = firestore.collection("properties")
            .document(propertyId)
            .collection("rooms")
            .document(roomId)
            .collection("beds")
            .document(bedId)

        private fun bookingReference(bookingId: String) =
            firestore.collection("bookings").document(bookingId)

        private fun paymentAttemptsReference(bookingId: String) =
            bookingReference(bookingId).collection("paymentAttempts")

        private fun parseDate(value: String, label: String): LocalDate =
            try {
                LocalDate.parse(value)
            } catch (_: Exception) {
                throw IllegalStateException("Please select a valid $label.")
            }

        private fun timestampForAvailability(date: LocalDate): Timestamp {
            val instant = date.atStartOfDay(ZoneId.systemDefault()).toInstant()
            return Timestamp(Date.from(instant))
        }

        private fun addHours(timestamp: Timestamp, hours: Long): Timestamp =
            Timestamp(Date(timestamp.toDate().time + hours * 60L * 60L * 1000L))

        private fun addMinutes(timestamp: Timestamp, minutes: Long): Timestamp =
            Timestamp(Date(timestamp.toDate().time + minutes * 60L * 1000L))

        private fun paymentAttemptFromDocument(
            document: com.google.firebase.firestore.DocumentSnapshot
        ) = PaymentAttempt(
            id = document.id,
            attemptId = document.getString("attemptId").orEmpty(),
            bookingId = document.getString("bookingId").orEmpty(),
            studentId = document.getString("studentId").orEmpty(),
            ownerId = document.getString("ownerId").orEmpty(),
            amount = document.getDouble("amount") ?: 0.0,
            utr = document.getString("utr").orEmpty(),
            proofImageUrl = document.getString("proofImageUrl"),
            status = document.getString("status") ?: "SUBMITTED",
            submittedAt = document.getTimestamp("submittedAt"),
            verifiedAt = document.getTimestamp("verifiedAt"),
            verifiedBy = document.getString("verifiedBy"),
            rejectionReason = document.getString("rejectionReason")
        )

        /*
         * Retry bed releases for bookings cancelled in the first step.
         * The bed is changed only when it is still linked to that booking.
         */

        private suspend fun releaseCancelledBookingBed(
            bookingId: String,
            studentUid: String
        ): Boolean {
            val bookingRef = bookingReference(bookingId)

            return firestore.runTransaction { transaction ->
                val booking = transaction.get(bookingRef)

                if (!booking.exists() ||
                    booking.getString("studentId") != studentUid ||
                    booking.getString("status") != BookingStatus.CANCELLED.name
                ) {
                    return@runTransaction false
                }

                val moveInAt = booking.getTimestamp("moveInDateAt")
                    ?: return@runTransaction false

                val cancelledAt = booking.getTimestamp("updatedAt")
                    ?: return@runTransaction false

                if (cancelledAt >= moveInAt) {
                    return@runTransaction false
                }

                val propertyId = booking.getString("propertyId").orEmpty()
                val roomId = booking.getString("roomId").orEmpty()
                val bedId = booking.getString("bedId").orEmpty()
                val ownerId = booking.getString("ownerId").orEmpty()

                if (propertyId.isBlank() ||
                    roomId.isBlank() ||
                    bedId.isBlank() ||
                    ownerId.isBlank()
                ) {
                    return@runTransaction false
                }

                val bedRef = bedReference(propertyId, roomId, bedId)
                val bed = transaction.get(bedRef)

                val action = decideCancelledBookingBedAction(
                    bedExists = bed.exists(),
                    bedStatus = bed.getString("status"),
                    activeBookingId = bed.getString("activeBookingId"),
                    bedOwnerId = bed.getString("ownerUid"),
                    expectedOwnerId = ownerId,
                    lockedByStudentId = bed.getString("lockedByStudentId"),
                    expectedStudentId = studentUid,
                    bookingId = bookingId
                )

                when (action) {
                    CancelledBookingBedAction.ALREADY_RELEASED -> {
                        true
                    }

                    CancelledBookingBedAction.REFUSE -> {
                        false
                    }

                    CancelledBookingBedAction.RELEASE -> {
                        transaction.update(
                            bedRef,
                            mapOf(
                                "status" to "AVAILABLE",
                                "activeBookingId" to FieldValue.delete(),
                                "lockedByStudentId" to FieldValue.delete(),
                                "expectedAvailableDate" to "",
                                "expectedAvailableAt" to null,
                                "updatedAt" to FieldValue.serverTimestamp()
                            )
                        )

                        true
                    }
                }
            }.await()
        }

        /*
         * Spark-compatible token expiry. A booking is expired only when its
         * original payment deadline or the single retry deadline has passed.
         * SUBMITTED attempts are deliberately never expired automatically.
         */
        private suspend fun expireDueTokenPayments(field: String, uid: String) {
            val snapshot = firestore.collection("bookings")
                .whereEqualTo(field, uid)
                .get()
                .await()

            for (document in snapshot.documents) {
                val bookingRef = bookingReference(document.id)
                runCatching {
                    firestore.runTransaction { transaction ->
                        val booking = transaction.get(bookingRef)
                        if (!booking.exists() ||
                            booking.getString(field) != uid ||
                            booking.getString("status") != BookingStatus.PENDING.name ||
                            booking.getString("ownerDecisionStatus") != "APPROVED" ||
                            booking.getString("tokenPaymentStatus") != TokenPaymentStatus.PENDING.name
                        ) {
                            return@runTransaction false
                        }

                        val retryCount =
                            (booking.getLong("tokenPaymentRetryCount") ?: 0L).toInt()
                        val attemptStatus =
                            booking.getString("tokenPaymentAttemptStatus") ?: "NONE"
                        val now = Timestamp.now()

                        val deadline = when {
                            retryCount == 0 && attemptStatus == "NONE" ->
                                booking.getTimestamp("tokenPaymentDeadline")
                            retryCount == 1 && attemptStatus == "REJECTED" ->
                                booking.getTimestamp("tokenPaymentRetryDeadline")
                            else -> null
                        }

                        if (deadline == null || deadline > now) {
                            return@runTransaction false
                        }

                        if (attemptStatus == "REJECTED") {
                            val attemptId =
                                booking.getString("lastPaymentAttemptId").orEmpty()
                            if (attemptId.isBlank()) return@runTransaction false
                            val attemptRef =
                                paymentAttemptsReference(document.id).document(attemptId)
                            val attempt = transaction.get(attemptRef)
                            if (!attempt.exists() ||
                                attempt.getString("status") != "REJECTED" ||
                                attempt.getString("verifiedBy") != booking.getString("ownerId")
                            ) {
                                return@runTransaction false
                            }
                        } else if (booking.getString("lastPaymentAttemptId").orEmpty().isNotBlank()) {
                            return@runTransaction false
                        }

                        transaction.update(
                            bookingRef,
                            mapOf(
                                "status" to BookingStatus.REJECTED.name,
                                "tokenPaymentStatus" to TokenPaymentStatus.EXPIRED.name,
                                "tokenPaymentDeadline" to null,
                                "tokenPaymentRetryDeadline" to null,
                                "updatedAt" to now
                            )
                        )
                        true
                    }.await()
                }
            }
        }

        /*
         * Retry the second phase of expiry separately. Never release a bed
         * unless it is still LOCKED by this exact booking and student.
         */
        private suspend fun releaseExpiredTokenPaymentBeds(field: String, uid: String) {
            val snapshot = firestore.collection("bookings")
                .whereEqualTo(field, uid)
                .get()
                .await()

            for (document in snapshot.documents) {
                if (document.getString("status") != BookingStatus.REJECTED.name ||
                    document.getString("tokenPaymentStatus") != TokenPaymentStatus.EXPIRED.name
                ) continue

                val bookingRef = bookingReference(document.id)
                runCatching {
                    firestore.runTransaction { transaction ->
                        val booking = transaction.get(bookingRef)
                        if (!booking.exists() ||
                            booking.getString(field) != uid ||
                            booking.getString("status") != BookingStatus.REJECTED.name ||
                            booking.getString("tokenPaymentStatus") != TokenPaymentStatus.EXPIRED.name
                        ) {
                            return@runTransaction false
                        }

                        val propertyId = booking.getString("propertyId").orEmpty()
                        val roomId = booking.getString("roomId").orEmpty()
                        val bedId = booking.getString("bedId").orEmpty()
                        val studentId = booking.getString("studentId").orEmpty()
                        val ownerId = booking.getString("ownerId").orEmpty()
                        if (propertyId.isBlank() || roomId.isBlank() ||
                            bedId.isBlank() || studentId.isBlank() || ownerId.isBlank()
                        ) return@runTransaction false

                        val bedRef = bedReference(propertyId, roomId, bedId)
                        val bed = transaction.get(bedRef)
                        if (!bed.exists() || bed.getString("ownerUid") != ownerId) {
                            return@runTransaction false
                        }

                        if (bed.getString("status") == "AVAILABLE" &&
                            bed.getString("activeBookingId") == null &&
                            bed.getString("lockedByStudentId") == null
                        ) return@runTransaction true

                        if (bed.getString("status") != "LOCKED" ||
                            bed.getString("activeBookingId") != document.id ||
                            bed.getString("lockedByStudentId") != studentId
                        ) return@runTransaction false

                        transaction.update(
                            bedRef,
                            mapOf(
                                "status" to "AVAILABLE",
                                "activeBookingId" to FieldValue.delete(),
                                "lockedByStudentId" to FieldValue.delete(),
                                "expectedAvailableDate" to "",
                                "expectedAvailableAt" to null,
                                "updatedAt" to Timestamp.now()
                            )
                        )
                        true
                    }.await()
                }
            }
        }

        private suspend fun retryCancelledBookingBedReleases(
            field: String,
            uid: String
        ) {
            val snapshot = firestore.collection("bookings")
                .whereEqualTo(field, uid)
                .get()
                .await()

            for (document in snapshot.documents) {
                if (document.getString("status") == BookingStatus.CANCELLED.name) {
                    runCatching {
                        releaseCancelledBookingBed(document.id, uid)
                    }
                }
            }
        }

        /*
         * Spark-compatible lazy release.
         * There is no scheduled Cloud Function.
         * The release check runs when a booking list is opened.
         */
        private suspend fun releaseDueBeds(field: String, uid: String) {
            val now = Timestamp.now()

            val snapshot = firestore.collection("bookings")
                .whereEqualTo(field, uid)
                .get()
                .await()

            val dueBookings = snapshot.documents.filter { document ->
                val status = document.getString("status").orEmpty()
                val availableAt = document.getTimestamp("bedAvailableAt")

                status in listOf(
                    BookingStatus.APPROVED.name,
                    BookingStatus.COMPLETED.name
                ) && availableAt != null && availableAt <= now
            }

            for (document in dueBookings) {
                val bookingId = document.id
                val bookingRef = bookingReference(bookingId)

                runCatching {
                    firestore.runTransaction { transaction ->
                        val booking = transaction.get(bookingRef)

                        if (!booking.exists()) {
                            return@runTransaction false
                        }

                        val status = booking.getString("status").orEmpty()
                        val bookingAvailableAt =
                            booking.getTimestamp("bedAvailableAt")

                        if (status !in listOf(
                                BookingStatus.APPROVED.name,
                                BookingStatus.COMPLETED.name
                            ) ||
                            bookingAvailableAt == null ||
                            bookingAvailableAt > Timestamp.now()
                        ) {
                            return@runTransaction false
                        }

                        val propertyId =
                            booking.getString("propertyId").orEmpty()
                        val roomId = booking.getString("roomId").orEmpty()
                        val bedId = booking.getString("bedId").orEmpty()

                        if (propertyId.isBlank() ||
                            roomId.isBlank() ||
                            bedId.isBlank()
                        ) {
                            return@runTransaction false
                        }

                        val bedRef = bedReference(propertyId, roomId, bedId)
                        val bed = transaction.get(bedRef)

                        if (!bed.exists() ||
                            bed.getString("status") != "OCCUPIED" ||
                            bed.getString("activeBookingId") != bookingId
                        ) {
                            return@runTransaction false
                        }

                        val bedAvailableAt =
                            bed.getTimestamp("expectedAvailableAt")

                        if (bedAvailableAt == null ||
                            bedAvailableAt > Timestamp.now() ||
                            bedAvailableAt != bookingAvailableAt
                        ) {
                            return@runTransaction false
                        }

                        val releaseNow = Timestamp.now()

                        transaction.update(
                            bedRef,
                            mapOf(
                                "status" to "AVAILABLE",
                                "activeBookingId" to FieldValue.delete(),
                                "lockedByStudentId" to FieldValue.delete(),
                                "expectedAvailableDate" to "",
                                "expectedAvailableAt" to null,
                                "updatedAt" to releaseNow
                            )
                        )

                        if (status != BookingStatus.COMPLETED.name) {
                            transaction.update(
                                bookingRef,
                                mapOf(
                                    "status" to BookingStatus.COMPLETED.name,
                                    "updatedAt" to releaseNow
                                )
                            )
                        }

                        true
                    }.await()
                }
            }
        }

        private fun observeBookings(
            field: String,
            uid: String
        ): Flow<List<Booking>> = callbackFlow {
            launch {
                if (field == "studentId") {
                    runCatching {
                        retryCancelledBookingBedReleases(field, uid)
                    }
                }
                // Expire only genuinely unpaid bookings; submitted attempts stay
                // locked for owner review even after the displayed deadline.
                runCatching {
                    expireDueTokenPayments(field, uid)
                }
                runCatching {
                    releaseExpiredTokenPaymentBeds(field, uid)
                }
                // Keep the existing scheduled bed-release check independent:
                // a cancellation-recovery error must not block normal releases.
                runCatching {
                    releaseDueBeds(field, uid)
                }
            }

            val registration: ListenerRegistration =
                firestore.collection("bookings")
                    .whereEqualTo(field, uid)
                    .addSnapshotListener { snapshot, error ->
                        if (error != null) {
                            close(error)
                            return@addSnapshotListener
                        }

                        val bookings = snapshot?.documents.orEmpty().map { doc ->
                            Booking(
                                id = doc.id,
                                studentId = doc.getString("studentId").orEmpty(),
                                studentName = doc.getString("studentName").orEmpty(),
                                studentEmail = doc.getString("studentEmail").orEmpty(),
                                studentPhone = doc.getString("studentPhone").orEmpty(),
                                ownerId = doc.getString("ownerId").orEmpty(),
                                propertyId = doc.getString("propertyId").orEmpty(),
                                propertyName = doc.getString("propertyName").orEmpty(),
                                roomId = doc.getString("roomId").orEmpty(),
                                roomNumber = doc.getString("roomNumber").orEmpty(),
                                bedId = doc.getString("bedId").orEmpty(),
                                bedNumber = doc.getString("bedNumber").orEmpty(),
                                monthlyRent = doc.getDouble("monthlyRent") ?: 0.0,
                                status = doc.getString("status")
                                    ?: BookingStatus.PENDING.name,
                                moveInDate = doc.getString("moveInDate").orEmpty(),
                                moveInDateAt = doc.getTimestamp("moveInDateAt"),

                                ownerDecisionStatus =
                                    doc.getString("ownerDecisionStatus") ?: "PENDING",
                                tokenAmount =
                                    doc.getDouble("tokenAmount") ?: TOKEN_AMOUNT,
                                tokenPaymentStatus =
                                    doc.getString("tokenPaymentStatus") ?: "NOT_STARTED",
                                tokenPaymentDeadline =
                                    doc.getTimestamp("tokenPaymentDeadline"),
                                tokenPaymentRetryDeadline =
                                    doc.getTimestamp("tokenPaymentRetryDeadline"),
                                tokenPaymentRetryCount =
                                    (doc.getLong("tokenPaymentRetryCount") ?: 0L).toInt(),
                                tokenPaymentAttemptStatus =
                                    doc.getString("tokenPaymentAttemptStatus") ?: "NONE",
                                tokenPaidAt = doc.getTimestamp("tokenPaidAt"),
                                lastPaymentAttemptId =
                                    doc.getString("lastPaymentAttemptId").orEmpty(),

                                requestedMoveOutDate =
                                    doc.getString("requestedMoveOutDate").orEmpty(),
                                moveOutRequestStatus =
                                    doc.getString("moveOutRequestStatus")
                                        ?: MoveOutRequestStatus.NONE.name,
                                moveOutRequestedAt =
                                    doc.getTimestamp("moveOutRequestedAt"),
                                approvedMoveOutDate =
                                    doc.getString("approvedMoveOutDate").orEmpty(),

                                requestedExtensionMoveOutDate =
                                    doc.getString("requestedExtensionMoveOutDate")
                                        .orEmpty(),
                                requestedExtensionDays =
                                    (doc.getLong("requestedExtensionDays") ?: 0L).toInt(),
                                extensionRequestStatus =
                                    doc.getString("extensionRequestStatus")
                                        ?: ExtensionRequestStatus.NONE.name,
                                extensionRequestedAt =
                                    doc.getTimestamp("extensionRequestedAt"),
                                extensionApprovedAt =
                                    doc.getTimestamp("extensionApprovedAt"),

                                actualVacatedDate =
                                    doc.getString("actualVacatedDate").orEmpty(),
                                earlyVacancyConfirmedAt =
                                    doc.getTimestamp("earlyVacancyConfirmedAt"),
                                bedAvailableFrom =
                                    doc.getString("bedAvailableFrom").orEmpty(),
                                bedAvailableAt =
                                    doc.getTimestamp("bedAvailableAt"),
                                createdAt = doc.getTimestamp("createdAt"),
                                updatedAt = doc.getTimestamp("updatedAt")
                            )
                        }.sortedByDescending {
                            it.createdAt?.toDate()?.time ?: 0L
                        }

                        trySend(bookings)
                    }

            awaitClose { registration.remove() }
        }

        fun observeStudentBookings(): Flow<List<Booking>> =
            observeBookings("studentId", currentUid())

        fun observeOwnerBookings(): Flow<List<Booking>> =
            observeBookings("ownerId", currentUid())

        // ---------------------------------------------------------
        // STUDENT: CREATE BOOKING REQUEST
        // ---------------------------------------------------------

        suspend fun requestBooking(
            propertyId: String,
            roomId: String,
            bedId: String,
            moveInDate: String
        ): String {
            val studentUid = verifyStudent()
            val selectedDate = parseDate(moveInDate, "move-in date")

            if (!selectedDate.isAfter(LocalDate.now())) {
                throw IllegalStateException("Move-in date must be at least tomorrow.")
            }

            val user = auth.currentUser
                ?: throw IllegalStateException("Please sign in again.")

            val profile = firestore.collection("users")
                .document(studentUid)
                .get()
                .await()

            val studentName = profile.getString("fullName").orEmpty()
            if (studentName.isBlank()) {
                throw IllegalStateException("Your profile name is missing.")
            }

            val propertyRef =
                firestore.collection("properties").document(propertyId)
            val roomRef = propertyRef.collection("rooms").document(roomId)
            val bedRef = bedReference(propertyId, roomId, bedId)
            val bookingRef = firestore.collection("bookings").document()

            val createdBookingId = firestore.runTransaction { transaction ->
                val property = transaction.get(propertyRef)
                val room = transaction.get(roomRef)
                val bed = transaction.get(bedRef)

                if (!property.exists() || !room.exists() || !bed.exists()) {
                    throw IllegalStateException(
                        "Property, room or bed was not found."
                    )
                }

                val ownerUid = property.getString("ownerUid")
                    ?: throw IllegalStateException("Property owner not found.")

                if (room.getString("ownerUid") != ownerUid ||
                    bed.getString("ownerUid") != ownerUid
                ) {
                    throw IllegalStateException("Invalid room or bed ownership.")
                }

                if (bed.getString("status") != "AVAILABLE") {
                    throw IllegalStateException("This bed is no longer available.")
                }

                val now = Timestamp.now()

                transaction.set(
                    bookingRef,
                    mapOf(
                        "studentId" to studentUid,
                        "studentName" to studentName,
                        "studentEmail" to user.email.orEmpty(),
                        "studentPhone" to profile.getString("phoneNumber").orEmpty(),
                        "ownerId" to ownerUid,
                        "propertyId" to propertyId,
                        "propertyName" to property.getString("propertyName").orEmpty(),
                        "roomId" to roomId,
                        "roomNumber" to room.getString("roomNumber").orEmpty(),
                        "bedId" to bedId,
                        "bedNumber" to bed.getString("bedNumber").orEmpty(),
                        "monthlyRent" to (bed.getDouble("monthlyRent") ?: 0.0),
                        "status" to BookingStatus.PENDING.name,
                        "moveInDate" to selectedDate.toString(),
                        "moveInDateAt" to timestampForAvailability(selectedDate),

                        "ownerDecisionStatus" to "PENDING",
                        "tokenAmount" to TOKEN_AMOUNT,
                        "tokenPaymentStatus" to "NOT_STARTED",
                        "tokenPaymentDeadline" to null,
                        "tokenPaymentRetryDeadline" to null,
                        "tokenPaymentRetryCount" to 0,
                        "tokenPaymentAttemptStatus" to "NONE",
                        "tokenPaidAt" to null,
                        "lastPaymentAttemptId" to "",

                        "requestedMoveOutDate" to "",
                        "moveOutRequestStatus" to MoveOutRequestStatus.NONE.name,
                        "moveOutRequestedAt" to null,
                        "approvedMoveOutDate" to "",
                        "requestedExtensionMoveOutDate" to "",
                        "requestedExtensionDays" to 0,
                        "extensionRequestStatus" to ExtensionRequestStatus.NONE.name,
                        "extensionRequestedAt" to null,
                        "extensionApprovedAt" to null,
                        "actualVacatedDate" to "",
                        "earlyVacancyConfirmedAt" to null,
                        "bedAvailableFrom" to "",
                        "bedAvailableAt" to null,
                        "createdAt" to now,
                        "updatedAt" to now
                    )
                )
                bookingRef.id
            }.await()
            createBookingNotification(
                firestore, studentUid, createdBookingId,
                "New booking request",
                "$studentName has requested a bed at your property.",
                "BOOKING_REQUEST"
            )
            return createdBookingId
        }

        // ---------------------------------------------------------
        // OWNER: APPROVE BOOKING - START PAYMENT WINDOW
        // ---------------------------------------------------------

        suspend fun approveBooking(bookingId: String) {
            val ownerUid = verifyOwner()
            val bookingRef = bookingReference(bookingId)

            firestore.runTransaction { transaction ->
                val booking = transaction.get(bookingRef)

                if (!booking.exists() ||
                    booking.getString("ownerId") != ownerUid ||
                    booking.getString("status") != BookingStatus.PENDING.name ||
                    (booking.getString("ownerDecisionStatus") ?: "PENDING") != "PENDING"
                ) {
                    throw IllegalStateException(
                        "This booking is no longer awaiting your decision."
                    )
                }
                val now = Timestamp.now()
                val deadline = addHours(now, PAYMENT_WINDOW_HOURS)

                transaction.update(
                    bookingRef,
                    mapOf(
                        "ownerDecisionStatus" to "APPROVED",
                        "tokenPaymentStatus" to "PENDING",
                        "tokenPaymentDeadline" to deadline,
                        "tokenPaymentRetryDeadline" to null,
                        "tokenPaymentRetryCount" to 0,
                        "tokenPaymentAttemptStatus" to "NONE",
                        "lastPaymentAttemptId" to "",
                        "updatedAt" to now
                    )
                )

                true
            }.await()
            createBookingNotification(
                firestore, ownerUid, bookingId,
                "Booking request approved",
                "Your booking request was approved. Complete the ₹1,000 token payment within the displayed deadline.",
                "BOOKING_STATUS"
            )
        }

        // ---------------------------------------------------------
        // OWNER: REJECT BOOKING
        // ---------------------------------------------------------

        suspend fun rejectBooking(bookingId: String) {
            val ownerUid = verifyOwner()
            val bookingRef = bookingReference(bookingId)

            firestore.runTransaction { transaction ->
                val booking = transaction.get(bookingRef)

                if (!booking.exists() ||
                    booking.getString("ownerId") != ownerUid ||
                    booking.getString("status") != BookingStatus.PENDING.name ||
                    (booking.getString("ownerDecisionStatus") ?: "PENDING") != "PENDING"
                ) {
                    throw IllegalStateException(
                        "This booking is no longer awaiting your decision."
                    )
                }
                val now = Timestamp.now()

                transaction.update(
                    bookingRef,
                    mapOf(
                        "status" to BookingStatus.REJECTED.name,
                        "ownerDecisionStatus" to "REJECTED",
                        "updatedAt" to now
                    )
                )
                true
            }.await()
            createBookingNotification(
                firestore, ownerUid, bookingId,
                "Booking request declined",
                "The owner has declined your booking request. You can request another available bed.",
                "BOOKING_STATUS"
            )
        }

        // ---------------------------------------------------------
        // OWNER: SAVE / OBSERVE UPI PAYMENT PROFILE
        // ---------------------------------------------------------

        suspend fun saveOwnerUpiProfile(
            upiId: String,
            payeeName: String,
            qrImageUrl: String?
        ) {
            val ownerUid = verifyOwner()
            val cleanUpi = upiId.trim()
            val cleanName = payeeName.trim()
            val cleanQrUrl = qrImageUrl?.trim()?.takeIf { it.isNotBlank() }

            if (cleanUpi.isBlank() || !cleanUpi.contains("@")) {
                throw IllegalArgumentException("Enter a valid UPI ID.")
            }

            if (cleanName.isBlank()) {
                throw IllegalArgumentException("Enter the payee name.")
            }

            if (cleanQrUrl != null &&
                !cleanQrUrl.startsWith("https://")
            ) {
                throw IllegalArgumentException(
                    "The QR image must use a secure HTTPS URL."
                )
            }

            firestore.collection("ownerUpiProfiles")
                .document(ownerUid)
                .set(
                    mapOf(
                        "ownerId" to ownerUid,
                        "upiId" to cleanUpi,
                        "payeeName" to cleanName,
                        "qrImageUrl" to cleanQrUrl,
                        "updatedAt" to Timestamp.now()
                    )
                )
                .await()
        }
        fun observeOwnerUpiProfile(): Flow<OwnerUpiProfile?> =
            observeOwnerUpiProfile(currentUid())
        fun observeOwnerUpiProfile(
            ownerId: String
        ): Flow<OwnerUpiProfile?> = callbackFlow {
            val registration = firestore.collection("ownerUpiProfiles")
                .document(ownerId)
                .addSnapshotListener { snapshot, error ->
                    if (error != null) {
                        close(error)
                        return@addSnapshotListener
                    }

                    val profile = if (snapshot?.exists() == true) {
                        OwnerUpiProfile(
                            ownerId = snapshot.getString("ownerId").orEmpty(),
                            upiId = snapshot.getString("upiId").orEmpty(),
                            payeeName = snapshot.getString("payeeName").orEmpty(),
                            qrImageUrl = snapshot.getString("qrImageUrl"),
                            updatedAt = snapshot.getTimestamp("updatedAt")
                        )
                    } else {
                        null
                    }

                    trySend(profile)
                }

            awaitClose { registration.remove() }
        }

        suspend fun getOwnerUpiProfile(
            ownerId: String
        ): OwnerUpiProfile? {
            val snapshot = firestore.collection("ownerUpiProfiles")
                .document(ownerId)
                .get()
                .await()

            if (!snapshot.exists()) return null

            return OwnerUpiProfile(
                ownerId = snapshot.getString("ownerId").orEmpty(),
                upiId = snapshot.getString("upiId").orEmpty(),
                payeeName = snapshot.getString("payeeName").orEmpty(),
                qrImageUrl = snapshot.getString("qrImageUrl"),
                updatedAt = snapshot.getTimestamp("updatedAt")
            )
        }

        // ---------------------------------------------------------
        // STUDENT: SUBMIT TOKEN PAYMENT / UTR
        // ---------------------------------------------------------

        suspend fun submitTokenPayment(
            bookingId: String,
            utr: String,
            proofImageUrl: String? = null
        ): String {
            val studentUid = verifyStudent()
            val cleanUtr = utr.trim().replace(" ", "").uppercase()
            val cleanProofUrl =
                proofImageUrl?.trim()?.takeIf { it.isNotBlank() }

            if (cleanUtr.length !in 6..30 ||
                !cleanUtr.all { it.isLetterOrDigit() }
            ) {
                throw IllegalArgumentException(
                    "Enter a valid UTR/reference number (6–30 letters or digits)."
                )
            }

            if (cleanProofUrl != null &&
                !cleanProofUrl.startsWith("https://")
            ) {
                throw IllegalArgumentException(
                    "The payment proof must use a secure HTTPS URL."
                )
            }

            val bookingRef = bookingReference(bookingId)
            // UTRs are globally unique bank transaction references. A deterministic
            // attempt ID plus a root-level claim prevents reuse across retries/bookings.
            val attemptRef = paymentAttemptsReference(bookingId).document(cleanUtr)
            val utrClaimRef = firestore.collection("paymentUtrClaims").document(cleanUtr)

            val submittedAttemptId = firestore.runTransaction { transaction ->
                val booking = transaction.get(bookingRef)
                val existingAttempt = transaction.get(attemptRef)
                val existingUtrClaim = transaction.get(utrClaimRef)

                if (existingUtrClaim.exists()) {
                    throw IllegalStateException(
                        "This UTR has already been used for a token payment."
                    )
                }
                if (existingAttempt.exists()) {
                    throw IllegalStateException(
                        "This UTR has already been submitted for this booking."
                    )
                }

                if (!booking.exists() ||
                    booking.getString("studentId") != studentUid
                ) {
                    throw IllegalStateException("Booking not found.")
                }

                if (booking.getString("status") != BookingStatus.PENDING.name ||
                    booking.getString("ownerDecisionStatus") != "APPROVED" ||
                    booking.getString("tokenPaymentStatus") != "PENDING"
                ) {
                    throw IllegalStateException(
                        "This booking is not waiting for token payment."
                    )
                }

                val now = Timestamp.now()
                val retryCount =
                    (booking.getLong("tokenPaymentRetryCount") ?: 0L).toInt()
                val attemptStatus =
                    booking.getString("tokenPaymentAttemptStatus") ?: "NONE"

                val paymentDeadline =
                    booking.getTimestamp("tokenPaymentDeadline")

                if (attemptStatus == "SUBMITTED") {
                    throw IllegalStateException(
                        "Your payment submission is already awaiting owner verification."
                    )
                }

                if (retryCount == 0) {
                    if (paymentDeadline == null || paymentDeadline <= now) {
                        throw IllegalStateException(
                            "The token payment deadline has expired. Contact the owner."
                        )
                    }
                    if (attemptStatus != "NONE") {
                        throw IllegalStateException(
                            "Your payment cannot be submitted in its current state."
                        )
                    }
                } else {
                    val retryDeadline =
                        booking.getTimestamp("tokenPaymentRetryDeadline")

                    if (retryCount < 0 ||
                        retryCount > MAX_PAYMENT_RETRIES ||
                        attemptStatus != "REJECTED" ||
                        retryDeadline == null ||
                        retryDeadline <= now
                    ) {
                        throw IllegalStateException(
                            "Your payment retry window has expired or has already been used."
                        )
                    }
                }

                val amount =
                    booking.getDouble("tokenAmount") ?: TOKEN_AMOUNT

                transaction.set(
                    utrClaimRef,
                    mapOf(
                        "utr" to cleanUtr,
                        "bookingId" to bookingId,
                        "attemptId" to attemptRef.id,
                        "studentId" to studentUid,
                        "createdAt" to now
                    )
                )

                transaction.set(
                    attemptRef,
                    mapOf(
                        "attemptId" to attemptRef.id,
                        "bookingId" to bookingId,
                        "studentId" to studentUid,
                        "ownerId" to booking.getString("ownerId").orEmpty(),
                        "amount" to amount,
                        "utr" to cleanUtr,
                        "proofImageUrl" to cleanProofUrl,
                        "status" to "SUBMITTED",
                        "submittedAt" to now,
                        "verifiedAt" to null,
                        "verifiedBy" to null,
                        "rejectionReason" to null
                    )
                )

                transaction.update(
                    bookingRef,
                    mapOf(
                        "tokenPaymentAttemptStatus" to "SUBMITTED",
                        "lastPaymentAttemptId" to attemptRef.id,
                        "tokenPaymentRetryDeadline" to null,
                        "updatedAt" to now
                    )
                )

                attemptRef.id
            }.await()
            createBookingNotification(
                firestore, studentUid, bookingId,
                "Token payment submitted",
                "A student has submitted the ₹1,000 token payment for your review.",
                "TOKEN_PAYMENT"
            )
            return submittedAttemptId
        }

        // ---------------------------------------------------------
        // STUDENT / OWNER: OBSERVE PAYMENT ATTEMPTS
        // ---------------------------------------------------------

        fun observePaymentAttempts(
            bookingId: String
        ): Flow<List<PaymentAttempt>> = callbackFlow {
            val registration = paymentAttemptsReference(bookingId)
                .addSnapshotListener { snapshot, error ->
                    if (error != null) {
                        close(error)
                        return@addSnapshotListener
                    }

                    val attempts = snapshot?.documents.orEmpty()
                        .map(::paymentAttemptFromDocument)
                        .sortedByDescending {
                            it.submittedAt?.toDate()?.time ?: 0L
                        }

                    trySend(attempts)
                }

            awaitClose { registration.remove() }
        }

        // ---------------------------------------------------------
        // OWNER: VERIFY PAYMENT
        // ---------------------------------------------------------

        suspend fun verifyTokenPayment(
            bookingId: String,
            attemptId: String
        ) {
            val ownerUid = verifyOwner()
            val bookingRef = bookingReference(bookingId)
            val attemptRef =
                paymentAttemptsReference(bookingId).document(attemptId)

            firestore.runTransaction { transaction ->
                val booking = transaction.get(bookingRef)
                val attempt = transaction.get(attemptRef)

                if (!booking.exists() ||
                    booking.getString("ownerId") != ownerUid
                ) {
                    throw IllegalStateException(
                        "This booking does not belong to you."
                    )
                }

                if (booking.getString("lastPaymentAttemptId") != attemptId) {
                    throw IllegalStateException(
                        "This is not the latest payment attempt for this booking."
                    )
                }

                if (!attempt.exists() ||
                    attempt.getString("attemptId") != attemptId ||
                    attempt.getString("ownerId") != ownerUid ||
                    attempt.getString("bookingId") != bookingId ||
                    attempt.getString("status") != "SUBMITTED"
                ) {
                    throw IllegalStateException(
                        "This payment attempt is no longer awaiting verification."
                    )
                }

                if (booking.getString("status") != BookingStatus.PENDING.name ||
                    booking.getString("ownerDecisionStatus") != "APPROVED" ||
                    booking.getString("tokenPaymentStatus") != "PENDING" ||
                    booking.getString("tokenPaymentAttemptStatus") != "SUBMITTED"
                ) {
                    throw IllegalStateException(
                        "This booking is not awaiting payment verification."
                    )
                }

                val propertyId = booking.getString("propertyId").orEmpty()
                val roomId = booking.getString("roomId").orEmpty()
                val bedId = booking.getString("bedId").orEmpty()

                val bedRef = bedReference(propertyId, roomId, bedId)
                val bed = transaction.get(bedRef)

                if (!bed.exists() ||
                    bed.getString("status") != "AVAILABLE" ||
                    bed.contains("activeBookingId")
                ) {
                    throw IllegalStateException(
                        "Another student's token payment has already secured this bed."
                    )
                }

                val now = Timestamp.now()

                transaction.update(
                    attemptRef,
                    mapOf(
                        "status" to "VERIFIED",
                        "verifiedAt" to now,
                        "verifiedBy" to ownerUid,
                        "rejectionReason" to null
                    )
                )

                transaction.update(
                    bookingRef,
                    mapOf(
                        "status" to BookingStatus.APPROVED.name,
                        "tokenPaymentStatus" to "VERIFIED",
                        "tokenPaymentAttemptStatus" to "VERIFIED",
                        "tokenPaymentRetryDeadline" to null,
                        "tokenPaidAt" to now,
                        "updatedAt" to now
                    )
                )

                transaction.update(
                    bedRef,
                    mapOf(
                        "status" to "OCCUPIED",
                        "activeBookingId" to bookingId,
                        "lockedByStudentId" to booking.getString("studentId").orEmpty(),
                        "updatedAt" to now
                    )
                )

                true
            }.await()

            // The bed claim above is the serialization point: only one payment
            // verification can change AVAILABLE to OCCUPIED. Reject the other
            // requests immediately after that successful atomic claim.
            val winningBooking = bookingRef.get().await()
            val winningPropertyId = winningBooking.getString("propertyId").orEmpty()
            val winningRoomId = winningBooking.getString("roomId").orEmpty()
            val winningBedId = winningBooking.getString("bedId").orEmpty()
            val competingBookings = firestore.collection("bookings")
                .whereEqualTo("ownerId", ownerUid)
                .whereEqualTo("propertyId", winningPropertyId)
                .whereEqualTo("roomId", winningRoomId)
                .whereEqualTo("bedId", winningBedId)
                .whereEqualTo("status", BookingStatus.PENDING.name)
                .get()
                .await()

            val batch = firestore.batch()
            val now = Timestamp.now()
            competingBookings.documents
                .filter { it.id != bookingId }
                .forEach { competing ->
                    batch.update(
                        competing.reference,
                        mapOf(
                            "status" to BookingStatus.REJECTED.name,
                            "ownerDecisionStatus" to "REJECTED",
                            "tokenPaymentStatus" to "EXPIRED",
                            "tokenPaymentAttemptStatus" to "REJECTED",
                            "tokenPaymentDeadline" to null,
                            "tokenPaymentRetryDeadline" to null,
                            "rejectedByBookingId" to bookingId,
                            "updatedAt" to now
                        )
                    )
                }
            if (competingBookings.documents.any { it.id != bookingId }) {
                batch.commit().await()
                competingBookings.documents.filter { it.id != bookingId }.forEach { competing ->
                    createBookingNotification(
                        firestore, ownerUid, competing.id,
                        "Bed no longer available",
                        "Another student completed the token payment first. You can request a different available bed.",
                        "BOOKING_STATUS"
                    )
                }
            }
            createBookingNotification(
                firestore, ownerUid, bookingId,
                "Token payment verified",
                "Your ₹1,000 token payment is verified and your booking is confirmed.",
                "TOKEN_PAYMENT"
            )
        }

        // ---------------------------------------------------------
        // OWNER: REJECT PAYMENT ATTEMPT
        // ---------------------------------------------------------

        suspend fun rejectTokenPayment(
            bookingId: String,
            attemptId: String,
            rejectionReason: String
        ) {
            val ownerUid = verifyOwner()
            val cleanReason = rejectionReason.trim()

            if (cleanReason.isBlank()) {
                throw IllegalArgumentException(
                    "Please provide a reason for rejecting this payment."
                )
            }

            val bookingRef = bookingReference(bookingId)
            val attemptRef =
                paymentAttemptsReference(bookingId).document(attemptId)

            firestore.runTransaction { transaction ->
                val booking = transaction.get(bookingRef)
                val attempt = transaction.get(attemptRef)

                if (!booking.exists() ||
                    booking.getString("ownerId") != ownerUid
                ) {
                    throw IllegalStateException(
                        "This booking does not belong to you."
                    )
                }

                if (booking.getString("lastPaymentAttemptId") != attemptId) {
                    throw IllegalStateException(
                        "This is not the latest payment attempt for this booking."
                    )
                }

                if (!attempt.exists() ||
                    attempt.getString("attemptId") != attemptId ||
                    attempt.getString("ownerId") != ownerUid ||
                    attempt.getString("bookingId") != bookingId ||
                    attempt.getString("status") != "SUBMITTED"
                ) {
                    throw IllegalStateException(
                        "This payment attempt is no longer awaiting verification."
                    )
                }

                if (booking.getString("status") != BookingStatus.PENDING.name ||
                    booking.getString("ownerDecisionStatus") != "APPROVED" ||
                    booking.getString("tokenPaymentStatus") != "PENDING" ||
                    booking.getString("tokenPaymentAttemptStatus") != "SUBMITTED"
                ) {
                    throw IllegalStateException(
                        "This booking is not awaiting payment verification."
                    )
                }

                val retryCount =
                    (booking.getLong("tokenPaymentRetryCount") ?: 0L).toInt()

                if (retryCount < 0 || retryCount > MAX_PAYMENT_RETRIES) {
                    throw IllegalStateException(
                        "The payment retry count is invalid."
                    )
                }

                val finalRejection = retryCount >= MAX_PAYMENT_RETRIES

                val now = Timestamp.now()

                val retryDeadline = if (finalRejection) {
                    null
                } else {
                    addMinutes(now, RETRY_WINDOW_MINUTES)
                }

                transaction.update(
                    attemptRef,
                    mapOf(
                        "status" to "REJECTED",
                        "verifiedAt" to now,
                        "verifiedBy" to ownerUid,
                        "rejectionReason" to cleanReason
                    )
                )

                val bookingUpdates = mutableMapOf<String, Any?>(
                    "tokenPaymentAttemptStatus" to "REJECTED",
                    "tokenPaymentRetryCount" to
                            if (finalRejection) {
                                retryCount
                            } else {
                                retryCount + 1
                            },
                    "tokenPaymentRetryDeadline" to retryDeadline,
                    "updatedAt" to now
                )

                if (finalRejection) {
                    bookingUpdates["status"] = BookingStatus.REJECTED.name
                }

                transaction.update(bookingRef, bookingUpdates)
                true
            }.await()
            createBookingNotification(
                firestore, ownerUid, bookingId,
                "Token payment needs correction",
                "The owner reviewed your token payment and rejected this attempt. Check the reason and retry if the payment window is still open.",
                "TOKEN_PAYMENT"
            )
        }

        // ---------------------------------------------------------
        // STUDENT: REQUEST MOVE-OUT
        // ---------------------------------------------------------

        suspend fun requestMoveOut(
            bookingId: String,
            requestedMoveOutDate: String
        ) {
            val studentUid = verifyStudent()
            val selectedDate =
                parseDate(requestedMoveOutDate, "move-out date")
            val bookingRef = bookingReference(bookingId)

            firestore.runTransaction { transaction ->
                val booking = transaction.get(bookingRef)

                if (!booking.exists() ||
                    booking.getString("studentId") != studentUid
                ) {
                    throw IllegalStateException("Booking not found.")
                }

                if (booking.getString("status") != BookingStatus.APPROVED.name) {
                    throw IllegalStateException(
                        "Only an active approved booking can request move-out."
                    )
                }

                if (booking.getString("actualVacatedDate").orEmpty().isNotBlank()) {
                    throw IllegalStateException(
                        "This bed has already been released."
                    )
                }

                val moveInDate = parseDate(
                    booking.getString("moveInDate").orEmpty(),
                    "saved move-in date"
                )

                val earliest = maxOf(
                    moveInDate.plusMonths(1),
                    LocalDate.now().plusMonths(1)
                )

                if (selectedDate.isBefore(earliest)) {
                    throw IllegalStateException(
                        "Move-out must respect the one-month minimum stay and one-month notice. Earliest allowed date: $earliest."
                    )
                }

                val requestStatus =
                    booking.getString("moveOutRequestStatus")
                        ?: MoveOutRequestStatus.NONE.name

                if (requestStatus == MoveOutRequestStatus.PENDING.name ||
                    requestStatus == MoveOutRequestStatus.APPROVED.name
                ) {
                    throw IllegalStateException(
                        "A move-out request is already pending or approved."
                    )
                }

                val now = Timestamp.now()

                transaction.update(
                    bookingRef,
                    mapOf(
                        "requestedMoveOutDate" to selectedDate.toString(),
                        "moveOutRequestStatus" to MoveOutRequestStatus.PENDING.name,
                        "moveOutRequestedAt" to now,
                        "approvedMoveOutDate" to "",
                        "bedAvailableFrom" to "",
                        "bedAvailableAt" to null,
                        "updatedAt" to now
                    )
                )

                true
            }.await()
        }

        // ---------------------------------------------------------
        // OWNER: APPROVE MOVE-OUT
        // ---------------------------------------------------------

        suspend fun approveMoveOutRequest(bookingId: String) {
            val ownerUid = verifyOwner()
            val bookingRef = bookingReference(bookingId)

            firestore.runTransaction { transaction ->
                val booking = transaction.get(bookingRef)

                if (!booking.exists() ||
                    booking.getString("ownerId") != ownerUid ||
                    booking.getString("status") != BookingStatus.APPROVED.name ||
                    booking.getString("moveOutRequestStatus") !=
                    MoveOutRequestStatus.PENDING.name
                ) {
                    throw IllegalStateException(
                        "There is no pending move-out request you can approve."
                    )
                }

                val requestedDate =
                    booking.getString("requestedMoveOutDate").orEmpty()
                val date = parseDate(requestedDate, "requested move-out date")
                val availableFrom = date.plusDays(1).toString()
                val availableAt =
                    timestampForAvailability(date.plusDays(1))

                val bedRef = bedReference(
                    booking.getString("propertyId").orEmpty(),
                    booking.getString("roomId").orEmpty(),
                    booking.getString("bedId").orEmpty()
                )
                val bed = transaction.get(bedRef)

                if (!bed.exists() ||
                    bed.getString("activeBookingId") != bookingId ||
                    bed.getString("status") != "OCCUPIED"
                ) {
                    throw IllegalStateException(
                        "The bed is not linked to this active booking."
                    )
                }

                val now = Timestamp.now()

                transaction.update(
                    bookingRef,
                    mapOf(
                        "moveOutRequestStatus" to MoveOutRequestStatus.APPROVED.name,
                        "approvedMoveOutDate" to requestedDate,
                        "bedAvailableFrom" to availableFrom,
                        "bedAvailableAt" to availableAt,
                        "updatedAt" to now
                    )
                )

                transaction.update(
                    bedRef,
                    mapOf(
                        "expectedAvailableDate" to availableFrom,
                        "expectedAvailableAt" to availableAt,
                        "updatedAt" to now
                    )
                )

                true
            }.await()
        }

        // ---------------------------------------------------------
        // OWNER: REJECT MOVE-OUT
        // ---------------------------------------------------------

        suspend fun rejectMoveOutRequest(bookingId: String) {
            val ownerUid = verifyOwner()
            val bookingRef = bookingReference(bookingId)

            firestore.runTransaction { transaction ->
                val booking = transaction.get(bookingRef)

                if (!booking.exists() ||
                    booking.getString("ownerId") != ownerUid ||
                    booking.getString("moveOutRequestStatus") !=
                    MoveOutRequestStatus.PENDING.name
                ) {
                    throw IllegalStateException(
                        "There is no pending move-out request you can reject."
                    )
                }

                val bedRef = bedReference(
                    booking.getString("propertyId").orEmpty(),
                    booking.getString("roomId").orEmpty(),
                    booking.getString("bedId").orEmpty()
                )
                val bed = transaction.get(bedRef)
                val now = Timestamp.now()

                transaction.update(
                    bookingRef,
                    mapOf(
                        "moveOutRequestStatus" to MoveOutRequestStatus.REJECTED.name,
                        "requestedMoveOutDate" to "",
                        "moveOutRequestedAt" to FieldValue.delete(),
                        "approvedMoveOutDate" to "",
                        "bedAvailableFrom" to "",
                        "bedAvailableAt" to null,
                        "updatedAt" to now
                    )
                )

                if (bed.exists() &&
                    bed.getString("activeBookingId") == bookingId
                ) {
                    transaction.update(
                        bedRef,
                        mapOf(
                            "expectedAvailableDate" to "",
                            "expectedAvailableAt" to null,
                            "updatedAt" to now
                        )
                    )
                }

                true
            }.await()
        }

        // ---------------------------------------------------------
        // STUDENT: REQUEST EXTENSION
        // ---------------------------------------------------------

        suspend fun requestExtension(
            bookingId: String,
            additionalDays: Int
        ) {
            require(additionalDays in 1..7) {
                "Choose an extension between 1 and 7 days."
            }

            val studentUid = verifyStudent()
            val bookingRef = bookingReference(bookingId)

            firestore.runTransaction { transaction ->
                val booking = transaction.get(bookingRef)

                if (!booking.exists() ||
                    booking.getString("studentId") != studentUid
                ) {
                    throw IllegalStateException("Booking not found.")
                }

                if (booking.getString("status") != BookingStatus.APPROVED.name ||
                    booking.getString("moveOutRequestStatus") !=
                    MoveOutRequestStatus.APPROVED.name
                ) {
                    throw IllegalStateException(
                        "An approved move-out date is required before requesting an extension."
                    )
                }

                if (booking.getString("actualVacatedDate").orEmpty().isNotBlank()) {
                    throw IllegalStateException(
                        "This bed has already been released."
                    )
                }

                if (booking.getString("extensionRequestStatus") ==
                    ExtensionRequestStatus.PENDING.name
                ) {
                    throw IllegalStateException(
                        "You already have a pending extension request."
                    )
                }

                val currentDate = parseDate(
                    booking.getString("approvedMoveOutDate").orEmpty(),
                    "approved move-out date"
                )
                val proposedDate =
                    currentDate.plusDays(additionalDays.toLong())
                val now = Timestamp.now()

                transaction.update(
                    bookingRef,
                    mapOf(
                        "requestedExtensionMoveOutDate" to proposedDate.toString(),
                        "requestedExtensionDays" to additionalDays,
                        "extensionRequestStatus" to ExtensionRequestStatus.PENDING.name,
                        "extensionRequestedAt" to now,
                        "updatedAt" to now
                    )
                )

                true
            }.await()
        }

        // ---------------------------------------------------------
        // OWNER: APPROVE EXTENSION
        // ---------------------------------------------------------

        suspend fun approveExtensionRequest(bookingId: String) {
            val ownerUid = verifyOwner()
            val bookingRef = bookingReference(bookingId)

            firestore.runTransaction { transaction ->
                val booking = transaction.get(bookingRef)

                if (!booking.exists() ||
                    booking.getString("ownerId") != ownerUid ||
                    booking.getString("status") != BookingStatus.APPROVED.name ||
                    booking.getString("moveOutRequestStatus") !=
                    MoveOutRequestStatus.APPROVED.name ||
                    booking.getString("extensionRequestStatus") !=
                    ExtensionRequestStatus.PENDING.name
                ) {
                    throw IllegalStateException(
                        "There is no pending extension request you can approve."
                    )
                }

                if (booking.getString("actualVacatedDate").orEmpty().isNotBlank()) {
                    throw IllegalStateException(
                        "The bed has already been released."
                    )
                }

                val proposedDate =
                    booking.getString("requestedExtensionMoveOutDate").orEmpty()
                val newMoveOutDate =
                    parseDate(proposedDate, "extension date")
                val currentApprovedDate = parseDate(
                    booking.getString("approvedMoveOutDate").orEmpty(),
                    "approved move-out date"
                )

                if (!newMoveOutDate.isAfter(currentApprovedDate)) {
                    throw IllegalStateException(
                        "The extension date must be later than the currently approved move-out date."
                    )
                }

                val bedRef = bedReference(
                    booking.getString("propertyId").orEmpty(),
                    booking.getString("roomId").orEmpty(),
                    booking.getString("bedId").orEmpty()
                )
                val bed = transaction.get(bedRef)

                if (!bed.exists() ||
                    bed.getString("activeBookingId") != bookingId ||
                    bed.getString("status") != "OCCUPIED"
                ) {
                    throw IllegalStateException(
                        "The bed is no longer occupied by this booking."
                    )
                }

                val availableFrom = newMoveOutDate.plusDays(1).toString()
                val availableAt =
                    timestampForAvailability(newMoveOutDate.plusDays(1))
                val now = Timestamp.now()

                transaction.update(
                    bookingRef,
                    mapOf(
                        "approvedMoveOutDate" to proposedDate,
                        "bedAvailableFrom" to availableFrom,
                        "bedAvailableAt" to availableAt,
                        "extensionRequestStatus" to ExtensionRequestStatus.APPROVED.name,
                        "extensionApprovedAt" to now,
                        "updatedAt" to now
                    )
                )

                transaction.update(
                    bedRef,
                    mapOf(
                        "expectedAvailableDate" to availableFrom,
                        "expectedAvailableAt" to availableAt,
                        "updatedAt" to now
                    )
                )

                true
            }.await()
        }

        // ---------------------------------------------------------
        // OWNER: REJECT EXTENSION
        // ---------------------------------------------------------

        suspend fun rejectExtensionRequest(bookingId: String) {
            val ownerUid = verifyOwner()
            val bookingRef = bookingReference(bookingId)

            firestore.runTransaction { transaction ->
                val booking = transaction.get(bookingRef)

                if (!booking.exists() ||
                    booking.getString("ownerId") != ownerUid ||
                    booking.getString("extensionRequestStatus") !=
                    ExtensionRequestStatus.PENDING.name
                ) {
                    throw IllegalStateException(
                        "There is no pending extension request you can reject."
                    )
                }

                transaction.update(
                    bookingRef,
                    mapOf(
                        "extensionRequestStatus" to ExtensionRequestStatus.REJECTED.name,
                        "requestedExtensionMoveOutDate" to "",
                        "requestedExtensionDays" to 0,
                        "extensionRequestedAt" to FieldValue.delete(),
                        "updatedAt" to Timestamp.now()
                    )
                )

                true
            }.await()
        }

        // ---------------------------------------------------------
        // OWNER: CONFIRM ACTUAL VACANCY / EARLY VACANCY
        // ---------------------------------------------------------

        suspend fun confirmStudentVacated(
            bookingId: String,
            actualVacatedDate: String
        ) {
            val ownerUid = verifyOwner()
            val vacatedDate =
                parseDate(actualVacatedDate, "vacancy date")

            if (vacatedDate.isAfter(LocalDate.now())) {
                throw IllegalStateException(
                    "You can only confirm a vacancy that has already happened."
                )
            }

            val bookingRef = bookingReference(bookingId)

            firestore.runTransaction { transaction ->
                val booking = transaction.get(bookingRef)

                if (!booking.exists() ||
                    booking.getString("ownerId") != ownerUid ||
                    booking.getString("status") != BookingStatus.APPROVED.name
                ) {
                    throw IllegalStateException(
                        "This is not an active booking owned by you."
                    )
                }

                if (booking.getString("actualVacatedDate").orEmpty().isNotBlank()) {
                    throw IllegalStateException(
                        "Vacancy has already been confirmed."
                    )
                }

                val moveInDate = parseDate(
                    booking.getString("moveInDate").orEmpty(),
                    "saved move-in date"
                )
                if (vacatedDate.isBefore(moveInDate)) {
                    throw IllegalStateException(
                        "The vacancy date cannot be earlier than the booking move-in date."
                    )
                }

                val approvedMoveOutDate =
                    booking.getString("approvedMoveOutDate").orEmpty()

                if (approvedMoveOutDate.isNotBlank()) {
                    val approvedDate = parseDate(
                        approvedMoveOutDate,
                        "approved move-out date"
                    )

                    if (vacatedDate.isAfter(approvedDate)) {
                        throw IllegalStateException(
                            "The confirmed vacancy date cannot be later than the approved move-out date."
                        )
                    }
                }

                val bedRef = bedReference(
                    booking.getString("propertyId").orEmpty(),
                    booking.getString("roomId").orEmpty(),
                    booking.getString("bedId").orEmpty()
                )
                val bed = transaction.get(bedRef)

                if (!bed.exists() ||
                    bed.getString("activeBookingId") != bookingId ||
                    bed.getString("status") != "OCCUPIED"
                ) {
                    throw IllegalStateException(
                        "This bed is not occupied by this booking."
                    )
                }

                val now = Timestamp.now()
                val availableFrom = vacatedDate.plusDays(1).toString()
                val availableAt =
                    timestampForAvailability(vacatedDate.plusDays(1))

                transaction.update(
                    bookingRef,
                    mapOf(
                        "actualVacatedDate" to vacatedDate.toString(),
                        "earlyVacancyConfirmedAt" to now,
                        "bedAvailableFrom" to availableFrom,
                        "bedAvailableAt" to availableAt,
                        "status" to BookingStatus.COMPLETED.name,
                        "updatedAt" to now
                    )
                )

                transaction.update(
                    bedRef,
                    mapOf(
                        "expectedAvailableDate" to availableFrom,
                        "expectedAvailableAt" to availableAt,
                        "updatedAt" to now
                    )
                )

                true
            }.await()
        }

        // ---------------------------------------------------------
        // STUDENT: INQUIRE ABOUT AN OCCUPIED BED
        // ---------------------------------------------------------

        suspend fun submitBedInquiry(
            propertyId: String,
            roomId: String,
            bedId: String,
            requestedMoveInDate: String,
            message: String
        ): String {
            val studentUid = verifyStudent()
            val moveIn =
                parseDate(requestedMoveInDate, "preferred move-in date")

            if (moveIn.isBefore(LocalDate.now())) {
                throw IllegalStateException(
                    "Preferred move-in date cannot be in the past."
                )
            }

            val user = auth.currentUser
                ?: throw IllegalStateException("Please sign in again.")

            val profile = firestore.collection("users")
                .document(studentUid)
                .get()
                .await()

            val studentName = profile.getString("fullName").orEmpty()
            if (studentName.isBlank()) {
                throw IllegalStateException("Your profile name is missing.")
            }

            val propertyRef =
                firestore.collection("properties").document(propertyId)
            val roomRef = propertyRef.collection("rooms").document(roomId)
            val bedRef = bedReference(propertyId, roomId, bedId)
            val inquiryRef = firestore.collection("bedInquiries").document()

            return firestore.runTransaction { transaction ->
                val property = transaction.get(propertyRef)
                val room = transaction.get(roomRef)
                val bed = transaction.get(bedRef)

                if (!property.exists() || !room.exists() || !bed.exists()) {
                    throw IllegalStateException(
                        "Property, room or bed was not found."
                    )
                }

                val ownerUid = property.getString("ownerUid").orEmpty()

                if (bed.getString("ownerUid") != ownerUid ||
                    room.getString("ownerUid") != ownerUid
                ) {
                    throw IllegalStateException("Invalid bed ownership.")
                }

                if (bed.getString("status") != "OCCUPIED") {
                    throw IllegalStateException(
                        "This bed is not currently occupied. Check its current availability."
                    )
                }

                val expectedDate =
                    bed.getString("expectedAvailableDate").orEmpty()
                val now = Timestamp.now()

                transaction.set(
                    inquiryRef,
                    mapOf(
                        "studentId" to studentUid,
                        "studentName" to studentName,
                        "studentEmail" to user.email.orEmpty(),
                        "studentPhone" to profile.getString("phoneNumber").orEmpty(),
                        "ownerId" to ownerUid,
                        "propertyId" to propertyId,
                        "propertyName" to property.getString("propertyName").orEmpty(),
                        "roomId" to roomId,
                        "roomNumber" to room.getString("roomNumber").orEmpty(),
                        "bedId" to bedId,
                        "bedNumber" to bed.getString("bedNumber").orEmpty(),
                        "requestedMoveInDate" to moveIn.toString(),
                        "expectedAvailableDate" to expectedDate,
                        "message" to message.trim(),
                        "status" to BedInquiryStatus.PENDING.name,
                        "ownerReply" to "",
                        "createdAt" to now,
                        "updatedAt" to now
                    )
                )

                inquiryRef.id
            }.await()
        }

        // ---------------------------------------------------------
        // OWNER: OBSERVE INQUIRIES FOR ONE BED
        // ---------------------------------------------------------

        fun observeBedInquiries(
            propertyId: String,
            roomId: String,
            bedId: String
        ): Flow<List<BedInquiry>> = callbackFlow {
            val uid = currentUid()

            val registration: ListenerRegistration =
                firestore.collection("bedInquiries")
                    .whereEqualTo("ownerId", uid)
                    .whereEqualTo("propertyId", propertyId)
                    .whereEqualTo("roomId", roomId)
                    .whereEqualTo("bedId", bedId)
                    .addSnapshotListener { snapshot, error ->
                        if (error != null) {
                            close(error)
                            return@addSnapshotListener
                        }

                        val inquiries = snapshot?.documents.orEmpty().map { doc ->
                            BedInquiry(
                                id = doc.id,
                                studentId = doc.getString("studentId").orEmpty(),
                                studentName = doc.getString("studentName").orEmpty(),
                                studentEmail = doc.getString("studentEmail").orEmpty(),
                                studentPhone = doc.getString("studentPhone").orEmpty(),
                                ownerId = doc.getString("ownerId").orEmpty(),
                                propertyId = doc.getString("propertyId").orEmpty(),
                                propertyName = doc.getString("propertyName").orEmpty(),
                                roomId = doc.getString("roomId").orEmpty(),
                                roomNumber = doc.getString("roomNumber").orEmpty(),
                                bedId = doc.getString("bedId").orEmpty(),
                                bedNumber = doc.getString("bedNumber").orEmpty(),
                                requestedMoveInDate =
                                    doc.getString("requestedMoveInDate").orEmpty(),
                                expectedAvailableDate =
                                    doc.getString("expectedAvailableDate").orEmpty(),
                                message = doc.getString("message").orEmpty(),
                                status = doc.getString("status")
                                    ?: BedInquiryStatus.PENDING.name,
                                ownerReply = doc.getString("ownerReply").orEmpty(),
                                createdAt = doc.getTimestamp("createdAt"),
                                updatedAt = doc.getTimestamp("updatedAt")
                            )
                        }.sortedByDescending {
                            it.createdAt?.toDate()?.time ?: 0L
                        }

                        trySend(inquiries)
                    }

            awaitClose { registration.remove() }
        }

        // ---------------------------------------------------------
        // OWNER: OBSERVE ALL INQUIRIES
        // ---------------------------------------------------------

        fun observeOwnerBedInquiries(): Flow<List<BedInquiry>> = callbackFlow {
            val uid = currentUid()

            val registration: ListenerRegistration =
                firestore.collection("bedInquiries")
                    .whereEqualTo("ownerId", uid)
                    .addSnapshotListener { snapshot, error ->
                        if (error != null) {
                            close(error)
                            return@addSnapshotListener
                        }

                        val inquiries = snapshot?.documents.orEmpty().map { doc ->
                            BedInquiry(
                                id = doc.id,
                                studentId = doc.getString("studentId").orEmpty(),
                                studentName = doc.getString("studentName").orEmpty(),
                                studentEmail = doc.getString("studentEmail").orEmpty(),
                                studentPhone = doc.getString("studentPhone").orEmpty(),
                                ownerId = doc.getString("ownerId").orEmpty(),
                                propertyId = doc.getString("propertyId").orEmpty(),
                                propertyName = doc.getString("propertyName").orEmpty(),
                                roomId = doc.getString("roomId").orEmpty(),
                                roomNumber = doc.getString("roomNumber").orEmpty(),
                                bedId = doc.getString("bedId").orEmpty(),
                                bedNumber = doc.getString("bedNumber").orEmpty(),
                                requestedMoveInDate =
                                    doc.getString("requestedMoveInDate").orEmpty(),
                                expectedAvailableDate =
                                    doc.getString("expectedAvailableDate").orEmpty(),
                                message = doc.getString("message").orEmpty(),
                                status = doc.getString("status")
                                    ?: BedInquiryStatus.PENDING.name,
                                ownerReply = doc.getString("ownerReply").orEmpty(),
                                createdAt = doc.getTimestamp("createdAt"),
                                updatedAt = doc.getTimestamp("updatedAt")
                            )
                        }.sortedByDescending {
                            it.createdAt?.toDate()?.time ?: 0L
                        }

                        trySend(inquiries)
                    }

            awaitClose { registration.remove() }
        }

        // ---------------------------------------------------------
        // OWNER: UPDATE INQUIRY STATUS / REPLY
        // ---------------------------------------------------------

        suspend fun updateBedInquiry(
            inquiryId: String,
            status: BedInquiryStatus,
            ownerReply: String
        ) {
            val ownerUid = verifyOwner()
            val inquiryRef =
                firestore.collection("bedInquiries").document(inquiryId)

            firestore.runTransaction { transaction ->
                val inquiry = transaction.get(inquiryRef)

                if (!inquiry.exists() ||
                    inquiry.getString("ownerId") != ownerUid
                ) {
                    throw IllegalStateException(
                        "You cannot manage this inquiry."
                    )
                }

                val propertyId = inquiry.getString("propertyId").orEmpty()
                val roomId = inquiry.getString("roomId").orEmpty()
                val bedId = inquiry.getString("bedId").orEmpty()

                if (propertyId.isBlank() ||
                    roomId.isBlank() ||
                    bedId.isBlank()
                ) {
                    throw IllegalStateException(
                        "This inquiry has invalid bed details."
                    )
                }

                val propertyRef =
                    firestore.collection("properties").document(propertyId)
                val roomRef = propertyRef.collection("rooms").document(roomId)
                val bedRef = bedReference(propertyId, roomId, bedId)

                val property = transaction.get(propertyRef)
                val room = transaction.get(roomRef)
                val bed = transaction.get(bedRef)

                if (!property.exists() ||
                    !room.exists() ||
                    !bed.exists() ||
                    property.getString("ownerUid") != ownerUid ||
                    room.getString("ownerUid") != ownerUid ||
                    bed.getString("ownerUid") != ownerUid
                ) {
                    throw IllegalStateException(
                        "This inquiry is not linked to a bed you own."
                    )
                }

                val currentStatus =
                    inquiry.getString("status") ?: BedInquiryStatus.PENDING.name

                if (currentStatus == BedInquiryStatus.CLOSED.name &&
                    status != BedInquiryStatus.CLOSED
                ) {
                    throw IllegalStateException(
                        "A closed inquiry cannot be reopened."
                    )
                }

                transaction.update(
                    inquiryRef,
                    mapOf(
                        "status" to status.name,
                        "ownerReply" to ownerReply.trim(),
                        "updatedAt" to Timestamp.now()
                    )
                )

                true
            }.await()
        }

        // ---------------------------------------------------------


        suspend fun cancelBooking(bookingId: String): Boolean {
            val studentUid = verifyStudent()
            val bookingRef = bookingReference(bookingId)

            // Step 1: cancel the booking without touching the bed.
            firestore.runTransaction { transaction ->
                val booking = transaction.get(bookingRef)

                if (!booking.exists() ||
                    booking.getString("studentId") != studentUid
                ) {
                    throw IllegalStateException("Booking not found.")
                }

                val currentStatus = booking.getString("status").orEmpty()

                // Retry a previous partial cancellation by continuing to bed release.
                if (currentStatus == BookingStatus.CANCELLED.name) {
                    val moveInAt = booking.getTimestamp("moveInDateAt")
                        ?: throw IllegalStateException("This booking has no valid move-in date.")
                    val cancelledAt = booking.getTimestamp("updatedAt")
                        ?: throw IllegalStateException("This booking has no cancellation timestamp.")
                    if (cancelledAt >= moveInAt) {
                        throw IllegalStateException("This booking was not cancelled before move-in.")
                    }
                    return@runTransaction true
                }

                if (currentStatus !in listOf(
                        BookingStatus.PENDING.name,
                        BookingStatus.APPROVED.name
                    )
                ) {
                    throw IllegalStateException("This booking cannot be cancelled.")
                }

                val ownerDecisionStatus =
                    booking.getString("ownerDecisionStatus") ?: "PENDING"
                val tokenPaymentStatus =
                    booking.getString("tokenPaymentStatus") ?: "NOT_STARTED"
                val tokenAttemptStatus =
                    booking.getString("tokenPaymentAttemptStatus") ?: "NONE"

                if (ownerDecisionStatus !in listOf("PENDING", "APPROVED")) {
                    throw IllegalStateException(
                        "This booking cannot be cancelled in its current state."
                    )
                }
                if (tokenPaymentStatus !in listOf("NOT_STARTED", "PENDING", "VERIFIED")) {
                    throw IllegalStateException(
                        "This booking cannot be cancelled in its current payment state."
                    )
                }
                if (tokenAttemptStatus !in listOf("NONE", "REJECTED", "VERIFIED")) {
                    throw IllegalStateException(
                        "Your token payment is awaiting owner verification. Please ask the owner to verify or reject it before cancelling."
                    )
                }

                val moveInAt = booking.getTimestamp("moveInDateAt")
                    ?: throw IllegalStateException(
                        "This booking does not have a verified move-in cutoff. Please contact the owner."
                    )
                if (moveInAt <= Timestamp.now()) {
                    throw IllegalStateException(
                        "Bookings can only be cancelled before the move-in date."
                    )
                }

                // Preserve token status and payment history. The token remains non-refundable.
                transaction.update(
                    bookingRef,
                    mapOf(
                        "status" to BookingStatus.CANCELLED.name,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                true
            }.await()

            // Step 2: release the bed separately. If it fails, opening My Bookings retries it.
            return runCatching {
                releaseCancelledBookingBed(bookingId, studentUid)
            }.getOrDefault(false)
        }


    }
