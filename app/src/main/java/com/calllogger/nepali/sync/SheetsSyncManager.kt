package com.calllogger.nepali.sync

import android.content.Context
import android.util.Log
import androidx.work.*
import com.calllogger.nepali.data.CallDatabase
import com.calllogger.nepali.data.CallRecording
import com.calllogger.nepali.data.PreferencesManager
import com.google.gson.Gson
import kotlinx.coroutines.flow.first
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * Manages syncing transcribed recordings to Google Sheets.
 * Uses a Google Apps Script web app as the backend.
 */
class SheetsSyncManager(private val context: Context) {

    companion object {
        private const val TAG = "SheetsSyncManager"
        private const val SYNC_WORK_NAME = "recording_sync_work"
    }

    private val database = CallDatabase.getDatabase(context)
    private val preferencesManager = PreferencesManager(context)
    private val gson = Gson()
    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()

    /**
     * Schedule periodic sync using WorkManager.
     * Syncs every 15 minutes when connected to internet.
     */
    fun schedulePeriodicSync() {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()

        val syncRequest = PeriodicWorkRequestBuilder<SyncWorker>(
            15, TimeUnit.MINUTES
        )
            .setConstraints(constraints)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 5, TimeUnit.MINUTES)
            .build()

        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            SYNC_WORK_NAME,
            ExistingPeriodicWorkPolicy.UPDATE,
            syncRequest
        )

        Log.d(TAG, "Periodic sync scheduled")
    }

    /**
     * Trigger immediate one-time sync
     */
    fun syncNow() {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()

        val syncRequest = OneTimeWorkRequestBuilder<SyncWorker>()
            .setConstraints(constraints)
            .build()

        WorkManager.getInstance(context).enqueue(syncRequest)
        Log.d(TAG, "Immediate sync triggered")
    }

    /**
     * Sync a single recording to Google Sheets
     */
    suspend fun syncRecording(recording: CallRecording): Boolean {
        try {
            val scriptUrl = preferencesManager.sheetsScriptUrl.first()
            val apiKey = preferencesManager.sheetsApiKey.first()

            if (scriptUrl.isBlank()) {
                Log.e(TAG, "Sheets Script URL not configured")
                return false
            }

            // Prepare data payload
            val date = Date(recording.timestamp)
            val dateFormat = SimpleDateFormat("yyyy-MM-dd hh:mm:ss a", Locale.getDefault())
            val yearFormat = SimpleDateFormat("yyyy", Locale.getDefault())
            val monthFormat = SimpleDateFormat("MMMM", Locale.getDefault())

            val payload = mapOf(
                "timestamp" to dateFormat.format(date),
                "year" to yearFormat.format(date),
                "month" to monthFormat.format(date),
                "phoneNumber" to recording.phoneNumber,
                "contactName" to (recording.contactName ?: ""),
                "callType" to recording.callType.name,
                "duration" to recording.duration,
                "transcriptNepali" to (recording.transcriptNepali ?: ""),
                "transcriptEnglish" to (recording.transcriptEnglish ?: ""),
                "extractedName" to (recording.extractedName ?: ""),
                "extractedPosition" to (recording.extractedPosition ?: ""),
                "extractedAddress" to (recording.extractedAddress ?: ""),
                "extractedReason" to (recording.extractedReason ?: ""),
                "summary" to (recording.summary ?: "")
            )

            val jsonBody = gson.toJson(payload)
            val requestBody = jsonBody.toRequestBody("application/json".toMediaType())

            val requestBuilder = Request.Builder()
                .url(scriptUrl)
                .post(requestBody)
                .header("Content-Type", "application/json")

            // Add API key if configured
            if (apiKey.isNotBlank()) {
                requestBuilder.header("X-API-Key", apiKey)
            }

            val request = requestBuilder.build()

            // Execute request
            httpClient.newCall(request).execute().use { response ->
                if (response.isSuccessful) {
                    val bodyString = response.body?.string()
                    Log.d(TAG, "Recording synced successfully: ${recording.id}, Response: $bodyString")
                    
                    // Try to parse sheet URL from response for auto-configuration
                    if (!bodyString.isNullOrBlank()) {
                        try {
                            val json = org.json.JSONObject(bodyString)
                            if (json.has("sheetUrl")) {
                                val sheetUrl = json.getString("sheetUrl")
                                // Save it!
                                kotlinx.coroutines.runBlocking {
                                    preferencesManager.setSheetsViewUrl(sheetUrl)
                                }
                            }
                        } catch (e: Exception) {
                            Log.e(TAG, "Failed to parse response JSON", e)
                        }
                    }

                    database.callRecordingDao().markAsSynced(recording.id)
                    return true
                } else {
                    val error = "HTTP ${response.code}: ${response.message}"
                    Log.e(TAG, "Sync failed: $error")
                    database.callRecordingDao().markSyncFailed(recording.id, error)
                    return false
                }
            }

        } catch (e: IOException) {
            Log.e(TAG, "Network error during sync", e)
            database.callRecordingDao().markSyncFailed(recording.id, "Network error: ${e.message}")
            return false
        } catch (e: Exception) {
            Log.e(TAG, "Sync error", e)
            database.callRecordingDao().markSyncFailed(recording.id, "Error: ${e.message}")
            return false
        }
    }

    /**
     * WorkManager Worker for background sync
     */
    class SyncWorker(
        context: Context,
        workerParams: WorkerParameters
    ) : CoroutineWorker(context, workerParams) {

        override suspend fun doWork(): Result {
            Log.d(TAG, "SyncWorker starting")

            val database = CallDatabase.getDatabase(applicationContext)
            val syncManager = SheetsSyncManager(applicationContext)

            // Get all unsynced recordings
            val unsyncedRecordings = database.callRecordingDao().getUnsyncedRecordings()
            Log.d(TAG, "Found ${unsyncedRecordings.size} unsynced recordings")

            var successCount = 0
            var failCount = 0

            for (recording in unsyncedRecordings) {
                if (syncManager.syncRecording(recording)) {
                    successCount++
                } else {
                    failCount++
                }
            }

            Log.d(TAG, "Sync complete: $successCount success, $failCount failed")

            return if (failCount > 0 && successCount == 0) {
                Result.retry()
            } else {
                Result.success()
            }
        }
    }
}
