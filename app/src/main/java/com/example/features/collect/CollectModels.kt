package com.example.features.collect

import com.example.core.data.HandsSelection
import com.example.core.data.SavedRecordingSummary

enum class RecordingPhase {
    IDLE,
    COUNTDOWN,
    RECORDING,
    SAVING
}

data class CollectUiState(
    val gestureName: String = "",
    val durationSeconds: Int? = 3, // null = manual stop (max 10 s)
    val repetitions: Int = 10,
    val samplingHz: Int = 50,
    val handsSelection: HandsSelection = HandsSelection.BOTH,
    val phase: RecordingPhase = RecordingPhase.IDLE,
    val countdownSecondsLeft: Int = 0,
    val currentRepetition: Int = 0,
    val recordingElapsedMs: Long = 0L,
    val liveLeftPacketCount: Int = 0,
    val liveRightPacketCount: Int = 0,
    val savedCountForGesture: Int = 0,
    val lastSavedSummary: SavedRecordingSummary? = null,
    val statusBannerText: String? = null
) {
    val isActiveSession: Boolean
        get() = phase != RecordingPhase.IDLE

    val keepScreenAwake: Boolean
        get() = phase == RecordingPhase.COUNTDOWN ||
            phase == RecordingPhase.RECORDING ||
            phase == RecordingPhase.SAVING

    val isManualDuration: Boolean
        get() = durationSeconds == null
}
