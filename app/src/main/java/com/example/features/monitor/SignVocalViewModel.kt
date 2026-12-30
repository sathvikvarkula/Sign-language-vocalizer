package com.example.features.monitor

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.ble.BleRepository
import com.example.core.data.GlovePreferencesRepository
import com.example.core.data.RememberedGlove
import com.example.core.models.DiscoveredGlove
import com.example.core.models.GloveConnectionState
import com.example.core.models.GloveSessionState
import com.example.core.models.GloveSide
import com.example.core.ble.GloveUuids
import com.example.core.data.DatasetRepository
import com.example.core.data.HandsSelection
import com.example.core.data.db.SignVocalDatabase
import com.example.features.calibration.CalibrationStep
import android.net.Uri
import com.example.core.data.db.RecordingSummaryRow
import com.example.features.collect.CollectController
import com.example.features.collect.CollectUiState
import com.example.features.dataset.CsvExportResult
import com.example.features.dataset.DatasetCsvExporter
import com.example.features.dataset.DatasetRecordingItem
import com.example.features.dataset.DatasetUiState
import com.example.features.dataset.QualityStatus
import com.example.core.data.RecognitionPreferences
import com.example.features.dataset.RecordingQualityEvaluator
import com.example.features.dataset.RecordingQualityReport
import com.example.features.recognition.GloveTtsSpeaker
import com.example.features.recognition.LiveRecognitionController
import com.example.features.recognition.LiveUiState
import com.example.features.recognition.ModelStorageManager
import com.example.features.recognition.TfliteGestureClassifier
import com.example.features.settings.SettingsUiState
import com.example.ui.theme.AppThemeMode
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class AppDestination {
    GLOVES,
    MONITOR,
    CALIBRATE,
    COLLECT,
    DATASET,
    LIVE
}

data class SignVocalUiState(
    val isBleSupported: Boolean = true,
    val hasBlePermissions: Boolean = false,
    val isBluetoothEnabled: Boolean = false,
    val isScanning: Boolean = false,
    val discoveredGloves: List<DiscoveredGlove> = emptyList(),
    val leftGlove: GloveSessionState = GloveSessionState(GloveSide.LEFT),
    val rightGlove: GloveSessionState = GloveSessionState(GloveSide.RIGHT),
    val rememberedLeft: RememberedGlove? = null,
    val rememberedRight: RememberedGlove? = null,
    val overallStatusText: String = "No gloves connected",
    val selectedMonitorSide: GloveSide = GloveSide.LEFT,
    val selectedCalibrationSide: GloveSide = GloveSide.LEFT,
    val activeCalibrationSteps: Map<GloveSide, CalibrationStep?> = emptyMap(),
    val calibrationCommandBusy: Boolean = false,
    val collect: CollectUiState = CollectUiState(),
    val dataset: DatasetUiState = DatasetUiState(),
    val live: LiveUiState = LiveUiState(),
    val settings: SettingsUiState = SettingsUiState()
)

class SignVocalViewModel(application: Application) : AndroidViewModel(application) {

    private val preferencesRepository = GlovePreferencesRepository(application.applicationContext)
    private val bleRepository = BleRepository(application.applicationContext, preferencesRepository)
    private val database = SignVocalDatabase.getInstance(application.applicationContext)
    private val datasetRepository = DatasetRepository(database)
    private val csvExporter = DatasetCsvExporter(application.applicationContext, datasetRepository)
    private val modelStorageManager = ModelStorageManager(application.applicationContext)
    private val tfliteClassifier = TfliteGestureClassifier()
    private val ttsSpeaker = GloveTtsSpeaker(application.applicationContext)
    private val _extraMessages = MutableSharedFlow<String>(extraBufferCapacity = 16)
    private val _shareCsvEvents = MutableSharedFlow<CsvExportResult>(extraBufferCapacity = 4)
    val shareCsvEvents: SharedFlow<CsvExportResult> = _shareCsvEvents.asSharedFlow()

    private val collectController = CollectController(
        scope = viewModelScope,
        bleRepository = bleRepository,
        datasetRepository = datasetRepository,
        onMessage = { msg -> _extraMessages.tryEmit(msg) }
    )

