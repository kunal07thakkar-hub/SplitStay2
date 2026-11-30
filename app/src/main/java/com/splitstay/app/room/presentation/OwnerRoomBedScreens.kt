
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
import com.splitstay.app.booking.presentation.BookingViewModel
import com.splitstay.app.property.data.PropertyListing
import com.splitstay.app.room.data.Bed
import com.splitstay.app.room.data.BedDraft
import com.splitstay.app.room.data.BedStatus
import com.splitstay.app.room.data.Room
import com.splitstay.app.room.data.RoomDraft

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun OwnerRoomBedManagementScreen(
    properties: List<PropertyListing>,
    propertiesLoading: Boolean,
    propertiesError: String?,
    roomBedViewModel: RoomBedViewModel,
    bookingViewModel: BookingViewModel,
    onBack: () -> Unit
) {
    var selectedProperty by remember { mutableStateOf<PropertyListing?>(null) }
    var selectedRoom by remember { mutableStateOf<Room?>(null) }
    var selectedBed by remember { mutableStateOf<Bed?>(null) }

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

    // FIX: Load the owner's bookings whenever Room & Bed Management opens.
    // This ensures current occupant requests are available here even when
    // the owner has not opened the Booking Requests screen.
    LaunchedEffect(Unit) {
        bookingViewModel.observeOwnerBookings()
    }

    LaunchedEffect(selectedProperty?.id) {
        selectedProperty?.let {
            selectedRoom = null
            selectedBed = null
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

    val bedBookings = remember(
        bookingState.bookings,
        selectedProperty?.id,
        selectedRoom?.id,
        selectedBed?.id
    ) {
        bookingState.bookings.filter { booking ->
            booking.propertyId == selectedProperty?.id &&
                    booking.roomId == selectedRoom?.id &&
                    booking.bedId == selectedBed?.id &&
                    booking.status == BookingStatus.APPROVED.name
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        when {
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
                                selectedBed != null -> selectedBed = null
                                selectedRoom != null -> selectedRoom = null
                                selectedProperty != null -> selectedProperty = null
                                else -> onBack()
                            }
                        }
                    ) {
                        Text("Back")
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(16.dp),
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

                selectedBed != null -> {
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
                        "Current Occupant Requests",
                        style = MaterialTheme.typography.titleMedium
                    )

                    when {
                        bookingState.isLoading -> {
                            CircularProgressIndicator()
                        }

                        bookingState.error != null -> {
                            Text(
                                bookingState.error.orEmpty(),
                                color = MaterialTheme.colorScheme.error
                            )
                        }

                        bedBookings.isEmpty() -> {
                            Text("No active approved booking for this bed.")
                        }

                        else -> {
                            bedBookings.forEach { booking ->
                                CurrentOccupantRequestCard(booking)
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(4.dp))

                    Text(
                        "New Bed Requests",
                        style = MaterialTheme.typography.titleMedium
                    )

                    Text(
                        "These are inquiries only. They do not reserve or lock this bed.",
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
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(beds, key = { it.id }) { bed ->
                                BedManagementCard(
                                    bed = bed,
                                    onOpen = { selectedBed = bed },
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

@Composable
private fun CurrentOccupantRequestCard(
    booking: Booking
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Text(
                booking.studentName.ifBlank { "Current student" },
                style = MaterialTheme.typography.titleSmall
            )

            Text("Move-in: ${booking.moveInDate}")

            if (booking.moveOutRequestStatus == MoveOutRequestStatus.PENDING.name) {
                Text(
                    "Move-out request: ${booking.requestedMoveOutDate} • Pending"
                )
            } else if (
                booking.moveOutRequestStatus == MoveOutRequestStatus.APPROVED.name
            ) {
                Text("Approved move-out: ${booking.approvedMoveOutDate}")
            }

            if (
                booking.extensionRequestStatus == ExtensionRequestStatus.PENDING.name
            ) {
                Text(
                    "Extension request: ${booking.requestedExtensionMoveOutDate} " +
                            "(${booking.requestedExtensionDays} additional days) • Pending"
                )
            } else if (
                booking.extensionRequestStatus == ExtensionRequestStatus.APPROVED.name
            ) {
                Text(
                    "Extension approved. New move-out: ${booking.approvedMoveOutDate}"
                )
            }

            if (booking.bedAvailableFrom.isNotBlank()) {
                Text("Bed available from: ${booking.bedAvailableFrom}")
            }

            Text(
                "Student contact: ${booking.studentPhone.ifBlank { "Not provided" }}"
            )

            Text(
                "Use Booking Requests to approve or reject move-out and extension requests.",
                style = MaterialTheme.typography.bodySmall
            )
        }
    }
}

@Composable
private fun BedInquiryCard(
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
            Text("Expected bed availability: ${inquiry.expectedAvailableDate}")
            Text("Phone: ${inquiry.studentPhone.ifBlank { "Not provided" }}")
            Text("Email: ${inquiry.studentEmail.ifBlank { "Not provided" }}")

            if (inquiry.message.isNotBlank()) {
                Text("Message: ${inquiry.message}")
            }

            Text("Status: ${inquiry.status}")

            if (inquiry.ownerReply.isNotBlank()) {
                Text("Your reply: ${inquiry.ownerReply}")
            }

            if (inquiry.status != BedInquiryStatus.CLOSED.name) {
                Row(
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
                    }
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
