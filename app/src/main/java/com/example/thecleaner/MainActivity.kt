package com.example.thecleaner

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.Settings
import android.view.View
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModelProvider
import androidx.recyclerview.widget.LinearLayoutManager
import com.example.thecleaner.adapter.AppCacheAdapter
import com.example.thecleaner.databinding.ActivityMainBinding
import com.example.thecleaner.model.AppCacheInfo
import com.example.thecleaner.service.CacheClearAccessibilityService
import com.example.thecleaner.utils.StorageAnalyzer
import com.example.thecleaner.viewmodel.MainViewModel
import com.google.android.material.snackbar.Snackbar

/**
 * Main Activity for The Cleaner app
 * Handles storage analysis, cache clearing, and junk file removal
 */
class MainActivity : AppCompatActivity() {
    
    private lateinit var binding: ActivityMainBinding
    private lateinit var viewModel: MainViewModel
    private lateinit var storageAnalyzer: StorageAnalyzer
    private lateinit var appCacheAdapter: AppCacheAdapter
    
    companion object {
        private const val REQUEST_MANAGE_EXTERNAL_STORAGE = 1001
        private const val REQUEST_ACCESSIBILITY_PERMISSION = 1002
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)
        
        // Initialize components
        setupViewModel()
        setupUI()
        setupRecyclerView()
        checkPermissions()
        
