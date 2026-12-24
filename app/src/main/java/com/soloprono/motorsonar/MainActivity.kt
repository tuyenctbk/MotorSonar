package com.soloprono.motorsonar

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

    private lateinit var viewModel: EngineSoundViewModel

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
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
}
