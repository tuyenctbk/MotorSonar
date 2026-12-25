package com.soloprono.motorsonar.ui

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.NearMe
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.soloprono.motorsonar.R
import com.soloprono.motorsonar.data.EngineScan
import com.soloprono.motorsonar.location.GroundingSource
import com.soloprono.motorsonar.location.LocationManager
import com.soloprono.motorsonar.location.MechanicDataSource
import com.soloprono.motorsonar.location.MechanicShop
import com.soloprono.motorsonar.location.PlacesRepository
import com.soloprono.motorsonar.location.PlacesSearchResult
import com.soloprono.motorsonar.ui.theme.AmberOrange
import com.soloprono.motorsonar.ui.theme.SafeGreen
import kotlinx.coroutines.launch

private enum class MechanicFilter {
    ALL,
    OPEN_NOW,
    TOP_RATED,
    ENGINE_SPECIALISTS
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MechanicsFinderScreen(
    viewModel: EngineSoundViewModel,
    latestScan: EngineScan? = null,
    onBackClick: () -> Unit
) {
    BackHandler { onBackClick() }

    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val locationManager = remember { LocationManager(context) }
    val unitsOfMeasurement by viewModel.unitsOfMeasurement.collectAsStateWithLifecycle()
    val isImperial = unitsOfMeasurement == "Imperial"

    val defaultQuery = remember(latestScan) {
        if (latestScan != null && latestScan.urgency != "SAFE" && latestScan.issueName.isNotBlank()) {
            "auto mechanic ${latestScan.issueName}"
        } else {
            "auto repair mechanic"
        }
    }

    var searchQuery by remember { mutableStateOf(defaultQuery) }
    var selectedFilter by remember { mutableStateOf(MechanicFilter.ALL) }
    var hasLocationPermission by remember { mutableStateOf(locationManager.hasLocationPermission()) }
    var isLoading by remember { mutableStateOf(false) }
    var searchResult by remember { mutableStateOf<PlacesSearchResult?>(null) }
    var gpsStatusNote by remember { mutableStateOf<String?>(null) }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                hasLocationPermission = locationManager.hasLocationPermission()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    fun executeSearch(queryText: String = searchQuery) {
        coroutineScope.launch {
            isLoading = true
            val loc = if (locationManager.hasLocationPermission()) {
                locationManager.getCurrentLocation()
            } else {
                null
            }
            gpsStatusNote = if (loc != null) {
                null
            } else if (!locationManager.hasLocationPermission()) {
                "location_needed"
            } else {
                "gps_unavailable"
            }
            searchResult = PlacesRepository.searchNearbyMechanics(
                query = queryText,
                latitude = loc?.latitude,
                longitude = loc?.longitude
            )
            isLoading = false
        }
    }

    val locationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        val granted = grants[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            grants[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        hasLocationPermission = granted
        executeSearch(searchQuery)
    }

    LaunchedEffect(Unit) {
        executeSearch(defaultQuery)
    }

    val successResult = searchResult as? PlacesSearchResult.Success
    val hasAnyRatings = remember(successResult) {
        successResult?.shops?.any { it.rating > 0f } == true
    }

    LaunchedEffect(hasAnyRatings) {
        if (!hasAnyRatings && selectedFilter == MechanicFilter.TOP_RATED) {
            selectedFilter = MechanicFilter.ALL
        }
    }

    val displayedShops = remember(successResult, selectedFilter) {
        val raw = successResult?.shops.orEmpty()
        raw.filter { shop ->
            when (selectedFilter) {
                MechanicFilter.ALL -> true
                MechanicFilter.OPEN_NOW -> shop.isOpenNow == true
                MechanicFilter.TOP_RATED -> shop.rating >= 4.5f
                MechanicFilter.ENGINE_SPECIALISTS -> {
                    shop.name.contains("engine", ignoreCase = true) ||
                        shop.name.contains("motor", ignoreCase = true) ||
                        shop.name.contains("diagnostic", ignoreCase = true) ||
                        shop.specialty.contains("repair", ignoreCase = true) ||
                        shop.specialty.contains("mechanic", ignoreCase = true)
                }
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = appString(R.string.nearby_certified_mechanics),
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = appString(R.string.find_repair_shops_desc),
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                navigationIcon = {
                    IconButton(
                        onClick = onBackClick,
                        modifier = Modifier.testTag("back_from_mechanics_button")
                    ) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = appString(R.string.close)
                        )
                    }
                },
                actions = {
                    IconButton(
                        onClick = { executeSearch(searchQuery) },
                        modifier = Modifier.testTag("refresh_mechanics_button")
                    ) {
                        Icon(
                            Icons.Default.Refresh,
                            contentDescription = appString(R.string.refresh_search)
                        )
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

            // Search Bar & Live Search Trigger
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("mechanic_search_input"),
                placeholder = { Text(appString(R.string.search_mechanics_placeholder)) },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                trailingIcon = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = { executeSearch(searchQuery) },
                            modifier = Modifier.testTag("run_places_search_button")
                        ) {
                            Icon(
                                Icons.Default.Search,
                                contentDescription = appString(R.string.search_mechanics_action),
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                        IconButton(onClick = {
                            viewModel.openNearbyMechanics(context, searchQuery)
                        }) {
                            Icon(
                                Icons.Default.Map,
                                contentDescription = appString(R.string.open_in_maps),
                                tint = MaterialTheme.colorScheme.secondary
                            )
                        }
                    }
                },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { executeSearch(searchQuery) }),
                singleLine = true,
                shape = RoundedCornerShape(14.dp)
            )

            Spacer(modifier = Modifier.height(10.dp))

            // GPS Permission Banner if not yet granted
            if (!hasLocationPermission) {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 10.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                Icons.Default.MyLocation,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = appString(R.string.enable_gps_mechanics_hint),
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        TextButton(
                            onClick = {
                                locationPermissionLauncher.launch(
                                    arrayOf(
                                        Manifest.permission.ACCESS_FINE_LOCATION,
                                        Manifest.permission.ACCESS_COARSE_LOCATION
                                    )
                                )
                            },
                            modifier = Modifier.testTag("grant_location_button")
                        ) {
                            Text(
                                text = appString(R.string.allow_gps),
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp
                            )
                        }
                    }
                }
            }

