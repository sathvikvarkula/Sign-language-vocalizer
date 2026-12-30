package com.example.features.recognition

import com.example.core.models.GloveCalibrationState
import com.example.core.models.GloveConnectionState
import com.example.core.models.GloveSessionState
import com.example.core.models.GloveSide
import com.example.core.models.GloveStatusPacket
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TfliteProbabilityAndPreflightTest {

    @Test
    fun evaluateProbabilities_handlesThresholdAndTop3() {
        val labels = listOf("Hello", "Please", "Thanks", "Yes")
        val probs = floatArrayOf(0.05f, 0.84f, 0.09f, 0.02f)

        val confident = TfliteGestureClassifier.evaluateProbabilities(probs, labels, unknownThreshold = 0.80f)
        assertFalse(confident.isUnknown)
        assertEquals("Please", confident.label)
        assertEquals(0.84f, confident.confidence, 0.001f)
        assertEquals(3, confident.topProbabilities.size)
        assertEquals("Thanks", confident.topProbabilities[1].label)

        val strict = TfliteGestureClassifier.evaluateProbabilities(probs, labels, unknownThreshold = 0.90f)
        assertTrue(strict.isUnknown)
        assertEquals("Unknown", strict.label)
    }

    @Test
    fun validateGlovesForMeta_respectsHandsModeStalledAndRawMode() {
        val leftOnlyMeta = ModelMeta(
            version = "1.0",
            labels = listOf("Hello"),
            windowLength = 50,
            channelOrder = listOf("L_flex_thumb"),
            featureNames = listOf("L_flex_thumb"),
            inputShape = listOf(1, 50, 1),
            handsMode = "left"
        )
        val normalStatus = GloveStatusPacket(
            state = GloveCalibrationState.DONE,
            progress = 100,
            batteryPercent = 80,
            flexQuality = intArrayOf(90, 90, 90, 90, 90),
            flagsByte = 0x17,
            isFlexCalibrated = true,
            isImuCalibrated = true,
            isImuPresent = true,
            isRawMode = false,
            isLeftGlove = true
        )
        val streamingLeft = GloveSessionState(
            side = GloveSide.LEFT,
            connectionState = GloveConnectionState.Streaming,
            isStalled = false,
            latestStatus = normalStatus
        )
        val disconnectedRight = GloveSessionState(side = GloveSide.RIGHT)

        assertNull(LiveRecognitionController.validateGlovesForMeta(leftOnlyMeta, streamingLeft, disconnectedRight))

        val stalledLeft = streamingLeft.copy(isStalled = true)
        assertNotNull(LiveRecognitionController.validateGlovesForMeta(leftOnlyMeta, stalledLeft, disconnectedRight))

        val bothMeta = leftOnlyMeta.copy(handsMode = "both")
        assertNotNull(LiveRecognitionController.validateGlovesForMeta(bothMeta, streamingLeft, disconnectedRight))

        val rawLeft = streamingLeft.copy(
            latestStatus = normalStatus.copy(flagsByte = 0x1F, isRawMode = true)
        )
        val rawErr = LiveRecognitionController.validateGlovesForMeta(leftOnlyMeta, rawLeft, disconnectedRight)
        assertTrue(rawErr!!.contains("raw mode", ignoreCase = true))
    }

    @Test
    fun gestureOutputGate_switchesImmediatelyAndRepeatsOnlyAfterHoldCooldown() {
        val gate = GestureOutputGate(requiredStableWindows = 2)
        val cooldownMs = 2_500L

        // First "Hi" requires 2 stable windows before firing once
        assertFalse(gate.onPrediction("Hi", nowMs = 0L, repeatCooldownMs = cooldownMs))
        assertTrue(gate.onPrediction("Hi", nowMs = 150L, repeatCooldownMs = cooldownMs))

        // Holding "Hi" inside 2.5 s does not repeat
        assertFalse(gate.onPrediction("Hi", nowMs = 1_000L, repeatCooldownMs = cooldownMs))
        assertFalse(gate.onPrediction("Hi", nowMs = 2_600L, repeatCooldownMs = cooldownMs))

        // Holding "Hi" past 2.5 s repeats once and resets timer
        assertTrue(gate.onPrediction("Hi", nowMs = 2_650L, repeatCooldownMs = cooldownMs))
        assertFalse(gate.onPrediction("Hi", nowMs = 3_000L, repeatCooldownMs = cooldownMs))

        // Switching to "Good morning" within 2 s emits immediately once stable (2 windows)
        assertFalse(gate.onPrediction("Good morning", nowMs = 4_000L, repeatCooldownMs = cooldownMs))
        assertTrue(gate.onPrediction("Good morning", nowMs = 4_150L, repeatCooldownMs = cooldownMs))

        // Single noisy frame of another gesture does not fire
        assertFalse(gate.onPrediction("Thanks", nowMs = 4_300L, repeatCooldownMs = cooldownMs))

        // Reset allows the next gesture to fire fresh immediately when stable
        gate.reset()
        assertFalse(gate.onPrediction("Good morning", nowMs = 4_450L, repeatCooldownMs = cooldownMs))
        assertTrue(gate.onPrediction("Good morning", nowMs = 4_600L, repeatCooldownMs = cooldownMs))
    }
}
