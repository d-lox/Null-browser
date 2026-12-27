package com.nullbrowser.app

import android.content.Context
import android.util.Base64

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

    var searchEngineId: String
        get() = sp.getString(KEY_SEARCH_ENGINE, SearchEngines.DEFAULT_ID) ?: SearchEngines.DEFAULT_ID
        set(value) = sp.edit().putString(KEY_SEARCH_ENGINE, value).apply()

    var searchBarAtBottom: Boolean
        get() = sp.getBoolean(KEY_BAR_BOTTOM, true)
        set(value) = sp.edit().putBoolean(KEY_BAR_BOTTOM, value).apply()

    var accentHex: String
        get() = sp.getString(KEY_ACCENT, Accent.DEFAULT_HEX) ?: Accent.DEFAULT_HEX
        set(value) = sp.edit().putString(KEY_ACCENT, value).apply()

    var newTabBackground: String
        get() = sp.getString(KEY_NT_BG, "") ?: ""
        set(value) = sp.edit().putString(KEY_NT_BG, value).apply()

    var wallpaperPath: String
        get() = sp.getString(KEY_WALLPAPER, "") ?: ""
        set(value) = sp.edit().putString(KEY_WALLPAPER, value).apply()

    var blockPopups: Boolean
        get() = sp.getBoolean(KEY_BLOCK_POPUPS, true)
        set(value) = sp.edit().putBoolean(KEY_BLOCK_POPUPS, value).apply()

    var desktopMode: Boolean
        get() = sp.getBoolean(KEY_DESKTOP, false)
        set(value) = sp.edit().putBoolean(KEY_DESKTOP, value).apply()

    /** Chrome Compatibility Mode: Chrome-like UA/client hints, 3P cookies, JS windows. Default ON. */
    var chromeCompatEnabled: Boolean
        get() = sp.getBoolean(KEY_CHROME_COMPAT, true)
        set(value) = sp.edit().putBoolean(KEY_CHROME_COMPAT, value).apply()

    var torEnabled: Boolean
        get() = sp.getBoolean(KEY_TOR, false)
        set(value) = sp.edit().putBoolean(KEY_TOR, value).apply()

    // ---------- home shortcuts ----------

    fun getShortcuts(): MutableList<Shortcut> {
        val raw = sp.getString(KEY_SHORTCUTS, "") ?: ""
        if (raw.isBlank()) return DEFAULT_SHORTCUTS.toMutableList()
        val list = raw.lines().filter { it.isNotBlank() }.mapNotNull { line ->
            val parts = line.split("\t", limit = 2)
            if (parts.size == 2) Shortcut(parts[0], parts[1]) else null
        }
        return if (list.isEmpty()) DEFAULT_SHORTCUTS.toMutableList() else list.toMutableList()
    }

    fun saveShortcuts(list: List<Shortcut>) {
        val raw = list.joinToString("\n") { "${it.title}\t${it.url}" }
        sp.edit().putString(KEY_SHORTCUTS, raw).apply()
    }

    // ---------- bookmarks ----------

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

    // ---------- history ----------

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

    // ---------- saved passwords (encrypted with Android Keystore) ----------

    fun getSavedPasswords(): MutableList<SavedPassword> {
        val raw = sp.getString(KEY_PASSWORDS, "") ?: ""
        if (raw.isBlank()) return mutableListOf()
        return raw.lines().filter { it.isNotBlank() }.mapNotNull { line ->
            val parts = line.split("\t", limit = 3)
            if (parts.size != 3) return@mapNotNull null
            try {
                val site = String(Base64.decode(parts[0], Base64.NO_WRAP), Charsets.UTF_8)
                val user = String(Base64.decode(parts[1], Base64.NO_WRAP), Charsets.UTF_8)
                val pass = PasswordCrypto.decrypt(parts[2]) ?: return@mapNotNull null
                SavedPassword(site, user, pass)
            } catch (_: Exception) {
                null
            }
        }.toMutableList()
    }

    private fun saveSavedPasswords(list: List<SavedPassword>): Boolean {
        val sb = StringBuilder()
        for (entry in list) {
            val enc = PasswordCrypto.encrypt(entry.password) ?: return false
            val site = Base64.encodeToString(entry.site.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
            val user = Base64.encodeToString(entry.username.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
            if (sb.isNotEmpty()) sb.append('\n')
            sb.append(site).append('\t').append(user).append('\t').append(enc)
        }
        sp.edit().putString(KEY_PASSWORDS, sb.toString()).apply()
        return true
    }

    fun savePassword(entry: SavedPassword): Boolean {
        val list = getSavedPasswords().toMutableList()
        val index = list.indexOfFirst {
            it.site.equals(entry.site, true) && it.username == entry.username
        }
        if (index >= 0) {
            // Same site + username: update the existing entry.
            list[index] = entry
        } else {
            list.add(0, entry)
        }
        return saveSavedPasswords(list.take(200))
    }

    fun removePassword(site: String, username: String) {
        val remaining = getSavedPasswords().filterNot {
            it.site.equals(site, true) && it.username == username
        }
        saveSavedPasswords(remaining)
    }

    // ---------- downloads list ----------

    fun getDownloads(): MutableList<DownloadRecord> {
        val raw = sp.getString(KEY_DOWNLOADS, "") ?: ""
        if (raw.isBlank()) return mutableListOf()
        return raw.lines().filter { it.isNotBlank() }.mapNotNull { line ->
            val parts = line.split("\t", limit = 4)
            if (parts.size != 4) return@mapNotNull null
            try {
                val id = parts[0].toLongOrNull() ?: return@mapNotNull null
                val name = String(Base64.decode(parts[1], Base64.NO_WRAP), Charsets.UTF_8)
                val url = String(Base64.decode(parts[2], Base64.NO_WRAP), Charsets.UTF_8)
                DownloadRecord(id, name, url, parts[3].toLongOrNull() ?: 0L)
            } catch (_: Exception) {
                null
            }
        }.toMutableList()
    }

    fun addDownload(record: DownloadRecord) {
        val list = getDownloads().filterNot { it.id == record.id }.toMutableList()
        list.add(0, record)
        val raw = list.take(100).joinToString("\n") { r ->
            val name = Base64.encodeToString(r.filename.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
            val url = Base64.encodeToString(r.url.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
            "${r.id}\t$name\t$url\t${r.time}"
        }
        sp.edit().putString(KEY_DOWNLOADS, raw).apply()
    }

    fun clearDownloads() {
        sp.edit().remove(KEY_DOWNLOADS).apply()
    }

    companion object {
        const val HOME_URL = "about:blank"

        val DEFAULT_SHORTCUTS = listOf(
            Shortcut("DuckDuckGo", "https://duckduckgo.com/"),
            Shortcut("Wikipedia", "https://en.wikipedia.org/"),
            Shortcut("Hacker News", "https://news.ycombinator.com/"),
            Shortcut("GitHub", "https://github.com/"),
            Shortcut("Reddit", "https://www.reddit.com/"),
            Shortcut("YouTube", "https://www.youtube.com/"),
            Shortcut("Proton Mail", "https://mail.proton.me/"),
            Shortcut("MDN", "https://developer.mozilla.org/"),
        )

        private const val KEY_SHIELD = "shield_enabled"
        private const val KEY_DARK = "force_dark"
        private const val KEY_LAST_URL = "last_url"
        private const val KEY_BOOKMARKS = "bookmarks"
        private const val KEY_HISTORY = "history"
        private const val KEY_SEARCH_ENGINE = "search_engine"
        private const val KEY_BAR_BOTTOM = "bar_at_bottom"
        private const val KEY_ACCENT = "accent_hex"
        private const val KEY_NT_BG = "new_tab_background"
        private const val KEY_WALLPAPER = "wallpaper_path"
        private const val KEY_SHORTCUTS = "home_shortcuts"
        private const val KEY_BLOCK_POPUPS = "block_popups"
        private const val KEY_DESKTOP = "desktop_mode"
        private const val KEY_CHROME_COMPAT = "chrome_compat_enabled"
        private const val KEY_TOR = "tor_enabled"
        private const val KEY_PASSWORDS = "saved_passwords"
        private const val KEY_DOWNLOADS = "downloads_list"
    }
}

data class Bookmark(val title: String, val url: String)
data class HistoryEntry(val title: String, val url: String, val time: Long)
data class Shortcut(val title: String, val url: String)
data class SavedPassword(val site: String, val username: String, val password: String)
data class DownloadRecord(val id: Long, val filename: String, val url: String, val time: Long)
