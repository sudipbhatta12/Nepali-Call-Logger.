package com.calllogger.nepali.data

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * Data model for a call recording.
 * Stored in Room database and synced to Google Sheets.
 */
@Entity(tableName = "call_recordings")
data class CallRecording(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    
    // Call metadata
    val phoneNumber: String = "",
    val contactName: String? = null,
    val callType: CallType = CallType.UNKNOWN,
    val timestamp: Long = System.currentTimeMillis(),
    val duration: Long = 0, // in seconds
    
    // Recording file info
    val fileName: String = "",
    val filePath: String = "",
    val fileSize: Long = 0, // in bytes
    
    // AI Transcription results
    val transcriptNepali: String? = null,
    val transcriptEnglish: String? = null,
    val extractedName: String? = null,
    val extractedPosition: String? = null,
    val extractedAddress: String? = null,
    val extractedReason: String? = null,
    val summary: String? = null,
    
    // Processing status
    val isTranscribed: Boolean = false,
    val isSyncedToSheets: Boolean = false,
    val transcriptionError: String? = null,
    val syncError: String? = null,
    
    // Timestamps for processing
    val transcribedAt: Long? = null,
    val syncedAt: Long? = null
)

/**
 * Type of call (incoming, outgoing, or unknown)
 */
enum class CallType {
    INCOMING,
    OUTGOING,
    UNKNOWN
}
