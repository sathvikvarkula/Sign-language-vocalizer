package com.example.features.recognition

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.ModelTraining
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.features.monitor.SignVocalUiState
import com.example.ui.theme.LiveValueTextStyle
import com.example.ui.theme.LocalSignVocalColors
import com.example.ui.theme.TabularBodyTextStyle
import com.example.ui.theme.TabularCaptionTextStyle
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun LiveScreen(
    uiState: SignVocalUiState,
    onPickTflite: () -> Unit,
    onPickMeta: () -> Unit,
    onRemoveModel: () -> Unit,
    onToggleListening: () -> Unit,
    onSpeakAgain: () -> Unit,
    onToggleTts: (Boolean) -> Unit,
    onClearHistory: () -> Unit,
    onGoToGloves: () -> Unit,
    modifier: Modifier = Modifier
) {
    val live = uiState.live
    val meta = live.modelState.meta
    val preflightBlocker = if (meta != null) {
        LiveRecognitionController.validateGlovesForMeta(meta, uiState.leftGlove, uiState.rightGlove)
    } else null

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            LivePredictionCard(
                live = live,
                ttsEnabled = uiState.settings.ttsEnabled,
                confidenceThreshold = uiState.settings.confidenceThreshold,
                preflightBlocker = preflightBlocker,
                onToggleListening = onToggleListening,
                onSpeakAgain = onSpeakAgain,
                onToggleTts = onToggleTts,
                onGoToGloves = onGoToGloves
            )
        }

        item {
            ModelImportCard(
                modelState = live.modelState,
                onPickTflite = onPickTflite,
                onPickMeta = onPickMeta,
                onRemoveModel = onRemoveModel
            )
        }

        if (live.spokenHistory.isNotEmpty()) {
            item {
                SpokenHistoryCard(
                    history = live.spokenHistory,
                    onClearHistory = onClearHistory
                )
            }
        }
    }
}

