package com.calllogger.nepali.data

import androidx.room.*
import kotlinx.coroutines.flow.Flow

/**
 * Data Access Object for CallRecording entities.
 * Provides methods for CRUD operations on recordings.
 */
@Dao
interface CallRecordingDao {

    /**
     * Get all recordings ordered by timestamp (newest first)
     */
    @Query("SELECT * FROM call_recordings ORDER BY timestamp DESC")
    fun getAllRecordings(): Flow<List<CallRecording>>

    /**
     * Get a single recording by ID
     */
    @Query("SELECT * FROM call_recordings WHERE id = :id")
    suspend fun getRecordingById(id: Long): CallRecording?

    /**
     * Get a single recording by file path (to check duplicates)
     */
    @Query("SELECT * FROM call_recordings WHERE filePath = :path LIMIT 1")
    suspend fun getRecordingByPath(path: String): CallRecording?

    /**
     * Get a single recording by file name (to check duplicates)
     */
    @Query("SELECT * FROM call_recordings WHERE fileName = :fileName LIMIT 1")
    suspend fun getRecordingByFileName(fileName: String): CallRecording?

    @Query("SELECT * FROM call_recordings WHERE isTranscribed = 0 AND transcriptionError IS NULL")
    suspend fun getUntranscribedRecordings(): List<CallRecording>

    /**
     * Get recordings by ID (observable)
     */
    @Query("SELECT * FROM call_recordings WHERE id = :id")
    fun getRecordingByIdFlow(id: Long): Flow<CallRecording?>



    /**
     * Get recordings that haven't been synced to Google Sheets
     */
    @Query("SELECT * FROM call_recordings WHERE isSyncedToSheets = 0 AND isTranscribed = 1 ORDER BY timestamp ASC")
    suspend fun getUnsyncedRecordings(): List<CallRecording>

    /**
     * Get recordings from today (for daily summary)
     */
    @Query("SELECT * FROM call_recordings WHERE timestamp >= :startOfDay ORDER BY timestamp ASC")
    suspend fun getRecordingsFromToday(startOfDay: Long): List<CallRecording>

    /**
     * Insert a new recording (ignores if duplicate path/name exists)
     */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(recording: CallRecording): Long

    /**
     * Update an existing recording
     */
    @Update
    suspend fun update(recording: CallRecording)

    /**
     * Delete a recording
     */
    @Delete
    suspend fun delete(recording: CallRecording)

    /**
     * Delete a recording by ID
     */
    @Query("DELETE FROM call_recordings WHERE id = :id")
    suspend fun deleteById(id: Long)

    /**
     * Get count of all recordings
     */
    @Query("SELECT COUNT(*) FROM call_recordings")
    fun getRecordingCount(): Flow<Int>

    /**
     * Get count of unsynced recordings
     */
    @Query("SELECT COUNT(*) FROM call_recordings WHERE isSyncedToSheets = 0")
    fun getUnsyncedCount(): Flow<Int>

    /**
     * Update transcription status
     */
    @Query("""
        UPDATE call_recordings SET 
            transcriptNepali = :nepali,
            transcriptEnglish = :english,
            extractedName = :name,
            extractedPosition = :position,
            extractedAddress = :address,
            extractedReason = :reason,
            summary = :summary,
            isTranscribed = 1,
            transcriptionError = null,
            transcribedAt = :timestamp
        WHERE id = :id
    """)
    suspend fun updateTranscription(
        id: Long,
        nepali: String,
        english: String,
        name: String?,
        position: String?,
        address: String?,
        reason: String?,
        summary: String,
        timestamp: Long = System.currentTimeMillis()
    )

    /**
     * Mark transcription as failed
     */
    @Query("UPDATE call_recordings SET transcriptionError = :error WHERE id = :id")
    suspend fun markTranscriptionFailed(id: Long, error: String)

    /**
     * Mark as synced to Google Sheets
     */
    @Query("UPDATE call_recordings SET isSyncedToSheets = 1, syncError = null, syncedAt = :timestamp WHERE id = :id")
    suspend fun markAsSynced(id: Long, timestamp: Long = System.currentTimeMillis())

    /**
     * Mark sync as failed
     */
    @Query("UPDATE call_recordings SET syncError = :error WHERE id = :id")
    suspend fun markSyncFailed(id: Long, error: String)
}
