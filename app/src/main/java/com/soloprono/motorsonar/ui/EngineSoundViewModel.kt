package com.soloprono.motorsonar.ui

import android.content.Context
import android.media.MediaPlayer
import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.soloprono.motorsonar.R
import com.soloprono.motorsonar.audio.EngineSoundProcessor
import com.soloprono.motorsonar.data.BackupOperationResult
import com.soloprono.motorsonar.data.DiagnosticRecord
import com.soloprono.motorsonar.data.EngineScan
import com.soloprono.motorsonar.data.EngineScanRepository
import com.soloprono.motorsonar.data.GeminiDiagnosticManager
import com.soloprono.motorsonar.data.GeminiResult
import com.soloprono.motorsonar.data.LocalBackupManager
import com.soloprono.motorsonar.data.MaintenanceActivity
import com.soloprono.motorsonar.data.TranslationManager
import com.soloprono.motorsonar.data.UserPreferencesManager
import com.soloprono.motorsonar.data.VehicleProfile
import com.soloprono.motorsonar.location.LocationManager
import com.soloprono.motorsonar.ui.theme.ThemeMode
import com.soloprono.motorsonar.util.DueMaintenanceItem
import com.soloprono.motorsonar.util.MaintenanceAlertManager
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.io.File

data class PendingAudioAnalysis(
    val audioFile: File,
    val vehicleName: String,
    val vehicleType: String,
    val vehicleYear: Int,
    val vehicleOdometer: Int,
    val distanceUnit: String,
    val dspSummary: String,
    val customTag: String,
    val userNotes: String,
    val sensitivity: String,
    val isBaseline: Boolean,
    val baselineScan: EngineScan?
)

@OptIn(ExperimentalCoroutinesApi::class)
class EngineSoundViewModel(private val repository: EngineScanRepository) : ViewModel() {

    // User Preferences (DataStore)
    private val _unitsOfMeasurement = MutableStateFlow("Metric")
    val unitsOfMeasurement: StateFlow<String> = _unitsOfMeasurement

    private val _notificationsEnabled = MutableStateFlow(true)
    val notificationsEnabled: StateFlow<Boolean> = _notificationsEnabled

    private val _diagnosticSensitivity = MutableStateFlow("Standard")
    val diagnosticSensitivity: StateFlow<String> = _diagnosticSensitivity

    private var prefsInitialized = false

    fun initUserPreferences(context: Context) {
        if (prefsInitialized) return
        prefsInitialized = true
        val prefsManager = UserPreferencesManager.getInstance(context)
        viewModelScope.launch {
            launch { prefsManager.unitsOfMeasurement.collect { _unitsOfMeasurement.value = it } }
            launch { prefsManager.notificationsEnabled.collect { _notificationsEnabled.value = it } }
            launch {
                prefsManager.diagnosticSensitivity.collect { sensitivity ->
                    _diagnosticSensitivity.value = sensitivity
                    processor.setSensitivity(sensitivity)
                }
            }
        }
    }

    fun setUnitsOfMeasurement(context: Context, units: String) {
        _unitsOfMeasurement.value = units
        viewModelScope.launch {
            UserPreferencesManager.getInstance(context).setUnitsOfMeasurement(units)
        }
    }

    fun setNotificationsEnabled(context: Context, enabled: Boolean) {
        _notificationsEnabled.value = enabled
        viewModelScope.launch {
            UserPreferencesManager.getInstance(context).setNotificationsEnabled(enabled)
            if (enabled) {
                MaintenanceAlertManager.scheduleDailyCheck(context)
                evaluateMaintenanceNotifications(context, force = true)
            } else {
                MaintenanceAlertManager.cancelDailyCheck(context)
                MaintenanceAlertManager.cancelNotifications(context)
            }
        }
    }

    fun setDiagnosticSensitivity(context: Context, sensitivity: String) {
        _diagnosticSensitivity.value = sensitivity
        processor.setSensitivity(sensitivity)
        viewModelScope.launch {
            UserPreferencesManager.getInstance(context).setDiagnosticSensitivity(sensitivity)
        }
    }

