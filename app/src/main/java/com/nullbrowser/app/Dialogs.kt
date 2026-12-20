package com.nullbrowser.app

import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.webkit.MimeTypeMap
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity

/**
 * Shared bookmark/history/downloads dialogs used by both MainActivity and SettingsActivity.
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

    fun showDownloads(activity: AppCompatActivity, prefs: Prefs) {
        val records = prefs.getDownloads()
        if (records.isEmpty()) {
            AlertDialog.Builder(activity)
                .setTitle("Downloads")
                .setMessage("No downloads yet.\n\nTap a download link on any page and it will appear here.")
                .setPositiveButton("OK", null)
                .show()
            return
        }

        // status + percentage per DownloadManager id
        val info = HashMap<Long, Pair<Int, Int>>()
        val dm = activity.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        try {
            val ids = records.map { it.id }.toLongArray()
            val cursor = dm.query(DownloadManager.Query().setFilterById(*ids))
            cursor.use { c ->
                if (c != null) {
                    val colId = c.getColumnIndex(DownloadManager.COLUMN_ID)
                    val colStatus = c.getColumnIndex(DownloadManager.COLUMN_STATUS)
                    val colDone = c.getColumnIndex(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR)
                    val colTotal = c.getColumnIndex(DownloadManager.COLUMN_TOTAL_SIZE_BYTES)
                    while (c.moveToNext()) {
                        if (colId < 0) continue
                        val id = c.getLong(colId)
                        val status = if (colStatus >= 0) c.getInt(colStatus) else DownloadManager.STATUS_PENDING
                        val done = if (colDone >= 0) c.getLong(colDone) else 0L
                        val total = if (colTotal >= 0) c.getLong(colTotal) else -1L
                        val pct = if (total > 0) ((done * 100) / total).toInt().coerceIn(0, 100) else 0
                        info[id] = status to pct
                    }
                }
            }
        } catch (_: Exception) {
        }

        val labels = records.map { rec ->
            val pair = info[rec.id]
            val pct = pair?.second ?: 0
            val state = when (pair?.first) {
                DownloadManager.STATUS_SUCCESSFUL -> "Done — tap to open"
                DownloadManager.STATUS_RUNNING ->
                    if (pct > 0) "Downloading $pct%" else "Downloading…"
                DownloadManager.STATUS_PAUSED -> "Paused"
                DownloadManager.STATUS_PENDING -> "Queued"
                DownloadManager.STATUS_FAILED -> "Failed"
                else -> "No longer in download manager"
            }
            "${rec.filename}\n$state"
        }.toTypedArray()

        AlertDialog.Builder(activity)
            .setTitle("Downloads")
            .setItems(labels) { _, which ->
                val rec = records[which]
                val pair = info[rec.id]
                when (pair?.first) {
                    DownloadManager.STATUS_SUCCESSFUL -> openDownloaded(activity, dm, rec)
                    DownloadManager.STATUS_RUNNING,
                    DownloadManager.STATUS_PAUSED,
                    DownloadManager.STATUS_PENDING ->
                        Toast.makeText(activity, "Still downloading…", Toast.LENGTH_SHORT).show()
                    else -> Toast.makeText(
                        activity,
                        "File is no longer available — saved in Downloads folder: ${rec.filename}",
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
            .setNegativeButton("Clear list") { _, _ ->
                prefs.clearDownloads()
                Toast.makeText(activity, "Download list cleared (files kept)", Toast.LENGTH_SHORT).show()
            }
            .setPositiveButton("Close", null)
            .show()
    }

    private fun openDownloaded(activity: AppCompatActivity, dm: DownloadManager, rec: DownloadRecord) {
        try {
            val uri = dm.getUriForDownloadedFile(rec.id)
            if (uri == null) {
                Toast.makeText(activity, "Saved in Downloads folder: ${rec.filename}", Toast.LENGTH_LONG).show()
                return
            }
            val ext = rec.filename.substringAfterLast('.', "").lowercase()
            val mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "*/*"
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, mime)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            activity.startActivity(intent)
        } catch (_: Exception) {
            Toast.makeText(activity, "Saved in Downloads folder: ${rec.filename}", Toast.LENGTH_LONG).show()
        }
    }
}
