package com.example.features.dataset

import com.example.core.data.HandsSelection
import com.example.core.data.db.SampleEntity
import com.example.core.models.GloveDataPacket
import java.util.Locale
import kotlin.math.roundToInt

enum class QualityStatus(val dbCode: String, val label: String) {
    GOOD("good", "Good"),
    WARN("warn", "Check"),
    POOR("poor", "Poor");

    companion object {
        fun fromDbCode(code: String): QualityStatus {
            return entries.firstOrNull { it.dbCode == code } ?: WARN
        }
    }
}

data class QualitySample(
    val seq: Long,
    val deviceTMs: Long,
    val flex: IntArray
)

data class HandQualityMetrics(
    val sampleCount: Int,
    val lostPackets: Long,
    val lossPercent: Double,
    val actualHz: Double?,
    val completenessPercent: Int,
    val flatFlexCount: Int,
    val flexCalibrated: Boolean?,
    val imuCalibrated: Boolean?,
    val rawMode: Boolean?
)

data class RecordingQualityReport(
    val status: QualityStatus,
    val summaryText: String,
    val issues: List<String>,
    val left: HandQualityMetrics?,
    val right: HandQualityMetrics?
) {
    fun toJson(): String {
        val sb = StringBuilder()
        sb.append("{")
        sb.append("\"status\":\"${escapeJson(status.dbCode)}\",")
        sb.append("\"summary\":\"${escapeJson(summaryText)}\",")
        sb.append("\"issues\":[")
        issues.forEachIndexed { idx, item ->
            if (idx > 0) sb.append(",")
            sb.append("\"${escapeJson(item)}\"")
        }
        sb.append("]")
        left?.let { l ->
            sb.append(",\"leftCount\":${l.sampleCount}")
            sb.append(",\"leftLossPct\":${String.format(Locale.US, "%.1f", l.lossPercent)}")
            l.actualHz?.let { hz ->
                sb.append(",\"leftHz\":${String.format(Locale.US, "%.1f", hz)}")
            }
            sb.append(",\"leftFlatFlex\":${l.flatFlexCount}")
        }
        right?.let { r ->
            sb.append(",\"rightCount\":${r.sampleCount}")
            sb.append(",\"rightLossPct\":${String.format(Locale.US, "%.1f", r.lossPercent)}")
            r.actualHz?.let { hz ->
                sb.append(",\"rightHz\":${String.format(Locale.US, "%.1f", hz)}")
            }
            sb.append(",\"rightFlatFlex\":${r.flatFlexCount}")
        }
        sb.append("}")
        return sb.toString()
    }

    private fun escapeJson(value: String): String {
        return value
            .replace("\\", "\\\\")
            .replace("\"", "\\\"")
            .replace("\n", " ")
    }
}

object RecordingQualityEvaluator {

    fun evaluatePackets(
        handsSelection: HandsSelection,
        samplingHz: Int,
        durationMs: Long,
        leftCalibrationFlags: Int?,
        rightCalibrationFlags: Int?,
        leftSamples: List<GloveDataPacket>,
        rightSamples: List<GloveDataPacket>
    ): RecordingQualityReport {
        val left = if (handsSelection == HandsSelection.BOTH || handsSelection == HandsSelection.LEFT_ONLY) {
            leftSamples.map { QualitySample(it.unwrappedSeq, it.unwrappedTimestampMs, it.flex) }
        } else null
        val right = if (handsSelection == HandsSelection.BOTH || handsSelection == HandsSelection.RIGHT_ONLY) {
            rightSamples.map { QualitySample(it.unwrappedSeq, it.unwrappedTimestampMs, it.flex) }
        } else null

        return evaluate(
            samplingHz = samplingHz,
            durationMs = durationMs,
            leftCalibrationFlags = leftCalibrationFlags,
            rightCalibrationFlags = rightCalibrationFlags,
            leftSamples = left,
            rightSamples = right
        )
    }

    fun evaluateEntities(
        devicesCode: String,
        samplingHz: Int,
        durationMs: Long,
        leftCalibrationFlags: Int?,
        rightCalibrationFlags: Int?,
        samples: List<SampleEntity>
    ): RecordingQualityReport {
        val hands = HandsSelection.entries.firstOrNull { it.dbCode == devicesCode } ?: HandsSelection.BOTH
        val left = if (hands == HandsSelection.BOTH || hands == HandsSelection.LEFT_ONLY) {
            samples.filter { it.deviceSide == "L" }.map {
                QualitySample(
                    seq = it.seq,
                    deviceTMs = it.deviceTMsUnwrapped,
                    flex = intArrayOf(it.flexThumb, it.flexIndex, it.flexMiddle, it.flexRing, it.flexLittle)
                )
            }
        } else null
        val right = if (hands == HandsSelection.BOTH || hands == HandsSelection.RIGHT_ONLY) {
            samples.filter { it.deviceSide == "R" }.map {
                QualitySample(
                    seq = it.seq,
                    deviceTMs = it.deviceTMsUnwrapped,
                    flex = intArrayOf(it.flexThumb, it.flexIndex, it.flexMiddle, it.flexRing, it.flexLittle)
                )
            }
        } else null

        return evaluate(
            samplingHz = samplingHz,
            durationMs = durationMs,
            leftCalibrationFlags = leftCalibrationFlags,
            rightCalibrationFlags = rightCalibrationFlags,
            leftSamples = left,
            rightSamples = right
        )
    }

