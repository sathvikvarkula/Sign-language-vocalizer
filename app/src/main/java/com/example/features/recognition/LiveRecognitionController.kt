package com.example.features.recognition

import android.net.Uri
import android.os.SystemClock
import com.example.core.ble.BleRepository
import com.example.core.ble.GloveUuids
import com.example.core.models.GloveDataPacket
import com.example.core.models.GloveSessionState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class LiveRecognitionController(
    private val scope: CoroutineScope,
    private val bleRepository: BleRepository,
    private val modelStorage: ModelStorageManager,
    private val classifier: TfliteGestureClassifier,
    private val ttsSpeaker: GloveTtsSpeaker,
    private val onMessage: (String) -> Unit
) {
    private val _state = MutableStateFlow(LiveUiState())
    val state: StateFlow<LiveUiState> = _state.asStateFlow()

    private var listenJob: Job? = null

    private var confidenceThreshold: Float = 0.80f
    private var ttsEnabled: Boolean = true
    private var ttsCooldownMs: Long = 2_500L

    private val outputGate = GestureOutputGate()
    private var nextHistoryId: Long = 1L

    init {
        ttsSpeaker.initialize()
        scope.launch {
            ttsSpeaker.isReady.collect { ready ->
                _state.update { it.copy(ttsReady = ready) }
            }
        }
        scope.launch {
            ttsSpeaker.errorText.collect { err ->
                _state.update { it.copy(ttsError = err) }
            }
        }
        scope.launch {
            val loaded = modelStorage.loadStoredState(classifier)
            _state.update { it.copy(modelState = loaded) }
        }
    }

    fun updateRecognitionPreferences(
        threshold: Float,
        ttsOn: Boolean,
        speechRate: Float,
        cooldownMs: Long
    ) {
        confidenceThreshold = threshold.coerceIn(0.50f, 0.95f)
        ttsEnabled = ttsOn
        ttsCooldownMs = cooldownMs.coerceIn(500L, 10_000L)
        ttsSpeaker.setSpeechRate(speechRate)
        if (!ttsOn) {
            ttsSpeaker.stop()
        }
    }

    fun importTfliteUri(uri: Uri) {
        if (_state.value.isListening) stopListening()
        scope.launch {
            modelStorage.importTfliteUri(uri, classifier)
                .onSuccess { newState ->
                    _state.update { it.copy(modelState = newState) }
                    onMessage(
                        if (newState.isReady) "Model loaded and ready."
                        else newState.statusNote ?: "Model file saved."
                    )
                }
                .onFailure { err ->
                    onMessage(err.message ?: "Could not import .tflite file.")
                }
        }
    }

    fun importMetaUri(uri: Uri) {
        if (_state.value.isListening) stopListening()
        scope.launch {
            modelStorage.importMetaUri(uri, classifier)
                .onSuccess { newState ->
                    _state.update { it.copy(modelState = newState) }
                    onMessage(
                        if (newState.isReady) "Model loaded and ready."
                        else newState.statusNote ?: "Metadata file saved."
                    )
                }
                .onFailure { err ->
                    onMessage(err.message ?: "Could not import model_meta.json.")
                }
        }
    }

    fun removeModel() {
        stopListening()
        scope.launch {
            val cleared = modelStorage.clearModel(classifier)
            outputGate.reset()
            _state.update {
                it.copy(
                    modelState = cleared,
                    predictionLabel = null,
                    predictionConfidence = null,
                    isUnknown = false,
                    topProbabilities = emptyList(),
                    statusMessage = null
                )
            }
            onMessage("Imported model removed.")
        }
    }

    fun toggleListening() {
        if (_state.value.isListening) {
            stopListening()
        } else {
            startListening()
        }
    }

    fun startListening() {
        if (_state.value.isListening) return
        val modelState = _state.value.modelState
        val meta = modelState.meta
        if (!modelState.isReady || meta == null || !classifier.isLoaded) {
            onMessage("Import both model.tflite and model_meta.json first.")
            return
        }

        val blocker = validateGlovesForMeta(
            meta = meta,
            left = bleRepository.leftState.value,
            right = bleRepository.rightState.value
        )
        if (blocker != null) {
            onMessage(blocker)
            return
        }

        outputGate.reset()

        listenJob = scope.launch {
            if (meta.samplingHz in GloveUuids.ALLOWED_STREAM_RATES_HZ &&
                bleRepository.streamRateHz.value != meta.samplingHz
            ) {
                bleRepository.applyStreamRateHz(meta.samplingHz)
            }

            val maxBufferSize = (meta.windowLength * 3).coerceAtLeast(150)
            val leftBuffer = ArrayDeque<GloveDataPacket>(maxBufferSize)
            val rightBuffer = ArrayDeque<GloveDataPacket>(maxBufferSize)
            val bufferLock = Any()

            _state.update {
                it.copy(
                    isListening = true,
                    predictionLabel = null,
                    predictionConfidence = null,
                    isUnknown = false,
                    topProbabilities = emptyList(),
                    statusMessage = "Collecting ${meta.windowLength} frames..."
                )
            }

            val leftJob = launch(Dispatchers.Default) {
                bleRepository.leftPackets.collect { pkt ->
                    synchronized(bufferLock) {
                        if (leftBuffer.size >= maxBufferSize) leftBuffer.removeFirst()
                        leftBuffer.addLast(pkt)
                    }
                }
            }
            val rightJob = launch(Dispatchers.Default) {
                bleRepository.rightPackets.collect { pkt ->
                    synchronized(bufferLock) {
                        if (rightBuffer.size >= maxBufferSize) rightBuffer.removeFirst()
                        rightBuffer.addLast(pkt)
                    }
                }
            }

            try {
                while (isActive) {
                    val liveBlocker = validateGlovesForMeta(
                        meta = meta,
                        left = bleRepository.leftState.value,
                        right = bleRepository.rightState.value
                    )
                    if (liveBlocker != null) {
                        _state.update { it.copy(statusMessage = liveBlocker) }
                        onMessage(liveBlocker)
                        break
                    }

                    val (leftSnap, rightSnap) = synchronized(bufferLock) {
                        leftBuffer.toList() to rightBuffer.toList()
                    }

                    if (!FeatureWindowPreprocessor.hasEnoughData(meta, leftSnap, rightSnap)) {
                        _state.update {
                            it.copy(
                                statusMessage = "Warming up buffer (${leftSnap.size}/${meta.windowLength} frames)..."
                            )
                        }
                    } else {
                        val result = classifier.classifyAligned(
                            leftPackets = leftSnap,
                            rightPackets = rightSnap,
                            thresholdOverride = confidenceThreshold
                        )
                        handleClassificationResult(result)
                    }

                    delay(150L)
                }
            } finally {
                leftJob.cancel()
                rightJob.cancel()
                _state.update {
                    it.copy(
                        isListening = false,
                        statusMessage = null
                    )
                }
            }
        }
    }

    fun stopListening() {
        listenJob?.cancel()
        listenJob = null
        ttsSpeaker.stop()
        outputGate.reset()
        _state.update {
            it.copy(
                isListening = false,
                statusMessage = null
            )
        }
    }

    fun speakLastAgain() {
        val label = _state.value.lastSpokenLabel ?: _state.value.predictionLabel?.takeUnless { _state.value.isUnknown }
        if (label != null) {
            ttsSpeaker.speak(label)
        }
    }

    fun clearHistory() {
        _state.update { it.copy(spokenHistory = emptyList(), lastSpokenLabel = null) }
    }

    fun release() {
        stopListening()
        classifier.close()
        ttsSpeaker.release()
    }

    private fun handleClassificationResult(result: ClassificationResult) {
        if (result.isUnknown) {
            outputGate.onUnknown()
            _state.update {
                it.copy(
                    predictionLabel = "Unknown",
                    predictionConfidence = result.confidence,
                    isUnknown = true,
                    topProbabilities = result.topProbabilities,
                    statusMessage = "Hold a trained gesture clearly"
                )
            }
            return
        }

        val nowMs = SystemClock.elapsedRealtime()
        val shouldTriggerEvent = outputGate.onPrediction(
            label = result.label,
            nowMs = nowMs,
            repeatCooldownMs = ttsCooldownMs
        )

        var newHistory = _state.value.spokenHistory
        var updatedLastSpoken = _state.value.lastSpokenLabel

        if (shouldTriggerEvent) {
            updatedLastSpoken = result.label
            if (ttsEnabled) {
                ttsSpeaker.speak(result.label)
            }
            val item = SpokenHistoryItem(
                id = nextHistoryId++,
                label = result.label,
                confidence = result.confidence,
                timestampMs = System.currentTimeMillis()
            )
            newHistory = (listOf(item) + newHistory).take(20)
        }

        _state.update {
            it.copy(
                predictionLabel = result.label,
                predictionConfidence = result.confidence,
                isUnknown = false,
                topProbabilities = result.topProbabilities,
                spokenHistory = newHistory,
                lastSpokenLabel = updatedLastSpoken,
                statusMessage = null
            )
        }
    }

    companion object {
        fun validateGlovesForMeta(
            meta: ModelMeta,
            left: GloveSessionState,
            right: GloveSessionState
        ): String? {
            val needLeft = meta.handsMode.equals("both", ignoreCase = true) ||
                meta.handsMode.equals("left", ignoreCase = true)
            val needRight = meta.handsMode.equals("both", ignoreCase = true) ||
                meta.handsMode.equals("right", ignoreCase = true)

            if (needLeft && (!left.isConnectedOrStreaming || left.isStalled)) {
                return "Left glove must be streaming for this model."
            }
            if (needRight && (!right.isConnectedOrStreaming || right.isStalled)) {
                return "Right glove must be streaming for this model."
            }
            val leftRaw = needLeft && (left.latestStatus?.isRawMode == true || left.latestData?.isRawMode == true)
            val rightRaw = needRight && (right.latestStatus?.isRawMode == true || right.latestData?.isRawMode == true)
            if (leftRaw || rightRaw) {
                return "Turn off raw mode in Monitor before live recognition."
            }
            return null
        }
    }
}

