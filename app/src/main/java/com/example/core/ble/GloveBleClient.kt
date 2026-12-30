package com.example.core.ble

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothStatusCodes
import android.content.Context
import android.os.Build
import android.os.SystemClock
import com.example.core.models.ChartSample
import com.example.core.models.GloveCalibrationState
import com.example.core.models.GloveConnectionState
import com.example.core.models.GloveDataPacket
import com.example.core.models.GloveSessionState
import com.example.core.models.GloveSide
import com.example.core.models.GloveStatusPacket
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeout
import java.util.UUID
import kotlin.math.min

class GloveBleClient(
    private val context: Context,
    val side: GloveSide,
    private val bluetoothAdapterProvider: () -> BluetoothAdapter?,
    private val hasConnectPermission: () -> Boolean,
    private val streamRateProvider: () -> Int,
    private val onMessage: (String) -> Unit
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val gattOpMutex = Mutex()
    private val dataLock = Any()

    private val unwrapper = SequenceAndClockUnwrapper()
    private val aligner = CrossGloveTimeAligner()

    private val _state = MutableStateFlow(GloveSessionState(side = side))
    val state: StateFlow<GloveSessionState> = _state.asStateFlow()

    private val _dataPackets = MutableSharedFlow<GloveDataPacket>(
        extraBufferCapacity = 512,
        onBufferOverflow = BufferOverflow.DROP_OLDEST
    )
    val dataPackets: SharedFlow<GloveDataPacket> = _dataPackets.asSharedFlow()

    private var activeGatt: BluetoothGatt? = null
    private var controlCharacteristic: BluetoothGattCharacteristic? = null

    private var targetAddress: String? = null
    private var targetName: String? = null
    private var lastRssi: Int? = null
    private var userDisconnected = true

    private var reconnectJob: Job? = null
    private var monitorJob: Job? = null
    private var handshakeJob: Job? = null
    private var connectTimeoutJob: Job? = null

    // Pending async GATT step completions
    @Volatile private var pendingMtu: CompletableDeferred<Int>? = null
    @Volatile private var pendingServices: CompletableDeferred<Int>? = null
    @Volatile private var pendingDescriptorWrite: CompletableDeferred<Int>? = null
    @Volatile private var pendingCharacteristicRead: CompletableDeferred<Pair<Int, ByteArray?>>? = null
    @Volatile private var pendingCharacteristicWrite: CompletableDeferred<Int>? = null

    // Telemetry buffers protected by dataLock
    private var currentConnectionState: GloveConnectionState = GloveConnectionState.Disconnected
    private var connectedElapsedMs: Long = 0L
    private var lastDataElapsedMs: Long = 0L
    private var latestDataPacket: GloveDataPacket? = null
    private var latestStatusPacket: GloveStatusPacket? = null
    private var packetsReceived: Long = 0L
    private var packetsLost: Long = 0L
    private var mismatchWarning: String? = null

    private val recentArrivalMs = ArrayDeque<Long>()
    private val chartHistory = ArrayDeque<ChartSample>()

    private fun startMonitorLoopIfNeeded() {
        if (monitorJob?.isActive == true) return
        monitorJob = scope.launch {
            while (isActive) {
                emitSnapshot()
                delay(50L) // ~20 fps UI throttle
            }
        }
    }

    private fun stopMonitorLoop() {
        monitorJob?.cancel()
        monitorJob = null
    }

    fun updateDiscoveredRssi(rssi: Int) {
        synchronized(dataLock) {
            lastRssi = rssi
        }
    }

    fun connect(address: String, name: String?, rssi: Int? = null) {
        if (!hasConnectPermission()) {
            setErrorState("Bluetooth permission needed")
            return
        }
        val adapter = bluetoothAdapterProvider()
        if (adapter == null || !adapter.isEnabled) {
            setErrorState("Bluetooth is turned off")
            return
        }

        reconnectJob?.cancel()
        handshakeJob?.cancel()
        userDisconnected = false

        synchronized(dataLock) {
            targetAddress = address
            if (!name.isNullOrBlank()) targetName = name
            if (rssi != null) lastRssi = rssi
            resetTelemetryLocked()
            currentConnectionState = GloveConnectionState.Connecting
        }

        startMonitorLoopIfNeeded()
        openGattConnection(adapter, address)
    }

    fun retry() {
        val addr = synchronized(dataLock) { targetAddress } ?: return
        val name = synchronized(dataLock) { targetName }
        connect(addr, name)
    }

    @SuppressLint("MissingPermission")
    fun disconnect(clearTarget: Boolean = false) {
        userDisconnected = true
        reconnectJob?.cancel()
        handshakeJob?.cancel()
        connectTimeoutJob?.cancel()
        cancelPendingGattOps("Disconnected")

        try {
            if (hasConnectPermission()) {
                activeGatt?.disconnect()
                activeGatt?.close()
            }
        } catch (_: SecurityException) {
            // Ignored when permission was revoked
        } finally {
            activeGatt = null
            controlCharacteristic = null
        }

        synchronized(dataLock) {
            if (clearTarget) {
                targetAddress = null
                targetName = null
                lastRssi = null
            }
            resetTelemetryLocked()
            currentConnectionState = GloveConnectionState.Disconnected
        }
        stopMonitorLoop()
        emitSnapshot()
    }

    suspend fun sendStreamRate(hz: Int): Result<Unit> {
        val cmd = GloveUuids.buildSetRateCommand(hz)
        return writeControlCommand(cmd)
    }

    suspend fun toggleRawMode(): Result<Unit> {
        val result = writeControlCommand(byteArrayOf(GloveUuids.CMD_TOGGLE_RAW_MODE))
        if (result.isSuccess) {
            // Read STATUS after toggling so UI reflects raw flag immediately
            readStatusOnce()
        }
        return result
    }

    suspend fun sendCalibrationCommand(command: Byte): Result<Unit> {
        val result = writeControlCommand(byteArrayOf(command))
        if (result.isSuccess) {
            when (command) {
                GloveUuids.CMD_SAVE_CALIBRATION,
                GloveUuids.CMD_RESET_CALIBRATION -> {
                    readStatusOnce()
                }
                GloveUuids.CMD_CALIBRATE_OPEN,
                GloveUuids.CMD_CALIBRATE_FIST,
                GloveUuids.CMD_CALIBRATE_IMU -> {
                    // Read initial STATUS immediately, then fallback-poll after 2.4s if still calibrating
                    readStatusOnce()
                    scope.launch {
                        delay(2_400L)
                        val stillCalibrating = synchronized(dataLock) {
                            latestStatusPacket?.state == GloveCalibrationState.CALIBRATING
                        }
                        if (stillCalibrating) {
                            readStatusOnce()
                        }
                    }
                }
            }
        }
        return result
    }

    @SuppressLint("MissingPermission")
    private suspend fun writeControlCommand(payload: ByteArray): Result<Unit> {
        if (!hasConnectPermission()) {
            return Result.failure(IllegalStateException("Bluetooth permission needed"))
        }
        val gatt = activeGatt
        val control = controlCharacteristic
        if (gatt == null || control == null) {
            return Result.failure(IllegalStateException("${side.displayName} is not connected"))
        }

        return gattOpMutex.withLock {
            try {
                val deferred = CompletableDeferred<Int>()
                pendingCharacteristicWrite = deferred
                val initiated = writeCharacteristicCompat(
                    gatt = gatt,
                    characteristic = control,
                    value = payload,
                    writeType = BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
                )
                if (!initiated) {
                    pendingCharacteristicWrite = null
                    return@withLock Result.failure(IllegalStateException("Failed to send command"))
                }
                val status = withTimeout(3_000L) { deferred.await() }
                if (status == BluetoothGatt.GATT_SUCCESS) {
                    Result.success(Unit)
                } else {
                    Result.failure(IllegalStateException("Glove rejected command (status $status)"))
                }
            } catch (e: Exception) {
                pendingCharacteristicWrite = null
                Result.failure(e)
            }
        }
    }

    @SuppressLint("MissingPermission")
    private suspend fun readStatusOnce() {
        val gatt = activeGatt ?: return
        val statusChar = gatt.getService(GloveUuids.SERVICE_UUID)
            ?.getCharacteristic(GloveUuids.STATUS_CHAR_UUID) ?: return
        if (!hasConnectPermission()) return

        gattOpMutex.withLock {
            try {
                val deferred = CompletableDeferred<Pair<Int, ByteArray?>>()
                pendingCharacteristicRead = deferred
                if (!gatt.readCharacteristic(statusChar)) {
                    pendingCharacteristicRead = null
                    return@withLock
                }
                val (status, bytes) = withTimeout(3_000L) { deferred.await() }
                if (status == BluetoothGatt.GATT_SUCCESS && bytes != null) {
                    handleStatusPayload(bytes)
                }
            } catch (_: Exception) {
                pendingCharacteristicRead = null
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun openGattConnection(adapter: BluetoothAdapter, address: String) {
        try {
            activeGatt?.close()
        } catch (_: Exception) {
        }
        activeGatt = null
        controlCharacteristic = null

        val device: BluetoothDevice = try {
            adapter.getRemoteDevice(address)
        } catch (e: IllegalArgumentException) {
            setErrorState("Invalid glove address")
            return
        }

        if (!hasConnectPermission()) {
            setErrorState("Bluetooth permission needed")
            return
        }

        try {
            activeGatt = device.connectGatt(
                context,
                false,
                gattCallback,
                BluetoothDevice.TRANSPORT_LE
            )
            if (activeGatt == null) {
                scheduleReconnect("Could not open BLE connection")
            } else {
                connectTimeoutJob?.cancel()
                connectTimeoutJob = scope.launch {
                    delay(10_000L)
                    if (!userDisconnected &&
                        synchronized(dataLock) { currentConnectionState is GloveConnectionState.Connecting }
                    ) {
                        try {
                            if (hasConnectPermission()) {
                                activeGatt?.disconnect()
                                activeGatt?.close()
                            }
                        } catch (_: Exception) {
                        }
                        activeGatt = null
                        scheduleReconnect("Glove not found nearby")
                    }
                }
            }
        } catch (e: SecurityException) {
            setErrorState("Bluetooth permission denied")
        }
    }

    @SuppressLint("MissingPermission")
    private val gattCallback = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
            connectTimeoutJob?.cancel()
            if (newState == BluetoothProfile.STATE_CONNECTED && status == BluetoothGatt.GATT_SUCCESS) {
                synchronized(dataLock) {
                    if (targetName.isNullOrBlank()) {
                        targetName = try {
                            gatt.device.name
                        } catch (_: SecurityException) {
                            null
                        }
                    }
                    currentConnectionState = GloveConnectionState.Connecting
                }
                emitSnapshot()
                startConnectHandshake(gatt)
            } else {
                handshakeJob?.cancel()
                cancelPendingGattOps("Connection closed ($status)")
                try {
                    gatt.close()
                } catch (_: Exception) {
                }
                if (activeGatt === gatt) {
                    activeGatt = null
                    controlCharacteristic = null
                }

                if (userDisconnected) {
                    synchronized(dataLock) {
                        currentConnectionState = GloveConnectionState.Disconnected
                    }
                    emitSnapshot()
                } else {
                    val reason = if (status == 133) {
                        "Glove did not respond"
                    } else {
                        "Disconnected (code $status)"
                    }
                    scheduleReconnect(reason)
                }
            }
        }

        override fun onMtuChanged(gatt: BluetoothGatt, mtu: Int, status: Int) {
            pendingMtu?.complete(mtu)
            pendingMtu = null
        }

        override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
            pendingServices?.complete(status)
            pendingServices = null
        }

        override fun onDescriptorWrite(
            gatt: BluetoothGatt,
            descriptor: BluetoothGattDescriptor,
            status: Int
        ) {
            pendingDescriptorWrite?.complete(status)
            pendingDescriptorWrite = null
        }

        @Deprecated("Deprecated in API 33")
        override fun onCharacteristicRead(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            status: Int
        ) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                @Suppress("DEPRECATION")
                val value = characteristic.value
                pendingCharacteristicRead?.complete(status to value)
                pendingCharacteristicRead = null
            }
        }

        override fun onCharacteristicRead(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            value: ByteArray,
            status: Int
        ) {
            pendingCharacteristicRead?.complete(status to value)
            pendingCharacteristicRead = null
        }

        override fun onCharacteristicWrite(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            status: Int
        ) {
            pendingCharacteristicWrite?.complete(status)
            pendingCharacteristicWrite = null
        }

        @Deprecated("Deprecated in API 33")
        override fun onCharacteristicChanged(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic
        ) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                @Suppress("DEPRECATION")
                val bytes = characteristic.value ?: return
                handleIncomingCharacteristic(characteristic.uuid, bytes)
            }
        }

        override fun onCharacteristicChanged(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            value: ByteArray
        ) {
            handleIncomingCharacteristic(characteristic.uuid, value)
        }
    }

    @SuppressLint("MissingPermission")
    private fun startConnectHandshake(gatt: BluetoothGatt) {
        handshakeJob?.cancel()
        handshakeJob = scope.launch {
            val result = gattOpMutex.withLock {
                runCatching {
                    if (!hasConnectPermission()) error("Bluetooth permission needed")

                    // 1. Mandatory MTU 247 request immediately after connect
                    val mtuDeferred = CompletableDeferred<Int>()
                    pendingMtu = mtuDeferred
                    if (gatt.requestMtu(GloveUuids.REQUIRED_MTU)) {
                        val negotiatedMtu = withTimeout(3_000L) { mtuDeferred.await() }
                        if (negotiatedMtu < GloveUuids.DATA_PACKET_BYTES + 3) {
                            error("MTU too small ($negotiatedMtu)")
                        }
                    } else {
                        pendingMtu = null
                        error("Failed to request MTU 247")
                    }

                    // 2. Discover GATT services
                    val svcDeferred = CompletableDeferred<Int>()
                    pendingServices = svcDeferred
                    if (!gatt.discoverServices()) {
                        pendingServices = null
                        error("Service discovery failed to start")
                    }
                    val svcStatus = withTimeout(5_000L) { svcDeferred.await() }
                    if (svcStatus != BluetoothGatt.GATT_SUCCESS) {
                        error("Service discovery failed ($svcStatus)")
                    }

                    val service = gatt.getService(GloveUuids.SERVICE_UUID)
                        ?: error("SignVocal glove service not found")
                    val dataChar = service.getCharacteristic(GloveUuids.DATA_CHAR_UUID)
                        ?: error("DATA characteristic missing")
                    val statusChar = service.getCharacteristic(GloveUuids.STATUS_CHAR_UUID)
                        ?: error("STATUS characteristic missing")
                    val ctrlChar = service.getCharacteristic(GloveUuids.CONTROL_CHAR_UUID)
                        ?: error("CONTROL characteristic missing")
                    controlCharacteristic = ctrlChar

                    // 3. Subscribe to DATA and STATUS notifications
                    enableNotifications(gatt, dataChar)
                    enableNotifications(gatt, statusChar)

                    // 4. Read STATUS once
                    val readDeferred = CompletableDeferred<Pair<Int, ByteArray?>>()
                    pendingCharacteristicRead = readDeferred
                    if (!gatt.readCharacteristic(statusChar)) {
                        pendingCharacteristicRead = null
                        error("Failed to read STATUS")
                    }
                    val (readStatus, statusBytes) = withTimeout(3_000L) { readDeferred.await() }
                    if (readStatus == BluetoothGatt.GATT_SUCCESS && statusBytes != null) {
                        handleStatusPayload(statusBytes)
                    }

                    // 5. Send command 0x06 <hz> after EVERY connect
                    val rateHz = streamRateProvider()
                    val writeDeferred = CompletableDeferred<Int>()
                    pendingCharacteristicWrite = writeDeferred
                    val wrote = writeCharacteristicCompat(
                        gatt = gatt,
                        characteristic = ctrlChar,
                        value = GloveUuids.buildSetRateCommand(rateHz),
                        writeType = BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
                    )
                    if (!wrote) {
                        pendingCharacteristicWrite = null
                        error("Failed to set stream rate")
                    }
                    val writeStatus = withTimeout(3_000L) { writeDeferred.await() }
                    if (writeStatus != BluetoothGatt.GATT_SUCCESS) {
                        error("Stream rate rejected ($writeStatus)")
                    }
                }
            }

            if (result.isSuccess) {
                val nowElapsed = SystemClock.elapsedRealtime()
                synchronized(dataLock) {
                    connectedElapsedMs = nowElapsed
                    currentConnectionState = GloveConnectionState.Connected
                }
                emitSnapshot()
                onMessage("${side.displayName} connected")
            } else {
                val reason = result.exceptionOrNull()?.message ?: "Handshake failed"
                try {
                    if (hasConnectPermission()) {
                        gatt.disconnect()
                        gatt.close()
                    }
                } catch (_: Exception) {
                }
                if (!userDisconnected) {
                    scheduleReconnect(reason)
                }
            }
        }
    }

    @SuppressLint("MissingPermission")
    private suspend fun enableNotifications(
        gatt: BluetoothGatt,
        characteristic: BluetoothGattCharacteristic
    ) {
        if (!gatt.setCharacteristicNotification(characteristic, true)) {
            error("Failed to enable notification for ${characteristic.uuid}")
        }
        val cccd = characteristic.getDescriptor(GloveUuids.CCCD_UUID)
            ?: error("Notification descriptor missing for ${characteristic.uuid}")

        val deferred = CompletableDeferred<Int>()
        pendingDescriptorWrite = deferred
        val ok = writeDescriptorCompat(gatt, cccd, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE)
        if (!ok) {
            pendingDescriptorWrite = null
            error("Failed to write CCCD for ${characteristic.uuid}")
        }
        val status = withTimeout(3_000L) { deferred.await() }
        if (status != BluetoothGatt.GATT_SUCCESS) {
            error("CCCD write failed ($status)")
        }
    }

    @SuppressLint("MissingPermission")
    private fun writeDescriptorCompat(
        gatt: BluetoothGatt,
        descriptor: BluetoothGattDescriptor,
        value: ByteArray
    ): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            gatt.writeDescriptor(descriptor, value) == BluetoothStatusCodes.SUCCESS
        } else {
            @Suppress("DEPRECATION")
            descriptor.value = value
            @Suppress("DEPRECATION")
            gatt.writeDescriptor(descriptor)
        }
    }

    @SuppressLint("MissingPermission")
    private fun writeCharacteristicCompat(
        gatt: BluetoothGatt,
        characteristic: BluetoothGattCharacteristic,
        value: ByteArray,
        writeType: Int
    ): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            gatt.writeCharacteristic(characteristic, value, writeType) == BluetoothStatusCodes.SUCCESS
        } else {
            characteristic.writeType = writeType
            @Suppress("DEPRECATION")
            characteristic.value = value
            @Suppress("DEPRECATION")
            gatt.writeCharacteristic(characteristic)
        }
    }

    private fun handleIncomingCharacteristic(uuid: UUID, bytes: ByteArray) {
        when (uuid) {
            GloveUuids.DATA_CHAR_UUID -> handleDataPayload(bytes)
            GloveUuids.STATUS_CHAR_UUID -> handleStatusPayload(bytes)
        }
    }

    private fun handleDataPayload(bytes: ByteArray) {
        val arrivalUs = SystemClock.elapsedRealtimeNanos() / 1000L
        val elapsedMs = SystemClock.elapsedRealtime()
        val raw = BinaryPacketParser.parseDataPacket(bytes) ?: return

        synchronized(dataLock) {
            val unwrap = unwrapper.process(raw.rawSeq, raw.rawTimestampMs)
            val alignedMs = aligner.align(arrivalUs, unwrap.unwrappedTimestampMs)
            val rawModeActive = latestStatusPacket?.isRawMode ?: false

            val packet = GloveDataPacket(
                side = side,
                rawSeq = raw.rawSeq,
                unwrappedSeq = unwrap.unwrappedSeq,
                rawTimestampMs = raw.rawTimestampMs,
                unwrappedTimestampMs = unwrap.unwrappedTimestampMs,
                phoneArrivalUs = arrivalUs,
                alignedPhoneTimeMs = alignedMs,
                flex = raw.flex,
                pitchDeg = raw.pitchDeg,
                rollDeg = raw.rollDeg,
                axG = raw.axG,
                ayG = raw.ayG,
                azG = raw.azG,
                gxDps = raw.gxDps,
                gyDps = raw.gyDps,
                gzDps = raw.gzDps,
                isRawMode = rawModeActive
            )

            latestDataPacket = packet
            _dataPackets.tryEmit(packet)
            packetsReceived = unwrap.totalReceivedPackets
            packetsLost = unwrap.totalLostPackets
            lastDataElapsedMs = elapsedMs
            currentConnectionState = GloveConnectionState.Streaming

            recentArrivalMs.addLast(elapsedMs)
            val rateCutoff = elapsedMs - 2_000L
            while (recentArrivalMs.isNotEmpty() && recentArrivalMs.first() < rateCutoff) {
                recentArrivalMs.removeFirst()
            }

            chartHistory.addLast(
                ChartSample(
                    timeMs = alignedMs,
                    pitchDeg = raw.pitchDeg,
                    rollDeg = raw.rollDeg,
                    axG = raw.axG,
                    ayG = raw.ayG,
                    azG = raw.azG,
                    gxDps = raw.gxDps,
                    gyDps = raw.gyDps,
                    gzDps = raw.gzDps
                )
            )
            val chartCutoff = alignedMs - 5_000.0
            while (chartHistory.size > 1 && (chartHistory.first().timeMs < chartCutoff || chartHistory.size > 550)) {
                chartHistory.removeFirst()
            }
        }
    }

    private fun handleStatusPayload(bytes: ByteArray) {
        val arrivalUs = SystemClock.elapsedRealtimeNanos() / 1000L
        val status = BinaryPacketParser.parseStatusPacket(bytes, arrivalUs) ?: return

        synchronized(dataLock) {
            latestStatusPacket = status
            val expectedLeft = (side == GloveSide.LEFT)
            mismatchWarning = if (status.isLeftGlove != expectedLeft) {
                val reported = if (status.isLeftGlove) "Left" else "Right"
                "Connected glove reports $reported hand in status flags"
            } else {
                null
            }
        }
    }

    private fun scheduleReconnect(reason: String) {
        if (userDisconnected) return
        val address = synchronized(dataLock) { targetAddress } ?: run {
            setErrorState(reason)
            return
        }

        reconnectJob?.cancel()
        reconnectJob = scope.launch {
            var attempt = 0
            while (isActive && !userDisconnected) {
                val delayMs = min(10_000L, 1_000L shl min(attempt, 4))
                attempt += 1
                synchronized(dataLock) {
                    resetTelemetryLocked()
                    currentConnectionState = GloveConnectionState.Reconnecting(
                        attempt = attempt,
                        nextRetryMs = delayMs
                    )
                }
                emitSnapshot()
                delay(delayMs)

                if (userDisconnected) break
                val adapter = bluetoothAdapterProvider()
                if (adapter != null && adapter.isEnabled && hasConnectPermission()) {
                    synchronized(dataLock) {
                        currentConnectionState = GloveConnectionState.Connecting
                    }
                    emitSnapshot()
                    openGattConnection(adapter, address)
                    return@launch
                }
            }
        }
    }

    private fun setErrorState(reason: String) {
        synchronized(dataLock) {
            currentConnectionState = GloveConnectionState.Error(reason)
        }
        emitSnapshot()
    }

    private fun cancelPendingGattOps(reason: String) {
        val err = IllegalStateException(reason)
        pendingMtu?.completeExceptionally(err)
        pendingMtu = null
        pendingServices?.completeExceptionally(err)
        pendingServices = null
        pendingDescriptorWrite?.completeExceptionally(err)
        pendingDescriptorWrite = null
        pendingCharacteristicRead?.completeExceptionally(err)
        pendingCharacteristicRead = null
        pendingCharacteristicWrite?.completeExceptionally(err)
        pendingCharacteristicWrite = null
    }

    private fun resetTelemetryLocked() {
        unwrapper.reset()
        aligner.reset()
        connectedElapsedMs = 0L
        lastDataElapsedMs = 0L
        latestDataPacket = null
        latestStatusPacket = null
        packetsReceived = 0L
        packetsLost = 0L
        mismatchWarning = null
        recentArrivalMs.clear()
        chartHistory.clear()
    }

    private fun emitSnapshot() {
        val nowElapsed = SystemClock.elapsedRealtime()
        val snapshot = synchronized(dataLock) {
            val connectedOrStreaming = currentConnectionState is GloveConnectionState.Connected ||
                currentConnectionState is GloveConnectionState.Streaming

            val ageMs: Long? = when {
                !connectedOrStreaming -> null
                lastDataElapsedMs > 0L -> (nowElapsed - lastDataElapsedMs).coerceAtLeast(0L)
                connectedElapsedMs > 0L -> (nowElapsed - connectedElapsedMs).coerceAtLeast(0L)
                else -> null
            }

            val stalled = connectedOrStreaming && ageMs != null && ageMs > GloveUuids.STALLED_THRESHOLD_MS

            val rateCutoff = nowElapsed - 2_000L
            while (recentArrivalMs.isNotEmpty() && recentArrivalMs.first() < rateCutoff) {
                recentArrivalMs.removeFirst()
            }

            val rateHz: Double? = when {
                !connectedOrStreaming || stalled -> null
                recentArrivalMs.size >= 2 -> {
                    val spanMs = (recentArrivalMs.last() - recentArrivalMs.first()).coerceAtLeast(1L)
                    if (spanMs >= 200L) {
                        (recentArrivalMs.size - 1) * 1000.0 / spanMs.toDouble()
                    } else {
                        null
                    }
                }
                else -> null
            }

            val totalExpected = packetsReceived + packetsLost
            val lossPct: Double? = if (connectedOrStreaming && totalExpected > 0L) {
                (packetsLost.toDouble() * 100.0) / totalExpected.toDouble()
            } else {
                null
            }

            GloveSessionState(
                side = side,
                connectionState = currentConnectionState,
                isStalled = stalled,
                deviceName = targetName,
                deviceAddress = targetAddress,
                lastRssi = lastRssi,
                packetRateHz = rateHz,
                packetsReceived = packetsReceived,
                packetsLost = packetsLost,
                lossPercent = lossPct,
                lastPacketAgeMs = ageMs,
                latestData = latestDataPacket,
                latestStatus = latestStatusPacket,
                chartHistory = chartHistory.toList(),
                slotMismatchWarning = mismatchWarning
            )
        }
        _state.value = snapshot
    }
}
