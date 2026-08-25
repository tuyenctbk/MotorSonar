package com.soloprono.motorsonar.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.res.stringResource
import com.soloprono.motorsonar.R
import com.soloprono.motorsonar.data.EngineScan
import com.soloprono.motorsonar.ui.theme.AmberOrange
import com.soloprono.motorsonar.ui.theme.SafeGreen

data class MechanicShop(
    val id: String,
    val name: String,
    val rating: Float,
    val reviewCount: Int,
    val address: String,
    val distanceKm: Float,
    val phone: String,
    val isOpenNow: Boolean,
    val specialty: String,
    val latitude: Double,
    val longitude: Double
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MechanicsFinderScreen(
    viewModel: EngineSoundViewModel,
    latestScan: EngineScan? = null,
    onBackClick: () -> Unit
) {
    val context = LocalContext.current
    var searchQuery by remember { mutableStateOf("Engine mechanic") }
    var selectedFilter by remember { mutableStateOf("All") }

    val mockMechanics = remember {
        listOf(
            MechanicShop(
                id = "1",
                name = "Apex Precision Auto & Engine Repair",
                rating = 4.9f,
                reviewCount = 142,
                address = "742 Motorway Ave, Auto District",
                distanceKm = 1.2f,
                phone = "+1 (555) 234-5678",
                isOpenNow = true,
                specialty = "Engine Diagnostics, Belts & Alternators",
                latitude = 37.7749,
                longitude = -122.4194
            ),
            MechanicShop(
                id = "2",
                name = "Vanguard Motor Diagnostic Center",
                rating = 4.8f,
                reviewCount = 98,
                address = "109 Industrial Pkwy, Suite 4",
                distanceKm = 2.4f,
                phone = "+1 (555) 876-5432",
                isOpenNow = true,
                specialty = "Valve Tap, Knocking & Acoustic Diagnostics",
                latitude = 37.7833,
                longitude = -122.4167
            ),
            MechanicShop(
                id = "3",
                name = "Precision Tune & Transmission Specialists",
                rating = 4.7f,
                reviewCount = 215,
                address = "550 Grand Ave, Service Hub",
                distanceKm = 3.8f,
                phone = "+1 (555) 345-6789",
                isOpenNow = false,
                specialty = "Transmission, Timing Belts & Cooling",
                latitude = 37.7650,
                longitude = -122.4200
            ),
            MechanicShop(
                id = "4",
                name = "Metro Auto Garage & Performance Tuning",
                rating = 4.6f,
                reviewCount = 76,
                address = "320 Commerce St",
                distanceKm = 4.5f,
                phone = "+1 (555) 987-6543",
                isOpenNow = true,
                specialty = "General Diagnostics & Oil Service",
                latitude = 37.7500,
                longitude = -122.4100
            )
        )
    }

    val filteredMechanics = remember(searchQuery, selectedFilter) {
        mockMechanics.filter { shop ->
            val matchesQuery = shop.name.contains(searchQuery, ignoreCase = true) ||
                    shop.specialty.contains(searchQuery, ignoreCase = true) ||
                    shop.address.contains(searchQuery, ignoreCase = true)

            val matchesFilter = when (selectedFilter) {
                "Open Now" -> shop.isOpenNow
                "4.5+ ★" -> shop.rating >= 4.5f
                "Engine Specialists" -> shop.specialty.contains("Engine", ignoreCase = true)
                else -> true
            }
            matchesQuery && matchesFilter
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(appString(R.string.nearby_certified_mechanics), fontSize = 18.sp, fontWeight = FontWeight.Bold)
                        Text(appString(R.string.find_repair_shops_desc), fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBackClick, modifier = Modifier.testTag("back_from_mechanics_button")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = appString(R.string.close))
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                )
            )
        }
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .padding(horizontal = 16.dp)
        ) {
            Spacer(modifier = Modifier.height(8.dp))

            // Search Bar & Google Places Trigger
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("mechanic_search_input"),
                placeholder = { Text(appString(R.string.search_mechanics_placeholder)) },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                trailingIcon = {
                    IconButton(onClick = { viewModel.openNearbyMechanics(context) }) {
                        Icon(Icons.Default.Map, contentDescription = appString(R.string.open_in_maps), tint = MaterialTheme.colorScheme.primary)
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(14.dp)
            )

            Spacer(modifier = Modifier.height(10.dp))

            // Filter Chips
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val filters = listOf(
                    appString(R.string.filter_all),
                    appString(R.string.filter_open_now),
                    appString(R.string.filter_4_5_star),
                    appString(R.string.filter_engine_specialists)
                )
                filters.forEach { filter ->
                    val isSelected = selectedFilter == filter
                    FilterChip(
                        selected = isSelected,
                        onClick = { selectedFilter = filter },
                        label = { Text(filter, fontSize = 11.sp) },
                        modifier = Modifier.testTag("filter_chip_$filter")
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Google Maps Direct Action Banner
            Card(
                onClick = { viewModel.openNearbyMechanics(context) },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("open_google_maps_banner"),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                shape = RoundedCornerShape(14.dp)
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.Place,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(24.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text(
                                text = appString(R.string.search_on_google_maps),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                            Text(
                                text = appString(R.string.locate_mechanics_gps),
                                fontSize = 10.sp,
                                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                            )
                        }
                    }
                    Icon(
                        imageVector = Icons.Default.OpenInNew,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Mechanics List
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(filteredMechanics, key = { it.id }) { shop ->
                    MechanicShopCard(
                        shop = shop,
                        latestScan = latestScan,
                        onCall = {
                            val intent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:${shop.phone}"))
                            context.startActivity(intent)
                        },
                        onDirections = {
                            val uri = Uri.parse("geo:${shop.latitude},${shop.longitude}?q=${Uri.encode(shop.name)}")
                            val intent = Intent(Intent.ACTION_VIEW, uri)
                            context.startActivity(intent)
                        },
                        onShareReport = {
                            latestScan?.let { scan ->
                                val reportText = "MotorSonar Diagnostic Report for ${scan.vehicleName}:\n" +
                                        "Detected Issue: ${scan.issueName}\n" +
                                        "Health Score: ${scan.healthScore}%\n" +
                                        "Mechanic Advisory: ${scan.mechanicPhrase}\n" +
                                        "Recommendation: ${scan.mechanicRecommendation}"
                                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_TEXT, reportText)
                                }
                                context.startActivity(Intent.createChooser(shareIntent, "Share Diagnostic with Mechanic"))
                            }
                        }
                    )
                }
            }
        }
    }
}

