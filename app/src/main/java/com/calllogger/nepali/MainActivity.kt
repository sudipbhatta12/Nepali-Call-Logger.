package com.calllogger.nepali

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.calllogger.nepali.data.PreferencesManager
import com.calllogger.nepali.databinding.ActivityMainBinding
import com.calllogger.nepali.ui.HomeFragment
import com.calllogger.nepali.ui.SettingsFragment
import com.calllogger.nepali.ui.UploadFragment
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var preferencesManager: PreferencesManager

    // Permission request launcher
    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        val allGranted = permissions.all { it.value }
        if (allGranted) {
            Toast.makeText(this, "All permissions granted!", Toast.LENGTH_SHORT).show()
            checkBatteryOptimization()
            checkFolderSetup()
        } else {
            showPermissionExplanationDialog()
        }
    }

    // Folder picker launcher
    private val folderPickerLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { uri: Uri? ->
        if (uri != null) {
            // Take persistent permission
            contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
            
            // Save folder URI (this also saves the setup timestamp)
            lifecycleScope.launch {
                preferencesManager.setCustomWatchFolder(uri.toString())
                preferencesManager.setFirstLaunchComplete()
                Toast.makeText(this@MainActivity, "Recordings folder set! Only new calls will be processed.", Toast.LENGTH_LONG).show()
                
                // Schedule the folder watcher
                scheduleFolderWatcher()
            }
        } else {
            Toast.makeText(this, "No folder selected. You can set it later in Settings.", Toast.LENGTH_LONG).show()
            lifecycleScope.launch {
                preferencesManager.setFirstLaunchComplete()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        preferencesManager = PreferencesManager(this)

        // Setup Toolbar
        setSupportActionBar(binding.toolbar)
        supportActionBar?.title = "Calls"

        // Default Fragment
        if (savedInstanceState == null) {
            loadFragment(HomeFragment())
        }

        // Bottom Navigation
        binding.bottomNavigation.setOnItemSelectedListener { item ->
            when (item.itemId) {
                R.id.navigation_home -> {
                    loadFragment(HomeFragment())
                    supportActionBar?.title = "Calls"
                    true
                }
                R.id.navigation_upload -> {
                    loadFragment(UploadFragment())
                    supportActionBar?.title = "Upload"
                    true
                }
                R.id.navigation_settings -> {
                    loadFragment(SettingsFragment())
                    supportActionBar?.title = "Settings"
                    true
                }
                else -> false
            }
        }

        checkAndRequestPermissions()
    }

    private fun loadFragment(fragment: Fragment) {
        supportFragmentManager.beginTransaction()
            .replace(R.id.fragmentContainer, fragment)
            .commit()
    }

    private fun checkAndRequestPermissions() {
        val permissions = mutableListOf(
            Manifest.permission.RECORD_AUDIO,
            Manifest.permission.READ_PHONE_STATE,
            Manifest.permission.READ_CALL_LOG,
        )

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            permissions.add(Manifest.permission.POST_NOTIFICATIONS)
        }

        val notGranted = permissions.filter {
            ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
        }

        if (notGranted.isNotEmpty()) {
            permissionLauncher.launch(notGranted.toTypedArray())
        } else {
            checkBatteryOptimization()
            checkFolderSetup()
        }
    }

    /**
     * Check if recordings folder is configured, prompt if first launch
     */
    private fun checkFolderSetup() {
        lifecycleScope.launch {
            val folderUri = preferencesManager.customWatchFolderUri.first()
            val isFirstLaunch = preferencesManager.isFirstLaunch.first()
            
            if (folderUri.isBlank() && isFirstLaunch) {
                showFolderSetupDialog()
            }
        }
    }

    /**
     * Show dialog prompting user to select recordings folder
     */
    private fun showFolderSetupDialog() {
        AlertDialog.Builder(this)
            .setTitle("Setup Call Recordings Folder")
            .setMessage(
                "This app uses your phone's native call recordings for transcription.\n\n" +
                "Please select the folder where your phone saves call recordings.\n\n" +
                "Common location: Internal Storage → Recordings → Call\n\n" +
                "Note: Only NEW recordings (after setup) will be processed."
            )
            .setPositiveButton("Select Folder") { _, _ ->
                folderPickerLauncher.launch(null)
            }
            .setNegativeButton("Later") { _, _ ->
                lifecycleScope.launch {
                    preferencesManager.setFirstLaunchComplete()
                }
                Toast.makeText(this, "You can set the folder in Settings later.", Toast.LENGTH_SHORT).show()
            }
            .setCancelable(false)
            .show()
    }

    /**
     * Schedule periodic folder watching
     */
    private fun scheduleFolderWatcher() {
        val constraints = androidx.work.Constraints.Builder()
            .setRequiredNetworkType(androidx.work.NetworkType.CONNECTED)
            .build()

        val folderWatchWork = androidx.work.PeriodicWorkRequest.Builder(
            com.calllogger.nepali.worker.FolderWatcherWorker::class.java,
            15, java.util.concurrent.TimeUnit.MINUTES
        )
            .setConstraints(constraints)
            .build()

        androidx.work.WorkManager.getInstance(this)
            .enqueueUniquePeriodicWork(
                "folder_watcher",
                androidx.work.ExistingPeriodicWorkPolicy.KEEP,
                folderWatchWork
            )
    }

    private fun showPermissionExplanationDialog() {
        AlertDialog.Builder(this)
            .setTitle("Permissions Required")
            .setMessage(
                "This app needs permissions to record calls and manage files.\n" +
                "Please grant them in settings."
            )
            .setPositiveButton("Open Settings") { _, _ ->
                val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                intent.data = Uri.parse("package:$packageName")
                startActivity(intent)
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun checkBatteryOptimization() {
        val powerManager = getSystemService(POWER_SERVICE) as PowerManager
        if (!powerManager.isIgnoringBatteryOptimizations(packageName)) {
            // Optional: Prompt user again if needed, or just let it pass to avoid annoyance
        }
    }
}
