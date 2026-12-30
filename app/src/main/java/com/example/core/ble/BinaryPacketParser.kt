package com.example.core.ble

import com.example.core.models.GloveCalibrationState
import com.example.core.models.GloveStatusPacket
import com.example.core.models.RawGloveDataPacket
import java.nio.ByteBuffer
import java.nio.ByteOrder

object BinaryPacketParser {

    /**
     * Parses a 29-byte little-endian DATA packet from the ESP32 glove firmware.
     * Returns null if the byte array length is not exactly 29 bytes.
     */
    fun parseDataPacket(bytes: ByteArray): RawGloveDataPacket? {
        if (bytes.size != GloveUuids.DATA_PACKET_BYTES) return null

        val buffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)

        val seq = buffer.get(0).toInt() and 0xFF
        val tMs = buffer.getShort(1).toInt() and 0xFFFF

        val flex = IntArray(5) { index ->
            buffer.getShort(3 + index * 2).toInt() and 0xFFFF
        }

        val pitchDeg = buffer.getShort(13).toInt() / 100.0f
        val rollDeg = buffer.getShort(15).toInt() / 100.0f

        val axG = buffer.getShort(17).toInt() / 1000.0f
        val ayG = buffer.getShort(19).toInt() / 1000.0f
        val azG = buffer.getShort(21).toInt() / 1000.0f

        val gxDps = buffer.getShort(23).toInt() / 10.0f
        val gyDps = buffer.getShort(25).toInt() / 10.0f
        val gzDps = buffer.getShort(27).toInt() / 10.0f

        return RawGloveDataPacket(
            rawSeq = seq,
            rawTimestampMs = tMs,
            flex = flex,
            pitchDeg = pitchDeg,
            rollDeg = rollDeg,
            axG = axG,
            ayG = ayG,
            azG = azG,
            gxDps = gxDps,
            gyDps = gyDps,
            gzDps = gzDps
        )
    }

    /**
     * Parses a 9-byte STATUS packet from the ESP32 glove firmware.
     * Returns null if the byte array length is not exactly 9 bytes.
     */
    fun parseStatusPacket(bytes: ByteArray, receivedAtUs: Long = 0L): GloveStatusPacket? {
        if (bytes.size != GloveUuids.STATUS_PACKET_BYTES) return null

        val stateCode = bytes[0].toInt() and 0xFF
        val progress = (bytes[1].toInt() and 0xFF).coerceIn(0, 100)
        val batteryRaw = bytes[2].toInt() and 0xFF
        val batteryPercent = if (batteryRaw == 255) null else batteryRaw.coerceIn(0, 100)

        val flexQuality = IntArray(5) { index ->
            (bytes[3 + index].toInt() and 0xFF).coerceIn(0, 100)
        }

        val flags = bytes[8].toInt() and 0xFF
        val isFlexCalibrated = (flags and 0x01) != 0
        val isImuCalibrated = (flags and 0x02) != 0
        val isImuPresent = (flags and 0x04) != 0
        val isRawMode = (flags and 0x08) != 0
        val isLeftGlove = (flags and 0x10) != 0

        return GloveStatusPacket(
            state = GloveCalibrationState.fromCode(stateCode),
            progress = progress,
            batteryPercent = batteryPercent,
            flexQuality = flexQuality,
            flagsByte = flags,
            isFlexCalibrated = isFlexCalibrated,
            isImuCalibrated = isImuCalibrated,
            isImuPresent = isImuPresent,
            isRawMode = isRawMode,
            isLeftGlove = isLeftGlove,
            receivedAtUs = receivedAtUs
        )
    }
}
