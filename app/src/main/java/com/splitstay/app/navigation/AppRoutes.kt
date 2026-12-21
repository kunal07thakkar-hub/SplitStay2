package com.splitstay.app.navigation

import kotlinx.serialization.Serializable

@Serializable data object Splash
@Serializable data object RoleSelection
@Serializable data object AuthGraph
@Serializable data object StudentGraph
@Serializable data object OwnerGraph
@Serializable data object StudentAuth
@Serializable data object OwnerAuth
@Serializable data object EmailVerification
@Serializable data object StudentProfile
@Serializable data object OwnerProfile
@Serializable data object StudentHome
@Serializable data object NotificationCenter
@Serializable data object StudentBookings
@Serializable data object StudentBedInquiries
@Serializable data class StudentExplore(val category: String = "All")
@Serializable data object StudentRentManagement
@Serializable data class StudentPropertyDetails(val propertyId: String)
@Serializable data class StudentRooms(val propertyId: String)
@Serializable data class StudentBeds(val propertyId: String, val roomId: String)
@Serializable data object OwnerHome
@Serializable data object OwnerProperties
@Serializable data object OwnerAddProperty
@Serializable data class OwnerEditProperty(val propertyId: String)
@Serializable data object OwnerRoomBedManagement
@Serializable data object OwnerBookingRequests
@Serializable data object OwnerRentManagement
@Serializable data class BedInquiryChat(val inquiryId: String)
@Serializable data object OwnerKycRequired
@Serializable data object OwnerPendingApproval
@Serializable data object AdminDashboard