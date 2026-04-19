package com.calllogger.nepali.worker

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.calllogger.nepali.ai.TranscriptionManager
import android.util.Log

class RetryTranscriptionWorker(
    context: Context,
    params: WorkerParameters
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val recordingId = inputData.getLong("recording_id", -1)
        if (recordingId == -1L) return Result.failure()

        Log.d("RetryWorker", "Retrying transcription for ID: $recordingId")

        val transcriptionManager = TranscriptionManager(applicationContext)
        
        // We will add this method to TranscriptionManager shortly
        return try {
            val success = transcriptionManager.retryTranscription(recordingId)
            if (success) {
                Result.success()
            } else {
                // If it fails again, returning retry() triggers WorkManager's exponential backoff
                Result.retry()
            }
        } catch (e: Exception) {
            Log.e("RetryWorker", "Retry failed", e)
            Result.retry()
        }
    }
    override suspend fun getForegroundInfo(): androidx.work.ForegroundInfo {
        return createForegroundInfo(applicationContext)
    }

    private fun createForegroundInfo(context: Context): androidx.work.ForegroundInfo {
        val notification = androidx.core.app.NotificationCompat.Builder(context, com.calllogger.nepali.CallLoggerApp.CHANNEL_RECORDING)
            .setContentTitle("Processing Call")
            .setContentText("Transcribing audio with Gemini AI...")
            .setSmallIcon(com.calllogger.nepali.R.drawable.ic_mic)
            .setOngoing(true)
            .build()
            
        // FOREGROUND_SERVICE_TYPE_DATA_SYNC is ideal, but MICROPHONE is what we have in manifest declared for service. 
        // For Worker, creating a generic foreground info is usually enough unless strict types enforced.
        // Android 14 might require distinct types.
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
             return androidx.work.ForegroundInfo(
                1002, // Different ID than recording service
                notification,
                android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            )
        }
        return androidx.work.ForegroundInfo(1002, notification)
    }
}
