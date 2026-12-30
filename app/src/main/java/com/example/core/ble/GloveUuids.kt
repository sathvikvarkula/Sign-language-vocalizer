package com.example.core.ble

import java.util.UUID

object GloveUuids {
    val SERVICE_UUID: UUID = UUID.fromString("7a1c0001-4b5e-4f6a-9d3e-2c1b8a0f5e10")
    val DATA_CHAR_UUID: UUID = UUID.fromString("7a1c0002-4b5e-4f6a-9d3e-2c1b8a0f5e10")
    val CONTROL_CHAR_UUID: UUID = UUID.fromString("7a1c0003-4b5e-4f6a-9d3e-2c1b8a0f5e10")
    val STATUS_CHAR_UUID: UUID = UUID.fromString("7a1c0004-4b5e-4f6a-9d3e-2c1b8a0f5e10")
    val CCCD_UUID: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")

    const val LEFT_GLOVE_NAME = "ISL-Glove-L"
    const val RIGHT_GLOVE_NAME = "ISL-Glove-R"

    const val DATA_PACKET_BYTES = 29
    const val STATUS_PACKET_BYTES = 9
    const val REQUIRED_MTU = 247

    const val STALLED_THRESHOLD_MS = 500L
    const val DEFAULT_STREAM_RATE_HZ = 50
    val ALLOWED_STREAM_RATES_HZ = listOf(25, 50, 100)

    const val CMD_CALIBRATE_OPEN: Byte = 0x01
    const val CMD_CALIBRATE_FIST: Byte = 0x02
    const val CMD_CALIBRATE_IMU: Byte = 0x03
    const val CMD_SAVE_CALIBRATION: Byte = 0x04
    const val CMD_RESET_CALIBRATION: Byte = 0x05
    const val CMD_SET_STREAM_RATE: Byte = 0x06
    const val CMD_TOGGLE_RAW_MODE: Byte = 0x07

    fun buildSetRateCommand(hz: Int): ByteArray {
        require(hz in ALLOWED_STREAM_RATES_HZ) {
            "Stream rate must be 25, 50, or 100 Hz, got $hz"
        }
        return byteArrayOf(CMD_SET_STREAM_RATE, hz.toByte())
    }
}