    fun openNearbyMechanics(context: Context, query: String = "auto repair shop mechanic") {
        val locationManager = LocationManager(context)
        viewModelScope.launch {
            val location = locationManager.getCurrentLocation()
            locationManager.openNearbyMechanicsInMaps(
                lat = location?.latitude,
                lng = location?.longitude,
                query = query.ifBlank { "auto repair shop mechanic" }
            )
        }
    }

    // Real-time acoustic processor
    private val processor = EngineSoundProcessor()

    val isScanning = processor.isScanning
    val scanProgress = processor.scanProgress
    val amplitudeFlow = processor.amplitudeFlow
    val spectrumBands = processor.spectrumBands
    val dominantFreqHz = processor.dominantFreqHz
    val detectedRpm = processor.detectedRpm
    val detectedDb = processor.detectedDb
    val statusText = processor.statusText

    // AI Audio Analysis & Backup Status States
    private val _isAiAnalyzingAudio = MutableStateFlow(false)
    val isAiAnalyzingAudio: StateFlow<Boolean> = _isAiAnalyzingAudio

    private val _scanError = MutableStateFlow<String?>(null)
    val scanError: StateFlow<String?> = _scanError

    private val _pendingAudioAnalysis = MutableStateFlow<PendingAudioAnalysis?>(null)
    val pendingAudioAnalysis: StateFlow<PendingAudioAnalysis?> = _pendingAudioAnalysis

    private val _backupStatusMessage = MutableStateFlow<String?>(null)
    val backupStatusMessage: StateFlow<String?> = _backupStatusMessage

    private val _isBackupBusy = MutableStateFlow(false)
    val isBackupBusy: StateFlow<Boolean> = _isBackupBusy

    fun clearScanError() {
        _scanError.value = null
    }

    fun discardPendingAnalysis() {
        val pending = _pendingAudioAnalysis.value
        _pendingAudioAnalysis.value = null
        _scanError.value = null
        if (pending != null) {
            try {
                if (pending.audioFile.exists()) pending.audioFile.delete()
            } catch (_: Exception) {}
        }
    }

    fun clearBackupStatusMessage() {
        _backupStatusMessage.value = null
    }

    // Simplified 3-tab navigation: "Check", "Logbook", "Settings"
    private val _currentTab = MutableStateFlow("Check")
    val currentTab: StateFlow<String> = _currentTab

    // Sub-section inside Logbook tab: "Scans" or "Service"
    private val _logbookSection = MutableStateFlow("Scans")
    val logbookSection: StateFlow<String> = _logbookSection

    // Theme Mode Preference (SYSTEM, LIGHT, DARK)
    private val _themeMode = MutableStateFlow(ThemeMode.SYSTEM)
    val themeMode: StateFlow<ThemeMode> = _themeMode

    fun setThemeMode(mode: ThemeMode, context: Context? = null) {
        _themeMode.value = mode
        context?.let { ctx ->
            try {
                val prefs = ctx.getSharedPreferences("motosonar_prefs", Context.MODE_PRIVATE)
                prefs.edit().putString("theme_mode", mode.name).apply()
            } catch (e: Exception) {
                Log.e("EngineSoundViewModel", "Error saving theme mode", e)
            }
        }
    }

    fun loadThemeMode(context: Context) {
        try {
            val prefs = context.getSharedPreferences("motosonar_prefs", Context.MODE_PRIVATE)
            val savedMode = prefs.getString("theme_mode", ThemeMode.SYSTEM.name) ?: ThemeMode.SYSTEM.name
            _themeMode.value = ThemeMode.valueOf(savedMode)
        } catch (_: Exception) {
            _themeMode.value = ThemeMode.SYSTEM
        }

        try {
            TranslationManager.initialize(context)
            val currentLang = TranslationManager.selectedLanguage.value
            if (currentLang != "en") {
                viewModelScope.launch {
                    TranslationManager.translateAppUI(context, currentLang)
                }
            }
        } catch (e: Exception) {
            Log.e("EngineSoundViewModel", "Error initializing TranslationManager", e)
        }
    }

    // Localization Flows and Actions
    val selectedLanguage = TranslationManager.selectedLanguage
    val isTranslatingLanguage = TranslationManager.isTranslating
    val supportedLanguages = TranslationManager.languages

