package com.example.features.dataset

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RecordingQualityEvaluatorTest {

    private fun makeSamples(
        count: Int,
        stepMs: Long = 20L,
        seqGapAt: Int? = null,
        flatChannelIndex: Int? = null
    ): List<QualitySample> {
        val list = ArrayList<QualitySample>(count)
        var seq = 0L
        for (i in 0 until count) {
            if (seqGapAt != null && i == seqGapAt) {
                seq += 5L
            }
            val flex = IntArray(5) { ch ->
                if (ch == flatChannelIndex) 420 else (100 + i * 3 + ch * 10)
            }
            list.add(
                QualitySample(
                    seq = seq,
                    deviceTMs = i * stepMs,
                    flex = flex
                )
            )
            seq++
        }
        return list
    }

    @Test
    fun cleanCalibratedDualHandRecording_isGood() {
        val left = makeSamples(count = 100)
        val right = makeSamples(count = 100)
        val report = RecordingQualityEvaluator.evaluate(
            samplingHz = 50,
            durationMs = 2_000L,
            leftCalibrationFlags = 0x07,
            rightCalibrationFlags = 0x07,
            leftSamples = left,
            rightSamples = right
        )

        assertEquals(QualityStatus.GOOD, report.status)
        assertTrue(report.issues.isEmpty())
        assertEquals("Clean · 0.0% loss · Calibrated", report.summaryText)
        assertEquals(
            "Clean · 0.0% loss · Calibrated",
            RecordingQualityEvaluator.extractSummaryFromJson(report.toJson())
        )
    }

    @Test
    fun uncalibratedGlove_triggersWarn() {
        val left = makeSamples(count = 100)
        val report = RecordingQualityEvaluator.evaluate(
            samplingHz = 50,
            durationMs = 2_000L,
            leftCalibrationFlags = 0x04, // IMU present, flex/IMU uncalibrated
            rightCalibrationFlags = null,
            leftSamples = left,
            rightSamples = null
        )

        assertEquals(QualityStatus.WARN, report.status)
        assertTrue(report.issues.any { it.contains("flex uncalibrated", ignoreCase = true) })
        assertTrue(report.issues.any { it.contains("IMU uncalibrated", ignoreCase = true) })
    }

    @Test
    fun flatFlexChannel_triggersWarn() {
        val left = makeSamples(count = 50, flatChannelIndex = 2)
        val report = RecordingQualityEvaluator.evaluate(
            samplingHz = 50,
            durationMs = 1_000L,
            leftCalibrationFlags = 0x07,
            rightCalibrationFlags = null,
            leftSamples = left,
            rightSamples = null
        )

        assertEquals(QualityStatus.WARN, report.status)
        assertTrue(report.issues.any { it.contains("1 finger flat", ignoreCase = true) })
    }

    @Test
    fun moderateLossAndHeavyLoss_classifyWarnAndPoor() {
        val warnSamples = makeSamples(count = 100, seqGapAt = 20) // 5 lost / 105 = 4.76%
        val warnReport = RecordingQualityEvaluator.evaluate(
            samplingHz = 50,
            durationMs = 2_000L,
            leftCalibrationFlags = 0x07,
            rightCalibrationFlags = null,
            leftSamples = warnSamples,
            rightSamples = null
        )
        assertEquals(QualityStatus.WARN, warnReport.status)

        val poorSamples = makeSamples(count = 20, seqGapAt = 10) // 5/25 = 20% + low coverage
        val poorReport = RecordingQualityEvaluator.evaluate(
            samplingHz = 50,
            durationMs = 2_000L,
            leftCalibrationFlags = 0x07,
            rightCalibrationFlags = null,
            leftSamples = poorSamples,
            rightSamples = null
        )
        assertEquals(QualityStatus.POOR, poorReport.status)
    }

    @Test
    fun emptyRequiredHandOrRawMode_isPoor() {
        val emptyReport = RecordingQualityEvaluator.evaluate(
            samplingHz = 50,
            durationMs = 2_000L,
            leftCalibrationFlags = 0x07,
            rightCalibrationFlags = 0x07,
            leftSamples = emptyList(),
            rightSamples = makeSamples(100)
        )
        assertEquals(QualityStatus.POOR, emptyReport.status)

        val rawReport = RecordingQualityEvaluator.evaluate(
            samplingHz = 50,
            durationMs = 2_000L,
            leftCalibrationFlags = 0x0F, // bit 3 raw mode set
            rightCalibrationFlags = null,
            leftSamples = makeSamples(100),
            rightSamples = null
        )
        assertEquals(QualityStatus.POOR, rawReport.status)
        assertTrue(rawReport.issues.any { it.contains("raw mode", ignoreCase = true) })
    }
}
