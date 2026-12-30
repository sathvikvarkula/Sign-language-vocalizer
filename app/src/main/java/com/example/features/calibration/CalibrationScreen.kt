package com.example.features.calibration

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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BluetoothSearching
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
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
import com.example.core.models.FingerChannel
import com.example.core.models.GloveCalibrationState
import com.example.core.models.GloveSessionState
import com.example.core.models.GloveSide
import com.example.core.models.GloveStatusPacket
import com.example.features.monitor.SignVocalUiState
import com.example.ui.theme.LocalSignVocalColors
import com.example.ui.theme.TabularCaptionTextStyle

enum class CalibrationStep(
    val stepNumber: Int,
    val title: String,
    val instruction: String,
    val buttonLabel: String,
    val commandByte: Byte,
    val testTag: String
) {
    OPEN_HAND(
        stepNumber = 1,
        title = "Open hand",
        instruction = "Hold your hand flat and open for 2 seconds.",
        buttonLabel = "Calibrate open",
        commandByte = GloveUuids.CMD_CALIBRATE_OPEN,
        testTag = "cal_open_button"
    ),
    FIST(
        stepNumber = 2,
        title = "Tight fist",
        instruction = "Close your hand into a tight fist for 2 seconds.",
        buttonLabel = "Calibrate fist",
        commandByte = GloveUuids.CMD_CALIBRATE_FIST,
        testTag = "cal_fist_button"
    ),
    IMU(
        stepNumber = 3,
        title = "IMU flat",
        instruction = "Place palm down, flat and perfectly still for 2 seconds.",
        buttonLabel = "Calibrate IMU",
        commandByte = GloveUuids.CMD_CALIBRATE_IMU,
        testTag = "cal_imu_button"
    ),
    SAVE(
        stepNumber = 4,
        title = "Save to glove",
        instruction = "Each step auto-saves. Tap Save to confirm to glove flash.",
        buttonLabel = "Save calibration",
        commandByte = GloveUuids.CMD_SAVE_CALIBRATION,
        testTag = "cal_save_button"
    )
}

