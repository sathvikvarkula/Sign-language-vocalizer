package com.example.core.data.db

import android.content.Context
import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "gestures")
data class GestureEntity(
    @PrimaryKey val label: String,
    @ColumnInfo(name = "created_at") val createdAtMs: Long
)

@Entity(
    tableName = "recordings",
    indices = [Index(value = ["label"])]
)
data class RecordingEntity(
    @PrimaryKey val id: String,
    val label: String,
    @ColumnInfo(name = "repetition_index") val repetitionIndex: Int,
    @ColumnInfo(name = "created_at") val createdAtMs: Long,
    @ColumnInfo(name = "sampling_hz") val samplingHz: Int,
    @ColumnInfo(name = "duration_ms") val durationMs: Long,
    val devices: String,
    @ColumnInfo(name = "left_cal_flags") val leftCalibrationFlags: Int?,
    @ColumnInfo(name = "right_cal_flags") val rightCalibrationFlags: Int?,
    @ColumnInfo(name = "quality_status") val qualityStatus: String,
    @ColumnInfo(name = "quality_metrics_json") val qualityMetricsJson: String,
    @ColumnInfo(name = "app_version") val appVersion: String
)

@Entity(
    tableName = "samples",
    foreignKeys = [
        ForeignKey(
            entity = RecordingEntity::class,
            parentColumns = ["id"],
            childColumns = ["recording_id"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["recording_id"])]
)
data class SampleEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    @ColumnInfo(name = "recording_id") val recordingId: String,
    @ColumnInfo(name = "device_side") val deviceSide: String,
    @ColumnInfo(name = "sample_no") val sampleNo: Int,
    val seq: Long,
    @ColumnInfo(name = "device_t_ms") val deviceTMsUnwrapped: Long,
    @ColumnInfo(name = "phone_time_us") val phoneTimeUs: Long,
    @ColumnInfo(name = "flex_thumb") val flexThumb: Int,
    @ColumnInfo(name = "flex_index") val flexIndex: Int,
    @ColumnInfo(name = "flex_middle") val flexMiddle: Int,
    @ColumnInfo(name = "flex_ring") val flexRing: Int,
    @ColumnInfo(name = "flex_little") val flexLittle: Int,
    @ColumnInfo(name = "pitch_deg") val pitchDeg: Float,
    @ColumnInfo(name = "roll_deg") val rollDeg: Float,
    @ColumnInfo(name = "ax_g") val axG: Float,
    @ColumnInfo(name = "ay_g") val ayG: Float,
    @ColumnInfo(name = "az_g") val azG: Float,
    @ColumnInfo(name = "gx_dps") val gxDps: Float,
    @ColumnInfo(name = "gy_dps") val gyDps: Float,
    @ColumnInfo(name = "gz_dps") val gzDps: Float
)

data class RecordingSummaryRow(
    val id: String,
    val label: String,
    @ColumnInfo(name = "repetition_index") val repetitionIndex: Int,
    @ColumnInfo(name = "created_at") val createdAtMs: Long,
    @ColumnInfo(name = "sampling_hz") val samplingHz: Int,
    @ColumnInfo(name = "duration_ms") val durationMs: Long,
    val devices: String,
    @ColumnInfo(name = "left_cal_flags") val leftCalibrationFlags: Int?,
    @ColumnInfo(name = "right_cal_flags") val rightCalibrationFlags: Int?,
    @ColumnInfo(name = "quality_status") val qualityStatus: String,
    @ColumnInfo(name = "quality_metrics_json") val qualityMetricsJson: String,
    @ColumnInfo(name = "app_version") val appVersion: String,
    @ColumnInfo(name = "left_sample_count") val leftSampleCount: Int,
    @ColumnInfo(name = "right_sample_count") val rightSampleCount: Int
)

@Dao
interface SignVocalDao {
    @Query("SELECT * FROM gestures ORDER BY label ASC")
    fun observeGestures(): Flow<List<GestureEntity>>

    @Query("SELECT * FROM recordings ORDER BY created_at DESC")
    fun observeRecordings(): Flow<List<RecordingEntity>>

    @Query(
        """
        SELECT r.*,
            (SELECT COUNT(*) FROM samples s WHERE s.recording_id = r.id AND s.device_side = 'L') AS left_sample_count,
            (SELECT COUNT(*) FROM samples s WHERE s.recording_id = r.id AND s.device_side = 'R') AS right_sample_count
        FROM recordings r
        ORDER BY r.created_at DESC
        """
    )
    fun observeRecordingSummaries(): Flow<List<RecordingSummaryRow>>

    @Query("SELECT COUNT(*) FROM recordings WHERE label = :label")
    fun observeRecordingCountForLabel(label: String): Flow<Int>

    @Query("SELECT * FROM recordings ORDER BY label ASC, repetition_index ASC, created_at ASC")
    suspend fun getAllRecordingsOrdered(): List<RecordingEntity>

    @Query("SELECT * FROM recordings WHERE label = :label ORDER BY repetition_index ASC, created_at ASC")
    suspend fun getRecordingsByLabelOrdered(label: String): List<RecordingEntity>

    @Query("SELECT * FROM recordings WHERE id = :recordingId LIMIT 1")
    suspend fun getRecordingById(recordingId: String): RecordingEntity?

    @Query("SELECT * FROM samples WHERE recording_id = :recordingId ORDER BY device_side ASC, sample_no ASC")
    suspend fun getSamplesForRecording(recordingId: String): List<SampleEntity>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertGestureIfAbsent(gesture: GestureEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertRecording(recording: RecordingEntity)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertSamples(samples: List<SampleEntity>)

    @Query("UPDATE recordings SET quality_status = :qualityStatus, quality_metrics_json = :qualityMetricsJson WHERE id = :recordingId")
    suspend fun updateRecordingQuality(recordingId: String, qualityStatus: String, qualityMetricsJson: String)

    @Query("DELETE FROM recordings WHERE id = :recordingId")
    suspend fun deleteRecordingById(recordingId: String)

    @Query("DELETE FROM recordings WHERE label = :label")
    suspend fun deleteRecordingsByLabel(label: String)

    @Query("DELETE FROM gestures WHERE label = :label AND NOT EXISTS (SELECT 1 FROM recordings WHERE label = :label)")
    suspend fun deleteGestureIfEmpty(label: String)

    @Query("DELETE FROM gestures WHERE NOT EXISTS (SELECT 1 FROM recordings r WHERE r.label = gestures.label)")
    suspend fun pruneEmptyGestures()
}

@Database(
    entities = [GestureEntity::class, RecordingEntity::class, SampleEntity::class],
    version = 1,
    exportSchema = false
)
abstract class SignVocalDatabase : RoomDatabase() {
    abstract fun signVocalDao(): SignVocalDao

    companion object {
        @Volatile
        private var INSTANCE: SignVocalDatabase? = null

        fun getInstance(context: Context): SignVocalDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    SignVocalDatabase::class.java,
                    "signvocal.db"
                ).build().also { INSTANCE = it }
            }
        }
    }
}
