package com.example.features.monitor.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BatteryStd
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.BluetoothDisabled
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.models.GloveConnectionState
import com.example.core.models.GloveSessionState
import com.example.ui.theme.LocalSignVocalColors
import com.example.ui.theme.TabularCaptionTextStyle
import kotlin.math.roundToInt

@Composable
fun PersistentGloveHeader(
    isBluetoothEnabled: Boolean,
    overallStatusText: String,
    leftGlove: GloveSessionState,
    rightGlove: GloveSessionState,
    onChipClick: (GloveSessionState) -> Unit,
    modifier: Modifier = Modifier
) {
    val customColors = LocalSignVocalColors.current

    Surface(
        modifier = modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, customColors.cardBorder)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                GloveStatusChip(
                    glove = leftGlove,
                    onClick = { onChipClick(leftGlove) },
                    modifier = Modifier.weight(1f)
                )
                GloveStatusChip(
                    glove = rightGlove,
                    onClick = { onChipClick(rightGlove) },
                    modifier = Modifier.weight(1f)
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = if (isBluetoothEnabled) {
                        Icons.Rounded.Bluetooth
                    } else {
                        Icons.Rounded.BluetoothDisabled
                    },
                    contentDescription = if (isBluetoothEnabled) {
                        "Bluetooth on"
                    } else {
                        "Bluetooth off"
                    },
                    tint = if (isBluetoothEnabled) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.error
                    },
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = overallStatusText,
                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun GloveStatusChip(
    glove: GloveSessionState,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val customColors = LocalSignVocalColors.current

    val dotColor: Color = when {
        glove.connectionState is GloveConnectionState.Streaming && !glove.isStalled ->
            customColors.success
        glove.connectionState is GloveConnectionState.Connecting ||
            glove.connectionState is GloveConnectionState.Reconnecting ||
            glove.connectionState is GloveConnectionState.Connected ||
            glove.isStalled ->
            customColors.warning
        else -> MaterialTheme.colorScheme.error
    }

    val rateText = glove.packetRateHz?.let { "${it.roundToInt()} Hz" } ?: "--"
    val batteryText = glove.latestStatus?.batteryPercent?.let { "$it%" } ?: "--"

    Surface(
        onClick = onClick,
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
        border = BorderStroke(1.dp, customColors.cardBorder)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(9.dp)
                        .clip(CircleShape)
                        .background(dotColor)
                )
                Text(
                    text = glove.side.shortLabel,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = rateText,
                    style = TabularCaptionTextStyle,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    softWrap = false
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Rounded.BatteryStd,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(12.dp)
                    )
                    Spacer(modifier = Modifier.width(1.dp))
                    Text(
                        text = batteryText,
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
