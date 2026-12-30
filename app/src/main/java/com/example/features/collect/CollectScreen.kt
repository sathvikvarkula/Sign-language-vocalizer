package com.example.features.collect

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.FiberManualRecord
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.ScreenLockPortrait
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.ble.GloveUuids
import com.example.core.data.HandsSelection
import com.example.features.monitor.SignVocalUiState
import com.example.ui.theme.LiveValueTextStyle
import com.example.ui.theme.LocalSignVocalColors
import com.example.ui.theme.MediumNumericTextStyle
import com.example.ui.theme.TabularBodyTextStyle
import com.example.ui.theme.TabularCaptionTextStyle
import java.util.Locale

@Composable
fun CollectScreen(
    uiState: SignVocalUiState,
    onGestureNameChange: (String) -> Unit,
    onDurationChange: (Int?) -> Unit,
    onRepetitionsChange: (Int) -> Unit,
    onSamplingRateChange: (Int) -> Unit,
    onHandsChange: (HandsSelection) -> Unit,
    onStartRecording: () -> Unit,
    onStopManualRecording: () -> Unit,
    onCancelRecording: () -> Unit,
    onRepeatLast: () -> Unit,
    modifier: Modifier = Modifier
) {
    val collect = uiState.collect
    val customColors = LocalSignVocalColors.current
    val preflight = RecordingValidator.validateStart(
        gestureName = collect.gestureName,
        handsSelection = collect.handsSelection,
        leftGlove = uiState.leftGlove,
        rightGlove = uiState.rightGlove
    )
    val anyRawMode = uiState.leftGlove.latestStatus?.isRawMode == true ||
        uiState.rightGlove.latestStatus?.isRawMode == true

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (anyRawMode) {
            item {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    color = customColors.accentTerracottaContainer,
                    border = BorderStroke(1.dp, customColors.accentTerracotta)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.WarningAmber,
                            contentDescription = null,
                            tint = customColors.onAccentTerracottaContainer,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = stringResource(R.string.raw_mode_warning),
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = customColors.onAccentTerracottaContainer
                        )
                    }
                }
            }
        }

        if (collect.isActiveSession) {
            item {
                ActiveRecordingCard(
                    collect = collect,
                    onStopManual = onStopManualRecording,
                    onCancel = onCancelRecording
                )
            }
        } else {
            item {
                RecordingSetupCard(
                    collect = collect,
                    preflight = preflight,
                    onGestureNameChange = onGestureNameChange,
                    onDurationChange = onDurationChange,
                    onRepetitionsChange = onRepetitionsChange,
                    onSamplingRateChange = onSamplingRateChange,
                    onHandsChange = onHandsChange,
                    onStartRecording = onStartRecording
                )
            }
        }

        if (collect.lastSavedSummary != null || collect.savedCountForGesture > 0) {
            item {
                SessionSummaryCard(
                    collect = collect,
                    canRepeatLast = collect.lastSavedSummary != null &&
                        preflight is RecordingPreflightResult.Ready &&
                        collect.phase != RecordingPhase.SAVING,
                    onRepeatLast = onRepeatLast
                )
            }
        }
    }
}

