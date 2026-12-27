package com.nullbrowser.app

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.EditText
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import java.io.File

class SettingsActivity : AppCompatActivity() {

    private lateinit var prefs: Prefs

    private val pickBackground = registerForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) saveBackground(uri)
    }

    private val pickWallpaper = registerForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) saveWallpaper(uri)
    }

    private val pickVpnConfig = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) importVpnConfig(uri)
    }

    private val vpnConsent = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == RESULT_OK) startVpn() else toast("VPN permission denied")
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_settings)
        prefs = Prefs(this)

        findViewById<ImageButton>(R.id.settingsBack).setOnClickListener { finish() }

        onRow(R.id.rowAccent) { pickAccent() }
        onRow(R.id.rowDark) { prefs.forceDark = !prefs.forceDark; refresh() }
        onRow(R.id.rowBarPosition) { pickBarPosition() }
        onRow(R.id.rowBackground) { pickBackgroundDialog() }
        onRow(R.id.rowWallpaper) { pickWallpaperDialog() }
        onRow(R.id.rowShortcuts) { editShortcuts() }
        onRow(R.id.rowSearchEngine) { pickSearchEngine() }
        onRow(R.id.rowShield) { prefs.shieldEnabled = !prefs.shieldEnabled; refresh() }
        onRow(R.id.rowPopups) { prefs.blockPopups = !prefs.blockPopups; refresh() }
        onRow(R.id.rowClearData) { confirmClearData() }
        onRow(R.id.rowVpn) { showVpnDialog() }
        onRow(R.id.rowTor) { toggleTor() }
        onRow(R.id.rowDesktop) { prefs.desktopMode = !prefs.desktopMode; refresh() }
        onRow(R.id.rowChromeCompat) {
            prefs.chromeCompatEnabled = !prefs.chromeCompatEnabled
            refresh()
            toast(
                if (prefs.chromeCompatEnabled) "Chrome compatibility on: govt/payment sites should work"
                else "Chrome compatibility off"
            )
        }
        onRow(R.id.rowBookmarks) { BrowserDialogs.showBookmarks(this, prefs) { openUrl(it) } }
        onRow(R.id.rowHistory) { BrowserDialogs.showHistory(this, prefs) { openUrl(it) } }
        onRow(R.id.rowDownloads) { BrowserDialogs.showDownloads(this, prefs) }
        onRow(R.id.rowPasswords) { showPasswords() }

        refresh()
    }

    private fun onRow(id: Int, action: () -> Unit) {
        findViewById<View>(id).setOnClickListener { action() }
    }

    private fun setValue(id: Int, text: String) {
        findViewById<TextView>(id).text = text
    }

    private fun refresh() {
        setValue(R.id.valueAccent, Accent.nameOf(prefs.accentHex))
        setValue(R.id.valueDark, onOff(prefs.forceDark))
        setValue(R.id.valueBarPosition, if (prefs.searchBarAtBottom) "Bottom" else "Top")
        setValue(R.id.valueBackground, if (prefs.newTabBackground.isEmpty()) "Default" else "Custom image")
        setValue(R.id.valueWallpaper, if (prefs.wallpaperPath.isEmpty()) "Default" else "Custom image")
        setValue(R.id.valueShortcuts, "${prefs.getShortcuts().size} shortcuts")
        setValue(R.id.valueSearchEngine, SearchEngines.nameOf(prefs.searchEngineId))
        setValue(R.id.valueShield, onOff(prefs.shieldEnabled))
        setValue(R.id.valuePopups, onOff(prefs.blockPopups))
        setValue(R.id.valueDesktop, onOff(prefs.desktopMode))
        setValue(R.id.valueChromeCompat, onOff(prefs.chromeCompatEnabled))
        setValue(R.id.valueVpn, vpnStatusText())
        setValue(R.id.valueTor, onOff(prefs.torEnabled))
        val pwCount = prefs.getSavedPasswords().size
        setValue(R.id.valuePasswords, if (pwCount == 0) "None" else "$pwCount saved")
        val dlCount = prefs.getDownloads().size
        setValue(R.id.valueDownloads, if (dlCount == 0) "None" else "$dlCount")
        setValue(R.id.valueVersion, "1.4.0 (Final Beta)")
    }

    private fun onOff(value: Boolean) = if (value) "ON" else "OFF"

    private fun toast(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_LONG).show()
    }

    private fun openUrl(url: String) {
        val intent = Intent(this, MainActivity::class.java).apply {
            action = Intent.ACTION_VIEW
            data = Uri.parse(url)
        }
        startActivity(intent)
    }

    // ---------- Appearance ----------

    private fun pickAccent() {
        val palette = Accent.PALETTE
        val names = palette.map { it.first }.toTypedArray()
        val current = palette.indexOfFirst { it.second.equals(prefs.accentHex, ignoreCase = true) }
        AlertDialog.Builder(this)
            .setTitle("Accent color")
            .setSingleChoiceItems(names, current) { dialog, which ->
                prefs.accentHex = palette[which].second
                refresh()
                dialog.dismiss()
            }
            .show()
    }

    private fun pickBarPosition() {
        val options = arrayOf("Bottom (one-handed)", "Top (Chrome style)")
        AlertDialog.Builder(this)
            .setTitle("Address bar position")
            .setSingleChoiceItems(options, if (prefs.searchBarAtBottom) 0 else 1) { dialog, which ->
                prefs.searchBarAtBottom = which == 0
                refresh()
                dialog.dismiss()
            }
            .show()
    }

    private fun pickBackgroundDialog() {
        AlertDialog.Builder(this)
            .setTitle("New tab background")
            .setItems(arrayOf("Pick image from gallery", "Remove custom image")) { _, which ->
                when (which) {
                    0 -> pickBackground.launch("image/*")
                    1 -> {
                        prefs.newTabBackground = ""
                        runCatching { File(filesDir, "nt_background.jpg").delete() }
                        refresh()
                    }
                }
            }
            .show()
    }

    private fun saveBackground(uri: Uri) {
        if (saveImageFile(uri, "nt_background.jpg")) {
            prefs.newTabBackground = File(filesDir, "nt_background.jpg").absolutePath
            refresh()
            Toast.makeText(this, "Background saved", Toast.LENGTH_SHORT).show()
        }
    }

    private fun saveWallpaper(uri: Uri) {
        if (saveImageFile(uri, "nt_wallpaper.jpg")) {
            prefs.wallpaperPath = File(filesDir, "nt_wallpaper.jpg").absolutePath
            refresh()
            Toast.makeText(this, "Wallpaper saved", Toast.LENGTH_SHORT).show()
        }
    }

    /**
     * Decode an image Uri and downscale it to a file in filesDir.
     * Returns false (with a toast) if the image can't be loaded.
     */
    private fun saveImageFile(uri: Uri, fileName: String): Boolean {
        return try {
            val bytes = contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return false

            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return false
            var sample = 1
            val maxDim = maxOf(bounds.outWidth, bounds.outHeight)
            while (maxDim / sample > 1400) sample *= 2

            val options = BitmapFactory.Options().apply { inSampleSize = sample }
            var bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options) ?: return false
            val scale = 1400f / maxOf(bitmap.width, bitmap.height)
            if (scale < 1f) {
                bitmap = Bitmap.createScaledBitmap(
                    bitmap,
                    (bitmap.width * scale).toInt().coerceAtLeast(1),
                    (bitmap.height * scale).toInt().coerceAtLeast(1),
                    true
                )
            }
            val file = File(filesDir, fileName)
            file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 82, it) }
            true
        } catch (e: Exception) {
            Toast.makeText(this, "Could not load image", Toast.LENGTH_SHORT).show()
            false
        }
    }

    private fun pickWallpaperDialog() {
        AlertDialog.Builder(this)
            .setTitle("Wallpaper")
            .setItems(arrayOf("Pick image from gallery", "Remove")) { _, which ->
                when (which) {
                    0 -> pickWallpaper.launch("image/*")
                    1 -> {
                        prefs.wallpaperPath = ""
                        runCatching { File(filesDir, "nt_wallpaper.jpg").delete() }
                        refresh()
                    }
                }
            }
            .show()
    }

    // ---------- Home shortcuts ----------

    private fun editShortcuts() {
        val shortcuts = prefs.getShortcuts()
        val labels = shortcuts.map { "${it.title}\n${it.url}" }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle("Home shortcuts")
            .setItems(labels) { _, which -> shortcutOptions(which) }
            .setPositiveButton("Add") { _, _ -> promptShortcut(null) }
            .setNegativeButton("Close", null)
            .show()
    }

    private fun shortcutOptions(index: Int) {
        val list = prefs.getShortcuts()
        val shortcut = list.getOrNull(index) ?: return
        AlertDialog.Builder(this)
            .setTitle(shortcut.title)
            .setItems(arrayOf("Edit", "Delete")) { _, which ->
                when (which) {
                    0 -> promptShortcut(index)
                    1 -> {
                        list.removeAt(index)
                        prefs.saveShortcuts(list)
                        refresh()
                        editShortcuts()
                    }
                }
            }
            .show()
    }

    private fun promptShortcut(index: Int?) {
        val list = prefs.getShortcuts()
        val existing = index?.let { list.getOrNull(it) }
        val density = resources.displayMetrics.density
        fun dp(value: Int) = (value * density).toInt()

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(8), dp(24), 0)
        }
        val titleInput = EditText(this).apply {
            hint = "Name"
            setText(existing?.title ?: "")
        }
        val urlInput = EditText(this).apply {
            hint = "https://example.com"
            setText(existing?.url ?: "")
        }
        container.addView(titleInput)
        container.addView(urlInput)

        AlertDialog.Builder(this)
            .setTitle(if (existing == null) "Add shortcut" else "Edit shortcut")
            .setView(container)
            .setPositiveButton("Save") { _, _ ->
                val title = titleInput.text.toString().trim()
                var url = urlInput.text.toString().trim()
                if (title.isEmpty() || url.isEmpty()) return@setPositiveButton
                if (!url.startsWith("http://") && !url.startsWith("https://")) url = "https://$url"
                val shortcut = Shortcut(title, url)
                if (index != null && index < list.size) list[index] = shortcut else list.add(shortcut)
                prefs.saveShortcuts(list)
                refresh()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    // ---------- Search ----------

    private fun pickSearchEngine() {
        val engines = SearchEngines.ALL
        val names = engines.map { it.name }.toTypedArray()
        val current = engines.indexOfFirst { it.id == prefs.searchEngineId }
        AlertDialog.Builder(this)
            .setTitle("Search engine")
            .setSingleChoiceItems(names, current) { dialog, which ->
                prefs.searchEngineId = engines[which].id
                refresh()
                dialog.dismiss()
            }
            .show()
    }

    // ---------- Network ----------

    private fun vpnStatusText(): String = when {
        !VpnManager.hasConfig(this) -> "No config"
        VpnManager.isUp(this) -> "Connected"
        else -> "Ready"
    }

    private fun showVpnDialog() {
        val hasConfig = VpnManager.hasConfig(this)
        val up = VpnManager.isUp(this)
        val labels = buildList {
            add("Import WireGuard .conf file")
            if (hasConfig) {
                add(if (up) "Disconnect" else "Connect")
                add("Show config info")
                add("Remove config")
            }
            add("What is this?")
        }.toTypedArray()

        AlertDialog.Builder(this)
            .setTitle("VPN")
            .setItems(labels) { _, which ->
                val choice = labels[which]
                when {
                    choice.startsWith("Import") -> pickVpnConfig.launch(arrayOf("*/*"))
                    choice == "Connect" -> requestVpnConsent()
                    choice == "Disconnect" -> VpnManager.disconnect(this) { ok, msg ->
                        runOnUiThread {
                            toast(msg)
                            refresh()
                        }
                    }
                    choice == "Show config info" -> AlertDialog.Builder(this)
                        .setTitle("WireGuard config")
                        .setMessage(VpnManager.configPreview(this))
                        .setPositiveButton("OK", null)
                        .show()
                    choice == "Remove config" -> {
                        if (VpnManager.isUp(this)) {
                            VpnManager.disconnect(this) { _, _ ->
                                runOnUiThread {
                                    VpnManager.deleteConfig(this)
                                    refresh()
                                    toast("Config removed")
                                }
                            }
                        } else {
                            VpnManager.deleteConfig(this)
                            refresh()
                            toast("Config removed")
                        }
                    }
                    else -> AlertDialog.Builder(this)
                        .setTitle("VPN")
                        .setMessage(
                            "Null has no VPN servers of its own. This screen runs a standard " +
                                "WireGuard tunnel from a config file you import once.\n\n" +
                                "Free, honest option: Proton VPN's free plan (unlimited, no ads, " +
                                "no logs) explicitly allows third-party WireGuard clients.\n\n" +
                                "1. Create a free account at account.protonvpn.com\n" +
                                "2. Downloads → WireGuard configuration → Create\n" +
                                "3. Import the .conf file here\n\n" +
                                "Your keys stay on this device. Nothing is sent to Null."
                        )
                        .setPositiveButton("OK", null)
                        .show()
                }
            }
            .show()
    }

    private fun requestVpnConsent() {
        val intent = VpnManager.consentIntent(this)
        if (intent != null) vpnConsent.launch(intent) else startVpn()
    }

    private fun startVpn() {
        VpnManager.connect(this) { ok, msg ->
            runOnUiThread {
                toast(msg)
                refresh()
            }
        }
    }

    private fun importVpnConfig(uri: Uri) {
        val error = VpnManager.importConfig(this, uri)
        if (error == null) {
            toast("Config imported")
            refresh()
        } else {
            toast(error)
        }
    }

    private fun toggleTor() {
        if (prefs.torEnabled) {
            prefs.torEnabled = false
            refresh()
            toast("Tor routing off")
            return
        }
        val installed = try {
            packageManager.getPackageInfo("org.torproject.android", 0)
            true
        } catch (_: Exception) {
            false
        }
        if (!installed) {
            AlertDialog.Builder(this)
                .setTitle("Orbot required")
                .setMessage(
                    "Tor routing uses Orbot, the free open-source Tor app. Install it from " +
                        "F-Droid or the Play Store, start it, then enable this again.\n\n" +
                        "Tor is slower than a normal connection but needs no account and no server."
                )
                .setPositiveButton("OK", null)
                .show()
            return
        }
        prefs.torEnabled = true
        refresh()
        toast("Tor routing on — make sure Orbot is running")
    }

    // ---------- Saved passwords ----------

    private fun showPasswords() {
        val list = prefs.getSavedPasswords()
        val builder = AlertDialog.Builder(this)
            .setTitle("Saved passwords")
            .setPositiveButton("Add") { _, _ -> promptAddPassword() }
            .setNegativeButton("Close", null)
        if (list.isEmpty()) {
            builder.setMessage(
                "No saved passwords yet.\n\n" +
                    "When you sign in on a website, Null can offer to save the password here. " +
                    "You can also add one manually.\n\n" +
                    "Passwords are encrypted with a key kept in this phone's Android Keystore. " +
                    "They are not synced anywhere."
            )
        } else {
            val labels = list.map {
                "${it.site}\n${it.username.ifBlank { "(no username)" }}"
            }.toTypedArray()
            builder.setItems(labels) { _, which -> showPasswordOptions(list[which]) }
        }
        builder.show()
    }

    private fun showPasswordOptions(entry: SavedPassword) {
        AlertDialog.Builder(this)
            .setTitle(entry.site)
            .setMessage("Username: " + (if (entry.username.isBlank()) "(none)" else entry.username) + "\nPassword: " + "•".repeat(entry.password.length.coerceIn(1, 12)))
            .setPositiveButton("Copy password") { _, _ -> copyText("password", entry.password) }
            .setNeutralButton("Copy user") { _, _ ->
                if (entry.username.isBlank()) toast("No username saved")
                else copyText("username", entry.username)
            }
            .setNegativeButton("Delete") { _, _ ->
                prefs.removePassword(entry.site, entry.username)
                refresh()
                toast("Password deleted")
            }
            .show()
    }

    private fun promptAddPassword() {
        val dialogView = layoutInflater.inflate(R.layout.dialog_add_password, null)
        val siteInput = dialogView.findViewById<EditText>(R.id.pwSite)
        val userInput = dialogView.findViewById<EditText>(R.id.pwUser)
        val passInput = dialogView.findViewById<EditText>(R.id.pwPass)
        AlertDialog.Builder(this)
            .setTitle("Add password")
            .setView(dialogView)
            .setPositiveButton("Save") { _, _ ->
                val site = PasswordTools.normalizeSite(siteInput.text.toString())
                val user = userInput.text.toString().trim()
                val pass = passInput.text.toString()
                if (site.isBlank() || pass.isEmpty()) {
                    toast("Website and password are required")
                    return@setPositiveButton
                }
                val ok = prefs.savePassword(SavedPassword(site, user, pass))
                refresh()
                toast(if (ok) "Password saved" else "Could not save password")
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun copyText(label: String, value: String) {
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText(label, value))
        toast("Copied $label")
    }

    // ---------- Data ----------

    private fun confirmClearData() {
        AlertDialog.Builder(this)
            .setTitle("Clear all browsing data?")
            .setMessage("Cache, cookies, history, form data and open tabs will be wiped. Bookmarks are kept.")
            .setPositiveButton("Clear") { _, _ ->
                val intent = Intent(this, MainActivity::class.java).apply {
                    putExtra(MainActivity.EXTRA_NUKE, true)
                }
                startActivity(intent)
            }
            .setNegativeButton("Cancel", null)
            .show()
    }
}
