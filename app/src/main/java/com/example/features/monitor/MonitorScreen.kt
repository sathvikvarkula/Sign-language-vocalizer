package com.example.features.monitor

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BluetoothSearching
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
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
import com.example.core.models.FingerChannel
import com.example.core.models.GloveConnectionState
import com.example.core.models.GloveSessionState
import com.example.core.models.GloveSide
import com.example.features.monitor.components.ChartSeries
import com.example.features.monitor.components.LiveLineChart
import com.example.ui.theme.LiveValueTextStyle
import com.example.ui.theme.LocalSignVocalColors
import com.example.ui.theme.MediumNumericTextStyle
import com.example.ui.theme.TabularBodyTextStyle
import com.example.ui.theme.TabularCaptionTextStyle
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun MonitorScreen(
    uiState: SignVocalUiState,
    onSelectSide: (GloveSide) -> Unit,
    onGoToGloves: () -> Unit,
    onToggleRawMode: (GloveSide) -> Unit,
    modifier: Modifier = Modifier
) {
    val activeGlove = if (uiState.selectedMonitorSide == GloveSide.LEFT) {
        uiState.leftGlove
    } else {
        uiState.rightGlove
    }

    Column(
        modifier = modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        SideTabSelector(
            selectedSide = uiState.selectedMonitorSide,
            onSelectSide = onSelectSide
        )

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (!activeGlove.isConnectedOrStreaming) {
                item {
                    DisconnectedMonitorCard(
                        glove = activeGlove,
                        onConnectClick = onGoToGloves
                    )
                }
                item {
                    TelemetrySummaryCard(glove = activeGlove)
                }
            } else {
                if (activeGlove.isStalled) {
                    item {
                        WarningCard(
                            text = "No sensor packets received for over 500 ms. Check glove power or distance."
                        )
                    }
                }
                if (activeGlove.slotMismatchWarning != null) {
                    item {
                        WarningCard(text = activeGlove.slotMismatchWarning)
                    }
                }

                item {
                    TelemetrySummaryCard(glove = activeGlove)
                }

                item {
                    FlexChannelsCard(glove = activeGlove)
                }

                item {
                    OrientationCard(glove = activeGlove)
                }

                item {
                    ThreeAxisImuCard(
                        title = "Accelerometer (g)",
                        xText = activeGlove.latestData?.let { formatSigned(it.axG, 2) } ?: "--",
                        yText = activeGlove.latestData?.let { formatSigned(it.ayG, 2) } ?: "--",
                        zText = activeGlove.latestData?.let { formatSigned(it.azG, 2) } ?: "--",
                        timestampsMs = activeGlove.chartHistory.map { it.timeMs },
                        xValues = activeGlove.chartHistory.map { it.axG },
                        yValues = activeGlove.chartHistory.map { it.ayG },
                        zValues = activeGlove.chartHistory.map { it.azG },
                        minY = -4.0f,
                        maxY = 4.0f
                    )
                }

                item {
                    ThreeAxisImuCard(
                        title = "Gyroscope (deg/s)",
                        xText = activeGlove.latestData?.let { formatSigned(it.gxDps, 1) } ?: "--",
                        yText = activeGlove.latestData?.let { formatSigned(it.gyDps, 1) } ?: "--",
                        zText = activeGlove.latestData?.let { formatSigned(it.gzDps, 1) } ?: "--",
                        timestampsMs = activeGlove.chartHistory.map { it.timeMs },
                        xValues = activeGlove.chartHistory.map { it.gxDps },
                        yValues = activeGlove.chartHistory.map { it.gyDps },
                        zValues = activeGlove.chartHistory.map { it.gzDps },
                        minY = -500.0f,
                        maxY = 500.0f
                    )
                }

                item {
                    AdvancedRawModeCard(
                        glove = activeGlove,
                        onToggleRawMode = { onToggleRawMode(activeGlove.side) }
                    )
                }
            }
        }
    }
}

