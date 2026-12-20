
package com.splitstay.app.student.presentation

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private enum class BedStatus {
    AVAILABLE, NOTICE, LOCKED, OCCUPIED
}

private data class DemoBed(
    val number: String,
    val status: BedStatus
)

// --------------------------------------------------
// 1. PROPERTY DETAILS SCREEN
// --------------------------------------------------

@Composable
fun StudentPropertyDetailsScreen(
    propertyName: String = "Sunrise Student Residency",
    onSelectBeds: () -> Unit = {},
    onBack: () -> Unit = {}
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.Default.ArrowBack, contentDescription = "Back")
            }

            Text(
                "Property Details",
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
        }

        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(190.dp)
                        .background(
                            MaterialTheme.colorScheme.primaryContainer,
                            RoundedCornerShape(20.dp)
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            Icons.Default.Apartment,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(55.dp)
                        )
                        Text(
                            "Property photos will appear here",
                            color = MaterialTheme.colorScheme.primary,
                            fontSize = 13.sp
                        )
                    }
                }
            }

            item {
                Text(
                    propertyName,
                    fontSize = 23.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(top = 8.dp)
                ) {
                    Icon(
                        Icons.Default.LocationOn,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        "Property location will appear here",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 13.sp
                    )
                }
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    DetailTag("Verified Property", MaterialTheme.colorScheme.secondaryContainer)
                    DetailTag("Beds available", MaterialTheme.colorScheme.primaryContainer)
                }
            }

            item {
                Text(
                    "About this property",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    "Property description, house rules and important information will be displayed here once the owner publishes the listing.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    lineHeight = 21.sp,
                    modifier = Modifier.padding(top = 8.dp)
                )
            }

            item {
                Text(
                    "Facilities & Amenities",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )

                Column(
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.padding(top = 12.dp)
                ) {
                    AmenityRow(Icons.Default.Wifi, "Wi-Fi")
                    AmenityRow(Icons.Default.Restaurant, "Food facilities")
                    AmenityRow(Icons.Default.LocalLaundryService, "Laundry")
                    AmenityRow(Icons.Default.Security, "Security")
                    AmenityRow(Icons.Default.WaterDrop, "Water supply")
                }
            }

            item {
                Text(
                    "Rent & Charges",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )

                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surface
                    ),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        PriceRow("Monthly rent", "Shown by owner")
                        PriceRow("Security deposit", "Shown by owner")
                        PriceRow("Additional charges", "As applicable")
                    }
                }
            }
        }

        Button(
            onClick = onSelectBeds,
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp)
                .height(54.dp),
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.primary
            )
        ) {
            Text("View Rooms & Available Beds")
        }
    }
}

// --------------------------------------------------
// 2. ROOM AND BED SELECTION SCREEN
// --------------------------------------------------

@Composable
fun StudentBedSelectionScreen(
    onContinue: (String) -> Unit = {},
    onBack: () -> Unit = {}
) {
    val beds = listOf(
        DemoBed("A1", BedStatus.AVAILABLE),
        DemoBed("A2", BedStatus.OCCUPIED),
        DemoBed("A3", BedStatus.AVAILABLE),
        DemoBed("A4", BedStatus.LOCKED),
        DemoBed("B1", BedStatus.NOTICE),
        DemoBed("B2", BedStatus.AVAILABLE)
    )

    var selectedBed by remember { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(20.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(Icons.Default.ArrowBack, contentDescription = "Back")
            }
            Text(
                "Choose Your Bed",
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
        }

        Text(
            "Select a room and choose an available bed.",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(vertical = 12.dp)
        )

        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            shape = RoundedCornerShape(18.dp)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    "Room A — Shared Accommodation",
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    "Monthly rent: To be confirmed",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 13.sp,
                    modifier = Modifier.padding(top = 5.dp)
                )

                Spacer(modifier = Modifier.height(18.dp))

                Text(
                    "Select a bed",
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )

                Spacer(modifier = Modifier.height(16.dp))

                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    beds.chunked(3).forEach { rowBeds ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            rowBeds.forEach { bed ->
                                BedCard(
                                    bed = bed,
                                    selected = selectedBed == bed.number,
                                    modifier = Modifier.weight(1f),
                                    onClick = {
                                        if (
                                            bed.status == BedStatus.AVAILABLE
                                        ) {
                                            selectedBed = bed.number
                                        }
                                    }
                                )
                            }
                            repeat(3 - rowBeds.size) {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(20.dp))

        Text(
            "Bed status",
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface
        )

        Spacer(modifier = Modifier.height(10.dp))

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            LegendRow(MaterialTheme.colorScheme.secondary, "Available")
            LegendRow(MaterialTheme.colorScheme.tertiary, "Notice period")
            LegendRow(MaterialTheme.colorScheme.tertiary, "Temporarily locked")
            LegendRow(MaterialTheme.colorScheme.outline, "Occupied")
        }

        Spacer(modifier = Modifier.weight(1f))

        Button(
            onClick = { onContinue(selectedBed) },
            enabled = selectedBed.isNotEmpty(),
            modifier = Modifier
                .fillMaxWidth()
                .height(54.dp),
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.primary
            )
        ) {
            Text("Continue with Bed $selectedBed")
        }
    }
}

// --------------------------------------------------
// 3. BOOKING SUMMARY SCREEN
// --------------------------------------------------

