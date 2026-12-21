
package com.splitstay.app.owner.presentation

import android.location.Geocoder

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import coil.compose.AsyncImage
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.splitstay.app.ui.theme.ArcticBlue
import com.splitstay.app.ui.theme.BedLocked
import com.splitstay.app.ui.theme.CoolMint
import com.splitstay.app.ui.theme.SecondaryText
import com.splitstay.app.ui.theme.SoftCoral
import com.splitstay.app.ui.theme.SoftAmber
import com.splitstay.app.ui.theme.MutedGreen
import com.splitstay.app.ui.theme.SlateText
import com.splitstay.app.ui.theme.BrandIndigoDark
import com.splitstay.app.ui.theme.AppBackground
import com.splitstay.app.property.data.PropertyListing
import com.splitstay.app.property.data.PropertyDraft
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

private val OwnerBlue = BrandIndigoDark
private val OwnerBackground = AppBackground
private val OwnerText = SlateText
private val OwnerGreen = MutedGreen
private val OwnerOrange = SoftAmber

private val PropertyAmenityOptions = listOf(
    "Free Wi-Fi", "Late-night entry", "Car parking", "24×7 electricity",
    "Laundry", "Cooking allowed", "Air conditioning", "24×7 water",
    "Fridge", "Geyser", "Police verification", "CCTV",
    "Two-wheeler parking", "Electricity included", "Temple nearby",
    "Balcony", "Shop nearby", "RO water", "Washing machine",
    "Study table", "Wardrobe / locker", "Housekeeping", "Common lounge",
    "Fire safety"
)