@Composable
private fun ActiveRecordingCard(
    collect: CollectUiState,
    onStopManual: () -> Unit,
    onCancel: () -> Unit
) {
    val customColors = LocalSignVocalColors.current
    val maxDurationMs = (collect.durationSeconds?.times(1000L))
        ?: RecordingValidator.MAX_MANUAL_DURATION_MS
    val progressFraction = when (collect.phase) {
        RecordingPhase.RECORDING -> (collect.recordingElapsedMs.toFloat() / maxDurationMs.toFloat()).coerceIn(0f, 1f)
        RecordingPhase.SAVING -> 1f
        else -> 0f
    }

    val leftCountText = if (collect.handsSelection == HandsSelection.RIGHT_ONLY) "--" else collect.liveLeftPacketCount.toString()
    val rightCountText = if (collect.handsSelection == HandsSelection.LEFT_ONLY) "--" else collect.liveRightPacketCount.toString()

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            1.5.dp,
            if (collect.phase == RecordingPhase.RECORDING) {
                customColors.accentTerracotta
            } else {
                MaterialTheme.colorScheme.primary
            }
        )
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
                    text = collect.gestureName.trim(),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.primaryContainer
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ScreenLockPortrait,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = "Screen awake",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            maxLines = 1
                        )
                    }
                }
            }

            Text(
                text = "Repetition ${collect.currentRepetition} of ${collect.repetitions}",
                style = TabularBodyTextStyle,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )

            when (collect.phase) {
                RecordingPhase.COUNTDOWN -> {
                    Text(
                        text = collect.countdownSecondsLeft.toString(),
                        style = LiveValueTextStyle,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1
                    )
                    Text(
                        text = "Get ready...",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                RecordingPhase.RECORDING -> {
                    val elapsedSec = String.format(Locale.US, "%.1f s", collect.recordingElapsedMs / 1000.0)
                    val targetText = if (collect.isManualDuration) "max 10 s" else "${collect.durationSeconds} s"
                    Text(
                        text = "$elapsedSec / $targetText",
                        style = LiveValueTextStyle,
                        color = customColors.accentTerracotta,
                        maxLines = 1
                    )
                    LinearProgressIndicator(
                        progress = { progressFraction },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(10.dp)
                            .clip(RoundedCornerShape(5.dp)),
                        color = customColors.accentTerracotta,
                        trackColor = MaterialTheme.colorScheme.surfaceVariant
                    )
                }

                RecordingPhase.SAVING -> {
                    Text(
                        text = "Saving...",
                        style = LiveValueTextStyle,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1
                    )
                    LinearProgressIndicator(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(8.dp)
                            .clip(RoundedCornerShape(4.dp))
                    )
                }

                RecordingPhase.IDLE -> Unit
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
                ) {
                    Column(modifier = Modifier.padding(10.dp)) {
                        Text(
                            text = "Left samples",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1
                        )
                        Text(
                            text = leftCountText,
                            style = MediumNumericTextStyle,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1
                        )
                    }
                }
                Surface(
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
                ) {
                    Column(modifier = Modifier.padding(10.dp)) {
                        Text(
                            text = "Right samples",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1
                        )
                        Text(
                            text = rightCountText,
                            style = MediumNumericTextStyle,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1
                        )
                    }
                }
            }

            if (collect.phase == RecordingPhase.RECORDING && collect.isManualDuration) {
                Button(
                    onClick = onStopManual,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .testTag("collect_stop_button"),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = customColors.accentTerracotta,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    )
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Stop,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Stop",
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            OutlinedButton(
                onClick = onCancel,
                enabled = collect.phase != RecordingPhase.SAVING,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("collect_cancel_button"),
                shape = RoundedCornerShape(12.dp)
            ) {
                Text(
                    text = "Cancel",
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun RecordingSetupCard(
    collect: CollectUiState,
    preflight: RecordingPreflightResult,
    onGestureNameChange: (String) -> Unit,
    onDurationChange: (Int?) -> Unit,
    onRepetitionsChange: (Int) -> Unit,
    onSamplingRateChange: (Int) -> Unit,
    onHandsChange: (HandsSelection) -> Unit,
    onStartRecording: () -> Unit
) {
    val customColors = LocalSignVocalColors.current
    val durationOptions: List<Pair<Int?, String>> = listOf(
        2 to "2 s",
        3 to "3 s",
        5 to "5 s",
        null to "Manual"
    )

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
            Text(
                text = "Record gesture",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1
            )

            OutlinedTextField(
                value = collect.gestureName,
                onValueChange = onGestureNameChange,
                label = { Text("Gesture name", maxLines = 1) },
                placeholder = { Text("e.g. Hello", maxLines = 1) },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("gesture_name_input"),
                shape = RoundedCornerShape(12.dp)
            )

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Hands used",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    HandsSelection.entries.forEach { option ->
                        FilterChip(
                            selected = collect.handsSelection == option,
                            onClick = { onHandsChange(option) },
                            label = {
                                Text(
                                    text = option.label,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis
                                )
                            },
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp),
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primary,
                                selectedLabelColor = MaterialTheme.colorScheme.onPrimary
                            )
                        )
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Duration (Manual stops at 10 s max)",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    durationOptions.forEach { (sec, label) ->
                        FilterChip(
                            selected = collect.durationSeconds == sec,
                            onClick = { onDurationChange(sec) },
                            label = {
                                Text(
                                    text = label,
                                    style = TabularCaptionTextStyle,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis
                                )
                            },
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp),
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primary,
                                selectedLabelColor = MaterialTheme.colorScheme.onPrimary
                            )
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Repetitions",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    IconButton(
                        onClick = { onRepetitionsChange((collect.repetitions - 1).coerceAtLeast(1)) },
                        enabled = collect.repetitions > 1,
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Remove,
                            contentDescription = "Decrease repetitions"
                        )
                    }
                    Text(
                        text = collect.repetitions.toString(),
                        style = MediumNumericTextStyle,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1
                    )
                    IconButton(
                        onClick = { onRepetitionsChange((collect.repetitions + 1).coerceAtMost(50)) },
                        enabled = collect.repetitions < 50,
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = "Increase repetitions"
                        )
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Sampling rate",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    GloveUuids.ALLOWED_STREAM_RATES_HZ.forEach { hz ->
                        FilterChip(
                            selected = collect.samplingHz == hz,
                            onClick = { onSamplingRateChange(hz) },
                            label = {
                                Text(
                                    text = "$hz Hz",
                                    style = TabularBodyTextStyle,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            },
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp),
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primary,
                                selectedLabelColor = MaterialTheme.colorScheme.onPrimary
                            )
                        )
                    }
                }
            }

            Button(
                onClick = onStartRecording,
                enabled = preflight is RecordingPreflightResult.Ready,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag("collect_start_button"),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                )
            ) {
                Icon(
                    imageVector = Icons.Rounded.FiberManualRecord,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Start",
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (preflight is RecordingPreflightResult.Blocked) {
                Text(
                    text = preflight.reason,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun SessionSummaryCard(
    collect: CollectUiState,
    canRepeatLast: Boolean,
    onRepeatLast: () -> Unit
) {
    val customColors = LocalSignVocalColors.current
    val last = collect.lastSavedSummary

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
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Saved for gesture",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1
                )
                Text(
                    text = "${collect.savedCountForGesture} reps",
                    style = TabularBodyTextStyle,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1
                )
            }

            if (last != null) {
                Text(
                    text = "Last rep #${last.repetitionIndex}: Left ${last.leftSampleCount}, Right ${last.rightSampleCount} samples",
                    style = TabularCaptionTextStyle,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                OutlinedButton(
                    onClick = onRepeatLast,
                    enabled = canRepeatLast,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("collect_repeat_last_button"),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Replay,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Repeat last",
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}
