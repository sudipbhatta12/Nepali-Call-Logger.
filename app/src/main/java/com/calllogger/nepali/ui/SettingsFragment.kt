package com.calllogger.nepali.ui

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.calllogger.nepali.data.PreferencesManager
import com.calllogger.nepali.databinding.FragmentSettingsBinding
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class SettingsFragment : Fragment() {

    private var _binding: FragmentSettingsBinding? = null
    private val binding get() = _binding!!
    private lateinit var preferencesManager: PreferencesManager

    private val folderPickerLauncher = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        uri?.let {
            val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            requireContext().contentResolver.takePersistableUriPermission(it, flags)
            
            viewLifecycleOwner.lifecycleScope.launch {
                preferencesManager.setCustomWatchFolder(it.toString())
                binding.textCurrentFolder.text = it.path
                Toast.makeText(requireContext(), "Folder Monitor Activated", Toast.LENGTH_SHORT).show()
                
                // Trigger immediate scan
                androidx.work.WorkManager.getInstance(requireContext())
                    .enqueue(androidx.work.OneTimeWorkRequest.from(com.calllogger.nepali.worker.FolderWatcherWorker::class.java))
            }
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentSettingsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        preferencesManager = PreferencesManager(requireContext())

        // Load saved values
        viewLifecycleOwner.lifecycleScope.launch {
            binding.inputGeminiApiKey.setText(preferencesManager.geminiApiKey.first())
            binding.inputScriptUrl.setText(preferencesManager.sheetsScriptUrl.first())
            binding.inputSheetsViewUrl.setText(preferencesManager.sheetsViewUrl.first())
            
            val folder = preferencesManager.customWatchFolderUri.first()
            if (folder.isNotEmpty()) {
                binding.textCurrentFolder.text = Uri.parse(folder).path
            }
        }

        // Observe Logs
        viewLifecycleOwner.lifecycleScope.launch {
            com.calllogger.nepali.utils.LogManager.logs.collect { logs ->
                binding.textLogs.text = logs.joinToString("\n")
                // Auto-scroll to bottom to show latest logs
                binding.scrollViewLogs.post {
                    binding.scrollViewLogs.fullScroll(View.FOCUS_DOWN)
                }
            }
        }

        binding.btnSelectFolder.setOnClickListener {
            folderPickerLauncher.launch(null)
        }

        binding.btnRunDemo.setOnClickListener {
            com.calllogger.nepali.DemoManager(requireContext()).runDemoCall()
        }

        binding.btnTestConnection.setOnClickListener {
            val scriptUrl = binding.inputScriptUrl.text.toString()
            if (scriptUrl.isBlank()) {
                Toast.makeText(requireContext(), "Please enter a Script URL first", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            
            binding.btnTestConnection.isEnabled = false
            binding.btnTestConnection.text = "Testing..."
            
            viewLifecycleOwner.lifecycleScope.launch {
                // Save URL first just in case
                preferencesManager.setSheetsScriptUrl(scriptUrl)
                
                val syncManager = com.calllogger.nepali.sync.SheetsSyncManager(requireContext())
                
                // Create dummy recording for test
                val testRecording = com.calllogger.nepali.data.CallRecording(
                    phoneNumber = "Test Connection",
                    contactName = "System Check",
                    callType = com.calllogger.nepali.data.CallType.UNKNOWN,
                    timestamp = System.currentTimeMillis(),
                    duration = 5,
                    fileName = "test.mp3",
                    filePath = "",
                    fileSize = 0,
                    transcriptNepali = "Test Connection Successful",
                    transcriptEnglish = "Test Connection Successful",
                    summary = "This is a test row to verify Google Sheets connection.",
                    extractedReason = "System Test"
                )
                
                try {

                    
                    // Note: syncRecording is not suspend in my previous view, but it calls network.
                    // It should be run in IO context. The SheetsSyncManager.syncRecording does network on caller thread?
                    // Let's assume (based on SyncWorker) it blocks.
                    // So I wrapped it in IO context above. Wait, 'Dispatchers.IO { ... }' is not valid syntax for a block like that.
                    // It should be 'withContext(Dispatchers.IO) { ... }'
                    
                    val result = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                         syncManager.syncRecording(testRecording)
                    }

                    if (result) {
                        Toast.makeText(requireContext(), "✅ Success! Sheet Link Auto-Detected.", Toast.LENGTH_LONG).show()
                        // Refresh UI with new link
                        val newLink = preferencesManager.sheetsViewUrl.first()
                        binding.inputSheetsViewUrl.setText(newLink)
                    } else {
                        Toast.makeText(requireContext(), "❌ Connection Failed. Check URL & Script deployment.", Toast.LENGTH_LONG).show()
                    }
                } catch (e: Exception) {
                     Toast.makeText(requireContext(), "Error: ${e.message}", Toast.LENGTH_LONG).show()
                     e.printStackTrace()
                } finally {
                    binding.btnTestConnection.isEnabled = true
                    binding.btnTestConnection.text = "Test Connection & Get Sheet Link"
                }
            }
        }

        binding.btnSave.setOnClickListener {
            val apiKey = binding.inputGeminiApiKey.text.toString()
            val scriptUrl = binding.inputScriptUrl.text.toString()
            val viewUrl = binding.inputSheetsViewUrl.text.toString()
            
            viewLifecycleOwner.lifecycleScope.launch {
                preferencesManager.setGeminiApiKey(apiKey)
                preferencesManager.setSheetsScriptUrl(scriptUrl)
                preferencesManager.setSheetsViewUrl(viewUrl)
                Toast.makeText(requireContext(), "Settings Saved ✅", Toast.LENGTH_SHORT).show()
            }
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