/**
 * Controls when live recognition emits a new text + speech event:
 * - Requires [requiredStableWindows] consecutive matching predictions to reject flicker.
 * - Switching to a different gesture emits immediately (even inside the repeat cooldown).
 * - Holding the same gesture suppresses repeats until [repeatCooldownMs] elapses.
 */
class GestureOutputGate(
    private val requiredStableWindows: Int = 2
) {
    private var consecutiveLabel: String? = null
    private var consecutiveCount: Int = 0
    private var lastTriggeredLabel: String? = null
    private var lastTriggeredAtMs: Long = 0L

    fun onUnknown() {
        consecutiveLabel = null
        consecutiveCount = 0
    }

    fun onPrediction(
        label: String,
        nowMs: Long,
        repeatCooldownMs: Long
    ): Boolean {
        if (consecutiveLabel == label) {
            consecutiveCount++
        } else {
            consecutiveLabel = label
            consecutiveCount = 1
        }
        if (consecutiveCount < requiredStableWindows) return false

        val isNewGesture = label != lastTriggeredLabel
        val holdElapsed = (nowMs - lastTriggeredAtMs) >= repeatCooldownMs
        if (isNewGesture || holdElapsed) {
            lastTriggeredLabel = label
            lastTriggeredAtMs = nowMs
            return true
        }
        return false
    }

    fun reset() {
        consecutiveLabel = null
        consecutiveCount = 0
        lastTriggeredLabel = null
        lastTriggeredAtMs = 0L
    }
}
