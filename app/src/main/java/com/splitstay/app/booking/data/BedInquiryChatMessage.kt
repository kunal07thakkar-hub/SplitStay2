
package com.splitstay.app.booking.data

import com.google.firebase.Timestamp

enum class BedInquirySenderRole {
    STUDENT,
    OWNER
}

data class BedInquiryChatMessage(
    val id: String = "",
    val inquiryId: String = "",
    val senderId: String = "",
    val senderRole: String = BedInquirySenderRole.STUDENT.name,
    val text: String = "",
    val createdAt: Timestamp? = null
)
