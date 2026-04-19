package com.calllogger.nepali.service

import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.media.MediaRecorder
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.util.Log
import androidx.core.app.NotificationCompat
import com.calllogger.nepali.CallLoggerApp
import com.calllogger.nepali.MainActivity
import com.calllogger.nepali.R
import com.calllogger.nepali.ai.TranscriptionManager
import com.calllogger.nepali.data.CallDatabase
import com.calllogger.nepali.data.CallRecording
import com.calllogger.nepali.data.CallType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Foreground Service for recording phone calls.
 * 
 * Features:
 * - Records audio using MediaRecorder with VOICE_RECOGNITION source
 * - Shows persistent notification during recording
 * - Saves recordings to app's private storage
 * - Triggers AI transcription when recording ends
 */
class RecordingService : Service() {

    companion object {
        private const val TAG = "RecordingService"
        private const val NOTIFICATION_ID = 1001

        // Intent actions
        const val ACTION_START_RECORDING = "com.calllogger.nepali.START_RECORDING"
        const val ACTION_STOP_RECORDING = "com.calllogger.nepali.STOP_RECORDING"
        
        // Intent extras
        const val EXTRA_PHONE_NUMBER = "phone_number"
        const val EXTRA_CALL_TYPE = "call_type"
    }

    private val serviceScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    
    private var mediaRecorder: MediaRecorder? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var currentRecordingFile: File? = null
    private var recordingStartTime: Long = 0
    private var currentPhoneNumber: String = "Unknown"
    private var currentCallType: CallType = CallType.UNKNOWN

    private lateinit var database: CallDatabase
    private lateinit var transcriptionManager: TranscriptionManager

    override fun onCreate() {
        super.onCreate()
        Log.d(TAG, "Service created")
        
        database = CallDatabase.getDatabase(this)
        transcriptionManager = TranscriptionManager(this)
        
        // Acquire wake lock to prevent CPU sleep during recording
        acquireWakeLock()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        Log.d(TAG, "onStartCommand: ${intent?.action}")

        when (intent?.action) {
            ACTION_START_RECORDING -> {
                currentPhoneNumber = intent.getStringExtra(EXTRA_PHONE_NUMBER) ?: "Unknown"
                currentCallType = try {
                    CallType.valueOf(intent.getStringExtra(EXTRA_CALL_TYPE) ?: "UNKNOWN")
                } catch (e: Exception) {
                    CallType.UNKNOWN
                }
                
                // Start foreground service with notification
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                    startForeground(
                        NOTIFICATION_ID,
                        createNotification(),
                        android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE or
                                android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_PHONE_CALL
                    )
                } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    startForeground(
                        NOTIFICATION_ID,
                        createNotification(),
                        android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
                    )
                } else {
                    startForeground(NOTIFICATION_ID, createNotification())
                }
                startRecording()
            }
            