        // Initial scan
        performInitialScan()
    }
    
    private fun setupViewModel() {
        viewModel = ViewModelProvider(this)[MainViewModel::class.java]
        storageAnalyzer = StorageAnalyzer(this)
        
        // Observe storage data
        viewModel.storageInfo.observe(this) { storageInfo ->
            updateStorageDisplay(storageInfo)
        }
        
        viewModel.appCacheList.observe(this) { apps ->
            appCacheAdapter.updateApps(apps)
            updateCacheDisplay(apps)
        }
        
        viewModel.isScanning.observe(this) { isScanning ->
            binding.progressBar.visibility = if (isScanning) View.VISIBLE else View.GONE
            binding.btnScanNow.isEnabled = !isScanning
            binding.btnClearSelected.isEnabled = !isScanning && appCacheAdapter.hasSelectedItems()
        }
        
        viewModel.junkFilesFound.observe(this) { junkFiles ->
            binding.tvJunkFiles.text = "Junk files: ${junkFiles.size} items"
        }
    }
    
    private fun setupUI() {
        binding.btnScanNow.setOnClickListener {
            performFullScan()
        }
        
        binding.btnClearSelected.setOnClickListener {
            clearSelectedCaches()
        }
        
        binding.btnClearJunk.setOnClickListener {
            clearJunkFiles()
        }
        
        binding.btnSettings.setOnClickListener {
            openAccessibilitySettings()
        }
    }
    
    private fun setupRecyclerView() {
        appCacheAdapter = AppCacheAdapter { app, isSelected ->
            // Handle app selection change
            viewModel.updateAppSelection(app.packageName, isSelected)
            binding.btnClearSelected.isEnabled = appCacheAdapter.hasSelectedItems()
        }
        
        binding.recyclerViewApps.apply {
            layoutManager = LinearLayoutManager(this@MainActivity)
            adapter = appCacheAdapter
        }
    }
    
    private fun checkPermissions() {
        val permissions = mutableListOf<String>()
        
        // Check external storage permission
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            if (!Environment.isExternalStorageManager()) {
                requestManageExternalStoragePermission()
            }
        } else {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.WRITE_EXTERNAL_STORAGE) 
                != PackageManager.PERMISSION_GRANTED) {
                permissions.add(Manifest.permission.WRITE_EXTERNAL_STORAGE)
            }
        }
        
        // Check query all packages permission
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.QUERY_ALL_PACKAGES) 
            != PackageManager.PERMISSION_GRANTED) {
            permissions.add(Manifest.permission.QUERY_ALL_PACKAGES)
        }
        
        if (permissions.isNotEmpty()) {
            ActivityCompat.requestPermissions(this, permissions.toTypedArray(), 100)
        }
        
        // Check accessibility service
        if (!isAccessibilityServiceEnabled()) {
            showAccessibilityPermissionDialog()
        }
    }
    
    private fun requestManageExternalStoragePermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val intent = Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION).apply {
                data = Uri.parse("package:$packageName")
            }
            startActivityForResult(intent, REQUEST_MANAGE_EXTERNAL_STORAGE)
        }
    }
    
    private fun isAccessibilityServiceEnabled(): Boolean {
        val accessibilityManager = getSystemService(ACCESSIBILITY_SERVICE) as android.view.accessibility.AccessibilityManager
        val runningServices = accessibilityManager.getEnabledAccessibilityServiceList(
            android.accessibilityservice.AccessibilityServiceInfo.FEEDBACK_ALL_MASK
        )
        
        return runningServices.any { 
            it.resolveInfo.serviceInfo.packageName == packageName &&
            it.resolveInfo.serviceInfo.name == CacheClearAccessibilityService::class.java.name
        }
    }
    
    private fun showAccessibilityPermissionDialog() {
        AlertDialog.Builder(this)
            .setTitle("Accessibility Permission Required")
            .setMessage("To clear app caches automatically, please enable accessibility service for The Cleaner in Settings.")
            .setPositiveButton("Open Settings") { _, _ ->
                openAccessibilitySettings()
            }
            .setNegativeButton("Later", null)
            .show()
    }
    
    private fun openAccessibilitySettings() {
        val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
        startActivityForResult(intent, REQUEST_ACCESSIBILITY_PERMISSION)
    }
    
    private fun performInitialScan() {
        viewModel.performQuickScan(storageAnalyzer)
    }
    
    private fun performFullScan() {
        if (!checkStoragePermission()) {
            Toast.makeText(this, "Storage permission required for full scan", Toast.LENGTH_LONG).show()
            return
        }
        
        viewModel.performFullScan(storageAnalyzer)
        Snackbar.make(binding.root, "Scanning storage and apps...", Snackbar.LENGTH_SHORT).show()
    }
    
    private fun clearSelectedCaches() {
        val selectedApps = appCacheAdapter.getSelectedApps()
        if (selectedApps.isEmpty()) {
            Toast.makeText(this, "No apps selected", Toast.LENGTH_SHORT).show()
            return
        }
        
        if (!isAccessibilityServiceEnabled()) {
            showAccessibilityPermissionDialog()
            return
        }
        
        // Show confirmation dialog
        AlertDialog.Builder(this)
            .setTitle("Clear Cache")
            .setMessage("Clear cache for ${selectedApps.size} selected apps?")
            .setPositiveButton("Clear") { _, _ ->
                viewModel.clearSelectedCaches(selectedApps)
                Toast.makeText(this, "Cache clearing started...", Toast.LENGTH_LONG).show()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }
    
    private fun clearJunkFiles() {
        if (!checkStoragePermission()) {
            Toast.makeText(this, "Storage permission required", Toast.LENGTH_LONG).show()
            return
        }
        
        val junkFiles = viewModel.junkFilesFound.value ?: emptyList()
        if (junkFiles.isEmpty()) {
            Toast.makeText(this, "No junk files found. Run a scan first.", Toast.LENGTH_SHORT).show()
            return
        }
        
        // Show confirmation dialog
        AlertDialog.Builder(this)
            .setTitle("Delete Junk Files")
            .setMessage("Delete ${junkFiles.size} junk files? This action cannot be undone.")
            .setPositiveButton("Delete") { _, _ ->
                viewModel.clearJunkFiles()
                Toast.makeText(this, "Junk files deleted", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }
    
    private fun checkStoragePermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager()
        } else {
            ContextCompat.checkSelfPermission(this, Manifest.permission.WRITE_EXTERNAL_STORAGE) == 
                PackageManager.PERMISSION_GRANTED
        }
    }
    
    private fun updateStorageDisplay(storageInfo: StorageAnalyzer.StorageInfo) {
        binding.tvTotalStorage.text = "Total: ${formatFileSize(storageInfo.totalSpace)}"
        binding.tvUsedStorage.text = "Used: ${formatFileSize(storageInfo.usedSpace)}"
        binding.tvFreeStorage.text = "Free: ${formatFileSize(storageInfo.freeSpace)}"
        
        val usagePercent = ((storageInfo.usedSpace.toFloat() / storageInfo.totalSpace) * 100).toInt()
        binding.progressBarStorage.progress = usagePercent
    }
    
    private fun updateCacheDisplay(apps: List<AppCacheInfo>) {
        val totalCacheSize = apps.sumOf { it.cacheSize }
        binding.tvCacheSize.text = "Cache: ${formatFileSize(totalCacheSize)}"
        binding.tvAppsFound.text = "Apps: ${apps.size}"
    }
    
    private fun formatFileSize(bytes: Long): String {
        return when {
            bytes >= 1024 * 1024 * 1024 -> String.format("%.1f GB", bytes / (1024.0 * 1024 * 1024))
            bytes >= 1024 * 1024 -> String.format("%.1f MB", bytes / (1024.0 * 1024))
            bytes >= 1024 -> String.format("%.1f KB", bytes / 1024.0)
            else -> "$bytes B"
        }
    }
    
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        
        when (requestCode) {
            REQUEST_MANAGE_EXTERNAL_STORAGE -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && Environment.isExternalStorageManager()) {
                    Toast.makeText(this, "Storage permission granted", Toast.LENGTH_SHORT).show()
                    performInitialScan()
                } else {
                    Toast.makeText(this, "Storage permission denied", Toast.LENGTH_LONG).show()
                }
            }
            REQUEST_ACCESSIBILITY_PERMISSION -> {
                if (isAccessibilityServiceEnabled()) {
                    Toast.makeText(this, "Accessibility service enabled", Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(this, "Accessibility service not enabled", Toast.LENGTH_LONG).show()
                }
            }
        }
    }
}
