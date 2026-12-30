package com.example.core.models

enum class GloveSide(val displayName: String, val shortLabel: String, val expectedBleName: String) {
    LEFT("Left Glove", "Left", "ISL-Glove-L"),
    RIGHT("Right Glove", "Right", "ISL-Glove-R");

    companion object {
        fun fromDeviceName(name: String?): GloveSide? {
            if (name == null) return null
            return when {
                name.endsWith("-L", ignoreCase = true) || name.equals("ISL-Glove-L", ignoreCase = true) -> LEFT
                name.endsWith("-R", ignoreCase = true) || name.equals("ISL-Glove-R", ignoreCase = true) -> RIGHT
                else -> null
            }
        }
    }
}

enum class FingerChannel(val label: String, val index: Int) {
    THUMB("Thumb", 0),
    INDEX("Index", 1),
    MIDDLE("Middle", 2),
    RING("Ring", 3),
    LITTLE("Little", 4)
}

enum class GloveCalibrationState(val code: Int, val label: String) {
    IDLE(0, "Idle"),
    CALIBRATING(1, "Calibrating"),
    DONE(2, "Done"),
    ERROR(3, "Error");

    companion object {
        fun fromCode(code: Int): GloveCalibrationState =
            entries.firstOrNull { it.code == code } ?: ERROR
    }
}

data class RawGloveDataPacket(
    val rawSeq: Int,
    val rawTimestampMs: Int,
    val flex: IntArray,
    val pitchDeg: Float,
    val rollDeg: Float,
    val axG: Float,
    val ayG: Float,
    val azG: Float,
    val gxDps: Float,
    val gyDps: Float,
    val gzDps: Float
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is RawGloveDataPacket) return false
        return rawSeq == other.rawSeq &&
            rawTimestampMs == other.rawTimestampMs &&
            flex.contentEquals(other.flex) &&
            pitchDeg == other.pitchDeg &&
            rollDeg == other.rollDeg &&
            axG == other.axG &&
            ayG == other.ayG &&
            azG == other.azG &&
            gxDps == other.gxDps &&
            gyDps == other.gyDps &&
            gzDps == other.gzDps
    }

    override fun hashCode(): Int {
        var result = rawSeq
        result = 31 * result + rawTimestampMs
        result = 31 * result + flex.contentHashCode()
        result = 31 * result + pitchDeg.hashCode()
        result = 31 * result + rollDeg.hashCode()
        result = 31 * result + axG.hashCode()
        result = 31 * result + ayG.hashCode()
        result = 31 * result + azG.hashCode()
        result = 31 * result + gxDps.hashCode()
        result = 31 * result + gyDps.hashCode()
        result = 31 * result + gzDps.hashCode()
        return result
    }
}

data class GloveDataPacket(
    val side: GloveSide,
    val rawSeq: Int,
    val unwrappedSeq: Long,
    val rawTimestampMs: Int,
    val unwrappedTimestampMs: Long,
    val phoneArrivalUs: Long,
    val alignedPhoneTimeMs: Double,
    val flex: IntArray,
    val pitchDeg: Float,
    val rollDeg: Float,
    val axG: Float,
    val ayG: Float,
    val azG: Float,
    val gxDps: Float,
    val gyDps: Float,
    val gzDps: Float,
    val isRawMode: Boolean
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is GloveDataPacket) return false
        return side == other.side &&
            rawSeq == other.rawSeq &&
            unwrappedSeq == other.unwrappedSeq &&
            rawTimestampMs == other.rawTimestampMs &&
            unwrappedTimestampMs == other.unwrappedTimestampMs &&
            phoneArrivalUs == other.phoneArrivalUs &&
            alignedPhoneTimeMs == other.alignedPhoneTimeMs &&
            flex.contentEquals(other.flex) &&
            pitchDeg == other.pitchDeg &&
            rollDeg == other.rollDeg &&
            axG == other.axG &&
            ayG == other.ayG &&
            azG == other.azG &&
            gxDps == other.gxDps &&
            gyDps == other.gyDps &&
            gzDps == other.gzDps &&
            isRawMode == other.isRawMode
    }

    override fun hashCode(): Int {
        var result = side.hashCode()
        result = 31 * result + rawSeq
        result = 31 * result + unwrappedSeq.hashCode()
        result = 31 * result + rawTimestampMs
        result = 31 * result + unwrappedTimestampMs.hashCode()
        result = 31 * result + phoneArrivalUs.hashCode()
        result = 31 * result + alignedPhoneTimeMs.hashCode()
        result = 31 * result + flex.contentHashCode()
        result = 31 * result + pitchDeg.hashCode()
        result = 31 * result + rollDeg.hashCode()
        result = 31 * result + axG.hashCode()
        result = 31 * result + ayG.hashCode()
        result = 31 * result + azG.hashCode()
        result = 31 * result + gxDps.hashCode()
        result = 31 * result + gyDps.hashCode()
        result = 31 * result + gzDps.hashCode()
        result = 31 * result + isRawMode.hashCode()
        return result
    }
}

