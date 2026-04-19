package com.calllogger.nepali

import android.content.Context
import android.util.Log
import android.widget.Toast
import com.calllogger.nepali.ai.TranscriptionManager
import com.calllogger.nepali.data.CallDatabase
import com.calllogger.nepali.data.CallRecording
import com.calllogger.nepali.data.CallType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

/**
 * Manages Demo Mode functionality.
 * Copies a dummy audio file and processes it as if a real call happened.
 */
class DemoManager(private val context: Context) {

    private val database = CallDatabase.getDatabase(context)
    private val transcriptionManager = TranscriptionManager(context)

    fun runDemoCall() {
        CoroutineScope(Dispatchers.IO).launch {
            try {
                // 1. Copy sample audio from Raw to Internal Storage
                val demoFileName = "demo_call_${System.currentTimeMillis()}.mp3"
                val destFile = File(context.filesDir, demoFileName)

                // The text file you pointed out was 9862877325.mp3 which we copied to raw/demo_audio.mp3
                val inputStream = context.resources.openRawResource(R.raw.demo_audio)
                val outputStream = FileOutputStream(destFile)

                inputStream.use { input ->
                    outputStream.use { output ->
                        input.copyTo(output)
                    }
                }

                // 2. Insert Dummy Call Recording
                val recording = CallRecording(
                    phoneNumber = "9862877325", // Using the number from your file
                    contactName = "Demo User (Test)",
                    callType = CallType.INCOMING,
                    timestamp = System.currentTimeMillis(),
                    duration = 45, // Hardcoded for demo
                    fileName = demoFileName,
                    filePath = destFile.absolutePath,
                    fileSize = destFile.length()
                )

                val newId = database.callRecordingDao().insert(recording)

                withContext(Dispatchers.Main) {
                    Toast.makeText(context, "Demo Call Created! Starting AI...", Toast.LENGTH_SHORT).show()
                }

                // 3. Trigger AI Processing
                transcriptionManager.transcribeRecording(newId)

                // 4. Open Details Screen
                withContext(Dispatchers.Main) {
                    val intent = android.content.Intent(context, RecordingDetailsActivity::class.java).apply {
                        putExtra("recording_id", newId)
                        addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    context.startActivity(intent)
                }

            } catch (e: Exception) {
                Log.e("DemoManager", "Failed to run demo", e)
                withContext(Dispatchers.Main) {
                    Toast.makeText(context, "Demo Error: ${e.message}", Toast.LENGTH_LONG).show()
                }
            }
        }
    }
}