// --------------------------------------------------
// 1. OWNER DASHBOARD
// --------------------------------------------------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OwnerDashboardScreen(
    ownerName: String = "Property Owner",
    propertyName: String = "",
    propertyCount: Int = 0,
    occupiedBedCount: Int = 0,
    availableBedCount: Int = 0,
    newRequestCount: Int = 0,
    newInquiryCount: Int = 0,
    pendingMoveOutCount: Int = 0,
    totalEarnings: Double = 0.0,
    isLoading: Boolean = false,
    errorMessage: String? = null,
    onRetry: () -> Unit = {},
    onPropertiesClick: () -> Unit = {},
    onBookingsClick: () -> Unit = {},
    onBedsClick: () -> Unit = {},
    onEarningsClick: () -> Unit = {},
    onProfileClick: () -> Unit = {},
    unreadNotificationCount: Int = 0,
    onNotificationsClick: () -> Unit = {},
    onBackClick: () -> Unit = {}
) {
    PullToRefreshBox(
        isRefreshing = isLoading,
        onRefresh = onRetry,
        modifier = Modifier.fillMaxSize()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(OwnerBackground)
        ) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 20.dp, top = 20.dp, end = 20.dp, bottom = 32.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp)
            ) {
                if (isLoading) {
                    item {
                        LinearProgressIndicator(
                            modifier = Modifier.fillMaxWidth(),
                            color = OwnerBlue
                        )
                    }
                }

                if (errorMessage != null) {
                    item {
                        Card(
                            colors = CardDefaults.cardColors(
                                containerColor = SoftCoral
                            ),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Column(modifier = Modifier.padding(16.dp)) {
                                Text(
                                    "Unable to load owner information",
                                    fontWeight = FontWeight.SemiBold,
                                    color = OwnerText
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    errorMessage,
                                    color = SecondaryText,
                                    fontSize = 13.sp
                                )
                                TextButton(onClick = onRetry) {
                                    Text("Try again", color = OwnerBlue)
                                }
                            }
                        }
                    }
                }

                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                "Hello, $ownerName",
                                fontSize = 23.sp,
                                fontWeight = FontWeight.Bold,
                                color = OwnerText
                            )
                        }

                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Box {
                                Surface(shape = CircleShape, color = ArcticBlue, modifier = Modifier.size(44.dp)) {
                                    IconButton(onClick = onNotificationsClick) {
                                        Icon(Icons.Default.Notifications, contentDescription = "Notifications", tint = OwnerBlue, modifier = Modifier.size(25.dp))
                                    }
                                }
                                if (unreadNotificationCount > 0) {
                                    Box(modifier = Modifier.align(Alignment.TopEnd).size(11.dp).background(Color(0xFFE53935), CircleShape))
                                }
                            }
                            Surface(shape = CircleShape, color = ArcticBlue, modifier = Modifier.size(44.dp)) {
                                IconButton(onClick = onProfileClick) {
                                    Icon(Icons.Default.AccountCircle, contentDescription = "Profile", tint = OwnerBlue, modifier = Modifier.size(28.dp))
                                }
                            }
                        }
                    }
                }

                if (propertyName.isNotBlank()) {
                    item {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = ArcticBlue),
                            shape = RoundedCornerShape(18.dp)
                        ) {
                            Text(
                                propertyName,
                                fontSize = 17.sp,
                                fontWeight = FontWeight.Bold,
                                color = OwnerBlue,
                                modifier = Modifier.fillMaxWidth().padding(18.dp)
                            )
                        }
                    }
                }

                item {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("Overview", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = OwnerText)
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                OwnerStatCard(
                                    "Total occupied beds",
                                    occupiedBedCount.toString(),
                                    Icons.Default.Bed,
                                    Modifier.weight(1f).height(116.dp),
                                    onBedsClick
                                )
                                OwnerStatCard(
                                    "Available beds",
                                    availableBedCount.toString(),
                                    Icons.Default.BedroomParent,
                                    Modifier.weight(1f).height(116.dp),
                                    onBedsClick
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                OwnerStatCard(
                                    "Total properties",
                                    propertyCount.toString(),
                                    Icons.Default.Apartment,
                                    Modifier.weight(1f).height(116.dp),
                                    onPropertiesClick
                                )
                                OwnerStatCard(
                                    "Pending booking approvals",
                                    newRequestCount.toString(),
                                    Icons.Default.Bookmark,
                                    Modifier.weight(1f).height(116.dp),
                                    onBookingsClick
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                OwnerStatCard(
                                    "New bed inquiries",
                                    newInquiryCount.toString(),
                                    Icons.Default.MarkEmailUnread,
                                    Modifier.weight(1f).height(116.dp),
                                    onBookingsClick
                                )
                                OwnerStatCard(
                                    "Pending move-out requests",
                                    pendingMoveOutCount.toString(),
                                    Icons.Default.EventBusy,
                                    Modifier.weight(1f).height(116.dp),
                                    onBookingsClick
                                )
                            }
                            OwnerStatCard(
                                "Total earnings",
                                "₹" + String.format(Locale("en", "IN"), "%,.0f", totalEarnings),
                                Icons.Default.AccountBalanceWallet,
                                Modifier.fillMaxWidth().height(104.dp),
                                onEarningsClick
                            )
                        }
                    }
                }

                item {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Quick Management", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = OwnerText)
                        OwnerActionItem(Icons.Default.Apartment, "Properties", "View and edit your properties", onPropertiesClick)
                        OwnerActionItem(Icons.Default.Bed, "Room & beds", "Manage rooms and bed availability", onBedsClick)
                        OwnerActionItem(Icons.Default.Bookmark, "Booking requests", "Review student booking requests", onBookingsClick)
                        OwnerActionItem(Icons.Default.AccountBalanceWallet, "Rent & earnings", "Review rent and payment records", onEarningsClick)
                    }
                }

            }
        }
    }
}

