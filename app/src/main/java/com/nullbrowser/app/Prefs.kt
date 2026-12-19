package com.nullbrowser.app

import android.content.Context

class Prefs(context: Context) {
    private val sp = context.getSharedPreferences("blank_prefs", Context.MODE_PRIVATE)

    var shieldEnabled: Boolean
        get() = sp.getBoolean(KEY_SHIELD, true)
        set(value) = sp.edit().putBoolean(KEY_SHIELD, value).apply()

    var forceDark: Boolean
        get() = sp.getBoolean(KEY_DARK, true)
        set(value) = sp.edit().putBoolean(KEY_DARK, value).apply()

    var lastUrl: String
        get() = sp.getString(KEY_LAST_URL, HOME_URL) ?: HOME_URL
        set(value) = sp.edit().putString(KEY_LAST_URL, value).apply()

    fun getBookmarks(): MutableList<Bookmark> {
        val raw = sp.getString(KEY_BOOKMARKS, "") ?: ""
        if (raw.isBlank()) return mutableListOf()
        return raw.lines().filter { it.isNotBlank() }.mapNotNull { line ->
            val parts = line.split("\t", limit = 2)
            if (parts.size == 2) Bookmark(parts[0], parts[1]) else null
        }.toMutableList()
    }

    fun saveBookmarks(list: List<Bookmark>) {
        val raw = list.joinToString("\n") { "${it.title}\t${it.url}" }
        sp.edit().putString(KEY_BOOKMARKS, raw).apply()
    }

    fun addBookmark(bookmark: Bookmark) {
        val list = getBookmarks()
        if (list.none { it.url == bookmark.url }) {
            list.add(0, bookmark)
            saveBookmarks(list.take(200))
        }
    }

    fun removeBookmark(url: String) {
        val list = getBookmarks().filter { it.url != url }
        saveBookmarks(list)
    }

    fun getHistory(): MutableList<HistoryEntry> {
        val raw = sp.getString(KEY_HISTORY, "") ?: ""
        if (raw.isBlank()) return mutableListOf()
        return raw.lines().filter { it.isNotBlank() }.mapNotNull { line ->
            val parts = line.split("\t", limit = 3)
            if (parts.size == 3) HistoryEntry(parts[0], parts[1], parts[2].toLongOrNull() ?: 0L)
            else null
        }.toMutableList()
    }

    fun addHistory(entry: HistoryEntry) {
        val list = getHistory().filter { it.url != entry.url }.toMutableList()
        list.add(0, entry)
        val trimmed = list.take(300)
        val raw = trimmed.joinToString("\n") { "${it.title}\t${it.url}\t${it.time}" }
        sp.edit().putString(KEY_HISTORY, raw).apply()
    }

    fun clearHistory() {
        sp.edit().remove(KEY_HISTORY).apply()
    }

    companion object {
        const val HOME_URL = "about:blank"
        private const val KEY_SHIELD = "shield_enabled"
        private const val KEY_DARK = "force_dark"
        private const val KEY_LAST_URL = "last_url"
        private const val KEY_BOOKMARKS = "bookmarks"
        private const val KEY_HISTORY = "history"
    }
}

data class Bookmark(val title: String, val url: String)
data class HistoryEntry(val title: String, val url: String, val time: Long)
