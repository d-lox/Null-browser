package com.nullbrowser.app

import android.content.Context
import android.net.Uri
import java.io.BufferedReader

class Blocker(context: Context) {
    private val blockedDomains: Set<String> = loadBlocklist(context)

    fun shouldBlock(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        val host = try {
            Uri.parse(url).host?.lowercase() ?: return false
        } catch (_: Exception) {
            return false
        }
        return isHostBlocked(host)
    }

    private fun isHostBlocked(host: String): Boolean {
        // Exact match or suffix match (subdomain)
        var h = host
        while (h.isNotEmpty()) {
            if (blockedDomains.contains(h)) return true
            val dot = h.indexOf('.')
            if (dot == -1) break
            h = h.substring(dot + 1)
        }
        return false
    }

    companion object {
        fun loadBlocklist(context: Context): Set<String> {
            val set = HashSet<String>(4096)
            try {
                context.assets.open("blocklist.txt").bufferedReader().use { reader ->
                    reader.forEachLine { line ->
                        val trimmed = line.trim().lowercase()
                        if (trimmed.isEmpty() || trimmed.startsWith("#")) return@forEachLine
                        // Allow "0.0.0.0 domain" or "127.0.0.1 domain" hosts format too
                        val domain = when {
                            trimmed.startsWith("0.0.0.0 ") -> trimmed.removePrefix("0.0.0.0 ").trim()
                            trimmed.startsWith("127.0.0.1 ") -> trimmed.removePrefix("127.0.0.1 ").trim()
                            else -> trimmed
                        }
                        if (domain.isNotEmpty() && !domain.contains(' ')) {
                            set.add(domain)
                        }
                    }
                }
            } catch (_: Exception) {
                // If asset missing, run with empty list rather than crash.
            }
            return set
        }
    }
}
