package com.soloprono.motorsonar

import com.soloprono.motorsonar.review.InAppReviewAndShareManager

import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import com.soloprono.motorsonar.update.InAppUpdateController
import com.soloprono.motorsonar.update.InAppUpdateHost

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.soloprono.motorsonar.data.AppDatabase
import com.soloprono.motorsonar.data.EngineScanRepository
import com.soloprono.motorsonar.ui.DashboardScreen
import com.soloprono.motorsonar.ui.EngineSoundViewModel
import com.soloprono.motorsonar.ui.EngineSoundViewModelFactory
import com.soloprono.motorsonar.ui.theme.MyApplicationTheme
import com.soloprono.motorsonar.util.MaintenanceAlertManager

class MainActivity : ComponentActivity() {
    private lateinit var inAppReviewAndShareManager: InAppReviewAndShareManager

    private lateinit var inAppUpdateController: InAppUpdateController

    private val inAppUpdateLauncher = registerForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        inAppUpdateController.handleActivityResult(result.resultCode)
    }


    private lateinit var viewModel: EngineSoundViewModel

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        inAppReviewAndShareManager = InAppReviewAndShareManager(this).also {
            it.recordAppLaunch()
        }
        inAppUpdateController = InAppUpdateController(this).also {
            it.attach(inAppUpdateLauncher)
        }
        inAppUpdateController.checkForUpdates(manual = false, autoLaunchFlow = true)
        enableEdgeToEdge()

        val database = AppDatabase.getDatabase(this)
        val repository = EngineScanRepository(
            engineScanDao = database.engineScanDao(),
            maintenanceActivityDao = database.maintenanceActivityDao(),
            diagnosticRecordDao = database.diagnosticRecordDao(),
            vehicleProfileDao = database.vehicleProfileDao()
        )
        viewModel = ViewModelProvider(this, EngineSoundViewModelFactory(repository))[EngineSoundViewModel::class.java]
        handleDeepLinkIntent(intent)

        setContent {
            InAppUpdateHost(controller = inAppUpdateController) {

            LaunchedEffect(Unit) {
                viewModel.loadThemeMode(this@MainActivity)
            }

            val themeMode by viewModel.themeMode.collectAsStateWithLifecycle()

            MyApplicationTheme(themeMode = themeMode) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    DashboardScreen(viewModel = viewModel)
                }
            }
        
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleDeepLinkIntent(intent)
    }

    private fun handleDeepLinkIntent(intent: Intent?) {
        val destination = intent?.getStringExtra(MaintenanceAlertManager.EXTRA_OPEN_DESTINATION)
        if (destination == MaintenanceAlertManager.DESTINATION_PLANNER) {
            viewModel.openMaintenancePlanner()
            intent.removeExtra(MaintenanceAlertManager.EXTRA_OPEN_DESTINATION)
        }
    }

    override fun onStart() {
        super.onStart()
        if (::inAppUpdateController.isInitialized) inAppUpdateController.onStart()
    }

    override fun onResume() {
        super.onResume()
        if (::inAppUpdateController.isInitialized) inAppUpdateController.resumeStalledUpdateIfNeeded()
    }

    override fun onStop() {
        if (::inAppUpdateController.isInitialized) inAppUpdateController.onStop()
        super.onStop()
    }

    override fun onDestroy() {
        if (::inAppUpdateController.isInitialized) inAppUpdateController.onDestroy()
        super.onDestroy()
    }
}
