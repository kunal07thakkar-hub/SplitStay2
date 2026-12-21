
package com.splitstay.app.student.presentation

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
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.splitstay.app.room.data.Bed
import com.splitstay.app.room.data.BedStatus
import com.splitstay.app.util.displayDate
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StudentBedsScreen(
    propertyId: String,
    roomId: String,
    roomNumber: String,
    beds: List<Bed>,
    bookings: List<com.splitstay.app.booking.data.Booking> = emptyList(),
    isLoading: Boolean,
    errorMessage: String?,
    onRetry: () -> Unit,
    onBack: () -> Unit,
    isSubmittingBooking: Boolean,
    bookingMessage: String?,
    bookingError: String?,
    onRequestBooking: (String, String) -> Unit,
    onClearBookingMessages: () -> Unit,
    isSubmittingInquiry: Boolean,
    inquiryMessage: String?,
    inquiryError: String?,
    onSubmitBedInquiry: (String, String, String, String, String) -> Unit,
    onClearInquiryMessages: () -> Unit
) {
    var selectedBed by remember { mutableStateOf<Bed?>(null) }
    var showMoveInPicker by remember { mutableStateOf(false) }

    var inquiryBed by remember { mutableStateOf<Bed?>(null) }
    var showInquiryDialog by remember { mutableStateOf(false) }
    var inquiryText by remember { mutableStateOf("") }

    val today = LocalDate.now()

    val firstAllowedMoveInDate = today.plusDays(1)
    val bookingDatePickerState = rememberDatePickerState(
        initialSelectedDateMillis = firstAllowedMoveInDate
            .atStartOfDay(ZoneOffset.UTC)
            .toInstant()
            .toEpochMilli(),
        selectableDates = object : SelectableDates {
            override fun isSelectableDate(utcTimeMillis: Long): Boolean {
                val date = Instant.ofEpochMilli(utcTimeMillis)
                    .atZone(ZoneOffset.UTC)
                    .toLocalDate()
                return date.isAfter(today)
            }
        }
    )

    val inquiryDatePickerState = rememberDatePickerState(
        initialSelectedDateMillis = today
            .atStartOfDay(ZoneOffset.UTC)
            .toInstant()
            .toEpochMilli(),
        selectableDates = object : SelectableDates {
            override fun isSelectableDate(utcTimeMillis: Long): Boolean {
                val date = Instant.ofEpochMilli(utcTimeMillis)
                    .atZone(ZoneOffset.UTC)
                    .toLocalDate()
                return !date.isBefore(today)
            }
        }
    )

    if (showMoveInPicker && selectedBed != null) {
        DatePickerDialog(
            onDismissRequest = {
                if (!isSubmittingBooking) showMoveInPicker = false
            },
            confirmButton = {
                TextButton(
                    enabled = !isSubmittingBooking &&
                            bookingDatePickerState.selectedDateMillis != null,
                    onClick = {
                        val selectedDate = bookingDatePickerState.selectedDateMillis
                            ?.let {
                                Instant.ofEpochMilli(it)
                                    .atZone(ZoneOffset.UTC)
                                    .toLocalDate()
                            }

                        val bed = selectedBed
                        if (bed != null && selectedDate != null) {
                            onRequestBooking(bed.id, selectedDate.toString())
                        }

                        showMoveInPicker = false
                        selectedBed = null
                    }
                ) {
                    Text("Confirm request")
                }
            },
            dismissButton = {
                TextButton(
                    enabled = !isSubmittingBooking,
                    onClick = { showMoveInPicker = false }
                ) {
                    Text("Cancel")
                }
            }
        ) {
            Column {
                Text(
                    text = "Stay at least 1 month and request move-out at least 1 month in advance.",
                    modifier = Modifier.padding(
                        start = 24.dp,
                        end = 24.dp,
                        top = 16.dp
                    ),
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.SemiBold
                )

                DatePicker(
                    state = bookingDatePickerState,
                    title = { Text("Select move-in date") }
                )

                Text(
                    text = "You will request your move-out date separately from My Bookings.",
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

    if (showInquiryDialog && inquiryBed != null) {
        DatePickerDialog(
            onDismissRequest = {
                if (!isSubmittingInquiry) {
                    showInquiryDialog = false
                    inquiryBed = null
                }
            },
            confirmButton = {
                TextButton(
                    enabled = !isSubmittingInquiry &&
                            inquiryDatePickerState.selectedDateMillis != null,
                    onClick = {
                        val requestedDate = inquiryDatePickerState.selectedDateMillis
                            ?.let {
                                Instant.ofEpochMilli(it)
                                    .atZone(ZoneOffset.UTC)
                                    .toLocalDate()
                            }

                        val bed = inquiryBed
                        if (bed != null && requestedDate != null) {
                            onSubmitBedInquiry(
                                propertyId,
                                roomId,
                                bed.id,
                                requestedDate.toString(),
                                inquiryText.trim()
                            )
                        }

                        showInquiryDialog = false
                        inquiryBed = null
                        inquiryText = ""
                    }
                ) {
                    Text("Send inquiry")
                }
            },
            dismissButton = {
                TextButton(
                    enabled = !isSubmittingInquiry,
                    onClick = {
                        showInquiryDialog = false
                        inquiryBed = null
                    }
                ) {
                    Text("Cancel")
                }
            }
        ) {
            Column {
                Text(
                    text = "This bed is currently occupied. You can ask the owner about its expected availability. This inquiry does not reserve the bed.",
                    modifier = Modifier.padding(
                        start = 24.dp,
                        end = 24.dp,
                        top = 16.dp,
                        bottom = 8.dp
                    ),
                    style = MaterialTheme.typography.bodyMedium
                )

                DatePicker(
                    state = inquiryDatePickerState,
                    title = { Text("When would you like to move in?") }
                )

                OutlinedTextField(
                    value = inquiryText,
                    onValueChange = { inquiryText = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp)
                        .padding(bottom = 16.dp),
                    label = { Text("Message to owner (optional)") },
                    placeholder = { Text("Ask about availability or details") },
                    minLines = 2,
                    maxLines = 4
                )

                if (isSubmittingInquiry) {
                    Row(
                        modifier = Modifier.padding(
                            horizontal = 24.dp,
                            vertical = 8.dp
                        ),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        CircularProgressIndicator()
                        Text("Sending inquiry...")
                    }
                }
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Bed availability") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Default.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {}
            )
        }
    ) { padding ->
        PullToRefreshBox(
            isRefreshing = isLoading,
            onRefresh = onRetry,
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 16.dp)
            ) {
                Text(
                    text = "Room $roomNumber",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold
                )

                Spacer(modifier = Modifier.height(8.dp))

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StatusLegend("Available", Color(0xFFE3F3EE), Color(0xFF28785F))
                    StatusLegend("Notice", Color(0xFFFEF3C7), Color(0xFF92400E))
                }

                Spacer(modifier = Modifier.height(6.dp))

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StatusLegend("Locked", Color(0xFFFFEDD5), Color(0xFF9A3412))
                    StatusLegend("Occupied", Color(0xFFE2E8F0), Color(0xFF475569))
                }

                Spacer(modifier = Modifier.height(16.dp))

                bookingMessage?.let {
                    Text(
                        text = it,
                        color = Color(0xFF28785F),
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                }

                bookingError?.let {
                    Text(
                        text = it,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                }

                if (isSubmittingBooking || isSubmittingInquiry) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        CircularProgressIndicator()
                        Text("Please wait...")
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                }

                when {
                    isLoading && beds.isEmpty() -> {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 40.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            CircularProgressIndicator()
                            Spacer(modifier = Modifier.height(12.dp))
                            Text("Loading bed availability...")
                        }
                    }

                    errorMessage != null && beds.isEmpty() -> {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 28.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = errorMessage,
                                color = MaterialTheme.colorScheme.error
                            )
                            Spacer(modifier = Modifier.height(12.dp))
                            Button(onClick = onRetry) {
                                Text("Try again")
                            }
                        }
                    }

                    beds.isEmpty() -> {
                        Text(
                            text = "No beds have been added to this room yet.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    else -> {
                        Text(
                            text = "${beds.size} beds listed",
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        Spacer(modifier = Modifier.height(8.dp))

                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            items(items = beds, key = { it.id }) { bed ->
                                val requestSent = bookings.any {
                                    it.propertyId == propertyId &&
                                            it.roomId == roomId &&
                                            it.bedId == bed.id &&
                                            it.status == "PENDING"
                                }
                                BedResultCard(
                                    bed = bed,
                                    requestSent = requestSent,
                                    bookingEnabled = !isSubmittingBooking && !requestSent,
                                    inquiryEnabled = !isSubmittingInquiry,
                                    onRequestBooking = {
                                        onClearBookingMessages()
                                        bookingDatePickerState.selectedDateMillis =
                                            firstAllowedMoveInDate.atStartOfDay(ZoneOffset.UTC)
                                                .toInstant()
                                                .toEpochMilli()
                                        selectedBed = bed
                                        showMoveInPicker = true
                                    },
                                    onInquire = {
                                        onClearInquiryMessages()
                                        inquiryDatePickerState.selectedDateMillis =
                                            today.atStartOfDay(ZoneOffset.UTC)
                                                .toInstant()
                                                .toEpochMilli()
                                        inquiryText = ""
                                        inquiryBed = bed
                                        showInquiryDialog = true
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
private fun BedResultCard(
    bed: Bed,
    requestSent: Boolean,
    bookingEnabled: Boolean,
    inquiryEnabled: Boolean,
    onRequestBooking: () -> Unit,
    onInquire: () -> Unit
) {
    val status = bed.status.uppercase(Locale.ROOT)

    val (label, backgroundColor, contentColor) = when {
        status == BedStatus.AVAILABLE.name && requestSent ->
            Triple("Request sent", Color(0xFFF0EBF8), Color(0xFF69529B))
        status == BedStatus.AVAILABLE.name ->
            Triple("Available", Color(0xFFE3F3EE), Color(0xFF28785F))

        status == BedStatus.NOTICE.name ->
            Triple("Notice", Color(0xFFFEF3C7), Color(0xFF92400E))

        status == BedStatus.LOCKED.name ->
            Triple("Locked", Color(0xFFFFEDD5), Color(0xFF9A3412))

        status == BedStatus.OCCUPIED.name ->
            Triple("Occupied", Color(0xFFE2E8F0), Color(0xFF475569))

        else ->
            Triple("Unavailable", Color(0xFFE2E8F0), Color(0xFF475569))
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Bed ${bed.bedNumber}",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )

                Surface(
                    color = backgroundColor,
                    shape = RoundedCornerShape(50)
                ) {
                    Text(
                        text = label,
                        color = contentColor,
                        modifier = Modifier.padding(
                            horizontal = 12.dp,
                            vertical = 6.dp
                        ),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            Text(
                text = "₹${
                    String.format(
                        Locale("en", "IN"),
                        "%,.0f",
                        bed.monthlyRent
                    )
                } / month",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )

            when (status) {
                BedStatus.AVAILABLE.name -> {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = if (requestSent) {
                            "Your request has been sent. The bed remains available while the owner reviews it."
                        } else {
                            "This bed is currently marked as available."
                        },
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall
                    )
                    if (!requestSent) {
                        Spacer(modifier = Modifier.height(12.dp))
                        Button(
                            onClick = onRequestBooking,
                            enabled = bookingEnabled,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Request Booking")
                        }
                    }
                }

                BedStatus.OCCUPIED.name -> {
                    if (bed.expectedAvailableDate.isNotBlank()) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "Expected to become available from ${displayDate(bed.expectedAvailableDate)}.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodySmall
                        )
                    } else {
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "Currently occupied. You can still ask the owner about this bed.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    OutlinedButton(
                        onClick = onInquire,
                        enabled = inquiryEnabled,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Ask about this bed")
                    }
                }

                BedStatus.NOTICE.name -> {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "The owner has marked this bed as being in a notice period.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall
                    )
                }

                BedStatus.LOCKED.name -> {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "A booking request is currently being processed for this bed.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        }
    }
}

@Composable
private fun StatusLegend(
    label: String,
    backgroundColor: Color,
    contentColor: Color
) {
    Surface(
        color = backgroundColor,
        shape = RoundedCornerShape(50)
    ) {
        Text(
            text = label,
            color = contentColor,
            modifier = Modifier.padding(
                horizontal = 10.dp,
                vertical = 6.dp
            ),
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Medium
        )
    }
}