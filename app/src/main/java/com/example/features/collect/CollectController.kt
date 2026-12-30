package com.example.features.collect

import android.os.SystemClock
import com.example.core.ble.BleRepository
import com.example.core.data.DatasetRepository
import com.example.core.data.HandsSelection
import com.example.core.models.GloveDataPacket
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class CollectController(
    private val scope: CoroutineScope,
    private val bleRepository: BleRepository,
    private val datasetRepository: DatasetRepository,
    private val onMessage: (String) -> Unit
) {
    private val _state = MutableStateFlow(CollectUiState())
    val state: StateFlow<CollectUiState> = _state.asStateFlow()

    private var sessionJob: Job? = null
    private var manualStopSignal: CompletableDeferred<Unit>? = null
    private var gestureCountJob: Job? = null

    init {
        scope.launch {
            bleRepository.streamRateHz.collect { hz ->
                _state.update { current ->
                    if (current.isActiveSession) current else current.copy(samplingHz = hz)
                }
            }
        }
        observeGestureCount()
    }

    @Suppress("OPT_IN_USAGE")
    private fun observeGestureCount() {
        gestureCountJob?.cancel()
        gestureCountJob = scope.launch {
            _state
                .map { it.gestureName.trim() }
                .flatMapLatest { clean ->
                    if (clean.isEmpty()) flowOf(0) else datasetRepository.observeRecordingCount(clean)
                }
                .collect { count ->
                    _state.update { it.copy(savedCountForGesture = count) }
                }
        }
    }

    fun updateGestureName(name: String) {
        if (_state.value.isActiveSession) return
        _state.update { it.copy(gestureName = name) }
    }

    fun updateDurationSeconds(seconds: Int?) {
        if (_state.value.isActiveSession) return
        _state.update { it.copy(durationSeconds = seconds) }
    }

    fun updateRepetitions(reps: Int) {
        if (_state.value.isActiveSession) return
        _state.update { it.copy(repetitions = reps.coerceIn(1, 50)) }
    }

    fun updateSamplingHz(hz: Int) {
        if (_state.value.isActiveSession) return
        _state.update { it.copy(samplingHz = hz) }
        bleRepository.setStreamRateHz(hz)
    }

    fun updateHandsSelection(selection: HandsSelection) {
        if (_state.value.isActiveSession) return
        _state.update { it.copy(handsSelection = selection) }
    }

    fun startSession(startingRep: Int = 1) {
        if (_state.value.isActiveSession) return
        val snapshot = _state.value
        val preflight = RecordingValidator.validateStart(
            gestureName = snapshot.gestureName,
            handsSelection = snapshot.handsSelection,
            leftGlove = bleRepository.leftState.value,
            rightGlove = bleRepository.rightState.value
        )
        if (preflight is RecordingPreflightResult.Blocked) {
            onMessage(preflight.reason)
            return
        }

        sessionJob = scope.launch {
            runCatching {
                if (bleRepository.streamRateHz.value != snapshot.samplingHz) {
                    bleRepository.applyStreamRateHz(snapshot.samplingHz)
                }

                val cleanLabel = snapshot.gestureName.trim()
                for (rep in startingRep..snapshot.repetitions) {
                    if (!isActive) break

                    // 1. 3-second countdown
                    for (sec in 3 downTo 1) {
                        if (!isActive) return@runCatching
                        if (!verifyStillValid(cleanLabel, snapshot.handsSelection)) return@runCatching
                        _state.update {
                            it.copy(
                                phase = RecordingPhase.COUNTDOWN,
                                currentRepetition = rep,
                                countdownSecondsLeft = sec,
                                recordingElapsedMs = 0L,
                                liveLeftPacketCount = 0,
                                liveRightPacketCount = 0
                            )
                        }
                        delay(1_000L)
                    }

                    // 2. Record real packets into RAM buffers
                    val leftBuffer = ArrayList<GloveDataPacket>(512)
                    val rightBuffer = ArrayList<GloveDataPacket>(512)
                    val bufferLock = Any()

                    val needLeft = snapshot.handsSelection == HandsSelection.BOTH ||
                        snapshot.handsSelection == HandsSelection.LEFT_ONLY
                    val needRight = snapshot.handsSelection == HandsSelection.BOTH ||
                        snapshot.handsSelection == HandsSelection.RIGHT_ONLY

                    val stopDeferred = CompletableDeferred<Unit>()
                    manualStopSignal = stopDeferred

                    val startElapsedMs = SystemClock.elapsedRealtime()
                    _state.update {
                        it.copy(
                            phase = RecordingPhase.RECORDING,
                            countdownSecondsLeft = 0,
                            recordingElapsedMs = 0L,
                            liveLeftPacketCount = 0,
                            liveRightPacketCount = 0
                        )
                    }

                    val leftJob = if (needLeft) {
                        launch(Dispatchers.Default) {
                            bleRepository.leftPackets.collect { pkt ->
                                synchronized(bufferLock) { leftBuffer.add(pkt) }
                            }
                        }
                    } else null

                    val rightJob = if (needRight) {
                        launch(Dispatchers.Default) {
                            bleRepository.rightPackets.collect { pkt ->
                                synchronized(bufferLock) { rightBuffer.add(pkt) }
                            }
                        }
                    } else null

                    val targetDurationMs = snapshot.durationSeconds?.times(1000L)
                        ?: RecordingValidator.MAX_MANUAL_DURATION_MS

                    while (isActive && !stopDeferred.isCompleted) {
                        val elapsed = SystemClock.elapsedRealtime() - startElapsedMs
                        val (lCount, rCount) = synchronized(bufferLock) {
                            leftBuffer.size to rightBuffer.size
                        }
                        _state.update {
                            it.copy(
                                recordingElapsedMs = elapsed,
                                liveLeftPacketCount = lCount,
                                liveRightPacketCount = rCount
                            )
                        }
                        if (!verifyStillValid(cleanLabel, snapshot.handsSelection)) {
                            leftJob?.cancel()
                            rightJob?.cancel()
                            return@runCatching
                        }
                        if (elapsed >= targetDurationMs) {
                            break
                        }
                        delay(50L)
                    }

                    leftJob?.cancel()
                    rightJob?.cancel()
                    manualStopSignal = null

                    val actualDurationMs = (SystemClock.elapsedRealtime() - startElapsedMs).coerceAtLeast(1L)
                    val (finalLeft, finalRight) = synchronized(bufferLock) {
                        leftBuffer.toList() to rightBuffer.toList()
                    }

                    // 3. Batch-write RAM buffer to Room DB
                    _state.update { it.copy(phase = RecordingPhase.SAVING) }
                    val leftCalFlags = if (needLeft) {
                        bleRepository.leftState.value.latestStatus?.flagsByte
                    } else null
                    val rightCalFlags = if (needRight) {
                        bleRepository.rightState.value.latestStatus?.flagsByte
                    } else null

                    val saved = datasetRepository.saveRecording(
                        label = cleanLabel,
                        repetitionIndex = rep,
                        samplingHz = snapshot.samplingHz,
                        durationMs = actualDurationMs,
                        handsSelection = snapshot.handsSelection,
                        leftCalibrationFlags = leftCalFlags,
                        rightCalibrationFlags = rightCalFlags,
                        leftSamples = finalLeft,
                        rightSamples = finalRight
                    )

                    _state.update { it.copy(lastSavedSummary = saved) }

                    if (rep < snapshot.repetitions) {
                        delay(600L)
                    } else {
                        onMessage("Saved ${snapshot.repetitions} repetitions for '$cleanLabel'.")
                    }
                }
            }.onFailure { err ->
                onMessage(err.message ?: "Recording failed.")
            }

            manualStopSignal = null
            _state.update {
                it.copy(
                    phase = RecordingPhase.IDLE,
                    countdownSecondsLeft = 0,
                    recordingElapsedMs = 0L
                )
            }
        }
    }

    fun stopManualRecording() {
        manualStopSignal?.complete(Unit)
    }

    fun cancelSession() {
        sessionJob?.cancel()
        sessionJob = null
        manualStopSignal?.cancel()
        manualStopSignal = null
        _state.update {
            it.copy(
                phase = RecordingPhase.IDLE,
                countdownSecondsLeft = 0,
                recordingElapsedMs = 0L,
                liveLeftPacketCount = 0,
                liveRightPacketCount = 0
            )
        }
        onMessage("Recording cancelled.")
    }

    fun repeatLast() {
        val last = _state.value.lastSavedSummary ?: return
        sessionJob?.cancel()
        sessionJob = null
        manualStopSignal?.cancel()
        manualStopSignal = null

        scope.launch {
            datasetRepository.deleteRecording(last.recordingId)
            _state.update {
                it.copy(
                    phase = RecordingPhase.IDLE,
                    lastSavedSummary = null
                )
            }
            startSession(startingRep = last.repetitionIndex)
        }
    }

    private fun verifyStillValid(label: String, hands: HandsSelection): Boolean {
        val check = RecordingValidator.validateStart(
            gestureName = label,
            handsSelection = hands,
            leftGlove = bleRepository.leftState.value,
            rightGlove = bleRepository.rightState.value
        )
        if (check is RecordingPreflightResult.Blocked) {
            onMessage("Recording stopped: ${check.reason}")
            return false
        }
        return true
    }
}
