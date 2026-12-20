package com.splitstay.app.navigation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.messaging.FirebaseMessaging
import com.splitstay.app.RoleSelectionScreen
import com.splitstay.app.SplitStaySplashScreen
import com.splitstay.app.admin.presentation.AdminReviewDashboardScreen
import com.splitstay.app.auth.presentation.AuthUiState
import com.splitstay.app.auth.presentation.AuthViewModel
import com.splitstay.app.auth.presentation.AuthViewModelFactory
import com.splitstay.app.auth.presentation.EmailVerificationScreen
import com.splitstay.app.auth.presentation.OwnerKycScreen
import com.splitstay.app.booking.data.BookingRepository
import com.splitstay.app.booking.presentation.BedInquiryChatScreen
import com.splitstay.app.booking.presentation.BookingViewModel
import com.splitstay.app.booking.presentation.BookingViewModelFactory
import com.splitstay.app.kyc.data.KycRepository
import com.splitstay.app.kyc.data.LocalKycRepository
import com.splitstay.app.kyc.presentation.KycViewModel
import com.splitstay.app.kyc.presentation.KycViewModelFactory
import com.splitstay.app.owner.presentation.OwnerApplicationStatusScreen
import com.splitstay.app.notifications.FcmTokenRegistrar
import com.splitstay.app.notifications.NotificationCenterScreen
import com.splitstay.app.notifications.NotificationRepository
import com.splitstay.app.notifications.NotificationViewModel
import com.splitstay.app.notifications.NotificationViewModelFactory
import com.splitstay.app.property.data.PropertyRepository
import com.splitstay.app.property.presentation.PropertyViewModel
import com.splitstay.app.property.presentation.PropertyViewModelFactory
import com.splitstay.app.rent.data.RentRepository
import com.splitstay.app.rent.presentation.RentViewModel
import com.splitstay.app.rent.presentation.RentViewModelFactory
import com.splitstay.app.room.data.RoomBedRepository
import com.splitstay.app.room.presentation.RoomBedViewModel
import com.splitstay.app.room.presentation.RoomBedViewModelFactory

