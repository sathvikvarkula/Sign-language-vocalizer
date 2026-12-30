package com.example.core.ble

import com.example.core.models.GloveCalibrationState
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BinaryPacketParserTest {

    private fun buildDataPacket(
        seq: Int,
        tMs: Int,
        flex: IntArray,
        pitchRaw: Int,
        rollRaw: Int,
        axRaw: Int,
        ayRaw: Int,
        azRaw: Int,
        gxRaw: Int,
        gyRaw: Int,
        gzRaw: Int
    ): ByteArray {
        val bytes = ByteArray(29)
        bytes[0] = (seq and 0xFF).toByte()
        putU16LE(bytes, 1, tMs)
        for (i in 0 until 5) {
            putU16LE(bytes, 3 + i * 2, flex[i])
        }
        putI16LE(bytes, 13, pitchRaw)
        putI16LE(bytes, 15, rollRaw)
        putI16LE(bytes, 17, axRaw)
        putI16LE(bytes, 19, ayRaw)
        putI16LE(bytes, 21, azRaw)
        putI16LE(bytes, 23, gxRaw)
        putI16LE(bytes, 25, gyRaw)
        putI16LE(bytes, 27, gzRaw)
        return bytes
    }

    private fun putU16LE(buf: ByteArray, offset: Int, value: Int) {
        buf[offset] = (value and 0xFF).toByte()
        buf[offset + 1] = ((value ushr 8) and 0xFF).toByte()
    }

    private fun putI16LE(buf: ByteArray, offset: Int, value: Int) {
        buf[offset] = (value and 0xFF).toByte()
        buf[offset + 1] = ((value shr 8) and 0xFF).toByte()
    }

    @Test
    fun `parses valid 29-byte little-endian DATA packet with signed and unsigned fields`() {
        val rawBytes = buildDataPacket(
            seq = 250,
            tMs = 50_000, // unsigned > 32767
            flex = intArrayOf(0, 250, 500, 750, 1000),
            pitchRaw = -4523, // -45.23 deg
            rollRaw = 12345, // +123.45 deg
            axRaw = -1234, // -1.234 g
            ayRaw = 0, // 0.000 g
            azRaw = 3999, // +3.999 g
            gxRaw = -2505, // -250.5 deg/s
            gyRaw = 4999, // +499.9 deg/s
            gzRaw = -1 // -0.1 deg/s
        )

        val parsed = BinaryPacketParser.parseDataPacket(rawBytes)
        assertNotNull(parsed)
        parsed!!

        assertEquals(250, parsed.rawSeq)
        assertEquals(50_000, parsed.rawTimestampMs)
        assertArrayEquals(intArrayOf(0, 250, 500, 750, 1000), parsed.flex)
        assertEquals(-45.23f, parsed.pitchDeg, 0.001f)
        assertEquals(123.45f, parsed.rollDeg, 0.001f)
        assertEquals(-1.234f, parsed.axG, 0.0001f)
        assertEquals(0.0f, parsed.ayG, 0.0001f)
        assertEquals(3.999f, parsed.azG, 0.0001f)
        assertEquals(-250.5f, parsed.gxDps, 0.01f)
        assertEquals(499.9f, parsed.gyDps, 0.01f)
        assertEquals(-0.1f, parsed.gzDps, 0.01f)
    }

    @Test
    fun `rejects any DATA packet whose length is not 29 bytes`() {
        assertNull(BinaryPacketParser.parseDataPacket(ByteArray(0)))
        assertNull(BinaryPacketParser.parseDataPacket(ByteArray(20)))
        assertNull(BinaryPacketParser.parseDataPacket(ByteArray(28)))
        assertNull(BinaryPacketParser.parseDataPacket(ByteArray(30)))
    }

    @Test
    fun `parses valid 9-byte STATUS packet including flags and unknown battery`() {
        // state=1 (calibrating), progress=65, battery=255 (unknown), qualities=[90, 25, 100, 80, 12],
        // flags=0b0001_1101 (flex cal + imu present + raw mode + left glove)
        val statusBytes = byteArrayOf(
            1,
            65,
            255.toByte(),
            90,
            25,
            100,
            80,
            12,
            0b0001_1101.toByte()
        )

        val parsed = BinaryPacketParser.parseStatusPacket(statusBytes, receivedAtUs = 123456L)
        assertNotNull(parsed)
        parsed!!

        assertEquals(GloveCalibrationState.CALIBRATING, parsed.state)
        assertEquals(65, parsed.progress)
        assertNull(parsed.batteryPercent)
        assertArrayEquals(intArrayOf(90, 25, 100, 80, 12), parsed.flexQuality)
        assertTrue(parsed.isFlexCalibrated)
        assertFalse(parsed.isImuCalibrated)
        assertTrue(parsed.isImuPresent)
        assertTrue(parsed.isRawMode)
        assertTrue(parsed.isLeftGlove)
        assertEquals(123456L, parsed.receivedAtUs)
    }

    @Test
    fun `parses 9-byte STATUS packet with valid battery and right glove flag`() {
        val statusBytes = byteArrayOf(2, 100, 84, 100, 95, 92, 88, 91, 0b0000_0111)
        val parsed = BinaryPacketParser.parseStatusPacket(statusBytes)!!
        assertEquals(GloveCalibrationState.DONE, parsed.state)
        assertEquals(84, parsed.batteryPercent)
        assertFalse(parsed.isRawMode)
        assertFalse(parsed.isLeftGlove)
        assertTrue(parsed.isFlexCalibrated)
        assertTrue(parsed.isImuCalibrated)
        assertTrue(parsed.isImuPresent)
    }

    @Test
    fun `rejects STATUS packets whose length is not 9 bytes`() {
        assertNull(BinaryPacketParser.parseStatusPacket(ByteArray(0)))
        assertNull(BinaryPacketParser.parseStatusPacket(ByteArray(8)))
        assertNull(BinaryPacketParser.parseStatusPacket(ByteArray(10)))
    }
}
