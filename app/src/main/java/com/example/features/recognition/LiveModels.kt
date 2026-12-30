package com.example.features.recognition

data class SpokenHistoryItem(
    val id: Long,
    val label: String,
    val confidence: Float,
    val timestampMs: Long
)

data class LiveUiState(
    val modelState: StoredModelState = StoredModelState(),
    val isListening: Boolean = false,
    val predictionLabel: String? = null,
    val predictionConfidence: Float? = null,
    val isUnknown: Boolean = false,
    val topProbabilities: List<ClassProbability> = emptyList(),
    val spokenHistory: List<SpokenHistoryItem> = emptyList(),
    val lastSpokenLabel: String? = null,
    val ttsReady: Boolean = false,
    val ttsError: String? = null,
    val statusMessage: String? = null
)
