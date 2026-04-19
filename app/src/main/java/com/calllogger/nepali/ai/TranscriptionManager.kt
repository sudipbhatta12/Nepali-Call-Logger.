package com.calllogger.nepali.ai

import android.content.Context
import android.util.Log
import com.calllogger.nepali.data.CallDatabase
import com.calllogger.nepali.data.PreferencesManager
import com.google.ai.client.generativeai.GenerativeModel
import com.google.ai.client.generativeai.type.content
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.io.File

/**
 * Manages audio transcription using Google Gemini 1.5 Flash API.
 * 
 * Sends audio file and requests:
 * - Nepali transcript
 * - English translation
 * - Extracted data (name, position, address)
 * - 2-sentence summary
 */
class TranscriptionManager(private val context: Context) {

    companion object {
        private const val TAG = "TranscriptionManager"
        private const val MODEL_NAME = "gemini-1.5-flash"
    }

    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val database = CallDatabase.getDatabase(context)
    private val preferencesManager = PreferencesManager(context)

    /**
     * Transcribe a recording by ID.
     * Called automatically after recording ends.
     */
    /**
     * Transcribe a recording by ID.
     * Called automatically after recording ends.
     * Uses Expedited WorkManager to ensure execution even if app is backgrounded.
     */
    fun transcribeRecording(recordingId: Long) {
        val constraints = androidx.work.Constraints.Builder()
            .setRequiredNetworkType(androidx.work.NetworkType.CONNECTED)
            .build()

        val transcriptionWork = androidx.work.OneTimeWorkRequest.Builder(com.calllogger.nepali.worker.RetryTranscriptionWorker::class.java)
            .setConstraints(constraints)
            .setInputData(androidx.work.workDataOf("recording_id" to recordingId))
            .setExpedited(androidx.work.OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
            .build()

        androidx.work.WorkManager.getInstance(context)
            .enqueue(transcriptionWork)
            
        Log.d(TAG, "Enqueued expedited transcription work for ID: $recordingId")
    }

    /**
     * Called by RetryTranscriptionWorker.
     * Returns true if successful, false if should retry.
     */
    suspend fun retryTranscription(recordingId: Long): Boolean {
        return processRecordingInternal(recordingId)
    }

    private fun scheduleRetry(recordingId: Long) {
        Log.d(TAG, "Scheduling background retry for ID: $recordingId")
        
        val constraints = androidx.work.Constraints.Builder()
            .setRequiredNetworkType(androidx.work.NetworkType.CONNECTED)
            .build()

        val retryWork = androidx.work.OneTimeWorkRequest.Builder(com.calllogger.nepali.worker.RetryTranscriptionWorker::class.java)
            .setConstraints(constraints)
            .setInputData(androidx.work.workDataOf("recording_id" to recordingId))
            .setBackoffCriteria(
                androidx.work.BackoffPolicy.EXPONENTIAL,
                1, java.util.concurrent.TimeUnit.MINUTES
            )
            .build()

        androidx.work.WorkManager.getInstance(context)
            .enqueue(retryWork)
            
        // Update DB status to show we are waiting for retry
        scope.launch {
            database.callRecordingDao().markTranscriptionFailed(
                recordingId,
                "Quota Limit / Network Error. Retrying in background..."
            )
        }
    }

    private suspend fun processRecordingInternal(recordingId: Long): Boolean {
        try {
            com.calllogger.nepali.utils.LogManager.log("AI", "Starting transcription for ID: $recordingId")
            Log.d(TAG, "Starting transcription for recording ID: $recordingId")

            // Get recording from database
            val recording = database.callRecordingDao().getRecordingById(recordingId)
            if (recording == null) {
                com.calllogger.nepali.utils.LogManager.log("AI", "Error: Recording ID $recordingId not found in DB")
                return true // Don't retry if record is gone
            }

            // Get API key from preferences
            val apiKey = preferencesManager.geminiApiKey.first()
            if (apiKey.isBlank()) {
                com.calllogger.nepali.utils.LogManager.log("AI", "Error: API Key missing")
                database.callRecordingDao().markTranscriptionFailed(
                    recordingId,
                    "Gemini API key not configured. Please set it in Settings."
                )
                return true
            }

            // Read Audio Bytes using robust helper
            val audioBytes: ByteArray = try {
                getAudioBytes(context, recording.filePath)
            } catch (e: Exception) {
                com.calllogger.nepali.utils.LogManager.log("AI", "Error reading file: ${e.message}")
                database.callRecordingDao().markTranscriptionFailed(
                    recordingId,
                    "Read Error: ${e.message}"
                )
                return true
            }

            com.calllogger.nepali.utils.LogManager.log("AI", "File read success (${audioBytes.size} bytes). Sending to Gemini...")

            // Process with Gemini
            val result = processWithGemini(apiKey, audioBytes)
            
            if (result != null) {
                com.calllogger.nepali.utils.LogManager.log("AI", "Success! Transcription received.")
                
                // Update database with transcription results
                database.callRecordingDao().updateTranscription(
                    id = recordingId,
                    nepali = result.transcriptNepali,
                    english = result.transcriptEnglish,
                    name = result.extractedName,
                    position = result.extractedPosition,
                    address = result.extractedAddress,
                    reason = result.extractedReason,
                    summary = result.summary
                )
                
                // Trigger Google Sheets Sync immediately
                com.calllogger.nepali.sync.SheetsSyncManager(context).syncNow()
                
                return true
            } else {
                com.calllogger.nepali.utils.LogManager.log("AI", "Failed: Null response from Gemini")
                return false 
            }

        } catch (e: Exception) {
            com.calllogger.nepali.utils.LogManager.log("AI", "Exception: ${e.message}")
            Log.e(TAG, "Transcription failed", e)
            return false
        }
    }

    /**
     * processWithGemini now accepts Byte Array directly
     */
    private suspend fun processWithGemini(apiKeyString: String, audioBytes: ByteArray): TranscriptionResult? {
        val apiKeys = apiKeyString.split(",", "\n").map { it.trim() }.filter { it.isNotEmpty() }
        
        if (apiKeys.isEmpty()) {
            throw IllegalArgumentException("No valid API Key found")
        }

        // List of models to try in order
        // List of models to try in order
        // Prioritize Gemini 2.5 models as requested
        val modelsToTry = listOf(
            "gemini-2.5-pro",           // Advanced reasoning
            "gemini-2.5-flash",         // High-throughput
            "gemini-2.5-flash-lite",    // Ultra-efficient
            "gemini-1.5-flash"          // Safety fallback
        )
        
        var lastException: Exception? = null

        for ((index, key) in apiKeys.withIndex()) {
            for (modelName in modelsToTry) {
                try {
                    val model = GenerativeModel(
                        modelName = modelName,
                        apiKey = key
                    )

                    // Create the prompt with explicit language hints
                    val prompt = """
                        You are transcribing a phone call recording from Nepal. The speakers are speaking Nepali language.
                        
                        IMPORTANT LANGUAGE INSTRUCTIONS:
                        - The transcript MUST be in Nepali Devanagari script (नेपाली देवनागरी)
                        - Do NOT use Arabic script (العربية), Hindi script, or any other script
                        - If the audio is unclear, write "अस्पष्ट" (unclear) rather than guessing
                        - Use proper Nepali punctuation and formatting
                        
                        Provide the following information:
                        
                        1. TRANSCRIPT_NEPALI: Complete word-for-word transcript in Nepali Devanagari script (example: "नमस्ते, म राम बोल्दैछु।")
                        2. TRANSCRIPT_ENGLISH: English translation of the conversation
                        3. EXTRACTED_DATA: JSON object with caller information if mentioned:
                           {"name": "caller's name or null", "position": "job title or null", "address": "location or null", "reason": "purpose of call or null"}
                        4. SUMMARY: Brief 2-sentence summary of the call in English
                        
                        Format your response using these exact tags:
                        ---TRANSCRIPT_NEPALI_START---
                        (Nepali transcript here in देवनागरी script)
                        ---TRANSCRIPT_NEPALI_END---
                        ---TRANSCRIPT_ENGLISH_START---
                        (English translation here)
                        ---TRANSCRIPT_ENGLISH_END---
                        ---EXTRACTED_DATA_START---
                        (JSON object here)
                        ---EXTRACTED_DATA_END---
                        ---SUMMARY_START---
                        (Brief summary here)
                        ---SUMMARY_END---
                    """.trimIndent()

                    val response = model.generateContent(
                        content {
                            blob("audio/mp4", audioBytes)
                            text(prompt)
                        }
                    )

                    val responseText = response.text ?: continue
                    Log.d(TAG, "Success! Gemini response received.")
                    return parseGeminiResponse(responseText)

                } catch (e: Exception) {
                    Log.e(TAG, "Failed with Key #${index + 1} and Model $modelName: ${e.message}")
                    lastException = e
                }
            }
        }
        throw lastException ?: Exception("All API Keys and Models failed.")
    }

    /**
     * Unified helper to read audio bytes from any path type
     */
    private fun getAudioBytes(context: Context, path: String): ByteArray {
        com.calllogger.nepali.utils.LogManager.log("AI", "Reading from path: $path")
        
        // 1. Try as Content URI
        if (path.contains("://")) {
            try {
                val uri = android.net.Uri.parse(path)
                context.contentResolver.openInputStream(uri)?.use { 
                    val bytes = it.readBytes()
                    if (bytes.isNotEmpty()) return bytes
                    throw Exception("Stream empty")
                }
            } catch (e: Exception) {
                Log.w(TAG, "Failed as URI: ${e.message}")
                // Fallthrough to File check
            }
        }

        // 2. Try as File
        val file = File(path)
        if (file.exists() && file.length() > 0) {
            val sizeMB = file.length() / (1024 * 1024)
            if (sizeMB > 18) throw Exception("File too large (${sizeMB}MB)")
            return file.readBytes()
        }

        throw Exception("File not found or unreadable via URI or File path.")
    }

    /**
     * Parse the structured response from Gemini
     */
    private fun parseGeminiResponse(response: String): TranscriptionResult {
        fun extractSection(tag: String): String {
            val startTag = "---${tag}_START---"
            val endTag = "---${tag}_END---"
            val startIndex = response.indexOf(startTag)
            val endIndex = response.indexOf(endTag)
            
            return if (startIndex >= 0 && endIndex > startIndex) {
                response.substring(startIndex + startTag.length, endIndex).trim()
            } else {
                ""
            }
        }

        val nepaliTranscript = extractSection("TRANSCRIPT_NEPALI")
        val englishTranscript = extractSection("TRANSCRIPT_ENGLISH")
        val extractedDataJson = extractSection("EXTRACTED_DATA")
        val summary = extractSection("SUMMARY")

        // Parse extracted data JSON
        var name: String? = null
        var position: String? = null
        var address: String? = null
        var reason: String? = null

        try {
            if (extractedDataJson.isNotBlank()) {
                val json = JSONObject(extractedDataJson)
                val nameValue = json.optString("name", "")
                val positionValue = json.optString("position", "")
                val addressValue = json.optString("address", "")
                val reasonValue = json.optString("reason", "")
                
                name = nameValue.takeIf { it.isNotBlank() && it != "null" }
                position = positionValue.takeIf { it.isNotBlank() && it != "null" }
                address = addressValue.takeIf { it.isNotBlank() && it != "null" }
                reason = reasonValue.takeIf { it.isNotBlank() && it != "null" }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to parse extracted data JSON", e)
        }

        return TranscriptionResult(
            transcriptNepali = nepaliTranscript.ifBlank { "N/A" },
            transcriptEnglish = englishTranscript.ifBlank { "N/A" },
            extractedName = name,
            extractedPosition = position,
            extractedAddress = address,
            extractedReason = reason,
            summary = summary.ifBlank { "No summary available" }
        )
    }

    /**
     * Data class for transcription results
     */
    data class TranscriptionResult(
        val transcriptNepali: String,
        val transcriptEnglish: String,
        val extractedName: String?,
        val extractedPosition: String?,
        val extractedAddress: String?,
        val extractedReason: String?,
        val summary: String
    )
}