    fun changeLanguage(context: Context, langCode: String) {
        TranslationManager.setLanguage(context, langCode)
        viewModelScope.launch {
            TranslationManager.translateAppUI(context, langCode)
        }
    }

    // Multi-Vehicle Garage State
    val vehicles: StateFlow<List<VehicleProfile>> =
        (repository.allVehicles ?: flowOf(emptyList()))
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5000),
                initialValue = emptyList()
            )

    private val _vehicleName = MutableStateFlow("My Car")
    val vehicleName: StateFlow<String> = _vehicleName

    private val _vehicleType = MutableStateFlow("Car: Inline-4 Cylinder")
    val vehicleType: StateFlow<String> = _vehicleType

    val activeVehicle: StateFlow<VehicleProfile?> = combine(vehicles, _vehicleName) { list, name ->
        list.firstOrNull { it.name == name } ?: list.firstOrNull { it.isActive }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = null
    )

    private val _isCustomBaselineRequested = MutableStateFlow(false)
    val isCustomBaselineRequested: StateFlow<Boolean> = _isCustomBaselineRequested

    // Selected scan for report details
    private val _selectedScan = MutableStateFlow<EngineScan?>(null)
    val selectedScan: StateFlow<EngineScan?> = _selectedScan

    // AI Deeper Explanation state
    private val _aiInsight = MutableStateFlow<String?>(null)
    val aiInsight: StateFlow<String?> = _aiInsight
    private val _isAiLoading = MutableStateFlow(false)
    val isAiLoading: StateFlow<Boolean> = _isAiLoading

    val allScans: StateFlow<List<EngineScan>> = repository.allScans
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    val currentVehicleScans: StateFlow<List<EngineScan>> = _vehicleName
        .flatMapLatest { name -> repository.getScansForVehicle(name) }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    val currentVehicleActivities: StateFlow<List<MaintenanceActivity>> = _vehicleName
        .flatMapLatest { name -> repository.getActivitiesForVehicle(name) }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    val allActivities: StateFlow<List<MaintenanceActivity>> = repository.allActivities
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    // Evaluates BOTH time-based and odometer mileage-based due services
    val dueMaintenanceItems: StateFlow<List<DueMaintenanceItem>> = combine(
        repository.allActivities,
        vehicles
    ) { activities, vehicleList ->
        MaintenanceAlertManager.computeDueItems(
            activities = activities,
            vehiclesByName = vehicleList.associateBy { it.name }
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    fun evaluateMaintenanceNotifications(context: Context, force: Boolean = false) {
        viewModelScope.launch {
            val activities = repository.allActivities.first()
            val vehicleMap = (repository.allVehicles?.first() ?: emptyList()).associateBy { it.name }
            val due = MaintenanceAlertManager.computeDueItems(
                activities = activities,
                vehiclesByName = vehicleMap
            )
            val distUnit = if (_unitsOfMeasurement.value == "Imperial") "mi" else "km"
            MaintenanceAlertManager.notifyIfDue(
                context = context,
                dueItems = due,
                notificationsEnabled = _notificationsEnabled.value,
                distanceUnit = distUnit,
                force = force
            )
        }
    }

    fun exportLocalBackup(context: Context, uri: Uri) {
        viewModelScope.launch {
            _isBackupBusy.value = true
            _backupStatusMessage.value = null
            val currentVehicles = repository.allVehicles?.first() ?: emptyList()
            val currentScans = repository.allScans.first()
            val currentActivities = repository.allActivities.first()
            when (val res = LocalBackupManager.exportToUri(
                context = context,
                uri = uri,
                vehicles = currentVehicles,
                scans = currentScans,
                activities = currentActivities
            )) {
                is BackupOperationResult.Success -> {
                    val s = res.summary
                    _backupStatusMessage.value = TranslationManager.getString(
                        context,
                        R.string.backup_saved_summary,
                        s.vehiclesCount,
                        s.scansCount,
                        s.activitiesCount
                    )
                }
                is BackupOperationResult.Error -> {
                    _backupStatusMessage.value = res.message
                }
            }
            _isBackupBusy.value = false
        }
    }

    fun importLocalBackup(context: Context, uri: Uri) {
        viewModelScope.launch {
            _isBackupBusy.value = true
            _backupStatusMessage.value = null
            when (val res = LocalBackupManager.importFromUri(context, uri, repository)) {
                is BackupOperationResult.Success -> {
                    val s = res.summary
                    refreshBaseline(_vehicleName.value)
                    evaluateMaintenanceNotifications(context, force = false)
                    _backupStatusMessage.value = if (s.skippedDuplicates > 0) {
                        TranslationManager.getString(
                            context,
                            R.string.backup_restored_with_dups,
                            s.vehiclesCount,
                            s.scansCount,
                            s.activitiesCount,
                            s.skippedDuplicates
                        )
                    } else {
                        TranslationManager.getString(
                            context,
                            R.string.backup_restored_summary,
                            s.vehiclesCount,
                            s.scansCount,
                            s.activitiesCount
                        )
                    }
                }
                is BackupOperationResult.Error -> {
                    _backupStatusMessage.value = res.message
                }
            }
            _isBackupBusy.value = false
        }
    }

    private val _currentVehicleBaseline = MutableStateFlow<EngineScan?>(null)
    val currentVehicleBaseline: StateFlow<EngineScan?> = _currentVehicleBaseline

    // Playback state
    private var mediaPlayer: MediaPlayer? = null
    private var playbackJob: Job? = null
    private val _isPlayingAudio = MutableStateFlow(false)
    val isPlayingAudio: StateFlow<Boolean> = _isPlayingAudio

    private val _audioPlaybackPositionMs = MutableStateFlow(0L)
    val audioPlaybackPositionMs: StateFlow<Long> = _audioPlaybackPositionMs

    private val _audioPlaybackDurationMs = MutableStateFlow(0L)
    val audioPlaybackDurationMs: StateFlow<Long> = _audioPlaybackDurationMs

    init {
        viewModelScope.launch {
            val active = repository.ensureDefaultVehicle()
            _vehicleName.value = active.name
            _vehicleType.value = active.vehicleType
            refreshBaseline(active.name)
        }
        viewModelScope.launch {
            _vehicleName.collect { name ->
                refreshBaseline(name)
            }
        }
    }

    fun selectTab(tab: String) {
        _currentTab.value = tab
        if (tab == "Check") {
            _selectedScan.value = null
        }
    }

    fun setLogbookSection(section: String) {
        _logbookSection.value = if (section == "Service") "Service" else "Scans"
    }

    fun openMaintenancePlanner() {
        _selectedScan.value = null
        _logbookSection.value = "Service"
        _currentTab.value = "Logbook"
    }

    fun promoteScanToBaseline(scan: EngineScan) {
        viewModelScope.launch {
            repository.setBaselineScan(scan.vehicleName, scan.id)
            if (scan.vehicleName == _vehicleName.value) {
                refreshBaseline(scan.vehicleName)
            }
            if (_selectedScan.value?.id == scan.id) {
                _selectedScan.value = scan.copy(isBaseline = true)
            }
        }
    }

    fun clearCurrentVehicleBaseline() {
        viewModelScope.launch {
            val activeName = _vehicleName.value
            repository.clearBaselineForVehicle(activeName)
            refreshBaseline(activeName)
            _selectedScan.value?.let { current ->
                if (current.vehicleName == activeName && current.isBaseline) {
                    _selectedScan.value = current.copy(isBaseline = false)
                }
            }
        }
    }

    fun addAndSelectVehicle(name: String, type: String, year: Int = 0, odometer: Int = 0) {
        viewModelScope.launch {
            val saved = repository.saveAndActivateVehicle(
                name = name,
                vehicleType = type,
                year = year,
                odometer = odometer
            )
            _vehicleName.value = saved.name
            _vehicleType.value = saved.vehicleType
            refreshBaseline(saved.name)
        }
    }

    fun updateVehicleProfile(
        vehicleId: Int,
        newName: String,
        newType: String,
        newYear: Int,
        newOdometer: Int
    ) {
        viewModelScope.launch {
            val wasActive = vehicles.value.firstOrNull { it.id == vehicleId }?.name == _vehicleName.value
            val updated = repository.updateVehicleProfile(
                vehicleId = vehicleId,
                newName = newName,
                newType = newType,
                newYear = newYear,
                newOdometer = newOdometer
            )
            if (updated != null && wasActive) {
                _vehicleName.value = updated.name
                _vehicleType.value = updated.vehicleType
                refreshBaseline(updated.name)
            }
        }
    }

    fun selectVehicle(vehicle: VehicleProfile) {
        viewModelScope.launch {
            repository.setActiveVehicle(vehicle.id)
            _vehicleName.value = vehicle.name
            _vehicleType.value = vehicle.vehicleType
            refreshBaseline(vehicle.name)
        }
    }

    fun deleteVehicle(vehicle: VehicleProfile) {
        viewModelScope.launch {
            repository.deleteVehicle(vehicle.id)
            val remaining = (repository.allVehicles?.first() ?: emptyList()).filter { it.id != vehicle.id }
            if (_vehicleName.value == vehicle.name) {
                val next = remaining.firstOrNull() ?: repository.ensureDefaultVehicle()
                if (next.id != 0) repository.setActiveVehicle(next.id)
                _vehicleName.value = next.name
                _vehicleType.value = next.vehicleType
                refreshBaseline(next.name)
            }
        }
    }

    fun selectScan(scan: EngineScan?) {
        stopAudio()
        _aiInsight.value = null
        _selectedScan.value = scan
    }

    private suspend fun refreshBaseline(name: String) {
        _currentVehicleBaseline.value = repository.getBaselineForVehicle(name)
    }

    fun startScanning(context: Context) {
        stopAudio()
        discardPendingAnalysis()
        _aiInsight.value = null
        _scanError.value = null
        val isBaseline = _isCustomBaselineRequested.value
        val activeName = _vehicleName.value
        val activeType = _vehicleType.value
        val activeProfile = activeVehicle.value
        val distUnit = if (_unitsOfMeasurement.value == "Imperial") "mi" else "km"
        val tag = _currentRecordingTag.value
        val notes = _currentRecordingNotes.value
        val sensitivity = _diagnosticSensitivity.value
        val baselineSnapshot = if (isBaseline) null else _currentVehicleBaseline.value

        processor.startScan(
            context = context,
            vehicleType = activeType,
            onAudioCaptured = { captured ->
                val pending = PendingAudioAnalysis(
                    audioFile = captured.wavFile,
                    vehicleName = activeName,
                    vehicleType = activeType,
                    vehicleYear = activeProfile?.year ?: 0,
                    vehicleOdometer = activeProfile?.odometer ?: 0,
                    distanceUnit = distUnit,
                    dspSummary = captured.dspSummary,
                    customTag = tag,
                    userNotes = notes,
                    sensitivity = sensitivity,
                    isBaseline = isBaseline,
                    baselineScan = baselineSnapshot
                )
                viewModelScope.launch {
                    runPendingAnalysis(context, pending)
                }
            },
            onError = { errorMsg ->
                Log.e("EngineSoundVM", "Scan failed: $errorMsg")
                _scanError.value = errorMsg
            }
        )
    }

    fun retryPendingAnalysis(context: Context) {
        val pending = _pendingAudioAnalysis.value ?: return
        if (_isAiAnalyzingAudio.value) return
        viewModelScope.launch {
            runPendingAnalysis(context, pending)
        }
    }

    private suspend fun runPendingAnalysis(context: Context, pending: PendingAudioAnalysis) {
        _isAiAnalyzingAudio.value = true
        _scanError.value = null
        val languageCode = TranslationManager.selectedLanguage.value
        when (val aiResult = GeminiDiagnosticManager.analyzeRecordedAudio(
            context = context,
            audioFile = pending.audioFile,
            vehicleName = pending.vehicleName,
            vehicleType = pending.vehicleType,
            vehicleYear = pending.vehicleYear,
            vehicleOdometer = pending.vehicleOdometer,
            distanceUnit = pending.distanceUnit,
            dspSummary = pending.dspSummary,
            customTag = pending.customTag,
            userNotes = pending.userNotes,
            sensitivity = pending.sensitivity,
            isBaseline = pending.isBaseline,
            languageCode = languageCode,
            baselineScan = pending.baselineScan
        )) {
            is GeminiResult.Success -> {
                if (pending.isBaseline) {
                    repository.clearBaselineForVehicle(pending.vehicleName)
                }
                val completedScan = aiResult.data.copy(isBaseline = pending.isBaseline)
                val rowId = repository.insertScan(completedScan)
                val savedScan = completedScan.copy(id = rowId.toInt())

                val diagRecord = DiagnosticRecord(
                    vehicleName = savedScan.vehicleName,
                    timestamp = savedScan.timestamp,
                    soundFrequencyData = savedScan.rawAudioAnalysisSummary.ifBlank { pending.dspSummary },
                    healthStatus = savedScan.urgency,
                    healthScore = savedScan.healthScore,
                    aiDiagnosticSummary = savedScan.issueName
                )
                repository.insertDiagnosticRecord(diagRecord)

                refreshBaseline(pending.vehicleName)
                _pendingAudioAnalysis.value = null
                _selectedScan.value = savedScan
                _isCustomBaselineRequested.value = false
                _currentRecordingNotes.value = ""
            }
            is GeminiResult.Error -> {
                // Keep recorded WAV file so the user can retry analysis once back online
                _pendingAudioAnalysis.value = pending
                _scanError.value = aiResult.userFriendlyMessage
            }
        }
        _isAiAnalyzingAudio.value = false
    }

    fun fetchAiInsight(context: Context, scan: EngineScan) {
        viewModelScope.launch {
            _isAiLoading.value = true
            _aiInsight.value = null
            when (val result = GeminiDiagnosticManager.analyzeEngineScan(
                context = context,
                scan = scan,
                languageCode = TranslationManager.selectedLanguage.value
            )) {
                is GeminiResult.Success -> {
                    _aiInsight.value = result.data
                }
                is GeminiResult.Error -> {
                    _aiInsight.value = result.userFriendlyMessage
                }
            }
            _isAiLoading.value = false
        }
    }

    fun stopScanning() {
        processor.stopScan()
    }

    fun setBaselineRequest(request: Boolean) {
        _isCustomBaselineRequested.value = request
    }

    fun toggleAudioPlayback(filePath: String?) {
        if (filePath.isNullOrBlank()) return
        if (_isPlayingAudio.value) {
            stopAudio()
        } else {
            val file = File(filePath)
            if (!file.exists()) {
                Log.w("EngineSoundVM", "Audio file does not exist: $filePath")
                return
            }
            try {
                playbackJob?.cancel()
                val player = MediaPlayer()
                mediaPlayer = player
                player.apply {
                    setDataSource(filePath)
                    prepare()
                    _audioPlaybackDurationMs.value = duration.toLong().coerceAtLeast(1000L)
                    _audioPlaybackPositionMs.value = 0L
                    start()
                    _isPlayingAudio.value = true
                    setOnCompletionListener { stopAudio() }
                }
                playbackJob = viewModelScope.launch {
                    while (_isPlayingAudio.value && mediaPlayer != null) {
                        try {
                            mediaPlayer?.let { player ->
                                if (player.isPlaying) {
                                    _audioPlaybackPositionMs.value = player.currentPosition.toLong()
                                }
                            }
                        } catch (_: Exception) {}
                        delay(100)
                    }
                }
            } catch (e: Exception) {
                Log.e("EngineSoundVM", "Error playing sound file: ${e.message}")
                stopAudio()
            }
        }
    }

    fun stopAudio() {
        playbackJob?.cancel()
        playbackJob = null
        try {
            mediaPlayer?.let {
                if (it.isPlaying) it.stop()
                it.release()
            }
        } catch (_: Exception) {
        } finally {
            mediaPlayer = null
            _isPlayingAudio.value = false
            _audioPlaybackPositionMs.value = 0L
        }
    }

    fun deleteScan(id: Int) {
        viewModelScope.launch {
            repository.deleteScanById(id)
            if (_selectedScan.value?.id == id) {
                _selectedScan.value = null
            }
            refreshBaseline(_vehicleName.value)
        }
    }

    fun addActivity(
        title: String,
        type: String,
        status: String,
        cost: Double,
        notes: String,
        mileage: Int,
        dateEpochMs: Long,
        intervalMiles: Int = 0,
        intervalDays: Int = 0
    ) {
        viewModelScope.launch {
            val activity = MaintenanceActivity(
                vehicleName = _vehicleName.value,
                title = title.ifBlank { "Routine Service" },
                type = type,
                status = status,
                dateEpochMs = dateEpochMs,
                cost = cost,
                notes = notes,
                mileage = mileage,
                intervalMiles = intervalMiles,
                intervalDays = intervalDays
            )
            repository.insertActivity(activity)
        }
    }

    fun updateActivity(activity: MaintenanceActivity) {
        viewModelScope.launch {
            repository.insertActivity(activity)
        }
    }

    /**
     * Marks a planned activity as completed and, if it has a recurring interval (days or distance),
     * automatically schedules the next planned occurrence. Returns true when a next cycle was created.
     */
    fun completeActivityAndRenew(
        activity: MaintenanceActivity,
        completedOdometer: Int,
        onRenewed: (Boolean) -> Unit = {}
    ) {
        viewModelScope.launch {
            val nowMs = System.currentTimeMillis()
            val effectiveMileage = completedOdometer.takeIf { it > 0 } ?: activity.mileage
            repository.insertActivity(
                activity.copy(
                    status = "COMPLETED",
                    dateEpochMs = nowMs,
                    mileage = effectiveMileage
                )
            )
            val nextPlanned = MaintenanceAlertManager.buildNextRecurringActivity(
                completed = activity.copy(
                    status = "COMPLETED",
                    dateEpochMs = nowMs,
                    mileage = effectiveMileage
                ),
                nowMs = nowMs
            )
            if (nextPlanned != null) {
                repository.insertActivity(nextPlanned)
                onRenewed(true)
            } else {
                onRenewed(false)
            }
        }
    }

    fun deleteActivity(id: Int) {
        viewModelScope.launch {
            repository.deleteActivityById(id)
        }
    }

    fun clearHistory() {
        stopAudio()
        stopScanning()
        discardPendingAnalysis()
        viewModelScope.launch {
            repository.clearAll()
            _selectedScan.value = null
            _currentVehicleBaseline.value = null
        }
    }

    // Optional scan context & notes
    private val _currentRecordingTag = MutableStateFlow("")
    val currentRecordingTag: StateFlow<String> = _currentRecordingTag

    private val _currentRecordingNotes = MutableStateFlow("")
    val currentRecordingNotes: StateFlow<String> = _currentRecordingNotes

    fun setRecordingTag(tag: String) {
        _currentRecordingTag.value = tag
    }

    fun setRecordingNotes(notes: String) {
        _currentRecordingNotes.value = notes
    }

    fun appendVisualInspectionNote(note: String) {
        val existing = _currentRecordingNotes.value.trim()
        _currentRecordingNotes.value = if (existing.isBlank()) note else "$existing\n$note"

        _selectedScan.value?.let { currentScan ->
            val scanNotes = currentScan.userNotes.trim()
            val updatedNotes = if (scanNotes.isBlank()) note else "$scanNotes\n$note"
            updateScanNotesAndTag(currentScan, currentScan.customTag, updatedNotes)
        }
    }

    fun updateScanNotesAndTag(scan: EngineScan, tag: String, notes: String) {
        viewModelScope.launch {
            val updated = scan.copy(customTag = tag, userNotes = notes)
            repository.updateScan(updated)
            if (_selectedScan.value?.id == scan.id) {
                _selectedScan.value = updated
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        stopAudio()
        processor.stopScan()
    }
}

class EngineSoundViewModelFactory(private val repository: EngineScanRepository) : ViewModelProvider.Factory {
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        if (modelClass.isAssignableFrom(EngineSoundViewModel::class.java)) {
            @Suppress("UNCHECKED_CAST")
            return EngineSoundViewModel(repository) as T
        }
        throw IllegalArgumentException("Unknown ViewModel class")
    }
}
