package com.splitstay.app.kyc.data

import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await

class KycRepository(
    private val firestore: FirebaseFirestore = FirebaseFirestore.getInstance(),
    private val auth: FirebaseAuth = FirebaseAuth.getInstance()
) {
    val currentUid: String?
        get() = auth.currentUser?.uid

    private fun applicationRef(uid: String) =
        firestore.collection("ownerApplications").document(uid)

    private fun userRef(uid: String) =
        firestore.collection("users").document(uid)

    fun observeMyApplication(): Flow<KycApplication?> = callbackFlow {
        val uid = auth.currentUser?.uid
        if (uid == null) {
            trySend(null)
            close()
            return@callbackFlow
        }

        val registration = applicationRef(uid).addSnapshotListener { snapshot, error ->
            if (error != null) {
                close(error)
            } else {
                trySend(snapshot?.takeIf { it.exists() }?.toKycApplication())
            }
        }
        awaitClose { registration.remove() }
    }

    fun observePendingApplications(): Flow<List<KycApplication>> = callbackFlow {
        val registration = firestore.collection("ownerApplications")
            .whereEqualTo("status", "PENDING_REVIEW")
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    close(error)
                } else {
                    trySend(snapshot?.documents.orEmpty().map { it.toKycApplication() })
                }
            }
        awaitClose { registration.remove() }
    }

    suspend fun submit(application: KycApplication): KycApplication {
        val user = auth.currentUser ?: error("Please sign in again.")
        user.reload().await()
        val currentUser = auth.currentUser ?: error("Please sign in again.")
        check(currentUser.isEmailVerified) { "Verify your email before submitting KYC." }
        currentUser.getIdToken(true).await()

        val uid = currentUser.uid
        val profileSnapshot = userRef(uid).get().await()
        check(profileSnapshot.getString("role") == "OWNER") {
            "This account is not registered as an owner."
        }
        check(profileSnapshot.getString("accountStatus") == "PENDING_KYC") {
            "Your owner application has already been submitted or reviewed."
        }

        val email = currentUser.email ?: error("Your verified email was not found.")
        val phoneNumber = profileSnapshot.getString("phoneNumber").orEmpty()
        check(phoneNumber.length in 10..16) {
            "Your registered mobile number is missing. Please contact support."
        }

        val now = FieldValue.serverTimestamp()
        val data = hashMapOf<String, Any?>(
            "ownerId" to uid,
            "ownerName" to application.ownerName.trim(),
            "email" to email,
            "phoneNumber" to phoneNumber,
            "propertyName" to application.propertyName.trim(),
            "propertyType" to application.propertyType,
            "propertyAddress" to application.propertyAddress.trim(),
            "city" to application.city.trim(),
            "pincode" to application.pincode,
            "identityType" to application.identityType,
            "identityDocumentSelected" to application.documentSelected,
            "propertyPhotoCount" to application.propertyPhotoCount,
            "status" to "PENDING_REVIEW",
            "rejectionReason" to "",
            "submittedAt" to now,
            "updatedAt" to now
        )

        val batch = firestore.batch()
        batch.set(applicationRef(uid), data)
        batch.update(userRef(uid), "accountStatus", "PENDING_APPROVAL")
        batch.commit().await()

        return application.copy(
            ownerId = uid,
            email = email,
            phoneNumber = phoneNumber,
            status = "PENDING_REVIEW",
            rejectionReason = ""
        )
    }

    suspend fun review(ownerId: String, approved: Boolean, reason: String = "") {
        val admin = auth.currentUser ?: error("Please sign in again.")
        val applicationSnapshot = applicationRef(ownerId).get().await()
        check(applicationSnapshot.exists()) { "This application no longer exists." }
        check(applicationSnapshot.getString("status") == "PENDING_REVIEW") {
            "This application has already been reviewed."
        }

        val nextStatus = if (approved) "APPROVED" else "REJECTED"
        val cleanReason = reason.trim()
        if (!approved) {
            require(cleanReason.length in 3..300) {
                "Enter a rejection reason between 3 and 300 characters."
            }
        }

        val now = FieldValue.serverTimestamp()
        val batch = firestore.batch()
        batch.update(
            applicationRef(ownerId),
            mapOf(
                "status" to nextStatus,
                "rejectionReason" to if (approved) "" else cleanReason,
                "reviewedAt" to now,
                "reviewedBy" to admin.uid,
                "updatedAt" to now
            )
        )
        batch.update(userRef(ownerId), "accountStatus", nextStatus)
        batch.commit().await()
    }

    private fun com.google.firebase.firestore.DocumentSnapshot.toKycApplication() =
        KycApplication(
            ownerId = getString("ownerId").orEmpty(),
            ownerName = getString("ownerName").orEmpty(),
            email = getString("email").orEmpty(),
            phoneNumber = getString("phoneNumber").orEmpty(),
            propertyName = getString("propertyName").orEmpty(),
            propertyType = getString("propertyType") ?: "PG",
            propertyAddress = getString("propertyAddress").orEmpty(),
            city = getString("city").orEmpty(),
            pincode = getString("pincode").orEmpty(),
            identityType = getString("identityType") ?: "PAN Card",
            documentSelected = getBoolean("identityDocumentSelected") ?: false,
            propertyPhotoCount = getLong("propertyPhotoCount")?.toInt() ?: 0,
            status = getString("status") ?: "DRAFT",
            rejectionReason = getString("rejectionReason").orEmpty()
        )
}
