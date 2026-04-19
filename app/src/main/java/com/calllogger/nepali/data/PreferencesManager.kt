package com.calllogger.nepali.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

// Extension property for DataStore
private val Context.dataStore by preferencesDataStore(name = "call_logger_preferences")

/**
 * Manages user preferences using DataStore.
 * Stores API keys and app settings.
 */
class PreferencesManager(private val context: Context) {

    companion object {
        // Preference keys
        private val KEY_AUTO_RECORD = booleanPreferencesKey("auto_record_enabled")
        private val KEY_GEMINI_API_KEY = stringPreferencesKey("gemini_api_key")
        private val KEY_SHEETS_SCRIPT_URL = stringPreferencesKey("sheets_script_url")
        private val KEY_SHEETS_VIEW_URL = stringPreferencesKey("sheets_view_url")
        private val KEY_SHEETS_API_KEY = stringPreferencesKey("sheets_api_key")
        private val KEY_GEMINI_MODEL = stringPreferencesKey("gemini_model")
        private val KEY_CUSTOM_WATCH_FOLDER = stringPreferencesKey("custom_watch_folder")
        private val KEY_FIRST_LAUNCH = booleanPreferencesKey("first_launch")
    }

    // Auto-record toggle
    val isAutoRecordEnabled: Flow<Boolean> = context.dataStore.data
        .map { preferences ->
            preferences[KEY_AUTO_RECORD] ?: false
        }

    suspend fun setAutoRecordEnabled(enabled: Boolean) {
        context.dataStore.edit { preferences ->
            preferences[KEY_AUTO_RECORD] = enabled
        }
    }

    // Gemini API Key
    val geminiApiKey: Flow<String> = context.dataStore.data
        .map { preferences ->
            val stored = preferences[KEY_GEMINI_API_KEY]
            if (stored.isNullOrBlank()) {
                "AIzaSyB_-oajSTBEAER2mv0ZAu0ez0vRm7LxIAA,AIzaSyASv6k6YDsdD7h7fx36Py1XlD7Jqwlsf2I,AIzaSyDZTqR8N_6G0hvvaQBv-Y0OhgEYF4D0N00,AIzaSyAdvn8AArizwSV-ikK1_c8_1Twq7hv7TyY,AIzaSyDjJpfsq-9voab1GVp84OR7R0Oe6Gfjlcw,AIzaSyDAV9o0Rqye-w3xQdjffpxAZd-PQEMZLkY,AIzaSyBOZHByuJa2679PBNx7IdShNsnOvmoFpDw,AIzaSyDZ_eq-NYfMdOJSi8WxiLMEjovxo1JCTsE,AIzaSyDGaTtxqluJaVy5mnwItIXvYcqDeyd6mFo,AIzaSyBNmUVCxBFccTe4qm5K6UhMMo7cR7jLGoY,AIzaSyA1cj3rANiYhrIxKvvpEyyd732OopV4OQE"
            } else {
                stored
            }
        }

    suspend fun setGeminiApiKey(apiKey: String) {
        context.dataStore.edit { preferences ->
            preferences[KEY_GEMINI_API_KEY] = apiKey
        }
    }

    // Gemini Model
    val geminiModel: Flow<String> = context.dataStore.data
        .map { preferences ->
            preferences[KEY_GEMINI_MODEL] ?: "gemini-2.0-flash" // Standard default
        }

    suspend fun setGeminiModel(model: String) {
        context.dataStore.edit { preferences ->
            preferences[KEY_GEMINI_MODEL] = model
        }
    }

    // Google Sheets Script URL
    val sheetsScriptUrl: Flow<String> = context.dataStore.data
        .map { preferences ->
            preferences[KEY_SHEETS_SCRIPT_URL] ?: ""
        }

    suspend fun setSheetsScriptUrl(url: String) {
        context.dataStore.edit { preferences ->
            preferences[KEY_SHEETS_SCRIPT_URL] = url
        }
    }

    // Google Sheet View URL (for viewing the spreadsheet)
    val sheetsViewUrl: Flow<String> = context.dataStore.data
        .map { preferences ->
            preferences[KEY_SHEETS_VIEW_URL] ?: ""
        }

    suspend fun setSheetsViewUrl(url: String) {
        context.dataStore.edit { preferences ->
            preferences[KEY_SHEETS_VIEW_URL] = url
        }
    }

    // Google Sheets API Key
    val sheetsApiKey: Flow<String> = context.dataStore.data
        .map { preferences ->
            preferences[KEY_SHEETS_API_KEY] ?: ""
        }

    suspend fun setSheetsApiKey(apiKey: String) {
        context.dataStore.edit { preferences ->
            preferences[KEY_SHEETS_API_KEY] = apiKey
        }
    }

    // Custom Watch Folder
    val customWatchFolderUri: Flow<String> = context.dataStore.data
        .map { preferences ->
            preferences[KEY_CUSTOM_WATCH_FOLDER] ?: ""
        }

    suspend fun setCustomWatchFolder(uri: String) {
        context.dataStore.edit { preferences ->
            preferences[KEY_CUSTOM_WATCH_FOLDER] = uri
            // Save setup timestamp - only files AFTER this time will be imported
            preferences[KEY_FOLDER_SETUP_TIMESTAMP] = System.currentTimeMillis()
        }
    }

    // Folder setup timestamp - files older than this are skipped
    private val KEY_FOLDER_SETUP_TIMESTAMP = androidx.datastore.preferences.core.longPreferencesKey("folder_setup_timestamp")
    
    val folderSetupTimestamp: Flow<Long> = context.dataStore.data
        .map { preferences ->
            preferences[KEY_FOLDER_SETUP_TIMESTAMP] ?: 0L
        }

    // First launch check
    val isFirstLaunch: Flow<Boolean> = context.dataStore.data
        .map { preferences ->
            preferences[KEY_FIRST_LAUNCH] ?: true
        }

    suspend fun setFirstLaunchComplete() {
        context.dataStore.edit { preferences ->
            preferences[KEY_FIRST_LAUNCH] = false
        }
    }

    /**
     * Check if all required settings are configured
     */
    val isConfigured: Flow<Boolean> = context.dataStore.data
        .map { preferences ->
            val hasGeminiKey = !preferences[KEY_GEMINI_API_KEY].isNullOrBlank()
            val hasSheetsUrl = !preferences[KEY_SHEETS_SCRIPT_URL].isNullOrBlank()
            hasGeminiKey && hasSheetsUrl
        }
}
