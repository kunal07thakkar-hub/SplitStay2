
package com.splitstay.app.room.presentation

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.ui.unit.dp
import com.splitstay.app.booking.data.BedInquiry
import com.splitstay.app.booking.data.BedInquiryStatus
import com.splitstay.app.booking.data.Booking
import com.splitstay.app.booking.data.BookingStatus
import com.splitstay.app.booking.data.ExtensionRequestStatus
import com.splitstay.app.booking.data.MoveOutRequestStatus
import com.splitstay.app.booking.data.OwnerDecisionStatus
import com.splitstay.app.booking.data.TokenPaymentStatus
import com.splitstay.app.booking.presentation.BookingViewModel
import com.splitstay.app.property.data.PropertyListing
import com.splitstay.app.room.data.Bed
import com.splitstay.app.room.data.BedDraft
import com.splitstay.app.room.data.BedStatus
import com.splitstay.app.room.data.Room
import com.splitstay.app.room.data.RoomDraft
import java.time.LocalDate
import com.google.firebase.Timestamp
import java.text.SimpleDateFormat
import java.util.Locale

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun OwnerRoomBedManagementScreen(
    properties: List<PropertyListing>,
    propertiesLoading: Boolean,
    propertiesError: String?,
    roomBedViewModel: RoomBedViewModel,
    bookingViewModel: BookingViewModel,
    onBack: () -> Unit,
    onRefreshProperties: () -> Unit = {},
    onOpenChat: (String) -> Unit
) {
    var selectedProperty by remember { mutableStateOf<PropertyListing?>(null) }
    var selectedRoom by remember { mutableStateOf<Room?>(null) }
    var selectedBed by remember { mutableStateOf<Bed?>(null) }
    var selectedBedSection by remember {
        mutableStateOf<BedManagementSection?>(null)
    }

    val rooms by roomBedViewModel.rooms.collectAsState()
    val beds by roomBedViewModel.beds.collectAsState()
    val isLoading by roomBedViewModel.isLoading.collectAsState()
    val isSaving by roomBedViewModel.isSaving.collectAsState()
    val error by roomBedViewModel.error.collectAsState()
    val message by roomBedViewModel.message.collectAsState()
    val bookingState by bookingViewModel.uiState.collectAsState()

    var showRoomDialog by remember { mutableStateOf(false) }
    var editingRoom by remember { mutableStateOf<Room?>(null) }
    var showBedDialog by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        bookingViewModel.observeOwnerBookings()
    }

    LaunchedEffect(selectedProperty?.id) {
        selectedProperty?.let {
            selectedRoom = null
            selectedBed = null
            selectedBedSection = null
            roomBedViewModel.observeRooms(it.id)
        }
    }

    LaunchedEffect(selectedRoom?.id, selectedProperty?.id) {
        val property = selectedProperty
        val room = selectedRoom

        if (property != null && room != null) {
            roomBedViewModel.observeBeds(property.id, room.id)
        }
    }

    LaunchedEffect(
        selectedBed?.id,
        selectedRoom?.id,
        selectedProperty?.id
    ) {
        val property = selectedProperty
        val room = selectedRoom
        val bed = selectedBed

        if (property != null && room != null && bed != null) {
            bookingViewModel.observeBedInquiries(
                propertyId = property.id,
                roomId = room.id,
                bedId = bed.id
            )
        }
    }

    val bookingsForSelectedBed = remember(
        bookingState.bookings,
        selectedProperty?.id,
        selectedRoom?.id,
        selectedBed?.id
    ) {
        bookingState.bookings.filter { booking ->
            booking.propertyId == selectedProperty?.id &&
                    booking.roomId == selectedRoom?.id &&
                    booking.bedId == selectedBed?.id
        }
    }

    // A booking remains PENDING until the student's token payment is verified.
    // OwnerDecisionStatus determines whether the owner has already decided.
    val pendingBookingRequests = remember(bookingsForSelectedBed) {
        bookingsForSelectedBed.filter { booking ->
            booking.status == BookingStatus.PENDING.name &&
                    booking.ownerDecisionStatus == OwnerDecisionStatus.PENDING.name
        }
    }

    // Approved by owner, but the student has not completed token payment yet.
    val awaitingTokenPaymentBookings = remember(bookingsForSelectedBed) {
        bookingsForSelectedBed.filter { booking ->
            booking.status == BookingStatus.PENDING.name &&
                    booking.ownerDecisionStatus == OwnerDecisionStatus.APPROVED.name &&
                    booking.tokenPaymentStatus == TokenPaymentStatus.PENDING.name
        }
    }

    val currentStudentBookings = remember(bookingsForSelectedBed) {
        bookingsForSelectedBed.filter { booking ->
            booking.status == BookingStatus.APPROVED.name &&
                    booking.tokenPaymentStatus == TokenPaymentStatus.VERIFIED.name
        }
    }

    val bookingHistory = remember(bookingsForSelectedBed) {
        bookingsForSelectedBed.filter { booking ->
            booking.status != BookingStatus.PENDING.name &&
                    booking.status != BookingStatus.APPROVED.name
        }
    }

    val isRefreshing = propertiesLoading ||
            isLoading ||
            bookingState.isLoading ||
            bookingState.isLoadingInquiries

    val refreshCurrentScreen: () -> Unit = {
        onRefreshProperties()

        selectedProperty?.let { property ->
            if (selectedRoom != null) {
                roomBedViewModel.refreshOwnerBeds(
                    property.id,
                    selectedRoom!!.id
                )
            } else {
                roomBedViewModel.refreshOwnerRooms(property.id)
            }
        }

        bookingViewModel.observeOwnerBookings()

        val property = selectedProperty
        val room = selectedRoom
        val bed = selectedBed

        if (property != null && room != null && bed != null) {
            bookingViewModel.observeBedInquiries(
                propertyId = property.id,
                roomId = room.id,
                bedId = bed.id
            )
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        when {
                            selectedBed != null &&
                                    selectedBedSection == BedManagementSection.NEW_REQUESTS ->
                                "New Inquiries & Bookings"

                            selectedBed != null &&
                                    selectedBedSection == BedManagementSection.CURRENT_STUDENT ->
                                "Current Student"

                            selectedBed != null ->
                                "Bed ${selectedBed?.bedNumber}"

                            selectedRoom != null ->
                                "Room ${selectedRoom?.roomNumber}"

                            selectedProperty != null ->
                                "Rooms & Beds"

                            else ->
                                "Room & Bed Management"
                        }
                    )
                },
                navigationIcon = {
                    TextButton(
                        onClick = {
                            when {
                                selectedBed != null && selectedBedSection != null ->
                                    selectedBedSection = null

                                selectedBed != null -> {
                                    selectedBed = null
                                    selectedBedSection = null
                                }

                                selectedRoom != null ->
                                    selectedRoom = null

                                selectedProperty != null ->
                                    selectedProperty = null

                                else ->
                                    onBack()
                            }
                        }
                    ) {
                        Text("Back")
                    }
                }
            )
        }
    ) { padding ->
        PullToRefreshBox(
            isRefreshing = isRefreshing,
            onRefresh = refreshCurrentScreen,
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(16.dp)
                    .then(
                        if (selectedBedSection != null) {
                            Modifier.verticalScroll(rememberScrollState())
                        } else {
                            Modifier
                        }
                    ),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                when {
                    selectedProperty == null -> {
                        Text(
                            "Choose a property",
                            style = MaterialTheme.typography.titleLarge
                        )

                        Text(
                            "Select the property whose rooms and beds you want to manage.",
                            style = MaterialTheme.typography.bodyMedium
                        )

                        if (propertiesLoading) {
                            CircularProgressIndicator()
                        } else if (propertiesError != null) {
                            Text(
                                propertiesError,
                                color = MaterialTheme.colorScheme.error
                            )
                        } else if (properties.isEmpty()) {
                            Text("You haven't added any properties yet.")
                        } else {
                            LazyColumn(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                items(properties, key = { it.id }) { property ->
                                    Card(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                selectedProperty = property
                                            }
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(16.dp),
                                            verticalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            Text(
                                                property.propertyName,
                                                style = MaterialTheme.typography.titleMedium
                                            )
                                            Text(property.city)
                                            Text(
                                                property.address,
                                                style = MaterialTheme.typography.bodySmall
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    selectedRoom == null -> {
                        Text(
                            selectedProperty?.propertyName.orEmpty(),
                            style = MaterialTheme.typography.titleLarge
                        )

                        Text("Rooms: ${rooms.size}")

                        Button(
                            onClick = {
                                editingRoom = null
                                showRoomDialog = true
                            },
                            enabled = !isSaving
                        ) {
                            Text("Add room")
                        }

                        if (isLoading) {
                            CircularProgressIndicator()
                        } else if (rooms.isEmpty()) {
                            Text("No rooms added to this property yet.")
                        } else {
                            LazyColumn(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                items(rooms, key = { it.id }) { room ->
                                    Card(modifier = Modifier.fillMaxWidth()) {
                                        Column(
                                            modifier = Modifier.padding(14.dp),
                                            verticalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Text(
                                                "Room ${room.roomNumber}",
                                                style = MaterialTheme.typography.titleMedium
                                            )

                                            Text("${room.roomType} • ${room.floor}")
                                            Text("Capacity: ${room.capacity}")

                                            if (room.description.isNotBlank()) {
                                                Text(room.description)
                                            }

                                            Row(
                                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                Button(
                                                    onClick = {
                                                        selectedRoom = room
                                                    }
                                                ) {
                                                    Text("Manage beds")
                                                }

                                                OutlinedButton(
                                                    onClick = {
                                                        editingRoom = room
                                                        showRoomDialog = true
                                                    }
                                                ) {
                                                    Text("Edit")
                                                }

                                                TextButton(
                                                    onClick = {
                                                        selectedProperty?.let {
                                                            roomBedViewModel.deleteRoom(
                                                                it.id,
                                                                room.id
                                                            )
                                                        }
                                                    },
                                                    enabled = !isSaving
                                                ) {
                                                    Text("Delete")
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    selectedBed != null && selectedBedSection == null -> {
                        val bed = selectedBed!!
                        val room = selectedRoom!!

                        Text(
                            "${selectedProperty?.propertyName} • Room ${room.roomNumber}",
                            style = MaterialTheme.typography.bodyMedium
                        )

                        Text(
                            "Bed ${bed.bedNumber}",
                            style = MaterialTheme.typography.titleLarge
                        )

                        Text("Status: ${bed.status}")
                        Text("Monthly rent: ₹${bed.monthlyRent.toInt()}")

                        if (bed.expectedAvailableDate.isNotBlank()) {
                            Text("Expected availability: ${bed.expectedAvailableDate}")
                        }

                        Text(
                            "Choose what you want to manage for this bed.",
                            style = MaterialTheme.typography.bodyMedium
                        )

                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    selectedBedSection =
                                        BedManagementSection.NEW_REQUESTS
                                }
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    "New Inquiries & Booking Requests",
                                    style = MaterialTheme.typography.titleMedium
                                )

                                Text(
                                    "${pendingBookingRequests.size} awaiting owner decision • " +
                                            "${awaitingTokenPaymentBookings.size} awaiting token payment • " +
                                            "${bookingState.bedInquiries.count {
                                                it.status != BedInquiryStatus.CLOSED.name
                                            }} open inquiries"
                                )

                                Text(
                                    "Review booking requests, track approved bookings awaiting payment, and respond to inquiries."
                                )

                                Text(
                                    "Open",
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }

                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    selectedBedSection =
                                        BedManagementSection.CURRENT_STUDENT
                                }
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    "Current Student",
                                    style = MaterialTheme.typography.titleMedium
                                )

                                Text(
                                    "${currentStudentBookings.size} active student record(s)"
                                )

                                Text(
                                    "View the current occupant and manage move-out, vacancy and stay-extension requests."
                                )

                                Text(
                                    "Open",
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }

                    selectedBed != null &&
                            selectedBedSection == BedManagementSection.NEW_REQUESTS -> {
                        val bed = selectedBed!!
                        val room = selectedRoom!!

                        Text(
                            "${selectedProperty?.propertyName} • Room ${room.roomNumber} • Bed ${bed.bedNumber}",
                            style = MaterialTheme.typography.bodyMedium
                        )

                        Text(
                            "Booking Requests Awaiting Your Decision",
                            style = MaterialTheme.typography.titleMedium
                        )

                        Text(
                            "Approve or reject these requests. Approval keeps the bed locked while the student completes token payment.",
                            style = MaterialTheme.typography.bodySmall
                        )

                        when {
                            bookingState.isLoading && bookingsForSelectedBed.isEmpty() -> {
                                CircularProgressIndicator()
                            }

                            bookingState.error != null && bookingsForSelectedBed.isEmpty() -> {
                                Text(
                                    bookingState.error.orEmpty(),
                                    color = MaterialTheme.colorScheme.error
                                )
                            }

                            pendingBookingRequests.isEmpty() -> {
                                Text("No booking requests are awaiting your decision.")
                            }

                            else -> {
                                pendingBookingRequests.forEach { booking ->
                                    BedBookingRequestCard(
                                        booking = booking,
                                        isSubmitting = bookingState.isSubmitting,
                                        onApprove = {
                                            bookingViewModel.approveBooking(booking.id)
                                        },
                                        onReject = {
                                            bookingViewModel.rejectBooking(booking.id)
                                        }
                                    )
                                }
                            }
                        }

                        if (awaitingTokenPaymentBookings.isNotEmpty()) {
                            Spacer(modifier = Modifier.height(8.dp))

                            Text(
                                "Approved — Awaiting Token Payment",
                                style = MaterialTheme.typography.titleMedium
                            )

                            Text(
                                "You have approved these bookings. The bed remains locked until the student's payment is verified.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary
                            )

                            awaitingTokenPaymentBookings.forEach { booking ->
                                AwaitingTokenPaymentCard(booking)
                            }
                        }

                        Spacer(modifier = Modifier.height(8.dp))

                        Text(
                            "New Student Inquiries",
                            style = MaterialTheme.typography.titleMedium
                        )

                        Text(
                            "Inquiries are separate from booking requests. They do not reserve or lock the bed.",
                            style = MaterialTheme.typography.bodySmall
                        )

                        when {
                            bookingState.isLoadingInquiries -> {
                                CircularProgressIndicator()
                            }

                            bookingState.inquiryError != null -> {
                                Text(
                                    bookingState.inquiryError.orEmpty(),
                                    color = MaterialTheme.colorScheme.error
                                )
                            }

                            bookingState.bedInquiries.isEmpty() -> {
                                Text("No student inquiries for this bed yet.")
                            }

                            else -> {
                                bookingState.bedInquiries.forEach { inquiry ->
                                    BedInquiryCard(
                                        inquiry = inquiry,
                                        isSubmitting = bookingState.isSubmitting,
                                        onOpenChat = {
                                            onOpenChat(inquiry.id)
                                        },
                                        onUpdate = { status, reply ->
                                            bookingViewModel.updateBedInquiry(
                                                inquiryId = inquiry.id,
                                                status = status,
                                                ownerReply = reply
                                            )
                                        }
                                    )
                                }
                            }
                        }

                        if (bookingHistory.isNotEmpty()) {
                            Spacer(modifier = Modifier.height(8.dp))

                            Text(
                                "Previous Booking Records",
                                style = MaterialTheme.typography.titleMedium
                            )

                            bookingHistory.forEach { booking ->
                                BookingHistoryCard(booking)
                            }
                        }
                    }

                    selectedBed != null &&
                            selectedBedSection == BedManagementSection.CURRENT_STUDENT -> {
                        val room = selectedRoom!!

                        Text(
                            "${selectedProperty?.propertyName} • Room ${room.roomNumber} • Bed ${selectedBed!!.bedNumber}",
                            style = MaterialTheme.typography.bodyMedium
                        )

                        Text(
                            "Current Student",
                            style = MaterialTheme.typography.titleMedium
                        )

                        when {
                            bookingState.isLoading && bookingsForSelectedBed.isEmpty() -> {
                                CircularProgressIndicator()
                            }

                            bookingState.error != null && bookingsForSelectedBed.isEmpty() -> {
                                Text(
                                    bookingState.error.orEmpty(),
                                    color = MaterialTheme.colorScheme.error
                                )
                            }

                            currentStudentBookings.isEmpty() -> {
                                Text("There is no confirmed student occupying this bed yet.")
                            }

                            else -> {
                                currentStudentBookings.forEach { booking ->
                                    CurrentOccupantRequestCard(
                                        booking = booking,
                                        isSubmitting = bookingState.isSubmitting,
                                        onApproveMoveOut = {
                                            bookingViewModel.approveMoveOutRequest(booking.id)
                                        },
                                        onRejectMoveOut = {
                                            bookingViewModel.rejectMoveOutRequest(booking.id)
                                        },
                                        onApproveExtension = {
                                            bookingViewModel.approveExtensionRequest(booking.id)
                                        },
                                        onRejectExtension = {
                                            bookingViewModel.rejectExtensionRequest(booking.id)
                                        },
                                        onConfirmVacated = {
                                            bookingViewModel.confirmStudentVacated(
                                                bookingId = booking.id,
                                                actualVacatedDate = LocalDate.now().toString()
                                            )
                                        }
                                    )
                                }
                            }
                        }
                    }

                    else -> {
                        val room = selectedRoom!!

                        Text(
                            selectedProperty?.propertyName.orEmpty(),
                            style = MaterialTheme.typography.bodyMedium
                        )

                        Text(
                            "Room ${room.roomNumber}",
                            style = MaterialTheme.typography.titleLarge
                        )

                        Text("${room.roomType} • ${room.floor}")
                        Text("Capacity: ${room.capacity} • Beds added: ${beds.size}")

                        Button(
                            onClick = { showBedDialog = true },
                            enabled = !isSaving
                        ) {
                            Text("Add bed")
                        }

                        if (isLoading) {
                            CircularProgressIndicator()
                        } else if (beds.isEmpty()) {
                            Text("No beds added to this room yet.")
                        } else {
                            LazyColumn(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                items(beds, key = { it.id }) { bed ->
                                    BedManagementCard(
                                        bed = bed,
                                        onOpen = {
                                            selectedBed = bed
                                            selectedBedSection = null
                                        },
                                        onStatusChange = { status ->
                                            selectedProperty?.let {
                                                roomBedViewModel.updateBedStatus(
                                                    it.id,
                                                    room.id,
                                                    bed.id,
                                                    status
                                                )
                                            }
                                        },
                                        onDelete = {
                                            selectedProperty?.let {
                                                roomBedViewModel.deleteBed(
                                                    it.id,
                                                    room.id,
                                                    bed.id
                                                )
                                            }
                                        }
                                    )
                                }
                            }
                        }
                    }
                }

                if (error != null) {
                    Text(
                        text = error.orEmpty(),
                        color = MaterialTheme.colorScheme.error
                    )
                }

                if (message != null) {
                    Text(
                        text = message.orEmpty(),
                        color = MaterialTheme.colorScheme.primary
                    )
                }

                if (isSaving) {
                    CircularProgressIndicator()
                }
            }
        }
    }

    if (showRoomDialog) {
        RoomEditorDialog(
            room = editingRoom,
            saving = isSaving,
            onDismiss = { showRoomDialog = false },
            onSave = { draft ->
                val propertyId = selectedProperty?.id

                if (propertyId != null) {
                    if (editingRoom == null) {
                        roomBedViewModel.addRoom(propertyId, draft)
                    } else {
                        roomBedViewModel.updateRoom(
                            propertyId,
                            editingRoom!!,
                            draft
                        )
                    }
                }

                showRoomDialog = false
            }
        )
    }

    if (showBedDialog && selectedProperty != null && selectedRoom != null) {
        BedEditorDialog(
            saving = isSaving,
            onDismiss = { showBedDialog = false },
            onSave = { draft ->
                roomBedViewModel.addBed(
                    selectedProperty!!.id,
                    selectedRoom!!.id,
                    draft
                )

                showBedDialog = false
            }
        )
    }
}

private enum class BedManagementSection {
    NEW_REQUESTS,
    CURRENT_STUDENT
}

private fun formatFirestoreTimestamp(timestamp: Timestamp?): String {
    if (timestamp == null) return "Not set"

    return SimpleDateFormat(
        "dd MMM yyyy, hh:mm a",
        Locale.getDefault()
    ).format(timestamp.toDate())
}
@Composable
private fun AwaitingTokenPaymentCard(booking: Booking) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                booking.studentName.ifBlank { "Student" },
                style = MaterialTheme.typography.titleMedium
            )

            Text("Booking status: Awaiting token payment")
            Text("Owner decision: Approved")
            Text("Token amount: ₹${booking.tokenAmount.toInt()}")
            Text("Payment status: ${booking.tokenPaymentStatus}")

            Text(
                "Payment deadline: ${formatFirestoreTimestamp(booking.tokenPaymentDeadline)}"
            )

            Text(
                "The bed remains locked until payment is verified from the owner's payment records.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary
            )
        }
    }
}

@Composable
private fun BedBookingRequestCard(
    booking: Booking,
    isSubmitting: Boolean,
    onApprove: () -> Unit,
    onReject: () -> Unit
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            Text(
                booking.studentName.ifBlank { "Student" },
                style = MaterialTheme.typography.titleMedium
            )

            Text("Booking status: ${booking.status}")
            Text("Move-in date: ${booking.moveInDate.ifBlank { "Not recorded" }}")
            Text("Monthly rent: ₹${booking.monthlyRent.toInt()}")
            Text("Phone: ${booking.studentPhone.ifBlank { "Not provided" }}")
            Text("Email: ${booking.studentEmail.ifBlank { "Not provided" }}")

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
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
    }
}

@Composable
private fun BookingHistoryCard(booking: Booking) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Text(
                booking.studentName.ifBlank { "Student" },
                style = MaterialTheme.typography.titleSmall
            )

            Text("Booking status: ${booking.status}")
            Text("Move-in date: ${booking.moveInDate.ifBlank { "Not recorded" }}")

            if (booking.approvedMoveOutDate.isNotBlank()) {
                Text("Approved move-out: ${booking.approvedMoveOutDate}")
            }

            if (booking.actualVacatedDate.isNotBlank()) {
                Text("Actual vacated date: ${booking.actualVacatedDate}")
            }

            Text("Monthly rent: ₹${booking.monthlyRent.toInt()}")
            Text("Phone: ${booking.studentPhone.ifBlank { "Not provided" }}")
        }
    }
}

