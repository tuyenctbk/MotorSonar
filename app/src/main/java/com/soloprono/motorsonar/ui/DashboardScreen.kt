package com.soloprono.motorsonar.ui

import android.Manifest
import android.content.pm.PackageManager
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.TwoWheeler
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.soloprono.motorsonar.R
import com.soloprono.motorsonar.data.TranslationManager

@Composable
fun appString(id: Int, vararg formatArgs: Any): String {
    val context = LocalContext.current
    val selectedLanguage by TranslationManager.selectedLanguage.collectAsStateWithLifecycle()
    val argsKey = formatArgs.contentToString()
    return remember(id, selectedLanguage, argsKey) {
        TranslationManager.getString(context, id, *formatArgs)
    }
}

@Composable
fun DashboardScreen(viewModel: EngineSoundViewModel) {
    val context = LocalContext.current

    LaunchedEffect(Unit) {
        viewModel.initUserPreferences(context)
    }

    val currentTab by viewModel.currentTab.collectAsStateWithLifecycle()
    val selectedScan by viewModel.selectedScan.collectAsStateWithLifecycle()
    val vehicleName by viewModel.vehicleName.collectAsStateWithLifecycle()
    val vehicleType by viewModel.vehicleType.collectAsStateWithLifecycle()
    val dueMaintenanceItems by viewModel.dueMaintenanceItems.collectAsStateWithLifecycle()
    val notificationsEnabled by viewModel.notificationsEnabled.collectAsStateWithLifecycle()

    LaunchedEffect(dueMaintenanceItems, notificationsEnabled) {
        if (notificationsEnabled) {
            com.soloprono.motorsonar.util.MaintenanceAlertManager.scheduleDailyCheck(context)
            if (dueMaintenanceItems.isNotEmpty()) {
                viewModel.evaluateMaintenanceNotifications(context, force = false)
            }
        } else {
            com.soloprono.motorsonar.util.MaintenanceAlertManager.cancelDailyCheck(context)
        }
    }

    var showVehicleSheet by remember { mutableStateOf(false) }
    var showCameraScan by remember { mutableStateOf(false) }
    var showMechanicsFinder by remember { mutableStateOf(false) }

    // System Back navigation for sub-screens and non-home tabs
    BackHandler(enabled = selectedScan != null || currentTab != "Check") {
        when {
            selectedScan != null -> viewModel.selectScan(null)
            currentTab != "Check" -> viewModel.selectTab("Check")
        }
    }

    // Audio record permission state
    var hasMicPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        )
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                hasMicPermission = ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.RECORD_AUDIO
                ) == PackageManager.PERMISSION_GRANTED
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val micDeniedMsg = appString(R.string.toast_mic_permission_required)
    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        hasMicPermission = isGranted
        if (isGranted) {
            viewModel.startScanning(context)
        } else {
            Toast.makeText(context, micDeniedMsg, Toast.LENGTH_LONG).show()
        }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        val useNavRail = maxWidth >= 600.dp

        val navTabs = listOf(
            Triple("Check", appString(R.string.tab_check), Icons.Outlined.GraphicEq),
            Triple("Logbook", appString(R.string.tab_logbook), Icons.Outlined.History),
            Triple("Settings", appString(R.string.tab_settings), Icons.Outlined.Settings)
        )

        val onSelectTab: (String) -> Unit = { tab ->
            viewModel.selectScan(null)
            viewModel.selectTab(tab)
        }

        Scaffold(
            modifier = Modifier.fillMaxSize(),
            bottomBar = {
                if (!useNavRail) {
                    CustomNavigationBar(
                        tabs = navTabs,
                        currentTab = currentTab,
                        onTabSelected = onSelectTab
                    )
                }
            }
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.background)
                    .padding(innerPadding)
            ) {
                Row(modifier = Modifier.fillMaxSize()) {
                    if (useNavRail) {
                        NavigationRail(
                            containerColor = MaterialTheme.colorScheme.surface,
                            modifier = Modifier.fillMaxHeight()
                        ) {
                            Spacer(modifier = Modifier.height(16.dp))
                            navTabs.forEach { (id, label, icon) ->
                                NavigationRailItem(
                                    selected = currentTab == id,
                                    onClick = { onSelectTab(id) },
                                    icon = { Icon(icon, contentDescription = label) },
                                    label = { Text(label, fontSize = 11.sp) },
                                    modifier = Modifier.testTag("nav_tab_$id")
                                )
                            }
                        }
                        VerticalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    }

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                        contentAlignment = Alignment.TopCenter
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .widthIn(max = 680.dp)
                        ) {
                            val activeScan = selectedScan
                            if (activeScan != null) {
                                ReportDetailsScreen(
                                    scan = activeScan,
                                    viewModel = viewModel,
                                    onClose = { viewModel.selectScan(null) },
                                    onOpenMechanicsFinder = { showMechanicsFinder = true }
                                )
                            } else {
                                when (currentTab) {
                                    "Check" -> {
                                        DiagnoseTab(
                                            viewModel = viewModel,
                                            hasMicPermission = hasMicPermission,
                                            onRequestPermission = {
                                                permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                            },
                                            onOpenVehicleSelection = { showVehicleSheet = true },
                                            onOpenCameraScan = { showCameraScan = true },
                                            onOpenMechanicsFinder = { showMechanicsFinder = true },
                                            onOpenMaintenancePlanner = { viewModel.openMaintenancePlanner() }
                                        )
                                    }
                                    "Logbook" -> {
                                        LogbookTab(
                                            viewModel = viewModel,
                                            onOpenVehicleSelection = { showVehicleSheet = true }
                                        )
                                    }
                                    "Settings" -> {
                                        SettingsTab(
                                            viewModel = viewModel,
                                            onOpenVehicleSelection = { showVehicleSheet = true }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Mechanics Finder Screen Overlay
                if (showMechanicsFinder) {
                    val allScans by viewModel.allScans.collectAsStateWithLifecycle()
                    MechanicsFinderScreen(
                        viewModel = viewModel,
                        latestScan = selectedScan ?: allScans.firstOrNull(),
                        onBackClick = { showMechanicsFinder = false }
                    )
                }

                // Camera + Gallery Visual Component Inspector
                if (showCameraScan) {
                    val noteSavedMsg = appString(R.string.toast_visual_note_added)
                    CameraScanScreen(
                        vehicleName = vehicleName,
                        vehicleType = vehicleType,
                        onDismiss = { showCameraScan = false },
                        onComponentInspected = { result ->
                            viewModel.appendVisualInspectionNote(result.toFormattedNote())
                            Toast.makeText(context, noteSavedMsg, Toast.LENGTH_LONG).show()
                        }
                    )
                }

                // Multi-Vehicle Garage Manager Dialog (Add, Switch, Edit, Delete)
                if (showVehicleSheet) {
                    VehicleGarageDialog(
                        viewModel = viewModel,
                        onDismiss = { showVehicleSheet = false }
                    )
                }
            }
        }
    }
}

@Composable
fun CustomNavigationBar(
    tabs: List<Triple<String, String, androidx.compose.ui.graphics.vector.ImageVector>>,
    currentTab: String,
    onTabSelected: (String) -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .windowInsetsPadding(WindowInsets.navigationBars),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 4.dp
    ) {
        Column {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, thickness = 1.dp)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 64.dp)
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceAround,
                verticalAlignment = Alignment.CenterVertically
            ) {
                tabs.forEach { (id, label, icon) ->
                    val isSelected = currentTab == id
                    val activeColor = MaterialTheme.colorScheme.primary
                    val inactiveColor = MaterialTheme.colorScheme.onSurfaceVariant

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { onTabSelected(id) }
                            .padding(vertical = 8.dp)
                            .testTag("nav_tab_$id"),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = label,
                            tint = if (isSelected) activeColor else inactiveColor,
                            modifier = Modifier.size(24.dp)
                        )
                        Spacer(modifier = Modifier.height(3.dp))
                        Text(
                            text = label,
                            color = if (isSelected) activeColor else inactiveColor,
                            fontSize = 11.sp,
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun AppHeader(
    title: String,
    vehicleName: String,
    vehicleType: String,
    onOpenVehicleSelection: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onBackground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )

        Spacer(modifier = Modifier.width(12.dp))

        Card(
            onClick = onOpenVehicleSelection,
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
            shape = RoundedCornerShape(20.dp),
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .testTag("vehicle_selector_pill")
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = if (vehicleType.startsWith("Car")) Icons.Default.DirectionsCar else Icons.Default.TwoWheeler,
                    contentDescription = vehicleType,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = vehicleName,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.width(2.dp))
                Icon(
                    imageVector = Icons.Default.ArrowDropDown,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}
