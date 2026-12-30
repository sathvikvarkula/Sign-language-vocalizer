package com.example.core.ble

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import android.os.ParcelUuid
import androidx.core.content.ContextCompat
import com.example.core.data.GlovePreferencesRepository
import com.example.core.data.RememberedGlove
import com.example.core.models.DiscoveredGlove
import com.example.core.models.GloveConnectionState
import com.example.core.models.GloveDataPacket
import com.example.core.models.GloveSessionState
import com.example.core.models.GloveSide
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class BleRepository(
    private val context: Context,
    private val preferencesRepository: GlovePreferencesRepository
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val bluetoothManager: BluetoothManager? =
        context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
    private val bluetoothAdapter: BluetoothAdapter?
        get() = bluetoothManager?.adapter

    val isBleSupported: Boolean =
        context.packageManager.hasSystemFeature(PackageManager.FEATURE_BLUETOOTH_LE) &&
            bluetoothAdapter != null

    private val _isBluetoothEnabled = MutableStateFlow(bluetoothAdapter?.isEnabled == true)
    val isBluetoothEnabled: StateFlow<Boolean> = _isBluetoothEnabled.asStateFlow()

    private val _isScanning = MutableStateFlow(false)
    val isScanning: StateFlow<Boolean> = _isScanning.asStateFlow()

    private val _discoveredGloves = MutableStateFlow<List<DiscoveredGlove>>(emptyList())
    val discoveredGloves: StateFlow<List<DiscoveredGlove>> = _discoveredGloves.asStateFlow()

    private val _streamRateHz = MutableStateFlow(GloveUuids.DEFAULT_STREAM_RATE_HZ)
    val streamRateHz: StateFlow<Int> = _streamRateHz.asStateFlow()

    private val _rememberedLeft = MutableStateFlow<RememberedGlove?>(null)
    val rememberedLeft: StateFlow<RememberedGlove?> = _rememberedLeft.asStateFlow()

    private val _rememberedRight = MutableStateFlow<RememberedGlove?>(null)
    val rememberedRight: StateFlow<RememberedGlove?> = _rememberedRight.asStateFlow()

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 16)
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    private val discoveredMap = LinkedHashMap<String, DiscoveredGlove>()
    private var scanTimeoutJob: Job? = null
    private var autoAssignMissingSlots = false

    val leftClient = GloveBleClient(
        context = context,
        side = GloveSide.LEFT,
        bluetoothAdapterProvider = { bluetoothAdapter },
        hasConnectPermission = ::hasConnectPermission,
        streamRateProvider = { _streamRateHz.value },
        onMessage = { msg -> _messages.tryEmit(msg) }
    )

    val rightClient = GloveBleClient(
        context = context,
        side = GloveSide.RIGHT,
        bluetoothAdapterProvider = { bluetoothAdapter },
        hasConnectPermission = ::hasConnectPermission,
        streamRateProvider = { _streamRateHz.value },
        onMessage = { msg -> _messages.tryEmit(msg) }
    )

    val leftState: StateFlow<GloveSessionState> = leftClient.state
    val rightState: StateFlow<GloveSessionState> = rightClient.state
    val leftPackets: SharedFlow<GloveDataPacket> = leftClient.dataPackets
    val rightPackets: SharedFlow<GloveDataPacket> = rightClient.dataPackets

    private val bluetoothReceiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context?, intent: Intent?) {
            if (intent?.action == BluetoothAdapter.ACTION_STATE_CHANGED) {
                val state = intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, BluetoothAdapter.ERROR)
                val enabled = state == BluetoothAdapter.STATE_ON
                _isBluetoothEnabled.value = enabled
                if (!enabled) {
                    stopScan()
                    leftClient.disconnect(clearTarget = false)
                    rightClient.disconnect(clearTarget = false)
                }
            }
        }
    }

    init {
        context.registerReceiver(
            bluetoothReceiver,
            IntentFilter(BluetoothAdapter.ACTION_STATE_CHANGED)
        )
        scope.launch {
            preferencesRepository.streamRateHzFlow.collect { rate ->
                _streamRateHz.value = rate
            }
        }
        scope.launch {
            preferencesRepository.leftGloveFlow.collect { saved ->
                _rememberedLeft.value = saved
            }
        }
        scope.launch {
            preferencesRepository.rightGloveFlow.collect { saved ->
                _rememberedRight.value = saved
            }
        }
    }

    fun refreshBluetoothState() {
        _isBluetoothEnabled.value = bluetoothAdapter?.isEnabled == true
    }

    fun requiredPermissions(): Array<String> {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            arrayOf(
                Manifest.permission.BLUETOOTH_SCAN,
                Manifest.permission.BLUETOOTH_CONNECT
            )
        } else {
            arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
        }
    }

    fun hasAllPermissions(): Boolean = requiredPermissions().all { permission ->
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
    }

    fun hasScanPermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.BLUETOOTH_SCAN
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.ACCESS_FINE_LOCATION
            ) == PackageManager.PERMISSION_GRANTED
        }
    }

    fun hasConnectPermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.BLUETOOTH_CONNECT
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    fun connectGloves() {
        refreshBluetoothState()
        if (!isBleSupported) {
            _messages.tryEmit("This phone does not support Bluetooth Low Energy.")
            return
        }
        if (!hasAllPermissions()) {
            _messages.tryEmit("Please grant Bluetooth permissions first.")
            return
        }
        if (!_isBluetoothEnabled.value) {
            _messages.tryEmit("Please turn on Bluetooth first.")
            return
        }

        scope.launch {
            val savedLeft = preferencesRepository.leftGloveFlow.first()
            val savedRight = preferencesRepository.rightGloveFlow.first()

            if (savedLeft != null && leftState.value.connectionState is GloveConnectionState.Disconnected) {
                leftClient.connect(savedLeft.address, savedLeft.name)
            }
            if (savedRight != null && rightState.value.connectionState is GloveConnectionState.Disconnected) {
                rightClient.connect(savedRight.address, savedRight.name)
            }

            val needScan = savedLeft == null || savedRight == null
            startScan(autoAssignMissing = needScan)
        }
    }

    @SuppressLint("MissingPermission")
    fun startScan(autoAssignMissing: Boolean = false) {
        refreshBluetoothState()
        if (!isBleSupported || !hasScanPermission() || !_isBluetoothEnabled.value) {
            return
        }

        val scanner = bluetoothAdapter?.bluetoothLeScanner
        if (scanner == null) {
            _messages.tryEmit("Bluetooth scanner is unavailable.")
            return
        }

        if (_isScanning.value) {
            stopScan()
        }

        autoAssignMissingSlots = autoAssignMissing
        discoveredMap.clear()
        _discoveredGloves.value = emptyList()

        val filter = ScanFilter.Builder()
            .setServiceUuid(ParcelUuid(GloveUuids.SERVICE_UUID))
            .build()
        val settings = ScanSettings.Builder()
            .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
            .build()

        try {
            scanner.startScan(listOf(filter), settings, scanCallback)
            _isScanning.value = true
            scanTimeoutJob?.cancel()
            scanTimeoutJob = scope.launch {
                delay(12_000L)
                stopScan()
            }
        } catch (e: SecurityException) {
            _messages.tryEmit("Bluetooth scan permission denied.")
            _isScanning.value = false
        }
    }

    @SuppressLint("MissingPermission")
    fun stopScan() {
        scanTimeoutJob?.cancel()
        scanTimeoutJob = null
        autoAssignMissingSlots = false
        if (!_isScanning.value) return
        try {
            if (hasScanPermission()) {
                bluetoothAdapter?.bluetoothLeScanner?.stopScan(scanCallback)
            }
        } catch (_: Exception) {
        } finally {
            _isScanning.value = false
        }
    }

    fun connectToSlot(address: String, name: String?, side: GloveSide, rssi: Int? = null) {
        scope.launch {
            preferencesRepository.saveRememberedGlove(side, address, name)
        }
        when (side) {
            GloveSide.LEFT -> {
                if (rightState.value.deviceAddress == address) {
                    rightClient.disconnect(clearTarget = true)
                }
                leftClient.connect(address, name, rssi)
            }
            GloveSide.RIGHT -> {
                if (leftState.value.deviceAddress == address) {
                    leftClient.disconnect(clearTarget = true)
                }
                rightClient.connect(address, name, rssi)
            }
        }
    }

    fun retrySlot(side: GloveSide) {
        refreshBluetoothState()
        if (!hasAllPermissions() || !_isBluetoothEnabled.value) {
            _messages.tryEmit("Check Bluetooth and permissions before retrying.")
            return
        }
        scope.launch {
            val saved = when (side) {
                GloveSide.LEFT -> preferencesRepository.leftGloveFlow.first()
                GloveSide.RIGHT -> preferencesRepository.rightGloveFlow.first()
            }
            val client = if (side == GloveSide.LEFT) leftClient else rightClient
            if (client.state.value.deviceAddress != null) {
                client.retry()
            } else if (saved != null) {
                client.connect(saved.address, saved.name)
            } else {
                startScan(autoAssignMissing = true)
            }
        }
    }

    fun disconnectSlot(side: GloveSide, forgetDevice: Boolean = false) {
        val client = if (side == GloveSide.LEFT) leftClient else rightClient
        client.disconnect(clearTarget = forgetDevice)
        if (forgetDevice) {
            scope.launch { preferencesRepository.clearRememberedGlove(side) }
        }
    }

    fun setStreamRateHz(hz: Int) {
        if (hz !in GloveUuids.ALLOWED_STREAM_RATES_HZ) return
        scope.launch {
            applyStreamRateHz(hz)
            _messages.tryEmit("Stream rate set to $hz Hz.")
        }
    }

    suspend fun applyStreamRateHz(hz: Int) {
        if (hz !in GloveUuids.ALLOWED_STREAM_RATES_HZ) return
        preferencesRepository.setStreamRateHz(hz)
        if (leftState.value.isConnectedOrStreaming) {
            leftClient.sendStreamRate(hz)
        }
        if (rightState.value.isConnectedOrStreaming) {
            rightClient.sendStreamRate(hz)
        }
    }

    fun toggleRawMode(side: GloveSide) {
        val client = if (side == GloveSide.LEFT) leftClient else rightClient
        if (!client.state.value.isConnectedOrStreaming) {
            _messages.tryEmit("Connect ${side.shortLabel} glove first.")
            return
        }
        scope.launch {
            val result = client.toggleRawMode()
            if (result.isFailure) {
                _messages.tryEmit(result.exceptionOrNull()?.message ?: "Could not toggle raw mode.")
            }
        }
    }

    suspend fun sendCalibrationCommand(side: GloveSide, command: Byte): Result<Unit> {
        val client = if (side == GloveSide.LEFT) leftClient else rightClient
        if (!client.state.value.isConnectedOrStreaming) {
            val msg = "Connect ${side.shortLabel} glove first."
            _messages.tryEmit(msg)
            return Result.failure(IllegalStateException(msg))
        }
        val result = client.sendCalibrationCommand(command)
        if (result.isSuccess) {
            when (command) {
                GloveUuids.CMD_SAVE_CALIBRATION ->
                    _messages.tryEmit("${side.displayName} calibration saved.")
                GloveUuids.CMD_RESET_CALIBRATION ->
                    _messages.tryEmit("${side.displayName} calibration reset to defaults.")
            }
        } else {
            _messages.tryEmit(result.exceptionOrNull()?.message ?: "Calibration command failed.")
        }
        return result
    }

    private val scanCallback = object : ScanCallback() {
        @SuppressLint("MissingPermission")
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            val device = result.device ?: return
            val address = device.address ?: return
            val name = result.scanRecord?.deviceName ?: try {
                if (hasConnectPermission()) device.name else null
            } catch (_: SecurityException) {
                null
            } ?: "Unknown Glove"

            val inferredSide = GloveSide.fromDeviceName(name)
            val entry = DiscoveredGlove(
                address = address,
                name = name,
                rssi = result.rssi,
                inferredSide = inferredSide
            )
            discoveredMap[address] = entry
            _discoveredGloves.value = discoveredMap.values.toList()

            if (leftState.value.deviceAddress == address) {
                leftClient.updateDiscoveredRssi(result.rssi)
            }
            if (rightState.value.deviceAddress == address) {
                rightClient.updateDiscoveredRssi(result.rssi)
            }

            if (autoAssignMissingSlots && inferredSide != null) {
                when (inferredSide) {
                    GloveSide.LEFT -> {
                        if (leftState.value.connectionState is GloveConnectionState.Disconnected &&
                            _rememberedLeft.value == null
                        ) {
                            connectToSlot(address, name, GloveSide.LEFT, result.rssi)
                        }
                    }
                    GloveSide.RIGHT -> {
                        if (rightState.value.connectionState is GloveConnectionState.Disconnected &&
                            _rememberedRight.value == null
                        ) {
                            connectToSlot(address, name, GloveSide.RIGHT, result.rssi)
                        }
                    }
                }
            }
        }

        override fun onScanFailed(errorCode: Int) {
            _isScanning.value = false
            _messages.tryEmit("Bluetooth scan failed (code $errorCode).")
        }
    }

    fun release() {
        stopScan()
        leftClient.disconnect(clearTarget = false)
        rightClient.disconnect(clearTarget = false)
        try {
            context.unregisterReceiver(bluetoothReceiver)
        } catch (_: IllegalArgumentException) {
        }
    }
}
