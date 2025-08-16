package com.example.thecleaner.utils

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Environment
import android.os.StatFs
import android.os.storage.StorageManager
import com.example.thecleaner.model.AppCacheInfo
import com.example.thecleaner.model.JunkFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Utility class for analyzing storage usage, app caches, and junk files
 */
class StorageAnalyzer(private val context: Context) {
    
    data class StorageInfo(
        val totalSpace: Long,
        val freeSpace: Long,
        val usedSpace: Long
    )
    
    /**
     * Get overall storage information using StatFs
     */
    suspend fun getStorageInfo(): StorageInfo = withContext(Dispatchers.IO) {
        val statFs = StatFs(Environment.getDataDirectory().path)
        val blockSize = statFs.blockSizeLong
        val totalBlocks = statFs.blockCountLong
        val freeBlocks = statFs.availableBlocksLong
        
        val totalSpace = totalBlocks * blockSize
        val freeSpace = freeBlocks * blockSize
        val usedSpace = totalSpace - freeSpace
        
        StorageInfo(totalSpace, freeSpace, usedSpace)
    }
    
    /**
     * Get list of installed apps with their cache information
     */
    suspend fun getAppCacheInfo(): List<AppCacheInfo> = withContext(Dispatchers.IO) {
        val packageManager = context.packageManager
        val packages = packageManager.getInstalledApplications(PackageManager.GET_META_DATA)
        
        packages.mapNotNull { appInfo ->
            try {
                // Skip system apps unless they have significant cache
                if (isSystemApp(appInfo) && !hasSignificantCache(appInfo)) {
                    return@mapNotNull null
                }
                
                val appName = packageManager.getApplicationLabel(appInfo).toString()
                val packageName = appInfo.packageName
                val cacheSize = getCacheSize(appInfo)
                val appSize = getAppSize(appInfo)
                
                AppCacheInfo(
                    packageName = packageName,
                    appName = appName,
                    cacheSize = cacheSize,
                    appSize = appSize,
                    isSystemApp = isSystemApp(appInfo)
                )
            } catch (e: Exception) {
                // Skip apps that can't be analyzed
                null
            }
        }.sortedByDescending { it.cacheSize }
    }
    
    /**
     * Scan for junk files in common directories
     */
    suspend fun scanJunkFiles(): List<JunkFile> = withContext(Dispatchers.IO) {
        val junkFiles = mutableListOf<JunkFile>()
        
        // Define directories to scan
        val scanDirectories = listOf(
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DCIM),
            File(context.cacheDir.parent),
            File(Environment.getExternalStorageDirectory(), "Android/data"),
            File(Environment.getExternalStorageDirectory(), ".thumbnails")
        )
        
        scanDirectories.forEach { directory ->
            if (directory?.exists() == true) {
                junkFiles.addAll(scanDirectoryForJunk(directory))
            }
        }
        
