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
import java.time.LocalDate
import java.time.ZoneId
import java.util.Date

class BookingRepository(
    private val firestore: FirebaseFirestore,
    private val auth: FirebaseAuth
) {
    private fun currentUid(): String =
        auth.currentUser?.uid ?: throw IllegalStateException("Please sign in again.")

    private suspend fun verifyUser(role: String, accountStatus: String): String {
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
            throw IllegalStateException("Your account is not authorized for this action.")
        }

        return user.uid
    }

    private suspend fun verifyStudent() = verifyUser("STUDENT", "ACTIVE")
    private suspend fun verifyOwner() = verifyUser("OWNER", "APPROVED")

    private fun bedReference(propertyId: String, roomId: String, bedId: String) =
        firestore.collection("properties").document(propertyId)
            .collection("rooms").document(roomId)
            .collection("beds").document(bedId)

    private fun bookingReference(bookingId: String) =
        firestore.collection("bookings").document(bookingId)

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

    /*
     * Spark-compatible lazy release.
     * No scheduled job is used. The release check runs when the student
     * or owner opens their booking list.
     *
     * Both the booking and bed must contain a matching due timestamp.
     * The transaction also verifies that the bed still belongs to this
     * booking before making it available.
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

                    val propertyId = booking.getString("propertyId").orEmpty()
                    val roomId = booking.getString("roomId").orEmpty()
                    val bedId = booking.getString("bedId").orEmpty()

                    if (propertyId.isBlank() || roomId.isBlank() || bedId.isBlank()) {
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

    private fun observeBookings(field: String, uid: String): Flow<List<Booking>> =
        callbackFlow {
            launch {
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
                                    doc.getString("requestedExtensionMoveOutDate").orEmpty(),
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

    // STUDENT: CREATE BOOKING REQUEST

    suspend fun requestBooking(
        propertyId: String,
        roomId: String,
        bedId: String,
        moveInDate: String
    ): String {
        val studentUid = verifyStudent()
        val selectedDate = parseDate(moveInDate, "move-in date")

        if (selectedDate.isBefore(LocalDate.now())) {
            throw IllegalStateException("Move-in date cannot be in the past.")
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

        val propertyRef = firestore.collection("properties").document(propertyId)
        val roomRef = propertyRef.collection("rooms").document(roomId)
        val bedRef = bedReference(propertyId, roomId, bedId)
        val bookingRef = firestore.collection("bookings").document()

        return firestore.runTransaction { transaction ->
            val property = transaction.get(propertyRef)
            val room = transaction.get(roomRef)
            val bed = transaction.get(bedRef)

            if (!property.exists() || !room.exists() || !bed.exists()) {
                throw IllegalStateException("Property, room or bed was not found.")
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
                    "requestedMoveOutDate" to "",
                    "moveOutRequestStatus" to MoveOutRequestStatus.NONE.name,
                    "approvedMoveOutDate" to "",
                    "requestedExtensionMoveOutDate" to "",
                    "requestedExtensionDays" to 0,
                    "extensionRequestStatus" to ExtensionRequestStatus.NONE.name,
                    "actualVacatedDate" to "",
                    "bedAvailableFrom" to "",
                    "bedAvailableAt" to null,
                    "createdAt" to now,
                    "updatedAt" to now
                )
            )

            transaction.update(
                bedRef,
                mapOf(
                    "status" to "LOCKED",
                    "activeBookingId" to bookingRef.id,
                    "lockedByStudentId" to studentUid,
                    "updatedAt" to now
                )
            )

            bookingRef.id
        }.await()
    }

    // STUDENT: MOVE-OUT REQUEST

    suspend fun requestMoveOut(
        bookingId: String,
        requestedMoveOutDate: String
    ) {
        val studentUid = verifyStudent()
        val selectedDate = parseDate(requestedMoveOutDate, "move-out date")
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
                throw IllegalStateException("This bed has already been released.")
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

            val requestStatus = booking.getString("moveOutRequestStatus")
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

    // OWNER: APPROVE / REJECT NORMAL BOOKING

    suspend fun approveBooking(bookingId: String) {
        val ownerUid = verifyOwner()
        val bookingRef = bookingReference(bookingId)

        firestore.runTransaction { transaction ->
            val booking = transaction.get(bookingRef)

            if (!booking.exists() ||
                booking.getString("ownerId") != ownerUid ||
                booking.getString("status") != BookingStatus.PENDING.name
            ) {
                throw IllegalStateException(
                    "This booking is no longer pending or is not yours."
                )
            }

            val bedRef = bedReference(
                booking.getString("propertyId").orEmpty(),
                booking.getString("roomId").orEmpty(),
                booking.getString("bedId").orEmpty()
            )
            val bed = transaction.get(bedRef)

            if (!bed.exists() ||
                bed.getString("status") != "LOCKED" ||
                bed.getString("activeBookingId") != bookingId
            ) {
                throw IllegalStateException("The bed lock does not match this booking.")
            }

            val now = Timestamp.now()

            transaction.update(
                bookingRef,
                mapOf(
                    "status" to BookingStatus.APPROVED.name,
                    "updatedAt" to now
                )
            )
            transaction.update(
                bedRef,
                mapOf(
                    "status" to "OCCUPIED",
                    "updatedAt" to now
                )
            )
            true
        }.await()
    }

    suspend fun rejectBooking(bookingId: String) {
        val ownerUid = verifyOwner()
        val bookingRef = bookingReference(bookingId)

        firestore.runTransaction { transaction ->
            val booking = transaction.get(bookingRef)

            if (!booking.exists() ||
                booking.getString("ownerId") != ownerUid ||
                booking.getString("status") != BookingStatus.PENDING.name
            ) {
                throw IllegalStateException(
                    "This booking is no longer pending or is not yours."
                )
            }

            val bedRef = bedReference(
                booking.getString("propertyId").orEmpty(),
                booking.getString("roomId").orEmpty(),
                booking.getString("bedId").orEmpty()
            )
            val bed = transaction.get(bedRef)

            if (!bed.exists() ||
                bed.getString("status") != "LOCKED" ||
                bed.getString("activeBookingId") != bookingId
            ) {
                throw IllegalStateException("The bed lock does not match this booking.")
            }

            val now = Timestamp.now()

            transaction.update(
                bookingRef,
                mapOf(
                    "status" to BookingStatus.REJECTED.name,
                    "updatedAt" to now
                )
            )
            transaction.update(
                bedRef,
                mapOf(
                    "status" to "AVAILABLE",
                    "activeBookingId" to FieldValue.delete(),
                    "lockedByStudentId" to FieldValue.delete(),
                    "expectedAvailableDate" to "",
                    "expectedAvailableAt" to null,
                    "updatedAt" to now
                )
            )
            true
        }.await()
    }

    // OWNER: APPROVE / REJECT MOVE-OUT

    suspend fun approveMoveOutRequest(bookingId: String) {
        val ownerUid = verifyOwner()
        val bookingRef = bookingReference(bookingId)

        firestore.runTransaction { transaction ->
            val booking = transaction.get(bookingRef)

            if (!booking.exists() ||
                booking.getString("ownerId") != ownerUid ||
                booking.getString("status") != BookingStatus.APPROVED.name ||
                booking.getString("moveOutRequestStatus") != MoveOutRequestStatus.PENDING.name
            ) {
                throw IllegalStateException(
                    "There is no pending move-out request you can approve."
                )
            }

            val requestedDate = booking.getString("requestedMoveOutDate").orEmpty()
            val date = parseDate(requestedDate, "requested move-out date")
            val availableFrom = date.plusDays(1).toString()
            val availableAt = timestampForAvailability(date.plusDays(1))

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

    suspend fun rejectMoveOutRequest(bookingId: String) {
        val ownerUid = verifyOwner()
        val bookingRef = bookingReference(bookingId)

        firestore.runTransaction { transaction ->
            val booking = transaction.get(bookingRef)

            if (!booking.exists() ||
                booking.getString("ownerId") != ownerUid ||
                booking.getString("moveOutRequestStatus") != MoveOutRequestStatus.PENDING.name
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

            if (bed.exists() && bed.getString("activeBookingId") == bookingId) {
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

    // STUDENT: REQUEST EXTENSION

    suspend fun requestExtension(
        bookingId: String,
        additionalDays: Int
    ) {
        require(additionalDays in 1..365) {
            "Choose an extension between 1 and 365 days."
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
                booking.getString("moveOutRequestStatus") != MoveOutRequestStatus.APPROVED.name
            ) {
                throw IllegalStateException(
                    "An approved move-out date is required before requesting an extension."
                )
            }

            if (booking.getString("actualVacatedDate").orEmpty().isNotBlank()) {
                throw IllegalStateException("This bed has already been released.")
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
            val proposedDate = currentDate.plusDays(additionalDays.toLong())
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

    // OWNER: APPROVE / REJECT EXTENSION

    suspend fun approveExtensionRequest(bookingId: String) {
        val ownerUid = verifyOwner()
        val bookingRef = bookingReference(bookingId)

        firestore.runTransaction { transaction ->
            val booking = transaction.get(bookingRef)

            if (!booking.exists() ||
                booking.getString("ownerId") != ownerUid ||
                booking.getString("status") != BookingStatus.APPROVED.name ||
                booking.getString("moveOutRequestStatus") != MoveOutRequestStatus.APPROVED.name ||
                booking.getString("extensionRequestStatus") != ExtensionRequestStatus.PENDING.name
            ) {
                throw IllegalStateException(
                    "There is no pending extension request you can approve."
                )
            }

            if (booking.getString("actualVacatedDate").orEmpty().isNotBlank()) {
                throw IllegalStateException("The bed has already been released.")
            }

            val proposedDate =
                booking.getString("requestedExtensionMoveOutDate").orEmpty()
            val newMoveOutDate = parseDate(proposedDate, "extension date")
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
            val availableAt = timestampForAvailability(newMoveOutDate.plusDays(1))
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

    suspend fun rejectExtensionRequest(bookingId: String) {
        val ownerUid = verifyOwner()
        val bookingRef = bookingReference(bookingId)

        firestore.runTransaction { transaction ->
            val booking = transaction.get(bookingRef)

            if (!booking.exists() ||
                booking.getString("ownerId") != ownerUid ||
                booking.getString("extensionRequestStatus") != ExtensionRequestStatus.PENDING.name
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

    // OWNER: CONFIRM ACTUAL VACANCY / EARLY VACANCY

    suspend fun confirmStudentVacated(
        bookingId: String,
        actualVacatedDate: String
    ) {
        val ownerUid = verifyOwner()
        val vacatedDate = parseDate(actualVacatedDate, "vacancy date")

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
                throw IllegalStateException("Vacancy has already been confirmed.")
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
            val availableAt = timestampForAvailability(vacatedDate.plusDays(1))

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

    // STUDENT: INQUIRE ABOUT AN OCCUPIED BED

    suspend fun submitBedInquiry(
        propertyId: String,
        roomId: String,
        bedId: String,
        requestedMoveInDate: String,
        message: String
    ): String {
        val studentUid = verifyStudent()
        val moveIn = parseDate(requestedMoveInDate, "preferred move-in date")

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

        val propertyRef = firestore.collection("properties").document(propertyId)
        val roomRef = propertyRef.collection("rooms").document(roomId)
        val bedRef = bedReference(propertyId, roomId, bedId)
        val inquiryRef = firestore.collection("bedInquiries").document()

        return firestore.runTransaction { transaction ->
            val property = transaction.get(propertyRef)
            val room = transaction.get(roomRef)
            val bed = transaction.get(bedRef)

            if (!property.exists() || !room.exists() || !bed.exists()) {
                throw IllegalStateException("Property, room or bed was not found.")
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

    // OWNER: OBSERVE INQUIRIES FOR ONE BED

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

    // OWNER: UPDATE INQUIRY STATUS / REPLY

    // OWNER: OBSERVE ALL INQUIRIES FOR THE SIGNED-IN OWNER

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

        awaitClose {
            registration.remove()
        }
    }

    suspend fun updateBedInquiry(
        inquiryId: String,
        status: BedInquiryStatus,
        ownerReply: String
    ) {
        val ownerUid = verifyOwner()
        val inquiryRef = firestore.collection("bedInquiries").document(inquiryId)

        firestore.runTransaction { transaction ->
            val inquiry = transaction.get(inquiryRef)

            if (!inquiry.exists() ||
                inquiry.getString("ownerId") != ownerUid
            ) {
                throw IllegalStateException("You cannot manage this inquiry.")
            }

            val propertyId = inquiry.getString("propertyId").orEmpty()
            val roomId = inquiry.getString("roomId").orEmpty()
            val bedId = inquiry.getString("bedId").orEmpty()

            if (propertyId.isBlank() || roomId.isBlank() || bedId.isBlank()) {
                throw IllegalStateException("This inquiry has invalid bed details.")
            }

            val propertyRef = firestore.collection("properties").document(propertyId)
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

            val currentStatus = inquiry.getString("status")
                ?: BedInquiryStatus.PENDING.name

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

    // STUDENT: CANCEL PENDING BOOKING

    suspend fun cancelBooking(bookingId: String) {
        val studentUid = verifyStudent()
        val bookingRef = bookingReference(bookingId)

        firestore.runTransaction { transaction ->
            val booking = transaction.get(bookingRef)

            if (!booking.exists() ||
                booking.getString("studentId") != studentUid ||
                booking.getString("status") != BookingStatus.PENDING.name
            ) {
                throw IllegalStateException(
                    "Only your pending booking can be cancelled."
                )
            }

            val bedRef = bedReference(
                booking.getString("propertyId").orEmpty(),
                booking.getString("roomId").orEmpty(),
                booking.getString("bedId").orEmpty()
            )
            val bed = transaction.get(bedRef)

            if (!bed.exists() ||
                bed.getString("status") != "LOCKED" ||
                bed.getString("activeBookingId") != bookingId ||
                bed.getString("lockedByStudentId") != studentUid
            ) {
                throw IllegalStateException(
                    "This bed is no longer locked for your booking."
                )
            }

            val now = Timestamp.now()

            transaction.update(
                bookingRef,
                mapOf(
                    "status" to BookingStatus.CANCELLED.name,
                    "updatedAt" to now
                )
            )
            transaction.update(
                bedRef,
                mapOf(
                    "status" to "AVAILABLE",
                    "activeBookingId" to FieldValue.delete(),
                    "lockedByStudentId" to FieldValue.delete(),
                    "expectedAvailableDate" to "",
                    "expectedAvailableAt" to null,
                    "updatedAt" to now
                )
            )
            true
        }.await()
    }
}