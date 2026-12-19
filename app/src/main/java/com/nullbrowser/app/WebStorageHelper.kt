package com.nullbrowser.app

import android.content.Context
import android.os.Build
import android.webkit.WebStorage
import java.io.File

object WebStorageHelper {
    fun clearAll(context: Context) {
        try {
            WebStorage.getInstance().deleteAllData()
        } catch (_: Exception) { }

        // Clear WebView databases and local storage dirs
        val dataDir = context.applicationInfo.dataDir ?: return
        val candidates = listOf(
            "app_webview",
            "app_textures",
            "cache/WebView",
            "cache/org.chromium.android_webview",
            "databases",
            "Local Storage",
            "IndexedDB"
        )
        for (name in candidates) {
            val dir = File(dataDir, name)
            if (dir.exists()) {
                runCatching { dir.deleteRecursively() }
            }
        }

        // Also clear app cache dir contents (safe; it's cache)
        runCatching {
            context.cacheDir?.listFiles()?.forEach { it.deleteRecursively() }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            runCatching {
                context.codeCacheDir?.listFiles()?.forEach { it.deleteRecursively() }
            }
        }
    }
}
