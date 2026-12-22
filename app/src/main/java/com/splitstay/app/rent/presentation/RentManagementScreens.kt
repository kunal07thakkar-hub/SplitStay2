
package com.splitstay.app.rent.presentation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Divider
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.splitstay.app.booking.data.Booking
import com.splitstay.app.util.displayDate
import com.splitstay.app.rent.data.RentCycle
import com.splitstay.app.rent.data.RentPaymentAttempt
import com.splitstay.app.rent.data.RentPaymentStatus
import java.time.LocalDate
import java.util.Locale

private fun rupees(value: Double): String =
    "₹" + String.format(Locale("en", "IN"), "%.2f", value)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StudentRentManagementScreen(
    viewModel: RentViewModel,
    bookings: List<Booking> = emptyList(),
    onBack: () -> Unit
) {
    val state by viewModel.uiState.collectAsState()
    var expandedKey by remember { mutableStateOf("") }

    LaunchedEffect(Unit) {
        viewModel.observeStudentCycles()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("My Rent") },
                navigationIcon = {
                    TextButton(onClick = onBack) { Text("Back") }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 16.dp)
        ) {
            state.error?.let {
                Text(it, color = MaterialTheme.colorScheme.error)
            }
            state.message?.let {
                Text(it, color = MaterialTheme.colorScheme.primary)
            }

            Text(
                "Your booking token is non-refundable and is adjusted against rent. If it exceeds the first month’s prorated rent, the unused amount carries forward to the next month during your stay.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(top = 8.dp, bottom = 4.dp)
            )

            if (state.isLoading && state.cycles.isEmpty()) {
                CircularProgressIndicator(modifier = Modifier.align(Alignment.CenterHorizontally))
            } else if (state.cycles.isEmpty()) {
                Text(
                    "No monthly rent bills are available yet. Your owner will generate the rent record after your booking is confirmed.",
                    modifier = Modifier.padding(vertical = 24.dp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                val outstanding = state.cycles.sumOf { it.balance.coerceAtLeast(0.0) }
                val overdue = state.cycles
                    .filter { it.displayStatus() == "OVERDUE" }
                    .sumOf { it.balance.coerceAtLeast(0.0) }
                RentSummaryCard(
                    title = "Outstanding rent",
                    primary = rupees(outstanding),
                    secondary = "Overdue: ${rupees(overdue)}"
                )

                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(top = 14.dp, bottom = 28.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(state.cycles, key = { "${it.bookingId}_${it.id}" }) { cycle ->
                        val key = "${cycle.bookingId}_${cycle.id}"
                        StudentRentCycleCard(
                            cycle = cycle,
                            expanded = expandedKey == key,
                            isSubmitting = state.isSubmitting,
                            attempts = if (expandedKey == key) state.paymentAttempts else emptyList(),
                            bookingLabel = if (cycle.bookingId == state.latestBookingId) "Latest confirmed booking" else "Previous booking • Payment history",
                            ownerUpiId = state.ownerUpiProfile?.upiId.orEmpty(),
                            payeeName = state.ownerUpiProfile?.payeeName.orEmpty(),
                            ownerQrImageUrl = state.ownerUpiProfile?.qrImageUrl,
                            errorMessage = if (expandedKey == key) state.error else null,
                            onExpand = {
                                expandedKey = if (expandedKey == key) "" else key
                                if (expandedKey == key) {
                                    viewModel.clearMessages()
                                    viewModel.observePaymentAttempts(cycle.bookingId, cycle.id)
                                    viewModel.loadOwnerUpiProfile(cycle.ownerId)
                                }
                            },
                            onSubmit = { amount, utr ->
                                viewModel.submitPayment(cycle.bookingId, cycle.id, amount, utr)
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StudentRentCycleCard(
    cycle: RentCycle,
    expanded: Boolean,
    isSubmitting: Boolean,
    attempts: List<RentPaymentAttempt>,
    bookingLabel: String? = null,
    ownerUpiId: String,
    payeeName: String,
    ownerQrImageUrl: String?,
    errorMessage: String?,
    onExpand: () -> Unit,
    onSubmit: (Double, String) -> Unit
) {
    var amountText by remember(cycle.id) { mutableStateOf(cycle.balance.toString()) }
    var utrText by remember(cycle.id) { mutableStateOf("") }
    LaunchedEffect(cycle.balance) {
        amountText = cycle.balance.toString()
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            bookingLabel?.let { Text(it, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold) }
            Text(cycle.propertyName.ifBlank { "Your booking" }, fontWeight = FontWeight.Bold)
            Text(cycle.month, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text("Outstanding", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(rupees(cycle.balance), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                }
                Text(
                    cycle.displayStatus(),
                    color = when (cycle.displayStatus()) {
                        "PAID" -> MaterialTheme.colorScheme.primary
                        "OVERDUE" -> MaterialTheme.colorScheme.error
                        else -> MaterialTheme.colorScheme.tertiary
                    },
                    fontWeight = FontWeight.Bold
                )
            }
            OutlinedButton(onClick = onExpand, modifier = Modifier.fillMaxWidth()) {
                Text(if (expanded) "Hide details" else if (cycle.balance > 0.009) "Pay rent / View details" else "View rent details")
            }

            if (expanded) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)),
                    elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
                ) {
                    Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                        Text("Rent details", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Monthly rent", color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(rupees(cycle.monthlyRent), fontWeight = FontWeight.SemiBold)
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Rent due", color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(rupees(cycle.amountDue), fontWeight = FontWeight.SemiBold)
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Verified payments", color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(rupees(cycle.amountPaid), fontWeight = FontWeight.SemiBold)
                        }
                        if (cycle.tokenCreditApplied > 0.009) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("Booking token adjusted", color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(rupees(cycle.tokenCreditApplied), color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
                            }
                        }
                        if (cycle.creditAmount > 0.009) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("Credit / overpayment", color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(rupees(cycle.creditAmount), color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
                            }
                        }
                        Divider()
                        Text("Billing period", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                        Text("${displayDate(cycle.periodStart)} – ${displayDate(cycle.periodEnd)}")
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Due date", color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(displayDate(cycle.dueDate), fontWeight = FontWeight.Medium)
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Grace period ends", color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(displayDate(cycle.graceEndDate), fontWeight = FontWeight.Medium)
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Payment status", color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(cycle.displayStatus(), fontWeight = FontWeight.Bold, color = when (cycle.displayStatus()) {
                                "PAID" -> MaterialTheme.colorScheme.primary
                                "OVERDUE" -> MaterialTheme.colorScheme.error
                                else -> MaterialTheme.colorScheme.tertiary
                            })
                        }
                        when (cycle.displayStatus()) {
                            "VOIDED" -> Text("This rent cycle was voided after the approved move-out date changed.", style = MaterialTheme.typography.bodySmall)
                            "CREDIT" -> Text("This cycle has an overpayment credit to settle: ${rupees(cycle.creditAmount)}", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall)
                            "PAID" -> Text("This rent cycle is fully paid.", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
                Spacer(modifier = Modifier.height(4.dp))
                if (cycle.balance > 0.009 && attempts.any { it.status == RentPaymentStatus.SUBMITTED }) {
                    Text(
                        "A rent payment submission is awaiting owner verification. You can submit another UTR after it is reviewed.",
                        color = MaterialTheme.colorScheme.tertiary
                    )
                } else if (cycle.balance > 0.009) {
                    Text("Payment instructions", fontWeight = FontWeight.Bold)
                    if (ownerUpiId.isBlank()) {
                        Text("The owner's UPI details are not available. Please contact the owner.")
                    } else {
                        Text("Payee: $payeeName")
                        Text("UPI ID: $ownerUpiId")
                        Text(
                            "These payment details are provided by the owner and are not independently bank-verified. Check the payee name in your UPI app before paying.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        ownerQrImageUrl
                            ?.trim()
                            ?.takeIf { it.startsWith("https://", ignoreCase = true) }
                            ?.let { qrUrl ->
                                AsyncImage(
                                    model = qrUrl,
                                    contentDescription = "Owner's UPI payment QR code for rent",
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(200.dp)
                                )
                            }
                    }
                    Text(
                        "Submit the UTR after making the payment. Your rent balance changes only after the owner verifies the bank/UPI transaction.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = amountText,
                        onValueChange = { amountText = it },
                        label = { Text("Amount paid (₹)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = utrText,
                        onValueChange = { utrText = it },
                        label = { Text("UPI / bank UTR (required)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Button(
                        onClick = {
                            val amount = amountText.toDoubleOrNull()
                            if (amount != null && amount > 0.0 && utrText.isNotBlank()) {
                                onSubmit(amount, utrText.trim())
                                utrText = ""
                            }
                        },
                        enabled = !isSubmitting && amountText.toDoubleOrNull()?.let {
                            it > 0.0 && it <= cycle.balance + 0.009
                        } == true && utrText.isNotBlank(),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(if (isSubmitting) "Submitting..." else "Submit rent payment")
                    }
                    errorMessage?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                }
                RentAttemptHistory(attempts)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OwnerRentManagementScreen(
    viewModel: RentViewModel,
    bookings: List<Booking> = emptyList(),
    onBack: () -> Unit,
    initialView: String = "Payments",
    onManageStudents: () -> Unit = {}
) {
    val state by viewModel.uiState.collectAsState()
    var expandedKey by remember { mutableStateOf("") }
    var selectedView by remember(initialView) { mutableStateOf(initialView) }
    var ownerHistorySearchQuery by remember { mutableStateOf("") }
    val searchQuery = ownerHistorySearchQuery.trim()
    val currentResidents = bookings.filter { booking ->
        booking.status == "APPROVED" && booking.actualVacatedDate.isBlank() &&
                (searchQuery.isBlank() ||
                        booking.studentName.contains(searchQuery, ignoreCase = true) ||
                        booking.propertyName.contains(searchQuery, ignoreCase = true))
    }.sortedBy { it.studentName.lowercase() }
    val formerResidents = bookings.filter { booking ->
        (booking.status == "COMPLETED" || booking.actualVacatedDate.isNotBlank()) &&
                (searchQuery.isBlank() ||
                        booking.studentName.contains(searchQuery, ignoreCase = true) ||
                        booking.propertyName.contains(searchQuery, ignoreCase = true))
    }.sortedByDescending { it.createdAt?.toDate()?.time ?: 0L }
    val filteredRentCycles = state.cycles.filter { cycle ->
        searchQuery.isBlank() ||
                cycle.studentName.contains(searchQuery, ignoreCase = true) ||
                cycle.propertyName.contains(searchQuery, ignoreCase = true)
    }

    LaunchedEffect(Unit) {
        viewModel.observeOwnerCycles()
        viewModel.generateMissingCycles()
    }

    // Token credit is rent already collected at booking time and applied to
    // this rent ledger. Include it alongside verified rent payments.
    val collected = state.cycles.sumOf { it.amountPaid + it.tokenCreditApplied }
    val outstanding = state.cycles.sumOf { it.balance.coerceAtLeast(0.0) }
    val overdue = state.cycles.filter { it.displayStatus() == "OVERDUE" }
        .sumOf { it.balance.coerceAtLeast(0.0) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Earnings & Rent") },
                navigationIcon = {
                    TextButton(onClick = onBack) { Text("Back") }
                }
            )
        }
    ) { padding ->
        PullToRefreshBox(
            isRefreshing = state.isLoading,
            onRefresh = {
                viewModel.observeOwnerCycles()
                viewModel.generateMissingCycles()
            },
            modifier = Modifier.fillMaxSize().padding(padding)
        ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp)
        ) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer
                )
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        "Total collected",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                    Text(
                        rupees(collected),
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                    Text(
                        "Includes verified rent and booking-token credits",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
            }
            Spacer(modifier = Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                RentSmallStat("Outstanding", rupees(outstanding), Modifier.weight(1f))
                RentSmallStat("Overdue", rupees(overdue), Modifier.weight(1f))
            }
            OutlinedTextField(
                value = ownerHistorySearchQuery,
                onValueChange = { ownerHistorySearchQuery = it },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                label = { Text("Search student or property") },
                placeholder = { Text("Enter a student or property name") }
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = selectedView == "Payments",
                    onClick = { selectedView = "Payments" },
                    label = { Text("Payments") }
                )
                FilterChip(
                    selected = selectedView == "Residents",
                    onClick = { selectedView = "Residents" },
                    label = { Text("Residents") }
                )
            }
            if (selectedView == "Residents") {
                Text(
                    "Residents lists students with a confirmed stay who have moved in and have not been marked as vacated. Resident history keeps completed or vacated stays for reference; it does not represent a current rent balance.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedButton(
                    onClick = onManageStudents,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.Groups, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Manage rooms & beds")
                }
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(top = 12.dp, bottom = 28.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    item {
                        Text("Current residents", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    }
                    if (currentResidents.isEmpty()) {
                        item { Text(if (searchQuery.isBlank()) "No active residents found." else "No matching current residents found.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    } else {
                        items(currentResidents, key = { "current-${it.id}" }) { booking ->
                            OwnerResidentSummaryCard(booking = booking, isFormerResident = false)
                        }
                    }
                    item {
                        Spacer(modifier = Modifier.height(8.dp))
                        Text("Resident history", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    }
                    if (formerResidents.isEmpty()) {
                        item { Text(if (searchQuery.isBlank()) "No former residents recorded yet." else "No matching resident history found.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    } else {
                        items(formerResidents, key = { "former-${it.id}" }) { booking ->
                            OwnerResidentSummaryCard(booking = booking, isFormerResident = true)
                        }
                    }
                }
            } else {
            Button(
                onClick = { viewModel.generateMissingCycles() },
                enabled = !state.isGenerating,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(if (state.isGenerating) "Generating..." else "Generate missing rent records")
            }
            state.message?.let { Text(it, color = MaterialTheme.colorScheme.primary) }
            state.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }

            if (state.isLoading && state.cycles.isEmpty()) {
                CircularProgressIndicator(modifier = Modifier.align(Alignment.CenterHorizontally))
            } else if (filteredRentCycles.isEmpty()) {
                Text(
                    if (searchQuery.isBlank()) "No rent records yet." else "No rent or payment records match this name.",
                    modifier = Modifier.padding(vertical = 20.dp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    contentPadding = PaddingValues(top = 12.dp, bottom = 28.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(filteredRentCycles, key = { "${it.bookingId}_${it.id}" }) { cycle ->
                        val key = "${cycle.bookingId}_${cycle.id}"
                        OwnerRentCycleCard(
                            cycle = cycle,
                            expanded = expandedKey == key,
                            attempts = if (expandedKey == key) state.paymentAttempts else emptyList(),
                            isSubmitting = state.isSubmitting,
                            onExpand = {
                                expandedKey = if (expandedKey == key) "" else key
                                if (expandedKey == key) {
                                    viewModel.clearMessages()
                                    viewModel.observePaymentAttempts(cycle.bookingId, cycle.id)
                                }
                            },
                            onVerify = { attemptId ->
                                viewModel.verifyPayment(cycle.bookingId, cycle.id, attemptId)
                            },
                            onReject = { attemptId, reason ->
                                viewModel.rejectPayment(cycle.bookingId, cycle.id, attemptId, reason)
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
private fun OwnerResidentSummaryCard(
    booking: Booking,
    isFormerResident: Boolean
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(booking.studentName.ifBlank { "Student" }, fontWeight = FontWeight.Bold)
                Text(
                    if (isFormerResident) "Former" else "Active",
                    color = if (isFormerResident) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold
                )
            }
            Text(booking.propertyName, style = MaterialTheme.typography.bodyMedium)
            Text(
                "Room ${booking.roomNumber.ifBlank { "—" }} • Bed ${booking.bedNumber.ifBlank { "—" }}",
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text("Monthly rent: ${rupees(booking.monthlyRent)}", fontWeight = FontWeight.Medium)
            if (booking.moveInDate.isNotBlank()) {
                Text("Move-in: ${displayDate(booking.moveInDate)}", style = MaterialTheme.typography.bodySmall)
            }
            if (booking.approvedMoveOutDate.isNotBlank()) {
                Text("Move-out: ${displayDate(booking.approvedMoveOutDate)}", style = MaterialTheme.typography.bodySmall)
            }
            if (booking.studentPhone.isNotBlank()) {
                Text("Phone: ${booking.studentPhone}", style = MaterialTheme.typography.bodySmall)
            }
            if (booking.studentEmail.isNotBlank()) {
                Text("Email: ${booking.studentEmail}", style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
private fun OwnerRentCycleCard(
    cycle: RentCycle,
    expanded: Boolean,
    attempts: List<RentPaymentAttempt>,
    isSubmitting: Boolean,
    onExpand: () -> Unit,
    onVerify: (String) -> Unit,
    onReject: (String, String) -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(cycle.studentName.ifBlank { "Student" }, fontWeight = FontWeight.Bold)
            Text("${cycle.propertyName} • ${cycle.month}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text("Outstanding", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(rupees(cycle.balance), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                }
                Text(
                    cycle.displayStatus(),
                    fontWeight = FontWeight.Bold,
                    color = when (cycle.displayStatus()) {
                        "PAID" -> MaterialTheme.colorScheme.primary
                        "OVERDUE" -> MaterialTheme.colorScheme.error
                        else -> MaterialTheme.colorScheme.tertiary
                    }
                )
            }
            OutlinedButton(onClick = onExpand, modifier = Modifier.fillMaxWidth()) {
                Text(if (expanded) "Hide details" else "View rent and payment details")
            }
            if (expanded) {
                Divider(color = MaterialTheme.colorScheme.outlineVariant)
                Text("RENT DETAILS", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
                RentDetailRow("Occupied period", "${displayDate(cycle.periodStart)} – ${displayDate(cycle.periodEnd)}")
                RentDetailRow("Rent due", rupees(cycle.amountDue))
                if (cycle.tokenCreditApplied > 0.009) {
                    RentDetailRow("Token credited", rupees(cycle.tokenCreditApplied), MaterialTheme.colorScheme.primary)
                }
                RentDetailRow("Verified payments", rupees(cycle.amountPaid))
                if (cycle.creditAmount > 0.009) {
                    RentDetailRow("Available credit", rupees(cycle.creditAmount), MaterialTheme.colorScheme.primary)
                }
                RentDetailRow("Due date", displayDate(cycle.dueDate))
                RentDetailRow("Grace period ends", displayDate(cycle.graceEndDate))
                Divider(color = MaterialTheme.colorScheme.outlineVariant)
                Text("PAYMENT SUBMISSIONS", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
                if (attempts.isEmpty()) {
                    Text("No rent payment submissions for this cycle.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                attempts.forEach { attempt ->
                    OwnerRentAttemptItem(
                        attempt = attempt,
                        isSubmitting = isSubmitting,
                        onVerify = { onVerify(attempt.id) },
                        onReject = { reason -> onReject(attempt.id, reason) }
                    )
                }
            }
        }
    }
}

@Composable
private fun RentDetailRow(
    label: String,
    value: String,
    valueColor: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.onSurface
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.Top
    ) {
        Text(label, modifier = Modifier.weight(0.9f), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, modifier = Modifier.weight(1.1f), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, color = valueColor, textAlign = androidx.compose.ui.text.style.TextAlign.End)
    }
}

@Composable
private fun OwnerRentAttemptItem(
    attempt: RentPaymentAttempt,
    isSubmitting: Boolean,
    onVerify: () -> Unit,
    onReject: (String) -> Unit
) {
    var showRejectDialog by remember(attempt.id) { mutableStateOf(false) }
    var showVerifyDialog by remember(attempt.id) { mutableStateOf(false) }
    var reason by remember(attempt.id) { mutableStateOf("UTR could not be verified against the transaction record.") }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Text("Payment: ${rupees(attempt.amount)}", fontWeight = FontWeight.SemiBold)
            RentDetailRow("UTR / reference", attempt.utr)
            RentDetailRow("Status", attempt.status, MaterialTheme.colorScheme.primary)
            if (!attempt.rejectionReason.isNullOrBlank()) {
                Text("Reason: ${attempt.rejectionReason}", color = MaterialTheme.colorScheme.error)
            }
            if (attempt.status == RentPaymentStatus.SUBMITTED) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { showVerifyDialog = true },
                        enabled = !isSubmitting,
                        modifier = Modifier.weight(1f)
                    ) { Text("Verify") }
                    OutlinedButton(
                        onClick = { showRejectDialog = true },
                        enabled = !isSubmitting,
                        modifier = Modifier.weight(1f)
                    ) { Text("Reject") }
                }
            }
        }
    }

    if (showVerifyDialog) {
        AlertDialog(
            onDismissRequest = { showVerifyDialog = false },
            title = { Text("Verify rent payment") },
            text = {
                Text("Confirm only after checking the actual bank/UPI transaction history and matching the UTR and amount.")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onVerify()
                        showVerifyDialog = false
                    }
                ) { Text("Confirm verification") }
            },
            dismissButton = {
                TextButton(onClick = { showVerifyDialog = false }) { Text("Cancel") }
            }
        )
    }

    if (showRejectDialog) {
        AlertDialog(
            onDismissRequest = { showRejectDialog = false },
            title = { Text("Reject rent payment") },
            text = {
                OutlinedTextField(
                    value = reason,
                    onValueChange = { reason = it },
                    label = { Text("Reason") },
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (reason.isNotBlank()) {
                            onReject(reason.trim())
                            showRejectDialog = false
                        }
                    }
                ) { Text("Reject payment") }
            },
            dismissButton = {
                TextButton(onClick = { showRejectDialog = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun RentAttemptHistory(attempts: List<RentPaymentAttempt>) {
    if (attempts.isEmpty()) return
    Text("Payment submission history", fontWeight = FontWeight.Bold)
    attempts.forEach { attempt ->
        Column(modifier = Modifier.padding(vertical = 4.dp)) {
            Text("${rupees(attempt.amount)} • ${attempt.status}")
            Text("UTR: ${attempt.utr}", style = MaterialTheme.typography.bodySmall)
            if (!attempt.rejectionReason.isNullOrBlank()) {
                Text(attempt.rejectionReason, color = MaterialTheme.colorScheme.error)
            }
        }
    }
}

@Composable
private fun RentSummaryCard(
    title: String,
    primary: String,
    secondary: String
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
        shape = RoundedCornerShape(16.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(title, color = MaterialTheme.colorScheme.onSecondaryContainer)
            Text(primary, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Text(secondary, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun RentSmallStat(
    title: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Card(modifier = modifier, shape = RoundedCornerShape(14.dp)) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(value, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
            Text(title, style = MaterialTheme.typography.bodySmall)
        }
    }
}
