package com.example.features.recognition

import com.example.core.models.GloveDataPacket
import com.example.core.models.GloveSide
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FeatureWindowPreprocessorTest {

    private fun makePackets(side: GloveSide, count: Int, startFlex: Int, stepMs: Double = 20.0): List<GloveDataPacket> {
        return (0 until count).map { i ->
            val v = startFlex + i * 10
            GloveDataPacket(
                side = side,
                rawSeq = i % 256,
                unwrappedSeq = i.toLong(),
                rawTimestampMs = (i * 20) % 65536,
                unwrappedTimestampMs = i * 20L,
                phoneArrivalUs = (i * stepMs * 1000.0).toLong(),
                alignedPhoneTimeMs = i * stepMs,
                flex = intArrayOf(v, v + 1, v + 2, v + 3, v + 4),
                pitchDeg = 10f,
                rollDeg = -5f,
                axG = 0.1f,
                ayG = 0.2f,
                azG = 1.0f,
                gxDps = 1f,
                gyDps = 2f,
                gzDps = 3f,
                isRawMode = false
            )
        }
    }

    @Test
    fun buildNormalizedWindow_resamplesAndNormalizesLeftAndRight() {
        val meta = ModelMeta(
            version = "1.0",
            labels = listOf("Hello", "Thanks"),
            windowLength = 10,
            channelOrder = listOf("L_flex_thumb", "R_flex_thumb"),
            featureNames = listOf("L_flex_thumb", "R_flex_thumb"),
            inputShape = listOf(1, 10, 2),
            samplingHz = 50,
            handsMode = "both",
            channelMeans = listOf(100f, 200f),
            channelStds = listOf(10f, 20f)
        )

        val left = makePackets(GloveSide.LEFT, count = 12, startFlex = 100)
        val right = makePackets(GloveSide.RIGHT, count = 12, startFlex = 200)

        assertTrue(FeatureWindowPreprocessor.hasEnoughData(meta, left, right))

        val out = FeatureWindowPreprocessor.buildNormalizedWindow(meta, left, right)
        assertNotNull(out)
        assertEquals(20, out!!.size)

        // Last frame corresponds to t = 220 ms (index 11): left=210 -> (210-100)/10 = 11.0, right=310 -> (310-200)/20 = 5.5
        assertEquals(11.0f, out[18], 0.05f)
        assertEquals(5.5f, out[19], 0.05f)
    }

    @Test
    fun hasEnoughData_returnsFalseWhenMissingRequiredHand() {
        val meta = ModelMeta(
            version = "1.0",
            labels = listOf("Hello"),
            windowLength = 20,
            channelOrder = listOf("L_flex_thumb", "R_flex_thumb"),
            featureNames = listOf("L_flex_thumb", "R_flex_thumb"),
            inputShape = listOf(1, 20, 2),
            handsMode = "both"
        )
        val left = makePackets(GloveSide.LEFT, count = 15, startFlex = 100)
        val rightTooShort = makePackets(GloveSide.RIGHT, count = 3, startFlex = 100)

        assertFalse(FeatureWindowPreprocessor.hasEnoughData(meta, left, rightTooShort))
        assertNull(FeatureWindowPreprocessor.buildNormalizedWindow(meta, left, rightTooShort))
    }
}