// --------------------------------------------------
// 2. MY PROPERTIES
// --------------------------------------------------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OwnerMyPropertiesScreen(
    properties: List<PropertyListing>,
    isLoading: Boolean,
    errorMessage: String?,
    onRetry: () -> Unit,
    onAddProperty: () -> Unit,
    onEditProperty: (PropertyListing) -> Unit,
    onBack: () -> Unit = {}
) {
    PullToRefreshBox(
        isRefreshing = isLoading,
        onRefresh = onRetry,
        modifier = Modifier.fillMaxSize()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(OwnerBackground)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Default.ArrowBack, contentDescription = "Back")
                    }
                    Text(
                        "My Properties",
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold,
                        color = OwnerText
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    FilledTonalButton(
                        onClick = onAddProperty,
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = ArcticBlue,
                            contentColor = OwnerBlue
                        )
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null)
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Add")
                    }
                }
            }

            when {
                isLoading && properties.isEmpty() -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(color = OwnerBlue)
                    }
                }

                errorMessage != null && properties.isEmpty() -> {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            Icons.Default.CloudOff,
                            contentDescription = null,
                            tint = OwnerOrange,
                            modifier = Modifier.size(42.dp)
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            "Unable to load properties",
                            fontWeight = FontWeight.SemiBold,
                            color = OwnerText
                        )
                        Text(
                            errorMessage,
                            color = SecondaryText,
                            fontSize = 13.sp
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Button(
                            onClick = onRetry,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = OwnerBlue
                            )
                        ) {
                            Text("Try again")
                        }
                    }
                }

                properties.isEmpty() -> {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            Icons.Default.Apartment,
                            contentDescription = null,
                            tint = OwnerBlue,
                            modifier = Modifier.size(58.dp)
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                        Text(
                            "No properties yet",
                            fontSize = 19.sp,
                            fontWeight = FontWeight.Bold,
                            color = OwnerText
                        )
                        Text(
                            "Add your first PG, hostel or apartment to get started.",
                            color = SecondaryText,
                            fontSize = 14.sp
                        )
                        Spacer(modifier = Modifier.height(18.dp))
                        Button(
                            onClick = onAddProperty,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = OwnerBlue
                            )
                        ) {
                            Icon(Icons.Default.Add, contentDescription = null)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Add Property")
                        }
                    }
                }

                else -> {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(
                            start = 16.dp,
                            end = 16.dp,
                            top = 4.dp,
                            bottom = 24.dp
                        ),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        items(
                            items = properties,
                            key = { it.id }
                        ) { property ->
                            PropertyListingCard(property = property, onEdit = { onEditProperty(property) })
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PropertyListingCard(property: PropertyListing, onEdit: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            if (property.coverImageUrl.isNotBlank()) {
                AsyncImage(
                    model = property.coverImageUrl,
                    contentDescription = "Photo of ${property.propertyName}",
                    modifier = Modifier.fillMaxWidth().height(150.dp),
                    contentScale = ContentScale.Crop
                )
                Spacer(modifier = Modifier.height(12.dp))
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        property.propertyName,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        color = OwnerText
                    )
                    Text(
                        "${property.propertyType} • ${property.genderPreference}",
                        fontSize = 12.sp,
                        color = OwnerBlue
                    )
                }

                Surface(
                    color = CoolMint,
                    shape = RoundedCornerShape(50)
                ) {
                    Text(
                        "Listed",
                        color = MutedGreen,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(
                            horizontal = 10.dp,
                            vertical = 5.dp
                        )
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Default.LocationOn,
                    contentDescription = null,
                    tint = SecondaryText,
                    modifier = Modifier.size(17.dp)
                )
                Spacer(modifier = Modifier.width(5.dp))
                Text(
                    "${property.address}, ${property.city} - ${property.pincode}",
                    fontSize = 12.sp,
                    color = SecondaryText
                )
            }

            if (property.amenities.isNotEmpty()) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    property.amenities.take(5).joinToString(" • "),
                    fontSize = 12.sp,
                    color = SecondaryText
                )
            }

            if (property.description.isNotBlank()) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    property.description,
                    fontSize = 13.sp,
                    color = OwnerText
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                TextButton(onClick = onEdit) {
                    Icon(Icons.Default.Edit, contentDescription = null)
                    Spacer(modifier = Modifier.width(5.dp))
                    Text("Edit property")
                }
            }

            HorizontalDivider(
                modifier = Modifier.padding(vertical = 12.dp),
                color = ArcticBlue
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "Monthly rent",
                    color = SecondaryText,
                    fontSize = 12.sp
                )
                Text(
                    "₹${property.monthlyRent.toInt()} / month",
                    color = OwnerBlue,
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp
                )
            }
        }
    }
}

