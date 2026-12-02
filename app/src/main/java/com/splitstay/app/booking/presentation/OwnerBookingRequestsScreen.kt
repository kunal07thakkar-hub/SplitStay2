
package com.splitstay.app.booking.presentation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.splitstay.app.booking.data.BedInquiry
import com.splitstay.app.booking.data.BedInquiryStatus
import com.splitstay.app.booking.data.Booking
import com.splitstay.app.booking.data.BookingStatus
import com.splitstay.app.booking.data.MoveOutRequestStatus
import com.splitstay.app.booking.data.ExtensionRequestStatus
import java.time.LocalDate

private data class OwnerBedGroupKey(
    val propertyId: String,
    val roomId: String,
    val bedId: String
) {
    val stableKey: String
        get() = "$propertyId|$roomId|$bedId"
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OwnerBookingRequestsScreen(
    viewModel: BookingViewModel,
    onBack: () -> Unit
) {
    val state by viewModel.uiState.collectAsState()

    LaunchedEffect(Unit) {
        viewModel.observeOwnerBookings()
        viewModel.observeOwnerBedInquiries()
    }

    val isRefreshing = state.isLoading || state.isLoadingOwnerInquiries

    val groupedBedKeys = remember(
        state.bookings,
        state.ownerBedInquiries
    ) {
        val bookingKeys = state.bookings.mapNotNull { booking ->
            if (
                booking.propertyId.isBlank() ||
                booking.roomId.isBlank() ||
                booking.bedId.isBlank()
            ) {
                null
            } else {
                OwnerBedGroupKey(
                    propertyId = booking.propertyId,
                    roomId = booking.roomId,
                    bedId = booking.bedId
                )
            }
        }

        val inquiryKeys = state.ownerBedInquiries.mapNotNull { inquiry ->
            if (
                inquiry.propertyId.isBlank() ||
                inquiry.roomId.isBlank() ||
                inquiry.bedId.isBlank()
            ) {
                null
            } else {
                OwnerBedGroupKey(
                    propertyId = inquiry.propertyId,
                    roomId = inquiry.roomId,
                    bedId = inquiry.bedId
                )
            }
        }

        (bookingKeys + inquiryKeys)
            .distinct()
            .sortedWith(
                compareBy<OwnerBedGroupKey> { key ->
                    state.bookings.firstOrNull {
                        it.propertyId == key.propertyId &&
                                it.roomId == key.roomId &&
                                it.bedId == key.bedId
                    }?.propertyName.orEmpty()
                }
                    .thenBy { it.roomId }
                    .thenBy { it.bedId }
            )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Booking Requests") },
                navigationIcon = {
                    OutlinedButton(
                        onClick = onBack,
                        modifier = Modifier.padding(start = 8.dp)
                    ) {
                        Text("Back")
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
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(16.dp)
            ) {
                Text(
                    text = "All requests are organized by property, room and bed.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Text(
                    text = "Booking decisions and inquiry replies update the same Firestore records shown in Room & Bed Management.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Spacer(modifier = Modifier.height(12.dp))

                state.message?.let {
                    Text(
                        text = it,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(vertical = 8.dp)
                    )
                }

                state.error?.let {
                    Text(
                        text = it,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(vertical = 8.dp)
                    )
                }

                state.ownerInquiryError?.let {
                    Text(
                        text = it,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(vertical = 8.dp)
                    )
                }

                when {
                    (state.isLoading || state.isLoadingOwnerInquiries) &&
                            groupedBedKeys.isEmpty() -> {
                        CircularProgressIndicator(
                            modifier = Modifier.padding(24.dp)
                        )
                    }

                    groupedBedKeys.isEmpty() -> {
                        Text(
                            text = "No booking requests or bed inquiries found yet.",
                            modifier = Modifier.padding(top = 24.dp),
                            style = MaterialTheme.typography.bodyLarge
                        )
                    }

                    else -> {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            items(
                                items = groupedBedKeys,
                                key = { it.stableKey }
                            ) { bedKey ->

                                val bedBookings = state.bookings.filter { booking ->
                                    booking.propertyId == bedKey.propertyId &&
                                            booking.roomId == bedKey.roomId &&
                                            booking.bedId == bedKey.bedId
                                }

                                val bedInquiries =
                                    state.ownerBedInquiries.filter { inquiry ->
                                        inquiry.propertyId == bedKey.propertyId &&
                                                inquiry.roomId == bedKey.roomId &&
                                                inquiry.bedId == bedKey.bedId
                                    }

                                val propertyName =
                                    bedBookings.firstOrNull()?.propertyName
                                        ?: bedInquiries.firstOrNull()?.propertyName
                                        ?: "Property"

                                val roomNumber =
                                    bedBookings.firstOrNull()?.roomNumber
                                        ?: bedInquiries.firstOrNull()?.roomNumber
                                        ?: bedKey.roomId

                                val bedNumber =
                                    bedBookings.firstOrNull()?.bedNumber
                                        ?: bedInquiries.firstOrNull()?.bedNumber
                                        ?: bedKey.bedId

                                Card(
                                    modifier = Modifier.fillMaxWidth(),
                                    colors = CardDefaults.cardColors(
                                        containerColor = MaterialTheme.colorScheme.surface
                                    ),
                                    elevation = CardDefaults.cardElevation(
                                        defaultElevation = 2.dp
                                    )
                                ) {
                                    Column(
                                        modifier = Modifier.padding(14.dp),
                                        verticalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Text(
                                            propertyName,
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold
                                        )

                                        Text(
                                            "Room $roomNumber • Bed $bedNumber",
                                            style = MaterialTheme.typography.bodyMedium
                                        )

                                        Text(
                                            "Current Occupant Requests",
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold
                                        )

                                        val occupantBookings = bedBookings.filter {
                                            it.status == BookingStatus.APPROVED.name
                                        }

                                        if (occupantBookings.isEmpty()) {
                                            Text(
                                                "No active approved occupant booking for this bed."
                                            )
                                        } else {
                                            occupantBookings.forEach { booking ->
                                                OwnerBookingCard(
                                                    booking = booking,
                                                    isSubmitting = state.isSubmitting,
                                                    onApprove = {
                                                        viewModel.approveBooking(booking.id)
                                                    },
                                                    onReject = {
                                                        viewModel.rejectBooking(booking.id)
                                                    },
                                                    onApproveMoveOut = {
                                                        viewModel.approveMoveOutRequest(
                                                            booking.id
                                                        )
                                                    },
                                                    onRejectMoveOut = {
                                                        viewModel.rejectMoveOutRequest(
                                                            booking.id
                                                        )
                                                    },
                                                    onApproveExtension = {
                                                        viewModel.approveExtensionRequest(
                                                            booking.id
                                                        )
                                                    },
                                                    onRejectExtension = {
                                                        viewModel.rejectExtensionRequest(
                                                            booking.id
                                                        )
                                                    },
                                                    onConfirmVacated = {
                                                        viewModel.confirmStudentVacated(
                                                            bookingId = booking.id,
                                                            actualVacatedDate =
                                                                LocalDate.now().toString()
                                                        )
                                                    }
                                                )
                                            }
                                        }

                                        val pendingBookings = bedBookings.filter {
                                            it.status == BookingStatus.PENDING.name
                                        }

                                        if (pendingBookings.isNotEmpty()) {
                                            Text(
                                                "New Move-in Booking Requests",
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.Bold
                                            )

                                            pendingBookings.forEach { booking ->
                                                OwnerBookingCard(
                                                    booking = booking,
                                                    isSubmitting = state.isSubmitting,
                                                    onApprove = {
                                                        viewModel.approveBooking(booking.id)
                                                    },
                                                    onReject = {
                                                        viewModel.rejectBooking(booking.id)
                                                    },
                                                    onApproveMoveOut = {
                                                        viewModel.approveMoveOutRequest(
                                                            booking.id
                                                        )
                                                    },
                                                    onRejectMoveOut = {
                                                        viewModel.rejectMoveOutRequest(
                                                            booking.id
                                                        )
                                                    },
                                                    onApproveExtension = {
                                                        viewModel.approveExtensionRequest(
                                                            booking.id
                                                        )
                                                    },
                                                    onRejectExtension = {
                                                        viewModel.rejectExtensionRequest(
                                                            booking.id
                                                        )
                                                    },
                                                    onConfirmVacated = {
                                                        viewModel.confirmStudentVacated(
                                                            bookingId = booking.id,
                                                            actualVacatedDate =
                                                                LocalDate.now().toString()
                                                        )
                                                    }
                                                )
                                            }
                                        }

                                        val historyBookings = bedBookings.filter {
                                            it.status != BookingStatus.APPROVED.name &&
                                                    it.status != BookingStatus.PENDING.name
                                        }

                                        if (historyBookings.isNotEmpty()) {
                                            Text(
                                                "Previous Booking Records",
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.Bold
                                            )

                                            historyBookings.forEach { booking ->
                                                OwnerBookingCard(
                                                    booking = booking,
                                                    isSubmitting = state.isSubmitting,
                                                    onApprove = {
                                                        viewModel.approveBooking(booking.id)
                                                    },
                                                    onReject = {
                                                        viewModel.rejectBooking(booking.id)
                                                    },
                                                    onApproveMoveOut = {
                                                        viewModel.approveMoveOutRequest(
                                                            booking.id
                                                        )
                                                    },
                                                    onRejectMoveOut = {
                                                        viewModel.rejectMoveOutRequest(
                                                            booking.id
                                                        )
                                                    },
                                                    onApproveExtension = {
                                                        viewModel.approveExtensionRequest(
                                                            booking.id
                                                        )
                                                    },
                                                    onRejectExtension = {
                                                        viewModel.rejectExtensionRequest(
                                                            booking.id
                                                        )
                                                    },
                                                    onConfirmVacated = {
                                                        viewModel.confirmStudentVacated(
                                                            bookingId = booking.id,
                                                            actualVacatedDate =
                                                                LocalDate.now().toString()
                                                        )
                                                    }
                                                )
                                            }
                                        }

                                        Text(
                                            "New Bed Requests",
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold
                                        )

                                        Text(
                                            "These are inquiries from prospective students. They do not reserve or lock the bed.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )

                                        if (
                                            state.isLoadingOwnerInquiries &&
                                            bedInquiries.isEmpty()
                                        ) {
                                            CircularProgressIndicator()
                                        } else if (bedInquiries.isEmpty()) {
                                            Text(
                                                "No prospective-student inquiries for this bed."
                                            )
                                        } else {
                                            bedInquiries.forEach { inquiry ->
                                                OwnerBedInquiryCard(
                                                    inquiry = inquiry,
                                                    isSubmitting = state.isSubmitting,
                                                    onUpdate = { status, reply ->
                                                        viewModel.updateBedInquiry(
                                                            inquiryId = inquiry.id,
                                                            status = status,
                                                            ownerReply = reply
                                                        )
                                                    }
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun OwnerBedInquiryCard(
    inquiry: BedInquiry,
    isSubmitting: Boolean,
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
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                inquiry.studentName.ifBlank { "Student" },
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold
            )

            Text("Preferred move-in: ${inquiry.requestedMoveInDate}")
            Text(
                "Expected bed availability: " +
                        inquiry.expectedAvailableDate.ifBlank { "Not yet confirmed" }
            )
            Text("Phone: ${inquiry.studentPhone.ifBlank { "Not provided" }}")
            Text("Email: ${inquiry.studentEmail.ifBlank { "Not provided" }}")

            if (inquiry.message.isNotBlank()) {
                Text("Message: ${inquiry.message}")
            }

            Text(
                "Inquiry status: ${inquiry.status}",
                fontWeight = FontWeight.SemiBold
            )

            if (inquiry.ownerReply.isNotBlank()) {
                Text("Your reply: ${inquiry.ownerReply}")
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

            if (showReplyField) {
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
    val isPending = booking.status == BookingStatus.PENDING.name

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
                booking.moveOutRequestStatus ==
                MoveOutRequestStatus.APPROVED.name &&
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
                        BookingStatus.APPROVED.name ->
                            MaterialTheme.colorScheme.primary

                        BookingStatus.REJECTED.name ->
                            MaterialTheme.colorScheme.error

                        else ->
                            MaterialTheme.colorScheme.tertiary
                    },
                    fontWeight = FontWeight.Bold
                )
            }

            Text("Email: ${booking.studentEmail}")
            Text("Mobile: ${booking.studentPhone}")
            Text("Monthly rent: ₹${booking.monthlyRent.toInt()}")
            Text("Move-in date: ${booking.moveInDate.ifBlank { "Not recorded" }}")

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

            if (booking.status == BookingStatus.APPROVED.name) {
                Text(
                    "Move-out request: ${booking.moveOutRequestStatus}",
                    fontWeight = FontWeight.Bold
                )

                if (booking.requestedMoveOutDate.isNotBlank()) {
                    Text("Requested move-out date: ${booking.requestedMoveOutDate}")
                }

                if (booking.approvedMoveOutDate.isNotBlank()) {
                    Text("Approved move-out date: ${booking.approvedMoveOutDate}")

                    Text(
                        "Bed expected to be available from: " +
                                booking.bedAvailableFrom.ifBlank {
                                    runCatching {
                                        LocalDate.parse(booking.approvedMoveOutDate)
                                            .plusDays(1)
                                            .toString()
                                    }.getOrDefault("Not set")
                                }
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

                if (
                    booking.moveOutRequestStatus ==
                    MoveOutRequestStatus.APPROVED.name
                ) {
                    Text(
                        "Extension request: ${booking.extensionRequestStatus}",
                        fontWeight = FontWeight.SemiBold
                    )

                    if (booking.requestedExtensionMoveOutDate.isNotBlank()) {
                        Text(
                            "Proposed extended move-out date: " +
                                    booking.requestedExtensionMoveOutDate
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

                    if (
                        booking.extensionRequestStatus ==
                        ExtensionRequestStatus.APPROVED.name
                    ) {
                        Text(
                            "Extension approved. New move-out date: " +
                                    booking.approvedMoveOutDate,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }

                    if (
                        booking.extensionRequestStatus ==
                        ExtensionRequestStatus.REJECTED.name
                    ) {
                        Text(
                            "The latest extension request was rejected. The previous approved move-out date is unchanged.",
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }

                if (booking.actualVacatedDate.isNotBlank()) {
                    Text(
                        "Early vacancy confirmed on: ${booking.actualVacatedDate}",
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.SemiBold
                    )

                    Text("Bed availability date: ${booking.bedAvailableFrom}")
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
