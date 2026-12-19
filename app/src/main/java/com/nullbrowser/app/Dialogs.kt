package com.nullbrowser.app

import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity

/**
 * Shared bookmark/history dialogs used by both MainActivity and SettingsActivity.
 */
object BrowserDialogs {

    fun showBookmarks(activity: AppCompatActivity, prefs: Prefs, onOpen: (String) -> Unit) {
        val bookmarks = prefs.getBookmarks()
        if (bookmarks.isEmpty()) {
            AlertDialog.Builder(activity)
                .setMessage("No bookmarks yet")
                .setPositiveButton("OK", null)
                .show()
            return
        }
        val labels = bookmarks.map { "${it.title}\n${it.url}" }.toTypedArray()
        AlertDialog.Builder(activity)
            .setTitle("Bookmarks")
            .setItems(labels) { _, which -> onOpen(bookmarks[which].url) }
            .setNegativeButton("Delete") { _, _ ->
                val titles = bookmarks.map { it.title.ifBlank { it.url } }.toTypedArray()
                AlertDialog.Builder(activity)
                    .setTitle("Delete bookmark")
                    .setItems(titles) { _, which ->
                        prefs.removeBookmark(bookmarks[which].url)
                        showBookmarks(activity, prefs, onOpen)
                    }
                    .show()
            }
            .setPositiveButton("Close", null)
            .show()
    }

    fun showHistory(activity: AppCompatActivity, prefs: Prefs, onOpen: (String) -> Unit) {
        val history = prefs.getHistory()
        if (history.isEmpty()) {
            AlertDialog.Builder(activity)
                .setMessage("No history")
                .setPositiveButton("OK", null)
                .show()
            return
        }
        val shown = history.take(150)
        val labels = shown.map { it.title.ifBlank { it.url } }.toTypedArray()
        AlertDialog.Builder(activity)
            .setTitle("History")
            .setItems(labels) { _, which -> onOpen(shown[which].url) }
            .setNegativeButton("Clear history") { _, _ -> prefs.clearHistory() }
            .setPositiveButton("Close", null)
            .show()
    }
}