// --------------------------------------------------
// 3. ADD PROPERTY
// --------------------------------------------------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OwnerAddPropertyScreen(
    isSaving: Boolean,
    errorMessage: String?,
    onSaveProperty: (PropertyDraft) -> Unit,
    onBack: () -> Unit,
    initialProperty: PropertyListing? = null
) {
    var propertyName by remember(initialProperty?.id) { mutableStateOf(initialProperty?.propertyName.orEmpty()) }
    var propertyType by remember(initialProperty?.id) { mutableStateOf(initialProperty?.propertyType ?: "PG") }
    var genderPreference by remember(initialProperty?.id) { mutableStateOf(initialProperty?.genderPreference ?: "Boys") }
    var address by remember(initialProperty?.id) { mutableStateOf(initialProperty?.address.orEmpty()) }
    var city by remember(initialProperty?.id) { mutableStateOf(initialProperty?.city.orEmpty()) }
    var pincode by remember(initialProperty?.id) { mutableStateOf(initialProperty?.pincode.orEmpty()) }
    var description by remember(initialProperty?.id) { mutableStateOf(initialProperty?.description.orEmpty()) }
    var coverImageUrl by remember(initialProperty?.id) { mutableStateOf(initialProperty?.coverImageUrl.orEmpty()) }
    var selectedAmenities by remember(initialProperty?.id) {
        mutableStateOf(initialProperty?.amenities.orEmpty().toSet())
    }
    val amenityOptions = (PropertyAmenityOptions + initialProperty?.amenities.orEmpty()).distinct()
    var latitude by remember(initialProperty?.id) { mutableStateOf(initialProperty?.latitude ?: 0.0) }
    var longitude by remember(initialProperty?.id) { mutableStateOf(initialProperty?.longitude ?: 0.0) }
    var locationMessage by remember(initialProperty?.id) { mutableStateOf("") }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var monthlyRent by remember(initialProperty?.id) { mutableStateOf(initialProperty?.monthlyRent?.takeIf { it > 0 }?.let { if (it % 1.0 == 0.0) it.toLong().toString() else it.toString() } ?: "") }
    var expandedType by remember { mutableStateOf(false) }
    var expandedGender by remember { mutableStateOf(false) }
    var validationError by remember { mutableStateOf<String?>(null) }

    val propertyTypes = listOf("PG", "Hostel", "Apartment", "Flat", "Co-living")
    val genderOptions = listOf("Boys", "Girls", "Unisex")

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(OwnerBackground)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack, enabled = !isSaving) {
                Icon(
                    Icons.Default.ArrowBack,
                    contentDescription = "Back",
                    tint = OwnerText
                )
            }
            Column {
                Text(
                    if (initialProperty == null) "Add Property" else "Edit Property",
                    fontSize = 21.sp,
                    fontWeight = FontWeight.Bold,
                    color = OwnerText
                )
                Text(
                    if (initialProperty == null) "Enter your property details" else "Update your property details",
                    fontSize = 12.sp,
                    color = SecondaryText
                )
            }
        }

        HorizontalDivider(color = ArcticBlue)

        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Text(
                    "Basic information",
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    color = OwnerText
                )
            }

            item {
                OwnerInputField(
                    value = propertyName,
                    onValueChange = {
                        propertyName = it
                        validationError = null
                    },
                    label = "Property name",
                    placeholder = "e.g. Sunrise Boys PG"
                )
            }

            item {
                ExposedDropdownMenuBox(
                    expanded = expandedType,
                    onExpandedChange = { expandedType = !expandedType }
                ) {
                    OutlinedTextField(
                        value = propertyType,
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("Property type") },
                        trailingIcon = {
                            ExposedDropdownMenuDefaults.TrailingIcon(
                                expanded = expandedType
                            )
                        },
                        modifier = Modifier.menuAnchor().fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = OwnerBlue
                        )
                    )
                    ExposedDropdownMenu(
                        expanded = expandedType,
                        onDismissRequest = { expandedType = false }
                    ) {
                        propertyTypes.forEach { type ->
                            DropdownMenuItem(
                                text = { Text(type) },
                                onClick = {
                                    propertyType = type
                                    expandedType = false
                                }
                            )
                        }
                    }
                }
            }

            item {
                ExposedDropdownMenuBox(
                    expanded = expandedGender,
                    onExpandedChange = { expandedGender = !expandedGender }
                ) {
                    OutlinedTextField(
                        value = genderPreference,
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("Suitable for") },
                        trailingIcon = {
                            ExposedDropdownMenuDefaults.TrailingIcon(
                                expanded = expandedGender
                            )
                        },
                        modifier = Modifier.menuAnchor().fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = OwnerBlue
                        )
                    )
                    ExposedDropdownMenu(
                        expanded = expandedGender,
                        onDismissRequest = { expandedGender = false }
                    ) {
                        genderOptions.forEach { option ->
                            DropdownMenuItem(
                                text = { Text(option) },
                                onClick = {
                                    genderPreference = option
                                    expandedGender = false
                                }
                            )
                        }
                    }
                }
            }

            item {
                Text(
                    "Location details",
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    color = OwnerText
                )
            }

            item {
                OwnerInputField(
                    value = address,
                    onValueChange = {
                        address = it
                        latitude = 0.0
                        longitude = 0.0
                        locationMessage = "Address changed. Find the map location again before saving."
                        validationError = null
                    },
                    label = "Full address",
                    placeholder = "House number, street, area"
                )
            }

            item {
                OwnerInputField(
                    value = city,
                    onValueChange = {
                        city = it
                        latitude = 0.0
                        longitude = 0.0
                        locationMessage = "City changed. Find the map location again before saving."
                        validationError = null
                    },
                    label = "City",
                    placeholder = "e.g. Ahmedabad"
                )
            }

            item {
                OwnerInputField(
                    value = pincode,
                    onValueChange = {
                        if (it.length <= 6 && it.all(Char::isDigit)) {
                            pincode = it
                            validationError = null
                        }
                    },
                    label = "PIN code",
                    placeholder = "6-digit PIN code",
                    keyboardType = KeyboardType.Number
                )
            }

            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = ArcticBlue),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Map location", fontWeight = FontWeight.SemiBold, color = OwnerBlue)
                        Text(
                            if (latitude != 0.0 || longitude != 0.0) "Location saved: %.5f, %.5f".format(Locale.US, latitude, longitude)
                            else "Add a map pin so students can find your property on the map.",
                            fontSize = 12.sp,
                            color = OwnerText
                        )
                        OutlinedButton(
                            onClick = {
                                scope.launch {
                                    locationMessage = "Finding address…"
                                    val result = runCatching {
                                        withContext(Dispatchers.IO) {
                                            val geocoder = Geocoder(context, Locale.getDefault())
                                            @Suppress("DEPRECATION")
                                            geocoder.getFromLocationName(
                                                listOf(address, city, pincode, "India").filter { it.isNotBlank() }.joinToString(", "),
                                                1
                                            )?.firstOrNull()
                                        }
                                    }.getOrNull()
                                    if (result != null) {
                                        latitude = result.latitude
                                        longitude = result.longitude
                                        locationMessage = "Map pin located. Save the property to publish it."
                                    } else {
                                        locationMessage = "Address could not be located. Check the address and try again."
                                    }
                                }
                            },
                            enabled = address.isNotBlank() && city.isNotBlank() && !isSaving
                        ) {
                            Icon(Icons.Default.LocationOn, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text("Find map location")
                        }
                        if (locationMessage.isNotBlank()) {
                            Text(locationMessage, fontSize = 12.sp, color = OwnerText)
                        }
                    }
                }
            }

            item {
                Text(
                    "Rent and description",
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    color = OwnerText
                )
            }

            item {
                OwnerInputField(
                    value = monthlyRent,
                    onValueChange = {
                        monthlyRent = it
                        validationError = null
                    },
                    label = "Starting monthly rent (₹)",
                    placeholder = "e.g. 6500",
                    keyboardType = KeyboardType.Decimal
                )
                Text(
                    "This is the property starting rent. Set the exact monthly rent separately for each bed in Room & Bed Management.",
                    style = MaterialTheme.typography.bodySmall,
                    color = SecondaryText
                )
            }

            item {
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text("Description (optional)") },
                    placeholder = { Text("Tell students about your property") },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 3,
                    maxLines = 5,
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = OwnerBlue)
                )
            }

            item {
                Text("Photos and amenities", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = OwnerText)
                OutlinedTextField(
                    value = coverImageUrl,
                    onValueChange = { coverImageUrl = it.trim() },
                    label = { Text("Cover photo URL (optional)") },
                    placeholder = { Text("https://...") },
                    supportingText = { Text("Add a direct HTTPS image link. Firebase Storage is not used.") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = OwnerBlue)
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text("Select available amenities", fontWeight = FontWeight.SemiBold, color = OwnerText)
                Text(
                    "${selectedAmenities.size} selected",
                    style = MaterialTheme.typography.bodySmall,
                    color = SecondaryText
                )
                amenityOptions.chunked(3).forEach { amenityRow ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        amenityRow.forEach { amenity ->
                            FilterChip(
                                selected = amenity in selectedAmenities,
                                enabled = amenity in selectedAmenities || selectedAmenities.size < 24,
                                onClick = {
                                    selectedAmenities = if (amenity in selectedAmenities) {
                                        selectedAmenities - amenity
                                    } else if (selectedAmenities.size < 24) {
                                        selectedAmenities + amenity
                                    } else {
                                        selectedAmenities
                                    }
                                    validationError = null
                                },
                                leadingIcon = {
                                    Icon(
                                        imageVector = when (amenity) {
                                            "Free Wi-Fi" -> Icons.Default.Wifi
                                            "Late-night entry" -> Icons.Default.NightsStay
                                            "Car parking" -> Icons.Default.LocalParking
                                            "24×7 electricity" -> Icons.Default.Bolt
                                            "Laundry" -> Icons.Default.LocalLaundryService
                                            "Cooking allowed" -> Icons.Default.Restaurant
                                            "Air conditioning" -> Icons.Default.AcUnit
                                            "24×7 water" -> Icons.Default.WaterDrop
                                            "Fridge" -> Icons.Default.Kitchen
                                            "Geyser" -> Icons.Default.Shower
                                            "Police verification" -> Icons.Default.VerifiedUser
                                            "CCTV" -> Icons.Default.Videocam
                                            "Two-wheeler parking" -> Icons.Default.TwoWheeler
                                            "Electricity included" -> Icons.Default.Receipt
                                            "Temple nearby" -> Icons.Default.Place
                                            "Balcony" -> Icons.Default.Balcony
                                            "Shop nearby" -> Icons.Default.Storefront
                                            "RO water" -> Icons.Default.LocalDrink
                                            "Washing machine" -> Icons.Default.LocalLaundryService
                                            "Study table" -> Icons.Default.Desk
                                            "Wardrobe / locker" -> Icons.Default.Lock
                                            "Housekeeping" -> Icons.Default.CleaningServices
                                            "Common lounge" -> Icons.Default.Weekend
                                            "Fire safety" -> Icons.Default.FireExtinguisher
                                            else -> Icons.Default.CheckCircle
                                        },
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                },
                                label = { Text(amenity, maxLines = 2) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                        repeat(3 - amenityRow.size) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
                Text(
                    "Select only facilities available at this property.",
                    style = MaterialTheme.typography.bodySmall,
                    color = SecondaryText
                )
            }

            if (validationError != null) {
                item {
                    Text(
                        validationError!!,
                        color = MaterialTheme.colorScheme.error,
                        fontSize = 13.sp
                    )
                }
            }

            if (errorMessage != null) {
                item {
                    Text(
                        errorMessage,
                        color = MaterialTheme.colorScheme.error,
                        fontSize = 13.sp
                    )
                }
            }

            item {
                Button(
                    onClick = {
                        val rentValue = monthlyRent.toDoubleOrNull()
                        when {
                            propertyName.isBlank() -> {
                                validationError = "Please enter the property name."
                            }
                            address.isBlank() -> {
                                validationError = "Please enter the full address."
                            }
                            city.isBlank() -> {
                                validationError = "Please enter the city."
                            }
                            pincode.length != 6 -> {
                                validationError = "Please enter a valid 6-digit PIN code."
                            }
                            selectedAmenities.isEmpty() -> {
                                validationError = "Select at least 1 available amenity."
                            }
                            selectedAmenities.size > 24 -> {
                                validationError = "Select no more than 24 amenities."
                            }
                            rentValue == null || rentValue <= 0.0 -> {
                                validationError = "Please enter a valid monthly rent."
                            }
                            coverImageUrl.isNotBlank() && !coverImageUrl.startsWith("https://", ignoreCase = true) -> {
                                validationError = "Cover photo must use a secure HTTPS link."
                            }
                            else -> {
                                validationError = null
                                onSaveProperty(
                                    PropertyDraft(
                                        propertyName = propertyName.trim(),
                                        propertyType = propertyType,
                                        genderPreference = genderPreference,
                                        address = address.trim(),
                                        city = city.trim(),
                                        pincode = pincode,
                                        description = description.trim(),
                                        monthlyRent = rentValue,
                                        coverImageUrl = coverImageUrl.trim(),
                                        amenities = selectedAmenities.toList().sorted().take(24),
                                        latitude = latitude,
                                        longitude = longitude
                                    )
                                )
                            }
                        }
                    },
                    enabled = !isSaving,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = OwnerBlue
                    )
                ) {
                    if (isSaving) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            color = Color.White,
                            strokeWidth = 2.dp
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text("Saving...")
                    } else {
                        Icon(Icons.Default.Save, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(if (initialProperty == null) "Save Property" else "Update Property")
                    }
                }
            }
        }
    }
}

// --------------------------------------------------
// 4. ROOM & BED MANAGEMENT (LEGACY PLACEHOLDER)
// --------------------------------------------------

@Composable
fun OwnerRoomBedManagementScreen(onBack: () -> Unit = {}) {
    var selectedTab by remember { mutableStateOf("Rooms") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(OwnerBackground)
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
                "Room & Bed Management",
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                color = OwnerText
            )
        }

        TabRow(
            selectedTabIndex = if (selectedTab == "Rooms") 0 else 1,
            containerColor = Color.White,
            contentColor = OwnerBlue
        ) {
            listOf("Rooms", "Beds").forEach { tab ->
                Tab(
                    selected = selectedTab == tab,
                    onClick = { selectedTab = tab },
                    text = { Text(tab) }
                )
            }
        }

        if (selectedTab == "Rooms") {
            EmptyManagementState(
                title = "Room management",
                message = "Room creation and editing will be connected to your property in a later milestone.",
                icon = Icons.Default.MeetingRoom
            )
        } else {
            EmptyManagementState(
                title = "Bed management",
                message = "Bed availability and occupancy management will be connected in a later milestone.",
                icon = Icons.Default.Bed
            )
        }
    }
}