    private val liveController = LiveRecognitionController(
        scope = viewModelScope,
        bleRepository = bleRepository,
        modelStorage = modelStorageManager,
        classifier = tfliteClassifier,
        ttsSpeaker = ttsSpeaker,
        onMessage = { msg -> _extraMessages.tryEmit(msg) }
    )

    init {
        viewModelScope.launch {
            preferencesRepository.recognitionPrefsFlow.collect { prefs ->
                liveController.updateRecognitionPreferences(
                    threshold = prefs.confidenceThreshold,
                    ttsOn = prefs.ttsEnabled,
                    speechRate = prefs.ttsSpeechRate,
                    cooldownMs = prefs.ttsCooldownMs
                )
            }
        }
    }

    private val _hasBlePermissions = MutableStateFlow(bleRepository.hasAllPermissions())
    private val _selectedMonitorSide = MutableStateFlow(GloveSide.LEFT)
    private val _selectedCalibrationSide = MutableStateFlow(GloveSide.LEFT)
    private val _activeCalibrationSteps = MutableStateFlow<Map<GloveSide, CalibrationStep?>>(emptyMap())
    private val _calibrationCommandBusy = MutableStateFlow(false)
    private val _datasetLabelFilter = MutableStateFlow<String?>(null)
    private val _datasetQualityFilter = MutableStateFlow<QualityStatus?>(null)
    private val _datasetExporting = MutableStateFlow(false)
    private val _inspectedRecording = MutableStateFlow<DatasetRecordingItem?>(null)
    private val _inspectedReport = MutableStateFlow<RecordingQualityReport?>(null)
    private val _isInspectLoading = MutableStateFlow(false)
    private val _activeDestination = MutableStateFlow(AppDestination.GLOVES)
    val activeDestination: StateFlow<AppDestination> = _activeDestination.asStateFlow()

    val snackbarMessages: kotlinx.coroutines.flow.Flow<String> =
        merge(bleRepository.messages, _extraMessages)

    private data class UiMetaSnapshot(
        val hasPerms: Boolean,
        val monitorSide: GloveSide,
        val calibrationSide: GloveSide,
        val activeSteps: Map<GloveSide, CalibrationStep?>,
        val commandBusy: Boolean,
        val themeMode: AppThemeMode,
        val recognitionPrefs: RecognitionPreferences
    )

    private val uiMetaFlow = combine(
        _hasBlePermissions,
        _selectedMonitorSide,
        _selectedCalibrationSide,
        _activeCalibrationSteps,
        _calibrationCommandBusy,
        preferencesRepository.themeModeFlow,
        preferencesRepository.recognitionPrefsFlow
    ) { arr ->
        @Suppress("UNCHECKED_CAST")
        UiMetaSnapshot(
            hasPerms = arr[0] as Boolean,
            monitorSide = arr[1] as GloveSide,
            calibrationSide = arr[2] as GloveSide,
            activeSteps = arr[3] as Map<GloveSide, CalibrationStep?>,
            commandBusy = arr[4] as Boolean,
            themeMode = arr[5] as AppThemeMode,
            recognitionPrefs = arr[6] as RecognitionPreferences
        )
    }

