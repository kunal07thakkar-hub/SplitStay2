
package com.splitstay.app.property.data

import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await

class PropertyRepository(
    private val firestore: FirebaseFirestore,
    private val firebaseAuth: FirebaseAuth
) {
    private val propertiesCollection
        get() = firestore.collection("properties")

    suspend fun addProperty(draft: PropertyDraft) {
        val user = firebaseAuth.currentUser
            ?: throw IllegalStateException("Please sign in again.")

        user.reload().await()
        // Firestore rules read email_verified from the ID token, not the
        // locally refreshed FirebaseUser object. Force a token refresh before
        // property writes so a recently verified owner is not denied by a
        // stale email_verified claim.
        user.getIdToken(true).await()

        if (!user.isEmailVerified) {
            throw IllegalStateException(
                "Please verify your email before adding a property."
            )
        }

        val profileSnapshot = firestore.collection("users")
            .document(user.uid)
            .get()
            .await()

        val role = profileSnapshot.getString("role")
        val accountStatus = profileSnapshot.getString("accountStatus")

        if (role != "OWNER" || accountStatus != "APPROVED") {
            throw IllegalStateException(
                "Only approved property-owner accounts can add properties."
            )
        }

        val propertyDocument = propertiesCollection.document()

        val propertyData = hashMapOf(
            "ownerUid" to user.uid,
            "propertyName" to draft.propertyName,
            "propertyType" to draft.propertyType,
            "genderPreference" to draft.genderPreference,
            "address" to draft.address,
            "city" to draft.city,
            "pincode" to draft.pincode,
            "description" to draft.description,
            "monthlyRent" to draft.monthlyRent,
            "coverImageUrl" to draft.coverImageUrl,
            "amenities" to draft.amenities,
            "latitude" to draft.latitude,
            "longitude" to draft.longitude,
            "createdAt" to
                    com.google.firebase.firestore.FieldValue.serverTimestamp()
        )

        propertyDocument.set(propertyData).await()
    }

    suspend fun updateProperty(propertyId: String, draft: PropertyDraft) {
        val user = firebaseAuth.currentUser
            ?: throw IllegalStateException("Please sign in again.")

        user.reload().await()
        // Keep the Firestore email_verified claim in sync with Firebase Auth.
        user.getIdToken(true).await()
        if (!user.isEmailVerified) {
            throw IllegalStateException("Please verify your email before editing a property.")
        }

        val profile = firestore.collection("users").document(user.uid).get().await()
        if (profile.getString("role") != "OWNER" ||
            profile.getString("accountStatus") != "APPROVED"
        ) {
            throw IllegalStateException("Only approved property owners can edit properties.")
        }

        val property = propertiesCollection.document(propertyId).get().await()
        if (!property.exists() || property.getString("ownerUid") != user.uid) {
            throw IllegalStateException("This property does not belong to your account.")
        }

        propertiesCollection.document(propertyId).update(
            mapOf(
                "propertyName" to draft.propertyName,
                "propertyType" to draft.propertyType,
                "genderPreference" to draft.genderPreference,
                "address" to draft.address,
                "city" to draft.city,
                "pincode" to draft.pincode,
                "description" to draft.description,
                "monthlyRent" to draft.monthlyRent,
                "coverImageUrl" to draft.coverImageUrl,
                "amenities" to draft.amenities,
                "latitude" to draft.latitude,
                "longitude" to draft.longitude
            )
        ).await()
    }

    // Existing owner-only property listener.
    fun observeOwnerProperties(): Flow<List<PropertyListing>> = callbackFlow {
        val user = firebaseAuth.currentUser

        if (user == null) {
            close(IllegalStateException("Please sign in again."))
            return@callbackFlow
        }

        val registration: ListenerRegistration =
            propertiesCollection
                .whereEqualTo("ownerUid", user.uid)
                .addSnapshotListener { snapshot, error ->

                    if (error != null) {
                        close(error)
                        return@addSnapshotListener
                    }

                    val listings = snapshot?.documents
                        ?.mapNotNull { document ->
                            document.toObject(PropertyListing::class.java)
                                ?.copy(id = document.id)
                        }
                        ?.sortedByDescending {
                            it.createdAt?.toDate()?.time ?: 0L
                        }
                        .orEmpty()

                    trySend(listings)
                }

        awaitClose {
            registration.remove()
        }
    }

    // New student-facing realtime property listener.
    fun observeStudentProperties(): Flow<List<PropertyListing>> = callbackFlow {
        val user = firebaseAuth.currentUser

        if (user == null) {
            close(IllegalStateException("Please sign in again."))
            return@callbackFlow
        }

        try {
            user.reload().await()
            user.getIdToken(true).await()

            if (!user.isEmailVerified) {
                close(
                    IllegalStateException(
                        "Please verify your email to explore properties."
                    )
                )
                return@callbackFlow
            }
        } catch (exception: Exception) {
            close(exception)
            return@callbackFlow
        }

        val registration: ListenerRegistration =
            propertiesCollection
                .addSnapshotListener { snapshot, error ->

                    if (error != null) {
                        close(error)
                        return@addSnapshotListener
                    }

                    val listings = snapshot?.documents
                        ?.mapNotNull { document ->
                            document.toObject(PropertyListing::class.java)
                                ?.copy(id = document.id)
                        }
                        ?.sortedByDescending {
                            it.createdAt?.toDate()?.time ?: 0L
                        }
                        .orEmpty()

                    trySend(listings)
                }

        awaitClose {
            registration.remove()
        }
    }
}