@Composable
fun AppNavigation(internetAvailable: Boolean, notificationRoute: String? = null) {
    val navController = rememberNavController()
    val context = LocalContext.current

    val kycViewModel: KycViewModel = viewModel(
        factory = KycViewModelFactory(
            localRepository = LocalKycRepository(context.applicationContext),
            cloudRepository = KycRepository(firestore = FirebaseFirestore.getInstance(), auth = FirebaseAuth.getInstance())
        )
    )
    val authViewModel: AuthViewModel = viewModel(factory = AuthViewModelFactory())

    val firestore = FirebaseFirestore.getInstance()
    val firebaseAuth = FirebaseAuth.getInstance()
    var signedInUid by androidx.compose.runtime.remember {
        androidx.compose.runtime.mutableStateOf(firebaseAuth.currentUser?.uid)
    }
    androidx.compose.runtime.DisposableEffect(firebaseAuth) {
        val listener = FirebaseAuth.AuthStateListener { auth ->
            signedInUid = auth.currentUser?.uid
        }
        firebaseAuth.addAuthStateListener(listener)
        onDispose { firebaseAuth.removeAuthStateListener(listener) }
    }
    androidx.compose.runtime.LaunchedEffect(signedInUid) {
        if (signedInUid != null) {
            FirebaseMessaging.getInstance().token
                .addOnSuccessListener(FcmTokenRegistrar::register)
        }
    }

    val notificationRepository = NotificationRepository(firestore, firebaseAuth)
    val notificationViewModel: NotificationViewModel = viewModel(
        factory = NotificationViewModelFactory(notificationRepository)
    )

    val propertyRepository = PropertyRepository(
        firestore = firestore,
        firebaseAuth = firebaseAuth
    )
    val propertyViewModel: PropertyViewModel = viewModel(
        factory = PropertyViewModelFactory(propertyRepository)
    )

    val roomBedRepository = RoomBedRepository(firestore = firestore, auth = firebaseAuth)
    val roomBedViewModel: RoomBedViewModel = viewModel(
        factory = RoomBedViewModelFactory(roomBedRepository)
    )

    // Shared rent repository is also used after owner token verification
    // to create the newly confirmed booking's rent ledger immediately.
    val rentRepository = RentRepository(firestore = firestore, auth = firebaseAuth)
    val rentViewModel: RentViewModel = viewModel(
        factory = RentViewModelFactory(rentRepository)
    )

    // One shared booking repository and ViewModel for both roles.
    val bookingRepository = BookingRepository(firestore = firestore, auth = firebaseAuth)
    val bookingViewModel: BookingViewModel = viewModel(
        factory = BookingViewModelFactory(bookingRepository, rentRepository)
    )

    NavHost(navController = navController, startDestination = Splash) {
        androidx.compose.runtime.LaunchedEffect(notificationRoute) {
            if (notificationRoute != null) {
                when (notificationRoute) {
                    "STUDENT_BOOKINGS" -> navController.navigate(StudentBookings)
                    "OWNER_BOOKINGS" -> navController.navigate(OwnerBookingRequests)
                    "STUDENT_RENT" -> navController.navigate(StudentRentManagement)
                    "OWNER_RENT" -> navController.navigate(OwnerRentManagement)
                    "STUDENT_INQUIRIES" -> navController.navigate(StudentBedInquiries)
                    "OWNER_INQUIRIES" -> navController.navigate(OwnerBookingRequests)
                    "OWNER_PROPERTIES" -> navController.navigate(OwnerProperties)
                    else -> navController.navigate(NotificationCenter)
                }
            }
        }

        composable<Splash> {
            SplitStaySplashScreen(
                internetAvailable = internetAvailable,
                onContinue = {
                    navController.navigate(RoleSelection) {
                        popUpTo<Splash> { inclusive = true }
                    }
                }
            )
        }

        composable<NotificationCenter> {
            NotificationCenterScreen(
                viewModel = notificationViewModel,
                onBack = { navController.popBackStack() },
                onOpenRoute = { route ->
                    when (route) {
                        "STUDENT_BOOKINGS" -> navController.navigate(StudentBookings)
                        "OWNER_BOOKINGS" -> navController.navigate(OwnerBookingRequests)
                        "STUDENT_RENT" -> navController.navigate(StudentRentManagement)
                        "OWNER_RENT" -> navController.navigate(OwnerRentManagement)
                        "STUDENT_INQUIRIES" -> navController.navigate(StudentBedInquiries)
                        "OWNER_INQUIRIES" -> navController.navigate(OwnerBookingRequests)
                        "OWNER_PROPERTIES" -> navController.navigate(OwnerProperties)
                    }
                }
            )
        }

        composable<BedInquiryChat> { entry ->
            val route = entry.toRoute<BedInquiryChat>()
            BedInquiryChatScreen(
                inquiryId = route.inquiryId,
                onBack = { navController.popBackStack() }
            )
        }

        composable<AdminDashboard> {
            val applications by kycViewModel.pendingApplications.collectAsState()
            val isLoading by kycViewModel.isLoading.collectAsState()
            val errorMessage by kycViewModel.errorMessage.collectAsState()
            LaunchedEffect(Unit) { kycViewModel.observePendingApplications() }
            AdminReviewDashboardScreen(
                applications = applications,
                isLoading = isLoading,
                errorMessage = errorMessage,
                onApprove = { ownerId ->
                    kycViewModel.reviewApplication(ownerId, approved = true)
                },
                onReject = { ownerId, reason ->
                    kycViewModel.reviewApplication(ownerId, approved = false, reason = reason)
                }
            )
        }

        composable<RoleSelection> {
            RoleSelectionScreen(
                onStudentClick = { navController.navigate(StudentAuth) },
                onOwnerClick = { navController.navigate(OwnerAuth) }
            )
        }

        authNavGraph(
            authViewModel = authViewModel,
            onRegistrationNeedsVerification = {
                navController.navigate(EmailVerification) { launchSingleTop = true }
            },
            onStudentReady = {
                navController.navigate(StudentHome) {
                    popUpTo<AuthGraph> { inclusive = true }
                }
            },
            onOwnerKycRequired = {
                navController.navigate(OwnerKycRequired) {
                    popUpTo<AuthGraph> { inclusive = true }
                }
            },
            onOwnerPendingApproval = {
                navController.navigate(OwnerPendingApproval) {
                    popUpTo<AuthGraph> { inclusive = true }
                }
            },
            onOwnerReady = {
                navController.navigate(OwnerHome) {
                    popUpTo<AuthGraph> { inclusive = true }
                }
            },
            onAdminReady = {
                navController.navigate(AdminDashboard) {
                    popUpTo<AuthGraph> { inclusive = true }
                }
            }
        )

        composable<EmailVerification> {
            val uiState by authViewModel.uiState.collectAsState()
            LaunchedEffect(uiState) {
                when (uiState) {
                    AuthUiState.StudentProfileReady -> navController.navigate(StudentHome) {
                        popUpTo<AuthGraph> { inclusive = true }
                    }
                    AuthUiState.OwnerKycRequired -> navController.navigate(OwnerKycRequired) {
                        popUpTo<AuthGraph> { inclusive = true }
                    }
                    AuthUiState.AdminReady -> navController.navigate(AdminDashboard) {
                        popUpTo<AuthGraph> { inclusive = true }
                    }
                    else -> Unit
                }
            }
            EmailVerificationScreen(
                email = authViewModel.currentUserEmail ?: "",
                isVerified = uiState is AuthUiState.EmailVerified,
                isLoading = uiState is AuthUiState.Loading,
                errorMessage = (uiState as? AuthUiState.Error)?.message,
                onResendEmail = { authViewModel.resendVerificationEmail() },
                onCheckVerification = { authViewModel.checkEmailVerification() },
                onContinue = {
                    if (uiState is AuthUiState.EmailVerified) {
                        authViewModel.completeEmailVerification()
                    }
                }
            )
        }

        composable<OwnerKycRequired> {
            val submissionComplete by kycViewModel.submissionComplete.collectAsState()
            LaunchedEffect(submissionComplete) {
                if (submissionComplete) {
                    kycViewModel.clearSubmissionComplete()
                    navController.navigate(OwnerPendingApproval) {
                        popUpTo<OwnerKycRequired> { inclusive = true }
                        launchSingleTop = true
                    }
                }
            }
            OwnerKycScreen(kycViewModel = kycViewModel)
        }

        composable<OwnerPendingApproval> {
            val application by kycViewModel.application.collectAsState()
            val isLoading by kycViewModel.isLoading.collectAsState()
            val errorMessage by kycViewModel.errorMessage.collectAsState()
            LaunchedEffect(Unit) { kycViewModel.observeMyApplication() }
            LaunchedEffect(application.status) {
                if (application.status == "APPROVED") {
                    navController.navigate(OwnerHome) {
                        popUpTo<OwnerPendingApproval> { inclusive = true }
                        launchSingleTop = true
                    }
                }
            }
            OwnerApplicationStatusScreen(
                application = application,
                isLoading = isLoading,
                errorMessage = errorMessage
            )
        }

        studentNavGraph(
            navController = navController,
            authViewModel = authViewModel,
            propertyViewModel = propertyViewModel,
            roomBedViewModel = roomBedViewModel,
            bookingViewModel = bookingViewModel,
            rentViewModel = rentViewModel
        )

        ownerNavGraph(
            navController = navController,
            authViewModel = authViewModel,
            propertyViewModel = propertyViewModel,
            roomBedViewModel = roomBedViewModel,
            bookingViewModel = bookingViewModel,
            rentViewModel = rentViewModel
        )
    }
}

@Composable
private fun OwnerStatusScreen(title: String, message: String) {
    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            modifier = Modifier.fillMaxSize().padding(28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text(text = title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Spacer(modifier = Modifier.height(16.dp))
            Text(text = message, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}