@Composable
fun MechanicShopCard(
    shop: MechanicShop,
    latestScan: EngineScan?,
    onCall: () -> Unit,
    onDirections: () -> Unit,
    onShareReport: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        shape = RoundedCornerShape(16.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = shop.name,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = shop.specialty,
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Medium
                    )
                }

                Box(
                    modifier = Modifier
                        .background(
                            if (shop.isOpenNow) SafeGreen.copy(alpha = 0.15f) else MaterialTheme.colorScheme.surfaceVariant,
                            CircleShape
                        )
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = if (shop.isOpenNow) appString(R.string.status_open) else appString(R.string.status_closed),
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (shop.isOpenNow) SafeGreen else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Rating & Distance Row
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Default.Star,
                    contentDescription = null,
                    tint = AmberOrange,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = appString(R.string.reviews_count, shop.rating, shop.reviewCount),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.width(12.dp))
                Icon(
                    imageVector = Icons.Outlined.NearMe,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.size(14.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = appString(R.string.km_away, shop.distanceKm),
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Spacer(modifier = Modifier.height(4.dp))

            Text(
                text = shop.address,
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Spacer(modifier = Modifier.height(14.dp))

            // Action Buttons Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = onCall,
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(vertical = 8.dp),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Icon(Icons.Default.Phone, contentDescription = null, modifier = Modifier.size(14.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(appString(R.string.call), fontSize = 11.sp)
                }

                OutlinedButton(
                    onClick = onDirections,
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(vertical = 8.dp),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Icon(Icons.Default.Directions, contentDescription = null, modifier = Modifier.size(14.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(appString(R.string.directions), fontSize = 11.sp)
                }

                if (latestScan != null) {
                    FilledTonalButton(
                        onClick = onShareReport,
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(vertical = 8.dp),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(14.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(appString(R.string.share_scan), fontSize = 11.sp)
                    }
                }
            }
        }
    }
}
