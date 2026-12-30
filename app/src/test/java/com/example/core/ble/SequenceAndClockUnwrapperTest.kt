package com.example.core.ble

import org.junit.Assert.assertEquals
import org.junit.Test

class SequenceAndClockUnwrapperTest {

    @Test
    fun `unwraps seq modulo 256 into 64-bit counter and counts packet loss gaps`() {
        val unwrapper = SequenceAndClockUnwrapper()

        val r0 = unwrapper.process(rawSeq = 254, rawTimestampMs = 1000)
        assertEquals(254L, r0.unwrappedSeq)
        assertEquals(0L, r0.newlyLostPackets)
        assertEquals(0L, r0.totalLostPackets)

        val r1 = unwrapper.process(rawSeq = 255, rawTimestampMs = 1020)
        assertEquals(255L, r1.unwrappedSeq)
        assertEquals(0L, r1.newlyLostPackets)

        // Wrap around 255 -> 0
        val r2 = unwrapper.process(rawSeq = 0, rawTimestampMs = 1040)
        assertEquals(256L, r2.unwrappedSeq)
        assertEquals(0L, r2.newlyLostPackets)

        // Drop 2 packets: 0 -> 3 (missing 1 and 2)
        val r3 = unwrapper.process(rawSeq = 3, rawTimestampMs = 1100)
        assertEquals(259L, r3.unwrappedSeq)
        assertEquals(2L, r3.newlyLostPackets)
        assertEquals(2L, r3.totalLostPackets)
        assertEquals(4L, r3.totalReceivedPackets)

        // Wrap with loss: 254 -> 1 (missing 255 and 0 = 2 lost)
        unwrapper.process(rawSeq = 254, rawTimestampMs = 1200)
        val rWrapLoss = unwrapper.process(rawSeq = 1, rawTimestampMs = 1260)
        assertEquals(2L, rWrapLoss.newlyLostPackets)
    }

    @Test
    fun `unwraps 16-bit t_ms across multiple 65536 rollovers monotonically`() {
        val unwrapper = SequenceAndClockUnwrapper()

        val p0 = unwrapper.process(rawSeq = 0, rawTimestampMs = 65_500)
        assertEquals(65_500L, p0.unwrappedTimestampMs)

        val p1 = unwrapper.process(rawSeq = 1, rawTimestampMs = 65_535)
        assertEquals(65_535L, p1.unwrappedTimestampMs)

        // Rollover past 65535 -> 15 (delta = 16 ms)
        val p2 = unwrapper.process(rawSeq = 2, rawTimestampMs = 15)
        assertEquals(65_551L, p2.unwrappedTimestampMs)

        // Second rollover
        val p3 = unwrapper.process(rawSeq = 3, rawTimestampMs = 65_530)
        assertEquals(131_066L, p3.unwrappedTimestampMs)

        val p4 = unwrapper.process(rawSeq = 4, rawTimestampMs = 10)
        assertEquals(131_082L, p4.unwrappedTimestampMs)
    }
}
