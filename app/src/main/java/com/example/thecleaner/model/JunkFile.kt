package com.example.thecleaner.model

/**
 * Data class representing a junk file
 */
data class JunkFile(
    val path: String,
    val name: String,
    val size: Long,
    val type: JunkType,
    val lastModified: Long
) {
    enum class JunkType {
        TEMP_FILE,
        LOG_FILE,
        THUMBNAIL,
        EMPTY_FILE,
        APK_FILE,
        LARGE_FILE,
        OTHER
    }
    
    fun getSizeFormatted(): String {
        return when {
            size >= 1024 * 1024 * 1024 -> String.format("%.1f GB", size / (1024.0 * 1024 * 1024))
            size >= 1024 * 1024 -> String.format("%.1f MB", size / (1024.0 * 1024))
            size >= 1024 -> String.format("%.1f KB", size / 1024.0)
            else -> "$size B"
        }
    }
    
    fun getTypeDescription(): String {
        return when (type) {
            JunkType.TEMP_FILE -> "Temporary File"
            JunkType.LOG_FILE -> "Log File"
            JunkType.THUMBNAIL -> "Thumbnail"
            JunkType.EMPTY_FILE -> "Empty File"
            JunkType.APK_FILE -> "APK Installer"
            JunkType.LARGE_FILE -> "Large File"
            JunkType.OTHER -> "Other"
        }
    }
}
