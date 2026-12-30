package com.example.features.collect

import com.example.core.data.HandsSelection
import com.example.core.models.GloveSessionState

sealed interface RecordingPreflightResult {
    data object Ready : RecordingPreflightResult
    data class Blocked(val reason: String) : RecordingPreflightResult
}

object RecordingValidator {
    const val MAX_MANUAL_DURATION_MS = 10_000L

    fun validateStart(
        gestureName: String,
        handsSelection: HandsSelection,
        leftGlove: GloveSessionState,
        rightGlove: GloveSessionState
    ): RecordingPreflightResult {
        if (gestureName.trim().isEmpty()) {
            return RecordingPreflightResult.Blocked("Enter a gesture name first.")
        }

        val needLeft = handsSelection == HandsSelection.BOTH || handsSelection == HandsSelection.LEFT_ONLY
        val needRight = handsSelection == HandsSelection.BOTH || handsSelection == HandsSelection.RIGHT_ONLY

        if (needLeft && (!leftGlove.isConnectedOrStreaming || leftGlove.isStalled)) {
            return RecordingPreflightResult.Blocked("Left glove must be streaming before recording.")
        }
        if (needRight && (!rightGlove.isConnectedOrStreaming || rightGlove.isStalled)) {
            return RecordingPreflightResult.Blocked("Right glove must be streaming before recording.")
        }

        val leftRaw = needLeft && (leftGlove.latestStatus?.isRawMode == true || leftGlove.latestData?.isRawMode == true)
        val rightRaw = needRight && (rightGlove.latestStatus?.isRawMode == true || rightGlove.latestData?.isRawMode == true)
        if (leftRaw || rightRaw) {
            return RecordingPreflightResult.Blocked("Turn off raw mode in Monitor before recording.")
        }

        return RecordingPreflightResult.Ready
    }
}
