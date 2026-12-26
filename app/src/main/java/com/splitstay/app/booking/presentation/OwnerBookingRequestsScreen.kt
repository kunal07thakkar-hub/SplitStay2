
package com.splitstay.app.booking.presentation

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.splitstay.app.booking.data.BedInquiry
import com.splitstay.app.booking.data.BedInquiryStatus
import com.splitstay.app.booking.data.Booking
import com.splitstay.app.booking.data.BookingStatus
import com.splitstay.app.booking.data.ExtensionRequestStatus
import com.splitstay.app.booking.data.MoveOutRequestStatus
import com.splitstay.app.booking.data.PaymentAttempt
import com.splitstay.app.booking.data.TokenPaymentAttemptStatus
import com.splitstay.app.booking.data.TokenPaymentStatus
import java.time.LocalDate
import com.splitstay.app.util.displayDate
import com.splitstay.app.util.displayDateTime

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OwnerBookingRequestsScreen(
    viewModel: BookingViewModel,
    onBack: () -> Unit,
    onOpenChat: (String) -> Unit
) {
    val state by viewModel.uiState.collectAsState()
    var selectedWorkspace by remember { mutableStateOf("Overview") }
    var selectedBookingFilter by remember { mutableStateOf("All") }
    var bookingSearchQuery by remember { mutableStateOf("") }
    val bookingSearch = bookingSearchQuery.trim()
    val matchesBookingSearch: (Booking) -> Boolean = { booking ->
        bookingSearch.isBlank() ||
                booking.studentName.contains(bookingSearch, ignoreCase = true) ||
                booking.propertyName.contains(bookingSearch, ignoreCase = true) ||
                booking.roomNumber.contains(bookingSearch, ignoreCase = true) ||
                booking.bedNumber.contains(bookingSearch, ignoreCase = true)
    }
    val bookingFilters = listOf("All", "Pending", "Approved", "Rejected", "Cancelled", "Completed")

    // Only one payment-attempt listener is active in the ViewModel.
    // Keep only one payment card expanded at a time.
    var expandedPaymentBookingId by remember {
        mutableStateOf<String?>(null)
    }

    LaunchedEffect(Unit) {
        viewModel.observeOwnerBookings()
        viewModel.observeOwnerBedInquiries()
    }

    val newBookingRequests = state.bookings.filter {
        it.status == BookingStatus.PENDING.name &&
                it.ownerDecisionStatus == "PENDING"
    }.filter(matchesBookingSearch)

    val awaitingPaymentBookings = state.bookings.filter {
        it.status == BookingStatus.PENDING.name &&
                it.ownerDecisionStatus == "APPROVED" &&
                it.tokenPaymentStatus == TokenPaymentStatus.PENDING.name
    }.filter(matchesBookingSearch)

    val moveOutBookings = state.bookings.filter {
        it.status == BookingStatus.APPROVED.name &&
                it.moveOutRequestStatus in setOf(
                    MoveOutRequestStatus.PENDING.name,
                    MoveOutRequestStatus.APPROVED.name,
                    MoveOutRequestStatus.REJECTED.name
                )
    }.filter(matchesBookingSearch)
        .sortedByDescending { it.moveOutRequestedAt?.toDate()?.time ?: 0L }

    val pendingMoveOutBookings = moveOutBookings.filter {
        it.moveOutRequestStatus == MoveOutRequestStatus.PENDING.name
    }

    val activeStudentBookings = state.bookings.filter { booking ->
        booking.status == BookingStatus.APPROVED.name &&
                booking.tokenPaymentStatus == TokenPaymentStatus.VERIFIED.name &&
                booking.actualVacatedDate.isBlank() &&
                (runCatching { LocalDate.parse(booking.moveInDate) }.getOrNull()
                    ?.let { !it.isAfter(LocalDate.now()) } ?: false)
    }.filter(matchesBookingSearch)
        .sortedByDescending { it.createdAt?.toDate()?.time ?: 0L }

    val pendingExtensionBookings = state.bookings.filter {
        it.status == BookingStatus.APPROVED.name &&
                it.moveOutRequestStatus == MoveOutRequestStatus.APPROVED.name &&
                it.extensionRequestStatus == ExtensionRequestStatus.PENDING.name
    }.filter(matchesBookingSearch)

    val filteredOwnerInquiries = state.ownerBedInquiries.filter {
        bookingSearch.isBlank() ||
                it.studentName.contains(bookingSearch, ignoreCase = true) ||
                it.propertyName.contains(bookingSearch, ignoreCase = true) ||
                it.message.contains(bookingSearch, ignoreCase = true)
    }

    val otherBookings = state.bookings.filter { booking ->
        val matchesFilter = selectedBookingFilter == "All" ||
                booking.status.equals(selectedBookingFilter, ignoreCase = true)
        matchesFilter && matchesBookingSearch(booking) &&
                booking !in newBookingRequests &&
                booking !in awaitingPaymentBookings &&
                !(booking.status == BookingStatus.APPROVED.name &&
                        booking.moveOutRequestStatus == MoveOutRequestStatus.PENDING.name) &&
                !(booking.status == BookingStatus.APPROVED.name &&
                        booking.moveOutRequestStatus == MoveOutRequestStatus.APPROVED.name &&
                        booking.extensionRequestStatus == ExtensionRequestStatus.PENDING.name)
    }

    val isRefreshing = state.isLoading || state.isLoadingOwnerInquiries

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (selectedWorkspace == "Overview") "Booking Management" else selectedWorkspace) },
                navigationIcon = {
                    IconButton(
                        onClick = {
                            if (selectedWorkspace == "Overview") onBack()
                            else selectedWorkspace = "Overview"
                        }
                    ) {
                        Icon(Icons.Default.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { paddingValues ->
        PullToRefreshBox(
            isRefreshing = isRefreshing,
            onRefresh = {
                viewModel.observeOwnerBookings()
                viewModel.observeOwnerBedInquiries()
            },
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item {
                    Spacer(modifier = Modifier.height(4.dp))

                    state.message?.let {
                        Text(
                            text = it,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(top = 8.dp)
                        )
                    }

                    state.error?.let {
                        Text(
                            text = it,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.padding(top = 8.dp)
                        )
                    }

                    state.ownerInquiryError?.let {
                        Text(
                            text = it,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.padding(top = 8.dp)
                        )
                    }
                }

                if (selectedWorkspace != "Overview") {
                    item {
                        OutlinedTextField(
                            value = bookingSearchQuery,
                            onValueChange = { bookingSearchQuery = it },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            label = { Text("Search in ${selectedWorkspace}") },
                            placeholder = { Text("Student, property, room or bed") }
                        )
                    }
                }

                if (selectedWorkspace == "Overview") {
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            OwnerWorkspaceCard("New move-in requests", newBookingRequests.size, "Review and decide on student applications") {
                                selectedWorkspace = "New move-in"
                            }
                            OwnerWorkspaceCard("Active students / occupied beds", activeStudentBookings.size, "View confirmed residents, assigned rooms and bed details") {
                                selectedWorkspace = "Active Students"
                            }
                            OwnerWorkspaceCard("Token payment verification", awaitingPaymentBookings.size, "Review UTRs and submitted payment proofs") {
                                selectedWorkspace = "Token verification"
                            }
                            OwnerWorkspaceCard("Move-out requests", pendingMoveOutBookings.size, "Review students' move-out requests") {
                                selectedWorkspace = "Move-out"
                            }
                            OwnerWorkspaceCard("Extension requests", pendingExtensionBookings.size, "Review requested stay extensions") {
                                selectedWorkspace = "Extensions"
                            }
                            OwnerWorkspaceCard("Booking history", otherBookings.size, "View previous and completed booking records") {
                                selectedWorkspace = "History"
                            }
                            OwnerWorkspaceCard("Student inquiries", state.ownerBedInquiries.size, "Respond to prospective students") {
                                selectedWorkspace = "Inquiries"
                            }
                        }
                    }
                }

                if (state.isLoading && state.bookings.isEmpty()) {
                    item { CircularProgressIndicator(modifier = Modifier.padding(24.dp)) }
                }

                else if (selectedWorkspace == "New move-in") {
                    item {
                                            SectionHeading(
                                                title = "New Move-in Booking Requests",
                                                count = newBookingRequests.size
                                            )
                                        }
                        
                                        if (newBookingRequests.isEmpty()) {
                                            item {
                                                EmptySectionText("No new booking requests.")
                                            }
                                        } else {
                                            items(
                                                items = newBookingRequests,
                                                key = { "move-in-${it.id}" }
                                            ) { booking ->
                                                OwnerBookingCard(
                                                    booking = booking,
                                                    isSubmitting = state.isSubmitting,
                                                    onApprove = { viewModel.approveBooking(booking.id) },
                                                    onReject = { viewModel.rejectBooking(booking.id) },
                                                    onApproveMoveOut = {
                                                        viewModel.approveMoveOutRequest(booking.id)
                                                    },
                                                    onRejectMoveOut = {
                                                        viewModel.rejectMoveOutRequest(booking.id)
                                                    },
                                                    onApproveExtension = {
                                                        viewModel.approveExtensionRequest(booking.id)
                                                    },
                                                    onRejectExtension = {
                                                        viewModel.rejectExtensionRequest(booking.id)
                                                    },
                                                    onConfirmVacated = {
                                                        viewModel.confirmStudentVacated(
                                                            bookingId = booking.id,
                                                            actualVacatedDate = LocalDate.now().toString()
                                                        )
                                                    }
                                                )
                                            }
                                        }
                } else if (selectedWorkspace == "Active Students") {
                    item {
                        SectionHeading(
                            title = "Active Students / Occupied Beds",
                            count = activeStudentBookings.size
                        )
                        Text(
                            "Students with a verified booking who have reached their move-in date and have not been marked as vacated.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (activeStudentBookings.isEmpty()) {
                        item { EmptySectionText("No active students found.") }
                    } else {
                        items(
                            items = activeStudentBookings,
                            key = { "active-student-${it.id}" }
                        ) { booking ->
                            OwnerBookingCard(
                                booking = booking,
                                isSubmitting = state.isSubmitting,
                                onApprove = { viewModel.approveBooking(booking.id) },
                                onReject = { viewModel.rejectBooking(booking.id) },
                                onApproveMoveOut = { viewModel.approveMoveOutRequest(booking.id) },
                                onRejectMoveOut = { viewModel.rejectMoveOutRequest(booking.id) },
                                onApproveExtension = { viewModel.approveExtensionRequest(booking.id) },
                                onRejectExtension = { viewModel.rejectExtensionRequest(booking.id) },
                                onConfirmVacated = {
                                    viewModel.confirmStudentVacated(
                                        bookingId = booking.id,
                                        actualVacatedDate = LocalDate.now().toString()
                                    )
                                }
                            )
                        }
                    }
                } else if (selectedWorkspace == "Token verification") {
                    item {
                                            SectionHeading(
                                                title = "Token Payment Verification",
                                                count = awaitingPaymentBookings.size
                                            )
                        
                                            Text(
                                                text = "Review the student's UTR and verify the actual transaction in your bank or UPI account before confirming payment.",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                        
                                        if (awaitingPaymentBookings.isEmpty()) {
                                            item {
                                                EmptySectionText(
                                                    "No bookings are currently awaiting token payment."
                                                )
                                            }
                                        } else {
                                            items(
                                                items = awaitingPaymentBookings,
                                                key = { "payment-${it.id}" }
                                            ) { booking ->
                                                OwnerPaymentVerificationCard(
                                                    booking = booking,
                                                    paymentAttempts = state.paymentAttempts,
                                                    isLoadingAttempts = state.isLoadingPaymentAttempts,
                                                    attemptsError = state.paymentAttemptsError,
                                                    isSubmitting = state.isSubmitting,
                                                    expanded = expandedPaymentBookingId == booking.id,
                                                    onToggle = {
                                                        if (expandedPaymentBookingId == booking.id) {
                                                            expandedPaymentBookingId = null
                                                        } else {
                                                            expandedPaymentBookingId = booking.id
                                                            viewModel.observePaymentAttempts(booking.id)
                                                        }
                                                    },
                                                    onVerify = { attemptId ->
                                                        viewModel.verifyTokenPayment(
                                                            bookingId = booking.id,
                                                            attemptId = attemptId
                                                        )
                                                    },
                                                    onReject = { attemptId, reason ->
                                                        viewModel.rejectTokenPayment(
                                                            bookingId = booking.id,
                                                            attemptId = attemptId,
                                                            rejectionReason = reason
                                                        )
                                                    }
                                                )
                                            }
                                        }
                } else if (selectedWorkspace == "Move-out") {
                    item {
                                            SectionHeading(
                                                title = "Move-out Requests",
                                                count = moveOutBookings.size
                                            )
                                        }
                        
                                        if (moveOutBookings.isEmpty()) {
                                            item {
                                                EmptySectionText("No move-out requests yet.")
                                            }
                                        } else {
                                            items(
                                                items = moveOutBookings,
                                                key = { "move-out-${it.id}" }
                                            ) { booking ->
                                                OwnerBookingCard(
                                                    booking = booking,
                                                    isSubmitting = state.isSubmitting,
                                                    onApprove = { viewModel.approveBooking(booking.id) },
                                                    onReject = { viewModel.rejectBooking(booking.id) },
                                                    onApproveMoveOut = {
                                                        viewModel.approveMoveOutRequest(booking.id)
                                                    },
                                                    onRejectMoveOut = {
                                                        viewModel.rejectMoveOutRequest(booking.id)
                                                    },
                                                    onApproveExtension = {
                                                        viewModel.approveExtensionRequest(booking.id)
                                                    },
                                                    onRejectExtension = {
                                                        viewModel.rejectExtensionRequest(booking.id)
                                                    },
                                                    onConfirmVacated = {
                                                        viewModel.confirmStudentVacated(
                                                            bookingId = booking.id,
                                                            actualVacatedDate = LocalDate.now().toString()
                                                        )
                                                    }
                                                )
                                            }
                                        }
                } else if (selectedWorkspace == "Extensions") {
                    item {
                        SectionHeading(
                            title = "Extension Requests",
                            count = pendingExtensionBookings.size
                        )
                        Text(
                            "Review requests to extend an already approved move-out date by 1–7 days. The current approved date stays in effect unless you approve the request.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                        
                                        if (pendingExtensionBookings.isEmpty()) {
                                            item {
                                                EmptySectionText("No pending extension requests.")
                                            }
                                        } else {
                                            items(
                                                items = pendingExtensionBookings,
                                                key = { "extension-${it.id}" }
                                            ) { booking ->
                                                OwnerBookingCard(
                                                    booking = booking,
                                                    isSubmitting = state.isSubmitting,
                                                    onApprove = { viewModel.approveBooking(booking.id) },
                                                    onReject = { viewModel.rejectBooking(booking.id) },
                                                    onApproveMoveOut = {
                                                        viewModel.approveMoveOutRequest(booking.id)
                                                    },
                                                    onRejectMoveOut = {
                                                        viewModel.rejectMoveOutRequest(booking.id)
                                                    },
                                                    onApproveExtension = {
                                                        viewModel.approveExtensionRequest(booking.id)
                                                    },
                                                    onRejectExtension = {
                                                        viewModel.rejectExtensionRequest(booking.id)
                                                    },
                                                    onConfirmVacated = {
                                                        viewModel.confirmStudentVacated(
                                                            bookingId = booking.id,
                                                            actualVacatedDate = LocalDate.now().toString()
                                                        )
                                                    }
                                                )
                                            }
                                        }
                } else if (selectedWorkspace == "History") {
                                    item {
                                        Text("Booking history", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                                        Row(
                                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            bookingFilters.forEach { filter ->
                                                FilterChip(
                                                    selected = selectedBookingFilter == filter,
                                                    onClick = { selectedBookingFilter = filter },
                                                    label = { Text(filter) }
                                                )
                                            }
                                        }
                                    }
                    
                    item {
                                            SectionHeading(
                                                title = "Other Booking Records",
                                                count = otherBookings.size
                                            )
                                        }
                        
                                        if (otherBookings.isEmpty()) {
                                            item {
                                                EmptySectionText("No other booking records found.")
                                            }
                                        } else {
                                            items(
                                                items = otherBookings,
                                                key = { "booking-${it.id}" }
                                            ) { booking ->
                                                OwnerBookingCard(
                                                    booking = booking,
                                                    isSubmitting = state.isSubmitting,
                                                    onApprove = { viewModel.approveBooking(booking.id) },
                                                    onReject = { viewModel.rejectBooking(booking.id) },
                                                    onApproveMoveOut = {
                                                        viewModel.approveMoveOutRequest(booking.id)
                                                    },
                                                    onRejectMoveOut = {
                                                        viewModel.rejectMoveOutRequest(booking.id)
                                                    },
                                                    onApproveExtension = {
                                                        viewModel.approveExtensionRequest(booking.id)
                                                    },
                                                    onRejectExtension = {
                                                        viewModel.rejectExtensionRequest(booking.id)
                                                    },
                                                    onConfirmVacated = {
                                                        viewModel.confirmStudentVacated(
                                                            bookingId = booking.id,
                                                            actualVacatedDate = LocalDate.now().toString()
                                                        )
                                                    }
                                                )
                                            }
                                        }
                } else {
                    item {
                                            SectionHeading(title = "Bed Inquiries", count = filteredOwnerInquiries.size)
                                            Text(text = "An inquiry does not reserve a bed.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                        if (filteredOwnerInquiries.isEmpty()) {
                                            item {
                                                EmptySectionText(
                                                    when {
                                                        state.isLoadingOwnerInquiries -> "Loading bed inquiries..."
                                                        bookingSearch.isNotBlank() -> "No matching inquiries found."
                                                        else -> "No bed inquiries found."
                                                    }
                                                )
                                            }
                                        } else {
                                            items(items = filteredOwnerInquiries, key = { "inquiry-${it.id}" }) { inquiry ->
                                                OwnerBedInquiryCard(
                                                    inquiry = inquiry,
                                                    isSubmitting = state.isSubmitting,
                                                    onOpenChat = { onOpenChat(inquiry.id) },
                                                    onUpdate = { status, reply -> viewModel.updateBedInquiry(inquiryId = inquiry.id, status = status, ownerReply = reply) }
                                                )
                                            }
                                        }
                }

            }
        }
    }
}

@Composable
private fun OwnerWorkspaceCard(
    title: String,
    count: Int,
    subtitle: String,
    onClick: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        onClick = onClick,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 15.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text(count.toString(), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
            Icon(Icons.Default.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun OwnerPaymentVerificationCard(
    booking: Booking,
    paymentAttempts: List<PaymentAttempt>,
    isLoadingAttempts: Boolean,
    attemptsError: String?,
    isSubmitting: Boolean,
    expanded: Boolean,
    onToggle: () -> Unit,
    onVerify: (String) -> Unit,
    onReject: (String, String) -> Unit
) {
    val bookingAttempts = paymentAttempts.filter {
        it.bookingId == booking.id
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = booking.studentName.ifBlank { "Student" },
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )

            Text("Property: ${booking.propertyName}")
            Text("Room: ${booking.roomNumber}")
            Text("Bed: ${booking.bedNumber}")
            Text("Token amount: ₹${booking.tokenAmount.toInt()}")
            Text("Payment status: ${booking.tokenPaymentStatus}")
            Text(
                "Payment deadline: " +
                        (booking.tokenPaymentDeadline?.toDate()?.let(::displayDateTime)
                            ?: "Not available")
            )

            OutlinedButton(
                onClick = onToggle,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    if (expanded) "Hide Payment Submissions"
                    else "View Payment Submissions"
                )
            }

            AnimatedVisibility(visible = expanded) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (isLoadingAttempts) {
                        CircularProgressIndicator()
                    }

                    attemptsError?.let {
                        Text(
                            text = it,
                            color = MaterialTheme.colorScheme.error
                        )
                    }

                    if (!isLoadingAttempts && bookingAttempts.isEmpty()) {
                        Text(
                            text = "No payment submission found for this booking.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    bookingAttempts.forEach { attempt ->
                        PaymentAttemptCard(
                            attempt = attempt,
                            isSubmitting = isSubmitting,
                            onVerify = { onVerify(attempt.attemptId) },
                            onReject = { reason ->
                                onReject(attempt.attemptId, reason)
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PaymentAttemptCard(
    attempt: PaymentAttempt,
    isSubmitting: Boolean,
    onVerify: () -> Unit,
    onReject: (String) -> Unit
) {
    var rejectionReason by remember(attempt.attemptId) {
        mutableStateOf("")
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant
        )
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "Payment attempt: ${attempt.status}",
                fontWeight = FontWeight.Bold
            )

            Text("UTR / transaction reference: ${attempt.utr}")
            Text("Amount: ₹${attempt.amount.toInt()}")
            Text(
                "Submitted: " +
                        (attempt.submittedAt?.toDate()?.let(::displayDateTime)
                            ?: "Not available")
            )

            if (!attempt.proofImageUrl.isNullOrBlank()) {
                Text(
                    text = "Payment proof URL: ${attempt.proofImageUrl}",
                    style = MaterialTheme.typography.bodySmall
                )
            } else {
                Text(
                    text = "No payment screenshot was attached.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            when (attempt.status) {
                TokenPaymentAttemptStatus.SUBMITTED.name -> {
                    Text(
                        text = "Check the UTR against your actual bank or UPI transaction history before making a decision.",
                        color = MaterialTheme.colorScheme.primary,
                        style = MaterialTheme.typography.bodySmall
                    )

                    Button(
                        onClick = onVerify,
                        enabled = !isSubmitting,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Verify Payment")
                    }

                    OutlinedTextField(
                        value = rejectionReason,
                        onValueChange = { rejectionReason = it },
                        label = { Text("Reason for rejection") },
                        modifier = Modifier.fillMaxWidth(),
                        minLines = 2
                    )

                    OutlinedButton(
                        onClick = {
                            onReject(rejectionReason.trim())
                        },
                        enabled = !isSubmitting &&
                                rejectionReason.isNotBlank(),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Reject Payment")
                    }
                }

                TokenPaymentAttemptStatus.VERIFIED.name -> {
                    Text(
                        text = "Payment verified.",
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                TokenPaymentAttemptStatus.REJECTED.name -> {
                    Text(
                        text = "Rejected: ${attempt.rejectionReason.orEmpty()}",
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        }
    }
}

@Composable
private fun SectionHeading(
    title: String,
    count: Int
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 12.dp, bottom = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold
        )

        Text(
            text = count.toString(),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
private fun EmptySectionText(message: String) {
    Text(
        text = message,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(vertical = 6.dp)
    )
}

@Composable
private fun OwnerBedInquiryCard(
    inquiry: BedInquiry,
    isSubmitting: Boolean,
    onOpenChat: () -> Unit,
    onUpdate: (BedInquiryStatus, String) -> Unit
) {
    var reply by remember(inquiry.id, inquiry.ownerReply) {
        mutableStateOf(inquiry.ownerReply)
    }

    var showReplyField by remember(inquiry.id) {
        mutableStateOf(false)
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant
        )
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                inquiry.studentName.ifBlank { "Student" },
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold
            )

            Text("Property: ${inquiry.propertyName.ifBlank { "Property" }}")
            Text("Room: ${inquiry.roomNumber.ifBlank { "Not specified" }}")
            Text("Bed: ${inquiry.bedNumber.ifBlank { "Not specified" }}")
            Text("Preferred move-in: ${displayDate(inquiry.requestedMoveInDate)}")
            Text(
                "Expected bed availability: " +
                        inquiry.expectedAvailableDate.takeIf { it.isNotBlank() }?.let(::displayDate) ?: "Not yet confirmed"
            )
            Text("Phone: ${inquiry.studentPhone.ifBlank { "Not provided" }}")
            Text("Email: ${inquiry.studentEmail.ifBlank { "Not provided" }}")

            if (inquiry.message.isNotBlank()) {
                Text("Initial message: ${inquiry.message}")
            }

            Text(
                "Inquiry status: ${inquiry.status}",
                fontWeight = FontWeight.SemiBold
            )

            if (inquiry.ownerReply.isNotBlank()) {
                Text("Previous reply: ${inquiry.ownerReply}")
            }

            Button(
                onClick = onOpenChat,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Open Private Chat")
            }

            if (inquiry.status != BedInquiryStatus.CLOSED.name) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (inquiry.status == BedInquiryStatus.PENDING.name) {
                        OutlinedButton(
                            enabled = !isSubmitting,
                            onClick = {
                                onUpdate(
                                    BedInquiryStatus.VIEWED,
                                    inquiry.ownerReply
                                )
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Mark viewed")
                        }
                    }

                    OutlinedButton(
                        enabled = !isSubmitting,
                        onClick = {
                            showReplyField = !showReplyField
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(if (showReplyField) "Hide reply" else "Reply")
                    }

                    TextButton(
                        enabled = !isSubmitting,
                        onClick = {
                            onUpdate(
                                BedInquiryStatus.CLOSED,
                                inquiry.ownerReply
                            )
                        }
                    ) {
                        Text("Close")
                    }
                }
            }

            AnimatedVisibility(visible = showReplyField) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = reply,
                        onValueChange = { reply = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("Reply to student") },
                        minLines = 2
                    )

                    Button(
                        enabled = !isSubmitting && reply.isNotBlank(),
                        onClick = {
                            onUpdate(
                                BedInquiryStatus.RESPONDED,
                                reply.trim()
                            )
                            showReplyField = false
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Send reply")
                    }
                }
            }
        }
    }
}

@Composable
private fun OwnerBookingCard(
    booking: Booking,
    isSubmitting: Boolean,
    onApprove: () -> Unit,
    onReject: () -> Unit,
    onApproveMoveOut: () -> Unit,
    onRejectMoveOut: () -> Unit,
    onApproveExtension: () -> Unit,
    onRejectExtension: () -> Unit,
    onConfirmVacated: () -> Unit
) {
    val isPending =
        booking.status == BookingStatus.PENDING.name &&
                booking.ownerDecisionStatus == "PENDING"

    val hasPendingMoveOut =
        booking.moveOutRequestStatus == MoveOutRequestStatus.PENDING.name

    val hasPendingExtension =
        booking.extensionRequestStatus == ExtensionRequestStatus.PENDING.name

    val approvedMoveOutDate = runCatching {
        LocalDate.parse(booking.approvedMoveOutDate)
    }.getOrNull()

    val canConfirmEarlyVacancy =
        booking.status == BookingStatus.APPROVED.name &&
                booking.actualVacatedDate.isBlank() &&
                booking.moveOutRequestStatus == MoveOutRequestStatus.APPROVED.name &&
                approvedMoveOutDate != null &&
                !LocalDate.now().isAfter(approvedMoveOutDate)

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = booking.studentName.ifBlank { "Student" },
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )

                Text(
                    text = booking.status,
                    color = when (booking.status) {

                        BookingStatus.CANCELLED.name -> Color(0xFF8E44AD)
                        BookingStatus.REJECTED.name -> MaterialTheme.colorScheme.error
                        BookingStatus.COMPLETED.name -> Color(0xFFFFE16E)
                        BookingStatus.APPROVED.name -> Color(0xFFA1FC88)
                        else -> MaterialTheme.colorScheme.tertiary
                    },
                    fontWeight = FontWeight.Bold
                )
            }

            Text(
                "${booking.propertyName.ifBlank { "Property" }} • Room ${booking.roomNumber.ifBlank { "—" }} • Bed ${booking.bedNumber.ifBlank { "—" }}",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                "₹${booking.monthlyRent.toInt()} / month • Move-in ${booking.moveInDate.takeIf { it.isNotBlank() }?.let(::displayDate) ?: "Not recorded"}",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium
            )
            val contactDetails = listOf(
                booking.studentPhone.takeIf { it.isNotBlank() },
                booking.studentEmail.takeIf { it.isNotBlank() }
            ).filterNotNull().joinToString(" • ")
            if (contactDetails.isNotBlank()) {
                Text(contactDetails, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }

            if (isPending) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Button(
                        onClick = onApprove,
                        enabled = !isSubmitting,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Approve")
                    }

                    OutlinedButton(
                        onClick = onReject,
                        enabled = !isSubmitting,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Reject")
                    }
                }
            }

            if (booking.status == BookingStatus.APPROVED.name &&
                (hasPendingMoveOut ||
                        booking.moveOutRequestStatus == MoveOutRequestStatus.APPROVED.name ||
                        booking.actualVacatedDate.isNotBlank())
            ) {
                if (booking.requestedMoveOutDate.isNotBlank()) {
                    Text("Requested move-out date: ${displayDate(booking.requestedMoveOutDate)}")
                }

                if (booking.approvedMoveOutDate.isNotBlank()) {
                    Text("Approved move-out date: ${displayDate(booking.approvedMoveOutDate)}")

                    Text(
                        "Bed expected to be available from: " +
                                displayDate(booking.bedAvailableFrom.ifBlank {
                                    runCatching {
                                        LocalDate.parse(booking.approvedMoveOutDate)
                                            .plusDays(1)
                                            .toString()
                                    }.getOrDefault("Not set")
                                })
                    )
                }

                if (hasPendingMoveOut) {
                    Text(
                        "The student is waiting for your move-out decision.",
                        color = MaterialTheme.colorScheme.primary,
                        style = MaterialTheme.typography.bodySmall
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Button(
                            onClick = onApproveMoveOut,
                            enabled = !isSubmitting,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Approve Move-out")
                        }

                        OutlinedButton(
                            onClick = onRejectMoveOut,
                            enabled = !isSubmitting,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Reject")
                        }
                    }
                }

                if (booking.moveOutRequestStatus == MoveOutRequestStatus.APPROVED.name) {
                    Text(
                        "Extension request: ${booking.extensionRequestStatus}",
                        fontWeight = FontWeight.SemiBold
                    )

                    if (booking.requestedExtensionMoveOutDate.isNotBlank()) {
                        Text(
                            "Proposed extended move-out date: " +
                                    displayDate(booking.requestedExtensionMoveOutDate)
                        )
                    }

                    if (booking.requestedExtensionDays > 0) {
                        Text(
                            "Additional days requested: ${booking.requestedExtensionDays}"
                        )
                    }

                    if (hasPendingExtension) {
                        Text(
                            "The current approved move-out date remains unchanged until you approve this extension.",
                            color = MaterialTheme.colorScheme.primary,
                            style = MaterialTheme.typography.bodySmall
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Button(
                                onClick = onApproveExtension,
                                enabled = !isSubmitting,
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("Approve Extension")
                            }

                            OutlinedButton(
                                onClick = onRejectExtension,
                                enabled = !isSubmitting,
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("Reject")
                            }
                        }
                    }

                    if (booking.extensionRequestStatus == ExtensionRequestStatus.APPROVED.name) {
                        Text(
                            "Extension approved. New move-out date: " +
                                    displayDate(booking.approvedMoveOutDate),
                            color = MaterialTheme.colorScheme.primary
                        )
                    }

                    if (booking.extensionRequestStatus == ExtensionRequestStatus.REJECTED.name) {
                        Text(
                            "The latest extension request was rejected. The previous approved move-out date is unchanged.",
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }

                if (booking.actualVacatedDate.isNotBlank()) {
                    Text(
                        "Early vacancy confirmed on: ${displayDate(booking.actualVacatedDate)}",
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.SemiBold
                    )

                    Text("Bed availability date: ${displayDate(booking.bedAvailableFrom)}")
                } else if (canConfirmEarlyVacancy) {
                    OutlinedButton(
                        onClick = onConfirmVacated,
                        enabled = !isSubmitting,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Confirm Student Vacated Today")
                    }

                    Text(
                        "Use this only after the student has actually vacated. The bed becomes available the next calendar day.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}
