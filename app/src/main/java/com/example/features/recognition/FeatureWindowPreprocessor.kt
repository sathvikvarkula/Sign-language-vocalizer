package com.example.features.recognition

import com.example.core.models.GloveDataPacket
import kotlin.math.max

/**
 * Aligns live Left and Right BLE packets onto a uniform samplingHz grid matching
 * ml/train_signvocal.py's resample_recording() and applies z-score normalization.
 */
object FeatureWindowPreprocessor {

    fun hasEnoughData(
        meta: ModelMeta,
        leftPackets: List<GloveDataPacket>,
        rightPackets: List<GloveDataPacket>
    ): Boolean {
        val minFrames = max(10, meta.windowLength / 2)
        return when (meta.handsMode.lowercase()) {
            "left" -> leftPackets.size >= minFrames
            "right" -> rightPackets.size >= minFrames
            else -> leftPackets.size >= minFrames && rightPackets.size >= minFrames
        }
    }

    /**
     * Produces a flat float array of size [meta.windowLength * meta.channelOrder.size]
     * in row-major order [frameIndex * numChannels + channelIndex].
     * Returns null if required packets are insufficient.
     */
    fun buildNormalizedWindow(
        meta: ModelMeta,
        leftPackets: List<GloveDataPacket>,
        rightPackets: List<GloveDataPacket>
    ): FloatArray? {
        if (!hasEnoughData(meta, leftPackets, rightPackets)) return null

        val numFrames = meta.windowLength
        val numChannels = meta.channelOrder.size
        val stepMs = 1000.0 / meta.samplingHz.toDouble()

        val endTimeMs = maxOf(
            leftPackets.lastOrNull()?.alignedPhoneTimeMs ?: Double.NEGATIVE_INFINITY,
            rightPackets.lastOrNull()?.alignedPhoneTimeMs ?: Double.NEGATIVE_INFINITY
        )
        if (!endTimeMs.isFinite()) return null

        val startTimeMs = endTimeMs - ((numFrames - 1) * stepMs)
        val gridTimes = DoubleArray(numFrames) { i -> startTimeMs + i * stepMs }

        val needsLeft = meta.channelOrder.any { it.startsWith("L_") }
        val needsRight = meta.channelOrder.any { it.startsWith("R_") }

        val leftGrid = if (needsLeft) interpolatePackets(leftPackets, gridTimes) else null
        val rightGrid = if (needsRight) interpolatePackets(rightPackets, gridTimes) else null

        val channelSpecs = meta.channelOrder.map { name ->
            val isLeft = name.startsWith("L_")
            val fieldIdx = sensorFieldIndex(name.substring(2))
            isLeft to fieldIdx
        }

        val out = FloatArray(numFrames * numChannels)
        for (t in 0 until numFrames) {
            val baseOffset = t * numChannels
            for (c in 0 until numChannels) {
                val (isLeft, fieldIdx) = channelSpecs[c]
                val raw = if (isLeft) {
                    leftGrid?.get(t)?.get(fieldIdx) ?: 0f
                } else {
                    rightGrid?.get(t)?.get(fieldIdx) ?: 0f
                }
                val mean = meta.channelMeans.getOrElse(c) { 0f }
                val std = max(1e-4f, meta.channelStds.getOrElse(c) { 1f })
                out[baseOffset + c] = (raw - mean) / std
            }
        }
        return out
    }

    private fun interpolatePackets(
        packets: List<GloveDataPacket>,
        gridTimes: DoubleArray
    ): Array<FloatArray> {
        val count = gridTimes.size
        if (packets.isEmpty()) {
            return Array(count) { FloatArray(13) }
        }
        if (packets.size == 1) {
            val single = packetTo13(packets[0])
            return Array(count) { single.copyOf() }
        }

        val n = packets.size
        val cached = Array(n) { i -> packetTo13(packets[i]) }
        val result = Array(count) { FloatArray(13) }

        var idx = 0
        val last = n - 1
        for (g in 0 until count) {
            val t = gridTimes[g]
            val tFirst = packets[0].alignedPhoneTimeMs
            val tLast = packets[last].alignedPhoneTimeMs
            if (t <= tFirst) {
                cached[0].copyInto(result[g])
                continue
            }
            if (t >= tLast) {
                cached[last].copyInto(result[g])
                continue
            }
            while (idx < last - 1 && packets[idx + 1].alignedPhoneTimeMs < t) {
                idx++
            }
            val tA = packets[idx].alignedPhoneTimeMs
            val tB = packets[idx + 1].alignedPhoneTimeMs
            if (tB <= tA) {
                cached[idx].copyInto(result[g])
            } else {
                val alpha = ((t - tA) / (tB - tA)).toFloat()
                val vA = cached[idx]
                val vB = cached[idx + 1]
                for (c in 0 until 13) {
                    result[g][c] = vA[c] + alpha * (vB[c] - vA[c])
                }
            }
        }
        return result
    }

    private fun packetTo13(p: GloveDataPacket): FloatArray {
        return floatArrayOf(
            p.flex.getOrElse(0) { 0 }.toFloat(),
            p.flex.getOrElse(1) { 0 }.toFloat(),
            p.flex.getOrElse(2) { 0 }.toFloat(),
            p.flex.getOrElse(3) { 0 }.toFloat(),
            p.flex.getOrElse(4) { 0 }.toFloat(),
            p.pitchDeg,
            p.rollDeg,
            p.axG,
            p.ayG,
            p.azG,
            p.gxDps,
            p.gyDps,
            p.gzDps
        )
    }

    private fun sensorFieldIndex(field: String): Int = when (field) {
        "flex_thumb" -> 0
        "flex_index" -> 1
        "flex_middle" -> 2
        "flex_ring" -> 3
        "flex_little" -> 4
        "pitch_deg" -> 5
        "roll_deg" -> 6
        "ax_g" -> 7
        "ay_g" -> 8
        "az_g" -> 9
        "gx_dps" -> 10
        "gy_dps" -> 11
        "gz_dps" -> 12
        else -> 0
    }
}