@Composable
private fun CurrentOccupantRequestCard(
    booking: Booking,
    isSubmitting: Boolean,
    onApproveMoveOut: () -> Unit,
    onRejectMoveOut: () -> Unit,
    onApproveExtension: () -> Unit,
    onRejectExtension: () -> Unit,
    onConfirmVacated: () -> Unit
) {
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

    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            Text(
                booking.studentName.ifBlank { "Current student" },
                style = MaterialTheme.typography.titleMedium
            )

            Text("Booking status: ${booking.status}")
            Text("Move-in date: ${booking.moveInDate}")
            Text("Monthly rent: ₹${booking.monthlyRent.toInt()}")
            Text("Phone: ${booking.studentPhone.ifBlank { "Not provided" }}")
            Text("Email: ${booking.studentEmail.ifBlank { "Not provided" }}")

            Text(
                "Move-out request: ${booking.moveOutRequestStatus}",
                style = MaterialTheme.typography.titleSmall
            )

            if (booking.requestedMoveOutDate.isNotBlank()) {
                Text("Requested move-out date: ${booking.requestedMoveOutDate}")
            }

            if (booking.approvedMoveOutDate.isNotBlank()) {
                Text("Approved move-out date: ${booking.approvedMoveOutDate}")
            }

            if (hasPendingMoveOut) {
                Text(
                    "The student is waiting for your move-out decision.",
                    color = MaterialTheme.colorScheme.primary,
                    style = MaterialTheme.typography.bodySmall
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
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
                Spacer(modifier = Modifier.height(4.dp))

                Text(
                    "Stay Extension Request: ${booking.extensionRequestStatus}",
                    style = MaterialTheme.typography.titleSmall
                )

                if (booking.requestedExtensionMoveOutDate.isNotBlank()) {
                    Text(
                        "Proposed extended move-out date: ${booking.requestedExtensionMoveOutDate}"
                    )
                }

                if (booking.requestedExtensionDays > 0) {
                    Text("Additional days requested: ${booking.requestedExtensionDays}")
                }

                if (hasPendingExtension) {
                    Text(
                        "The approved move-out date remains unchanged until you approve this extension.",
                        color = MaterialTheme.colorScheme.primary,
                        style = MaterialTheme.typography.bodySmall
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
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
                        "Extension approved. New move-out date: ${booking.approvedMoveOutDate}",
                        color = MaterialTheme.colorScheme.primary
                    )
                } else if (booking.extensionRequestStatus == ExtensionRequestStatus.REJECTED.name) {
                    Text(
                        "Latest extension request rejected. The previous approved date remains unchanged.",
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }

            if (booking.bedAvailableFrom.isNotBlank()) {
                Text("Bed available from: ${booking.bedAvailableFrom}")
            }

            if (booking.actualVacatedDate.isNotBlank()) {
                Text(
                    "Student vacated on: ${booking.actualVacatedDate}",
                    color = MaterialTheme.colorScheme.primary
                )

                Text(
                    "Bed availability date: ${booking.bedAvailableFrom.ifBlank { "Not recorded" }}"
                )
            } else if (canConfirmEarlyVacancy) {
                Spacer(modifier = Modifier.height(4.dp))

                OutlinedButton(
                    onClick = onConfirmVacated,
                    enabled = !isSubmitting,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Confirm Student Vacated Today")
                }

                Text(
                    "Use this only after the student has actually vacated. " +
                            "The bed becomes available from the following calendar day.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun BedInquiryCard(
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

    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                inquiry.studentName.ifBlank { "Student" },
                style = MaterialTheme.typography.titleSmall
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

            Text("Status: ${inquiry.status}")

            OutlinedButton(
                onClick = onOpenChat,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Open Private Chat")
            }

            if (inquiry.ownerReply.isNotBlank()) {
                Text("Your reply: ${inquiry.ownerReply}")
            }

            if (inquiry.status != BedInquiryStatus.CLOSED.name) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (inquiry.status == BedInquiryStatus.PENDING.name) {
                        OutlinedButton(
                            enabled = !isSubmitting,
                            onClick = {
                                onUpdate(
                                    BedInquiryStatus.VIEWED,
                                    inquiry.ownerReply
                                )
                            }
                        ) {
                            Text("Mark viewed")
                        }
                    }

                    OutlinedButton(
                        enabled = !isSubmitting,
                        onClick = {
                            showReplyField = !showReplyField
                        }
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
private fun RoomEditorDialog(
    room: Room?,
    saving: Boolean,
    onDismiss: () -> Unit,
    onSave: (RoomDraft) -> Unit
) {
    var roomNumber by remember(room?.id) {
        mutableStateOf(room?.roomNumber.orEmpty())
    }

    var floor by remember(room?.id) {
        mutableStateOf(room?.floor.orEmpty())
    }

    var roomType by remember(room?.id) {
        mutableStateOf(room?.roomType ?: "Shared")
    }

    var capacity by remember(room?.id) {
        mutableStateOf(room?.capacity?.toString() ?: "1")
    }

    var description by remember(room?.id) {
        mutableStateOf(room?.description.orEmpty())
    }

    var validationError by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(if (room == null) "Add room" else "Edit room")
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = roomNumber,
                    onValueChange = { roomNumber = it },
                    label = { Text("Room number") },
                    enabled = room == null,
                    singleLine = true
                )

                OutlinedTextField(
                    value = floor,
                    onValueChange = { floor = it },
                    label = { Text("Floor") },
                    singleLine = true
                )

                OutlinedTextField(
                    value = roomType,
                    onValueChange = { roomType = it },
                    label = { Text("Room type (e.g. Single, Shared)") },
                    singleLine = true
                )

                OutlinedTextField(
                    value = capacity,
                    onValueChange = { capacity = it.filter(Char::isDigit) },
                    label = { Text("Room capacity") },
                    singleLine = true
                )

                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text("Description") }
                )

                validationError?.let {
                    Text(it, color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            Button(
                enabled = !saving,
                onClick = {
                    val parsedCapacity = capacity.toIntOrNull()

                    if (
                        roomNumber.isBlank() ||
                        floor.isBlank() ||
                        roomType.isBlank() ||
                        parsedCapacity == null ||
                        parsedCapacity !in 1..30
                    ) {
                        validationError =
                            "Enter a room number, floor, room type and capacity from 1 to 30."
                    } else {
                        onSave(
                            RoomDraft(
                                roomNumber = roomNumber.trim(),
                                floor = floor.trim(),
                                roomType = roomType.trim(),
                                capacity = parsedCapacity,
                                description = description.trim()
                            )
                        )
                    }
                }
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

@Composable
private fun BedEditorDialog(
    saving: Boolean,
    onDismiss: () -> Unit,
    onSave: (BedDraft) -> Unit
) {
    var bedNumber by remember { mutableStateOf("") }
    var rent by remember { mutableStateOf("") }
    var validationError by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add bed") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = bedNumber,
                    onValueChange = { bedNumber = it },
                    label = { Text("Bed number") },
                    singleLine = true
                )

                OutlinedTextField(
                    value = rent,
                    onValueChange = { rent = it },
                    label = { Text("Monthly rent (₹)") },
                    singleLine = true
                )

                validationError?.let {
                    Text(it, color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            Button(
                enabled = !saving,
                onClick = {
                    val amount = rent.toDoubleOrNull()

                    if (
                        bedNumber.isBlank() ||
                        amount == null ||
                        amount < 0
                    ) {
                        validationError =
                            "Enter a bed number and a valid non-negative rent."
                    } else {
                        onSave(
                            BedDraft(
                                bedNumber = bedNumber.trim(),
                                monthlyRent = amount
                            )
                        )
                    }
                }
            ) {
                Text("Save bed")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

@Composable
private fun BedManagementCard(
    bed: Bed,
    onOpen: () -> Unit,
    onStatusChange: (BedStatus) -> Unit,
    onDelete: () -> Unit
) {
    var menuExpanded by remember { mutableStateOf(false) }

    val status = BedStatus.entries.firstOrNull {
        it.name == bed.status
    } ?: BedStatus.AVAILABLE

    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                "Bed ${bed.bedNumber}",
                style = MaterialTheme.typography.titleMedium
            )

            Text("Monthly rent: ₹${bed.monthlyRent.toInt()}")
            Text("Status: ${status.name.replace('_', ' ')}")

            if (bed.expectedAvailableDate.isNotBlank()) {
                Text("Expected availability: ${bed.expectedAvailableDate}")
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = onOpen) {
                    Text("Open bed")
                }

                OutlinedButton(
                    onClick = { menuExpanded = true },
                    enabled = status == BedStatus.AVAILABLE ||
                            status == BedStatus.NOTICE
                ) {
                    Text("Change status")
                }

                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false }
                ) {
                    BedStatus.entries.forEach { option ->
                        DropdownMenuItem(
                            text = {
                                Text(option.name.replace('_', ' '))
                            },
                            onClick = {
                                menuExpanded = false
                                onStatusChange(option)
                            }
                        )
                    }
                }

                TextButton(
                    onClick = onDelete,
                    enabled = status == BedStatus.AVAILABLE
                ) {
                    Text("Delete")
                }
            }
        }
    }
}
