
package com.splitstay.app.booking.data

import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

class StudentBedInquiryRepository(
    private val firestore: FirebaseFirestore = FirebaseFirestore.getInstance(),
    private val auth: FirebaseAuth = FirebaseAuth.getInstance()
) {
    fun observeStudentBedInquiries(): Flow<List<BedInquiry>> = callbackFlow {
        val studentId = auth.currentUser?.uid

        if (studentId.isNullOrBlank()) {
            close(IllegalStateException("Please sign in again."))
            return@callbackFlow
        }

        val registration: ListenerRegistration =
            firestore.collection("bedInquiries")
                .whereEqualTo("studentId", studentId)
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
                            requestedMoveInDate = doc.getString("requestedMoveInDate").orEmpty(),
                            expectedAvailableDate = doc.getString("expectedAvailableDate").orEmpty(),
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
}
