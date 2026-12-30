package com.example.features.dataset

/**
 * Phase 5 UI models for the Dataset browser, quality verification, and CSV export.
 */
data class DatasetRecordingItem(
    val id: String,
    val label: String,
    val repetitionIndex: Int,
    val createdAtMs: Long,
    val samplingHz: Int,
    val durationMs: Long,
    val devices: String,
    val leftSampleCount: Int,
    val rightSampleCount: Int,
    val leftCalibrationFlags: Int?,
    val rightCalibrationFlags: Int?,
    val qualityStatus: QualityStatus,
    val qualitySummary: String
) {
    val totalSamples: Int get() = leftSampleCount + rightSampleCount
}

data class GestureGroupSummary(
    val label: String,
    val count: Int
)

data class DatasetUiState(
    val recordings: List<DatasetRecordingItem> = emptyList(),
    val selectedLabelFilter: String? = null,
    val selectedQualityFilter: QualityStatus? = null,
    val isExporting: Boolean = false,
    val inspectedRecording: DatasetRecordingItem? = null,
    val inspectedReport: RecordingQualityReport? = null,
    val isInspectLoading: Boolean = false
) {
    val gestureGroups: List<GestureGroupSummary>
        get() = recordings
            .groupBy { it.label }
            .map { (label, list) -> GestureGroupSummary(label = label, count = list.size) }
            .sortedBy { it.label.lowercase() }

    val filteredRecordings: List<DatasetRecordingItem>
        get() = recordings.filter { item ->
            val labelMatch = selectedLabelFilter == null || item.label == selectedLabelFilter
            val qualityMatch = selectedQualityFilter == null || item.qualityStatus == selectedQualityFilter
            labelMatch && qualityMatch
        }

    val totalGestures: Int get() = gestureGroups.size
    val totalRecordings: Int get() = recordings.size
    val totalSamples: Int get() = recordings.sumOf { it.totalSamples }
    val goodCount: Int get() = recordings.count { it.qualityStatus == QualityStatus.GOOD }
    val warnCount: Int get() = recordings.count { it.qualityStatus == QualityStatus.WARN }
    val poorCount: Int get() = recordings.count { it.qualityStatus == QualityStatus.POOR }
}
