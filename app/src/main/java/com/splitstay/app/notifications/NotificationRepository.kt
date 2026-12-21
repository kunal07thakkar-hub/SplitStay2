package com.splitstay.app.notifications

import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import java.security.MessageDigest

data class SplitStayNotification(
    val id: String = "",
    val title: String = "",
    val body: String = "",
    val type: String = "GENERAL",
    val route: String = "",
    val createdAt: Timestamp? = null,
    val read: Boolean = false
)

/**
 * Best-effort in-app notification to the other participant in a booking.
 * Notification delivery must never fail an already-completed booking/payment action.
 */
suspend fun createBookingNotification(
    firestore: FirebaseFirestore,
    senderUid: String,
    bookingId: String,
    title: String,
    body: String,
    type: String,
    ownerRoute: String = "OWNER_BOOKINGS",
    studentRoute: String = "STUDENT_BOOKINGS"
) {
    runCatching {
        val booking = firestore.collection("bookings").document(bookingId).get().await()
        if (!booking.exists()) return@runCatching

        val ownerUid = booking.getString("ownerId").orEmpty()
        val studentUid = booking.getString("studentId").orEmpty()
        val recipientUid = when (senderUid) {
            ownerUid -> studentUid
            studentUid -> ownerUid
            else -> ""
        }
        if (ownerUid.isBlank() || studentUid.isBlank() || recipientUid.isBlank()) {
            return@runCatching
        }

        val route = if (recipientUid == ownerUid) ownerRoute else studentRoute
        firestore.collection("users").document(recipientUid)
            .collection("notifications")
            .add(
                mapOf(
                    "senderId" to senderUid,
                    "recipientId" to recipientUid,
                    "bookingId" to bookingId,
                    "ownerId" to ownerUid,
                    "studentId" to studentUid,
                    "propertyId" to booking.getString("propertyId").orEmpty(),
                    "propertyName" to booking.getString("propertyName").orEmpty(),
                    "title" to title.take(100),
                    "body" to body.take(240),
                    "type" to type,
                    "route" to route,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "read" to false,
                    "readAt" to null
                )
            ).await()
    }
}

class NotificationRepository(
    private val firestore: FirebaseFirestore,
    private val auth: FirebaseAuth
) {
    private fun inbox() = firestore.collection("users")
        .document(auth.currentUser?.uid ?: throw IllegalStateException("Please sign in again."))
        .collection("notifications")

    fun observeNotifications(): Flow<List<SplitStayNotification>> = callbackFlow {
        val user = auth.currentUser
        if (user == null) {
            close(IllegalStateException("Please sign in again."))
            return@callbackFlow
        }
        val registration: ListenerRegistration = inbox()
            .orderBy("createdAt", com.google.firebase.firestore.Query.Direction.DESCENDING)
            .limit(100)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    close(error)
                    return@addSnapshotListener
                }
                val notifications = snapshot?.documents.orEmpty().map { document ->
                    document.toObject(SplitStayNotification::class.java)
                        ?.copy(id = document.id)
                }.filterNotNull()
                trySend(notifications)
            }
        awaitClose { registration.remove() }
    }

    suspend fun markRead(notificationId: String) {
        inbox().document(notificationId).update(
            mapOf("read" to true, "readAt" to FieldValue.serverTimestamp())
        ).await()
    }

    suspend fun markAllRead() {
        val unread = inbox().whereEqualTo("read", false).get().await()
        if (unread.isEmpty) return
        val batch = firestore.batch()
        unread.documents.forEach { document ->
            batch.update(
                document.reference,
                mapOf("read" to true, "readAt" to FieldValue.serverTimestamp())
            )
        }
        batch.commit().await()
    }
}

object FcmTokenRegistrar {
    fun register(token: String) {
        val user = FirebaseAuth.getInstance().currentUser ?: return
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(token.toByteArray())
            .joinToString("") { "%02x".format(it) }
        FirebaseFirestore.getInstance()
            .collection("users")
            .document(user.uid)
            .collection("devices")
            .document(digest)
            .set(
                mapOf(
                    "token" to token,
                    "platform" to "ANDROID",
                    "updatedAt" to FieldValue.serverTimestamp()
                ),
                com.google.firebase.firestore.SetOptions.merge()
            )
    }
}
