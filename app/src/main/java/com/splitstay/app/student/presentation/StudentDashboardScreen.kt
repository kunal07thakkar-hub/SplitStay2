package com.splitstay.app.student.presentation

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import com.splitstay.app.property.data.PropertyListing
import com.splitstay.app.booking.data.Booking
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import coil.compose.AsyncImage
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.splitstay.app.ui.theme.ArcticBlue
import com.splitstay.app.ui.theme.SoftCoral
import com.splitstay.app.ui.theme.SecondaryText
import com.splitstay.app.ui.theme.SlateText
import com.splitstay.app.ui.theme.AppBackground
import com.splitstay.app.ui.theme.BrandIndigoDark
import com.splitstay.app.ui.theme.Lavender
import com.splitstay.app.ui.theme.CoolMint
import com.splitstay.app.ui.theme.SkyBlue

private val StudentBlue = BrandIndigoDark
private val StudentBackground = AppBackground
private val StudentText = SlateText
private val StudentSecondary = SecondaryText

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StudentDashboardScreen(
    studentName: String = "Student",
    isLoading: Boolean = false,
    properties: List<PropertyListing> = emptyList(),
    bookings: List<Booking> = emptyList(),
    onPropertyClick: (String) -> Unit = {},
    errorMessage: String? = null,
    onRetry: () -> Unit = {},
    onSearchClick: () -> Unit = {},
    onCategoryClick: (String) -> Unit = {},
    onBookingsClick: () -> Unit = {},
    onInquiriesClick: () -> Unit = {},
    onRentClick: () -> Unit = {},
    onProfileClick: () -> Unit = {},
    unreadNotificationCount: Int = 0,
    onNotificationsClick: () -> Unit = {},
    onBackClick: () -> Unit = {}
) {
    var selectedTab by remember { mutableIntStateOf(0) }
    val activeBookings = bookings.filter {
        it.status == "APPROVED" ||
                (it.status == "PENDING" &&
                        it.ownerDecisionStatus == "APPROVED" &&
                        it.tokenPaymentStatus == "VERIFIED")
    }.sortedByDescending { it.createdAt?.toDate()?.time ?: 0L }
    val latestActiveBooking = activeBookings.firstOrNull()
    PullToRefreshBox(isRefreshing = isLoading, onRefresh = onRetry, modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize().background(StudentBackground)) {
            Column(
                modifier = Modifier.weight(1f).fillMaxWidth()
                    .verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)
            ) {
                Spacer(modifier = Modifier.height(24.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (studentName.isBlank()) "Hello, Student" else "Hello, $studentName",
                            fontSize = 23.sp,
                            fontWeight = FontWeight.Bold,
                            color = StudentText
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box {
                            Surface(shape = CircleShape, color = ArcticBlue, modifier = Modifier.size(48.dp)) {
                                IconButton(onClick = onNotificationsClick) {
                                    Icon(Icons.Default.Notifications, contentDescription = "Notifications", tint = StudentBlue, modifier = Modifier.size(26.dp))
                                }
                            }
                            if (unreadNotificationCount > 0) {
                                Box(modifier = Modifier.align(Alignment.TopEnd).size(11.dp).background(Color(0xFFE53935), CircleShape))
                            }
                        }
                        Surface(shape = CircleShape, color = ArcticBlue, modifier = Modifier.size(56.dp)) {
                            IconButton(onClick = onProfileClick) {
                                Icon(Icons.Default.Person, contentDescription = "Profile", tint = StudentBlue, modifier = Modifier.size(34.dp))
                            }
                        }
                    }
                }
                Spacer(modifier = Modifier.height(24.dp))
                if (isLoading) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = StudentBlue)
                    Spacer(modifier = Modifier.height(12.dp))
                }
                if (errorMessage != null) {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = SoftCoral),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Text("Unable to load your profile", fontWeight = FontWeight.SemiBold, color = StudentText)
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(errorMessage, color = StudentSecondary, fontSize = 13.sp)
                            TextButton(onClick = onRetry) { Text("Try again", color = StudentBlue) }
                        }
                    }
                    Spacer(modifier = Modifier.height(16.dp))
                }
                Text("Where do you want to stay?", fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = StudentText)
                Spacer(modifier = Modifier.height(12.dp))
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = onSearchClick),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = Color.White),
                    elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 17.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.Search, contentDescription = null, tint = StudentSecondary)
                        Spacer(Modifier.width(10.dp))
                        Text(
                            "Search city, area or college",
                            modifier = Modifier.weight(1f),
                            color = StudentSecondary,
                            fontSize = 14.sp
                        )
                        Icon(Icons.Default.Tune, contentDescription = "Open filters", tint = StudentBlue)
                    }
                }
                Spacer(modifier = Modifier.height(24.dp))
                Text("Explore by category", fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = StudentText)
                Spacer(modifier = Modifier.height(14.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    item { CategoryCard("Boys PG", Icons.Default.Male, ArcticBlue) { onCategoryClick("Boys PG") } }
                    item { CategoryCard("Girls PG", Icons.Default.Female, Lavender) { onCategoryClick("Girls PG") } }
                    item { CategoryCard("Hostels", Icons.Default.Apartment, CoolMint) { onCategoryClick("Hostel") } }
                    item { CategoryCard("Shared Rooms", Icons.Default.Bed, SkyBlue) { onCategoryClick("Co-living") } }
                }
                Spacer(modifier = Modifier.height(24.dp))
                DashboardActionCard(
                    icon = Icons.Default.CalendarMonth,
                    title = if (latestActiveBooking == null) "Your Booking Status" else "${activeBookings.size} Active Booking${if (activeBookings.size == 1) "" else "s"}",
                    description = latestActiveBooking?.let {
                        "${it.propertyName} • Room ${it.roomNumber.ifBlank { "—" }} • Bed ${it.bedNumber.ifBlank { "—" }}"
                    } ?: "No confirmed stay yet.",
                    onClick = if (latestActiveBooking == null) onSearchClick else onBookingsClick
                )
                Spacer(modifier = Modifier.height(12.dp))
                DashboardActionCard(
                    icon = Icons.Default.AccountBalanceWallet,
                    title = "My Rent & Payments",
                    description = "Bills, outstanding rent and payment history.",
                    onClick = onRentClick
                )
                Spacer(modifier = Modifier.height(12.dp))
                DashboardActionCard(
                    icon = Icons.Default.MarkEmailUnread,
                    title = "My Bed Inquiries",
                    description = "Owner responses to your inquiries.",
                    onClick = onInquiriesClick
                )
                Spacer(modifier = Modifier.height(24.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Popular places", fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = StudentText)
                    TextButton(onClick = onSearchClick) { Text("See all", color = StudentBlue) }
                }
                when {
                    properties.isNotEmpty() -> {
                        properties.take(4).forEach { property ->
                            DashboardPropertyCard(property = property, onClick = { onPropertyClick(property.id) })
                            Spacer(modifier = Modifier.height(12.dp))
                        }
                    }
                    isLoading -> Text("Finding available stays…", color = StudentSecondary, fontSize = 13.sp)
                    else -> PropertyPlaceholder(
                        "No properties listed yet",
                        "New PGs and hostels will appear here when owners publish their listings."
                    )
                }
                Spacer(modifier = Modifier.height(20.dp))
            }
            NavigationBar(containerColor = Color.White) {
                NavigationBarItem(selected = selectedTab == 0, onClick = { selectedTab = 0 }, icon = { Icon(Icons.Default.Home, null) }, label = { Text("Home") })
                NavigationBarItem(selected = selectedTab == 1, onClick = { selectedTab = 1; onSearchClick() }, icon = { Icon(Icons.Default.Search, null) }, label = { Text("Explore") })
                NavigationBarItem(selected = selectedTab == 2, onClick = { selectedTab = 2; onBookingsClick() }, icon = { Icon(Icons.Default.Bookmark, null) }, label = { Text("Bookings") })
                NavigationBarItem(selected = selectedTab == 3, onClick = { selectedTab = 3; onProfileClick() }, icon = { Icon(Icons.Default.Person, null) }, label = { Text("Profile") })
            }
        }
    }
}

