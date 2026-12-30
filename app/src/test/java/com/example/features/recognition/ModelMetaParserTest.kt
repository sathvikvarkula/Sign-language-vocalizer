package com.example.features.recognition

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ModelMetaParserTest {

    private val fields = listOf(
        "flex_thumb", "flex_index", "flex_middle", "flex_ring", "flex_little",
        "pitch_deg", "roll_deg", "ax_g", "ay_g", "az_g", "gx_dps", "gy_dps", "gz_dps"
    )

    @Test
    fun parseValidPythonExportedMeta_succeeds() {
        val channels = fields.map { "L_$it" } + fields.map { "R_$it" }
        val channelJson = channels.joinToString(",") { "\"$it\"" }
        val zeros = (1..26).joinToString(",") { "0.0" }
        val ones = (1..26).joinToString(",") { "1.0" }

        val json = """
            {
              "version": "1.0",
              "modelType": "sequence_cnn_v1",
              "labels": ["Hello", "Thanks", "Yes"],
              "windowLength": 50,
              "stride": 12,
              "samplingHz": 50,
              "handsMode": "both",
              "channelOrder": [$channelJson],
              "featureNames": [$channelJson],
              "inputShape": [1, 50, 26],
              "channelMeans": [$zeros],
              "channelStds": [$ones],
              "unknownThreshold": 0.80,
              "trainingMetrics": {
                "valAccuracy": 0.92,
                "testAccuracy": 0.95
              }
            }
        """.trimIndent()

        val result = ModelMetaParser.parse(json)
        assertTrue(result.isSuccess)
        val meta = result.getOrThrow()
        assertEquals(listOf("Hello", "Thanks", "Yes"), meta.labels)
        assertEquals(50, meta.windowLength)
        assertEquals(50, meta.samplingHz)
        assertEquals("both", meta.handsMode)
        assertEquals(26, meta.channelOrder.size)
        assertEquals(0.80f, meta.unknownThreshold, 0.001f)
        assertEquals(0.95f, meta.testAccuracy ?: 0f, 0.001f)
    }

    @Test
    fun parseInvalidShapeOrChannels_failsCleanly() {
        val badShapeJson = """
            {
              "version": "1.0",
              "labels": ["Hello"],
              "windowLength": 50,
              "channelOrder": ["L_flex_thumb"],
              "inputShape": [1, 64, 1]
            }
        """.trimIndent()
        assertTrue(ModelMetaParser.parse(badShapeJson).isFailure)

        val badChannelJson = """
            {
              "version": "1.0",
              "labels": ["Hello"],
              "windowLength": 50,
              "channelOrder": ["X_unknown"],
              "inputShape": [1, 50, 1]
            }
        """.trimIndent()
        assertTrue(ModelMetaParser.parse(badChannelJson).isFailure)
    }
}
