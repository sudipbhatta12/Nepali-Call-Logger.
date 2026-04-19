package com.calllogger.nepali.ui

import android.media.MediaPlayer
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.calllogger.nepali.data.CallRecording
import com.calllogger.nepali.data.CallType
import com.calllogger.nepali.databinding.ItemRecordingBinding
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * RecyclerView adapter for displaying call recordings.
 */
class RecordingsAdapter(
    private val onItemClick: (CallRecording) -> Unit,
    private val onPlayClick: (CallRecording) -> Unit,
    private val onLongClick: (CallRecording) -> Unit // New callback for delete
) : ListAdapter<CallRecording, RecordingsAdapter.RecordingViewHolder>(RecordingDiffCallback()) {

    private var mediaPlayer: MediaPlayer? = null
    private var currentlyPlayingId: Long? = null

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecordingViewHolder {
        val binding = ItemRecordingBinding.inflate(
            LayoutInflater.from(parent.context),
            parent,
            false
        )
        return RecordingViewHolder(binding)
    }

    override fun onBindViewHolder(holder: RecordingViewHolder, position: Int) {
        holder.bind(getItem(position))
    }

    inner class RecordingViewHolder(
        private val binding: ItemRecordingBinding
    ) : RecyclerView.ViewHolder(binding.root) {

        fun bind(recording: CallRecording) {
            binding.apply {
                // Phone number and contact name
                val displayName = recording.contactName ?: recording.phoneNumber
                textPhoneNumber.text = displayName

                // Call type icon
                val callTypeIcon = when (recording.callType) {
                    CallType.INCOMING -> "📥"
                    CallType.OUTGOING -> "📤"
                    else -> "📞"
                }
                textCallType.text = callTypeIcon

                // Date and time
                val dateFormat = SimpleDateFormat("MMM dd, yyyy HH:mm", Locale.getDefault())
                textDateTime.text = dateFormat.format(Date(recording.timestamp))

                // Duration
                val minutes = recording.duration / 60
                val seconds = recording.duration % 60
                textDuration.text = String.format("%02d:%02d", minutes, seconds)

                // Transcription status
                when {
                    recording.isTranscribed -> {
                        textStatus.text = "✅ Transcribed"
                        textStatus.setTextColor(binding.root.context.getColor(android.R.color.holo_green_dark))
                    }
                    recording.transcriptionError != null -> {
                        textStatus.text = "❌ Error"
                        textStatus.setTextColor(binding.root.context.getColor(android.R.color.holo_red_dark))
                    }
                    else -> {
                        textStatus.text = "⏳ Processing..."
                        textStatus.setTextColor(binding.root.context.getColor(android.R.color.darker_gray))
                    }
                }

                // Sync status
                if (recording.isSyncedToSheets) {
                    textSyncStatus.text = "☁️ Synced"
                    textSyncStatus.visibility = View.VISIBLE
                } else {
                    textSyncStatus.visibility = View.GONE
                }

                // Summary preview (if available)
                if (recording.summary != null) {
                    textSummary.text = recording.summary
                    textSummary.visibility = View.VISIBLE
                } else {
                    textSummary.visibility = View.GONE
                }

                // Play button
                val isPlaying = currentlyPlayingId == recording.id
                buttonPlay.text = if (isPlaying) "⏹" else "▶"
                
                // Show/Hide Progress Bar
                binding.progressPlayback.visibility = if (isPlaying) View.VISIBLE else View.GONE
                
                if (isPlaying && mediaPlayer?.isPlaying == true) {
                    val current = mediaPlayer!!.currentPosition
                    val total = mediaPlayer!!.duration
                    if (total > 0) {
                        binding.progressPlayback.max = 100
                        binding.progressPlayback.progress = (current * 100 / total)
                    }
                }

                buttonPlay.setOnClickListener {
                    togglePlayback(recording)
                }

                // Item click
                root.setOnClickListener {
                    onItemClick(recording)
                }

                // Long press to delete
                root.setOnLongClickListener {
                    onLongClick(recording)
                    true // Consume event
                }
            }
        }

        private fun togglePlayback(recording: CallRecording) {
            if (currentlyPlayingId == recording.id && mediaPlayer?.isPlaying == true) {
                com.calllogger.nepali.utils.LogManager.log("Adapter", "Stopping playback for: ${recording.fileName}")
                stopPlayback()
            } else {
                startPlayback(recording)
            }
        }

        private fun startPlayback(recording: CallRecording) {
            com.calllogger.nepali.utils.LogManager.log("Adapter", "Starting playback request for: ${recording.fileName}")
            com.calllogger.nepali.utils.LogManager.log("Adapter", "File path: ${recording.filePath}")
            stopPlayback()

            // Check file existence (only for standard files)
            if (!recording.filePath.startsWith("content://")) {
                val file = File(recording.filePath)
                if (!file.exists()) {
                    com.calllogger.nepali.utils.LogManager.log("Adapter", "Error: File not found at ${recording.filePath}")
                    android.widget.Toast.makeText(binding.root.context, "File not found!", android.widget.Toast.LENGTH_SHORT).show()
                    return
                }
                com.calllogger.nepali.utils.LogManager.log("Adapter", "File exists, size: ${file.length()} bytes")
            }

            val context = binding.root.context
            
            try {
                val player = MediaPlayer().apply {
                    setAudioAttributes(
                        android.media.AudioAttributes.Builder()
                            .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SPEECH)
                            .setUsage(android.media.AudioAttributes.USAGE_MEDIA)
                            .build()
                    )
                }
                
                if (recording.filePath.startsWith("content://")) {
                    com.calllogger.nepali.utils.LogManager.log("Adapter", "Setting data source: Content URI")
                    val uri = android.net.Uri.parse(recording.filePath)
                    
                    // Check if we have permission to read this URI
                    try {
                        context.contentResolver.openInputStream(uri)?.use { 
                            com.calllogger.nepali.utils.LogManager.log("Adapter", "URI readable: YES")
                        }
                    } catch (e: Exception) {
                        com.calllogger.nepali.utils.LogManager.log("Adapter", "URI readable: NO - ${e.message}")
                        android.widget.Toast.makeText(context, "Cannot access audio file. Permission may have expired.", android.widget.Toast.LENGTH_LONG).show()
                        player.release()
                        return
                    }
                    
                    player.setDataSource(context, uri)
                } else {
                    com.calllogger.nepali.utils.LogManager.log("Adapter", "Setting data source: File Path")
                    player.setDataSource(recording.filePath)
                }

                player.setOnCompletionListener {
                    com.calllogger.nepali.utils.LogManager.log("Adapter", "Playback complete")
                    stopPlayback()
                }
                
                player.setOnErrorListener { _, what, extra ->
                    com.calllogger.nepali.utils.LogManager.log("Adapter", "MediaPlayer Error: What=$what Extra=$extra")
                    android.widget.Toast.makeText(context, "Playback error: $what", android.widget.Toast.LENGTH_SHORT).show()
                    stopPlayback()
                    true
                }
                
                player.setOnPreparedListener { mp ->
                    com.calllogger.nepali.utils.LogManager.log("Adapter", "MediaPlayer prepared, starting playback")
                    mp.start()
                    com.calllogger.nepali.utils.LogManager.log("Adapter", "Playback started, duration: ${mp.duration}ms")
                    startProgressUpdater()
                }

                // Store player first, THEN prepare
                mediaPlayer = player
                currentlyPlayingId = recording.id
                notifyItemChanged(adapterPosition)
                onPlayClick(recording)

                // Use prepareAsync for content:// URIs (more reliable)
                if (recording.filePath.startsWith("content://")) {
                    com.calllogger.nepali.utils.LogManager.log("Adapter", "Calling prepareAsync()")
                    player.prepareAsync()
                } else {
                    com.calllogger.nepali.utils.LogManager.log("Adapter", "Calling prepare()")
                    player.prepare()
                    player.start()
                    com.calllogger.nepali.utils.LogManager.log("Adapter", "Playback started (sync)")
                    startProgressUpdater()
                }

            } catch (e: Exception) {
                com.calllogger.nepali.utils.LogManager.log("Adapter", "Playback Failed: ${e.message}")
                e.printStackTrace()
                android.widget.Toast.makeText(binding.root.context, "Playback Error: ${e.message}", android.widget.Toast.LENGTH_SHORT).show()
                // Ensure cleanup on failure
                mediaPlayer?.release()
                mediaPlayer = null
                currentlyPlayingId = null
            }
        }
        
        private val updateProgressRunnable = object : Runnable {
            override fun run() {
                mediaPlayer?.let { player ->
                    if (player.isPlaying) {
                        try {
                            val current = player.currentPosition
                            val total = player.duration
                             if (total > 0) {
                                val progress = (current * 100 / total)
                                binding.progressPlayback.progress = progress
                            }
                            binding.root.postDelayed(this, 100)
                        } catch (e: Exception) {
                             // Ignore illegal state
                        }
                    }
                }
            }
        }

        private fun startProgressUpdater() {
            binding.root.removeCallbacks(updateProgressRunnable)
            binding.root.post(updateProgressRunnable)
        }

        private fun stopPlayback() {
            binding.root.removeCallbacks(updateProgressRunnable) 
            
            mediaPlayer?.apply {
                try {
                    if (isPlaying) stop()
                    release()
                } catch (e: Exception) {
                    // Ignore
                }
            }
            mediaPlayer = null
            
            val oldPlayingId = currentlyPlayingId
            currentlyPlayingId = null
            
            // Update the old playing item
            if (oldPlayingId != null) {
                val index = currentList.indexOfFirst { it.id == oldPlayingId }
                if (index >= 0) {
                    notifyItemChanged(index)
                }
            }
        }
    }

    fun stopAllPlayback() {
        // No easy access to ViewHolder to stop runnable, but adapter-level release is key
        mediaPlayer?.release()
        mediaPlayer = null
        currentlyPlayingId = null
    }

    /**
     * DiffUtil callback for efficient list updates
     */
    class RecordingDiffCallback : DiffUtil.ItemCallback<CallRecording>() {
        override fun areItemsTheSame(oldItem: CallRecording, newItem: CallRecording): Boolean {
            return oldItem.id == newItem.id
        }

        override fun areContentsTheSame(oldItem: CallRecording, newItem: CallRecording): Boolean {
            return oldItem == newItem
        }
    }
}
