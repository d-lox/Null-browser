package com.nullbrowser.app

import android.annotation.SuppressLint
import android.app.DownloadManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.webkit.CookieManager
import android.webkit.DownloadListener
import android.webkit.MimeTypeMap
import android.webkit.URLUtil
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewFeature
import java.io.ByteArrayInputStream

class MainActivity : AppCompatActivity() {

    private lateinit var prefs: Prefs
    private lateinit var blocker: Blocker

    private lateinit var rootContainer: FrameLayout
    private lateinit var webViewContainer: FrameLayout
    private lateinit var swipeRefresh: SwipeRefreshLayout
    private lateinit var progressBar: ProgressBar
    private lateinit var urlInput: EditText
    private lateinit var urlSecurityIcon: ImageView
    private lateinit var btnBack: ImageButton
    private lateinit var btnForward: ImageButton
    private lateinit var btnShield: ImageButton
    private lateinit var btnHome: ImageButton
    private lateinit var btnMenu: ImageButton
    private lateinit var btnGo: ImageButton
    private lateinit var btnTabs: TextView
    private lateinit var bottomBar: LinearLayout
    private lateinit var fullscreenContainer: FrameLayout

    private val tabs = mutableListOf<Tab>()
    private var activeTabIndex = -1

    // File upload
    private var filePathCallback: ValueCallback<Array<Uri>>? = null
    private val fileChooserLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val callback = filePathCallback ?: return@registerForActivityResult
        val data = result.data
        val uris = WebChromeClient.FileChooserParams.parseResult(result.resultCode, data)
        callback.onReceiveValue(uris)
        filePathCallback = null
    }

    // Fullscreen video
    private var customView: View? = null
    private var customViewCallback: WebChromeClient.CustomViewCallback? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        prefs = Prefs(this)
        blocker = Blocker(this)

        bindViews()
        setupUi()
        setupBackHandler()

        val startUrl = intent?.dataString ?: Prefs.HOME_URL
        openNewTab(startUrl)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        val url = intent.dataString
        if (!url.isNullOrBlank()) {
            loadUrlInActiveTab(url)
        }
    }

    private fun bindViews() {
        rootContainer = findViewById(R.id.rootContainer)
        webViewContainer = findViewById(R.id.webViewContainer)
        swipeRefresh = findViewById(R.id.swipeRefresh)
        progressBar = findViewById(R.id.progressBar)
        urlInput = findViewById(R.id.urlInput)
        urlSecurityIcon = findViewById(R.id.urlSecurityIcon)
        btnBack = findViewById(R.id.btnBack)
        btnForward = findViewById(R.id.btnForward)
        btnShield = findViewById(R.id.btnShield)
        btnHome = findViewById(R.id.btnHome)
        btnMenu = findViewById(R.id.btnMenu)
        btnGo = findViewById(R.id.btnGo)
        btnTabs = findViewById(R.id.btnTabs)
        bottomBar = findViewById(R.id.bottomBar)
        fullscreenContainer = findViewById(R.id.fullscreenContainer)
    }

    private fun setupUi() {
        swipeRefresh.setOnRefreshListener {
            currentWebView()?.reload() ?: run { swipeRefresh.isRefreshing = false }
        }
        swipeRefresh.setProgressBackgroundColorSchemeColor(
            ContextCompat.getColor(this, R.color.bg_dark_elevated)
        )
        swipeRefresh.setColorSchemeColors(ContextCompat.getColor(this, R.color.accent))
        swipeRefresh.setOnChildScrollUpCallback { _, _ ->
            currentWebView()?.canScrollVertically(-1) == true
        }

        btnBack.setOnClickListener {
            val wv = currentWebView() ?: return@setOnClickListener
            if (wv.canGoBack()) wv.goBack() else showToast("No previous page")
        }
        btnBack.setOnLongClickListener { showHistoryDialog(); true }

        btnForward.setOnClickListener {
            val wv = currentWebView() ?: return@setOnClickListener
            if (wv.canGoForward()) wv.goForward() else showToast("No forward page")
        }

        btnShield.setOnClickListener { toggleShield() }
        btnHome.setOnClickListener { loadUrlInActiveTab(Prefs.HOME_URL) }
        btnMenu.setOnClickListener { showMenu() }
        btnGo.setOnClickListener { submitUrl() }
        btnTabs.setOnClickListener { showTabsDialog() }

        urlInput.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_GO || actionId == EditorInfo.IME_ACTION_DONE) {
                submitUrl()
                true
            } else false
        }
        urlInput.setOnFocusChangeListener { _, hasFocus ->
            if (hasFocus) urlInput.post { urlInput.selectAll() }
        }

        updateShieldIcon()
    }

    private fun setupBackHandler() {
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (customView != null) {
                    hideCustomView()
                    return
                }
                val wv = currentWebView()
                if (wv != null && wv.canGoBack()) {
                    wv.goBack()
                } else if (tabs.size > 1) {
                    closeTab(activeTabIndex)
                } else {
                    isEnabled = false
                    onBackPressedDispatcher.onBackPressed()
                }
            }
        })
    }

    // ---------- Tabs ----------

    private fun openNewTab(url: String = Prefs.HOME_URL, secret: Boolean = false) {
        val webView = createWebView(secret)
        val tab = Tab(webView = webView, title = if (secret) "Secret Tab" else "New Tab", url = url, isSecret = secret)
        tabs.add(tab)
        switchToTab(tabs.lastIndex)
        loadUrlInTab(tab, url)
        updateTabsCount()
        if (secret) showToast("Secret tab opened (no history saved)")
    }

    private fun switchToTab(index: Int) {
        if (index < 0 || index >= tabs.size) return
        val current = currentTab()
        current?.webView?.let { webViewContainer.removeView(it) }

        activeTabIndex = index
        val tab = tabs[index]
        if (tab.webView.parent != null) (tab.webView.parent as ViewGroup).removeView(tab.webView)
        webViewContainer.addView(tab.webView, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        ))
        val display = when {
            tab.url == Prefs.HOME_URL -> ""
            tab.url == "about:blank" -> ""
            tab.url.startsWith("https://blank.local") -> ""
            else -> tab.url
        }
        urlInput.setText(display)
        urlInput.hint = if (tab.isSecret) "Search or type URL (secret)" else getString(R.string.search_hint)
        progressBar.visibility = View.GONE
        swipeRefresh.isRefreshing = false
        updateSecurityIcon(tab.url)
        updateTabsCount()
    }

    private fun closeTab(index: Int) {
        if (index < 0 || index >= tabs.size) return
        val tab = tabs[index]
        if (tabs.size == 1) {
            // Don't leave zero tabs; reset to home
            tab.webView.stopLoading()
            tab.webView.loadUrl("about:blank")
            tab.url = Prefs.HOME_URL
            tab.title = "New Tab"
            loadUrlInTab(tab, Prefs.HOME_URL)
            urlInput.setText("")
            updateTabsCount()
            return
        }
        val wasActive = index == activeTabIndex
        webViewContainer.removeView(tab.webView)
        destroyWebView(tab.webView)
        tabs.removeAt(index)

        if (wasActive) {
            val newIndex = (index - 1).coerceAtLeast(0)
            activeTabIndex = -1
            switchToTab(newIndex)
        } else if (index < activeTabIndex) {
            activeTabIndex -= 1
        }
        updateTabsCount()
    }

    private fun currentTab(): Tab? = tabs.getOrNull(activeTabIndex)
    private fun currentWebView(): WebView? = currentTab()?.webView

    private fun updateTabsCount() {
        btnTabs.text = tabs.size.coerceAtMost(99).toString()
    }

    // ---------- WebView setup ----------

    @SuppressLint("SetJavaScriptEnabled")
    private fun createWebView(secret: Boolean = false): WebView {
        val wv = WebView(this)
        wv.layoutParams = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        )
        wv.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = !secret
            loadsImagesAutomatically = true
            useWideViewPort = true
            loadWithOverviewMode = true
            setSupportZoom(true)
            builtInZoomControls = true
            displayZoomControls = false
            mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
            mediaPlaybackRequiresUserGesture = false
            allowFileAccess = true
            allowContentAccess = true
            setSupportMultipleWindows(false)
            javaScriptCanOpenWindowsAutomatically = false
            saveFormData = !secret
            userAgentString = buildUserAgent(userAgentString)
        }

        applyForceDark(wv)

        val cm = CookieManager.getInstance()
        cm.setAcceptCookie(true)
        cm.setAcceptThirdPartyCookies(wv, false)

        wv.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                val uri = request.url
                val scheme = uri.scheme?.lowercase() ?: return false
                if (scheme == "http" || scheme == "https") return false
                // Handle external schemes (tel:, mailto:, upi:, intent:, etc.)
                return handleExternalUri(uri)
            }

            override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
                val url = request.url?.toString() ?: return null
                if (prefs.shieldEnabled && blocker.shouldBlock(url)) {
                    return emptyResponse()
                }
                return super.shouldInterceptRequest(view, request)
            }

            override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
                super.onPageStarted(view, url, favicon)
                val tab = findTabForWebView(view) ?: return
                tab.url = url ?: tab.url
                if (tab === currentTab()) {
                    if (!urlInput.hasFocus()) {
                        urlInput.setText(if (isInternalUrl(url)) "" else url)
                    }
                    progressBar.visibility = View.VISIBLE
                    updateSecurityIcon(url)
                }
            }

            override fun onPageFinished(view: WebView, url: String?) {
                super.onPageFinished(view, url)
                val tab = findTabForWebView(view) ?: return
                tab.url = url ?: tab.url
                tab.title = view.title?.takeIf { it.isNotBlank() } ?: url ?: "New Tab"
                if (tab === currentTab()) {
                    progressBar.visibility = View.GONE
                    swipeRefresh.isRefreshing = false
                    if (!urlInput.hasFocus()) {
                        val display = when {
                            url == null -> ""
                            url == Prefs.HOME_URL -> ""
                            url == "about:blank" -> ""
                            url.startsWith("https://blank.local") -> ""
                            else -> url
                        }
                        urlInput.setText(display)
                    }
                    updateSecurityIcon(url)
                    btnBack.isEnabled = view.canGoBack()
                    btnForward.isEnabled = view.canGoForward()
                }
                // Save history (skip internal pages and secret tabs)
                val finalUrl = url ?: return
                if (!tab.isSecret && !isInternalUrl(finalUrl) && (finalUrl.startsWith("http://") || finalUrl.startsWith("https://"))) {
                    prefs.addHistory(HistoryEntry(tab.title, finalUrl, System.currentTimeMillis()))
                    prefs.lastUrl = finalUrl
                }
                // Secret tabs: never persist lastUrl/history.
            }

            override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                super.onReceivedError(view, request, error)
                if (!request.isForMainFrame) return
                val desc = error.description?.toString() ?: "Unknown error"
                val failingUrl = request.url?.toString() ?: ""
                val html = errorPage(desc, failingUrl)
                view.loadDataWithBaseURL(null, html, "text/html", "UTF-8", null)
            }

            override fun onReceivedSslError(view: WebView, handler: android.webkit.SslErrorHandler, error: android.net.http.SslError) {
                // Never silently proceed. Show a warning page and cancel the request.
                handler.cancel()
                val url = error.url ?: ""
                val reason = when (error.primaryError) {
                    android.net.http.SslError.SSL_EXPIRED -> "Certificate expired"
                    android.net.http.SslError.SSL_IDMISMATCH -> "Certificate hostname mismatch"
                    android.net.http.SslError.SSL_NOTYETVALID -> "Certificate not yet valid"
                    android.net.http.SslError.SSL_UNTRUSTED -> "Certificate authority not trusted"
                    android.net.http.SslError.SSL_DATE_INVALID -> "Certificate date invalid"
                    android.net.http.SslError.SSL_INVALID -> "Certificate invalid"
                    else -> "SSL error"
                }
                val html = errorPage("Secure connection failed: $reason", url)
                view.loadDataWithBaseURL(null, html, "text/html", "UTF-8", null)
            }
        }

        wv.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView, newProgress: Int) {
                val tab = findTabForWebView(view) ?: return
                if (tab !== currentTab()) return
                progressBar.progress = newProgress
                progressBar.visibility = if (newProgress in 1..99) View.VISIBLE else View.GONE
                if (newProgress >= 100) swipeRefresh.isRefreshing = false
            }

            override fun onReceivedTitle(view: WebView, title: String?) {
                val tab = findTabForWebView(view) ?: return
                tab.title = title?.takeIf { it.isNotBlank() } ?: tab.title
            }

            override fun onShowFileChooser(
                webView: WebView,
                callback: ValueCallback<Array<Uri>>,
                fileChooserParams: WebChromeClient.FileChooserParams
            ): Boolean {
                filePathCallback?.onReceiveValue(null)
                filePathCallback = callback
                return try {
                    val intent = fileChooserParams.createIntent()
                    fileChooserLauncher.launch(intent)
                    true
                } catch (e: Exception) {
                    filePathCallback = null
                    showToast("Cannot open file picker")
                    false
                }
            }

            override fun onShowCustomView(view: View?, callback: WebChromeClient.CustomViewCallback?) {
                if (view == null) return
                if (customView != null) {
                    callback?.onCustomViewHidden()
                    return
                }
                customView = view
                customViewCallback = callback
                fullscreenContainer.visibility = View.VISIBLE
                fullscreenContainer.addView(view, FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
                ))
                bottomBar.visibility = View.GONE
                swipeRefresh.visibility = View.GONE
            }

            override fun onHideCustomView() {
                hideCustomView()
            }
        }

        wv.setDownloadListener(DownloadListener { url, userAgent, contentDisposition, mimeType, _ ->
            handleDownload(url, userAgent, contentDisposition, mimeType)
        })

        return wv
    }

    private fun destroyWebView(wv: WebView) {
        try {
            wv.stopLoading()
            wv.loadUrl("about:blank")
            wv.webChromeClient = null
            wv.clearHistory()
            wv.removeAllViews()
            wv.destroy()
        } catch (_: Exception) { }
    }

    private fun findTabForWebView(view: WebView): Tab? = tabs.find { it.webView === view }

    private fun isInternalUrl(url: String?): Boolean {
        if (url == null) return true
        return url == Prefs.HOME_URL || url == "about:blank" || url.startsWith("https://blank.local")
    }

    private fun buildUserAgent(existing: String): String {
        // Remove the "wv" token marker lightly by keeping default UA but trimming "Version/x.x" oddities isn't necessary.
        // Keep default UA for compatibility; just ensure it doesn't scream "wv" in some builds.
        return existing.replace("; wv", "")
    }

    private fun applyForceDark(wv: WebView) {
        // Prefer algorithmic darkening on newer WebView versions; fall back to force dark.
        if (WebViewFeature.isFeatureSupported(WebViewFeature.ALGORITHMIC_DARKENING)) {
            try {
                WebSettingsCompat.setAlgorithmicDarkeningAllowed(wv.settings, prefs.forceDark)
            } catch (_: Throwable) {
                // Fall back below
                applyLegacyForceDark(wv)
            }
        } else {
            applyLegacyForceDark(wv)
        }
    }

    @Suppress("DEPRECATION")
    private fun applyLegacyForceDark(wv: WebView) {
        if (WebViewFeature.isFeatureSupported(WebViewFeature.FORCE_DARK)) {
            WebSettingsCompat.setForceDark(
                wv.settings,
                if (prefs.forceDark) WebSettingsCompat.FORCE_DARK_ON else WebSettingsCompat.FORCE_DARK_OFF
            )
        }
        if (WebViewFeature.isFeatureSupported(WebViewFeature.FORCE_DARK_STRATEGY)) {
            WebSettingsCompat.setForceDarkStrategy(
                wv.settings,
                WebSettingsCompat.DARK_STRATEGY_PREFER_WEB_THEME_OVER_USER_AGENT_DARKENING
            )
        }
    }

    // ---------- Navigation ----------

    private fun submitUrl() {
        val input = urlInput.text.toString().trim()
        if (input.isEmpty()) return
        val url = normalizeInput(input)
        loadUrlInActiveTab(url)
        hideKeyboard()
    }

    private fun normalizeInput(input: String): String {
        // If it looks like a URL, use it; otherwise search.
        val lower = input.lowercase()
        val hasScheme = lower.startsWith("http://") || lower.startsWith("https://")
        val looksLikeUrl = hasScheme || (input.contains(".") && !input.contains(" "))
        return when {
            hasScheme -> input
            looksLikeUrl -> "https://$input"
            else -> "https://duckduckgo.com/?q=" + Uri.encode(input)
        }
    }

    private fun loadUrlInActiveTab(url: String) {
        val tab = currentTab() ?: run { openNewTab(url); return }
        loadUrlInTab(tab, url)
    }

    private fun loadUrlInTab(tab: Tab, url: String) {
        if (url == Prefs.HOME_URL || url == "about:blank" || url.isBlank()) {
            tab.url = Prefs.HOME_URL
            tab.title = "New Tab"
            tab.webView.loadDataWithBaseURL(
                "https://blank.local/",
                NewTabPage.html(prefs.forceDark),
                "text/html",
                "UTF-8",
                null
            )
            urlInput.setText("")
            updateSecurityIcon(null)
            return
        }
        tab.url = url
        tab.webView.loadUrl(url)
    }

    private fun handleExternalUri(uri: Uri): Boolean {
        val scheme = uri.scheme?.lowercase() ?: return false
        // Block javascript/data/file from being launched externally in weird ways
        if (scheme == "javascript" || scheme == "data" || scheme == "file") return true

        return try {
            val intent = Intent(Intent.ACTION_VIEW, uri)
            intent.addCategory(Intent.CATEGORY_BROWSABLE)
            // For intent:// scheme, parse properly
            if (scheme == "intent") {
                val parsed = Intent.parseUri(uri.toString(), Intent.URI_INTENT_SCHEME)
                parsed.addCategory(Intent.CATEGORY_BROWSABLE)
                startActivity(parsed)
                return true
            }
            startActivity(intent)
            true
        } catch (_: ActivityNotFoundException) {
            showToast("No app found to open this link")
            true
        } catch (_: Exception) {
            showToast("Could not open link")
            true
        }
    }

    private fun handleDownload(url: String, userAgent: String, contentDisposition: String?, mimeType: String?) {
        try {
            val request = DownloadManager.Request(Uri.parse(url))
            val filename = URLUtil.guessFileName(url, contentDisposition, mimeType)
            val cookies = CookieManager.getInstance().getCookie(url)
            request.addRequestHeader("User-Agent", userAgent)
            if (!cookies.isNullOrBlank()) request.addRequestHeader("Cookie", cookies)
            request.setMimeType(mimeType ?: guessMimeType(filename))
            request.setTitle(filename)
            request.setDescription("Downloading in Null")
            request.setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            request.setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, filename)
            val dm = getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
            dm.enqueue(request)
            showToast("Downloading: $filename")
        } catch (e: Exception) {
            showToast("Download failed: ${e.message ?: "unknown error"}")
        }
    }

    private fun guessMimeType(filename: String): String {
        val ext = filename.substringAfterLast('.', "").lowercase()
        return MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "application/octet-stream"
    }

    private fun emptyResponse(): WebResourceResponse {
        return WebResourceResponse(
            "text/plain",
            "UTF-8",
            200,
            "OK",
            mapOf("Access-Control-Allow-Origin" to "*"),
            ByteArrayInputStream(ByteArray(0))
        )
    }

    private fun errorPage(message: String, url: String): String {
        val safeMsg = escapeHtml(message)
        val safeUrl = escapeHtml(url)
        return """
<!DOCTYPE html><html><head>
<meta name="viewport" content="width=device-width, initial-scale=1.0">
<meta charset="utf-8">
<style>
body{margin:0;padding:32px;font-family:sans-serif;background:#121212;color:#f2f2f2;}
.card{max-width:560px;margin:10vh auto;background:#1e1e1e;border:1px solid #333;border-radius:12px;padding:24px;}
h2{margin:0 0 12px 0;font-size:20px;color:#e57373;}
p{color:#bbb;line-height:1.5;word-wrap:break-word;}
.url{font-size:12px;color:#888;margin-top:12px;word-break:break-all;}
.hint{margin-top:18px;font-size:13px;color:#999;}
</style></head>
<body><div class="card">
<h2>Page couldn't load</h2>
<p>$safeMsg</p>
<div class="url">$safeUrl</div>
<div class="hint">Check the address, your connection, or try again.</div>
</div></body></html>
""".trimIndent()
    }

    private fun escapeHtml(s: String): String {
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
            .replace("\"", "&quot;").replace("'", "&#39;")
    }

    // ---------- Shield / Dark / Menu ----------

    private fun toggleShield() {
        prefs.shieldEnabled = !prefs.shieldEnabled
        updateShieldIcon()
        showToast(if (prefs.shieldEnabled) "Shield ON (ads/trackers blocked)" else "Shield OFF for this session")
        // Reload to apply change to current page resources
        currentWebView()?.reload()
    }

    private fun updateShieldIcon() {
        val color = if (prefs.shieldEnabled) R.color.shield_on else R.color.shield_off
        btnShield.setColorFilter(ContextCompat.getColor(this, color))
        btnShield.alpha = if (prefs.shieldEnabled) 1.0f else 0.6f
    }

    private fun toggleForceDark() {
        prefs.forceDark = !prefs.forceDark
        tabs.forEach { applyForceDark(it.webView) }
        showToast(if (prefs.forceDark) "Force dark mode ON" else "Force dark mode OFF")
        // Reload web tabs; refresh internal new-tab page to match theme.
        val tab = currentTab()
        if (tab != null && (tab.url == Prefs.HOME_URL || tab.url == "about:blank" || tab.url.startsWith("https://blank.local"))) {
            loadUrlInTab(tab, Prefs.HOME_URL)
        } else {
            currentWebView()?.reload()
        }
    }

    private fun showMenu() {
        val darkLabel = if (prefs.forceDark) "Force dark mode: ON" else "Force dark mode: OFF"
        val shieldLabel = if (prefs.shieldEnabled) "Shield: ON" else "Shield: OFF"
        val desktopLabel = if (isDesktopMode()) "Desktop site: ON" else "Desktop site: OFF"
        val items = arrayOf(
            "New tab",
            "New secret tab",
            "Close secret tabs",
            "Add bookmark",
            "Bookmarks",
            "History",
            "Share page",
            "Reader mode",
            "Find in page",
            desktopLabel,
            darkLabel,
            shieldLabel,
            "NUKE: clear all data"
        )
        AlertDialog.Builder(this)
            .setTitle("Null")
            .setItems(items) { _, which ->
                when (which) {
                    0 -> openNewTab(secret = false)
                    1 -> openNewTab(secret = true)
                    2 -> closeSecretTabs()
                    3 -> addBookmarkForCurrent()
                    4 -> showBookmarksDialog()
                    5 -> showHistoryDialog()
                    6 -> shareCurrentPage()
                    7 -> enableReaderMode()
                    8 -> showFindInPage()
                    9 -> toggleDesktopMode()
                    10 -> toggleForceDark()
                    11 -> toggleShield()
                    12 -> confirmNuke()
                }
            }
            .show()
    }

    private fun isDesktopMode(): Boolean {
        val ua = currentWebView()?.settings?.userAgentString ?: return false
        return !ua.contains("Mobile", ignoreCase = true)
    }

    private fun toggleDesktopMode() {
        val wv = currentWebView() ?: return
        val current = wv.settings.userAgentString ?: ""
        val isDesktop = !current.contains("Mobile", ignoreCase = true)
        if (isDesktop) {
            // Restore to mobile-ish default
            wv.settings.userAgentString = buildUserAgent(WebSettings.getDefaultUserAgent(this))
            wv.settings.useWideViewPort = true
            wv.settings.loadWithOverviewMode = true
        } else {
            wv.settings.userAgentString =
                "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"
            wv.settings.useWideViewPort = true
            wv.settings.loadWithOverviewMode = true
        }
        wv.reload()
        showToast(if (!isDesktop) "Desktop site ON" else "Desktop site OFF")
    }

    private fun addBookmarkForCurrent() {
        val tab = currentTab() ?: return
        val url = tab.url
        if (url.isBlank() || url == Prefs.HOME_URL || url == "about:blank") {
            showToast("Nothing to bookmark")
            return
        }
        prefs.addBookmark(Bookmark(tab.title.ifBlank { url }, url))
        showToast("Bookmarked")
    }

    private fun showBookmarksDialog() {
        val bookmarks = prefs.getBookmarks()
        if (bookmarks.isEmpty()) {
            showToast("No bookmarks yet")
            return
        }
        val labels = bookmarks.map { "${it.title}\n${it.url}" }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle("Bookmarks")
            .setItems(labels) { _, which -> loadUrlInActiveTab(bookmarks[which].url) }
            .setNeutralButton("Close", null)
            .setNegativeButton("Delete one") { _, _ ->
                val titles = bookmarks.map { it.title.ifBlank { it.url } }.toTypedArray()
                AlertDialog.Builder(this)
                    .setTitle("Delete bookmark")
                    .setItems(titles) { _, which ->
                        prefs.removeBookmark(bookmarks[which].url)
                        showToast("Bookmark removed")
                    }
                    .show()
            }
            .show()
    }

    private fun showHistoryDialog() {
        val history = prefs.getHistory()
        if (history.isEmpty()) {
            showToast("No history")
            return
        }
        val labels = history.take(100).map { it.title.ifBlank { it.url } }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle("History")
            .setItems(labels) { _, which -> loadUrlInActiveTab(history[which].url) }
            .setNeutralButton("Close", null)
            .setNegativeButton("Clear history") { _, _ ->
                prefs.clearHistory()
                showToast("History cleared")
            }
            .show()
    }

    private fun showTabsDialog() {
        val labels = tabs.mapIndexed { i, tab ->
            val marker = if (i == activeTabIndex) "● " else ""
            val secret = if (tab.isSecret) "[Secret] " else ""
            "$marker$secret${tab.title.ifBlank { tab.url }}"
        }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle("Tabs (${tabs.size})")
            .setItems(labels) { _, which -> switchToTab(which) }
            .setPositiveButton("New tab") { _, _ -> openNewTab(secret = false) }
            .setNegativeButton("Close current") { _, _ -> closeTab(activeTabIndex) }
            .setNeutralButton("Secret tab") { _, _ -> openNewTab(secret = true) }
            .show()
    }

    private fun closeSecretTabs() {
        val hasSecret = tabs.any { it.isSecret }
        if (!hasSecret) {
            showToast("No secret tabs open")
            return
        }
        for (i in tabs.indices.reversed()) {
            if (tabs[i].isSecret) {
                val tab = tabs[i]
                webViewContainer.removeView(tab.webView)
                tab.webView.clearHistory()
                tab.webView.clearCache(true)
                tab.webView.clearFormData()
                destroyWebView(tab.webView)
                tabs.removeAt(i)
            }
        }
        clearSecretTraces()
        if (tabs.isEmpty()) {
            activeTabIndex = -1
            openNewTab(Prefs.HOME_URL, secret = false)
        } else {
            val newIndex = activeTabIndex.coerceIn(0, tabs.lastIndex)
            activeTabIndex = -1
            switchToTab(newIndex)
        }
        updateTabsCount()
        showToast("Secret tabs closed (no trace left)")
    }

    private fun clearSecretTraces() {
        try {
            val cm = CookieManager.getInstance()
            cm.removeAllCookies(null)
            cm.flush()
            WebStorageHelper.clearAll(this)
        } catch (_: Exception) { }
    }

    private fun toggleSecretModeForCurrentTab() { }

    private fun shareCurrentPage() {
        val url = currentTab()?.url.orEmpty()
        if (url.isBlank() || url == Prefs.HOME_URL || url == "about:blank") {
            showToast("Nothing to share")
            return
        }
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, url)
            putExtra(Intent.EXTRA_SUBJECT, currentTab()?.title ?: url)
        }
        startActivity(Intent.createChooser(intent, "Share page"))
    }

    private fun showFindInPage() {
        val input = EditText(this)
        input.hint = "Find in page"
        input.setSingleLine(true)
        AlertDialog.Builder(this)
            .setTitle("Find in page")
            .setView(input)
            .setPositiveButton("Find") { _, _ ->
                val q = input.text.toString().trim()
                if (q.isNotEmpty()) currentWebView()?.findAllAsync(q)
            }
            .setNegativeButton("Clear") { _, _ -> currentWebView()?.clearMatches() }
            .show()
    }

    private fun enableReaderMode() {
        val wv = currentWebView() ?: return
        val js = """
(function() {
  try {
    var selectors = [
      'nav','header','footer','aside','form','iframe','noscript',
      '[role="banner"]','[role="navigation"]','[role="complementary"]',
      '.sidebar','.ad','.ads','.advert','.promo','.popup','.modal',
      '.cookie','.subscribe','.newsletter','.social-share','.comments'
    ];
    selectors.forEach(function(s){
      document.querySelectorAll(s).forEach(function(el){ el.style.display='none'; });
    });
    var candidates = [document.querySelector('article'), document.querySelector('main'),
      document.querySelector('[role="main"]'), document.body];
    var root = null;
    for (var i=0;i<candidates.length;i++){ if(candidates[i]){ root=candidates[i]; break; } }
    if (!root) return 'no';
    var content = root.cloneNode(true);
    document.body.innerHTML = '';
    var wrap = document.createElement('div');
    wrap.style.maxWidth = '760px';
    wrap.style.margin = '0 auto';
    wrap.style.padding = '24px 18px 60px 18px';
    wrap.style.fontSize = '18px';
    wrap.style.lineHeight = '1.7';
    wrap.style.color = '#f2f2f2';
    wrap.style.background = '#121212';
    wrap.style.fontFamily = 'Georgia, serif';
    document.documentElement.style.background = '#121212';
    document.body.style.background = '#121212';
    document.body.style.margin = '0';
    document.body.appendChild(wrap);
    wrap.appendChild(content);
    wrap.querySelectorAll('*').forEach(function(el){
      el.style.color = '#eaeaea';
      el.style.background = 'transparent';
      el.style.maxWidth = '100%';
      el.style.height = 'auto';
      if (el.tagName === 'A') el.style.color = '#7CB342';
      if (el.tagName === 'IMG') { el.style.display='block'; el.style.margin='16px auto'; }
      if (el.tagName === 'PRE' || el.tagName === 'CODE') { el.style.fontFamily='monospace'; el.style.whiteSpace='pre-wrap'; }
    });
    return 'ok';
  } catch(e) { return 'err'; }
})();
""".trimIndent()
        wv.evaluateJavascript(js) { result ->
            if (result == "\"ok\"") showToast("Reader mode applied")
            else showToast("Reader mode applied (best effort)")
        }
    }

    // ---------- Nuke ----------

    private fun confirmNuke() {
        AlertDialog.Builder(this)
            .setTitle("Nuke all data?")
            .setMessage("This will clear cache, cookies, history, form data, and close all tabs. This cannot be undone.")
            .setPositiveButton("NUKE") { _, _ -> nukeEverything() }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun nukeEverything() {
        try {
            // Clear cookies
            val cm = CookieManager.getInstance()
            cm.removeAllCookies(null)
            cm.flush()

            // Clear per-webview data and close tabs
            val toDestroy = tabs.toList()
            tabs.clear()
            activeTabIndex = -1
            webViewContainer.removeAllViews()
            toDestroy.forEach { tab ->
                tab.webView.clearHistory()
                tab.webView.clearCache(true)
                tab.webView.clearFormData()
                tab.webView.clearSslPreferences()
                destroyWebView(tab.webView)
            }

            // Clear app webview storage/cache dirs
            WebStorageHelper.clearAll(this)

            prefs.clearHistory()
            // keep bookmarks by design? The spec says "wipes ... history, form data, and closes all open tabs".
            // Bookmarks are local user data; nuke should be aggressive but bookmarks are useful.
            // We'll clear history/cookies/cache/forms/tabs. Keep bookmarks.

            showToast("All browsing data nuked")
            openNewTab(Prefs.HOME_URL)
        } catch (e: Exception) {
            showToast("Nuke failed: ${e.message}")
        }
    }

    // ---------- Misc UI helpers ----------

    private fun updateSecurityIcon(url: String?) {
        val isHttps = url?.startsWith("https://") == true
        val icon = if (isHttps) R.drawable.ic_lock else R.drawable.ic_lock_open
        urlSecurityIcon.setImageResource(icon)
        val color = if (isHttps) R.color.accent else R.color.text_secondary_dark
        urlSecurityIcon.setColorFilter(ContextCompat.getColor(this, color))
    }

    private fun hideKeyboard() {
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        imm.hideSoftInputFromWindow(urlInput.windowToken, 0)
        urlInput.clearFocus()
    }

    private fun showToast(msg: String) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
    }

    private fun hideCustomView() {
        val view = customView ?: return
        fullscreenContainer.removeView(view)
        fullscreenContainer.visibility = View.GONE
        customView = null
        customViewCallback?.onCustomViewHidden()
        customViewCallback = null
        bottomBar.visibility = View.VISIBLE
        swipeRefresh.visibility = View.VISIBLE
    }

    override fun onPause() {
        super.onPause()
        currentWebView()?.onPause()
    }

    override fun onResume() {
        super.onResume()
        currentWebView()?.onResume()
    }

    override fun onDestroy() {
        tabs.forEach { destroyWebView(it.webView) }
        tabs.clear()
        super.onDestroy()
    }
}

data class Tab(
    val webView: WebView,
    var title: String,
    var url: String,
    val isSecret: Boolean = false
)