@Composable
private fun SideTabSelector(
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
                        .testTag("monitor_tab_${side.shortLabel.lowercase()}"),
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
private fun DisconnectedMonitorCard(
    glove: GloveSessionState,
    onConnectClick: () -> Unit
) {
    val customColors = LocalSignVocalColors.current
    val message = when (val state = glove.connectionState) {
        is GloveConnectionState.Connecting -> "Connecting to ${glove.side.displayName}..."
        is GloveConnectionState.Reconnecting -> "Reconnecting to ${glove.side.displayName}..."
        is GloveConnectionState.Error -> "${state.reason}. Turn the glove on and tap Connect."
        else -> "No glove connected. Turn the glove on and tap Connect."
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
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Button(
                onClick = onConnectClick,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag("monitor_empty_connect_button"),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                )
            ) {
                Text(
                    text = stringResource(R.string.action_go_to_gloves),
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
private fun WarningCard(text: String) {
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
                text = text,
                style = MaterialTheme.typography.bodyMedium,
                color = customColors.onWarningContainer
            )
        }
    }
}

@Composable
private fun TelemetrySummaryCard(glove: GloveSessionState) {
    val customColors = LocalSignVocalColors.current
    val rateText = glove.packetRateHz?.let { "${it.roundToInt()} Hz" } ?: "--"
    val lossText = glove.lossPercent?.let { String.format(Locale.US, "%.1f%%", it) } ?: "--"
    val batteryText = glove.latestStatus?.batteryPercent?.let { "$it%" } ?: "--"
    val status = glove.latestStatus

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
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                SummaryStatBox(label = "Rate", value = rateText, isBig = true, modifier = Modifier.weight(1f))
                SummaryStatBox(label = "Loss", value = lossText, isBig = false, modifier = Modifier.weight(1f))
                SummaryStatBox(label = "Battery", value = batteryText, isBig = false, modifier = Modifier.weight(1f))
            }

            if (status != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    CalibrationBadge(
                        label = if (status.isFlexCalibrated) "Flex cal" else "Flex uncal",
                        isOk = status.isFlexCalibrated,
                        modifier = Modifier.weight(1f)
                    )
                    CalibrationBadge(
                        label = if (status.isImuCalibrated) "IMU cal" else "IMU uncal",
                        isOk = status.isImuCalibrated,
                        modifier = Modifier.weight(1f)
                    )
                    CalibrationBadge(
                        label = if (status.isImuPresent) "IMU ready" else "No IMU",
                        isOk = status.isImuPresent,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

@Composable
private fun SummaryStatBox(
    label: String,
    value: String,
    isBig: Boolean,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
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
                style = if (isBig) LiveValueTextStyle else MediumNumericTextStyle,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun CalibrationBadge(
    label: String,
    isOk: Boolean,
    modifier: Modifier = Modifier
) {
    val customColors = LocalSignVocalColors.current
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(10.dp),
        color = if (isOk) customColors.successContainer else customColors.warningContainer
    ) {
        Box(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = if (isOk) customColors.onSuccessContainer else customColors.onWarningContainer,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun FlexChannelsCard(glove: GloveSessionState) {
    val customColors = LocalSignVocalColors.current
    val data = glove.latestData
    val status = glove.latestStatus
    val isRaw = status?.isRawMode == true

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
                    text = if (isRaw) "Flex sensors (mV)" else "Flex sensors",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1
                )
                Text(
                    text = if (isRaw) "Raw mode" else "0..1000",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
            }

            FingerChannel.entries.forEach { finger ->
                val value = data?.flex?.getOrNull(finger.index)
                val quality = status?.flexQuality?.getOrNull(finger.index)
                val lowQuality = quality != null && quality < 30
                val stuckZero = value == 0
                val warn = lowQuality || stuckZero

                val fraction = when {
                    value == null -> 0f
                    isRaw -> (value / 3300f).coerceIn(0f, 1f)
                    else -> (value / 1000f).coerceIn(0f, 1f)
                }

                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = finger.label,
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1
                            )
                            val qualityText = quality?.let { "Q $it%" } ?: "Q --"
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = if (warn) {
                                    customColors.warningContainer
                                } else {
                                    MaterialTheme.colorScheme.surfaceVariant
                                }
                            ) {
                                Text(
                                    text = if (stuckZero && !isRaw) "Check sensor" else qualityText,
                                    style = TabularCaptionTextStyle,
                                    color = if (warn) {
                                        customColors.onWarningContainer
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                    maxLines = 1,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                                )
                            }
                        }

                        Text(
                            text = value?.toString() ?: "--",
                            style = LiveValueTextStyle,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            softWrap = false
                        )
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(10.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant)
                    ) {
                        if (fraction > 0f) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(fraction)
                                    .fillMaxHeight()
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(
                                        if (warn) customColors.warning else MaterialTheme.colorScheme.primary
                                    )
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun OrientationCard(glove: GloveSessionState) {
    val customColors = LocalSignVocalColors.current
    val data = glove.latestData
    val pitchText = data?.let { "${formatSigned(it.pitchDeg, 1)}°" } ?: "--"
    val rollText = data?.let { "${formatSigned(it.rollDeg, 1)}°" } ?: "--"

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
            Text(
                text = "Orientation (deg)",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                SummaryStatBox(label = "Pitch", value = pitchText, isBig = true, modifier = Modifier.weight(1f))
                SummaryStatBox(label = "Roll", value = rollText, isBig = true, modifier = Modifier.weight(1f))
            }

            LiveLineChart(
                timestampsMs = glove.chartHistory.map { it.timeMs },
                series = listOf(
                    ChartSeries(
                        label = "Pitch",
                        color = customColors.chartSage,
                        values = glove.chartHistory.map { it.pitchDeg }
                    ),
                    ChartSeries(
                        label = "Roll",
                        color = MaterialTheme.colorScheme.primary,
                        values = glove.chartHistory.map { it.rollDeg }
                    )
                ),
                minY = -180f,
                maxY = 180f
            )
        }
    }
}

@Composable
private fun ThreeAxisImuCard(
    title: String,
    xText: String,
    yText: String,
    zText: String,
    timestampsMs: List<Double>,
    xValues: List<Float>,
    yValues: List<Float>,
    zValues: List<Float>,
    minY: Float,
    maxY: Float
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
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SummaryStatBox(label = "X", value = xText, isBig = false, modifier = Modifier.weight(1f))
                SummaryStatBox(label = "Y", value = yText, isBig = false, modifier = Modifier.weight(1f))
                SummaryStatBox(label = "Z", value = zText, isBig = false, modifier = Modifier.weight(1f))
            }

            LiveLineChart(
                timestampsMs = timestampsMs,
                series = listOf(
                    ChartSeries("X", customColors.chartSage, xValues),
                    ChartSeries("Y", MaterialTheme.colorScheme.primary, yValues),
                    ChartSeries("Z", customColors.accentTerracotta, zValues)
                ),
                minY = minY,
                maxY = maxY
            )
        }
    }
}

