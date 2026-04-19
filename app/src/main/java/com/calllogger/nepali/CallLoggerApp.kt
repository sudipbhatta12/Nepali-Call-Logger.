package com.calllogger.nepali

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Build
import androidx.work.Configuration
import androidx.work.WorkManager

/**
 * Application class for Nepali Call Logger.
 * Initializes notification channels and WorkManager for background sync.
 */
class CallLoggerApp : Application(), Configuration.Provider {

    companion object {
        const val CHANNEL_RECORDING = "recording_channel"
        const val CHANNEL_TRANSCRIPTION = "transcription_channel"
        const val CHANNEL_SYNC = "sync_channel"
    }

    override fun onCreate() {
        super.onCreate()
        createNotificationChannels()
        scheduleBackgroundWork()
    }

    private fun scheduleBackgroundWork() {
        // Schedule periodic sync (Sheets)
        com.calllogger.nepali.sync.SheetsSyncManager(this).schedulePeriodicSync()

        // Schedule folder watcher (Auto-Import)
        val constraints = androidx.work.Constraints.Builder()
            .setRequiresStorageNotLow(true)
            .build()

        val folderWatchRequest = androidx.work.PeriodicWorkRequestBuilder<com.calllogger.nepali.worker.FolderWatcherWorker>(
            15, java.util.concurrent.TimeUnit.MINUTES
        )
            .setConstraints(constraints)
            .build()

        WorkManager.getInstance(this).enqueueUniquePeriodicWork(
            "folder_watcher_work",
            androidx.work.ExistingPeriodicWorkPolicy.UPDATE,
            folderWatchRequest
        )

        // Schedule transcription backfill (checks for uploaded/imported files)
        val transcriptionRequest = androidx.work.PeriodicWorkRequestBuilder<com.calllogger.nepali.worker.TranscriptionWorker>(
            15, java.util.concurrent.TimeUnit.MINUTES
        )
            .setConstraints(constraints)
            .build()

        WorkManager.getInstance(this).enqueueUniquePeriodicWork(
            "transcription_worker",
            androidx.work.ExistingPeriodicWorkPolicy.UPDATE,
            transcriptionRequest
        )
    }

    /**
     * Creates notification channels required by Android 8.0+
     */
    private fun createNotificationChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val notificationManager = getSystemService(NotificationManager::class.java)

            // Recording channel - High priority for active recording
            val recordingChannel = NotificationChannel(
                CHANNEL_RECORDING,
                "Call Recording",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Shows when a call is being recorded"
                setShowBadge(false)
            }

            // Transcription channel - Shows AI processing status
            val transcriptionChannel = NotificationChannel(
                CHANNEL_TRANSCRIPTION,
                "Transcription",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Shows when audio is being transcribed"
            }

            // Sync channel - Shows upload status
            val syncChannel = NotificationChannel(
                CHANNEL_SYNC,
                "Data Sync",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Shows when data is syncing to Google Sheets"
            }

            notificationManager.createNotificationChannels(
                listOf(recordingChannel, transcriptionChannel, syncChannel)
            )
        }
    }

    /**
     * WorkManager configuration for background sync tasks
     */
    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setMinimumLoggingLevel(android.util.Log.INFO)
            .build()
}
