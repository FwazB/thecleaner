package com.example.thecleaner.service

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import kotlinx.coroutines.*

/**
 * Accessibility Service for automated cache clearing
 * Navigates through Settings to clear app caches automatically
 */
class CacheClearAccessibilityService : AccessibilityService() {
    
    private var currentPackageNames: List<String> = emptyList()
    private var currentPackageIndex = 0
    private var isProcessing = false
    private val serviceScope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    
    companion object {
        private var serviceInstance: CacheClearAccessibilityService? = null
        
        fun startCacheClearingProcess(packageNames: List<String>) {
            serviceInstance?.let { service ->
                service.currentPackageNames = packageNames
                service.currentPackageIndex = 0
                service.startCacheClearing()
            }
        }
    }
    
    override fun onServiceConnected() {
        super.onServiceConnected()
        serviceInstance = this
    }
    
    override fun onDestroy() {
        super.onDestroy()
        serviceInstance = null
        serviceScope.cancel()
    }
    
    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (!isProcessing || event == null) return
        
        when (event.eventType) {
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED -> {
                // Handle navigation through settings
                handleWindowStateChanged(event)
            }
            AccessibilityEvent.TYPE_VIEW_CLICKED -> {
                // Handle button clicks
                handleViewClicked(event)
            }
        }
    }
    
    override fun onInterrupt() {
        isProcessing = false
    }
    
    private fun startCacheClearing() {
        if (currentPackageNames.isEmpty()) return
        
        isProcessing = true
        currentPackageIndex = 0
        
        // Start by opening Settings
        serviceScope.launch {
            delay(1000) // Wait for any UI transitions
            openSettingsForCurrentApp()
        }
    }
    
    private fun openSettingsForCurrentApp() {
        if (currentPackageIndex >= currentPackageNames.size) {
            // Finished processing all apps
            isProcessing = false
            return
        }
        
        val packageName = currentPackageNames[currentPackageIndex]
        
        try {
            // Open app info settings
            val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = android.net.Uri.parse("package:$packageName")
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            }
            startActivity(intent)
        } catch (e: Exception) {
            // Move to next app if this one fails
            moveToNextApp()
        }
    }
    
    private fun handleWindowStateChanged(event: AccessibilityEvent) {
        val className = event.className?.toString() ?: return
        
        when {
            className.contains("Settings") || className.contains("AppInfo") -> {
                // We're in the app settings page
                serviceScope.launch {
                    delay(1500) // Wait for page to load
                    findAndClickStorageButton()
                }
            }
            className.contains("Storage") -> {
                // We're in the storage page
                serviceScope.launch {
                    delay(1500) // Wait for page to load
                    findAndClickClearCacheButton()
                }
            }
        }
    }
    
    private fun handleViewClicked(event: AccessibilityEvent) {
        // Handle any post-click actions if needed
        serviceScope.launch {
            delay(1000)
            // Check if we need to move to next app
            if (isProcessing) {
                moveToNextApp()
            }
        }
    }
    
    private fun findAndClickStorageButton() {
        val rootNode = rootInActiveWindow ?: return
        
        // Look for storage-related buttons with various possible texts
        val storageTexts = listOf(
            "Storage", "Storage & cache", "Storage and cache", 
            "스토리지", "저장공간" // Korean for Samsung devices
        )
        
        for (text in storageTexts) {
            val storageNode = findNodeByText(rootNode, text) ?: 
                            findNodeByContentDescription(rootNode, text)
            
            if (storageNode != null && storageNode.isClickable) {
                storageNode.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                return
            }
        }
        
        // If storage button not found, move to next app
        moveToNextApp()
    }
    
    private fun findAndClickClearCacheButton() {
        val rootNode = rootInActiveWindow ?: return
        
        // Look for clear cache buttons with various possible texts
        val cacheTexts = listOf(
            "Clear cache", "Clear Cache", "CLEAR CACHE",
            "캐시 삭제", "캐시 지우기" // Korean for Samsung devices
        )
        
        for (text in cacheTexts) {
            val cacheNode = findNodeByText(rootNode, text) ?: 
                           findNodeByContentDescription(rootNode, text)
            
            if (cacheNode != null && cacheNode.isClickable && cacheNode.isEnabled) {
                cacheNode.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                
                // Wait a moment then move to next app
                serviceScope.launch {
                    delay(1500)
                    moveToNextApp()
                }
                return
            }
        }
        
        // If clear cache button not found or not enabled, move to next app
        moveToNextApp()
    }
    
    private fun findNodeByText(node: AccessibilityNodeInfo, text: String): AccessibilityNodeInfo? {
        // Check current node
        if (node.text?.toString()?.contains(text, ignoreCase = true) == true) {
            return node
        }
        
        // Check child nodes recursively
        for (i in 0 until node.childCount) {
            node.getChild(i)?.let { child ->
                val found = findNodeByText(child, text)
                if (found != null) {
                    child.recycle()
                    return found
                }
                child.recycle()
            }
        }
        
        return null
    }
    
    private fun findNodeByContentDescription(node: AccessibilityNodeInfo, text: String): AccessibilityNodeInfo? {
        // Check current node
        if (node.contentDescription?.toString()?.contains(text, ignoreCase = true) == true) {
            return node
        }
        
        // Check child nodes recursively
        for (i in 0 until node.childCount) {
            node.getChild(i)?.let { child ->
                val found = findNodeByContentDescription(child, text)
                if (found != null) {
                    child.recycle()
                    return found
                }
                child.recycle()
            }
        }
        
        return null
    }
    
    private fun moveToNextApp() {
        currentPackageIndex++
        
        if (currentPackageIndex < currentPackageNames.size) {
            // Move to next app
            serviceScope.launch {
                delay(2000) // Wait before opening next app settings
                openSettingsForCurrentApp()
            }
        } else {
            // Finished with all apps
            isProcessing = false
            
            // Go back to home or the app
            try {
                val homeIntent = Intent(Intent.ACTION_MAIN).apply {
                    addCategory(Intent.CATEGORY_HOME)
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK
                }
                startActivity(homeIntent)
            } catch (e: Exception) {
                // Ignore if home intent fails
            }
        }
    }
}