@Composable
private fun AdvancedRawModeCard(
    glove: GloveSessionState,
    onToggleRawMode: () -> Unit
) {
    val customColors = LocalSignVocalColors.current
    var expanded by rememberSaveable { mutableStateOf(false) }
    val isRawMode = glove.latestStatus?.isRawMode == true

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, customColors.cardBorder)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp)
                    .clickable { expanded = !expanded }
                    .padding(horizontal = 16.dp, vertical = 12.dp)
                    .testTag("advanced_accordion"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Advanced",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1
                )
                Icon(
                    imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = if (expanded) "Collapse advanced" else "Expand advanced",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            AnimatedVisibility(visible = expanded) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Raw mode",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1
                            )
                            Text(
                                text = "Diagnostic millivolts instead of 0..1000",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = isRawMode,
                            onCheckedChange = { onToggleRawMode() },
                            modifier = Modifier.testTag("raw_mode_switch")
                        )
                    }

                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        color = customColors.accentTerracottaContainer
                    ) {
                        Text(
                            text = stringResource(R.string.raw_mode_warning),
                            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                            color = customColors.onAccentTerracottaContainer,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }
            }
        }
    }
}

private fun formatSigned(value: Float, decimals: Int): String {
    return String.format(Locale.US, "%+.${decimals}f", value)
}
