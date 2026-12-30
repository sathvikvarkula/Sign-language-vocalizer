package com.example.features.collect

import com.example.core.data.HandsSelection
import com.example.core.models.GloveCalibrationState
import com.example.core.models.GloveConnectionState
import com.example.core.models.GloveSessionState
import com.example.core.models.GloveSide
import com.example.core.models.GloveStatusPacket
import org.junit.Assert.assertTrue
import org.junit.Test

class RecordingValidatorTest {

    private fun streamingGlove(
        side: GloveSide,
        rawMode: Boolean = false,
        stalled: Boolean = false
    ): GloveSessionState {
        return GloveSessionState(
            side = side,
            connectionState = GloveConnectionState.Streaming,
            isStalled = stalled,
            latestStatus = GloveStatusPacket(
                state = GloveCalibrationState.IDLE,
                progress = 0,
                batteryPercent = 90,
                flexQuality = intArrayOf(90, 90, 90, 90, 90),
                flagsByte = if (rawMode) 0x0F else 0x07,
                isFlexCalibrated = true,
                isImuCalibrated = true,
                isImuPresent = true,
                isRawMode = rawMode,
                isLeftGlove = (side == GloveSide.LEFT)
            )
        )
    }

    @Test
    fun `blocks recording when gesture name is empty`() {
        val result = RecordingValidator.validateStart(
            gestureName = "   ",
            handsSelection = HandsSelection.BOTH,
            leftGlove = streamingGlove(GloveSide.LEFT),
            rightGlove = streamingGlove(GloveSide.RIGHT)
        )
        assertTrue(result is RecordingPreflightResult.Blocked)
    }

    @Test
    fun `blocks recording when raw mode is active on a required glove`() {
        val result = RecordingValidator.validateStart(
            gestureName = "Hello",
            handsSelection = HandsSelection.BOTH,
            leftGlove = streamingGlove(GloveSide.LEFT, rawMode = true),
            rightGlove = streamingGlove(GloveSide.RIGHT, rawMode = false)
        )
        assertTrue(result is RecordingPreflightResult.Blocked)
    }

    @Test
    fun `blocks recording when required glove is stalled or disconnected`() {
        val stalledResult = RecordingValidator.validateStart(
            gestureName = "Hello",
            handsSelection = HandsSelection.BOTH,
            leftGlove = streamingGlove(GloveSide.LEFT, stalled = true),
            rightGlove = streamingGlove(GloveSide.RIGHT)
        )
        assertTrue(stalledResult is RecordingPreflightResult.Blocked)

        val disconnectedResult = RecordingValidator.validateStart(
            gestureName = "Hello",
            handsSelection = HandsSelection.LEFT_ONLY,
            leftGlove = GloveSessionState(GloveSide.LEFT),
            rightGlove = streamingGlove(GloveSide.RIGHT)
        )
        assertTrue(disconnectedResult is RecordingPreflightResult.Blocked)
    }

    @Test
    fun `allows single-hand recording when only selected glove is streaming cleanly`() {
        val result = RecordingValidator.validateStart(
            gestureName = "Wave",
            handsSelection = HandsSelection.RIGHT_ONLY,
            leftGlove = GloveSessionState(GloveSide.LEFT),
            rightGlove = streamingGlove(GloveSide.RIGHT, rawMode = false)
        )
        assertTrue(result is RecordingPreflightResult.Ready)
    }
}
