package com.example.thecleaner.model

/**
 * Data class representing app cache information
 */
data class AppCacheInfo(
    val packageName: String,
    val appName: String,
    val cacheSize: Long,
    val appSize: Long,
    val isSystemApp: Boolean,
    var isSelected: Boolean = false
) {
    fun getCacheSizeFormatted(): String {
        return formatFileSize(cacheSize)
    }
    
    fun getAppSizeFormatted(): String {
        return formatFileSize(appSize)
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
