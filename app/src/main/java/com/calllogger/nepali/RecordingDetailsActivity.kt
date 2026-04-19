package com.calllogger.nepali

import android.os.Bundle
import android.view.View
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.calllogger.nepali.ai.TranscriptionManager
import com.calllogger.nepali.data.CallDatabase
import com.calllogger.nepali.databinding.ActivityRecordingDetailsBinding
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Recording Details Activity - Shows full transcription and details.
 * 
 * Displays:
 * - Call metadata (phone number, date, duration)
 * - Nepali and English transcripts
 * - Extracted data (name, position, address)
 * - Call summary
 */
class RecordingDetailsActivity : AppCompatActivity() {

    private lateinit var binding: ActivityRecordingDetailsBinding
    private lateinit var database: CallDatabase
    private var recordingId: Long = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityRecordingDetailsBinding.inflate(layoutInflater)
        setContentView(binding.root)

        setSupportActionBar(binding.toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        supportActionBar?.title = "Recording Details"

        database = CallDatabase.getDatabase(this)
        recordingId = intent.getLongExtra("recording_id", 0)

        if (recordingId == 0L) {
            finish()
            return
        }

        observeRecording()
        setupRetryButton()
    }

    /**
     * Observe recording data and update UI
     */
    private fun observeRecording() {
        lifecycleScope.launch {
            database.callRecordingDao().getRecordingByIdFlow(recordingId).collectLatest { recording ->
                if (recording == null) {
                    finish()
                    return@collectLatest
                }

                binding.apply {
                    // Phone number
                    textPhoneNumber.text = recording.contactName ?: recording.phoneNumber

                    // Date and time
                    val dateFormat = SimpleDateFormat("MMMM dd, yyyy 'at' HH:mm", Locale.getDefault())
                    textDateTime.text = dateFormat.format(Date(recording.timestamp))

                    // Duration
                    val minutes = recording.duration / 60
                    val seconds = recording.duration % 60
                    textDuration.text = "Duration: ${String.format("%02d:%02d", minutes, seconds)}"

                    // Call type
                    textCallType.text = "Type: ${recording.callType.name}"

                    // Transcription section
                    if (recording.isTranscribed) {
                        layoutTranscription.visibility = View.VISIBLE
                        layoutError.visibility = View.GONE
                        layoutLoading.visibility = View.GONE

                        // Nepali transcript
                        textTranscriptNepali.text = recording.transcriptNepali ?: "N/A"

                        // English transcript
                        textTranscriptEnglish.text = recording.transcriptEnglish ?: "N/A"

                        // Extracted data
                        if (recording.extractedName != null || 
                            recording.extractedPosition != null || 
                            recording.extractedAddress != null ||
                            recording.extractedReason != null) {
                            
                            cardExtractedData.visibility = View.VISIBLE
                            textExtractedName.text = "Name: ${recording.extractedName ?: "N/A"}"
                            textExtractedPosition.text = "Position: ${recording.extractedPosition ?: "N/A"}"
                            textExtractedAddress.text = "Address: ${recording.extractedAddress ?: "N/A"}"
                            textExtractedReason.text = "Reason: ${recording.extractedReason ?: "N/A"}"
                        } else {
                            cardExtractedData.visibility = View.GONE
                        }

                        // Summary
                        textSummary.text = recording.summary ?: "No summary available"

                    } else if (recording.transcriptionError != null) {
                        layoutTranscription.visibility = View.GONE
                        layoutError.visibility = View.VISIBLE
                        layoutLoading.visibility = View.GONE
                        textError.text = recording.transcriptionError

                    } else {
                        layoutTranscription.visibility = View.GONE
                        layoutError.visibility = View.GONE
                        layoutLoading.visibility = View.VISIBLE
                    }

                    // Sync status
                    if (recording.isSyncedToSheets) {
                        textSyncStatus.text = "☁️ Synced to Google Sheets"
                        textSyncStatus.visibility = View.VISIBLE
                    } else {
                        textSyncStatus.visibility = View.GONE
                    }
                }
            }
        }
    }

    /**
     * Set up retry button for failed transcriptions
     */
    private fun setupRetryButton() {
        binding.buttonRetry.setOnClickListener {
            Toast.makeText(this, "Retrying transcription...", Toast.LENGTH_SHORT).show()
            val transcriptionManager = TranscriptionManager(this)
            transcriptionManager.transcribeRecording(recordingId)
        }
    }

    override fun onCreateOptionsMenu(menu: android.view.Menu?): Boolean {
        menuInflater.inflate(R.menu.menu_recording_details, menu)
        return true
    }

    override fun onOptionsItemSelected(item: android.view.MenuItem): Boolean {
        return when (item.itemId) {
            R.id.action_delete -> {
                showDeleteConfirmation()
                true
            }
            else -> super.onOptionsItemSelected(item)
        }
    }

    private fun showDeleteConfirmation() {
        androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle("Remove from App?")
            .setMessage("This will remove the call log from this app's history.\n\nThe actual audio file will NOT be deleted from your device storage.")
            .setPositiveButton("Remove") { _, _ ->
                deleteRecording()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun deleteRecording() {
        lifecycleScope.launch {
            val recording = database.callRecordingDao().getRecordingById(recordingId)
            if (recording != null) {
                database.callRecordingDao().delete(recording)
                Toast.makeText(this@RecordingDetailsActivity, "Removed from history", Toast.LENGTH_SHORT).show()
                finish()
            }
        }
    }

    override fun onSupportNavigateUp(): Boolean {
        finish()
        return true
    }
}
