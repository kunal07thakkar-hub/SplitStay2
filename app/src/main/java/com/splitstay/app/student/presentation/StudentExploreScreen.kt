
package com.splitstay.app.student.presentation

import androidx.compose.foundation.clickable
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.layout.ContentScale
import coil.compose.AsyncImage
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.onDispose
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.splitstay.app.property.data.PropertyListing
import org.osmdroid.config.Configuration
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Marker
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StudentExploreScreen(
    properties: List<PropertyListing>,
    isLoading: Boolean,
    errorMessage: String?,
    onRetry: () -> Unit,
    onBack: () -> Unit,
    onPropertyClick: (String) -> Unit
) {
    val locale = LocalConfiguration.current.locales[0]
    var searchQuery by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf("All") }
    var selectedGender by remember { mutableStateOf("Any") }
    var selectedLocality by remember { mutableStateOf("Any area") }
    var maxRent by remember { mutableFloatStateOf(30000f) }
    var showMap by remember { mutableStateOf(false) }

    val categories = listOf("All", "PG", "Hostel", "Apartment", "Flat", "Co-living")
    val ahmedabadLocalities = listOf("Any area", "Satellite", "Vastrapur", "Navrangpura", "Prahlad Nagar", "SG Highway", "Thaltej", "Bopal", "Maninagar", "Chandkheda", "Gota")
    val filteredProperties = properties.filter { property ->
        val query = searchQuery.trim().lowercase(locale)

        val matchesSearch = query.isBlank() ||
                property.propertyName.lowercase(locale).contains(query) ||
                property.city.lowercase(locale).contains(query) ||
                property.address.lowercase(locale).contains(query)

        val matchesCategory = selectedCategory == "All" ||
                property.propertyType.equals(selectedCategory, ignoreCase = true)

        val matchesGender = selectedGender == "Any" ||
                property.genderPreference.equals(selectedGender, ignoreCase = true)

        val matchesLocality = selectedLocality == "Any area" ||
                property.address.contains(selectedLocality, ignoreCase = true) ||
                property.city.contains(selectedLocality, ignoreCase = true)

        val matchesRent = property.monthlyRent <= maxRent.toDouble()

        matchesSearch && matchesCategory && matchesGender && matchesLocality && matchesRent
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Explore properties") },
                navigationIcon = {
                    OutlinedButton(onClick = onBack) {
                        Text("Back")
                    }
                }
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
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Search property, area or city") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp)
                )

                Spacer(modifier = Modifier.height(12.dp))

                Text(
                    text = "Popular Ahmedabad areas",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ahmedabadLocalities.forEach { locality ->
                        FilterChip(
                            selected = selectedLocality == locality,
                            onClick = { selectedLocality = locality },
                            label = { Text(locality) }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                Text(
                    text = "Property type",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )

                Spacer(modifier = Modifier.height(8.dp))

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    categories.take(3).forEach { category ->
                        FilterChip(
                            selected = selectedCategory == category,
                            onClick = { selectedCategory = category },
                            label = { Text(category) }
                        )
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    categories.drop(3).forEach { category ->
                        FilterChip(
                            selected = selectedCategory == category,
                            onClick = { selectedCategory = category },
                            label = { Text(category) }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                Text(
                    text = "Preferred accommodation",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )

                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf("Any", "Boys", "Girls", "Unisex").forEach { gender ->
                        FilterChip(
                            selected = selectedGender == gender,
                            onClick = { selectedGender = gender },
                            label = { Text(gender) }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                Text(
                    text = "Maximum monthly rent: ₹${maxRent.toInt()}",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )

                Slider(
                    value = maxRent,
                    onValueChange = { maxRent = it },
                    valueRange = 3000f..30000f
                )

                Spacer(modifier = Modifier.height(8.dp))

                if (filteredProperties.isNotEmpty()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End
                    ) {
                        FilterChip(
                            selected = !showMap,
                            onClick = { showMap = false },
                            label = { Text("List") }
                        )
                        Spacer(Modifier.width(8.dp))
                        FilterChip(
                            selected = showMap,
                            onClick = { showMap = true },
                            label = { Text("Map") }
                        )
                    }
                }

                when {
                    isLoading && properties.isEmpty() -> {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 36.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            CircularProgressIndicator()
                            Spacer(modifier = Modifier.height(12.dp))
                            Text("Loading properties...")
                        }
                    }

                    errorMessage != null && properties.isEmpty() -> {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 24.dp),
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

                    filteredProperties.isEmpty() -> {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 32.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = if (properties.isEmpty()) {
                                    "No properties are listed yet."
                                } else {
                                    "No properties match your filters."
                                },
                                style = MaterialTheme.typography.titleMedium
                            )
                            Text(
                                text = "Try changing your search or filters.",
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (properties.isNotEmpty()) {
                                Text(
                                    text = "Clear filters",
                                    modifier = Modifier
                                        .clickable {
                                            searchQuery = ""
                                            selectedCategory = "All"
                                            selectedGender = "Any"
                                            selectedLocality = "Any area"
                                            maxRent = 30000f
                                        }
                                        .padding(12.dp),
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }

                    else -> {
                        Text(
                            text = "${filteredProperties.size} properties found",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        Spacer(modifier = Modifier.height(8.dp))

                        if (showMap) {
                            val mappedProperties = filteredProperties.filter {
                                it.latitude in -90.0..90.0 &&
                                        it.longitude in -180.0..180.0 &&
                                        (it.latitude != 0.0 || it.longitude != 0.0)
                            }
                            if (mappedProperties.isEmpty()) {
                                Card(modifier = Modifier.fillMaxWidth().weight(1f)) {
                                    Column(
                                        modifier = Modifier.fillMaxSize().padding(20.dp),
                                        verticalArrangement = Arrangement.Center,
                                        horizontalAlignment = Alignment.CenterHorizontally
                                    ) {
                                        Text("No property pins yet", style = MaterialTheme.typography.titleMedium)
                                        Text(
                                            "Owners need to add a map location to their property before it appears here.",
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            } else {
                                OpenStreetMapPropertyPins(
                                    properties = mappedProperties,
                                    onPropertyClick = onPropertyClick,
                                    modifier = Modifier.fillMaxWidth().weight(1f)
                                )
                                Text(
                                    "© OpenStreetMap contributors",
                                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                val withoutPins = filteredProperties.size - mappedProperties.size
                                if (withoutPins > 0) {
                                    Text(
                                        "$withoutPins properties do not have map coordinates yet.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        } else {
                            LazyColumn(
                                modifier = Modifier.weight(1f).fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                items(
                                    items = filteredProperties,
                                    key = { it.id }
                                ) { property ->
                                    PropertyResultCard(
                                        property = property,
                                        onClick = { onPropertyClick(property.id) }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PropertyResultCard(
    property: PropertyListing,
    onClick: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface
        ),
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
            Text(
                text = property.propertyName,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )

            Spacer(modifier = Modifier.height(6.dp))

            Text(
                text = "${property.propertyType} • ${property.genderPreference}",
                color = MaterialTheme.colorScheme.primary,
                style = MaterialTheme.typography.bodyMedium
            )

            Spacer(modifier = Modifier.height(6.dp))

            Text(
                text = listOf(property.address, property.city, property.pincode)
                    .filter { it.isNotBlank() }
                    .joinToString(", "),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium
            )

            if (property.amenities.isNotEmpty()) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = property.amenities.take(5).joinToString(" • "),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall
                )
            }

            if (property.description.isNotBlank()) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = property.description,
                    style = MaterialTheme.typography.bodyMedium
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "₹${String.format(Locale("en", "IN"), "%,.0f", property.monthlyRent)} / month",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "View details",
                    color = MaterialTheme.colorScheme.primary,
                    style = MaterialTheme.typography.labelLarge
                )
            }
        }
    }
}

@Composable
private fun OpenStreetMapPropertyPins(
    properties: List<PropertyListing>,
    onPropertyClick: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val mapView = remember {
        Configuration.getInstance().userAgentValue = context.packageName
        MapView(context).apply {
            setTileSource(TileSourceFactory.MAPNIK)
            setMultiTouchControls(true)
            controller.setZoom(12.0)
        }
    }

    AndroidView(
        factory = { mapView },
        modifier = modifier,
        update = { map ->
            map.overlays.removeAll { it is Marker }
            properties.forEach { property ->
                val marker = Marker(map).apply {
                    position = GeoPoint(property.latitude, property.longitude)
                    title = property.propertyName
                    snippet = listOf(property.address, property.city)
                        .filter { it.isNotBlank() }
                        .joinToString(", ")
                    setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
                    setOnMarkerClickListener { _, _ ->
                        onPropertyClick(property.id)
                        true
                    }
                }
                map.overlays.add(marker)
            }
            val first = properties.first()
            map.controller.setCenter(GeoPoint(first.latitude, first.longitude))
            map.invalidate()
        }
    )

    DisposableEffect(mapView) {
        mapView.onResume()
        onDispose {
            mapView.onPause()
            mapView.onDetach()
        }
    }
}
