package com.calllogger.nepali.ui

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.fragment.app.Fragment
import com.calllogger.nepali.databinding.FragmentUploadBinding

import androidx.lifecycle.lifecycleScope
import com.calllogger.nepali.data.CallDatabase
import kotlinx.coroutines.launch

class UploadFragment : Fragment() {

    private var _binding: FragmentUploadBinding? = null
    private val binding get() = _binding!!

    private lateinit var database: CallDatabase
    
    private val filePickerLauncher = registerForActivityResult(androidx.activity.result.contract.ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) {
            importFiles(uris)
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentUploadBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        database = CallDatabase.getDatabase(requireContext())
        
        binding.cardUpload.setOnClickListener {
            // Launch file picker for audio files
            filePickerLauncher.launch(arrayOf("audio/*"))
        }
    }

    private fun importFiles(uris: List<android.net.Uri>) {
        viewLifecycleOwner.lifecycleScope.launch {
            binding.progressBar.visibility = View.VISIBLE
            binding.textStatus.text = "Processing files..."
            
            var successCount = 0
            val context = requireContext()
            val transcriptionManager = com.calllogger.nepali.ai.TranscriptionManager(context)
            
            for (uri in uris) {
                // Copy to internal storage
                val fileName = getFileName(uri) ?: "imported_${System.currentTimeMillis()}.mp3"
                
                // Check for duplicate by filename
                val existingByName = database.callRecordingDao().getRecordingByFileName(fileName)
                if (existingByName != null) {
                    com.calllogger.nepali.utils.LogManager.log("Upload", "Skipping duplicate: $fileName")
                    continue
                }
                
                val destFile = java.io.File(context.filesDir, fileName)
                
                try {
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        java.io.FileOutputStream(destFile).use { output ->
                            input.copyTo(output)
                        }
                    }
                    
                    // Extract duration
                    var duration = 0L
                    try {
                        val retriever = android.media.MediaMetadataRetriever()
                        retriever.setDataSource(destFile.absolutePath)
                        val durationStr = retriever.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION)
                        duration = durationStr?.toLongOrNull()?.div(1000) ?: 0L // Convert ms to seconds
                        retriever.release()
                    } catch (e: Exception) {
                        e.printStackTrace()
                    }
                    
                    // Insert into DB
                    val recording = com.calllogger.nepali.data.CallRecording(
                        phoneNumber = "Unknown",
                        contactName = "Manual Upload",
                        callType = com.calllogger.nepali.data.CallType.UNKNOWN,
                        timestamp = System.currentTimeMillis(),
                        duration = duration,
                        fileName = fileName,
                        filePath = destFile.absolutePath,
                        fileSize = destFile.length()
                    )
                    
                    val newId = database.callRecordingDao().insert(recording)
                    
                    // TRIGGER TRANSCRIPTION IMMEDIATELY
                    transcriptionManager.transcribeRecording(newId)
                    
                    successCount++
                } catch (e: Exception) {
                    e.printStackTrace()
                }
            }
            
            binding.progressBar.visibility = View.GONE
            binding.textStatus.text = "Completed"
            Toast.makeText(context, "Imported $successCount files. Processing started in background.", Toast.LENGTH_LONG).show()
        }
    }
    
    private fun getFileName(uri: android.net.Uri): String? {
        var name: String? = null
        val cursor = requireContext().contentResolver.query(uri, null, null, null, null)
        cursor?.use {
            if (it.moveToFirst()) {
                val nameIndex = it.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
                if (nameIndex != -1) {
                    name = it.getString(nameIndex)
                }
            }
        }
        return name
    }
    
    // Helper extension for coroutine exception handling


    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
