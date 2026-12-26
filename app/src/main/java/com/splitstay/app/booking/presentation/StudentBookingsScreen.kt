
package com.splitstay.app.booking.presentation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.splitstay.app.booking.data.Booking
import com.splitstay.app.booking.data.ExtensionRequestStatus
import com.splitstay.app.booking.data.MoveOutRequestStatus
import com.splitstay.app.booking.data.OwnerDecisionStatus
import com.splitstay.app.booking.data.TokenPaymentAttemptStatus
import com.splitstay.app.booking.data.TokenPaymentStatus
import com.splitstay.app.booking.data.OwnerUpiProfile
import com.splitstay.app.booking.data.PaymentAttempt
import java.time.Instant
import java.time.LocalDate
import com.splitstay.app.util.displayDate
import java.time.ZoneOffset
import com.splitstay.app.util.displayDateTime

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StudentBookingsScreen(
    viewModel: BookingViewModel,
    onBack: () -> Unit
) {
    val state by viewModel.uiState.collectAsState()

    var bookingToCancel by remember { mutableStateOf<Booking?>(null) }
    var bookingForMoveOut by remember { mutableStateOf<Booking?>(null) }
    var bookingForExtension by remember { mutableStateOf<Booking?>(null) }
    var extensionDaysText by remember { mutableStateOf("7") }
    var expandedPaymentBookingId by remember { mutableStateOf<String?>(null) }
    var selectedStatusFilter by remember { mutableStateOf("All") }

    val today = LocalDate.now()
    val statusFilters = listOf("All", "Pending", "Approved", "Rejected", "Cancelled", "Completed")
    val orderedBookings = state.bookings.sortedWith(
        compareByDescending<Booking> {
            it.status == "APPROVED" ||
                    (it.status == "PENDING" && it.tokenPaymentStatus == TokenPaymentStatus.VERIFIED.name)
        }.thenByDescending { it.createdAt?.toDate()?.time ?: 0L }
    )
    val visibleBookings = orderedBookings.filter {
        selectedStatusFilter == "All" || it.status.equals(selectedStatusFilter, ignoreCase = true)
    }

    LaunchedEffect(Unit) {
        viewModel.observeStudentBookings()
    }

    if (bookingToCancel != null) {
        AlertDialog(
            onDismissRequest = {
                if (!state.isSubmitting) bookingToCancel = null
            },
            title = { Text("Cancel booking?") },
            text = {
                Text(
                    "Are you sure you want to cancel this booking? The booking will be cancelled first, and the bed will be released separately. Any token already paid is non-refundable and will be forfeited. No monthly rent is due for a cancellation before move-in."
                )
            },
            confirmButton = {
                TextButton(
                    enabled = !state.isSubmitting,
                    onClick = {
                        bookingToCancel?.let {
                            viewModel.cancelBooking(it.id)
                        }
                        bookingToCancel = null
                    }
                ) {
                    Text("Yes, cancel")
                }
            },
            dismissButton = {
                TextButton(
                    enabled = !state.isSubmitting,
                    onClick = { bookingToCancel = null }
                ) {
                    Text("Keep booking")
                }
            }
        )
    }

    if (bookingForMoveOut != null) {
        val booking = bookingForMoveOut!!
        val moveInDate = runCatching {
            LocalDate.parse(booking.moveInDate)
        }.getOrNull()

        val earliestDate = if (moveInDate != null) {
            maxOf(moveInDate.plusMonths(1), today.plusMonths(1))
        } else {
            today.plusMonths(1)
        }

        val moveOutPickerState = rememberDatePickerState(
            initialSelectedDateMillis = earliestDate
                .atStartOfDay(ZoneOffset.UTC)
                .toInstant()
                .toEpochMilli(),
            selectableDates = object : androidx.compose.material3.SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long): Boolean {
                    val date = Instant.ofEpochMilli(utcTimeMillis)
                        .atZone(ZoneOffset.UTC)
                        .toLocalDate()
                    return !date.isBefore(earliestDate)
                }
            }
        )

        DatePickerDialog(
            onDismissRequest = {
                if (!state.isSubmitting) bookingForMoveOut = null
            },
            confirmButton = {
                TextButton(
                    enabled = !state.isSubmitting &&
                            moveOutPickerState.selectedDateMillis != null,
                    onClick = {
                        val selectedDate = moveOutPickerState.selectedDateMillis
                            ?.let {
                                Instant.ofEpochMilli(it)
                                    .atZone(ZoneOffset.UTC)
                                    .toLocalDate()
                            }

                        if (selectedDate != null) {
                            viewModel.requestMoveOut(
                                bookingId = booking.id,
                                moveOutDate = selectedDate.toString()
                            )
                        }

                        bookingForMoveOut = null
                    }
                ) {
                    Text("Submit request")
                }
            },
            dismissButton = {
                TextButton(
                    enabled = !state.isSubmitting,
                    onClick = { bookingForMoveOut = null }
                ) {
                    Text("Cancel")
                }
            }
        ) {
            Column {
                Text(
                    text = "Request for move-out at least 1 month in advance.",
                    modifier = Modifier.padding(
                        start = 24.dp,
                        end = 24.dp,
                        top = 16.dp
                    ),
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.SemiBold
                )
                DatePicker(state = moveOutPickerState)
                Text(
                    text = "Earliest allowed move-out date: ${displayDate(earliestDate.toString())}",
                    modifier = Modifier.padding(
                        start = 24.dp,
                        end = 24.dp,
                        bottom = 12.dp
                    ),
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }
    }

    if (bookingForExtension != null) {
        val booking = bookingForExtension!!
        val days = extensionDaysText.toIntOrNull()
        val validDays = days != null && days in 1..7

        AlertDialog(
            onDismissRequest = {
                if (!state.isSubmitting) bookingForExtension = null
            },
            title = { Text("Request stay extension") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "Your currently approved move-out date is " +
                                displayDate(booking.approvedMoveOutDate) + "."
                    )
                    OutlinedTextField(
                        value = extensionDaysText,
                        onValueChange = { value ->
                            extensionDaysText = value.filter { it.isDigit() }
                        },
                        label = { Text("Additional days") },
                        supportingText = {
                            Text("Enter between 1 and 7 days.")
                        },
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Number
                        ),
                        singleLine = true,
                        enabled = !state.isSubmitting,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (validDays) {
                        val proposedDate = runCatching {
                            LocalDate.parse(booking.approvedMoveOutDate)
                                .plusDays(days!!.toLong())
                        }.getOrNull()

                        proposedDate?.let {
                            Text(
                                "Proposed new move-out date: ${displayDate(it.toString())}",
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                    Text(
                        "Your existing approved date will remain unchanged " +
                                "unless the owner approves this extension.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = !state.isSubmitting && validDays,
                    onClick = {
                        if (days != null) {
                            viewModel.requestExtension(
                                bookingId = booking.id,
                                additionalDays = days
                            )
                        }
                        bookingForExtension = null
                    }
                ) {
                    Text("Submit request")
                }
            },
            dismissButton = {
                TextButton(
                    enabled = !state.isSubmitting,
                    onClick = { bookingForExtension = null }
                ) {
                    Text("Cancel")
                }
            }
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("My Bookings") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Default.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {}
            )
        }
    ) { paddingValues ->
        PullToRefreshBox(
            isRefreshing = state.isLoading,
            onRefresh = {
                viewModel.observeStudentBookings()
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
                    text = "Your booking requests and their latest status",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = "Your latest confirmed stay appears first. Earlier, cancelled and completed bookings remain here as history.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Spacer(modifier = Modifier.height(12.dp))

                Text("Filter bookings", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                androidx.compose.foundation.layout.Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    statusFilters.forEach { filter ->
                        val count = if (filter == "All") {
                            state.bookings.size
                        } else {
                            state.bookings.count { it.status.equals(filter, ignoreCase = true) }
                        }
                        FilterChip(
                            selected = selectedStatusFilter == filter,
                            onClick = { selectedStatusFilter = filter },
                            label = { Text("$filter ($count)") }
                        )
                    }
                }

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

                when {
                    state.isLoading && state.bookings.isEmpty() -> {
                        CircularProgressIndicator(
                            modifier = Modifier.padding(24.dp)
                        )
                    }

                    state.bookings.isEmpty() -> {
                        Text(
                            text = "You haven't made any booking requests yet.",
                            modifier = Modifier.padding(top = 24.dp),
                            style = MaterialTheme.typography.bodyLarge
                        )
                    }

                    else -> {
                        LazyColumn(
                            modifier = Modifier.weight(1f).fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            if (visibleBookings.isEmpty()) {
                                item {
                                    Text(
                                        "No " + selectedStatusFilter.lowercase() + " bookings found.",
                                        modifier = Modifier.padding(vertical = 20.dp),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            items(
                                items = visibleBookings,
                                key = { it.id }
                            ) { booking ->
                                StudentBookingCard(
                                    booking = booking,
                                    isSubmitting = state.isSubmitting,
                                    isPaymentExpanded =
                                        expandedPaymentBookingId == booking.id,
                                    ownerUpiProfile = state.ownerUpiProfile,
                                    paymentAttempts = state.paymentAttempts,
                                    onLoadPaymentDetails = {
                                        expandedPaymentBookingId = booking.id
                                        viewModel.loadOwnerUpiProfile(booking.ownerId)
                                        viewModel.observePaymentAttempts(booking.id)
                                    },
                                    onTogglePaymentDetails = {
                                        if (expandedPaymentBookingId == booking.id) {
                                            expandedPaymentBookingId = null
                                        } else {
                                            expandedPaymentBookingId = booking.id
                                            viewModel.loadOwnerUpiProfile(booking.ownerId)
                                            viewModel.observePaymentAttempts(booking.id)
                                        }
                                    },
                                    onSubmitPayment = { utr, proofUrl ->
                                        viewModel.submitTokenPayment(
                                            bookingId = booking.id,
                                            utr = utr,
                                            proofImageUrl = proofUrl.ifBlank { null }
                                        )
                                    },
                                    onCancelClick = {
                                        bookingToCancel = booking
                                    },
                                    onMoveOutClick = {
                                        viewModel.clearMessages()
                                        bookingForMoveOut = booking
                                    },
                                    onExtensionClick = {
                                        viewModel.clearMessages()
                                        extensionDaysText = "7"
                                        bookingForExtension = booking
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

@Composable
private fun StudentBookingCard(
    booking: Booking,
    isSubmitting: Boolean,
    isPaymentExpanded: Boolean,
    ownerUpiProfile: OwnerUpiProfile?,
    paymentAttempts: List<PaymentAttempt>,
    onLoadPaymentDetails: () -> Unit,
    onTogglePaymentDetails: () -> Unit,
    onSubmitPayment: (String, String) -> Unit,
    onCancelClick: () -> Unit,
    onMoveOutClick: () -> Unit,
    onExtensionClick: () -> Unit
) {
    var utrText by remember(booking.id) { mutableStateOf("") }
    var proofUrlText by remember(booking.id) { mutableStateOf("") }

    val statusColor = when (booking.status) {
        "APPROVED" -> MaterialTheme.colorScheme.secondaryContainer
        "REJECTED" -> MaterialTheme.colorScheme.error
        "CANCELLED" -> MaterialTheme.colorScheme.onSurfaceVariant
        "COMPLETED" -> MaterialTheme.colorScheme.secondaryContainer
        else -> MaterialTheme.colorScheme.tertiary
    }

    val moveOutStatus = booking.moveOutRequestStatus
    val extensionStatus = booking.extensionRequestStatus

    val requiresTokenPayment =
        booking.status == "PENDING" &&
                booking.ownerDecisionStatus == OwnerDecisionStatus.APPROVED.name &&
                booking.tokenPaymentStatus == TokenPaymentStatus.PENDING.name

    // Cancellation is permitted before move-in for pending or approved bookings.
    // A submitted token payment must first be verified or rejected by the owner.
    val canCancelBooking =
        booking.status in listOf("PENDING", "APPROVED") &&
                booking.ownerDecisionStatus in listOf(
            OwnerDecisionStatus.PENDING.name,
            OwnerDecisionStatus.APPROVED.name
        ) &&
                booking.tokenPaymentStatus in listOf(
            TokenPaymentStatus.NOT_STARTED.name,
            TokenPaymentStatus.PENDING.name,
            TokenPaymentStatus.VERIFIED.name
        ) &&
                booking.tokenPaymentAttemptStatus !=
                TokenPaymentAttemptStatus.SUBMITTED.name &&
                booking.moveInDateAt?.toDate()
                    ?.after(java.util.Date()) == true

    val paymentAwaitingVerification =
        booking.status in listOf("PENDING", "APPROVED") &&
                booking.tokenPaymentAttemptStatus ==
                TokenPaymentAttemptStatus.SUBMITTED.name &&
                booking.moveInDateAt?.toDate()
                    ?.after(java.util.Date()) == true

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = booking.propertyName.ifBlank { "Property booking" },
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )

            Text(
                text = booking.status,
                color = statusColor,
                fontWeight = FontWeight.Bold
            )

            Text("Room: ${booking.roomNumber}")
            Text("Bed: ${booking.bedNumber}")
            Text("Monthly rent: ₹${booking.monthlyRent.toInt()}")
            Text("Move-in date: ${booking.moveInDate.takeIf { it.isNotBlank() }?.let(::displayDate) ?: "Not recorded"}")
            booking.createdAt?.let { createdAt ->
                Text(
                    "Booking requested: ${displayDateTime(createdAt.toDate())}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            booking.tokenPaidAt?.let { paidAt ->
                Text(
                    "Token verified: ${displayDateTime(paidAt.toDate())}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }

            val moveInDateValue = runCatching {
                LocalDate.parse(booking.moveInDate)
            }.getOrNull()
            val daysUntilMoveIn = moveInDateValue?.let {
                java.time.temporal.ChronoUnit.DAYS.between(LocalDate.now(), it)
            }
            if (booking.status == "APPROVED" &&
                daysUntilMoveIn != null && daysUntilMoveIn in 0L..7L
            ) {
                Text(
                    "Move-in reminder: your stay starts in ${daysUntilMoveIn} day(s).",
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.SemiBold
                )
            }

            val moveOutDateValue = runCatching {
                LocalDate.parse(booking.approvedMoveOutDate)
            }.getOrNull()
            val daysUntilMoveOut = moveOutDateValue?.let {
                java.time.temporal.ChronoUnit.DAYS.between(LocalDate.now(), it)
            }
            if (booking.status == "APPROVED" &&
                daysUntilMoveOut != null && daysUntilMoveOut in 0L..7L
            ) {
                Text(
                    "Move-out reminder: your approved date is in ${daysUntilMoveOut} day(s).",
                    color = MaterialTheme.colorScheme.tertiary,
                    fontWeight = FontWeight.SemiBold
                )
            }

            Text(
                text = when {
                    booking.status == "APPROVED" ->
                        "Your booking and token payment have been approved."
                    booking.tokenPaymentStatus == TokenPaymentStatus.EXPIRED.name ->
                        "The token payment deadline expired. This booking was closed and its bed released."
                    booking.status == "REJECTED" ->
                        "The owner has declined your booking request. You can request another available bed."
                    booking.status == "CANCELLED" ->
                        "You cancelled this booking request. Bed availability is updated separately."
                    booking.status == "COMPLETED" ->
                        "This stay has been completed."
                    requiresTokenPayment ->
                        "The owner approved your booking request. Complete the token payment to confirm your booking."
                    else ->
                        "Waiting for the property owner to respond."
                },
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall
            )

            if (requiresTokenPayment) {
                Spacer(modifier = Modifier.height(4.dp))

                Text(
                    "Token payment required",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )

                Text("Token amount: ₹${booking.tokenAmount.toInt()}")

                booking.tokenPaymentDeadline?.let { deadline ->
                    Text(
                        "Payment deadline: ${
                            displayDateTime(deadline.toDate())
                        }",
                        style = MaterialTheme.typography.bodySmall
                    )
                }

                Text(
                    "Your bed remains reserved while payment is pending. " +
                            "The booking is confirmed only after the owner verifies your payment.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                OutlinedButton(
                    onClick = onTogglePaymentDetails,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        if (isPaymentExpanded) {
                            "Hide payment details"
                        } else {
                            "View payment details"
                        }
                    )
                }

                if (isPaymentExpanded) {
                    PaymentSubmissionSection(
                        booking = booking,
                        ownerUpiProfile = ownerUpiProfile,
                        paymentAttempts = paymentAttempts,
                        isSubmitting = isSubmitting,
                        utrText = utrText,
                        onUtrChange = { utrText = it },
                        proofUrlText = proofUrlText,
                        onProofUrlChange = { proofUrlText = it },
                        onSubmitPayment = {
                            onSubmitPayment(
                                utrText.trim(),
                                proofUrlText.trim()
                            )
                            utrText = ""
                            proofUrlText = ""
                        }
                    )
                }
            }

            if (booking.tokenPaymentStatus == TokenPaymentStatus.VERIFIED.name) {
                Text(
                    "Token payment verified.",
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.SemiBold
                )
            }

            if (canCancelBooking) {
                Button(
                    onClick = onCancelClick,
                    enabled = !isSubmitting,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        if (isSubmitting) "Please wait..." else "Cancel Booking"
                    )
                }
            }

            if (paymentAwaitingVerification) {
                Text(
                    "Your token payment is awaiting owner verification. " +
                            "Ask the owner to verify or reject it before cancelling.",
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall
                )
            }

            if (booking.status == "APPROVED") {
                Text(
                    text = "Move-out request: $moveOutStatus",
                    fontWeight = FontWeight.SemiBold,
                    color = when (moveOutStatus) {
                        MoveOutRequestStatus.APPROVED.name ->
                            MaterialTheme.colorScheme.primary
                        MoveOutRequestStatus.REJECTED.name ->
                            MaterialTheme.colorScheme.error
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    }
                )

                when (moveOutStatus) {
                    MoveOutRequestStatus.PENDING.name -> {
                        Text(
                            "Your move-out request is waiting for owner approval.",
                            style = MaterialTheme.typography.bodySmall
                        )
                        Text(
                            "Requested move-out date: ${displayDate(booking.requestedMoveOutDate)}",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }

                    MoveOutRequestStatus.APPROVED.name -> {
                        Text(
                            "Approved move-out date: ${displayDate(booking.approvedMoveOutDate)}",
                            style = MaterialTheme.typography.bodySmall
                        )
                        Text(
                            "The bed is expected to become available from: " +
                                    displayDate(booking.bedAvailableFrom),
                            style = MaterialTheme.typography.bodySmall
                        )

                        if (booking.actualVacatedDate.isNotBlank()) {
                            Text(
                                "Owner confirmed actual vacancy on: " +
                                        displayDate(booking.actualVacatedDate),
                                color = MaterialTheme.colorScheme.primary,
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }

                    MoveOutRequestStatus.REJECTED.name -> {
                        Text(
                            "Your previous move-out request was rejected. " +
                                    "You can submit another request.",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }

                if (moveOutStatus == MoveOutRequestStatus.NONE.name ||
                    moveOutStatus == MoveOutRequestStatus.REJECTED.name
                ) {
                    Text(
                        "Request for move-out at least 1 month in advance.",
                        color = MaterialTheme.colorScheme.primary,
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.SemiBold
                    )

                    Button(
                        onClick = onMoveOutClick,
                        enabled = !isSubmitting,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Request Move-out")
                    }
                }

                if (moveOutStatus == MoveOutRequestStatus.APPROVED.name &&
                    booking.actualVacatedDate.isBlank()
                ) {
                    Spacer(modifier = Modifier.height(4.dp))

                    Text(
                        "Extension request: $extensionStatus",
                        fontWeight = FontWeight.SemiBold,
                        color = when (extensionStatus) {
                            ExtensionRequestStatus.APPROVED.name ->
                                MaterialTheme.colorScheme.primary
                            ExtensionRequestStatus.REJECTED.name ->
                                MaterialTheme.colorScheme.error
                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )

                    if (booking.requestedExtensionMoveOutDate.isNotBlank()) {
                        Text(
                            "Proposed extended move-out date: " +
                                    displayDate(booking.requestedExtensionMoveOutDate),
                            style = MaterialTheme.typography.bodySmall
                        )
                    }

                    if (booking.requestedExtensionDays > 0) {
                        Text(
                            "Additional days requested: " +
                                    booking.requestedExtensionDays,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }

                    when (extensionStatus) {
                        ExtensionRequestStatus.PENDING.name -> {
                            Text(
                                "Waiting for the owner. Your existing approved " +
                                        "move-out date has not changed.",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }

                        ExtensionRequestStatus.APPROVED.name -> {
                            Text(
                                "Your extension was approved. New move-out date: " +
                                        displayDate(booking.approvedMoveOutDate),
                                color = MaterialTheme.colorScheme.primary,
                                style = MaterialTheme.typography.bodySmall
                            )
                        }

                        ExtensionRequestStatus.REJECTED.name -> {
                            Text(
                                "Your extension request was rejected. " +
                                        "Your previous approved move-out date remains unchanged.",
                                color = MaterialTheme.colorScheme.error,
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }

                    if (extensionStatus != ExtensionRequestStatus.PENDING.name) {
                        Button(
                            onClick = onExtensionClick,
                            enabled = !isSubmitting,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Request Stay Extension")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PaymentSubmissionSection(
    booking: Booking,
    ownerUpiProfile: OwnerUpiProfile?,
    paymentAttempts: List<PaymentAttempt>,
    isSubmitting: Boolean,
    utrText: String,
    onUtrChange: (String) -> Unit,
    proofUrlText: String,
    onProofUrlChange: (String) -> Unit,
    onSubmitPayment: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            "Payment instructions",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold
        )

        if (ownerUpiProfile == null) {
            Text(
                "Owner payment details are not available yet. Please contact the property owner.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall
            )
        } else {
            Text("Payee name: ${ownerUpiProfile.payeeName}")
            Text("UPI ID: ${ownerUpiProfile.upiId}")
            Text(
                "These payment details are provided by the owner and are not independently bank-verified. Check the payee name in your UPI app before paying.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            ownerUpiProfile.qrImageUrl
                ?.trim()
                ?.takeIf { it.startsWith("https://", ignoreCase = true) ||
                        it.startsWith("http://", ignoreCase = true) }
                ?.let { qrImageUrl ->
                    AsyncImage(
                        model = qrImageUrl,
                        contentDescription = "Owner's UPI payment QR code",
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(220.dp)
                    )
                }
        }

        Text(
            "After paying, enter the UTR/reference number from your UPI or bank transaction. " +
                    "The screenshot URL is optional.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        OutlinedTextField(
            value = utrText,
            onValueChange = onUtrChange,
            label = { Text("UPI / bank UTR (required)") },
            placeholder = { Text("Enter transaction reference number") },
            singleLine = true,
            enabled = !isSubmitting,
            modifier = Modifier.fillMaxWidth()
        )

        OutlinedTextField(
            value = proofUrlText,
            onValueChange = onProofUrlChange,
            label = { Text("Payment screenshot URL (optional)") },
            placeholder = { Text("Paste hosted image URL") },
            supportingText = {
                Text("A screenshot is supporting evidence only. It does not confirm payment.")
            },
            enabled = !isSubmitting,
            modifier = Modifier.fillMaxWidth()
        )

        Button(
            onClick = onSubmitPayment,
            enabled = !isSubmitting && utrText.isNotBlank(),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                if (isSubmitting) "Submitting..." else "Submit payment details"
            )
        }

        if (paymentAttempts.isNotEmpty()) {
            Spacer(modifier = Modifier.height(4.dp))

            Text(
                "Payment submission history",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold
            )

            paymentAttempts.forEach { attempt ->
                PaymentAttemptItem(attempt = attempt)
            }
        }

        if (booking.tokenPaymentAttemptStatus ==
            TokenPaymentAttemptStatus.SUBMITTED.name
        ) {
            Text(
                "Your payment details have been submitted. Wait for the owner to verify the transaction.",
                color = MaterialTheme.colorScheme.primary,
                style = MaterialTheme.typography.bodySmall
            )
        }
    }
}

@Composable
private fun PaymentAttemptItem(
    attempt: PaymentAttempt
) {
    val attemptColor = when (attempt.status) {
        TokenPaymentAttemptStatus.VERIFIED.name ->
            MaterialTheme.colorScheme.primary
        TokenPaymentAttemptStatus.REJECTED.name ->
            MaterialTheme.colorScheme.error
        else -> MaterialTheme.colorScheme.tertiary
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant
        )
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            if (attempt.status == TokenPaymentAttemptStatus.VERIFIED.name) {
                Text(
                    "Verified payment receipt",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
            }
            Text(
                "Status: ${attempt.status}",
                color = attemptColor,
                fontWeight = FontWeight.Bold
            )
            Text("Amount: ₹${attempt.amount.toInt()}")
            Text("UTR / bank reference: ${attempt.utr}")

            attempt.submittedAt?.let {
                Text(
                    "Submitted: ${
                        displayDateTime(it.toDate())
                    }",
                    style = MaterialTheme.typography.bodySmall
                )
            }

            if (attempt.status == TokenPaymentAttemptStatus.VERIFIED.name) {
                attempt.verifiedAt?.let {
                    Text(
                        "Verified on: ${displayDateTime(it.toDate())}",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                Text(
                    "Verification confirmed by the property owner.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }

            if (!attempt.rejectionReason.isNullOrBlank()) {
                Text(
                    "Owner's reason: ${attempt.rejectionReason}",
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall
                )
            }

            if (attempt.status == TokenPaymentAttemptStatus.SUBMITTED.name) {
                Text(
                    "Awaiting owner verification. Your booking is not confirmed yet.",
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }
    }
}
