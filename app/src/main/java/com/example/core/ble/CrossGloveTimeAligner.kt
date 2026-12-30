package com.example.core.ble

/**
 * Estimates each glove's clock offset (phone_arrival_ms - unwrapped_t_ms) using a rolling median
 * over a recent time window so packets from unsynchronized Left and Right gloves share one
 * common phone-time axis while preserving smooth device-clock spacing inside each glove.
 */
class CrossGloveTimeAligner(
    private val windowDurationMs: Double = 5_000.0,
    private val maxSamples: Int = 500
) {
    private data class OffsetSample(
        val phoneArrivalMs: Double,
        val offsetMs: Double
    )

    private val window = ArrayDeque<OffsetSample>()

    @Synchronized
    fun reset() {
        window.clear()
    }

    /**
     * Maps [unwrappedDeviceTimestampMs] onto the common phone-time axis (in milliseconds)
     * given the monotonic [phoneArrivalUs] timestamp attached on BLE notification arrival.
     */
    @Synchronized
    fun align(phoneArrivalUs: Long, unwrappedDeviceTimestampMs: Long): Double {
        val phoneArrivalMs = phoneArrivalUs / 1000.0
        val sampleOffsetMs = phoneArrivalMs - unwrappedDeviceTimestampMs.toDouble()

        window.addLast(OffsetSample(phoneArrivalMs = phoneArrivalMs, offsetMs = sampleOffsetMs))

        val cutoffMs = phoneArrivalMs - windowDurationMs
        while (window.size > 1 && (window.first().phoneArrivalMs < cutoffMs || window.size > maxSamples)) {
            window.removeFirst()
        }

        val estimatedOffsetMs = currentMedianOffsetMs()
        return unwrappedDeviceTimestampMs.toDouble() + estimatedOffsetMs
    }

    @Synchronized
    fun currentMedianOffsetMs(): Double {
        if (window.isEmpty()) return 0.0
        val sorted = DoubleArray(window.size) { index -> window.elementAt(index).offsetMs }
        sorted.sort()
        val mid = sorted.size / 2
        return if (sorted.size % 2 == 1) {
            sorted[mid]
        } else {
            (sorted[mid - 1] + sorted[mid]) / 2.0
        }
    }
}
