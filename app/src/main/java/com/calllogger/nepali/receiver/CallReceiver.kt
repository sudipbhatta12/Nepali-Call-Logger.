@file:Suppress("DEPRECATION")

package com.calllogger.nepali.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.telephony.TelephonyManager
import android.util.Log
import com.calllogger.nepali.data.CallType
import com.calllogger.nepali.data.PreferencesManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * BroadcastReceiver that listens for phone state changes.
 * 
 * Now triggers folder watcher to scan for native recordings
 * instead of attempting to record calls ourselves.
 */
class CallReceiver : BroadcastReceiver() {

    companion object {
        private const val TAG = "CallReceiver"
        
        // Track call state to prevent duplicate triggers
        private var lastState = TelephonyManager.CALL_STATE_IDLE
        private var isInCall = false
    }

    override fun onReceive(context: Context, intent: Intent) {
        Log.d(TAG, "Received intent: ${intent.action}")

        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.Main).launch {
            try {
                val preferencesManager = PreferencesManager(context)
                
                // Check if watch folder is configured
                val folderUri = preferencesManager.customWatchFolderUri.first()
                if (folderUri.isBlank()) {
                    Log.d(TAG, "No watch folder configured, skipping")
                    return@launch
                }

                handleIntent(context, intent)
            } catch (e: Exception) {
                Log.e(TAG, "Error in onReceive", e)
            } finally {
                pendingResult.finish()
            }
        }
    }

    private fun handleIntent(context: Context, intent: Intent) {
        when (intent.action) {
            // Phone state changed
            TelephonyManager.ACTION_PHONE_STATE_CHANGED -> {
                val stateString = intent.getStringExtra(TelephonyManager.EXTRA_STATE)

                val state = when (stateString) {
                    TelephonyManager.EXTRA_STATE_RINGING -> TelephonyManager.CALL_STATE_RINGING
                    TelephonyManager.EXTRA_STATE_OFFHOOK -> TelephonyManager.CALL_STATE_OFFHOOK
                    TelephonyManager.EXTRA_STATE_IDLE -> TelephonyManager.CALL_STATE_IDLE
                    else -> TelephonyManager.CALL_STATE_IDLE
                }

                handleStateChange(context, state, stateString ?: "UNKNOWN")
            }
        }
    }

    /**
     * Handle phone state transitions.
     * Triggers folder scan when call ends to pick up native recordings.
     */
    private fun handleStateChange(context: Context, state: Int, stateString: String) {
        Log.d(TAG, "State change: $stateString (wasInCall: $isInCall)")

        // Prevent duplicate processing
        if (state == lastState) {
            return
        }

        when (state) {
            TelephonyManager.CALL_STATE_OFFHOOK -> {
                // Call answered - mark that we're in a call
                Log.d(TAG, "Call started")
                isInCall = true
            }

            TelephonyManager.CALL_STATE_IDLE -> {
                // Call ended - trigger folder scan to pick up the recording
                if (isInCall) {
                    Log.d(TAG, "Call ended - triggering folder scan for native recording")
                    // Small delay to let native recorder finish writing the file
                    android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
                        triggerFolderScan(context)
                    }, 3000) // 3 second delay
                    isInCall = false
                }
            }

            TelephonyManager.CALL_STATE_RINGING -> {
                Log.d(TAG, "Phone ringing")
            }
        }

        lastState = state
    }

    /**
     * Trigger the FolderWatcherWorker to scan for new recordings
     */
    private fun triggerFolderScan(context: Context) {
        Log.d(TAG, "Enqueuing folder scan work")
        
        val scanWork = androidx.work.OneTimeWorkRequest.Builder(
            com.calllogger.nepali.worker.FolderWatcherWorker::class.java
        )
            .setInitialDelay(2, java.util.concurrent.TimeUnit.SECONDS)
            .build()

        androidx.work.WorkManager.getInstance(context)
            .enqueue(scanWork)
    }
}

