package com.example.core.ble

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class CrossGloveTimeAlignerTest {

    @Test
    fun `aligns two unsynchronized glove clocks onto common phone-time axis using rolling median`() {
        val leftAligner = CrossGloveTimeAligner(windowDurationMs = 5_000.0)
        val rightAligner = CrossGloveTimeAligner(windowDurationMs = 5_000.0)

        // Phone real time starts at 100_000 ms (100_000_000 us).
        // Left glove clock starts at t_ms = 1_000; Right glove clock starts at t_ms = 42_000.
        // Both produce samples every 20 ms at identical physical moments.
        val leftAligned = mutableListOf<Double>()
        val rightAligned = mutableListOf<Double>()

        for (i in 0 until 20) {
            val truePhoneMs = 100_000L + i * 20L
            // Simulate minor BLE arrival jitter (+/- 2 ms)
            val jitterL = if (i % 2 == 0) 1L else -1L
            val jitterR = if (i % 3 == 0) 2L else 0L

            val alignedL = leftAligner.align(
                phoneArrivalUs = (truePhoneMs + jitterL) * 1000L,
                unwrappedDeviceTimestampMs = 1_000L + i * 20L
            )
            val alignedR = rightAligner.align(
                phoneArrivalUs = (truePhoneMs + jitterR) * 1000L,
                unwrappedDeviceTimestampMs = 42_000L + i * 20L
            )
            leftAligned.add(alignedL)
            rightAligned.add(alignedR)
        }

        // At sample 19 (truePhoneMs = 100_380), both aligned timestamps should agree closely
        val diffAtEnd = abs(leftAligned.last() - rightAligned.last())
        assertTrue("Expected cross-glove alignment within 3ms, got $diffAtEnd", diffAtEnd <= 3.0)
        assertEquals(100_380.0, leftAligned.last(), 3.0)
    }

    @Test
    fun `rolling median resists single BLE burst delay spike`() {
        val aligner = CrossGloveTimeAligner(windowDurationMs = 5_000.0)

        // 5 clean samples where phone_ms = device_ms + 5000
        for (i in 0 until 5) {
            aligner.align(
                phoneArrivalUs = (5_000L + i * 20L) * 1000L,
                unwrappedDeviceTimestampMs = i * 20L
            )
        }

        // Burst delay spike of +120 ms on packet 5
        val alignedSpike = aligner.align(
            phoneArrivalUs = (5_000L + 5 * 20L + 120L) * 1000L,
            unwrappedDeviceTimestampMs = 5 * 20L
        )

        // Because rolling median stays at 5000 ms, aligned time preserves smooth 20ms spacing (5100 ms)
        assertEquals(5_100.0, alignedSpike, 0.01)
    }
}
