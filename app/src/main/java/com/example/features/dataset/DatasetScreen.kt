package com.example.features.dataset

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.FactCheck
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.IosShare
import androidx.compose.material.icons.rounded.RadioButtonChecked
import androidx.compose.material.icons.rounded.SaveAlt
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ui.theme.LocalSignVocalColors
import com.example.ui.theme.TabularBodyTextStyle
import com.example.ui.theme.TabularCaptionTextStyle
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun DatasetScreen(
    dataset: DatasetUiState,
    onSelectLabelFilter: (String?) -> Unit,
    onSelectQualityFilter: (QualityStatus?) -> Unit,
    onShareCsv: (String?) -> Unit,
    onSaveCsv: (String?) -> Unit,
    onInspectRecording: (DatasetRecordingItem) -> Unit,
    onDismissInspect: () -> Unit,
    onDeleteRecording: (String) -> Unit,
    onDeleteGesture: (String) -> Unit,
    onGoToCollect: () -> Unit,
    modifier: Modifier = Modifier
) {
    var pendingDeleteRecording by remember { mutableStateOf<DatasetRecordingItem?>(null) }
    var pendingDeleteGesture by rememberSaveable { mutableStateOf<String?>(null) }

    if (dataset.recordings.isEmpty()) {
        EmptyDatasetView(
            onGoToCollect = onGoToCollect,
            modifier = modifier
        )
        return
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            DatasetSummaryCard(
                dataset = dataset,
                onSelectQualityFilter = onSelectQualityFilter,
                onShareCsv = { onShareCsv(dataset.selectedLabelFilter) },
                onSaveCsv = { onSaveCsv(dataset.selectedLabelFilter) }
            )
        }

        item {
            GestureFilterBar(
                totalCount = dataset.totalRecordings,
                groups = dataset.gestureGroups,
                selectedLabel = dataset.selectedLabelFilter,
                onSelectLabel = onSelectLabelFilter
            )
        }

        val activeLabel = dataset.selectedLabelFilter
        if (activeLabel != null) {
            item {
                FilteredGestureActionsRow(
                    label = activeLabel,
                    count = dataset.filteredRecordings.size,
                    onDeleteGesture = { pendingDeleteGesture = activeLabel }
                )
            }
        }

        if (dataset.filteredRecordings.isEmpty()) {
            item {
                NoMatchingRecordingsCard(
                    onClearFilters = {
                        onSelectLabelFilter(null)
                        onSelectQualityFilter(null)
                    }
                )
            }
        } else {
            items(
                items = dataset.filteredRecordings,
                key = { it.id }
            ) { item ->
                RecordingItemCard(
                    item = item,
                    onInspect = { onInspectRecording(item) },
                    onDelete = { pendingDeleteRecording = item }
                )
            }
        }
    }

    val inspected = dataset.inspectedRecording
    if (inspected != null) {
        RecordingInspectDialog(
            item = inspected,
            report = dataset.inspectedReport,
            isLoading = dataset.isInspectLoading,
            onDismiss = onDismissInspect
        )
    }

    val toDelete = pendingDeleteRecording
    if (toDelete != null) {
        AlertDialog(
            onDismissRequest = { pendingDeleteRecording = null },
            containerColor = MaterialTheme.colorScheme.surface,
            titleContentColor = MaterialTheme.colorScheme.onSurface,
            textContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
            title = {
                Text(
                    text = "Delete recording?",
                    style = MaterialTheme.typography.titleMedium
                )
            },
            text = {
                Text(
                    text = "Remove '${toDelete.label}' rep #${toDelete.repetitionIndex} and its ${toDelete.totalSamples} sensor samples?",
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingDeleteRecording = null
                        onDeleteRecording(toDelete.id)
                    },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text(
                        text = "Delete",
                        color = MaterialTheme.colorScheme.error,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { pendingDeleteRecording = null },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text(
                        text = "Cancel",
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        )
    }

    val gestureToDelete = pendingDeleteGesture
    if (gestureToDelete != null) {
        AlertDialog(
            onDismissRequest = { pendingDeleteGesture = null },
            containerColor = MaterialTheme.colorScheme.surface,
            titleContentColor = MaterialTheme.colorScheme.onSurface,
            textContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
            title = {
                Text(
                    text = "Delete gesture?",
                    style = MaterialTheme.typography.titleMedium
                )
            },
            text = {
                Text(
                    text = "Delete all recordings and samples for '$gestureToDelete'? This cannot be undone.",
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingDeleteGesture = null
                        onDeleteGesture(gestureToDelete)
                    },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text(
                        text = "Delete all",
                        color = MaterialTheme.colorScheme.error,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { pendingDeleteGesture = null },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text(
                        text = "Cancel",
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        )
    }
}

@Composable
private fun EmptyDatasetView(
    onGoToCollect: () -> Unit,
    modifier: Modifier = Modifier
) {
    val customColors = LocalSignVocalColors.current
    Column(
        modifier = modifier.fillMaxSize(),
        verticalArrangement = Arrangement.Top
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, customColors.cardBorder)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(18.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.FolderOpen,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(38.dp)
                )
                Text(
                    text = stringResource(R.string.dataset_empty_message),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Button(
                    onClick = onGoToCollect,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .testTag("dataset_empty_collect_button"),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    )
                ) {
                    Icon(
                        imageVector = Icons.Rounded.RadioButtonChecked,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.action_go_to_collect),
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun DatasetSummaryCard(
    dataset: DatasetUiState,
    onSelectQualityFilter: (QualityStatus?) -> Unit,
    onShareCsv: () -> Unit,
    onSaveCsv: () -> Unit
) {
    val customColors = LocalSignVocalColors.current
    val scopeCount = dataset.filteredRecordings.size
    val scopeText = if (dataset.selectedLabelFilter != null) {
        "Scope: '${dataset.selectedLabelFilter}' ($scopeCount)"
    } else {
        "Scope: All gestures (${dataset.totalRecordings})"
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, customColors.cardBorder)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "My dataset",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1
                )
                Text(
                    text = scopeText,
                    style = TabularCaptionTextStyle,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SummaryStatTile(
                    label = "Gestures",
                    value = dataset.totalGestures.toString(),
                    modifier = Modifier.weight(1f)
                )
                SummaryStatTile(
                    label = "Recordings",
                    value = dataset.totalRecordings.toString(),
                    modifier = Modifier.weight(1f)
                )
                SummaryStatTile(
                    label = "Samples",
                    value = dataset.totalSamples.toString(),
                    modifier = Modifier.weight(1f)
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                QualityFilterChip(
                    status = QualityStatus.GOOD,
                    count = dataset.goodCount,
                    selected = dataset.selectedQualityFilter == QualityStatus.GOOD,
                    onClick = {
                        val next = if (dataset.selectedQualityFilter == QualityStatus.GOOD) null else QualityStatus.GOOD
                        onSelectQualityFilter(next)
                    },
                    modifier = Modifier.weight(1f)
                )
                QualityFilterChip(
                    status = QualityStatus.WARN,
                    count = dataset.warnCount,
                    selected = dataset.selectedQualityFilter == QualityStatus.WARN,
                    onClick = {
                        val next = if (dataset.selectedQualityFilter == QualityStatus.WARN) null else QualityStatus.WARN
                        onSelectQualityFilter(next)
                    },
                    modifier = Modifier.weight(1f)
                )
                QualityFilterChip(
                    status = QualityStatus.POOR,
                    count = dataset.poorCount,
                    selected = dataset.selectedQualityFilter == QualityStatus.POOR,
                    onClick = {
                        val next = if (dataset.selectedQualityFilter == QualityStatus.POOR) null else QualityStatus.POOR
                        onSelectQualityFilter(next)
                    },
                    modifier = Modifier.weight(1f)
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = onShareCsv,
                    enabled = !dataset.isExporting && scopeCount > 0,
                    modifier = Modifier
                        .weight(1f)
                        .height(52.dp)
                        .testTag("dataset_share_csv_button"),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    )
                ) {
                    if (dataset.isExporting) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.IosShare,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Share CSV",
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                OutlinedButton(
                    onClick = onSaveCsv,
                    enabled = !dataset.isExporting && scopeCount > 0,
                    modifier = Modifier
                        .weight(1f)
                        .height(52.dp)
                        .testTag("dataset_save_csv_button"),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.SaveAlt,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Save CSV",
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun SummaryStatTile(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = value,
                style = TabularBodyTextStyle.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                softWrap = false
            )
        }
    }
}

@Composable
private fun QualityFilterChip(
    status: QualityStatus,
    count: Int,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val customColors = LocalSignVocalColors.current
    val container = when (status) {
        QualityStatus.GOOD -> customColors.successContainer
        QualityStatus.WARN -> customColors.warningContainer
        QualityStatus.POOR -> MaterialTheme.colorScheme.errorContainer
    }
    val textColor = when (status) {
        QualityStatus.GOOD -> customColors.onSuccessContainer
        QualityStatus.WARN -> customColors.onWarningContainer
        QualityStatus.POOR -> MaterialTheme.colorScheme.onErrorContainer
    }
    val borderColor = when {
        selected -> when (status) {
            QualityStatus.GOOD -> customColors.success
            QualityStatus.WARN -> customColors.warning
            QualityStatus.POOR -> MaterialTheme.colorScheme.error
        }
        else -> customColors.cardBorder
    }

    Surface(
        onClick = onClick,
        modifier = modifier.heightIn(min = 48.dp),
        shape = RoundedCornerShape(12.dp),
        color = if (selected) container else container.copy(alpha = 0.55f),
        border = BorderStroke(if (selected) 1.5.dp else 1.dp, borderColor)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp)
        ) {
            Text(
                text = "${status.label} $count",
                style = TabularCaptionTextStyle.copy(fontWeight = FontWeight.SemiBold),
                color = textColor,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun GestureFilterBar(
    totalCount: Int,
    groups: List<GestureGroupSummary>,
    selectedLabel: String?,
    onSelectLabel: (String?) -> Unit
) {
    LazyRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        item {
            FilterChip(
                selected = selectedLabel == null,
                onClick = { onSelectLabel(null) },
                label = {
                    Text(
                        text = "All ($totalCount)",
                        style = TabularCaptionTextStyle,
                        maxLines = 1,
                        softWrap = false
                    )
                },
                modifier = Modifier.heightIn(min = 48.dp),
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = MaterialTheme.colorScheme.primary,
                    selectedLabelColor = MaterialTheme.colorScheme.onPrimary
                )
            )
        }
        items(groups, key = { it.label }) { group ->
            FilterChip(
                selected = selectedLabel == group.label,
                onClick = { onSelectLabel(if (selectedLabel == group.label) null else group.label) },
                label = {
                    Text(
                        text = "${group.label} (${group.count})",
                        style = TabularCaptionTextStyle,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                modifier = Modifier.heightIn(min = 48.dp),
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = MaterialTheme.colorScheme.primary,
                    selectedLabelColor = MaterialTheme.colorScheme.onPrimary
                )
            )
        }
    }
}

@Composable
private fun FilteredGestureActionsRow(
    label: String,
    count: Int,
    onDeleteGesture: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = "$label · $count reps",
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onBackground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        TextButton(
            onClick = onDeleteGesture,
            modifier = Modifier.heightIn(min = 48.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.DeleteOutline,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.error,
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(4.dp))
            Text(
                text = "Delete gesture",
                color = MaterialTheme.colorScheme.error,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun NoMatchingRecordingsCard(
    onClearFilters: () -> Unit
) {
    val customColors = LocalSignVocalColors.current
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, customColors.cardBorder)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = "No recordings match the active filter.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            OutlinedButton(
                onClick = onClearFilters,
                modifier = Modifier.heightIn(min = 48.dp),
                shape = RoundedCornerShape(12.dp)
            ) {
                Text(
                    text = "Clear filters",
                    maxLines = 1,
                    softWrap = false
                )
            }
        }
    }
}

@Composable
private fun RecordingItemCard(
    item: DatasetRecordingItem,
    onInspect: () -> Unit,
    onDelete: () -> Unit
) {
    val customColors = LocalSignVocalColors.current
    val dateFormat = remember { SimpleDateFormat("MMM d, HH:mm", Locale.getDefault()) }
    val dateText = remember(item.createdAtMs) { dateFormat.format(Date(item.createdAtMs)) }
    val durationSec = String.format(Locale.US, "%.1f s", item.durationMs / 1000.0)

    val badgeContainer = when (item.qualityStatus) {
        QualityStatus.GOOD -> customColors.successContainer
        QualityStatus.WARN -> customColors.warningContainer
        QualityStatus.POOR -> MaterialTheme.colorScheme.errorContainer
    }
    val badgeText = when (item.qualityStatus) {
        QualityStatus.GOOD -> customColors.onSuccessContainer
        QualityStatus.WARN -> customColors.onWarningContainer
        QualityStatus.POOR -> MaterialTheme.colorScheme.onErrorContainer
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("recording_card_${item.id}"),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, customColors.cardBorder)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "${item.label} · Rep #${item.repetitionIndex}",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "$dateText · ${item.devices} · $durationSec · ${item.samplingHz} Hz",
                        style = TabularCaptionTextStyle,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = badgeContainer
                ) {
                    Text(
                        text = item.qualityStatus.label,
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = badgeText,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = item.qualitySummary,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "L ${item.leftSampleCount} · R ${item.rightSampleCount}",
                    style = TabularCaptionTextStyle,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    softWrap = false
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onInspect,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("inspect_recording_${item.id}"),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.FactCheck,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Inspect",
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                OutlinedButton(
                    onClick = onDelete,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("delete_recording_${item.id}"),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Delete",
                        color = MaterialTheme.colorScheme.error,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun RecordingInspectDialog(
    item: DatasetRecordingItem,
    report: RecordingQualityReport?,
    isLoading: Boolean,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        titleContentColor = MaterialTheme.colorScheme.onSurface,
        textContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        title = {
            Text(
                text = "${item.label} · Rep #${item.repetitionIndex}",
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        },
        text = {
            if (isLoading || report == null) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                    Text(
                        text = "Checking recorded samples...",
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            } else {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "Quality: ${report.status.label} — ${report.summaryText}",
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface
                    )

                    report.left?.let { left ->
                        HandMetricsBlock(title = "Left glove", metrics = left)
                    }
                    report.right?.let { right ->
                        HandMetricsBlock(title = "Right glove", metrics = right)
                    }

                    if (report.issues.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = "Findings",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            report.issues.forEach { issue ->
                                Text(
                                    text = "• $issue",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text(
                    text = "Close",
                    maxLines = 1,
                    softWrap = false
                )
            }
        }
    )
}

@Composable
private fun HandMetricsBlock(
    title: String,
    metrics: HandQualityMetrics
) {
    val actualHzText = metrics.actualHz?.let { String.format(Locale.US, "%.1f Hz", it) } ?: "--"
    val lossText = String.format(Locale.US, "%.1f%% (%d lost)", metrics.lossPercent, metrics.lostPackets)
    val calText = when {
        metrics.flexCalibrated == null -> "Unknown"
        metrics.flexCalibrated && metrics.imuCalibrated == true -> "Flex + IMU"
        metrics.flexCalibrated -> "Flex only"
        metrics.imuCalibrated == true -> "IMU only"
        else -> "Uncalibrated"
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.background
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = "Samples: ${metrics.sampleCount} (${metrics.completenessPercent}% target)",
                style = TabularCaptionTextStyle,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = "Rate: $actualHzText · Loss: $lossText",
                style = TabularCaptionTextStyle,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = "Calibration: $calText · Flat fingers: ${metrics.flatFlexCount}",
                style = TabularCaptionTextStyle,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
