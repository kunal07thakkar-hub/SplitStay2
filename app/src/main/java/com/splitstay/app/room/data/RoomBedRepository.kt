
package com.splitstay.app.room.data

import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import java.time.LocalDate

class RoomBedRepository(
    private val firestore: FirebaseFirestore,
    private val auth: FirebaseAuth
) {

    /**
     * Loads the owner's aggregate bed counts across all owned properties.
     * Only AVAILABLE and OCCUPIED are shown as dashboard KPIs; locked and
     * notice beds are intentionally excluded from both totals.
     */
    suspend fun getOwnerDashboardBedCounts(propertyIds: List<String>): Pair<Int, Int> {
        var available = 0
        var occupied = 0
        propertyIds.distinct().forEach { propertyId ->
            val ownerUid = verifyOwner(propertyId)
            val rooms = roomsCollection(propertyId)
                .whereEqualTo("ownerUid", ownerUid)
                .get()
                .await()
            rooms.documents.forEach { room ->
                val beds = bedsCollection(propertyId, room.id)
                    .whereEqualTo("ownerUid", ownerUid)
                    .get()
                    .await()
                beds.documents.forEach { bed ->
                    when (bed.getString("status")) {
                        BedStatus.AVAILABLE.name -> available++
                        BedStatus.OCCUPIED.name -> occupied++
                    }
                }
            }
        }
        return available to occupied
    }

    private suspend fun verifyOwner(propertyId: String): String {
        val user = auth.currentUser
            ?: throw IllegalStateException("Please sign in again.")

        user.reload().await()
        user.getIdToken(true).await()

        if (!user.isEmailVerified) {
            throw IllegalStateException("Please verify your email.")
        }

        val uid = user.uid

        val profile = firestore.collection("users")
            .document(uid)
            .get()
            .await()

        if (profile.getString("role") != "OWNER" ||
            profile.getString("accountStatus") != "APPROVED"
        ) {
            throw IllegalStateException(
                "Only approved owners can manage rooms."
            )
        }

        val property = firestore.collection("properties")
            .document(propertyId)
            .get()
            .await()

        if (!property.exists() ||
            property.getString("ownerUid") != uid
        ) {
            throw IllegalStateException(
                "You do not own this property."
            )
        }

        return uid
    }

    private suspend fun verifyStudent(propertyId: String): String {
        val user = auth.currentUser
            ?: throw IllegalStateException("Please sign in again.")

        user.reload().await()
        user.getIdToken(true).await()

        if (!user.isEmailVerified) {
            throw IllegalStateException("Please verify your email.")
        }

        val uid = user.uid

        val profile = firestore.collection("users")
            .document(uid)
            .get()
            .await()

        if (profile.getString("role") != "STUDENT" ||
            profile.getString("accountStatus") != "ACTIVE"
        ) {
            throw IllegalStateException(
                "An active student account is required to view availability."
            )
        }

        val property = firestore.collection("properties")
            .document(propertyId)
            .get()
            .await()

        val ownerUid = property.getString("ownerUid")
            ?: throw IllegalStateException("Property not found.")

        return ownerUid
    }

    private fun safeDocumentId(number: String): String =
        number.trim()
            .uppercase()
            .replace(Regex("[^A-Z0-9_-]"), "_")

    private fun roomsCollection(propertyId: String) =
        firestore.collection("properties")
            .document(propertyId)
            .collection("rooms")

    private fun bedsCollection(
        propertyId: String,
        roomId: String
    ) =
        roomsCollection(propertyId)
            .document(roomId)
            .collection("beds")

    /**
     * Backfill the counter for rooms created before bedCount was introduced.
     * Bed creation/deletion refuses to proceed until this migration completes,
     * so the query result cannot race with another app-managed bed mutation.
     */
    private suspend fun ensureRoomBedCount(
        propertyId: String,
        roomId: String,
        ownerUid: String
    ) {
        val roomRef = roomsCollection(propertyId).document(roomId)
        val room = roomRef.get().await()
        if (!room.exists() || room.getString("ownerUid") != ownerUid) {
            throw IllegalStateException("Room not found or not owned by you.")
        }

        val hasCounter = room.getLong("bedCount") != null &&
            room.get("lastBedMutation") is Map<*, *>
        if (hasCounter) return

        // Count every document in the owned room, including legacy records
        // that may be missing ownerUid. Never migrate an incomplete count.
        val existingBeds = bedsCollection(propertyId, roomId)
            .get()
            .await()
        val count = existingBeds.size()

        firestore.runTransaction { transaction ->
            val current = transaction.get(roomRef)
            if (!current.exists() || current.getString("ownerUid") != ownerUid) {
                throw IllegalStateException("Room not found or not owned by you.")
            }
            val currentHasCounter = current.getLong("bedCount") != null &&
                current.get("lastBedMutation") is Map<*, *>
            if (!currentHasCounter) {
                transaction.update(
                    roomRef,
                    mapOf(
                        "bedCount" to count,
                        "lastBedMutation" to mapOf("type" to "NONE", "bedId" to ""),
                        "updatedAt" to Timestamp.now()
                    )
                )
            }
        }.await()
    }

    /*
     * LAZY BED RELEASE
     *
     * The bed becomes available on the day after the approved
     * or confirmed move-out date.
     *
     * This runs when the owner or student opens the relevant
     * bed list. No scheduled Cloud Function is required.
     *
     * Both the booking and bed availability timestamps are checked.
     */

    private suspend fun releaseDueBeds(
        propertyId: String,
        roomId: String,
        ownerUid: String
    ) {
        val now = Timestamp.now()

        val beds = bedsCollection(propertyId, roomId)
            .whereEqualTo("ownerUid", ownerUid)
            .whereEqualTo("status", BedStatus.OCCUPIED.name)
            .get()
            .await()

        for (bedDocument in beds.documents) {
            val expectedAvailableAt =
                bedDocument.getTimestamp("expectedAvailableAt")

            val expectedAvailableDate =
                bedDocument.getString("expectedAvailableDate").orEmpty()

            if (expectedAvailableAt == null) continue
            if (expectedAvailableAt > now) continue
            if (expectedAvailableDate.isBlank()) continue

            val bedRef = bedDocument.reference

            runCatching {
                firestore.runTransaction { transaction ->

                    val currentBed = transaction.get(bedRef)

                    if (!currentBed.exists() ||
                        currentBed.getString("status") !=
                        BedStatus.OCCUPIED.name
                    ) {
                        return@runTransaction false
                    }

                    val activeBookingId =
                        currentBed.getString("activeBookingId").orEmpty()

                    if (activeBookingId.isBlank()) {
                        return@runTransaction false
                    }

                    val currentExpectedAt =
                        currentBed.getTimestamp("expectedAvailableAt")
                            ?: return@runTransaction false

                    val currentExpectedDate =
                        currentBed.getString("expectedAvailableDate")
                            .orEmpty()

                    if (currentExpectedAt > Timestamp.now() ||
                        currentExpectedDate.isBlank()
                    ) {
                        return@runTransaction false
                    }

                    val bookingRef = firestore.collection("bookings")
                        .document(activeBookingId)

                    val booking = transaction.get(bookingRef)

                    if (!booking.exists()) {
                        return@runTransaction false
                    }

                    val bookingStatus =
                        booking.getString("status").orEmpty()

                    val bookingAvailableAt =
                        booking.getTimestamp("bedAvailableAt")
                            ?: return@runTransaction false

                    val bookingAvailableDate =
                        booking.getString("bedAvailableFrom").orEmpty()

                    val eligibleBooking =
                        bookingStatus == "APPROVED" ||
                                bookingStatus == "COMPLETED"

                    if (!eligibleBooking ||
                        bookingAvailableAt > Timestamp.now() ||
                        bookingAvailableDate.isBlank() ||
                        bookingAvailableAt != currentExpectedAt ||
                        booking.getString("propertyId") != propertyId ||
                        booking.getString("roomId") != roomId ||
                        booking.getString("bedId") != bedDocument.id ||
                        booking.getString("ownerId") != ownerUid
                    ) {
                        return@runTransaction false
                    }

                    val bookingStudentId =
                        booking.getString("studentId").orEmpty()

                    if (bookingStudentId.isBlank()) {
                        return@runTransaction false
                    }

                    val completedAt = Timestamp.now()

                    transaction.update(
                        bedRef,
                        mapOf(
                            "status" to BedStatus.AVAILABLE.name,
                            "activeBookingId" to FieldValue.delete(),
                            "lockedByStudentId" to FieldValue.delete(),
                            "expectedAvailableDate" to "",
                            "expectedAvailableAt" to null,
                            "updatedAt" to completedAt
                        )
                    )

                    if (bookingStatus != "COMPLETED") {
                        transaction.update(
                            bookingRef,
                            mapOf(
                                "status" to "COMPLETED",
                                "updatedAt" to completedAt
                            )
                        )
                    }

                    true
                }.await()
            }
        }
    }

    private fun mapRoom(
        doc: com.google.firebase.firestore.DocumentSnapshot
    ): Room =
        Room(
            id = doc.id,
            ownerUid = doc.getString("ownerUid").orEmpty(),
            roomNumber = doc.getString("roomNumber").orEmpty(),
            floor = doc.getString("floor").orEmpty(),
            roomType = doc.getString("roomType").orEmpty(),
            capacity = (doc.getLong("capacity") ?: 1L).toInt(),
            description = doc.getString("description").orEmpty(),
            bedCount = (doc.getLong("bedCount") ?: 0L).toInt()
        )

    private fun mapBed(
        doc: com.google.firebase.firestore.DocumentSnapshot
    ): Bed =
        Bed(
            id = doc.id,
            ownerUid = doc.getString("ownerUid").orEmpty(),
            bedNumber = doc.getString("bedNumber").orEmpty(),
            status = doc.getString("status")
                ?: BedStatus.AVAILABLE.name,
            monthlyRent = doc.getDouble("monthlyRent") ?: 0.0,
            expectedAvailableDate =
                doc.getString("expectedAvailableDate").orEmpty(),
            expectedAvailableAt =
                doc.getTimestamp("expectedAvailableAt"),
            activeBookingId =
                doc.getString("activeBookingId").orEmpty(),
            lockedByStudentId =
                doc.getString("lockedByStudentId").orEmpty()
        )

    // ---------------------------------------------------------
    // OWNER: OBSERVE ROOMS
    // ---------------------------------------------------------

    fun observeRooms(
        propertyId: String
    ): Flow<List<Room>> = callbackFlow {

        var registration: ListenerRegistration? = null

        try {
            val ownerUid = verifyOwner(propertyId)

            registration = roomsCollection(propertyId)
                .whereEqualTo("ownerUid", ownerUid)
                .addSnapshotListener { snapshot, error ->

                    if (error != null) {
                        close(error)
                        return@addSnapshotListener
                    }

                    val rooms = snapshot?.documents.orEmpty()
                        .map(::mapRoom)
                        .sortedBy { it.roomNumber }

                    trySend(rooms)
                }

        } catch (e: Exception) {
            close(e)
        }

        awaitClose {
            registration?.remove()
        }
    }

    // ---------------------------------------------------------
    // OWNER: OBSERVE BEDS
    // ---------------------------------------------------------

    fun observeBeds(
        propertyId: String,
        roomId: String
    ): Flow<List<Bed>> = callbackFlow {

        var registration: ListenerRegistration? = null

        try {
            val ownerUid = verifyOwner(propertyId)

            releaseDueBeds(
                propertyId = propertyId,
                roomId = roomId,
                ownerUid = ownerUid
            )

            registration = bedsCollection(propertyId, roomId)
                .whereEqualTo("ownerUid", ownerUid)
                .addSnapshotListener { snapshot, error ->

                    if (error != null) {
                        close(error)
                        return@addSnapshotListener
                    }

                    val beds = snapshot?.documents.orEmpty()
                        .map(::mapBed)
                        .sortedBy { it.bedNumber }

                    trySend(beds)
                }

        } catch (e: Exception) {
            close(e)
        }

        awaitClose {
            registration?.remove()
        }
    }

    // ---------------------------------------------------------
    // STUDENT: OBSERVE ROOMS
    // ---------------------------------------------------------

    fun observeStudentRooms(
        propertyId: String
    ): Flow<List<Room>> = callbackFlow {

        var registration: ListenerRegistration? = null

        try {
            val ownerUid = verifyStudent(propertyId)

            registration = roomsCollection(propertyId)
                .whereEqualTo("ownerUid", ownerUid)
                .addSnapshotListener { snapshot, error ->

                    if (error != null) {
                        close(error)
                        return@addSnapshotListener
                    }

                    val rooms = snapshot?.documents.orEmpty()
                        .map(::mapRoom)
                        .sortedBy { it.roomNumber }

                    trySend(rooms)
                }

        } catch (e: Exception) {
            close(e)
        }

        awaitClose {
            registration?.remove()
        }
    }

    // ---------------------------------------------------------
    // STUDENT: OBSERVE BEDS
    // ---------------------------------------------------------

    fun observeStudentBeds(
        propertyId: String,
        roomId: String
    ): Flow<List<Bed>> = callbackFlow {

        var registration: ListenerRegistration? = null

        try {
            val ownerUid = verifyStudent(propertyId)

            releaseDueBeds(
                propertyId = propertyId,
                roomId = roomId,
                ownerUid = ownerUid
            )

            registration = bedsCollection(propertyId, roomId)
                .whereEqualTo("ownerUid", ownerUid)
                .addSnapshotListener { snapshot, error ->

                    if (error != null) {
                        close(error)
                        return@addSnapshotListener
                    }

                    val beds = snapshot?.documents.orEmpty()
                        .map(::mapBed)
                        .sortedBy { it.bedNumber }

                    trySend(beds)
                }

        } catch (e: Exception) {
            close(e)
        }

        awaitClose {
            registration?.remove()
        }
    }

    // ---------------------------------------------------------
    // OWNER: ADD ROOM
    // ---------------------------------------------------------

    suspend fun addRoom(
        propertyId: String,
        draft: RoomDraft
    ) {
        val uid = verifyOwner(propertyId)

        val roomId = safeDocumentId(draft.roomNumber)

        require(roomId.isNotBlank()) {
            "Enter a valid room number."
        }

        require(draft.capacity > 0) {
            "Room capacity must be at least 1."
        }

        val roomRef = roomsCollection(propertyId)
            .document(roomId)

        firestore.runTransaction { transaction ->

            val existing = transaction.get(roomRef)

            if (existing.exists()) {
                throw IllegalStateException(
                    "This room number already exists."
                )
            }

            val now = Timestamp.now()

            transaction.set(
                roomRef,
                mapOf(
                    "ownerUid" to uid,
                    "roomNumber" to draft.roomNumber.trim(),
                    "floor" to draft.floor.trim(),
                    "roomType" to draft.roomType.trim(),
                    "capacity" to draft.capacity,
                    "description" to draft.description.trim(),
                    "bedCount" to 0,
                    "lastBedMutation" to mapOf("type" to "NONE", "bedId" to ""),
                    "createdAt" to now,
                    "updatedAt" to now
                )
            )
        }.await()
    }

    // ---------------------------------------------------------
    // OWNER: UPDATE ROOM
    // ---------------------------------------------------------

    suspend fun updateRoom(
        propertyId: String,
        room: Room,
        draft: RoomDraft
    ) {
        val uid = verifyOwner(propertyId)

        require(room.id.isNotBlank()) {
            "Invalid room."
        }
        ensureRoomBedCount(propertyId, room.id, uid)

        require(draft.capacity > 0) {
            "Room capacity must be at least 1."
        }

        val roomRef = roomsCollection(propertyId)
            .document(room.id)

        firestore.runTransaction { transaction ->

            val existing = transaction.get(roomRef)

            if (!existing.exists() ||
                existing.getString("ownerUid") != uid
            ) {
                throw IllegalStateException(
                    "Room not found or not owned by you."
                )
            }

            val bedCount = (existing.getLong("bedCount") ?: 0L).toInt()
            require(draft.capacity >= bedCount) {
                "Room capacity cannot be lower than its current number of beds."
            }

            transaction.update(
                roomRef,
                mapOf(
                    "floor" to draft.floor.trim(),
                    "roomType" to draft.roomType.trim(),
                    "capacity" to draft.capacity,
                    "description" to draft.description.trim(),
                    "updatedAt" to Timestamp.now()
                )
            )

            true
        }.await()
    }

    // ---------------------------------------------------------
    // OWNER: DELETE ROOM
    // ---------------------------------------------------------

    suspend fun deleteRoom(
        propertyId: String,
        roomId: String
    ) {
        val uid = verifyOwner(propertyId)
        ensureRoomBedCount(propertyId, roomId, uid)

        val roomRef = roomsCollection(propertyId).document(roomId)
        firestore.runTransaction { transaction ->
            val room = transaction.get(roomRef)
            if (!room.exists() || room.getString("ownerUid") != uid) {
                throw IllegalStateException("Room not found or not owned by you.")
            }
            val bedCount = (room.getLong("bedCount") ?: 0L).toInt()
            if (bedCount != 0) {
                throw IllegalStateException("Remove all beds from this room before deleting it.")
            }
            transaction.delete(roomRef)
            true
        }.await()
    }

    // ---------------------------------------------------------
    // OWNER: ADD BED
    // ---------------------------------------------------------

    suspend fun addBed(
        propertyId: String,
        roomId: String,
        draft: BedDraft
    ) {
        val uid = verifyOwner(propertyId)
        ensureRoomBedCount(propertyId, roomId, uid)

        val bedId = safeDocumentId(draft.bedNumber)
        require(bedId.isNotBlank()) { "Enter a valid bed number." }
        require(draft.monthlyRent >= 0) { "Rent cannot be negative." }

        val roomRef = roomsCollection(propertyId).document(roomId)
        val bedRef = bedsCollection(propertyId, roomId).document(bedId)

        firestore.runTransaction { transaction ->
            val room = transaction.get(roomRef)
            val existing = transaction.get(bedRef)
            if (!room.exists() || room.getString("ownerUid") != uid) {
                throw IllegalStateException("Room not found or not owned by you.")
            }
            if (existing.exists()) {
                throw IllegalStateException("This bed number already exists.")
            }
            val bedCount = (room.getLong("bedCount") ?: 0L).toInt()
            val capacity = (room.getLong("capacity") ?: 1L).toInt()
            if (bedCount >= capacity) {
                throw IllegalStateException("Room capacity is full. Increase room capacity before adding another bed.")
            }

            val now = Timestamp.now()
            transaction.update(
                roomRef,
                mapOf(
                    "bedCount" to bedCount + 1,
                    "lastBedMutation" to mapOf("type" to "ADD", "bedId" to bedId),
                    "updatedAt" to now
                )
            )
            transaction.set(
                bedRef,
                mapOf(
                    "ownerUid" to uid,
                    "bedNumber" to draft.bedNumber.trim(),
                    "status" to BedStatus.AVAILABLE.name,
                    "monthlyRent" to draft.monthlyRent,
                    "expectedAvailableDate" to "",
                    "expectedAvailableAt" to null,
                    "createdAt" to now,
                    "updatedAt" to now
                )
            )
            true
        }.await()
    }

    // ---------------------------------------------------------
    // OWNER: UPDATE BED STATUS
    // ---------------------------------------------------------

    suspend fun updateBedStatus(
        propertyId: String,
        roomId: String,
        bedId: String,
        status: BedStatus
    ) {
        val uid = verifyOwner(propertyId)

        if (status != BedStatus.AVAILABLE &&
            status != BedStatus.NOTICE
        ) {
            throw IllegalStateException(
                "Beds can only be manually marked Available or Notice. " +
                        "Booking status is managed by the booking system."
            )
        }

        val bedRef = bedsCollection(propertyId, roomId)
            .document(bedId)

        firestore.runTransaction { transaction ->

            val bed = transaction.get(bedRef)

            if (!bed.exists() ||
                bed.getString("ownerUid") != uid
            ) {
                throw IllegalStateException(
                    "Bed not found or not owned by you."
                )
            }

            val currentStatus =
                bed.getString("status").orEmpty()

            val activeBookingId =
                bed.getString("activeBookingId").orEmpty()

            if (currentStatus == BedStatus.LOCKED.name ||
                currentStatus == BedStatus.OCCUPIED.name ||
                activeBookingId.isNotBlank()
            ) {
                throw IllegalStateException(
                    "This bed is linked to an active booking and cannot be manually changed."
                )
            }

            transaction.update(
                bedRef,
                mapOf(
                    "status" to status.name,
                    "expectedAvailableDate" to "",
                    "expectedAvailableAt" to null,
                    "updatedAt" to Timestamp.now()
                )
            )

            true
        }.await()
    }

    // ---------------------------------------------------------
    // OWNER: DELETE BED
    // ---------------------------------------------------------

    suspend fun deleteBed(
        propertyId: String,
        roomId: String,
        bedId: String
    ) {
        val uid = verifyOwner(propertyId)
        ensureRoomBedCount(propertyId, roomId, uid)

        val roomRef = roomsCollection(propertyId).document(roomId)
        val bedRef = bedsCollection(propertyId, roomId).document(bedId)

        firestore.runTransaction { transaction ->
            val room = transaction.get(roomRef)
            val bed = transaction.get(bedRef)
            if (!room.exists() || room.getString("ownerUid") != uid || !bed.exists() || bed.getString("ownerUid") != uid) {
                throw IllegalStateException("Bed or room not found or not owned by you.")
            }
            val status = bed.getString("status").orEmpty()
            val activeBookingId = bed.getString("activeBookingId").orEmpty()
            val lockedByStudentId = bed.getString("lockedByStudentId").orEmpty()
            if (status != BedStatus.AVAILABLE.name ||
                activeBookingId.isNotBlank() ||
                lockedByStudentId.isNotBlank()
            ) {
                throw IllegalStateException("Only an available bed with no active booking can be deleted.")
            }
            val bedCount = (room.getLong("bedCount") ?: 0L).toInt()
            if (bedCount <= 0) {
                throw IllegalStateException("Room bed counter is inconsistent. Refresh the room and try again.")
            }

            val now = Timestamp.now()
            transaction.update(
                roomRef,
                mapOf(
                    "bedCount" to bedCount - 1,
                    "lastBedMutation" to mapOf("type" to "DELETE", "bedId" to bedId),
                    "updatedAt" to now
                )
            )
            transaction.delete(bedRef)
            true
        }.await()
    }
}
