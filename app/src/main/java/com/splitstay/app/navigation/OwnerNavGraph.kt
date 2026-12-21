package com.splitstay.app.navigation

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.navigation.navigation
import com.splitstay.app.auth.presentation.AuthViewModel
import com.splitstay.app.profile.presentation.AccountProfileScreen
import com.splitstay.app.profile.presentation.DashboardExitHandler
import com.splitstay.app.booking.presentation.BookingViewModel
import com.splitstay.app.booking.presentation.OwnerBookingRequestsScreen
import com.splitstay.app.owner.presentation.OwnerAddPropertyScreen
import com.splitstay.app.owner.presentation.OwnerDashboardScreen
import com.splitstay.app.owner.presentation.OwnerMyPropertiesScreen
import com.splitstay.app.property.presentation.PropertyViewModel
import com.splitstay.app.rent.presentation.OwnerRentManagementScreen
import com.splitstay.app.rent.presentation.RentViewModel
import com.splitstay.app.room.presentation.OwnerRoomBedManagementScreen
import com.splitstay.app.room.presentation.RoomBedViewModel

fun NavGraphBuilder.ownerNavGraph(
    navController: NavHostController,
    authViewModel: AuthViewModel,
    propertyViewModel: PropertyViewModel,
    roomBedViewModel: RoomBedViewModel,
    bookingViewModel: BookingViewModel,
    rentViewModel: RentViewModel,
    notificationViewModel: com.splitstay.app.notifications.NotificationViewModel,
    onLogout: () -> Unit,
    onContactAdmin: () -> Unit
) {
    navigation<OwnerGraph>(startDestination = OwnerHome) {
        composable<OwnerProfile> {
            val profile by authViewModel.ownerProfile.collectAsState()
            val isProfileLoading by authViewModel.isOwnerProfileLoading.collectAsState()
            val bookingState by bookingViewModel.uiState.collectAsState()
            LaunchedEffect(Unit) { bookingViewModel.observeOwnerUpiProfile() }
            val isSaving by authViewModel.isProfileUpdating.collectAsState()
            val updateMessage by authViewModel.profileUpdateMessage.collectAsState()
            val updateError by authViewModel.profileUpdateError.collectAsState()
            AccountProfileScreen(
                roleLabel = "Property Owner",
                fullName = profile?.fullName.orEmpty(),
                email = authViewModel.currentUserEmail.orEmpty(),
                phoneNumber = profile?.phoneNumber.orEmpty(),
                accountStatus = profile?.accountStatus.orEmpty(),
                propertyName = profile?.propertyName.orEmpty(),
                ownerUpiId = bookingState.ownerUpiProfile?.upiId.orEmpty(),
                ownerPayeeName = bookingState.ownerUpiProfile?.payeeName.orEmpty(),
                ownerQrImageUrl = bookingState.ownerUpiProfile?.qrImageUrl.orEmpty(),
                isLoadingOwnerUpi = bookingState.isLoadingOwnerUpiProfile,
                isRefreshing = isProfileLoading,
                isSavingOwnerUpi = bookingState.isSubmitting,
                ownerUpiError = bookingState.ownerUpiProfileError,
                onSaveOwnerUpi = { upiId, payeeName, qrUrl ->
                    bookingViewModel.saveOwnerUpiProfile(upiId, payeeName, qrUrl.ifBlank { null })
                },
                isSaving = isSaving,
                message = updateMessage,
                errorMessage = updateError,
                onSaveProfile = authViewModel::updatePersonalDetails,
                onResetPassword = authViewModel::sendPasswordResetEmail,
                onContactAdmin = onContactAdmin,
                onAboutUs = {},
                onPrivacyPolicy = {},
                onTerms = {},
                onLogout = onLogout,
                onBack = { navController.popBackStack() },
                onRefresh = { authViewModel.loadOwnerProfile(); bookingViewModel.observeOwnerUpiProfile() }
            )
        }
        composable<OwnerHome> {
            var requestDashboardExit by remember { mutableStateOf<(() -> Unit)?>(null) }
            DashboardExitHandler(
                onExitRequestAvailable = { request -> requestDashboardExit = request }
            )
            val profile by authViewModel.ownerProfile.collectAsState()
            val isProfileLoading by authViewModel.isOwnerProfileLoading.collectAsState()
            val profileError by authViewModel.ownerProfileError.collectAsState()
            val properties by propertyViewModel.properties.collectAsState()
            val bookingState by bookingViewModel.uiState.collectAsState()
            val rentState by rentViewModel.uiState.collectAsState()
            val bedCounts by roomBedViewModel.ownerDashboardBedCounts.collectAsState()
            val notifications by notificationViewModel.notifications.collectAsState()

            LaunchedEffect(Unit) {
                // Keep the cached owner profile when returning from a child screen.
                // Shared ViewModels retain their Firestore listeners.
                if (authViewModel.ownerProfile.value == null) {
                    authViewModel.loadOwnerProfile()
                }
                propertyViewModel.observeProperties()
                bookingViewModel.observeOwnerBookings()
                bookingViewModel.observeOwnerBedInquiries()
                rentViewModel.observeOwnerCycles()
            }
            LaunchedEffect(properties.map { it.id }) {
                roomBedViewModel.loadOwnerDashboardBedCounts(properties.map { it.id })
            }

            OwnerDashboardScreen(
                ownerName = profile?.fullName ?: "Property Owner",
                propertyName = profile?.propertyName.orEmpty(),
                propertyCount = properties.size,
                occupiedBedCount = bedCounts.occupied,
                availableBedCount = bedCounts.available,
                newRequestCount = bookingState.bookings.count {
                    it.status == "PENDING" && it.ownerDecisionStatus == "PENDING"
                },
                newInquiryCount = bookingState.ownerBedInquiries.count {
                    it.status == "PENDING"
                },
                pendingMoveOutCount = bookingState.bookings.count {
                    it.status == "APPROVED" && it.moveOutRequestStatus == "PENDING"
                },
                totalEarnings = rentState.cycles.sumOf {
                    it.amountPaid + it.tokenCreditApplied
                },
                isLoading = isProfileLoading || bedCounts.isLoading,
                errorMessage = profileError ?: bedCounts.error,
                onRetry = {
                    authViewModel.loadOwnerProfile()
                    propertyViewModel.retryLoading()
                    bookingViewModel.observeOwnerBookings()
                    rentViewModel.observeOwnerCycles()
                    roomBedViewModel.loadOwnerDashboardBedCounts(properties.map { it.id })
                },
                onPropertiesClick = { navController.navigate(OwnerProperties) },
                onBookingsClick = { navController.navigate(OwnerBookingRequests) },
                onBedsClick = { navController.navigate(OwnerRoomBedManagement) },
                onEarningsClick = { navController.navigate(OwnerRentManagement) },
                onProfileClick = { navController.navigate(OwnerProfile) },
                unreadNotificationCount = notifications.count { !it.read },
                onNotificationsClick = { navController.navigate(NotificationCenter) },
                onBackClick = { requestDashboardExit?.invoke() },
            )
        }

        composable<OwnerProperties> {
            val properties by propertyViewModel.properties.collectAsState()
            val isLoading by propertyViewModel.isLoading.collectAsState()
            val errorMessage by propertyViewModel.errorMessage.collectAsState()
            LaunchedEffect(Unit) { propertyViewModel.observeProperties() }

            OwnerMyPropertiesScreen(
                properties = properties,
                isLoading = isLoading,
                errorMessage = errorMessage,
                onRetry = { propertyViewModel.retryLoading() },
                onAddProperty = { navController.navigate(OwnerAddProperty) },
                onEditProperty = { property ->
                    navController.navigate(OwnerEditProperty(property.id))
                },
                onBack = { navController.popBackStack() }
            )
        }

        composable<OwnerAddProperty> {
            val isSaving by propertyViewModel.isSaving.collectAsState()
            val saveError by propertyViewModel.saveErrorMessage.collectAsState()
            val saveCompleted by propertyViewModel.saveCompleted.collectAsState()
            LaunchedEffect(saveCompleted) {
                if (saveCompleted) {
                    propertyViewModel.clearSaveState()
                    navController.popBackStack()
                }
            }
            OwnerAddPropertyScreen(
                isSaving = isSaving,
                errorMessage = saveError,
                onSaveProperty = { draft -> propertyViewModel.addProperty(draft) },
                onBack = { navController.popBackStack() }
            )
        }        
        composable<OwnerEditProperty> { entry ->
            val route = entry.toRoute<OwnerEditProperty>()
            val properties by propertyViewModel.properties.collectAsState()
            val property = properties.firstOrNull { it.id == route.propertyId }
            val isSaving by propertyViewModel.isSaving.collectAsState()
            val saveError by propertyViewModel.saveErrorMessage.collectAsState()
            val saveCompleted by propertyViewModel.saveCompleted.collectAsState()

            LaunchedEffect(Unit) { propertyViewModel.observeProperties() }
            LaunchedEffect(saveCompleted) {
                if (saveCompleted) {
                    propertyViewModel.clearSaveState()
                    navController.popBackStack()
                }
            }

            if (property == null) {
                androidx.compose.material3.Surface(modifier = androidx.compose.ui.Modifier.fillMaxSize()) {
                    Column(
                        modifier = androidx.compose.ui.Modifier.fillMaxSize().padding(24.dp),
                        verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center
                    ) {
                        androidx.compose.material3.Text("Property not found or no longer available.")
                        androidx.compose.material3.TextButton(onClick = { navController.popBackStack() }) {
                            androidx.compose.material3.Text("Go back")
                        }
                    }
                }
            } else {
                OwnerAddPropertyScreen(
                    isSaving = isSaving,
                    errorMessage = saveError,
                    initialProperty = property,
                    onSaveProperty = { draft -> propertyViewModel.updateProperty(property.id, draft) },
                    onBack = { navController.popBackStack() }
                )
            }
        }

        composable<OwnerRoomBedManagement> {
            val properties by propertyViewModel.properties.collectAsState()
            val propertiesLoading by propertyViewModel.isLoading.collectAsState()
            val propertiesError by propertyViewModel.errorMessage.collectAsState()
            LaunchedEffect(Unit) {
                propertyViewModel.observeProperties()
                bookingViewModel.observeOwnerBookings()
            }
            OwnerRoomBedManagementScreen(
                properties = properties,
                propertiesLoading = propertiesLoading,
                propertiesError = propertiesError,
                roomBedViewModel = roomBedViewModel,
                bookingViewModel = bookingViewModel,
                onBack = { navController.popBackStack() },
                onOpenBookingRequests = { navController.navigate(OwnerBookingRequests) },
                onOpenChat = { inquiryId -> navController.navigate(BedInquiryChat(inquiryId)) }
            )
        }

        composable<OwnerBookingRequests> {
            OwnerBookingRequestsScreen(
                viewModel = bookingViewModel,
                onBack = { navController.popBackStack() },
                onOpenChat = { inquiryId -> navController.navigate(BedInquiryChat(inquiryId)) }
            )
        }

        composable<OwnerRentManagement> {
            val bookingState by bookingViewModel.uiState.collectAsState()
            val initialView = remember {
                val handle = navController.previousBackStackEntry?.savedStateHandle
                val requestedView = handle?.get<String>("ownerRentInitialView") ?: "Payments"
                handle?.remove<String>("ownerRentInitialView")
                requestedView
            }
            LaunchedEffect(Unit) {
                bookingViewModel.observeOwnerBookings()
            }
            OwnerRentManagementScreen(
                viewModel = rentViewModel,
                bookings = bookingState.bookings,
                onBack = { navController.popBackStack() },
                initialView = initialView,
                onManageStudents = { navController.navigate(OwnerRoomBedManagement) }
            )
        }
    }
}