    private val datasetFlow = combine(
        datasetRepository.observeRecordingSummaries(),
        _datasetLabelFilter,
        _datasetQualityFilter,
        _datasetExporting,
        _inspectedRecording,
        _inspectedReport,
        _isInspectLoading
    ) { arr ->
        @Suppress("UNCHECKED_CAST")
        val rows = arr[0] as List<RecordingSummaryRow>
        val labelFilter = arr[1] as String?
        val qualityFilter = arr[2] as QualityStatus?
        val exporting = arr[3] as Boolean
        val inspected = arr[4] as DatasetRecordingItem?
        val report = arr[5] as RecordingQualityReport?
        val inspectLoading = arr[6] as Boolean

        val items = rows.map { row ->
            val summary = RecordingQualityEvaluator.extractSummaryFromJson(row.qualityMetricsJson)
                ?: "L ${row.leftSampleCount} · R ${row.rightSampleCount} samples"
            DatasetRecordingItem(
                id = row.id,
                label = row.label,
                repetitionIndex = row.repetitionIndex,
                createdAtMs = row.createdAtMs,
                samplingHz = row.samplingHz,
                durationMs = row.durationMs,
                devices = row.devices,
                leftSampleCount = row.leftSampleCount,
                rightSampleCount = row.rightSampleCount,
                leftCalibrationFlags = row.leftCalibrationFlags,
                rightCalibrationFlags = row.rightCalibrationFlags,
                qualityStatus = QualityStatus.fromDbCode(row.qualityStatus),
                qualitySummary = summary
            )
        }
        val effectiveLabelFilter = if (labelFilter != null && items.any { it.label == labelFilter }) {
            labelFilter
        } else {
            null
        }
        DatasetUiState(
            recordings = items,
            selectedLabelFilter = effectiveLabelFilter,
            selectedQualityFilter = qualityFilter,
            isExporting = exporting,
            inspectedRecording = inspected,
            inspectedReport = report,
            isInspectLoading = inspectLoading
        )
    }

