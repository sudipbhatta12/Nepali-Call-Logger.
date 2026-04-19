package com.calllogger.nepali.ui

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.calllogger.nepali.RecordingDetailsActivity
import com.calllogger.nepali.data.CallDatabase
import com.calllogger.nepali.data.PreferencesManager
import com.calllogger.nepali.databinding.FragmentHomeBinding
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class HomeFragment : Fragment() {

    private var _binding: FragmentHomeBinding? = null
    private val binding get() = _binding!!
    
    private lateinit var database: CallDatabase
    private lateinit var preferencesManager: PreferencesManager
    private lateinit var recordingsAdapter: RecordingsAdapter

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentHomeBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState) // Added super call

        database = CallDatabase.getDatabase(requireContext())
        preferencesManager = PreferencesManager(requireContext())

        setupRecyclerView()
        setupAutoRecordToggle()
        setupViewSheetButton() // New
        observeRecordings()
    }

    private fun setupViewSheetButton() {
        binding.fabViewSheet.setOnClickListener {
            viewLifecycleOwner.lifecycleScope.launch {
                // Use the Sheet View URL, not the Script URL
                val sheetUrl = preferencesManager.sheetsViewUrl.first()
                
                if (sheetUrl.isNotBlank()) {
                    try {
                        val intent = Intent(Intent.ACTION_VIEW, android.net.Uri.parse(sheetUrl))
                        startActivity(intent)
                    } catch (e: Exception) {
                        Toast.makeText(requireContext(), "Could not open Google Sheet", Toast.LENGTH_SHORT).show()
                    }
                } else {
                    Toast.makeText(
                        requireContext(), 
                        "Sheet URL not configured. Go to Settings and click 'Test Connection'.", 
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        }
    }

    private fun setupRecyclerView() {
        recordingsAdapter = RecordingsAdapter(
            onItemClick = { recording ->
                val intent = Intent(requireContext(), RecordingDetailsActivity::class.java)
                intent.putExtra("recording_id", recording.id)
                startActivity(intent)
            },
            onPlayClick = { recording ->
                Toast.makeText(requireContext(), "Playing: ${recording.fileName}", Toast.LENGTH_SHORT).show()
            },
            onLongClick = { recording ->
                showDeleteConfirmation(recording)
            }
        )

        binding.recyclerViewRecordings.apply {
            layoutManager = LinearLayoutManager(requireContext())
            adapter = recordingsAdapter
            
            // Add Swipe to Delete
            val swipeHandler = object : androidx.recyclerview.widget.ItemTouchHelper.SimpleCallback(
                0,
                androidx.recyclerview.widget.ItemTouchHelper.LEFT or androidx.recyclerview.widget.ItemTouchHelper.RIGHT
            ) {
                override fun onMove(
                    recyclerView: androidx.recyclerview.widget.RecyclerView,
                    viewHolder: androidx.recyclerview.widget.RecyclerView.ViewHolder,
                    target: androidx.recyclerview.widget.RecyclerView.ViewHolder
                ): Boolean = false

                override fun onSwiped(viewHolder: androidx.recyclerview.widget.RecyclerView.ViewHolder, direction: Int) {
                    val position = viewHolder.adapterPosition
                    val recording = recordingsAdapter.currentList[position]
                    showDeleteConfirmation(recording, position)
                }
            }
            androidx.recyclerview.widget.ItemTouchHelper(swipeHandler).attachToRecyclerView(this)
        }
    }

    private fun showDeleteConfirmation(recording: com.calllogger.nepali.data.CallRecording, position: Int? = null) {
        androidx.appcompat.app.AlertDialog.Builder(requireContext())
            .setTitle("Remove from History?")
            .setMessage("This will remove the call from the app list.\nThe audio file will NOT be deleted from your phone.")
            .setPositiveButton("Remove") { _, _ ->
                deleteRecording(recording)
            }
            .setNegativeButton("Cancel") { _, _ ->
                // If swipe usage (position provided), restore the item view
                if (position != null) {
                    recordingsAdapter.notifyItemChanged(position)
                }
            }
            .setOnCancelListener {
                 // Handle outside touch cancel for swipe
                 if (position != null) {
                    recordingsAdapter.notifyItemChanged(position)
                }
            }
            .show()
    }

    private fun deleteRecording(recording: com.calllogger.nepali.data.CallRecording) {
        viewLifecycleOwner.lifecycleScope.launch {
            database.callRecordingDao().delete(recording)
            Toast.makeText(requireContext(), "Removed from history", Toast.LENGTH_SHORT).show()
        }
    }

    private fun setupAutoRecordToggle() {
        viewLifecycleOwner.lifecycleScope.launch {
            val isEnabled = preferencesManager.isAutoRecordEnabled.first()
            binding.switchAutoRecord.isChecked = isEnabled
        }

        binding.switchAutoRecord.setOnCheckedChangeListener { _, isChecked ->
            viewLifecycleOwner.lifecycleScope.launch {
                preferencesManager.setAutoRecordEnabled(isChecked)
                val message = if (isChecked) "Auto-record enabled" else "Auto-record disabled"
                Toast.makeText(requireContext(), message, Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun observeRecordings() {
        viewLifecycleOwner.lifecycleScope.launch {
            database.callRecordingDao().getAllRecordings().collect { recordings ->
                recordingsAdapter.submitList(recordings)
                if (recordings.isEmpty()) {
                    binding.textEmptyState.visibility = View.VISIBLE
                    binding.recyclerViewRecordings.visibility = View.GONE
                } else {
                    binding.textEmptyState.visibility = View.GONE
                    binding.recyclerViewRecordings.visibility = View.VISIBLE
                }
            }
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