        junkFiles.sortedByDescending { it.size }
    }
    
    /**
     * Find large files (>10MB) in Downloads and DCIM
     */
    suspend fun findLargeFiles(): List<JunkFile> = withContext(Dispatchers.IO) {
        val largeFiles = mutableListOf<JunkFile>()
        val minSize = 10 * 1024 * 1024L // 10MB
        
        val directories = listOf(
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DCIM),
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES),
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES)
        )
        
        directories.forEach { directory ->
            if (directory?.exists() == true) {
                largeFiles.addAll(findLargeFilesInDirectory(directory, minSize))
            }
        }
        
        largeFiles.sortedByDescending { it.size }
    }
    
    private fun scanDirectoryForJunk(directory: File): List<JunkFile> {
        val junkFiles = mutableListOf<JunkFile>()
        
        try {
            directory.listFiles()?.forEach { file ->
                when {
                    file.isDirectory -> {
                        // Recursively scan subdirectories (with depth limit)
                        if (file.name != "." && file.name != ".." && !file.name.startsWith(".")) {
                            junkFiles.addAll(scanDirectoryForJunk(file))
                        }
                    }
                    isJunkFile(file) -> {
                        junkFiles.add(
                            JunkFile(
                                path = file.absolutePath,
                                name = file.name,
                                size = file.length(),
                                type = getJunkFileType(file),
                                lastModified = file.lastModified()
                            )
                        )
                    }
                }
            }
        } catch (e: SecurityException) {
            // Skip directories we can't access
        }
        
        return junkFiles
    }
    
    private fun findLargeFilesInDirectory(directory: File, minSize: Long): List<JunkFile> {
        val largeFiles = mutableListOf<JunkFile>()
        
        try {
            directory.listFiles()?.forEach { file ->
                when {
                    file.isDirectory -> {
                        largeFiles.addAll(findLargeFilesInDirectory(file, minSize))
                    }
                    file.length() >= minSize -> {
                        largeFiles.add(
                            JunkFile(
                                path = file.absolutePath,
                                name = file.name,
                                size = file.length(),
                                type = JunkFile.JunkType.LARGE_FILE,
                                lastModified = file.lastModified()
                            )
                        )
                    }
                }
            }
        } catch (e: SecurityException) {
            // Skip directories we can't access
        }
        
        return largeFiles
    }
    
    private fun isJunkFile(file: File): Boolean {
        val name = file.name.lowercase()
        val extension = file.extension.lowercase()
        
        return when {
            // Temporary files
            name.startsWith("tmp") || name.startsWith("temp") -> true
            extension in listOf("tmp", "temp", "cache") -> true
            
            // Log files
            extension in listOf("log", "logs") -> true
            
            // Thumbnail files
            extension in listOf("thumbdata3", "thumbdata4", "thumbdata5") -> true
            name.contains("thumbnail") -> true
            
            // Empty files
            file.length() == 0L -> true
            
            // APK files in Downloads (potential installers)
            extension == "apk" && file.parent?.contains("download", true) == true -> true
            
            else -> false
        }
    }
    
    private fun getJunkFileType(file: File): JunkFile.JunkType {
        val name = file.name.lowercase()
        val extension = file.extension.lowercase()
        
        return when {
            name.startsWith("tmp") || name.startsWith("temp") || extension in listOf("tmp", "temp", "cache") -> 
                JunkFile.JunkType.TEMP_FILE
            extension in listOf("log", "logs") -> JunkFile.JunkType.LOG_FILE
            name.contains("thumbnail") || extension.startsWith("thumbdata") -> 
                JunkFile.JunkType.THUMBNAIL
            file.length() == 0L -> JunkFile.JunkType.EMPTY_FILE
            extension == "apk" -> JunkFile.JunkType.APK_FILE
            else -> JunkFile.JunkType.OTHER
        }
    }
    
    private fun getCacheSize(appInfo: ApplicationInfo): Long {
        return try {
            // This is an approximation since direct cache size access is restricted
            val cacheDir = File(appInfo.dataDir, "cache")
            if (cacheDir.exists()) {
                calculateDirectorySize(cacheDir)
            } else {
                0L
            }
        } catch (e: Exception) {
            0L
        }
    }
    
    private fun getAppSize(appInfo: ApplicationInfo): Long {
        return try {
            val dataDir = File(appInfo.dataDir)
            if (dataDir.exists()) {
                calculateDirectorySize(dataDir)
            } else {
                0L
            }
        } catch (e: Exception) {
            0L
        }
    }
    
    private fun calculateDirectorySize(directory: File): Long {
        var size = 0L
        try {
            directory.listFiles()?.forEach { file ->
                size += if (file.isDirectory) {
                    calculateDirectorySize(file)
                } else {
                    file.length()
                }
            }
        } catch (e: SecurityException) {
            // Skip directories we can't access
        }
        return size
    }
    
    private fun isSystemApp(appInfo: ApplicationInfo): Boolean {
        return (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0
    }
    
    private fun hasSignificantCache(appInfo: ApplicationInfo): Boolean {
        // Consider cache significant if it's over 5MB
        return getCacheSize(appInfo) > 5 * 1024 * 1024
    }
}
