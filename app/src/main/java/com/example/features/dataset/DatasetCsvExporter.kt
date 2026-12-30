package com.example.features.dataset

import android.content.Context
import android.net.Uri
import androidx.core.content.FileProvider
import com.example.core.data.DatasetRepository
import com.example.core.data.db.RecordingEntity
import com.example.core.data.db.SampleEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedWriter
import java.io.File
import java.io.OutputStreamWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class CsvExportResult(
    val fileName: String,
    val shareUri: Uri,
    val recordingCount: Int,
    val sampleCount: Int
)

object CsvFormatter {
    const val HEADER =
        "recording_id,label,repetition_index,devices,sampling_hz,duration_ms," +
            "quality_status,cal_flags,device_side,sample_no,seq,device_t_ms,phone_time_us," +
            "flex_thumb,flex_index,flex_middle,flex_ring,flex_little," +
            "pitch_deg,roll_deg,ax_g,ay_g,az_g,gx_dps,gy_dps,gz_dps"

    fun escapeCsv(value: String): String {
        val needsQuotes = value.any { it == ',' || it == '"' || it == '\n' || it == '\r' }
        return if (!needsQuotes) {
            value
        } else {
            "\"" + value.replace("\"", "\"\"") + "\""
        }
    }

    fun formatSampleRow(recording: RecordingEntity, sample: SampleEntity): String {
        val calFlags = when (sample.deviceSide) {
            "L" -> recording.leftCalibrationFlags
            "R" -> recording.rightCalibrationFlags
            else -> null
        }
        return buildString(180) {
            append(escapeCsv(recording.id)).append(',')
            append(escapeCsv(recording.label)).append(',')
            append(recording.repetitionIndex).append(',')
            append(escapeCsv(recording.devices)).append(',')
            append(recording.samplingHz).append(',')
            append(recording.durationMs).append(',')
            append(escapeCsv(recording.qualityStatus)).append(',')
            append(calFlags?.toString() ?: "").append(',')
            append(escapeCsv(sample.deviceSide)).append(',')
            append(sample.sampleNo).append(',')
            append(sample.seq).append(',')
            append(sample.deviceTMsUnwrapped).append(',')
            append(sample.phoneTimeUs).append(',')
            append(sample.flexThumb).append(',')
            append(sample.flexIndex).append(',')
            append(sample.flexMiddle).append(',')
            append(sample.flexRing).append(',')
            append(sample.flexLittle).append(',')
            append(String.format(Locale.US, "%.2f", sample.pitchDeg)).append(',')
            append(String.format(Locale.US, "%.2f", sample.rollDeg)).append(',')
            append(String.format(Locale.US, "%.4f", sample.axG)).append(',')
            append(String.format(Locale.US, "%.4f", sample.ayG)).append(',')
            append(String.format(Locale.US, "%.4f", sample.azG)).append(',')
            append(String.format(Locale.US, "%.2f", sample.gxDps)).append(',')
            append(String.format(Locale.US, "%.2f", sample.gyDps)).append(',')
            append(String.format(Locale.US, "%.2f", sample.gzDps))
        }
    }
}

class DatasetCsvExporter(
    private val context: Context,
    private val datasetRepository: DatasetRepository
) {
    fun suggestFileName(labelFilter: String?): String {
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val slug = labelFilter
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?.replace(Regex("[^A-Za-z0-9_-]+"), "_")
            ?.trim('_')
            ?.lowercase(Locale.US)
            ?.takeIf { it.isNotEmpty() }
        return if (slug != null) {
            "signvocal_${slug}_$stamp.csv"
        } else {
            "signvocal_dataset_$stamp.csv"
        }
    }

    suspend fun exportToCacheForShare(labelFilter: String?): CsvExportResult = withContext(Dispatchers.IO) {
        val recordings = datasetRepository.getRecordingsForExport(labelFilter)
        if (recordings.isEmpty()) {
            error("No recordings to export.")
        }

        val exportDir = File(context.cacheDir, "exports").apply {
            if (!exists()) mkdirs()
        }
        // Clean previous temporary exports to keep cache tidy
        exportDir.listFiles()?.forEach { old ->
            if (old.isFile && old.name.endsWith(".csv")) old.delete()
        }

        val fileName = suggestFileName(labelFilter)
        val outFile = File(exportDir, fileName)
        var totalSamples = 0

        outFile.bufferedWriter(Charsets.UTF_8).use { writer ->
            totalSamples = writeCsvContent(writer, recordings)
        }

        if (totalSamples == 0) {
            outFile.delete()
            error("Selected recordings contain no sensor samples.")
        }

        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            outFile
        )

        CsvExportResult(
            fileName = fileName,
            shareUri = uri,
            recordingCount = recordings.size,
            sampleCount = totalSamples
        )
    }

    suspend fun exportToUri(targetUri: Uri, labelFilter: String?): Pair<Int, Int> = withContext(Dispatchers.IO) {
        val recordings = datasetRepository.getRecordingsForExport(labelFilter)
        if (recordings.isEmpty()) {
            error("No recordings to export.")
        }

        var totalSamples = 0
        val stream = context.contentResolver.openOutputStream(targetUri)
            ?: error("Could not open destination file.")

        stream.use { os ->
            BufferedWriter(OutputStreamWriter(os, Charsets.UTF_8)).use { writer ->
                totalSamples = writeCsvContent(writer, recordings)
            }
        }

        if (totalSamples == 0) {
            error("Selected recordings contain no sensor samples.")
        }

        recordings.size to totalSamples
    }

    private suspend fun writeCsvContent(
        writer: BufferedWriter,
        recordings: List<RecordingEntity>
    ): Int {
        writer.write(CsvFormatter.HEADER)
        writer.newLine()
        var totalSamples = 0
        for (recording in recordings) {
            val samples = datasetRepository.getSamplesForRecording(recording.id)
            for (sample in samples) {
                writer.write(CsvFormatter.formatSampleRow(recording, sample))
                writer.newLine()
                totalSamples++
            }
        }
        writer.flush()
        return totalSamples
    }
}
