package com.example.features.dataset

import com.example.core.data.db.RecordingEntity
import com.example.core.data.db.SampleEntity
import org.junit.Assert.assertEquals
import org.junit.Test

class CsvFormatterTest {

    @Test
    fun headerHasExpected26Columns() {
        val columns = CsvFormatter.HEADER.split(",")
        assertEquals(26, columns.size)
        assertEquals("recording_id", columns.first())
        assertEquals("gz_dps", columns.last())
    }

    @Test
    fun escapeCsv_quotesCommasAndDoublesQuotes() {
        assertEquals("Hello", CsvFormatter.escapeCsv("Hello"))
        assertEquals("\"Hello, world\"", CsvFormatter.escapeCsv("Hello, world"))
        assertEquals("\"Say \"\"Hi\"\"\"", CsvFormatter.escapeCsv("Say \"Hi\""))
    }

    @Test
    fun formatSampleRow_selectsCorrectCalibrationFlagsAndFormatsValues() {
        val recording = RecordingEntity(
            id = "rec-1",
            label = "Thank, \"you\"",
            repetitionIndex = 2,
            createdAtMs = 1_700_000_000_000L,
            samplingHz = 50,
            durationMs = 3_000L,
            devices = "L+R",
            leftCalibrationFlags = 23,
            rightCalibrationFlags = 7,
            qualityStatus = "good",
            qualityMetricsJson = "{}",
            appVersion = "1.0"
        )
        val rightSample = SampleEntity(
            id = 1L,
            recordingId = "rec-1",
            deviceSide = "R",
            sampleNo = 4,
            seq = 259L,
            deviceTMsUnwrapped = 65_600L,
            phoneTimeUs = 987_654_321L,
            flexThumb = 120,
            flexIndex = 240,
            flexMiddle = 360,
            flexRing = 480,
            flexLittle = 600,
            pitchDeg = -12.34f,
            rollDeg = 45.67f,
            axG = 0.0123f,
            ayG = -0.9876f,
            azG = 0.5000f,
            gxDps = 1.25f,
            gyDps = -2.50f,
            gzDps = 0.00f
        )

        val row = CsvFormatter.formatSampleRow(recording, rightSample)
        val expected =
            "rec-1,\"Thank, \"\"you\"\"\",2,L+R,50,3000,good,7,R,4,259,65600,987654321," +
                "120,240,360,480,600,-12.34,45.67,0.0123,-0.9876,0.5000,1.25,-2.50,0.00"
        assertEquals(expected, row)
    }
}