            ACTION_STOP_RECORDING -> {
                Log.d(TAG, "Received ACTION_STOP_RECORDING")
                stopRecording()
                // cleanup is handled in saveRecordingToDatabase completion
            }
        }

        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        super.onDestroy()
        Log.d(TAG, "Service destroyed")
        
        // Make sure recording is stopped
        stopRecording()
        releaseWakeLock()
    }

    /**
     * Start recording audio
     */
    private fun startRecording() {
        recordingStartTime = System.currentTimeMillis() // Set start time immediately
        try {
            // Create recording directory
            val recordingsDir = File(getExternalFilesDir(null), "recordings")
            if (!recordingsDir.exists()) {
                recordingsDir.mkdirs()
            }

            // Create file with timestamp
            val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault()).format(Date())
            val fileName = "call_${timestamp}.m4a"
            currentRecordingFile = File(recordingsDir, fileName)

            Log.d(TAG, "Starting recording to: ${currentRecordingFile?.absolutePath}")

            // Initialize MediaRecorder
            mediaRecorder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                MediaRecorder(this)
            } else {
                @Suppress("DEPRECATION")
                MediaRecorder()
            }

            mediaRecorder?.apply {
                // Use VOICE_RECOGNITION for better quality on speakerphone
                setAudioSource(MediaRecorder.AudioSource.VOICE_RECOGNITION)
                setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                setAudioSamplingRate(44100)
                setAudioEncodingBitRate(128000)
                setOutputFile(currentRecordingFile?.absolutePath)
                
                prepare()
                start()
            }
            
            Log.d(TAG, "Recording started successfully")

        } catch (e: Exception) {
            Log.e(TAG, "Failed to start recording (will save log only)", e)
            // Do NOT stopSelf(). Continue service so we can track call duration and save log.
            mediaRecorder = null
            currentRecordingFile = null // Mark as no audio file
        }
    }

    /**
     * Stop recording and save to database
     */
    /**
     * Stop recording and save to database
     */
    private fun stopRecording() {
        if (recordingStartTime == 0L) {
             Log.d(TAG, "Recording already stopped or not started properly. Skipping.")
             return
        }

        try {
            mediaRecorder?.apply {
                stop()
                release()
            }
            mediaRecorder = null

            val duration = (System.currentTimeMillis() - recordingStartTime) / 1000
            val file = currentRecordingFile
            
            // Mark as finished to prevent re-entry
            val startTimeSnapshot = recordingStartTime
            recordingStartTime = 0L

            Log.d(TAG, "Recording stopped. Duration: ${duration}s, File: ${file?.name}")

            // Attempt to resolve unknown number one last time (useful for incoming calls)
            if (currentPhoneNumber == "Unknown" || currentPhoneNumber.isBlank()) {
                Log.d(TAG, "Number is unknown, attempting to fetch from CallLog...")
                try {
                    // Slight delay to allow system to write log?
                    Thread.sleep(500) 
                    if (androidx.core.content.ContextCompat.checkSelfPermission(
                            this,
                            android.Manifest.permission.READ_CALL_LOG
                        ) == android.content.pm.PackageManager.PERMISSION_GRANTED
                    ) {
                        val recovered = getLatestCallLogNumber()
                        if (!recovered.isNullOrBlank()) {
                            Log.d(TAG, "Recovered number before save: $recovered")
                            currentPhoneNumber = recovered
                        }
                    }
                } catch (e: Exception) {
                    Log.e(TAG, "Failed to recover number in service", e)
                }
            }

             // ALWAYS save the call log, even if recording failed
             if (file != null && file.exists() && file.length() > 0) {
                 saveRecordingToDatabase(file, duration, false, startTimeSnapshot)
             } else {
                 // Recording failed (Android 14 restriction?), but save the log text!
                 saveRecordingToDatabase(file ?: File(""), duration, true, startTimeSnapshot)
             }

        } catch (e: Exception) {
            Log.e(TAG, "Error stopping recording", e)
            recordingStartTime = 0L // Ensure reset on error too
        } 
    }

    /**
     * Helper to get the most recent number from CallLog.
     */
    @android.annotation.SuppressLint("Range")
    private fun getLatestCallLogNumber(): String? {
        return try {
            val cursor = contentResolver.query(
                android.provider.CallLog.Calls.CONTENT_URI,
                arrayOf(android.provider.CallLog.Calls.NUMBER, android.provider.CallLog.Calls.DATE),
                null,
                null,
                "${android.provider.CallLog.Calls.DATE} DESC LIMIT 1"
            )
            
            cursor?.use {
                if (it.moveToFirst()) {
                    it.getString(it.getColumnIndex(android.provider.CallLog.Calls.NUMBER))
                } else null
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error reading call log", e)
            null
        }
    }

    /**
     * Save recording metadata to database
     */
    private fun saveRecordingToDatabase(file: File, duration: Long, isAudioFailed: Boolean, timestamp: Long) {
        serviceScope.launch {
            try {
                // Update notification to "Saving..."
                val notification = NotificationCompat.Builder(this@RecordingService, CallLoggerApp.CHANNEL_RECORDING)
                    .setContentTitle("Saving Call")
                    .setContentText("Finalizing recording...")
                    .setSmallIcon(R.drawable.ic_mic)
                    .setProgress(0, 0, true)
                    .setOngoing(true)
                    .build()
                
                try {
                    startForeground(NOTIFICATION_ID, notification)
                } catch (e: Exception) {
                    // Ignore foreground update errors
                }

                val transcript = if (isAudioFailed) "Audio Recording Failed (Android Restriction). Use 'Watch Folder' in Settings." else null
                
                val recording = CallRecording(
                    phoneNumber = currentPhoneNumber,
                    callType = currentCallType,
                    timestamp = timestamp,
                    duration = duration,
                    fileName = file.name,
                    filePath = file.absolutePath,
                    fileSize = if (isAudioFailed) 0 else file.length(),
                    transcriptEnglish = transcript,
                    transcriptNepali = if (isAudioFailed) "रेकर्डिङ असफल भयो" else null,
                    summary = if (isAudioFailed) "System prevented audio recording. Please configure 'Auto-Import Folder' in settings to use native recorder files." else null
                )

                val recordingId = database.callRecordingDao().insert(recording)
                Log.d(TAG, "Recording saved to database with ID: $recordingId")

                // Only trigger AI if audio exists
                if (!isAudioFailed) {
                    transcriptionManager.transcribeRecording(recordingId)
                }

            } catch (e: Exception) {
                Log.e(TAG, "Failed to save recording to database", e)
            } finally {
                Log.d(TAG, "Save complete. Stopping service.")
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
        }
    }

    /**
     * Create notification for foreground service
     */
    private fun createNotification(): Notification {
        val pendingIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CallLoggerApp.CHANNEL_RECORDING)
            .setContentTitle("Recording Call")
            .setContentText("Call with $currentPhoneNumber is being recorded")
            .setSmallIcon(R.drawable.ic_mic)
            .setOngoing(true)
            .setContentIntent(pendingIntent)
            .build()
    }

    /**
     * Acquire wake lock to keep CPU running during recording
     */
    private fun acquireWakeLock() {
        val powerManager = getSystemService(POWER_SERVICE) as PowerManager
        wakeLock = powerManager.newWakeLock(
            PowerManager.PARTIAL_WAKE_LOCK,
            "CallLogger:RecordingWakeLock"
        ).apply {
            acquire(60 * 60 * 1000L) // 1 hour max
        }
    }

    /**
     * Release wake lock
     */
    private fun releaseWakeLock() {
        wakeLock?.let {
            if (it.isHeld) {
                it.release()
            }
        }
        wakeLock = null
    }
}
