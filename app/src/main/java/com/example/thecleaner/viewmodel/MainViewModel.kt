package com.example.thecleaner.viewmodel

import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.thecleaner.model.AppCacheInfo
import com.example.thecleaner.model.JunkFile
import com.example.thecleaner.service.CacheClearAccessibilityService
import com.example.thecleaner.utils.StorageAnalyzer
import kotlinx.coroutines.launch
import java.io.File

/**
 * ViewModel for MainActivity - handles storage analysis and cache clearing logic
 */
class MainViewModel : ViewModel() {
    
    private val _storageInfo = MutableLiveData<StorageAnalyzer.StorageInfo>()
    val storageInfo: LiveData<StorageAnalyzer.StorageInfo> = _storageInfo
    
    private val _appCacheList = MutableLiveData<List<AppCacheInfo>>()
    val appCacheList: LiveData<List<AppCacheInfo>> = _appCacheList
    
    private val _junkFilesFound = MutableLiveData<List<JunkFile>>()
    val junkFilesFound: LiveData<List<JunkFile>> = _junkFilesFound
    
    private val _largeFilesFound = MutableLiveData<List<JunkFile>>()
    val largeFilesFound: LiveData<List<JunkFile>> = _largeFilesFound
    
    private val _isScanning = MutableLiveData<Boolean>()
    val isScanning: LiveData<Boolean> = _isScanning
    
    private val _spaceClearedInfo = MutableLiveData<String>()
    val spaceClearedInfo: LiveData<String> = _spaceClearedInfo
    
    /**
     * Perform quick scan for basic storage info
     */
    fun performQuickScan(storageAnalyzer: StorageAnalyzer) {
        viewModelScope.launch {
            _isScanning.value = true
            try {
                val storageInfo = storageAnalyzer.getStorageInfo()
                _storageInfo.value = storageInfo
            } catch (e: Exception) {
                // Handle error silently for quick scan
            } finally {
                _isScanning.value = false
            }
        }
    }
    
    /**
     * Perform full scan including apps and junk files
     */
    fun performFullScan(storageAnalyzer: StorageAnalyzer) {
        viewModelScope.launch {
            _isScanning.value = true
            try {
                // Get storage info
                val storageInfo = storageAnalyzer.getStorageInfo()
                _storageInfo.value = storageInfo
                
                // Get app cache info
                val appCaches = storageAnalyzer.getAppCacheInfo()
                _appCacheList.value = appCaches
                
                // Scan for junk files
                val junkFiles = storageAnalyzer.scanJunkFiles()
                _junkFilesFound.value = junkFiles
                
                // Find large files
                val largeFiles = storageAnalyzer.findLargeFiles()
                _largeFilesFound.value = largeFiles
                
            } catch (e: Exception) {
                // Handle scan errors
                _spaceClearedInfo.value = "Scan error: ${e.message}"
            } finally {
                _isScanning.value = false
            }
        }
    }
    
    /**
     * Update app selection state
     */
    fun updateAppSelection(packageName: String, isSelected: Boolean) {
        val currentList = _appCacheList.value?.toMutableList() ?: return
        val index = currentList.indexOfFirst { it.packageName == packageName }
        if (index != -1) {
            currentList[index] = currentList[index].copy(isSelected = isSelected)
            _appCacheList.value = currentList
        }
    }
    
    /**
     * Clear cache for selected apps using accessibility service
     */
    fun clearSelectedCaches(selectedApps: List<AppCacheInfo>) {
        viewModelScope.launch {
            try {
                val packageNames = selectedApps.map { it.packageName }
                
                // Send package names to accessibility service
                CacheClearAccessibilityService.startCacheClearingProcess(packageNames)
                
                _spaceClearedInfo.value = "Cache clearing initiated for ${selectedApps.size} apps"
                
                // Reset selection after clearing
                val currentList = _appCacheList.value?.toMutableList()
                currentList?.forEach { it.isSelected = false }
                _appCacheList.value = currentList ?: emptyList()
                
            } catch (e: Exception) {
                _spaceClearedInfo.value = "Error clearing cache: ${e.message}"
            }
        }
    }
    
    /**
     * Clear junk files
     */
    fun clearJunkFiles() {
        viewModelScope.launch {
            try {
                val junkFiles = _junkFilesFound.value ?: emptyList()
                var deletedSize = 0L
                var deletedCount = 0
                
                junkFiles.forEach { junkFile ->
                    try {
                        val file = File(junkFile.path)
                        if (file.exists() && file.canWrite()) {
                            val size = file.length()
                            if (file.delete()) {
                                deletedSize += size
                                deletedCount++
                            }
                        }
                    } catch (e: Exception) {
                        // Continue with next file if one fails
                    }
                }
                
                _spaceClearedInfo.value = "Deleted $deletedCount files, freed ${formatFileSize(deletedSize)}"
                
                // Update junk files list by removing deleted files
                _junkFilesFound.value = emptyList()
                
                // Refresh storage info
                // performQuickScan would need to be called from the activity
                
            } catch (e: Exception) {
                _spaceClearedInfo.value = "Error deleting files: ${e.message}"
            }
        }
    }
    
    private fun formatFileSize(bytes: Long): String {
        return when {
            bytes >= 1024 * 1024 * 1024 -> String.format("%.1f GB", bytes / (1024.0 * 1024 * 1024))
            bytes >= 1024 * 1024 -> String.format("%.1f MB", bytes / (1024.0 * 1024))
            bytes >= 1024 -> String.format("%.1f KB", bytes / 1024.0)
            else -> "$bytes B"
        }
    }
}
```