@Composable
private fun DashboardActionCard(icon: ImageVector, title: String, description: String, onClick: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = ArcticBlue)
    ) {
        Row(modifier = Modifier.fillMaxWidth().padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, contentDescription = null, tint = StudentBlue, modifier = Modifier.size(30.dp))
            Spacer(modifier = Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(title, fontWeight = FontWeight.SemiBold, color = StudentText)
                Spacer(modifier = Modifier.height(4.dp))
                Text(description, fontSize = 12.sp, color = StudentSecondary)
            }
            Icon(Icons.Default.ChevronRight, contentDescription = null, tint = StudentBlue)
        }
    }
}

@Composable
private fun CategoryCard(title: String, icon: ImageVector, backgroundColor: Color, onClick: () -> Unit) {
    Column(
        modifier = Modifier.width(100.dp).background(backgroundColor, RoundedCornerShape(18.dp))
            .clickable { onClick() }.padding(vertical = 18.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(icon, contentDescription = title, tint = StudentBlue, modifier = Modifier.size(28.dp))
        Spacer(modifier = Modifier.height(8.dp))
        Text(title, fontSize = 12.sp, fontWeight = FontWeight.Medium, color = StudentText)
    }
}

@Composable
private fun DashboardPropertyCard(property: PropertyListing, onClick: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        elevation = CardDefaults.cardElevation(1.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            if (property.coverImageUrl.isNotBlank()) {
                AsyncImage(
                    model = property.coverImageUrl,
                    contentDescription = "Photo of ${property.propertyName}",
                    modifier = Modifier.fillMaxWidth().height(130.dp),
                    contentScale = ContentScale.Crop
                )
                Spacer(modifier = Modifier.height(10.dp))
            }
            Text(property.propertyName.ifBlank { "PG accommodation" }, fontWeight = FontWeight.SemiBold, color = StudentText)
            Spacer(modifier = Modifier.height(5.dp))
            Text(
                listOf(property.address, property.city).filter { it.isNotBlank() }.joinToString(", ").ifBlank { property.propertyType },
                color = StudentSecondary,
                fontSize = 12.sp
            )
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Starting at ₹${property.monthlyRent.toInt()} / month", fontWeight = FontWeight.Bold, color = StudentBlue)
                Text("View details  ›", color = StudentBlue, fontSize = 12.sp, fontWeight = FontWeight.Medium)
            }
        }
    }
}

@Composable
private fun PropertyPlaceholder(title: String, description: String) {
    Card(
        modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        elevation = CardDefaults.cardElevation(1.dp)
    ) {
        Column(modifier = Modifier.padding(18.dp)) {
            Text(title, fontWeight = FontWeight.SemiBold, color = StudentText)
            Spacer(modifier = Modifier.height(6.dp))
            Text(description, color = StudentSecondary, fontSize = 13.sp)
        }
    }
}