data class GloveStatusPacket(
    val state: GloveCalibrationState,
    val progress: Int,
    val batteryPercent: Int?,
    val flexQuality: IntArray,
    val flagsByte: Int,
    val isFlexCalibrated: Boolean,
    val isImuCalibrated: Boolean,
    val isImuPresent: Boolean,
    val isRawMode: Boolean,
    val isLeftGlove: Boolean,
    val receivedAtUs: Long = 0L
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is GloveStatusPacket) return false
        return state == other.state &&
            progress == other.progress &&
            batteryPercent == other.batteryPercent &&
            flexQuality.contentEquals(other.flexQuality) &&
            flagsByte == other.flagsByte &&
            isFlexCalibrated == other.isFlexCalibrated &&
            isImuCalibrated == other.isImuCalibrated &&
            isImuPresent == other.isImuPresent &&
            isRawMode == other.isRawMode &&
            isLeftGlove == other.isLeftGlove &&
            receivedAtUs == other.receivedAtUs
    }

    override fun hashCode(): Int {
        var result = state.hashCode()
        result = 31 * result + progress
        result = 31 * result + (batteryPercent ?: -1)
        result = 31 * result + flexQuality.contentHashCode()
        result = 31 * result + flagsByte
        result = 31 * result + isFlexCalibrated.hashCode()
        result = 31 * result + isImuCalibrated.hashCode()
        result = 31 * result + isImuPresent.hashCode()
        result = 31 * result + isRawMode.hashCode()
        result = 31 * result + isLeftGlove.hashCode()
        result = 31 * result + receivedAtUs.hashCode()
        return result
    }
}

sealed interface GloveConnectionState {
    data object Disconnected : GloveConnectionState
    data object Scanning : GloveConnectionState
    data object Connecting : GloveConnectionState
    data object Connected : GloveConnectionState
    data object Streaming : GloveConnectionState
    data class Reconnecting(val attempt: Int, val nextRetryMs: Long) : GloveConnectionState
    data class Error(val reason: String) : GloveConnectionState

    fun plainLabel(): String = when (this) {
        Disconnected -> "Disconnected"
        Scanning -> "Scanning"
        Connecting -> "Connecting"
        Connected -> "Connected"
        Streaming -> "Streaming"
        is Reconnecting -> "Reconnecting"
        is Error -> "Connection issue"
    }
}

data class DiscoveredGlove(
    val address: String,
    val name: String,
    val rssi: Int,
    val inferredSide: GloveSide?
)

data class ChartSample(
    val timeMs: Double,
    val pitchDeg: Float,
    val rollDeg: Float,
    val axG: Float,
    val ayG: Float,
    val azG: Float,
    val gxDps: Float,
    val gyDps: Float,
    val gzDps: Float
)

data class GloveSessionState(
    val side: GloveSide,
    val connectionState: GloveConnectionState = GloveConnectionState.Disconnected,
    val isStalled: Boolean = false,
    val deviceName: String? = null,
    val deviceAddress: String? = null,
    val lastRssi: Int? = null,
    val packetRateHz: Double? = null,
    val packetsReceived: Long = 0L,
    val packetsLost: Long = 0L,
    val lossPercent: Double? = null,
    val lastPacketAgeMs: Long? = null,
    val latestData: GloveDataPacket? = null,
    val latestStatus: GloveStatusPacket? = null,
    val chartHistory: List<ChartSample> = emptyList(),
    val slotMismatchWarning: String? = null
) {
    val isConnectedOrStreaming: Boolean
        get() = connectionState is GloveConnectionState.Connected ||
            connectionState is GloveConnectionState.Streaming
}