// --------------------------------------------------
// 5. EMPTY MANAGEMENT STATE
// --------------------------------------------------

@Composable
private fun EmptyManagementState(
    title: String,
    message: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            icon,
            contentDescription = null,
            tint = OwnerBlue,
            modifier = Modifier.size(54.dp)
        )
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            title,
            fontSize = 19.sp,
            fontWeight = FontWeight.Bold,
            color = OwnerText
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            message,
            fontSize = 13.sp,
            color = SecondaryText
        )
    }
}

// --------------------------------------------------
// 6. OWNER STAT CARD
// --------------------------------------------------

@Composable
private fun OwnerStatCard(
    title: String,
    value: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    modifier: Modifier = Modifier,
    onClick: () -> Unit = {}
) {
    Card(
        modifier = modifier.clickable(onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            val compactCard = maxWidth < 150.dp
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight()
                    .padding(if (compactCard) 8.dp else 12.dp),
                verticalArrangement = Arrangement.spacedBy(if (compactCard) 4.dp else 6.dp)
            ) {
                Icon(
                    icon,
                    contentDescription = null,
                    tint = OwnerBlue,
                    modifier = Modifier.size(if (compactCard) 19.dp else 22.dp)
                )
                Text(
                    title,
                    fontSize = if (compactCard) 11.sp else 12.sp,
                    lineHeight = if (compactCard) 13.sp else 15.sp,
                    maxLines = 2,
                    color = SecondaryText
                )
                Text(
                    value,
                    fontSize = if (compactCard) 18.sp else 21.sp,
                    lineHeight = if (compactCard) 21.sp else 25.sp,
                    maxLines = 1,
                    fontWeight = FontWeight.Bold,
                    color = OwnerText
                )
            }
        }
    }
}