            // Stable-ID Filter Chips (never breaks when translated)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val filterOptions = buildList {
                    add(MechanicFilter.ALL to appString(R.string.filter_all))
                    add(MechanicFilter.OPEN_NOW to appString(R.string.filter_open_now))
                    if (hasAnyRatings || successResult == null) {
                        add(MechanicFilter.TOP_RATED to appString(R.string.filter_4_5_star))
                    }
                    add(MechanicFilter.ENGINE_SPECIALISTS to appString(R.string.filter_engine_specialists))
                }
                filterOptions.forEach { (filterId, label) ->
                    val isSelected = selectedFilter == filterId
                    FilterChip(
                        selected = isSelected,
                        onClick = { selectedFilter = filterId },
                        label = { Text(label, fontSize = 12.sp) },
                        modifier = Modifier.testTag("filter_chip_${filterId.name}")
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Google Maps Direct Action Banner (always works with GPS & latest detected fault)
            Card(
                onClick = { viewModel.openNearbyMechanics(context, searchQuery) },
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
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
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

            // Live Hybrid Mechanics Content Area
            when {
                isLoading -> {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            CircularProgressIndicator()
                            Spacer(modifier = Modifier.height(12.dp))
                            Text(
                                text = appString(R.string.searching_nearby_mechanics),
                                fontSize = 13.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
                searchResult is PlacesSearchResult.Error -> {
                    val err = (searchResult as PlacesSearchResult.Error).message
                    PlacesEmptyOrConfigCard(
                        icon = Icons.Default.ErrorOutline,
                        title = appString(R.string.places_error_title),
                        description = err,
                        actionLabel = appString(R.string.retry),
                        onAction = { executeSearch(searchQuery) }
                    )
                }
                displayedShops.isEmpty() -> {
                    PlacesEmptyOrConfigCard(
                        icon = Icons.Default.SearchOff,
                        title = appString(R.string.no_mechanics_found_title),
                        description = appString(R.string.no_mechanics_found_desc),
                        actionLabel = appString(R.string.search_on_google_maps),
                        onAction = { viewModel.openNearbyMechanics(context, searchQuery) }
                    )
                }
                else -> {
                    val activeSource = successResult?.source ?: MechanicDataSource.OPENSTREETMAP
                    val groundingSources = successResult?.groundingSources.orEmpty()

                    // Active Data Source Pill
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = if (activeSource == MechanicDataSource.GEMINI_MAPS_GROUNDING) {
                                Icons.Default.AutoAwesome
                            } else {
                                Icons.Default.Public
                            },
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (activeSource == MechanicDataSource.GEMINI_MAPS_GROUNDING) {
                                appString(R.string.source_gemini_maps)
                            } else {
                                appString(R.string.source_openstreetmap)
                            },
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    val phoneUnavailableMsg = appString(R.string.phone_unavailable_toast)
                    val shareTitle = appString(R.string.share_scan)
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        contentPadding = PaddingValues(bottom = 24.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        items(displayedShops, key = { it.id }) { shop ->
                            MechanicShopCard(
                                shop = shop,
                                isImperial = isImperial,
                                latestScan = latestScan,
                                onCall = {
                                    if (shop.phone.isNotBlank()) {
                                        try {
                                            val intent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:${shop.phone}"))
                                            context.startActivity(intent)
                                        } catch (_: Exception) {
                                            Toast.makeText(context, phoneUnavailableMsg, Toast.LENGTH_SHORT).show()
                                        }
                                    } else {
                                        Toast.makeText(context, phoneUnavailableMsg, Toast.LENGTH_SHORT).show()
                                    }
                                },
                                onDirections = {
                                    val uri = if (!shop.googleMapsUri.isNullOrBlank()) {
                                        Uri.parse(shop.googleMapsUri)
                                    } else if (shop.latitude != 0.0 || shop.longitude != 0.0) {
                                        Uri.parse("geo:${shop.latitude},${shop.longitude}?q=${Uri.encode(shop.name)}")
                                    } else {
                                        Uri.parse("geo:0,0?q=${Uri.encode("${shop.name} ${shop.address}".trim())}")
                                    }
                                    try {
                                        context.startActivity(Intent(Intent.ACTION_VIEW, uri))
                                    } catch (_: ActivityNotFoundException) {
                                        val webQuery = Uri.encode("${shop.name} ${shop.address}".trim())
                                        val webUri = if (shop.latitude != 0.0 || shop.longitude != 0.0) {
                                            Uri.parse("https://www.google.com/maps/search/?api=1&query=$webQuery&near=${shop.latitude},${shop.longitude}")
                                        } else {
                                            Uri.parse("https://www.google.com/maps/search/?api=1&query=$webQuery")
                                        }
                                        try {
                                            context.startActivity(Intent(Intent.ACTION_VIEW, webUri))
                                        } catch (_: Exception) {
                                        }
                                    } catch (_: Exception) {
                                    }
                                },
                                onShareReport = {
                                    latestScan?.let { scan ->
                                        val reportText = "MotorSonar - ${scan.vehicleName}\n" +
                                            "${scan.issueName} (${scan.healthScore}/100)\n" +
                                            "${scan.mechanicPhrase}\n" +
                                            scan.mechanicRecommendation
                                        val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                            type = "text/plain"
                                            putExtra(Intent.EXTRA_TEXT, reportText)
                                        }
                                        try {
                                            context.startActivity(Intent.createChooser(shareIntent, shareTitle))
                                        } catch (_: Exception) {
                                        }
                                    }
                                }
                            )
                        }

                        // Google Maps Grounding Attribution Links (required when grounded via Google Maps)
                        if (groundingSources.isNotEmpty()) {
                            item(key = "grounding_attribution") {
                                GroundingSourcesFooter(
                                    sources = groundingSources,
                                    onOpenUri = { uri ->
                                        try {
                                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(uri)))
                                        } catch (_: Exception) {
                                        }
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
private fun GroundingSourcesFooter(
    sources: List<GroundingSource>,
    onOpenUri: (String) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 6.dp)
    ) {
        Text(
            text = appString(R.string.google_maps_sources_label),
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(modifier = Modifier.height(6.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            sources.take(10).forEach { src ->
                AssistChip(
                    onClick = { onOpenUri(src.uri) },
                    label = { Text(src.title, fontSize = 11.sp, maxLines = 1) },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Default.Place,
                            contentDescription = null,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                )
            }
        }
    }
}

@Composable
private fun PlacesEmptyOrConfigCard(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    description: String,
    actionLabel: String,
    onAction: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        shape = RoundedCornerShape(16.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(40.dp)
            )
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = title,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = description,
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                lineHeight = 18.sp
            )
            Spacer(modifier = Modifier.height(16.dp))
            Button(
                onClick = onAction,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text(actionLabel, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
fun MechanicShopCard(
    shop: MechanicShop,
    isImperial: Boolean,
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

                if (shop.isOpenNow != null) {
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
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Rating & Distance Row
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (shop.rating > 0f) {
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
                }
                if (shop.distanceKm != null) {
                    Icon(
                        imageVector = Icons.Outlined.NearMe,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    val distLabel = if (isImperial) {
                        appString(R.string.miles_away, shop.distanceKm * 0.621371f)
                    } else {
                        appString(R.string.km_away, shop.distanceKm)
                    }
                    Text(
                        text = distLabel,
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (shop.address.isNotBlank()) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = shop.address,
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Action Buttons Row (all >= 48dp height)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (shop.phone.isNotBlank()) {
                    Button(
                        onClick = onCall,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Icon(Icons.Default.Phone, contentDescription = null, modifier = Modifier.size(14.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(appString(R.string.call), fontSize = 11.sp)
                    }
                }

                OutlinedButton(
                    onClick = onDirections,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Icon(Icons.Default.Directions, contentDescription = null, modifier = Modifier.size(14.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(appString(R.string.directions), fontSize = 11.sp)
                }

                if (latestScan != null) {
                    FilledTonalButton(
                        onClick = onShareReport,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(14.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(appString(R.string.share_scan), fontSize = 11.sp)
                    }
                }
            }
        }
    }
}
