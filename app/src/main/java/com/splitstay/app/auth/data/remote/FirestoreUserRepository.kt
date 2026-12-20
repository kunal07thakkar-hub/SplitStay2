
package com.splitstay.app.data.remote

import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await

class FirestoreUserRepository(
    private val firestore: FirebaseFirestore = FirebaseFirestore.getInstance(),
    private val firebaseAuth: FirebaseAuth = FirebaseAuth.getInstance()
) {

    private fun userDocument(uid: String) =
        firestore.collection("users").document(uid)

    private fun publicProfileDocument(uid: String) =
        firestore.collection("publicProfiles").document(uid)

    /**
     * Creates the private user profile and the restricted public profile
     * together in one Firestore transaction.
     *
     * Private profile:
     * users/{uid}
     *
     * Public profile:
     * publicProfiles/{uid}
     *
     * The public profile never contains email or phone number.
     */
    suspend fun createUserProfile(
        uid: String,
        fullName: String,
        mobileNumber: String,
        role: String,
        propertyName: String
    ): UserProfile {

        val user = firebaseAuth.currentUser
            ?: throw IllegalStateException("Please sign in again.")

        require(user.uid == uid) {
            "Account mismatch. Please sign in again."
        }

        user.reload().await()

        val refreshedUser = firebaseAuth.currentUser
            ?: throw IllegalStateException("Please sign in again.")

        require(refreshedUser.isEmailVerified) {
            "Please verify your email before continuing."
        }

        refreshedUser.getIdToken(true).await()

        val email = refreshedUser.email
            ?: throw IllegalStateException("Email address not found.")

        val cleanName = fullName.trim()

        require(cleanName.isNotBlank()) {
            "Please enter your full name."
        }

        val normalizedRole = role.trim().uppercase()

        val status = when (normalizedRole) {
            "STUDENT" -> "ACTIVE"
            "OWNER" -> "PENDING_KYC"
            else -> throw IllegalArgumentException("Invalid account role.")
        }

        val profile = UserProfile(
            uid = uid,
            fullName = cleanName,
            email = email,
            phoneNumber = mobileNumber,
            role = normalizedRole,
            accountStatus = status,
            propertyName = propertyName
        )

        val publicProfile = mapOf(
            "uid" to uid,
            "fullName" to cleanName,
            "role" to normalizedRole
        )

        firestore.runTransaction { transaction ->

            val documentRef = userDocument(uid)
            val publicDocumentRef = publicProfileDocument(uid)

            val existingDocument = transaction.get(documentRef)
            val existingPublicDocument =
                transaction.get(publicDocumentRef)

            if (existingDocument.exists()) {
                throw IllegalStateException(
                    "A profile already exists for this account."
                )
            }

            if (existingPublicDocument.exists()) {
                throw IllegalStateException(
                    "A public profile already exists for this account."
                )
            }

            transaction.set(documentRef, profile)
            transaction.set(publicDocumentRef, publicProfile)

            null
        }.await()

        return profile
    }

    /**
     * Synchronizes the public profile for existing users.
     *
     * This is important for accounts created before the publicProfiles
     * collection was introduced.
     */
    private suspend fun syncPublicProfile(profile: UserProfile) {

        val currentUser = firebaseAuth.currentUser
            ?: throw IllegalStateException("Please sign in again.")

        require(currentUser.uid == profile.uid) {
            "Account mismatch. Please sign in again."
        }

        val cleanName = profile.fullName.trim()

        require(cleanName.isNotBlank()) {
            "Your saved profile name is missing."
        }

        val normalizedRole = profile.role.trim().uppercase()

        require(normalizedRole in listOf("STUDENT", "OWNER")) {
            "Invalid account role."
        }

        val publicProfile = mapOf(
            "uid" to profile.uid,
            "fullName" to cleanName,
            "role" to normalizedRole
        )

        publicProfileDocument(profile.uid)
            .set(publicProfile)
            .await()
    }

    /**
     * Updates only user-editable personal details. Role, account status,
     * email, and owner/property authorization fields remain server protected.
     */
    suspend fun updatePersonalDetails(
        fullName: String,
        phoneNumber: String
    ): UserProfile {
        val user = firebaseAuth.currentUser
            ?: throw IllegalStateException("Please sign in again.")
        require(user.isEmailVerified) { "Please verify your email first." }

        val cleanName = fullName.trim()
        val cleanPhone = phoneNumber.trim()
        require(cleanName.length in 2..100) { "Enter a valid full name." }
        require(cleanPhone.matches(Regex("^\\+[1-9][0-9]{7,14}$"))) {
            "Enter a valid phone number with country code, such as +91XXXXXXXXXX."
        }

        val privateRef = userDocument(user.uid)
        val publicRef = publicProfileDocument(user.uid)
        val batch = firestore.batch()
        batch.update(
            privateRef,
            mapOf(
                "fullName" to cleanName,
                "phoneNumber" to cleanPhone,
                "updatedAt" to com.google.firebase.firestore.FieldValue.serverTimestamp()
            )
        )
        batch.update(publicRef, "fullName", cleanName)
        batch.commit().await()

        val current = getUserProfile(user.uid)
            ?: throw IllegalStateException("Could not reload your profile.")
        return current
    }

    /**
     * Loads the signed-in user's private profile and ensures
     * the matching public profile exists.
     */
    suspend fun getUserProfile(uid: String): UserProfile? {

        val currentUser = firebaseAuth.currentUser
            ?: throw IllegalStateException("Please sign in again.")

        require(currentUser.uid == uid) {
            "You are not allowed to access this profile."
        }

        val snapshot = userDocument(uid).get().await()

        if (!snapshot.exists()) {
            throw IllegalStateException(
                "PROFILE_DOCUMENT_MISSING: users/$uid"
            )
        }

        val data = snapshot.data
            ?: throw IllegalStateException(
                "PROFILE_DATA_EMPTY: users/$uid"
            )

        val profile = data.toUserProfile(uid)

        // Admin accounts are provisioned manually and do not need a public
        // chat profile. Public profiles remain limited to students and owners.
        if (profile.role != "ADMIN") {
            syncPublicProfile(profile)
        }

        return profile
    }

    /**
     * Continuously observes the signed-in user's Firestore profile.
     *
     * Any owner approval, account-status change, or profile edit is
     * emitted to collectors without requiring another sign-in.
     */
    fun observeUserProfile(uid: String): Flow<UserProfile?> = callbackFlow {

        val registration = userDocument(uid)
            .addSnapshotListener { snapshot, error ->

                if (error != null) {
                    close(error)
                    return@addSnapshotListener
                }

                if (snapshot == null || !snapshot.exists()) {
                    trySend(null)
                    return@addSnapshotListener
                }

                val profile = snapshot.data?.toUserProfile(uid)
                trySend(profile)
            }

        awaitClose {
            registration.remove()
        }
    }

    private fun Map<String, Any?>.toUserProfile(
        documentUid: String
    ): UserProfile {

        return UserProfile(
            uid = this["uid"] as? String ?: documentUid,
            fullName = this["fullName"] as? String ?: "",
            email = this["email"] as? String ?: "",
            phoneNumber = this["phoneNumber"] as? String ?: "",
            role = this["role"] as? String ?: "",
            accountStatus = this["accountStatus"] as? String ?: "",
            propertyName = this["propertyName"] as? String ?: ""
        )
    }
}
