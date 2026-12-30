package com.example

import android.bluetooth.BluetoothAdapter
import android.content.Intent
import android.graphics.Color as AndroidColor
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Bluetooth
import androidx.compose.material.icons.outlined.FolderCopy
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.RadioButtonChecked
import androidx.compose.material.icons.outlined.Sensors
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.BluetoothDisabled
import androidx.compose.material.icons.rounded.FolderCopy
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.RadioButtonChecked
import androidx.compose.material.icons.rounded.Sensors
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.features.calibration.CalibrationScreen
import com.example.features.collect.CollectScreen
import com.example.features.dataset.DatasetScreen
import com.example.features.gloves.GlovesScreen
import com.example.features.monitor.AppDestination
import com.example.features.monitor.MonitorScreen
import com.example.features.monitor.SignVocalViewModel
import com.example.features.monitor.components.PersistentGloveHeader
import com.example.features.recognition.LiveScreen
import com.example.features.settings.SettingsSheet
import com.example.ui.theme.AppThemeMode
import com.example.ui.theme.SignVocalTheme
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.sp

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
        )
        setContent {
            SignVocalApp(activity = this)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SignVocalApp(
    activity: ComponentActivity? = null,
    viewModel: SignVocalViewModel = viewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val destination by viewModel.activeDestination.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    var showSettings by rememberSaveable { mutableStateOf(false) }

    val systemDark = isSystemInDarkTheme()
    val useDarkTheme = when (uiState.settings.themeMode) {
        AppThemeMode.LIGHT -> false
        AppThemeMode.DARK -> true
        AppThemeMode.SYSTEM -> systemDark
    }

    LaunchedEffect(activity, useDarkTheme) {
        activity?.enableEdgeToEdge(
            statusBarStyle = if (useDarkTheme) {
                SystemBarStyle.dark(AndroidColor.TRANSPARENT)
            } else {
                SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
            },
            navigationBarStyle = if (useDarkTheme) {
                SystemBarStyle.dark(AndroidColor.TRANSPARENT)
            } else {
                SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
            }
        )
    }

    SignVocalTheme(darkTheme = useDarkTheme) {

    val lifecycleOwner = LocalLifecycleOwner.current
    val hostView = LocalView.current
    val context = LocalContext.current
    val keepAwake = uiState.collect.keepScreenAwake || uiState.live.isListening
    var pendingSaveCsvLabel by rememberSaveable { mutableStateOf<String?>(null) }

    val saveCsvLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/csv")
    ) { uri ->
        if (uri != null) {
            viewModel.onSaveDatasetCsvToUri(uri, pendingSaveCsvLabel)
        }
    }

    val pickTfliteLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.onImportTfliteUri(uri)
        }
    }

    val pickMetaLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.onImportMetaUri(uri)
        }
    }

    LaunchedEffect(viewModel, context) {
        viewModel.shareCsvEvents.collect { export ->
            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = "text/csv"
                putExtra(Intent.EXTRA_STREAM, export.shareUri)
                putExtra(Intent.EXTRA_SUBJECT, export.fileName)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val chooser = Intent.createChooser(shareIntent, "Share SignVocal CSV")
            runCatching { context.startActivity(chooser) }
                .onFailure {
                    snackbarHostState.showSnackbar("No app available to share CSV. Try Save CSV.")
                }
        }
    }

    DisposableEffect(hostView, keepAwake) {
        hostView.keepScreenOn = keepAwake
        onDispose { hostView.keepScreenOn = false }
    }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refreshPermissionsAndBluetooth()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        viewModel.refreshPermissionsAndBluetooth()
        if (grants.isNotEmpty() && grants.values.all { it }) {
            viewModel.onConnectGlovesClicked()
        }
    }

    val bluetoothEnableLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) {
        viewModel.refreshPermissionsAndBluetooth()
    }

    LaunchedEffect(viewModel) {
        viewModel.snackbarMessages.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    BackHandler(enabled = showSettings || destination != AppDestination.GLOVES) {
        if (showSettings) {
            showSettings = false
        } else if (destination != AppDestination.GLOVES) {
            viewModel.selectDestination(AppDestination.GLOVES)
        }
    }

    val launchPermissions = {
        permissionLauncher.launch(viewModel.requiredPermissions())
    }

    val launchEnableBluetooth = {
        bluetoothEnableLauncher.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE))
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.app_name),
                        style = MaterialTheme.typography.titleLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                actions = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Icon(
                            imageVector = if (uiState.isBluetoothEnabled) {
                                Icons.Rounded.Bluetooth
                            } else {
                                Icons.Rounded.BluetoothDisabled
                            },
                            contentDescription = stringResource(R.string.cd_bluetooth_status),
                            tint = if (uiState.isBluetoothEnabled) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.error
                            },
                            modifier = Modifier.size(22.dp)
                        )
                        IconButton(
                            onClick = { showSettings = true },
                            modifier = Modifier.testTag("settings_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Settings,
                                contentDescription = stringResource(R.string.cd_settings),
                                tint = MaterialTheme.colorScheme.onBackground
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                    titleContentColor = MaterialTheme.colorScheme.onBackground
                )
            )
        },
        bottomBar = {
            NavigationBar(
                containerColor = MaterialTheme.colorScheme.surface,
                contentColor = MaterialTheme.colorScheme.onSurface
            ) {
                NavigationBarItem(
                    selected = destination == AppDestination.GLOVES,
                    onClick = { viewModel.selectDestination(AppDestination.GLOVES) },
                    icon = {
                        Icon(
                            imageVector = if (destination == AppDestination.GLOVES) {
                                Icons.Rounded.Bluetooth
                            } else {
                                Icons.Outlined.Bluetooth
                            },
                            contentDescription = null
                        )
                    },
                    label = {
                        Text(
                            text = stringResource(R.string.nav_gloves),
                            fontSize = 11.sp,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    modifier = Modifier.testTag("nav_gloves"),
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = MaterialTheme.colorScheme.primary,
                        selectedTextColor = MaterialTheme.colorScheme.primary,
                        indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                        unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                )
                NavigationBarItem(
                    selected = destination == AppDestination.MONITOR,
                    onClick = { viewModel.selectDestination(AppDestination.MONITOR) },
                    icon = {
                        Icon(
                            imageVector = if (destination == AppDestination.MONITOR) {
                                Icons.Rounded.Sensors
                            } else {
                                Icons.Outlined.Sensors
                            },
                            contentDescription = null
                        )
                    },
                    label = {
                        Text(
                            text = stringResource(R.string.nav_monitor),
                            fontSize = 11.sp,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    modifier = Modifier.testTag("nav_monitor"),
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = MaterialTheme.colorScheme.primary,
                        selectedTextColor = MaterialTheme.colorScheme.primary,
                        indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                        unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                )
                NavigationBarItem(
                    selected = destination == AppDestination.CALIBRATE,
                    onClick = { viewModel.selectDestination(AppDestination.CALIBRATE) },
                    icon = {
                        Icon(
                            imageVector = if (destination == AppDestination.CALIBRATE) {
                                Icons.Rounded.Tune
                            } else {
                                Icons.Outlined.Tune
                            },
                            contentDescription = null
                        )
                    },
                    label = {
                        Text(
                            text = stringResource(R.string.nav_calibrate),
                            fontSize = 11.sp,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    modifier = Modifier.testTag("nav_calibrate"),
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = MaterialTheme.colorScheme.primary,
                        selectedTextColor = MaterialTheme.colorScheme.primary,
                        indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                        unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                )
                NavigationBarItem(
                    selected = destination == AppDestination.COLLECT,
                    onClick = { viewModel.selectDestination(AppDestination.COLLECT) },
                    icon = {
                        Icon(
                            imageVector = if (destination == AppDestination.COLLECT) {
                                Icons.Rounded.RadioButtonChecked
                            } else {
                                Icons.Outlined.RadioButtonChecked
                            },
                            contentDescription = null
                        )
                    },
                    label = {
                        Text(
                            text = stringResource(R.string.nav_collect),
                            fontSize = 11.sp,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    modifier = Modifier.testTag("nav_collect"),
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = MaterialTheme.colorScheme.primary,
                        selectedTextColor = MaterialTheme.colorScheme.primary,
                        indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                        unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                )
                NavigationBarItem(
                    selected = destination == AppDestination.DATASET,
                    onClick = { viewModel.selectDestination(AppDestination.DATASET) },
                    icon = {
                        Icon(
                            imageVector = if (destination == AppDestination.DATASET) {
                                Icons.Rounded.FolderCopy
                            } else {
                                Icons.Outlined.FolderCopy
                            },
                            contentDescription = null
                        )
                    },
                    label = {
                        Text(
                            text = stringResource(R.string.nav_dataset),
                            fontSize = 11.sp,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    modifier = Modifier.testTag("nav_dataset"),
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = MaterialTheme.colorScheme.primary,
                        selectedTextColor = MaterialTheme.colorScheme.primary,
                        indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                        unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                )
                NavigationBarItem(
                    selected = destination == AppDestination.LIVE,
                    onClick = { viewModel.selectDestination(AppDestination.LIVE) },
                    icon = {
                        Icon(
                            imageVector = if (destination == AppDestination.LIVE) {
                                Icons.Rounded.GraphicEq
                            } else {
                                Icons.Outlined.GraphicEq
                            },
                            contentDescription = null
                        )
                    },
                    label = {
                        Text(
                            text = stringResource(R.string.nav_live),
                            fontSize = 11.sp,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    modifier = Modifier.testTag("nav_live"),
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = MaterialTheme.colorScheme.primary,
                        selectedTextColor = MaterialTheme.colorScheme.primary,
                        indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                        unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                )
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            PersistentGloveHeader(
                isBluetoothEnabled = uiState.isBluetoothEnabled,
                overallStatusText = uiState.overallStatusText,
                leftGlove = uiState.leftGlove,
                rightGlove = uiState.rightGlove,
                onChipClick = { glove ->
                    viewModel.selectMonitorSide(glove.side)
                    viewModel.selectDestination(AppDestination.MONITOR)
                }
            )

            when (destination) {
                AppDestination.GLOVES -> {
                    GlovesScreen(
                        uiState = uiState,
                        onRequestPermissions = launchPermissions,
                        onEnableBluetooth = launchEnableBluetooth,
                        onConnectGloves = {
                            if (!uiState.hasBlePermissions) {
                                launchPermissions()
                            } else if (!uiState.isBluetoothEnabled) {
                                launchEnableBluetooth()
                            } else {
                                viewModel.onConnectGlovesClicked()
                            }
                        },
                        onStopScan = { viewModel.onStopScanClicked() },
                        onScanAgain = { viewModel.onStartScanClicked() },
                        onConnectDevice = { address, name, side, rssi ->
                            viewModel.onConnectDevice(address, name, side, rssi)
                        },
                        onRetrySlot = { side -> viewModel.onRetrySlot(side) },
                        onDisconnectSlot = { side -> viewModel.onDisconnectSlot(side) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                    )
                }

                AppDestination.MONITOR -> {
                    MonitorScreen(
                        uiState = uiState,
                        onSelectSide = { side -> viewModel.selectMonitorSide(side) },
                        onGoToGloves = { viewModel.selectDestination(AppDestination.GLOVES) },
                        onToggleRawMode = { side -> viewModel.onToggleRawMode(side) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                    )
                }

                AppDestination.CALIBRATE -> {
                    CalibrationScreen(
                        uiState = uiState,
                        onSelectSide = { side -> viewModel.selectCalibrationSide(side) },
                        onGoToGloves = { viewModel.selectDestination(AppDestination.GLOVES) },
                        onRunStep = { side, step -> viewModel.onStartCalibrationStep(side, step) },
                        onResetDefaults = { side -> viewModel.onResetCalibration(side) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                    )
                }

                AppDestination.COLLECT -> {
                    CollectScreen(
                        uiState = uiState,
                        onGestureNameChange = { viewModel.onCollectGestureNameChange(it) },
                        onDurationChange = { viewModel.onCollectDurationChange(it) },
                        onRepetitionsChange = { viewModel.onCollectRepetitionsChange(it) },
                        onSamplingRateChange = { viewModel.onCollectSamplingRateChange(it) },
                        onHandsChange = { viewModel.onCollectHandsChange(it) },
                        onStartRecording = { viewModel.onStartRecordingSession() },
                        onStopManualRecording = { viewModel.onStopManualRecording() },
                        onCancelRecording = { viewModel.onCancelRecordingSession() },
                        onRepeatLast = { viewModel.onRepeatLastRecording() },
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                    )
                }

                AppDestination.DATASET -> {
                    DatasetScreen(
                        dataset = uiState.dataset,
                        onSelectLabelFilter = { viewModel.onDatasetLabelFilter(it) },
                        onSelectQualityFilter = { viewModel.onDatasetQualityFilter(it) },
                        onShareCsv = { label -> viewModel.onShareDatasetCsv(label) },
                        onSaveCsv = { label ->
                            pendingSaveCsvLabel = label
                            saveCsvLauncher.launch(viewModel.suggestCsvFileName(label))
                        },
                        onInspectRecording = { viewModel.onInspectRecording(it) },
                        onDismissInspect = { viewModel.onDismissInspect() },
                        onDeleteRecording = { viewModel.onDeleteRecording(it) },
                        onDeleteGesture = { viewModel.onDeleteGesture(it) },
                        onGoToCollect = { viewModel.selectDestination(AppDestination.COLLECT) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                    )
                }

                AppDestination.LIVE -> {
                    LiveScreen(
                        uiState = uiState,
                        onPickTflite = { pickTfliteLauncher.launch(arrayOf("*/*")) },
                        onPickMeta = { pickMetaLauncher.launch(arrayOf("application/json", "*/*")) },
                        onRemoveModel = { viewModel.onRemoveModel() },
                        onToggleListening = { viewModel.onToggleLiveListening() },
                        onSpeakAgain = { viewModel.onSpeakLastAgain() },
                        onToggleTts = { enabled -> viewModel.onSetTtsEnabled(enabled) },
                        onClearHistory = { viewModel.onClearLiveHistory() },
                        onGoToGloves = { viewModel.selectDestination(AppDestination.GLOVES) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                    )
                }
            }
        }

        if (showSettings) {
            SettingsSheet(
                settings = uiState.settings,
                onSelectRateHz = { hz -> viewModel.onSetStreamRateHz(hz) },
                onSelectThemeMode = { mode -> viewModel.onSetThemeMode(mode) },
                onSelectConfidenceThreshold = { threshold -> viewModel.onSetConfidenceThreshold(threshold) },
                onToggleTtsEnabled = { enabled -> viewModel.onSetTtsEnabled(enabled) },
                onSelectTtsRate = { rate -> viewModel.onSetTtsSpeechRate(rate) },
                onSelectTtsCooldownMs = { ms -> viewModel.onSetTtsCooldownMs(ms) },
                onForgetGlove = { side -> viewModel.onDisconnectSlot(side, forgetDevice = true) },
                onDismiss = { showSettings = false }
            )
        }
    }
    }
}