@Composable
fun StudentBookingSummaryScreen(
    selectedBed: String,
    onConfirmBooking: () -> Unit = {},
    onBack: () -> Unit = {}
) {
    var months by remember { mutableIntStateOf(1) }

    // Demonstration values only; actual amounts come from Firestore.
    val monthlyRent = 6000
    val deposit = 6000
    val serviceFee = 200
    val total = monthlyRent * months + deposit + serviceFee

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(20.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(Icons.Default.ArrowBack, contentDescription = "Back")
            }
            Text(
                "Booking Summary",
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
        }

        Spacer(modifier = Modifier.height(20.dp))

        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            shape = RoundedCornerShape(18.dp)
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    "Sunrise Student Residency",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    "Selected bed: $selectedBed",
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.SemiBold
                )

                HorizontalDivider()

                Text(
                    "Booking duration",
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("$months month(s)")
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = {
                                if (months > 1) months--
                            }
                        ) {
                            Icon(Icons.Default.Remove, null)
                        }
                        Text("$months")
                        IconButton(
                            onClick = {
                                if (months < 12) months++
                            }
                        ) {
                            Icon(Icons.Default.Add, null)
                        }
                    }
                }

                HorizontalDivider()

                Text(
                    "Payment breakdown",
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )

                PriceRow("Monthly rent × $months", "₹${monthlyRent * months}")
                PriceRow("Security deposit", "₹$deposit")
                PriceRow("Service fee (demo)", "₹$serviceFee")

                HorizontalDivider()

                PriceRow(
                    "Estimated total",
                    "₹$total",
                    emphasized = true
                )
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        Text(
            "The final amount, taxes and refundable deposit will be confirmed using the owner's published pricing and booking policy.",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 12.sp,
            lineHeight = 18.sp
        )

        Spacer(modifier = Modifier.weight(1f))

        Button(
            onClick = onConfirmBooking,
            modifier = Modifier
                .fillMaxWidth()
                .height(54.dp),
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.primary
            )
        ) {
            Text("Continue to Booking Confirmation")
        }
    }
}

// --------------------------------------------------
// 4. BOOKING CONFIRMATION SCREEN
// --------------------------------------------------

@Composable
fun StudentBookingConfirmationScreen(
    bookingId: String = "Pending",
    onViewBookings: () -> Unit = {},
    onGoHome: () -> Unit = {}
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Surface(
            color = MaterialTheme.colorScheme.secondaryContainer,
            shape = CircleShape,
            modifier = Modifier.size(100.dp)
        ) {
            Icon(
                Icons.Default.CheckCircle,
                contentDescription = "Booking submitted",
                tint = MaterialTheme.colorScheme.secondary,
                modifier = Modifier.padding(20.dp)
            )
        }

        Spacer(modifier = Modifier.height(24.dp))

        Text(
            "Booking Request Created!",
            fontSize = 25.sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface
        )

        Spacer(modifier = Modifier.height(12.dp))

        Text(
            "Your booking request has been submitted. You can check its current status in My Bookings.",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            lineHeight = 22.sp
        )

        Spacer(modifier = Modifier.height(24.dp))

        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(18.dp)) {
                Text(
                    "Booking reference",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 13.sp
                )
                Text(
                    bookingId,
                    color = MaterialTheme.colorScheme.primary,
                    fontSize = 19.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(top = 6.dp)
                )
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    "Status: Awaiting confirmation",
                    color = MaterialTheme.colorScheme.tertiary,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }

        Spacer(modifier = Modifier.height(28.dp))

        Button(
            onClick = onViewBookings,
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp),
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.primary
            )
        ) {
            Text("View My Bookings")
        }

        TextButton(onClick = onGoHome) {
            Text("Back to Home", color = MaterialTheme.colorScheme.primary)
        }
    }
}

// --------------------------------------------------
// SHARED UI COMPONENTS
// --------------------------------------------------

@Composable
private fun DetailTag(
    title: String,
    backgroundColor: Color
) {
    Surface(
        color = backgroundColor,
        shape = RoundedCornerShape(20.dp)
    ) {
        Text(
            title,
            modifier = Modifier.padding(
                horizontal = 12.dp,
                vertical = 8.dp
            ),
            color = MaterialTheme.colorScheme.onSurface,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium
        )
    }
}

@Composable
private fun AmenityRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.primary)
        Text(
            title,
            modifier = Modifier.padding(start = 12.dp),
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

@Composable
private fun PriceRow(
    title: String,
    amount: String,
    emphasized: Boolean = false
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            title,
            color = if (emphasized) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
            fontWeight = if (emphasized) FontWeight.Bold else FontWeight.Normal
        )
        Text(
            amount,
            color = MaterialTheme.colorScheme.onSurface,
            fontWeight = if (emphasized) FontWeight.Bold else FontWeight.Medium
        )
    }
}

@Composable
private fun BedCard(
    bed: DemoBed,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val bedColor = when (bed.status) {
        BedStatus.AVAILABLE -> MaterialTheme.colorScheme.secondary
        BedStatus.NOTICE -> MaterialTheme.colorScheme.tertiary
        BedStatus.LOCKED -> MaterialTheme.colorScheme.tertiary
        BedStatus.OCCUPIED -> MaterialTheme.colorScheme.outline
    }

    Column(
        modifier = modifier
            .background(
                if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
                RoundedCornerShape(14.dp)
            )
            .clickable(
                enabled = bed.status == BedStatus.AVAILABLE,
                onClick = onClick
            )
            .padding(vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(
            Icons.Default.Bed,
            contentDescription = null,
            tint = bedColor,
            modifier = Modifier.size(30.dp)
        )
        Text(
            bed.number,
            color = MaterialTheme.colorScheme.onSurface,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(top = 6.dp)
        )
        Text(
            bed.status.name.lowercase().replaceFirstChar { it.uppercase() },
            color = bedColor,
            fontSize = 10.sp
        )
    }
}

@Composable
private fun LegendRow(
    color: Color,
    label: String
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(12.dp)
                .background(color, CircleShape)
        )
        Text(
            label,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 13.sp,
            modifier = Modifier.padding(start = 10.dp)
        )
    }
}
