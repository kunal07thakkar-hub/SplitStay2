package com.splitstay.app.navigation

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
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
    rentViewModel: RentViewModel
) {
    navigation<OwnerGraph>(startDestination = OwnerHome) {
        composable<OwnerProfile> {
            val profile by authViewModel.ownerProfile.collectAsState()
            AccountProfileScreen(
                roleLabel = "Property Owner",
                fullName = profile?.fullName.orEmpty(),
                email = authViewModel.currentUserEmail.orEmpty(),
                propertyName = profile?.propertyName.orEmpty(),
                onBack = { navController.popBackStack() }
            )
        }
        composable<OwnerHome> {
            val profile by authViewModel.ownerProfile.collectAsState()
            val isProfileLoading by authViewModel.isOwnerProfileLoading.collectAsState()
            val profileError by authViewModel.ownerProfileError.collectAsState()
            val properties by propertyViewModel.properties.collectAsState()

            LaunchedEffect(Unit) {
                authViewModel.loadOwnerProfile()
                propertyViewModel.observeProperties()
            }

            OwnerDashboardScreen(
                ownerName = profile?.fullName ?: "Property Owner",
                propertyName = profile?.propertyName.orEmpty(),
                propertyCount = properties.size,
                isLoading = isProfileLoading,
                errorMessage = profileError,
                onRetry = { authViewModel.loadOwnerProfile() },
                onPropertiesClick = { navController.navigate(OwnerProperties) },
                onBookingsClick = { navController.navigate(OwnerBookingRequests) },
                onBedsClick = { navController.navigate(OwnerRoomBedManagement) },
                onEarningsClick = { navController.navigate(OwnerRentManagement) },
                onProfileClick = { navController.navigate(OwnerProfile) },
                onNotificationsClick = { navController.navigate(NotificationCenter) }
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
                }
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
            LaunchedEffect(Unit) { bookingViewModel.observeOwnerBookings() }
            OwnerRentManagementScreen(
                viewModel = rentViewModel,
                bookings = bookingState.bookings,
                onBack = { navController.popBackStack() }
            )
        }
    }
}