@Composable
fun CalibrationScreen(
    uiState: SignVocalUiState,
    onSelectSide: (GloveSide) -> Unit,
    onGoToGloves: () -> Unit,
    onRunStep: (GloveSide, CalibrationStep) -> Unit,
    onResetDefaults: (GloveSide) -> Unit,
    modifier: Modifier = Modifier
) {
    val activeGlove = if (uiState.selectedCalibrationSide == GloveSide.LEFT) {
        uiState.leftGlove
    } else {
        uiState.rightGlove
    }
    val activeStep = uiState.activeCalibrationSteps[uiState.selectedCalibrationSide]
    var showResetDialog by rememberSaveable { mutableStateOf(false) }

    Column(
        modifier = modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        CalibrationSideSelector(
            selectedSide = uiState.selectedCalibrationSide,
            onSelectSide = onSelectSide
        )

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (!activeGlove.isConnectedOrStreaming) {
                item {
                    DisconnectedCalibrationCard(
                        glove = activeGlove,
                        onConnectClick = onGoToGloves
                    )
                }
                item {
                    CalibrationHealthCard(status = null)
                }
            } else {
                item {
                    DatasetConsistencyWarningCard()
                }

                if (activeGlove.latestStatus?.isRawMode == true) {
                    item {
                        RawModeCalibrationNotice()
                    }
                }

                item {
                    CalibrationHealthCard(status = activeGlove.latestStatus)
                }

                val calState = activeGlove.latestStatus?.state
                if (calState == GloveCalibrationState.CALIBRATING ||
                    calState == GloveCalibrationState.ERROR ||
                    (calState == GloveCalibrationState.DONE && activeStep != null)
                ) {
                    item {
                        CalibrationProgressBanner(
                            status = activeGlove.latestStatus,
                            activeStep = activeStep
                        )
                    }
                }

                item {
                    GuidedStepsCard(
                        status = activeGlove.latestStatus,
                        activeStep = activeStep,
                        commandBusy = uiState.calibrationCommandBusy,
                        onRunStep = { step -> onRunStep(activeGlove.side, step) }
                    )
                }

                item {
                    ResetCalibrationCard(
                        disabled = uiState.calibrationCommandBusy ||
                            activeGlove.latestStatus?.state == GloveCalibrationState.CALIBRATING,
                        onResetClick = { showResetDialog = true }
                    )
                }
            }
        }
    }

    if (showResetDialog) {
        AlertDialog(
            onDismissRequest = { showResetDialog = false },
            containerColor = MaterialTheme.colorScheme.surface,
            titleContentColor = MaterialTheme.colorScheme.onSurface,
            textContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
            title = {
                Text(
                    text = "Reset calibration?",
                    style = MaterialTheme.typography.titleMedium
                )
            },
            text = {
                Text(
                    text = "This restores factory defaults on the ${activeGlove.side.shortLabel.lowercase()} glove and changes future readings.",
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showResetDialog = false
                        onResetDefaults(activeGlove.side)
                    },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text(
                        text = "Reset",
                        color = MaterialTheme.colorScheme.error,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showResetDialog = false },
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
private fun CalibrationSideSelector(
    selectedSide: GloveSide,
    onSelectSide: (GloveSide) -> Unit
) {
    val customColors = LocalSignVocalColors.current
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, customColors.cardBorder)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            GloveSide.entries.forEach { side ->
                val selected = side == selectedSide
                Surface(
                    onClick = { onSelectSide(side) },
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("calibrate_tab_${side.shortLabel.lowercase()}"),
                    shape = RoundedCornerShape(10.dp),
                    color = if (selected) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.surface
                    }
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.padding(horizontal = 12.dp)
                    ) {
                        Text(
                            text = side.displayName,
                            style = MaterialTheme.typography.labelLarge,
                            color = if (selected) {
                                MaterialTheme.colorScheme.onPrimary
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            },
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DisconnectedCalibrationCard(
    glove: GloveSessionState,
    onConnectClick: () -> Unit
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
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.BluetoothSearching,
                contentDescription = stringResource(R.string.cd_empty_glove),
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(36.dp)
            )
            Text(
                text = "No glove connected. Turn the ${glove.side.shortLabel.lowercase()} glove on and tap Connect.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Button(
                onClick = onConnectClick,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag("cal_empty_connect_button"),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                )
            ) {
                Text(
                    text = stringResource(R.string.action_connect_gloves),
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun DatasetConsistencyWarningCard() {
    val customColors = LocalSignVocalColors.current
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
                text = stringResource(R.string.calibration_dataset_warning),
                style = MaterialTheme.typography.bodyMedium,
                color = customColors.onAccentTerracottaContainer
            )
        }
    }
}

@Composable
private fun RawModeCalibrationNotice() {
    val customColors = LocalSignVocalColors.current
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = customColors.warningContainer,
        border = BorderStroke(1.dp, customColors.warning)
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
                tint = customColors.onWarningContainer,
                modifier = Modifier.size(20.dp)
            )
            Text(
                text = "Raw mode is currently on. Turn it off in Monitor before recording gestures.",
                style = MaterialTheme.typography.bodyMedium,
                color = customColors.onWarningContainer
            )
        }
    }
}

