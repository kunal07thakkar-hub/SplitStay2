
package com.splitstay.app.booking.presentation

import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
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
import com.splitstay.app.booking.data.Booking
import com.splitstay.app.booking.data.ExtensionRequestStatus
import com.splitstay.app.booking.data.MoveOutRequestStatus
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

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

    val today = LocalDate.now()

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
                    "Are you sure you want to cancel this booking request? " +
                            "The reserved bed will become available again."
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
                    text = "Earliest allowed move-out date: $earliestDate",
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
        val validDays = days != null && days in 1..365

        AlertDialog(
            onDismissRequest = {
                if (!state.isSubmitting) bookingForExtension = null
            },
            title = { Text("Request stay extension") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "Your currently approved move-out date is " +
                                booking.approvedMoveOutDate + "."
                    )
                    OutlinedTextField(
                        value = extensionDaysText,
                        onValueChange = { value ->
                            extensionDaysText = value.filter { it.isDigit() }
                        },
                        label = { Text("Additional days") },
                        supportingText = {
                            Text("Enter between 1 and 365 days.")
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
                                "Proposed new move-out date: $it",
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
                            modifier = Modifier.fillMaxSize(),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            items(
                                items = state.bookings,
                                key = { it.id }
                            ) { booking ->
                                StudentBookingCard(
                                    booking = booking,
                                    isSubmitting = state.isSubmitting,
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
    onCancelClick: () -> Unit,
    onMoveOutClick: () -> Unit,
    onExtensionClick: () -> Unit
) {
    val statusColor = when (booking.status) {
        "APPROVED" -> MaterialTheme.colorScheme.primary
        "REJECTED" -> MaterialTheme.colorScheme.error
        "CANCELLED" -> MaterialTheme.colorScheme.onSurfaceVariant
        else -> MaterialTheme.colorScheme.tertiary
    }

    val moveOutStatus = booking.moveOutRequestStatus
    val extensionStatus = booking.extensionRequestStatus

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
            Text("Move-in date: ${booking.moveInDate.ifBlank { "Not recorded" }}")

            Text(
                text = when (booking.status) {
                    "APPROVED" -> "Your booking has been approved."
                    "REJECTED" -> "This booking request was rejected."
                    "CANCELLED" ->
                        "You cancelled this booking request. The bed is available again."
                    "COMPLETED" -> "This stay has been completed."
                    else -> "Waiting for the property owner to respond."
                },
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall
            )

            if (booking.status == "PENDING") {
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
                            "Requested move-out date: ${booking.requestedMoveOutDate}",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }

                    MoveOutRequestStatus.APPROVED.name -> {
                        Text(
                            "Approved move-out date: ${booking.approvedMoveOutDate}",
                            style = MaterialTheme.typography.bodySmall
                        )
                        Text(
                            "The bed is expected to become available from: " +
                                    booking.bedAvailableFrom,
                            style = MaterialTheme.typography.bodySmall
                        )

                        if (booking.actualVacatedDate.isNotBlank()) {
                            Text(
                                "Owner confirmed actual vacancy on: " +
                                        booking.actualVacatedDate,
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
                                    booking.requestedExtensionMoveOutDate,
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
                                        booking.approvedMoveOutDate,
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