// --------------------------------------------------
// 7. OWNER ACTION ITEM
// --------------------------------------------------

@Composable
private fun OwnerActionItem(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(15.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Row(
            modifier = Modifier.padding(15.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = ArcticBlue
            ) {
                Icon(
                    icon,
                    contentDescription = null,
                    tint = OwnerBlue,
                    modifier = Modifier
                        .padding(11.dp)
                        .size(23.dp)
                )
            }
            Spacer(modifier = Modifier.width(13.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    title,
                    fontWeight = FontWeight.SemiBold,
                    color = OwnerText,
                    fontSize = 14.sp
                )
                Text(
                    subtitle,
                    color = SecondaryText,
                    fontSize = 11.sp
                )
            }
            Icon(
                Icons.Default.ChevronRight,
                contentDescription = null,
                tint = SecondaryText
            )
        }
    }
}

// --------------------------------------------------
// 8. OWNER INPUT FIELD
// --------------------------------------------------

@Composable
private fun OwnerInputField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    placeholder: String = "",
    keyboardType: KeyboardType = KeyboardType.Text
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        placeholder = { Text(placeholder) },
        modifier = Modifier.fillMaxWidth(),
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
        shape = RoundedCornerShape(14.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = OwnerBlue
        )
    )
}

// --------------------------------------------------
// 9. STATUS CHIP
// --------------------------------------------------

@Composable
private fun StatusChip(status: String) {
    val chipColor = when (status.uppercase()) {
        "AVAILABLE" -> OwnerGreen
        "NOTICE" -> OwnerOrange
        "LOCKED" -> BedLocked
        "OCCUPIED" -> SecondaryText
        else -> OwnerBlue
    }

    Surface(
        color = chipColor.copy(alpha = 0.12f),
        shape = RoundedCornerShape(50)
    ) {
        Text(
            status,
            color = chipColor,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(
                horizontal = 10.dp,
                vertical = 5.dp
            )
        )
    }
}