@Composable
private fun CalibrationHealthCard(status: GloveStatusPacket?) {
    val customColors = LocalSignVocalColors.current
    val flagsHex = status?.let { String.format("0x%02X", it.flagsByte) } ?: "--"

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
                    text = "Calibration & quality",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1
                )
                Text(
                    text = "Flags $flagsHex",
                    style = TabularCaptionTextStyle,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FlagBadge(
                    label = when {
                        status == null -> "Flex --"
                        status.isFlexCalibrated -> "Flex cal"
                        else -> "Flex uncal"
                    },
                    isOk = status?.isFlexCalibrated == true,
                    isKnown = status != null,
                    modifier = Modifier.weight(1f)
                )
                FlagBadge(
                    label = when {
                        status == null -> "IMU --"
                        status.isImuCalibrated -> "IMU cal"
                        else -> "IMU uncal"
                    },
                    isOk = status?.isImuCalibrated == true,
                    isKnown = status != null,
                    modifier = Modifier.weight(1f)
                )
                FlagBadge(
                    label = when {
                        status == null -> "Sensor --"
                        status.isImuPresent -> "IMU ready"
                        else -> "No IMU"
                    },
                    isOk = status?.isImuPresent == true,
                    isKnown = status != null,
                    modifier = Modifier.weight(1f)
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                FingerChannel.entries.forEach { finger ->
                    val q = status?.flexQuality?.getOrNull(finger.index)
                    val warn = q != null && q < 30
                    Surface(
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(10.dp),
                        color = when {
                            q == null -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
                            warn -> customColors.warningContainer
                            else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
                        }
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = finger.label.take(3),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                softWrap = false
                            )
                            Text(
                                text = q?.let { "$it%" } ?: "--",
                                style = TabularCaptionTextStyle.copy(fontWeight = FontWeight.Bold),
                                color = if (warn) {
                                    customColors.onWarningContainer
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                },
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FlagBadge(
    label: String,
    isOk: Boolean,
    isKnown: Boolean,
    modifier: Modifier = Modifier
) {
    val customColors = LocalSignVocalColors.current
    val container = when {
        !isKnown -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
        isOk -> customColors.successContainer
        else -> customColors.warningContainer
    }
    val textColor = when {
        !isKnown -> MaterialTheme.colorScheme.onSurfaceVariant
        isOk -> customColors.onSuccessContainer
        else -> customColors.onWarningContainer
    }

    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(10.dp),
        color = container
    ) {
        Box(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = textColor,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun CalibrationProgressBanner(
    status: GloveStatusPacket?,
    activeStep: CalibrationStep?
) {
    if (status == null) return
    val customColors = LocalSignVocalColors.current

    when (status.state) {
        GloveCalibrationState.CALIBRATING -> {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.primaryContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = activeStep?.let { "${it.title} in progress" } ?: "Calibrating...",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${status.progress}%",
                            style = TabularCaptionTextStyle.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            maxLines = 1
                        )
                    }
                    LinearProgressIndicator(
                        progress = { (status.progress / 100f).coerceIn(0f, 1f) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(8.dp)
                            .clip(RoundedCornerShape(4.dp)),
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = MaterialTheme.colorScheme.surface
                    )
                    Text(
                        text = activeStep?.instruction ?: "Hold steady...",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
            }
        }

        GloveCalibrationState.DONE -> {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                color = customColors.successContainer,
                border = BorderStroke(1.dp, customColors.success)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CheckCircle,
                        contentDescription = null,
                        tint = customColors.onSuccessContainer,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = activeStep?.let { "${it.title} complete" } ?: "Calibration step complete",
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = customColors.onSuccessContainer
                    )
                }
            }
        }

        GloveCalibrationState.ERROR -> {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.errorContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.error)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ErrorOutline,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = stringResource(R.string.calibration_failed_message),
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onErrorContainer
                    )
                }
            }
        }

        GloveCalibrationState.IDLE -> Unit
    }
}

@Composable
private fun GuidedStepsCard(
    status: GloveStatusPacket?,
    activeStep: CalibrationStep?,
    commandBusy: Boolean,
    onRunStep: (CalibrationStep) -> Unit
) {
    val customColors = LocalSignVocalColors.current
    val isCalibrating = status?.state == GloveCalibrationState.CALIBRATING || commandBusy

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
                text = "Guided calibration",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1
            )

            CalibrationStep.entries.forEach { step ->
                val isPrimarySave = step == CalibrationStep.SAVE
                val isCurrentRunning = activeStep == step && status?.state == GloveCalibrationState.CALIBRATING

                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    color = if (isCurrentRunning) {
                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                    } else {
                        MaterialTheme.colorScheme.background
                    },
                    border = BorderStroke(
                        1.dp,
                        if (isCurrentRunning) MaterialTheme.colorScheme.primary else customColors.cardBorder
                    )
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "${step.stepNumber}. ${step.title}",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = step.instruction,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        if (isPrimarySave) {
                            Button(
                                onClick = { onRunStep(step) },
                                enabled = !isCalibrating,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(52.dp)
                                    .testTag(step.testTag),
                                shape = RoundedCornerShape(14.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.primary,
                                    contentColor = MaterialTheme.colorScheme.onPrimary
                                )
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Save,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = step.buttonLabel,
                                    style = MaterialTheme.typography.labelLarge,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        } else {
                            OutlinedButton(
                                onClick = { onRunStep(step) },
                                enabled = !isCalibrating,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag(step.testTag),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Text(
                                    text = step.buttonLabel,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ResetCalibrationCard(
    disabled: Boolean,
    onResetClick: () -> Unit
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
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "Factory defaults",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1
            )
            Text(
                text = "Clear saved calibration on this glove and start over.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            OutlinedButton(
                onClick = onResetClick,
                enabled = !disabled,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("cal_reset_button"),
                shape = RoundedCornerShape(12.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.RestartAlt,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Reset defaults",
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
