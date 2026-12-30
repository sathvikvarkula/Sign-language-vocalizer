package com.example.core.ble

/**
 * Unwraps 8-bit sequence counters (mod 256) into a monotonic 64-bit counter while counting
 * lost packets from sequence gaps, and unwraps 16-bit millisecond device timestamps (mod 65536)
 * into a monotonically increasing millisecond counter.
 */
class SequenceAndClockUnwrapper {

    data class UnwrapResult(
        val unwrappedSeq: Long,
        val unwrappedTimestampMs: Long,
        val newlyLostPackets: Long,
        val totalReceivedPackets: Long,
        val totalLostPackets: Long
    )

    private var lastRawSeq: Int? = null
    private var currentUnwrappedSeq: Long = 0L

    private var lastRawTimestampMs: Int? = null
    private var currentUnwrappedTimestampMs: Long = 0L

    private var receivedCount: Long = 0L
    private var lostCount: Long = 0L

    @Synchronized
    fun reset() {
        lastRawSeq = null
        currentUnwrappedSeq = 0L
        lastRawTimestampMs = null
        currentUnwrappedTimestampMs = 0L
        receivedCount = 0L
        lostCount = 0L
    }

    @Synchronized
    fun process(rawSeq: Int, rawTimestampMs: Int): UnwrapResult {
        val seq = rawSeq and 0xFF
        val tMs = rawTimestampMs and 0xFFFF

        val prevSeq = lastRawSeq
        val newlyLost: Long
        if (prevSeq == null) {
            currentUnwrappedSeq = seq.toLong()
            newlyLost = 0L
        } else {
            val deltaSeq = (seq - prevSeq + 256) % 256
            if (deltaSeq == 0) {
                // Duplicate sequence number; do not advance or count as gap loss.
                newlyLost = 0L
            } else {
                currentUnwrappedSeq += deltaSeq.toLong()
                newlyLost = (deltaSeq - 1).toLong()
                lostCount += newlyLost
            }
        }
        lastRawSeq = seq
        receivedCount += 1L

        val prevT = lastRawTimestampMs
        if (prevT == null) {
            currentUnwrappedTimestampMs = tMs.toLong()
        } else {
            val deltaT = (tMs - prevT + 65536) % 65536
            currentUnwrappedTimestampMs += deltaT.toLong()
        }
        lastRawTimestampMs = tMs

        return UnwrapResult(
            unwrappedSeq = currentUnwrappedSeq,
            unwrappedTimestampMs = currentUnwrappedTimestampMs,
            newlyLostPackets = newlyLost,
            totalReceivedPackets = receivedCount,
            totalLostPackets = lostCount
        )
    }
}