    fun evaluate(
        samplingHz: Int,
        durationMs: Long,
        leftCalibrationFlags: Int?,
        rightCalibrationFlags: Int?,
        leftSamples: List<QualitySample>?,
        rightSamples: List<QualitySample>?
    ): RecordingQualityReport {
        val leftMetrics = leftSamples?.let { computeHandMetrics(it, samplingHz, durationMs, leftCalibrationFlags) }
        val rightMetrics = rightSamples?.let { computeHandMetrics(it, samplingHz, durationMs, rightCalibrationFlags) }

        val issues = mutableListOf<String>()
        var worst = QualityStatus.GOOD

        fun escalate(candidate: QualityStatus, reason: String) {
            issues.add(reason)
            if (candidate == QualityStatus.POOR || (candidate == QualityStatus.WARN && worst == QualityStatus.GOOD)) {
                worst = candidate
            }
        }

        fun checkHand(label: String, metrics: HandQualityMetrics?) {
            if (metrics == null) return
            when {
                metrics.sampleCount == 0 -> escalate(QualityStatus.POOR, "$label glove has no samples")
                metrics.sampleCount < 5 -> escalate(QualityStatus.POOR, "$label glove has too few samples")
                metrics.completenessPercent < 50 ->
                    escalate(QualityStatus.POOR, "$label coverage low (${metrics.completenessPercent}%)")
                metrics.completenessPercent < 80 ->
                    escalate(QualityStatus.WARN, "$label coverage ${metrics.completenessPercent}%")
            }

            if (metrics.rawMode == true) {
                escalate(QualityStatus.POOR, "$label recorded in raw mode")
            }

            if (metrics.lossPercent > 15.0) {
                escalate(
                    QualityStatus.POOR,
                    "$label lost ${String.format(Locale.US, "%.1f", metrics.lossPercent)}% packets"
                )
            } else if (metrics.lossPercent > 2.0) {
                escalate(
                    QualityStatus.WARN,
                    "$label lost ${String.format(Locale.US, "%.1f", metrics.lossPercent)}% packets"
                )
            }

            if (metrics.flexCalibrated == false) {
                escalate(QualityStatus.WARN, "$label flex uncalibrated")
            }
            if (metrics.imuCalibrated == false) {
                escalate(QualityStatus.WARN, "$label IMU uncalibrated")
            }

            if (metrics.sampleCount >= 10 && metrics.flatFlexCount > 0) {
                val noun = if (metrics.flatFlexCount == 1) "finger" else "fingers"
                escalate(QualityStatus.WARN, "$label ${metrics.flatFlexCount} $noun flat")
            }
        }

        checkHand("Left", leftMetrics)
        checkHand("Right", rightMetrics)

        val summaryText = if (issues.isEmpty()) {
            val lossPart = listOfNotNull(leftMetrics?.lossPercent, rightMetrics?.lossPercent)
                .maxOrNull()
                ?.let { "${String.format(Locale.US, "%.1f", it)}% loss" }
                ?: "0.0% loss"
            "Clean · $lossPart · Calibrated"
        } else {
            issues.take(2).joinToString(" · ")
        }

        return RecordingQualityReport(
            status = worst,
            summaryText = summaryText,
            issues = issues,
            left = leftMetrics,
            right = rightMetrics
        )
    }

    private fun computeHandMetrics(
        samples: List<QualitySample>,
        samplingHz: Int,
        durationMs: Long,
        calFlags: Int?
    ): HandQualityMetrics {
        val count = samples.size
        var lostPackets = 0L
        for (i in 1 until count) {
            val gap = (samples[i].seq - samples[i - 1].seq) - 1L
            if (gap > 0L) lostPackets += gap
        }
        val totalExpectedFromSeq = count + lostPackets
        val lossPct = if (totalExpectedFromSeq > 0L) {
            (lostPackets.toDouble() * 100.0) / totalExpectedFromSeq.toDouble()
        } else 0.0

        val actualHz = if (count >= 2) {
            val spanMs = samples.last().deviceTMs - samples.first().deviceTMs
            if (spanMs > 0L) ((count - 1).toDouble() * 1000.0) / spanMs.toDouble() else null
        } else null

        val expectedSamples = (samplingHz.toDouble() * durationMs.toDouble() / 1000.0).coerceAtLeast(1.0)
        val completenessPct = ((count.toDouble() / expectedSamples) * 100.0).roundToInt().coerceIn(0, 100)

        var flatCount = 0
        if (count >= 2) {
            for (ch in 0 until 5) {
                var minVal = Int.MAX_VALUE
                var maxVal = Int.MIN_VALUE
                for (s in samples) {
                    val v = s.flex.getOrElse(ch) { 0 }
                    if (v < minVal) minVal = v
                    if (v > maxVal) maxVal = v
                }
                if (maxVal - minVal == 0) flatCount++
            }
        }

        val flexCal = calFlags?.let { (it and 0x01) != 0 }
        val imuCal = calFlags?.let { (it and 0x02) != 0 }
        val rawMode = calFlags?.let { (it and 0x08) != 0 }

        return HandQualityMetrics(
            sampleCount = count,
            lostPackets = lostPackets,
            lossPercent = lossPct,
            actualHz = actualHz,
            completenessPercent = completenessPct,
            flatFlexCount = flatCount,
            flexCalibrated = flexCal,
            imuCalibrated = imuCal,
            rawMode = rawMode
        )
    }

    fun extractSummaryFromJson(json: String): String? {
        val marker = "\"summary\":\""
        val start = json.indexOf(marker)
        if (start < 0) return null
        val contentStart = start + marker.length
        val end = json.indexOf("\"", contentStart)
        if (end <= contentStart) return null
        return json.substring(contentStart, end)
            .replace("\\\"", "\"")
            .replace("\\\\", "\\")
    }
}
