
package com.splitstay.app.kyc.data

import android.content.Context
import org.json.JSONObject

class LocalKycRepository(context: Context) {

    private val preferences = context.getSharedPreferences(
        "splitstay_kyc",
        Context.MODE_PRIVATE
    )

    private fun applicationKey(uid: String?): String =
        if (uid.isNullOrBlank()) "application_anonymous" else "application_$uid"

    fun save(application: KycApplication, uid: String?) {
        val json = JSONObject().apply {
            put("ownerId", application.ownerId)
            put("ownerName", application.ownerName)
            put("email", application.email)
            put("phoneNumber", application.phoneNumber)
            put("propertyName", application.propertyName)
            put("propertyType", application.propertyType)
            put("propertyAddress", application.propertyAddress)
            put("city", application.city)
            put("pincode", application.pincode)
            put("identityType", application.identityType)
            put("documentSelected", application.documentSelected)
            put("propertyPhotoCount", application.propertyPhotoCount)
            put("status", application.status)
            put("rejectionReason", application.rejectionReason)
        }

        preferences.edit()
            .putString(applicationKey(uid), json.toString())
            .apply()
    }

    fun get(uid: String?): KycApplication? {
        val saved = preferences.getString(applicationKey(uid), null)
            ?: return null

        return try {
            val json = JSONObject(saved)

            KycApplication(
                ownerId = json.optString("ownerId"),
                ownerName = json.optString("ownerName"),
                email = json.optString("email"),
                phoneNumber = json.optString("phoneNumber"),
                propertyName = json.optString("propertyName"),
                propertyType = json.optString("propertyType", "PG"),
                propertyAddress = json.optString("propertyAddress"),
                city = json.optString("city"),
                pincode = json.optString("pincode"),
                identityType = json.optString("identityType", "PAN Card"),
                documentSelected = json.optBoolean("documentSelected"),
                propertyPhotoCount = json.optInt("propertyPhotoCount"),
                status = json.optString("status", "DRAFT"),
                rejectionReason = json.optString("rejectionReason")
            )
        } catch (exception: Exception) {
            null
        }
    }


    fun clear(uid: String?) {
        preferences.edit().remove(applicationKey(uid)).apply()
    }
}