    val uiState: StateFlow<SignVocalUiState> = combine(
        bleRepository.isBluetoothEnabled,
        bleRepository.isScanning,
        bleRepository.discoveredGloves,
        bleRepository.leftState,
        bleRepository.rightState,
        bleRepository.streamRateHz,
        bleRepository.rememberedLeft,
        bleRepository.rememberedRight,
        collectController.state,
        datasetFlow,
        liveController.state,
        uiMetaFlow
    ) { values ->
        val btEnabled = values[0] as Boolean
        val scanning = values[1] as Boolean
        @Suppress("UNCHECKED_CAST")
        val discovered = values[2] as List<DiscoveredGlove>
        val left = values[3] as GloveSessionState
        val right = values[4] as GloveSessionState
        val rateHz = values[5] as Int
        val remLeft = values[6] as RememberedGlove?
        val remRight = values[7] as RememberedGlove?
        val collectState = values[8] as CollectUiState
        val datasetState = values[9] as DatasetUiState
        val liveState = values[10] as LiveUiState
        val meta = values[11] as UiMetaSnapshot

        SignVocalUiState(
            isBleSupported = bleRepository.isBleSupported,
            hasBlePermissions = meta.hasPerms,
            isBluetoothEnabled = btEnabled,
            isScanning = scanning,
            discoveredGloves = discovered,
            leftGlove = left,
            rightGlove = right,
            rememberedLeft = remLeft,
            rememberedRight = remRight,
            overallStatusText = buildOverallStatus(btEnabled, left, right),
            selectedMonitorSide = meta.monitorSide,
            selectedCalibrationSide = meta.calibrationSide,
            activeCalibrationSteps = meta.activeSteps,
            calibrationCommandBusy = meta.commandBusy,
            collect = collectState,
            dataset = datasetState,
            live = liveState,
            settings = SettingsUiState(
                streamRateHz = rateHz,
                themeMode = meta.themeMode,
                confidenceThreshold = meta.recognitionPrefs.confidenceThreshold,
                ttsEnabled = meta.recognitionPrefs.ttsEnabled,
                ttsSpeechRate = meta.recognitionPrefs.ttsSpeechRate,
                ttsCooldownMs = meta.recognitionPrefs.ttsCooldownMs,
                leftRememberedAddress = remLeft?.address,
                rightRememberedAddress = remRight?.address
            )
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = SignVocalUiState(
            isBleSupported = bleRepository.isBleSupported,
            hasBlePermissions = bleRepository.hasAllPermissions(),
            isBluetoothEnabled = bleRepository.isBluetoothEnabled.value
        )
    )

    fun requiredPermissions(): Array<String> = bleRepository.requiredPermissions()

    fun refreshPermissionsAndBluetooth() {
        _hasBlePermissions.value = bleRepository.hasAllPermissions()
        bleRepository.refreshBluetoothState()
    }

    fun selectDestination(destination: AppDestination) {
        _activeDestination.value = destination
    }

    fun selectMonitorSide(side: GloveSide) {
        _selectedMonitorSide.value = side
    }

    fun onConnectGlovesClicked() {
        refreshPermissionsAndBluetooth()
        bleRepository.connectGloves()
    }

    fun onStartScanClicked() {
        refreshPermissionsAndBluetooth()
        bleRepository.startScan(autoAssignMissing = false)
    }

    fun onStopScanClicked() {
        bleRepository.stopScan()
    }

    fun onConnectDevice(address: String, name: String?, side: GloveSide, rssi: Int?) {
        bleRepository.connectToSlot(address, name, side, rssi)
    }

    fun onRetrySlot(side: GloveSide) {
        refreshPermissionsAndBluetooth()
        bleRepository.retrySlot(side)
    }

    fun onDisconnectSlot(side: GloveSide, forgetDevice: Boolean = false) {
        bleRepository.disconnectSlot(side, forgetDevice)
    }

    fun onSetStreamRateHz(hz: Int) {
        bleRepository.setStreamRateHz(hz)
    }

    fun onSetThemeMode(mode: AppThemeMode) {
        viewModelScope.launch {
            preferencesRepository.setThemeMode(mode)
        }
    }

    fun onSetConfidenceThreshold(threshold: Float) {
        viewModelScope.launch {
            preferencesRepository.setConfidenceThreshold(threshold)
        }
    }

    fun onSetTtsEnabled(enabled: Boolean) {
        viewModelScope.launch {
            preferencesRepository.setTtsEnabled(enabled)
        }
    }

    fun onSetTtsSpeechRate(rate: Float) {
        viewModelScope.launch {
            preferencesRepository.setTtsSpeechRate(rate)
        }
    }

    fun onSetTtsCooldownMs(cooldownMs: Long) {
        viewModelScope.launch {
            preferencesRepository.setTtsCooldownMs(cooldownMs)
        }
    }

    fun onToggleRawMode(side: GloveSide) {
        bleRepository.toggleRawMode(side)
    }

    fun selectCalibrationSide(side: GloveSide) {
        _selectedCalibrationSide.value = side
    }

    fun onStartCalibrationStep(side: GloveSide, step: CalibrationStep) {
        if (_calibrationCommandBusy.value) return
        viewModelScope.launch {
            _calibrationCommandBusy.value = true
            _activeCalibrationSteps.value = _activeCalibrationSteps.value + (side to step)
            bleRepository.sendCalibrationCommand(side, step.commandByte)
            _calibrationCommandBusy.value = false
        }
    }

    fun onResetCalibration(side: GloveSide) {
        if (_calibrationCommandBusy.value) return
        viewModelScope.launch {
            _calibrationCommandBusy.value = true
            _activeCalibrationSteps.value = _activeCalibrationSteps.value + (side to null)
            bleRepository.sendCalibrationCommand(side, GloveUuids.CMD_RESET_CALIBRATION)
            _calibrationCommandBusy.value = false
        }
    }

    fun onCollectGestureNameChange(name: String) = collectController.updateGestureName(name)
    fun onCollectDurationChange(seconds: Int?) = collectController.updateDurationSeconds(seconds)
    fun onCollectRepetitionsChange(reps: Int) = collectController.updateRepetitions(reps)
    fun onCollectSamplingRateChange(hz: Int) = collectController.updateSamplingHz(hz)
    fun onCollectHandsChange(selection: HandsSelection) = collectController.updateHandsSelection(selection)
    fun onStartRecordingSession() = collectController.startSession()
    fun onStopManualRecording() = collectController.stopManualRecording()
    fun onCancelRecordingSession() = collectController.cancelSession()
    fun onRepeatLastRecording() = collectController.repeatLast()

    fun onDatasetLabelFilter(label: String?) {
        _datasetLabelFilter.value = label
    }

    fun onDatasetQualityFilter(status: QualityStatus?) {
        _datasetQualityFilter.value = status
    }

    fun onInspectRecording(item: DatasetRecordingItem) {
        _inspectedRecording.value = item
        _inspectedReport.value = null
        _isInspectLoading.value = true
        viewModelScope.launch {
            val report = runCatching { datasetRepository.verifyRecordingQuality(item.id) }.getOrNull()
            _inspectedReport.value = report
            _isInspectLoading.value = false
        }
    }

    fun onDismissInspect() {
        _inspectedRecording.value = null
        _inspectedReport.value = null
        _isInspectLoading.value = false
    }

    fun onDeleteRecording(recordingId: String) {
        viewModelScope.launch {
            datasetRepository.deleteRecording(recordingId)
            _extraMessages.tryEmit("Recording deleted.")
        }
    }

    fun onDeleteGesture(label: String) {
        viewModelScope.launch {
            datasetRepository.deleteGesture(label)
            if (_datasetLabelFilter.value == label) {
                _datasetLabelFilter.value = null
            }
            _extraMessages.tryEmit("Deleted all recordings for '$label'.")
        }
    }

    fun suggestCsvFileName(labelFilter: String?): String =
        csvExporter.suggestFileName(labelFilter)

    fun onShareDatasetCsv(labelFilter: String?) {
        if (_datasetExporting.value) return
        viewModelScope.launch {
            _datasetExporting.value = true
            runCatching {
                csvExporter.exportToCacheForShare(labelFilter)
            }.onSuccess { result ->
                _shareCsvEvents.emit(result)
            }.onFailure { err ->
                _extraMessages.tryEmit(err.message ?: "CSV export failed.")
            }
            _datasetExporting.value = false
        }
    }

    fun onSaveDatasetCsvToUri(uri: Uri, labelFilter: String?) {
        if (_datasetExporting.value) return
        viewModelScope.launch {
            _datasetExporting.value = true
            runCatching {
                csvExporter.exportToUri(uri, labelFilter)
            }.onSuccess { (recCount, sampleCount) ->
                _extraMessages.tryEmit("Saved $recCount recordings ($sampleCount samples) to CSV.")
            }.onFailure { err ->
                _extraMessages.tryEmit(err.message ?: "Could not save CSV.")
            }
            _datasetExporting.value = false
        }
    }

    private fun buildOverallStatus(
        btEnabled: Boolean,
        left: GloveSessionState,
        right: GloveSessionState
    ): String {
        if (!bleRepository.isBleSupported) return "Bluetooth LE not supported"
        if (!btEnabled) return "Bluetooth is turned off"

        val leftReady = left.isConnectedOrStreaming && !left.isStalled
        val rightReady = right.isConnectedOrStreaming && !right.isStalled

        return when {
            leftReady && rightReady -> "Both gloves connected"
            left.isStalled || right.isStalled -> "Glove signal stalled"
            leftReady && right.connectionState is GloveConnectionState.Connecting -> "Right glove connecting"
            leftReady && right.connectionState is GloveConnectionState.Reconnecting -> "Right glove reconnecting"
            rightReady && left.connectionState is GloveConnectionState.Connecting -> "Left glove connecting"
            rightReady && left.connectionState is GloveConnectionState.Reconnecting -> "Left glove reconnecting"
            leftReady -> "Right glove not found"
            rightReady -> "Left glove not found"
            left.connectionState is GloveConnectionState.Connecting ||
                right.connectionState is GloveConnectionState.Connecting -> "Connecting to gloves"
            left.connectionState is GloveConnectionState.Reconnecting ||
                right.connectionState is GloveConnectionState.Reconnecting -> "Reconnecting to gloves"
            else -> "No gloves connected"
        }
    }

    fun onImportTfliteUri(uri: Uri) = liveController.importTfliteUri(uri)
    fun onImportMetaUri(uri: Uri) = liveController.importMetaUri(uri)
    fun onRemoveModel() = liveController.removeModel()
    fun onToggleLiveListening() = liveController.toggleListening()
    fun onSpeakLastAgain() = liveController.speakLastAgain()
    fun onClearLiveHistory() = liveController.clearHistory()

    override fun onCleared() {
        super.onCleared()
        liveController.release()
        bleRepository.release()
    }
}
