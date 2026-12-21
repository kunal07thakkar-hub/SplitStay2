
package com.splitstay.app.student.presentation

import android.content.Intent
import android.net.Uri

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Divider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.splitstay.app.property.data.PropertyListing
import com.splitstay.app.room.data.Room
import java.util.Locale
import coil.compose.AsyncImage

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StudentPropertyDetailsScreen(
    property: PropertyListing?,
    rooms: List<Room> = emptyList(),
    isRoomsLoading: Boolean = false,
    isLoading: Boolean,
    errorMessage: String?,
    onBack: () -> Unit,
    onViewRooms: () -> Unit,
    onRetry: () -> Unit
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Property details") },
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
            when {
                property != null -> {
                    val context = LocalContext.current
                    val mapQuery = listOf(property.address, property.city, property.pincode)
                        .filter { it.isNotBlank() }
                        .joinToString(", ")
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        if (property.coverImageUrl.isNotBlank()) {
                            AsyncImage(
                                model = property.coverImageUrl,
                                contentDescription = "Photo of ${property.propertyName}",
                                modifier = Modifier.fillMaxWidth().height(240.dp).clip(RoundedCornerShape(24.dp)),
                                contentScale = ContentScale.Crop
                            )
                        } else {
                            Card(
                                modifier = Modifier.fillMaxWidth().height(120.dp),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                            ) {
                                Column(
                                    modifier = Modifier.fillMaxSize().padding(16.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.Center
                                ) {
                                    Text("Property photo not provided", color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(20.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.primaryContainer
                            )
                        ) {
                            Column(modifier = Modifier.padding(20.dp)) {
                                Text(
                                    text = property.propertyName,
                                    style = MaterialTheme.typography.headlineSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )

                                Spacer(modifier = Modifier.height(8.dp))

                                Text(
                                    text = "${property.propertyType} • ${property.genderPreference}",
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )

                                Spacer(modifier = Modifier.height(16.dp))

                                Text(
                                    text = "₹${String.format(Locale("en", "IN"), "%,.0f", property.monthlyRent)}",
                                    style = MaterialTheme.typography.headlineMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )

                                Text(
                                    text = "Starting monthly rent",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                                Text(
                                    "The exact monthly rent is shown on each bed and may vary by room or bed type.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }
                        }

                        DetailsSection(title = "Location") {
                            DetailRow(
                                label = "Address",
                                value = property.address
                            )
                            DetailRow(
                                label = "City",
                                value = property.city
                            )
                            DetailRow(
                                label = "Pincode",
                                value = property.pincode
                            )
                        }

                        DetailsSection(title = "Property information") {
                            DetailRow(
                                label = "Property type",
                                value = property.propertyType
                            )
                            DetailRow(
                                label = "Accommodation",
                                value = property.genderPreference
                            )

                        }

                        if (property.amenities.isNotEmpty()) {
                            DetailsSection(title = "Amenities") {
                                property.amenities.chunked(4).forEach { amenityRow ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        amenityRow.forEach { amenity ->
                                            Column(
                                                modifier = Modifier.weight(1f).padding(vertical = 6.dp),
                                                horizontalAlignment = Alignment.CenterHorizontally,
                                                verticalArrangement = Arrangement.spacedBy(7.dp)
                                            ) {
                                                androidx.compose.material3.Surface(
                                                    shape = RoundedCornerShape(14.dp),
                                                    color = MaterialTheme.colorScheme.primaryContainer
                                                ) {
                                                    Icon(
                                                        amenityIcon(amenity),
                                                        contentDescription = amenity,
                                                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                                        modifier = Modifier.padding(11.dp).size(22.dp)
                                                    )
                                                }
                                                Text(
                                                    amenity,
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = MaterialTheme.colorScheme.onSurface,
                                                    textAlign = androidx.compose.ui.text.style.TextAlign.Center
                                                )
                                            }
                                        }
                                        repeat(4 - amenityRow.size) {
                                            Spacer(modifier = Modifier.weight(1f))
                                        }
                                    }
                                }
                            }
                        }

                        if (mapQuery.isNotBlank()) {
                            DetailsSection(title = "Map and directions") {
                                Text(
                                    "Open the property address in your maps app to check the route and nearby landmarks.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                OutlinedButton(
                                    onClick = {
                                        val mapUri = Uri.parse("https://www.google.com/maps/search/?api=1&query=${Uri.encode(mapQuery)}")
                                        context.startActivity(Intent(Intent.ACTION_VIEW, mapUri))
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                    colors = ButtonDefaults.outlinedButtonColors(
                                        containerColor = androidx.compose.ui.graphics.Color(0xFFE0F2FE),
                                        contentColor = androidx.compose.ui.graphics.Color(0xFF1E40AF)
                                    )
                                ) {
                                    Text("Open location in Maps")
                                }
                            }
                        }

                        if (property.description.isNotBlank()) {
                            DetailsSection(title = "About this property") {
                                Text(
                                    text = property.description,
                                    style = MaterialTheme.typography.bodyLarge
                                )
                            }
                        }

                        DetailsSection(title = "Rooms") {
                            if (isRoomsLoading && rooms.isEmpty()) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                                    horizontalArrangement = Arrangement.Center
                                ) {
                                    CircularProgressIndicator()
                                }
                            } else if (rooms.isEmpty()) {
                                Text(
                                    "Room details are not available yet.",
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            } else {
                                val sharingSummary = rooms.groupingBy { it.capacity }.eachCount().toSortedMap()
                                if (sharingSummary.isNotEmpty()) {
                                    Text(
                                        "Sharing options",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    sharingSummary.forEach { (capacity, roomCount) ->
                                        Text(
                                            "$capacity-sharing • $roomCount rooms",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                }
                                rooms.forEach { room ->
                                    Card(
                                        modifier = Modifier.fillMaxWidth(),
                                        shape = RoundedCornerShape(16.dp),
                                        colors = CardDefaults.cardColors(
                                            containerColor = MaterialTheme.colorScheme.surface
                                        )
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth().padding(14.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                                Text(
                                                    "Room ${room.roomNumber}",
                                                    style = MaterialTheme.typography.titleMedium,
                                                    fontWeight = FontWeight.SemiBold
                                                )
                                                Text(
                                                    room.roomType.ifBlank { "Room" },
                                                    color = MaterialTheme.colorScheme.primary,
                                                    style = MaterialTheme.typography.labelLarge
                                                )
                                                Text(
                                                    "${room.capacity} beds · ${room.bedCount} listed",
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    style = MaterialTheme.typography.bodySmall
                                                )
                                            }
                                            Icon(
                                                Icons.Default.ChevronRight,
                                                contentDescription = "View room beds",
                                                tint = MaterialTheme.colorScheme.primary
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        OutlinedButton(
                            onClick = onViewRooms,
                            modifier = Modifier.fillMaxWidth(),
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = androidx.compose.ui.graphics.Color(0xFFDCFCE7),
                                contentColor = androidx.compose.ui.graphics.Color(0xFF166534)
                            )
                        ) {
                            Text("Browse rooms and available beds")
                        }
                    }
                }

                isLoading -> {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        CircularProgressIndicator()
                        Spacer(modifier = Modifier.height(12.dp))
                        Text("Loading property details...")
                    }
                }

                else -> {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Text(
                            text = errorMessage ?: "Property details are not available.",
                            color = MaterialTheme.colorScheme.error
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Button(onClick = onRetry) {
                            Text("Try again")
                        }
                        Text(
                            text = "You can also go back to Explore.",
                            modifier = Modifier.padding(top = 8.dp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        OutlinedButton(
                            onClick = onBack,
                            modifier = Modifier.padding(top = 8.dp)
                        ) {
                            Text("Back to Explore")
                        }
                    }
                }
            }
        }
    }
}

private fun amenityIcon(amenity: String): ImageVector = when (amenity.trim().lowercase()) {
    "free wi-fi" -> Icons.Default.Wifi
    "late-night entry" -> Icons.Default.AccessTime
    "car parking" -> Icons.Default.LocalParking
    "24×7 electricity", "electricity included" -> Icons.Default.Power
    "laundry", "washing machine" -> Icons.Default.LocalLaundryService
    "cooking allowed" -> Icons.Default.Restaurant
    "air conditioning" -> Icons.Default.AcUnit
    "24×7 water", "ro water" -> Icons.Default.WaterDrop
    "fridge" -> Icons.Default.Kitchen
    "geyser" -> Icons.Default.Whatshot
    "police verification" -> Icons.Default.VerifiedUser
    "cctv" -> Icons.Default.Videocam
    "two-wheeler parking" -> Icons.Default.TwoWheeler
    "temple nearby" -> Icons.Default.Place
    "balcony" -> Icons.Default.Deck
    "shop nearby" -> Icons.Default.Store
    else -> Icons.Default.CheckCircle
}

@Composable
private fun DetailsSection(
    title: String,
    content: @Composable () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            Divider()
            content()
        }
    }
}

@Composable
private fun DetailRow(
    label: String,
    value: String
) {
    if (value.isNotBlank()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = label,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = value,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.weight(1f)
            )
        }
    }
}