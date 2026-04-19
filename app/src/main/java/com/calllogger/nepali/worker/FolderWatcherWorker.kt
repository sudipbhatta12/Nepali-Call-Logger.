package com.calllogger.nepali.worker

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import androidx.documentfile.provider.DocumentFile
import com.calllogger.nepali.data.CallDatabase
import com.calllogger.nepali.data.CallRecording
import com.calllogger.nepali.data.CallType
import com.calllogger.nepali.data.PreferencesManager
import kotlinx.coroutines.flow.first
import java.io.File
import java.util.Date

class FolderWatcherWorker(
    context: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(context, workerParams) {

    private val TAG = "FolderWatcherWorker"
    private val database = CallDatabase.getDatabase(context)
    private val preferencesManager = PreferencesManager(context)

    override suspend fun doWork(): Result {
        Log.d(TAG, "Starting Folder Scan...")

        val folderUriString = preferencesManager.customWatchFolderUri.first()
        if (folderUriString.isBlank()) {
            Log.d(TAG, "No watch folder configured")
            return Result.success() // Nothing to do
        }

        // Get the setup timestamp - only import files NEWER than this
        val setupTimestamp = preferencesManager.folderSetupTimestamp.first()
        Log.d(TAG, "Setup timestamp: $setupTimestamp (${Date(setupTimestamp)})")

        try {
            val folderUri = Uri.parse(folderUriString)
            val folder = DocumentFile.fromTreeUri(applicationContext, folderUri)

            if (folder == null || !folder.exists()) {
                Log.e(TAG, "Watch folder not accessible")
                return Result.failure()
            }

            val files = folder.listFiles()
            var importedCount = 0
            var skippedOld = 0

            for (file in files) {
                if (file.isFile && isAudioFile(file.name)) {
                    // Skip files older than setup time
                    if (setupTimestamp > 0 && file.lastModified() < setupTimestamp) {
                        skippedOld++
                        continue
                    }
                    
                    if (!isAlreadyImported(file.uri.toString(), file.name)) {
                        importFile(file)
                        importedCount++
                    }
                }
            }

            Log.d(TAG, "Scan complete. Imported $importedCount new files. Skipped $skippedOld old files.")
            return Result.success()

        } catch (e: Exception) {
            Log.e(TAG, "Error watching folder", e)
            return Result.retry()
        }
    }

    private fun isAudioFile(name: String?): Boolean {
        return name?.endsWith(".mp3", true) == true ||
                name?.endsWith(".m4a", true) == true ||
                name?.endsWith(".wav", true) == true ||
                name?.endsWith(".amr", true) == true ||
                name?.endsWith(".3gp", true) == true ||
                name?.endsWith(".ogg", true) == true
    }

    private suspend fun isAlreadyImported(path: String, fileName: String?): Boolean {
        // Check by path
        if (database.callRecordingDao().getRecordingByPath(path) != null) {
            return true
        }
        // Also check by filename to prevent duplicates from different paths
        if (fileName != null && database.callRecordingDao().getRecordingByFileName(fileName) != null) {
            return true
        }
        return false
    }

    /**
     * Parse phone number from filename.
     * Common formats:
     * - 9841234567_20260112_120000.m4a
     * - Call_9841234567_20260112.mp3
     * - 9841234567.m4a
     * - +977-9841234567_date.m4a
     */
    private fun parsePhoneNumber(fileName: String?): String {
        if (fileName.isNullOrBlank()) return "Unknown"
        
        // Remove file extension
        val nameWithoutExt = fileName.substringBeforeLast(".")
        
        // Try to find a sequence of digits that looks like a phone number (7+ digits)
        val phonePattern = Regex("[+]?[0-9\\-]{7,15}")
        val matches = phonePattern.findAll(nameWithoutExt).toList()
        
        if (matches.isNotEmpty()) {
            // Take the first match and clean it up
            val phone = matches.first().value.replace("-", "")
            Log.d(TAG, "Parsed phone number: $phone from filename: $fileName")
            return phone
        }
        
        return "Unknown"
    }

    private suspend fun importFile(file: DocumentFile) {
        val phoneNumber = parsePhoneNumber(file.name)
        
        val recording = CallRecording(
            phoneNumber = phoneNumber,
            contactName = null, // Will be resolved later if needed
            callType = CallType.UNKNOWN,
            timestamp = file.lastModified(),
            duration = 0, // Will be updated during processing or playback
            fileName = file.name ?: "Unknown.mp3",
            filePath = file.uri.toString(),
            fileSize = file.length(),
            isTranscribed = false,
            isSyncedToSheets = false
        )

        val newId = database.callRecordingDao().insert(recording)
        Log.d(TAG, "Imported file: ${file.name} (Phone: $phoneNumber) with ID: $newId")
        
        // Trigger transcription immediately
        com.calllogger.nepali.ai.TranscriptionManager(applicationContext).transcribeRecording(newId)
    }
}

