package com.example.features.gloves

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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.BluetoothDisabled
import androidx.compose.material.icons.rounded.BluetoothSearching
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.WarningAmber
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
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.data.RememberedGlove
import com.example.core.models.DiscoveredGlove
import com.example.core.models.GloveConnectionState
import com.example.core.models.GloveSessionState
import com.example.core.models.GloveSide
import com.example.features.monitor.SignVocalUiState
import com.example.ui.theme.LocalSignVocalColors
import com.example.ui.theme.TabularBodyTextStyle
import com.example.ui.theme.TabularCaptionTextStyle
import kotlin.math.roundToInt

@Composable
fun GlovesScreen(
    uiState: SignVocalUiState,
    onRequestPermissions: () -> Unit,
    onEnableBluetooth: () -> Unit,
    onConnectGloves: () -> Unit,
    onStopScan: () -> Unit,
    onScanAgain: () -> Unit,
    onConnectDevice: (address: String, name: String?, side: GloveSide, rssi: Int?) -> Unit,
    onRetrySlot: (GloveSide) -> Unit,
    onDisconnectSlot: (GloveSide) -> Unit,
    modifier: Modifier = Modifier
) {
    val customColors = LocalSignVocalColors.current
    val manualSlots = remember { mutableStateMapOf<String, GloveSide>() }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (!uiState.isBleSupported) {
            item {
                AlertBannerCard(
                    title = "Bluetooth LE unavailable",
                    body = "This device does not support Bluetooth Low Energy needed to connect SignVocal gloves.",
                    buttonLabel = null,
                    isError = true,
                    onAction = {}
                )
            }
        } else {
            if (!uiState.hasBlePermissions) {
                item {
                    AlertBannerCard(
                        title = "Bluetooth access needed",
                        body = "Allow nearby device permissions so the app can find and connect to your gloves.",
                        buttonLabel = "Grant access",
                        isError = false,
                        buttonTestTag = "grant_permissions_button",
                        onAction = onRequestPermissions
                    )
                }
            }
            if (!uiState.isBluetoothEnabled) {
                item {
                    AlertBannerCard(
                        title = "Bluetooth is off",
                        body = "Turn on Bluetooth to scan for and connect your Left and Right gloves.",
                        buttonLabel = "Turn on BT",
                        isError = false,
                        buttonTestTag = "enable_bluetooth_button",
                        onAction = onEnableBluetooth
                    )
                }
            }
        }

        item {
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
                        text = "Pair your gloves",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1
                    )
                    Text(
                        text = "1. Turn on both gloves",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "2. Tap Connect gloves",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Button(
                        onClick = onConnectGloves,
                        enabled = uiState.isBleSupported,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                            .testTag("connect_gloves_button"),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        )
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.BluetoothSearching,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Connect gloves",
                            style = MaterialTheme.typography.labelLarge,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    if (uiState.isScanning) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    text = "Scanning nearby gloves...",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            TextButton(
                                onClick = onStopScan,
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                Text(
                                    text = "Stop scan",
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

        item {
            GloveSlotCard(
                glove = uiState.leftGlove,
                remembered = uiState.rememberedLeft,
                onRetry = { onRetrySlot(GloveSide.LEFT) },
                onDisconnect = { onDisconnectSlot(GloveSide.LEFT) }
            )
        }

        item {
            GloveSlotCard(
                glove = uiState.rightGlove,
                remembered = uiState.rememberedRight,
                onRetry = { onRetrySlot(GloveSide.RIGHT) },
                onDisconnect = { onDisconnectSlot(GloveSide.RIGHT) }
            )
        }

        if (uiState.discoveredGloves.isNotEmpty() || uiState.isScanning) {
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Nearby gloves",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onBackground,
                        maxLines = 1
                    )
                    if (!uiState.isScanning && uiState.isBluetoothEnabled && uiState.hasBlePermissions) {
                        TextButton(
                            onClick = onScanAgain,
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Text(
                                text = "Scan again",
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            if (uiState.discoveredGloves.isEmpty()) {
                item {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, customColors.cardBorder)
                    ) {
                        Text(
                            text = "Looking for ISL-Glove-L and ISL-Glove-R nearby...",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                }
            } else {
                items(
                    items = uiState.discoveredGloves,
                    key = { it.address }
                ) { device ->
                    val assignedSide = manualSlots[device.address]
                        ?: device.inferredSide
                        ?: GloveSide.LEFT
                    DiscoveredGloveCard(
                        device = device,
                        assignedSide = assignedSide,
                        onSelectSide = { newSide -> manualSlots[device.address] = newSide },
                        onConnect = {
                            onConnectDevice(device.address, device.name, assignedSide, device.rssi)
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun AlertBannerCard(
    title: String,
    body: String,
    buttonLabel: String?,
    isError: Boolean,
    buttonTestTag: String = "",
    onAction: () -> Unit
) {
    val customColors = LocalSignVocalColors.current
    val containerColor = if (isError) {
        MaterialTheme.colorScheme.errorContainer
    } else {
        customColors.accentTerracottaContainer
    }
    val contentColor = if (isError) {
        MaterialTheme.colorScheme.onErrorContainer
    } else {
        customColors.onAccentTerracottaContainer
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = containerColor,
        border = BorderStroke(
            1.dp,
            if (isError) MaterialTheme.colorScheme.error else customColors.accentTerracotta
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = if (isError) Icons.Rounded.BluetoothDisabled else Icons.Rounded.Security,
                    contentDescription = null,
                    tint = contentColor,
                    modifier = Modifier.size(20.dp)
                )
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = contentColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Text(
                text = body,
                style = MaterialTheme.typography.bodyMedium,
                color = contentColor
            )
            if (buttonLabel != null) {
                Button(
                    onClick = onAction,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .then(if (buttonTestTag.isNotEmpty()) Modifier.testTag(buttonTestTag) else Modifier),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    )
                ) {
                    Text(
                        text = buttonLabel,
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
private fun GloveSlotCard(
    glove: GloveSessionState,
    remembered: RememberedGlove?,
    onRetry: () -> Unit,
    onDisconnect: () -> Unit
) {
    val customColors = LocalSignVocalColors.current
    val state = glove.connectionState

    val statusText: String = when {
        glove.isStalled -> "Stream stalled"
        state is GloveConnectionState.Streaming -> "Streaming"
        state is GloveConnectionState.Connected -> "Connected"
        state is GloveConnectionState.Connecting -> "Connecting..."
        state is GloveConnectionState.Reconnecting -> "Reconnecting..."
        state is GloveConnectionState.Scanning -> "Scanning..."
        state is GloveConnectionState.Error -> state.reason
        else -> "Not connected"
    }

    val statusColor = when {
        state is GloveConnectionState.Streaming && !glove.isStalled -> customColors.success
        state is GloveConnectionState.Connecting ||
            state is GloveConnectionState.Reconnecting ||
            state is GloveConnectionState.Connected ||
            glove.isStalled -> customColors.onWarningContainer
        state is GloveConnectionState.Error -> MaterialTheme.colorScheme.error
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    val statusIcon = when {
        state is GloveConnectionState.Streaming && !glove.isStalled -> Icons.Rounded.CheckCircle
        glove.isStalled -> Icons.Rounded.WarningAmber
        state is GloveConnectionState.Error -> Icons.Rounded.ErrorOutline
        else -> Icons.Rounded.Bluetooth
    }

    val deviceLabel = glove.deviceName ?: remembered?.name ?: "No glove paired"
    val rssiText = glove.lastRssi?.let { "$it dBm" } ?: "--"
    val rateText = glove.packetRateHz?.let { "${it.roundToInt()} Hz" } ?: "--"
    val batteryText = glove.latestStatus?.batteryPercent?.let { "$it%" } ?: "--"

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
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = glove.side.displayName,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = deviceLabel,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(
                        imageVector = statusIcon,
                        contentDescription = null,
                        tint = statusColor,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = statusText,
                        style = MaterialTheme.typography.labelLarge,
                        color = statusColor,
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
                CompactGloveMetric(label = "Signal", value = rssiText, modifier = Modifier.weight(1f))
                CompactGloveMetric(label = "Rate", value = rateText, modifier = Modifier.weight(1f))
                CompactGloveMetric(label = "Battery", value = batteryText, modifier = Modifier.weight(1f))
            }

            if (glove.slotMismatchWarning != null) {
                Text(
                    text = glove.slotMismatchWarning,
                    style = MaterialTheme.typography.bodySmall,
                    color = customColors.onWarningContainer
                )
            }

            val showDisconnect = glove.isConnectedOrStreaming ||
                state is GloveConnectionState.Connecting ||
                state is GloveConnectionState.Reconnecting

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (showDisconnect) {
                    OutlinedButton(
                        onClick = onDisconnect,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text(
                            text = "Disconnect",
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                OutlinedButton(
                    onClick = onRetry,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("retry_${glove.side.shortLabel.lowercase()}"),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Retry",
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
private fun CompactGloveMetric(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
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
                style = TabularBodyTextStyle,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun DiscoveredGloveCard(
    device: DiscoveredGlove,
    assignedSide: GloveSide,
    onSelectSide: (GloveSide) -> Unit,
    onConnect: () -> Unit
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
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = device.name,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${device.rssi} dBm",
                        style = TabularCaptionTextStyle,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1
                    )
                }

                Button(
                    onClick = onConnect,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("connect_device_${device.address}"),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    )
                ) {
                    Text(
                        text = "Connect",
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Assign slot:",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
                GloveSide.entries.forEach { sideOption ->
                    FilterChip(
                        selected = assignedSide == sideOption,
                        onClick = { onSelectSide(sideOption) },
                        label = {
                            Text(
                                text = sideOption.shortLabel,
                                maxLines = 1,
                                softWrap = false
                            )
                        },
                        modifier = Modifier.heightIn(min = 48.dp),
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    )
                }
            }
        }
    }
}
