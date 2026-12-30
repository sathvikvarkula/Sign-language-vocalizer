package com.example.core.data

import androidx.room.withTransaction
import com.example.BuildConfig
import com.example.core.data.db.GestureEntity
import com.example.core.data.db.RecordingEntity
import com.example.core.data.db.RecordingSummaryRow
import com.example.core.data.db.SampleEntity
import com.example.core.data.db.SignVocalDatabase
import com.example.core.models.GloveDataPacket
import com.example.features.dataset.RecordingQualityEvaluator
import com.example.features.dataset.RecordingQualityReport
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.util.UUID

enum class HandsSelection(val label: String, val dbCode: String) {
    BOTH("Both", "L+R"),
    LEFT_ONLY("Left", "L"),
    RIGHT_ONLY("Right", "R")
}

data class SavedRecordingSummary(
    val recordingId: String,
    val label: String,
    val repetitionIndex: Int,
    val leftSampleCount: Int,
    val rightSampleCount: Int,
    val durationMs: Long
)

class DatasetRepository(private val database: SignVocalDatabase) {

    private val dao = database.signVocalDao()

    fun observeRecordingCount(label: String): Flow<Int> =
        dao.observeRecordingCountForLabel(label.trim())

    fun observeRecordingSummaries(): Flow<List<RecordingSummaryRow>> =
        dao.observeRecordingSummaries()

    suspend fun saveRecording(
        label: String,
        repetitionIndex: Int,
        samplingHz: Int,
        durationMs: Long,
        handsSelection: HandsSelection,
        leftCalibrationFlags: Int?,
        rightCalibrationFlags: Int?,
        leftSamples: List<GloveDataPacket>,
        rightSamples: List<GloveDataPacket>
    ): SavedRecordingSummary = withContext(Dispatchers.IO) {
        val cleanLabel = label.trim()
        val recordingId = UUID.randomUUID().toString()
        val createdAtMs = System.currentTimeMillis()

        val qualityReport = RecordingQualityEvaluator.evaluatePackets(
            handsSelection = handsSelection,
            samplingHz = samplingHz,
            durationMs = durationMs,
            leftCalibrationFlags = leftCalibrationFlags,
            rightCalibrationFlags = rightCalibrationFlags,
            leftSamples = leftSamples,
            rightSamples = rightSamples
        )

        val entities = ArrayList<SampleEntity>(leftSamples.size + rightSamples.size)
        leftSamples.forEachIndexed { index, pkt ->
            entities.add(pkt.toSampleEntity(recordingId = recordingId, sideCode = "L", sampleNo = index))
        }
        rightSamples.forEachIndexed { index, pkt ->
            entities.add(pkt.toSampleEntity(recordingId = recordingId, sideCode = "R", sampleNo = index))
        }

        database.withTransaction {
            dao.insertGestureIfAbsent(GestureEntity(label = cleanLabel, createdAtMs = createdAtMs))
            dao.insertRecording(
                RecordingEntity(
                    id = recordingId,
                    label = cleanLabel,
                    repetitionIndex = repetitionIndex,
                    createdAtMs = createdAtMs,
                    samplingHz = samplingHz,
                    durationMs = durationMs,
                    devices = handsSelection.dbCode,
                    leftCalibrationFlags = leftCalibrationFlags,
                    rightCalibrationFlags = rightCalibrationFlags,
                    qualityStatus = qualityReport.status.dbCode,
                    qualityMetricsJson = qualityReport.toJson(),
                    appVersion = BuildConfig.VERSION_NAME
                )
            )
            if (entities.isNotEmpty()) {
                dao.insertSamples(entities)
            }
        }

        SavedRecordingSummary(
            recordingId = recordingId,
            label = cleanLabel,
            repetitionIndex = repetitionIndex,
            leftSampleCount = leftSamples.size,
            rightSampleCount = rightSamples.size,
            durationMs = durationMs
        )
    }

    suspend fun verifyRecordingQuality(recordingId: String): RecordingQualityReport? = withContext(Dispatchers.IO) {
        val recording = dao.getRecordingById(recordingId) ?: return@withContext null
        val samples = dao.getSamplesForRecording(recordingId)
        val report = RecordingQualityEvaluator.evaluateEntities(
            devicesCode = recording.devices,
            samplingHz = recording.samplingHz,
            durationMs = recording.durationMs,
            leftCalibrationFlags = recording.leftCalibrationFlags,
            rightCalibrationFlags = recording.rightCalibrationFlags,
            samples = samples
        )
        dao.updateRecordingQuality(
            recordingId = recordingId,
            qualityStatus = report.status.dbCode,
            qualityMetricsJson = report.toJson()
        )
        report
    }

    suspend fun getRecordingsForExport(labelFilter: String?): List<RecordingEntity> = withContext(Dispatchers.IO) {
        if (labelFilter.isNullOrBlank()) {
            dao.getAllRecordingsOrdered()
        } else {
            dao.getRecordingsByLabelOrdered(labelFilter.trim())
        }
    }

    suspend fun getSamplesForRecording(recordingId: String): List<SampleEntity> = withContext(Dispatchers.IO) {
        dao.getSamplesForRecording(recordingId)
    }

    suspend fun deleteRecording(recordingId: String) = withContext(Dispatchers.IO) {
        database.withTransaction {
            val existing = dao.getRecordingById(recordingId)
            dao.deleteRecordingById(recordingId)
            if (existing != null) {
                dao.deleteGestureIfEmpty(existing.label)
            }
        }
    }

    suspend fun deleteGesture(label: String) = withContext(Dispatchers.IO) {
        database.withTransaction {
            dao.deleteRecordingsByLabel(label)
            dao.deleteGestureIfEmpty(label)
        }
    }

    private fun GloveDataPacket.toSampleEntity(
        recordingId: String,
        sideCode: String,
        sampleNo: Int
    ): SampleEntity {
        return SampleEntity(
            recordingId = recordingId,
            deviceSide = sideCode,
            sampleNo = sampleNo,
            seq = unwrappedSeq,
            deviceTMsUnwrapped = unwrappedTimestampMs,
            phoneTimeUs = phoneArrivalUs,
            flexThumb = flex[0],
            flexIndex = flex[1],
            flexMiddle = flex[2],
            flexRing = flex[3],
            flexLittle = flex[4],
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
}
