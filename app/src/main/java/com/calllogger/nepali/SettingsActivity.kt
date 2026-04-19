package com.calllogger.nepali

import android.os.Bundle
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.calllogger.nepali.data.PreferencesManager
import com.calllogger.nepali.databinding.ActivitySettingsBinding
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Settings Activity - Configure API keys and app settings.
 * 
 * Settings available:
 * - Gemini API Key (required for transcription)
 * - Google Sheets Script URL (required for sync)
 * - Google Sheets API Key (optional, for secured scripts)
 */
class SettingsActivity : AppCompatActivity() {

    private lateinit var binding: ActivitySettingsBinding
    private lateinit var preferencesManager: PreferencesManager

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivitySettingsBinding.inflate(layoutInflater)
        setContentView(binding.root)

        setSupportActionBar(binding.toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        supportActionBar?.title = "Settings"

        preferencesManager = PreferencesManager(this)

        loadSettings()
        setupSaveButton()
    }

    /**
     * Load saved settings into form fields
     */
    private fun loadSettings() {
        lifecycleScope.launch {
            binding.editGeminiApiKey.setText(preferencesManager.geminiApiKey.first())
            binding.editSheetsUrl.setText(preferencesManager.sheetsScriptUrl.first())
            binding.editSheetsApiKey.setText(preferencesManager.sheetsApiKey.first())
        }
    }

    /**
     * Set up the save button to persist settings
     */
    private fun setupSaveButton() {
        binding.buttonSave.setOnClickListener {
            saveSettings()
        }
    }

    /**
     * Save all settings to preferences
     */
    private fun saveSettings() {
        lifecycleScope.launch {
            val geminiKey = binding.editGeminiApiKey.text.toString().trim()
            val sheetsUrl = binding.editSheetsUrl.text.toString().trim()
            val sheetsApiKey = binding.editSheetsApiKey.text.toString().trim()

            // Validate Gemini API Key
            if (geminiKey.isBlank()) {
                binding.inputLayoutGeminiApiKey.error = "API key is required"
                return@launch
            } else {
                binding.inputLayoutGeminiApiKey.error = null
            }

            // Save all settings
            preferencesManager.setGeminiApiKey(geminiKey)
            preferencesManager.setSheetsScriptUrl(sheetsUrl)
            preferencesManager.setSheetsApiKey(sheetsApiKey)

            Toast.makeText(this@SettingsActivity, "Settings saved!", Toast.LENGTH_SHORT).show()
            finish()
        }
    }

    override fun onSupportNavigateUp(): Boolean {
        finish()
        return true
    }
}