@Composable
private fun LivePredictionCard(
    live: LiveUiState,
    ttsEnabled: Boolean,
    confidenceThreshold: Float,
    preflightBlocker: String?,
    onToggleListening: () -> Unit,
    onSpeakAgain: () -> Unit,
    onToggleTts: (Boolean) -> Unit,
    onGoToGloves: () -> Unit
) {
    val customColors = LocalSignVocalColors.current
    val modelReady = live.modelState.isReady

    val displayLabel = when {
        !live.isListening -> "--"
        live.predictionLabel == null -> "Listening..."
        else -> live.predictionLabel
    }
    val confPct = live.predictionConfidence?.let { "${(it * 100f).roundToInt()}%" } ?: "--"
    val confProgress = (live.predictionConfidence ?: 0f).coerceIn(0f, 1f)

    val labelColor = when {
        !live.isListening || live.predictionLabel == null -> MaterialTheme.colorScheme.onSurfaceVariant
        live.isUnknown -> customColors.onWarningContainer
        else -> MaterialTheme.colorScheme.primary
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            width = if (live.isListening && !live.isUnknown && live.predictionLabel != null) 1.5.dp else 1.dp,
            color = if (live.isListening && !live.isUnknown && live.predictionLabel != null) {
                MaterialTheme.colorScheme.primary
            } else {
                customColors.cardBorder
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
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.GraphicEq,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "Live recognition",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1
                    )
                }

                Text(
                    text = "Cutoff ${(confidenceThreshold * 100f).roundToInt()}%",
                    style = TabularCaptionTextStyle,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Bottom
                ) {
                    Text(
                        text = displayLabel,
                        style = LiveValueTextStyle,
                        color = labelColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = confPct,
                        style = TabularBodyTextStyle.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1
                    )
                }

                LinearProgressIndicator(
                    progress = { if (live.isListening) confProgress else 0f },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(10.dp)
                        .clip(RoundedCornerShape(5.dp)),
                    color = if (live.isUnknown) customColors.warning else MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.surfaceVariant
                )

                val subStatus = when {
                    !modelReady -> "Import model.tflite and model_meta.json below to enable live recognition."
                    live.isListening && live.statusMessage != null -> live.statusMessage
                    preflightBlocker != null -> preflightBlocker
                    live.isListening -> "Streaming window active."
                    else -> "Ready. Tap Start live when wearing calibrated gloves."
                }
                Text(
                    text = subStatus,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (live.isListening && live.topProbabilities.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    live.topProbabilities.forEach { entry ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = entry.label,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = "${(entry.probability * 100f).roundToInt()}%",
                                style = TabularCaptionTextStyle,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1
                            )
                        }
                    }
                }
            }

            val canStart = modelReady && preflightBlocker == null
            Button(
                onClick = onToggleListening,
                enabled = live.isListening || canStart,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag("live_toggle_button"),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (live.isListening) {
                        customColors.accentTerracotta
                    } else {
                        MaterialTheme.colorScheme.primary
                    },
                    contentColor = MaterialTheme.colorScheme.onPrimary
                )
            ) {
                Icon(
                    imageVector = if (live.isListening) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (live.isListening) "Stop live" else "Start live",
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (modelReady && preflightBlocker != null && !live.isListening &&
                preflightBlocker.contains("streaming", ignoreCase = true)
            ) {
                OutlinedButton(
                    onClick = onGoToGloves,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text(
                        text = stringResource(R.string.action_go_to_gloves),
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onSpeakAgain,
                    enabled = live.ttsReady && ttsEnabled &&
                        (live.lastSpokenLabel != null || (live.predictionLabel != null && !live.isUnknown)),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("live_speak_again_button"),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.VolumeUp,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Speak again",
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                FilterChip(
                    selected = ttsEnabled,
                    onClick = { onToggleTts(!ttsEnabled) },
                    leadingIcon = {
                        Icon(
                            imageVector = if (ttsEnabled) {
                                Icons.AutoMirrored.Rounded.VolumeUp
                            } else {
                                Icons.AutoMirrored.Rounded.VolumeOff
                            },
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    },
                    label = {
                        Text(
                            text = if (ttsEnabled) "Voice on" else "Muted",
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("live_voice_chip"),
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                        selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                )
            }

            if (live.ttsError != null) {
                Text(
                    text = live.ttsError,
                    style = MaterialTheme.typography.bodySmall,
                    color = customColors.onWarningContainer
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ModelImportCard(
    modelState: StoredModelState,
    onPickTflite: () -> Unit,
    onPickMeta: () -> Unit,
    onRemoveModel: () -> Unit
) {
    val customColors = LocalSignVocalColors.current
    val meta = modelState.meta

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
                    text = "ML model",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1
                )
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = if (modelState.isReady) {
                        customColors.successContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceVariant
                    }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = if (modelState.isReady) {
                                Icons.Rounded.CheckCircle
                            } else {
                                Icons.Rounded.WarningAmber
                            },
                            contentDescription = null,
                            tint = if (modelState.isReady) {
                                customColors.onSuccessContainer
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = if (modelState.isReady) "Ready" else "Not loaded",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (modelState.isReady) {
                                customColors.onSuccessContainer
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            maxLines = 1
                        )
                    }
                }
            }

            Text(
                text = "Import model.tflite and model_meta.json produced by ml/train_signvocal.py.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onPickTflite,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("pick_tflite_button"),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ModelTraining,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Pick .tflite",
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                OutlinedButton(
                    onClick = onPickMeta,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("pick_meta_button"),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Description,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Pick meta",
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Text(
                text = "Model: ${modelState.tfliteFileName ?: "--"} · Meta: ${modelState.metaFileName ?: "--"}",
                style = TabularCaptionTextStyle,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            if (modelState.statusNote != null) {
                Text(
                    text = modelState.statusNote,
                    style = MaterialTheme.typography.bodySmall,
                    color = customColors.onWarningContainer
                )
            }

            if (meta != null) {
                val accText = meta.testAccuracy?.let { " · Test ${(it * 100f).roundToInt()}%" }
                    ?: meta.valAccuracy?.let { " · Val ${(it * 100f).roundToInt()}%" }
                    ?: ""
                Text(
                    text = "${meta.labels.size} gestures · ${meta.samplingHz} Hz · ${meta.handsMode} · Win ${meta.windowLength}$accText",
                    style = TabularCaptionTextStyle,
                    color = MaterialTheme.colorScheme.onSurface
                )

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    meta.labels.forEach { label ->
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
                        ) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                maxLines = 1,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
            }

            if (modelState.tfliteFileName != null || modelState.metaFileName != null) {
                TextButton(
                    onClick = onRemoveModel,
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
                        text = "Remove model",
                        color = MaterialTheme.colorScheme.error,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }
    }
}

@Composable
private fun SpokenHistoryCard(
    history: List<SpokenHistoryItem>,
    onClearHistory: () -> Unit
) {
    val customColors = LocalSignVocalColors.current
    val timeFmt = remember { SimpleDateFormat("HH:mm:ss", Locale.getDefault()) }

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
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Spoken history",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1
                )
                TextButton(
                    onClick = onClearHistory,
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text(
                        text = "Clear",
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }

            history.forEach { item ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = item.label,
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = "${(item.confidence * 100f).roundToInt()}% · ${timeFmt.format(Date(item.timestampMs))}",
                        style = TabularCaptionTextStyle,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }
    }
}
