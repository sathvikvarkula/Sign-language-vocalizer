package com.example.features.recognition

import com.example.core.models.GloveDataPacket

/**
 * Metadata loaded from model_meta.json describing expected window features, labels,
 * normalization stats, and confidence thresholds for on-device gesture recognition.
 */
data class ModelMeta(
    val version: String,
    val labels: List<String>,
    val windowLength: Int,
    val channelOrder: List<String>,
    val featureNames: List<String>,
    val inputShape: List<Int>,
    val unknownThreshold: Float = 0.80f,
    val samplingHz: Int = 50,
    val handsMode: String = "both",
    val stride: Int = 12,
    val channelMeans: List<Float> = emptyList(),
    val channelStds: List<Float> = emptyList(),
    val valAccuracy: Float? = null,
    val testAccuracy: Float? = null
)

data class ClassProbability(
    val label: String,
    val probability: Float
)

data class ClassificationResult(
    val label: String,
    val confidence: Float,
    val isUnknown: Boolean,
    val topProbabilities: List<ClassProbability> = emptyList()
)

/**
 * Swappable classifier contract for Phase 7+ (supports TFLite or pure-Kotlin exported models).
 */
interface GestureClassifier {
    val isLoaded: Boolean
    suspend fun load(modelPath: String, meta: ModelMeta): Result<Unit>
    fun classify(windowFrames: List<GloveDataPacket>): ClassificationResult
    fun close()
}
