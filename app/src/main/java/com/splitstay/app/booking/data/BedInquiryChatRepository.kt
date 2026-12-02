
package com.splitstay.app.booking.data

import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await

class BedInquiryChatRepository(
    private val firestore: FirebaseFirestore = FirebaseFirestore.getInstance(),
    private val auth: FirebaseAuth = FirebaseAuth.getInstance()
) {

    private fun currentUid(): String =
        auth.currentUser?.uid
            ?: throw IllegalStateException("Please sign in again.")

    private fun inquiryReference(inquiryId: String) =
        firestore.collection("bedInquiries").document(inquiryId)

    private fun messagesReference(inquiryId: String) =
        inquiryReference(inquiryId).collection("messages")

    fun observeMessages(
        inquiryId: String
    ): Flow<List<BedInquiryChatMessage>> = callbackFlow {

        if (inquiryId.isBlank()) {
            close(IllegalArgumentException("Invalid inquiry."))
            return@callbackFlow
        }

        val uid = try {
            currentUid()
        } catch (error: Exception) {
            close(error)
            return@callbackFlow
        }

        var registration: ListenerRegistration? = null

        val inquiryRegistration = inquiryReference(inquiryId)
            .addSnapshotListener { inquirySnapshot, inquiryError ->

                if (inquiryError != null) {
                    close(inquiryError)
                    return@addSnapshotListener
                }

                if (inquirySnapshot == null || !inquirySnapshot.exists()) {
                    close(IllegalStateException("This inquiry no longer exists."))
                    return@addSnapshotListener
                }

                val studentId =
                    inquirySnapshot.getString("studentId").orEmpty()

                val ownerId =
                    inquirySnapshot.getString("ownerId").orEmpty()

                if (uid != studentId && uid != ownerId) {
                    close(
                        IllegalStateException(
                            "You are not allowed to access this conversation."
                        )
                    )
                    return@addSnapshotListener
                }

                if (registration == null) {
                    registration = messagesReference(inquiryId)
                        .orderBy("createdAt")
                        .addSnapshotListener { snapshot, error ->

                            if (error != null) {
                                close(error)
                                return@addSnapshotListener
                            }

                            val messages = snapshot?.documents.orEmpty()
                                .map { document ->
                                    BedInquiryChatMessage(
                                        id = document.id,
                                        inquiryId = inquiryId,
                                        senderId = document
                                            .getString("senderId")
                                            .orEmpty(),
                                        senderRole = document
                                            .getString("senderRole")
                                            ?: BedInquirySenderRole.STUDENT.name,
                                        text = document
                                            .getString("text")
                                            .orEmpty(),
                                        createdAt = document
                                            .getTimestamp("createdAt")
                                    )
                                }
                                .filter {
                                    it.senderId.isNotBlank() &&
                                            it.text.isNotBlank()
                                }

                            trySend(messages)
                        }
                }
            }

        awaitClose {
            registration?.remove()
            inquiryRegistration.remove()
        }
    }

    suspend fun sendMessage(
        inquiryId: String,
        messageText: String
    ) {
        val uid = currentUid()
        val text = messageText.trim()

        require(inquiryId.isNotBlank()) {
            "Invalid inquiry."
        }

        require(text.isNotBlank()) {
            "Please enter a message."
        }

        require(text.length <= 2000) {
            "Message cannot be longer than 2000 characters."
        }

        val inquiry = inquiryReference(inquiryId)
            .get()
            .await()

        if (!inquiry.exists()) {
            throw IllegalStateException("This inquiry no longer exists.")
        }

        val studentId = inquiry.getString("studentId").orEmpty()
        val ownerId = inquiry.getString("ownerId").orEmpty()

        val senderRole = when (uid) {
            studentId -> BedInquirySenderRole.STUDENT.name
            ownerId -> BedInquirySenderRole.OWNER.name
            else -> throw IllegalStateException(
                "You are not allowed to message in this inquiry."
            )
        }

        val messageReference = messagesReference(inquiryId).document()

        messageReference.set(
            mapOf(
                "inquiryId" to inquiryId,
                "senderId" to uid,
                "senderRole" to senderRole,
                "text" to text,
                "createdAt" to FieldValue.serverTimestamp()
            )
        ).await()
    }
}
