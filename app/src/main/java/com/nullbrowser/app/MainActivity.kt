package com.nullbrowser.app

import android.annotation.SuppressLint
import android.app.DownloadManager
import android.content.ActivityNotFoundException
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.drawable.BitmapDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.Message
import android.provider.MediaStore
import android.util.Base64
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.webkit.CookieManager
import android.webkit.DownloadListener
import android.webkit.JavascriptInterface
import android.webkit.JsPromptResult
import android.webkit.JsResult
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
import androidx.webkit.ProxyConfig
import androidx.webkit.ProxyController
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewFeature
import com.google.android.material.bottomsheet.BottomSheetDialog
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.File

class MainActivity : AppCompatActivity() {

    private lateinit var prefs: Prefs
    private lateinit var blocker: Blocker

    private lateinit var browserContainer: LinearLayout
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
    private lateinit var tabsButton: FrameLayout
    private lateinit var bottomBar: LinearLayout
    private lateinit var fullscreenContainer: FrameLayout

    private val tabs = mutableListOf<Tab>()
    private var activeTabIndex = -1
    private var lastForceDark = false
    private var lastDesktopMode = false
    private var lastChromeCompat = true
    private var passwordPromptShowing = false

    // File upload
    private var filePathCallback: ValueCallback<Array<Uri>>? = null
    private val fileChooserLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val callback = filePathCallback ?: return@registerForActivityResult
        val uris = WebChromeClient.FileChooserParams.parseResult(result.resultCode, result.data)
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
        applyWallpaperBackground()

        lastForceDark = prefs.forceDark
        lastDesktopMode = prefs.desktopMode
        lastChromeCompat = prefs.chromeCompatEnabled
        applyBarPosition()
        applyAccent()
        applyTorProxy()

        val startUrl = intent?.dataString
        when {
            startUrl != null -> openNewTab(startUrl)
            intent?.getBooleanExtra(EXTRA_NUKE, false) == true -> nukeEverything()
            else -> openNewTab(Prefs.HOME_URL)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.getBooleanExtra(EXTRA_NUKE, false)) {
            nukeEverything()
            return
        }
        val url = intent.dataString
        if (!url.isNullOrBlank()) {
            loadUrlInActiveTab(url)
        }
    }

    private fun bindViews() {
        rootContainer = findViewById(R.id.rootContainer)
        browserContainer = findViewById(R.id.browserContainer)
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
        tabsButton = findViewById(R.id.tabsButton)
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
        swipeRefresh.setOnChildScrollUpCallback { _, _ ->
            currentWebView()?.canScrollVertically(-1) == true
        }

        btnBack.setOnClickListener {
            val wv = currentWebView() ?: return@setOnClickListener
            if (wv.canGoBack()) wv.goBack() else showToast("No previous page")
        }
        btnBack.setOnLongClickListener {
            BrowserDialogs.showHistory(this, prefs) { loadUrlInActiveTab(it) }
            true
        }

        btnForward.setOnClickListener {
            val wv = currentWebView() ?: return@setOnClickListener
            if (wv.canGoForward()) wv.goForward() else showToast("No forward page")
        }

        btnShield.setOnClickListener { toggleShield() }
        btnHome.setOnClickListener { loadUrlInActiveTab(Prefs.HOME_URL) }
        btnMenu.setOnClickListener { showMenu() }
        btnGo.setOnClickListener { submitUrl() }
        tabsButton.setOnClickListener { showTabsDialog() }

        urlInput.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_GO || actionId == EditorInfo.IME_ACTION_DONE) {
                submitUrl()
                true
            } else false
        }
        urlInput.setOnFocusChangeListener { _, hasFocus ->
            if (hasFocus) urlInput.post { urlInput.selectAll() }
        }

        setupTabSwipe()
    }

    /** Swipe left/right on the tab counter button to switch tabs. */
    private fun setupTabSwipe() {
        val threshold = 44f * resources.displayMetrics.density
        var startX = 0f
        var startY = 0f
        var swiped = false
        tabsButton.setOnTouchListener { _, ev ->
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    startX = ev.rawX
                    startY = ev.rawY
                    swiped = false
                    false
                }
                MotionEvent.ACTION_MOVE -> {
                    if (!swiped) {
                        val dx = ev.rawX - startX
                        val dy = ev.rawY - startY
                        if (kotlin.math.abs(dx) > threshold &&
                            kotlin.math.abs(dx) > kotlin.math.abs(dy) * 1.5f
                        ) {
                            swiped = switchTabBySwipe(if (dx < 0) 1 else -1)
                        }
                    }
                    swiped
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    val consumed = swiped
                    swiped = false
                    consumed
                }
                else -> false
            }
        }
    }

    private fun switchTabBySwipe(delta: Int): Boolean {
        if (tabs.size < 2) return false
        val next = ((activeTabIndex + delta) % tabs.size + tabs.size) % tabs.size
        switchToTab(next)
        return true
    }

    /**
     * Edge-swipe navigation: swipe right from the left edge to go back,
     * swipe left from the right edge to go forward.
     */
    private fun createEdgeSwipeListener(wv: WebView): View.OnTouchListener {
        val density = resources.displayMetrics.density
        val edge = 28f * density
        val threshold = 72f * density
        val slop = android.view.ViewConfiguration.get(this).scaledTouchSlop.toFloat()
        var mode = 0 // 0 = none, 1 = back, 2 = forward
        var startX = 0f
        var startY = 0f
        var swiped = false
        return object : View.OnTouchListener {
            override fun onTouch(v: View, ev: MotionEvent): Boolean {
                when (ev.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        mode = 0
                        swiped = false
                        startX = ev.rawX
                        startY = ev.rawY
                        val w = v.width
                        if (w > 0) {
                            if (ev.x <= edge) mode = 1
                            else if (ev.x >= w - edge) mode = 2
                        }
                        return false
                    }
                    MotionEvent.ACTION_MOVE -> {
                        if (mode == 0) return false
                        val dx = ev.rawX - startX
                        val dy = ev.rawY - startY
                        val wanted = if (mode == 1) dx else -dx
                        if (!swiped && wanted > slop && wanted > kotlin.math.abs(dy) * 1.5f) {
                            swiped = true
                        }
                        return swiped
                    }
                    MotionEvent.ACTION_UP -> {
                        val m = mode
                        mode = 0
                        if (m != 0) {
                            val dx = ev.rawX - startX
                            val dy = ev.rawY - startY
                            val wanted = if (m == 1) dx else -dx
                            val ok = swiped || (wanted > threshold && wanted > kotlin.math.abs(dy) * 1.5f)
                            swiped = false
                            if (ok) {
                                if (m == 1) {
                                    if (wv.canGoBack()) wv.goBack() else showToast("No previous page")
                                } else {
                                    if (wv.canGoForward()) wv.goForward() else showToast("No forward page")
                                }
                                return true
                            }
                        }
                        swiped = false
                        return false
                    }
                    MotionEvent.ACTION_CANCEL -> {
                        mode = 0
                        swiped = false
                        return false
                    }
                    else -> return false
                }
            }
        }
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

    // ---------- Appearance / position ----------

    private fun accentColor(): Int = Accent.color(prefs.accentHex)

    private fun applyAccent() {
        val color = accentColor()
        progressBar.progressTintList = ColorStateList.valueOf(color)
        swipeRefresh.setColorSchemeColors(color)
        btnTabs.backgroundTintList = ColorStateList.valueOf(color)
        updateShieldIcon()
    }

    private fun applyBarPosition() {
        browserContainer.removeView(bottomBar)
        browserContainer.removeView(progressBar)
        if (prefs.searchBarAtBottom) {
            browserContainer.addView(progressBar)
            browserContainer.addView(bottomBar)
        } else {
            browserContainer.addView(bottomBar, 0)
            browserContainer.addView(progressBar, 1)
        }
    }

    /** Route all WebView traffic through Orbot's local SOCKS proxy, or clear it. */
    private fun applyTorProxy() {
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.PROXY_OVERRIDE)) return
        val executor = java.util.concurrent.Executor { command -> command.run() }
        try {
            if (prefs.torEnabled) {
                val config = ProxyConfig.Builder()
                    .addProxyRule("socks://127.0.0.1:9050")
                    .build()
                ProxyController.getInstance().setProxyOverride(config, executor) {}
            } else {
                ProxyController.getInstance().clearProxyOverride(executor) {}
            }
        } catch (_: Exception) {
            // Proxy support can be missing on some OEM WebView builds; fail quietly.
        }
    }

    private fun syncPrefsOnResume() {
        val darkChanged = lastForceDark != prefs.forceDark
        val desktopChanged = lastDesktopMode != prefs.desktopMode
        val compatChanged = lastChromeCompat != prefs.chromeCompatEnabled
        lastForceDark = prefs.forceDark
        lastDesktopMode = prefs.desktopMode
        lastChromeCompat = prefs.chromeCompatEnabled

        if (darkChanged) tabs.forEach { applyForceDark(it.webView) }
        if (desktopChanged || compatChanged) tabs.forEach { tab ->
            val wv = tab.webView
            wv.settings.userAgentString =
                if (prefs.desktopMode) DESKTOP_UA
                else buildUserAgent(WebSettings.getDefaultUserAgent(this))
            wv.settings.javaScriptCanOpenWindowsAutomatically =
                prefs.chromeCompatEnabled || !prefs.blockPopups
            CookieManager.getInstance().setAcceptThirdPartyCookies(wv, prefs.chromeCompatEnabled)
            if (prefs.chromeCompatEnabled && !prefs.desktopMode) {
                ChromeCompat.applyClientHints(wv.settings, wv.settings.userAgentString)
            }
        }
        if (darkChanged || desktopChanged || compatChanged) {
            val tab = currentTab()
            if (tab != null && isInternalUrl(tab.url)) loadUrlInTab(tab, Prefs.HOME_URL)
            else currentWebView()?.reload()
        }
    }

    // ---------- Tabs ----------

    private fun openNewTab(url: String = Prefs.HOME_URL, secret: Boolean = false) {
        val webView = createWebView(secret)
        val tab = Tab(
            webView = webView,
            title = if (secret) "Secret Tab" else "New Tab",
            url = url,
            isSecret = secret
        )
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
        webViewContainer.addView(
            tab.webView,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )
        urlInput.setText(if (isInternalUrl(tab.url)) "" else tab.url)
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
            // Don't leave zero tabs: destroy and start clean.
            val wasSecret = tab.isSecret
            webViewContainer.removeView(tab.webView)
            destroyWebView(tab.webView)
            tabs.clear()
            activeTabIndex = -1
            if (wasSecret) clearSecretTraces()
            openNewTab(Prefs.HOME_URL, secret = false)
            return
        }

        val wasActive = index == activeTabIndex
        val wasSecret = tab.isSecret
        webViewContainer.removeView(tab.webView)
        tab.webView.clearHistory()
        tab.webView.clearFormData()
        destroyWebView(tab.webView)
        tabs.removeAt(index)

        if (wasSecret && tabs.none { it.isSecret }) clearSecretTraces()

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
        btnTabs.backgroundTintList = ColorStateList.valueOf(accentColor())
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
            // We always support multiple windows and decide in onCreateWindow,
            // so we can show a "Pop-up blocked" toast when blocking. In Chrome
            // Compatibility Mode JS windows are always allowed: payment
            // gateways and CAPTCHAs open helper windows that must not fail.
            setSupportMultipleWindows(true)
            javaScriptCanOpenWindowsAutomatically = prefs.chromeCompatEnabled || !prefs.blockPopups
            @Suppress("DEPRECATION")
            saveFormData = false
            cacheMode = if (secret) WebSettings.LOAD_NO_CACHE else WebSettings.LOAD_DEFAULT
            userAgentString =
                if (prefs.desktopMode) DESKTOP_UA
                else buildUserAgent(userAgentString)
        }

        applyForceDark(wv)

        // Spoof Sec-CH-UA brands ("Google Chrome", not "Android WebView")
        // and stop X-Requested-With package leakage, where supported.
        if (prefs.chromeCompatEnabled && !prefs.desktopMode) {
            ChromeCompat.applyClientHints(wv.settings, wv.settings.userAgentString)
        }

        val cm = CookieManager.getInstance()
        cm.setAcceptCookie(true)
        // Payment gateways (PayU/Razorpay/CCAvenue/BillDesk) and embedded
        // CAPTCHAs rely on third-party cookies; allow them in compat mode.
        cm.setAcceptThirdPartyCookies(wv, prefs.chromeCompatEnabled)

        wv.addJavascriptInterface(PasswordBridge(wv), PasswordTools.BRIDGE_NAME)
        wv.addJavascriptInterface(BlobDownloadBridge(), BLOB_BRIDGE)
        wv.setOnTouchListener(createEdgeSwipeListener(wv))

        wv.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                val uri = request.url ?: return false
                if (uri.host == "null.search") {
                    val q = uri.getQueryParameter("q").orEmpty()
                    if (q.isNotBlank()) {
                        val engine = SearchEngines.byId(prefs.searchEngineId)
                        loadUrlInActiveTab(engine.searchUrl.replace("%s", Uri.encode(q)))
                    }
                    return true
                }
                val scheme = uri.scheme?.lowercase() ?: return false
                if (scheme == "http" || scheme == "https") {
                    // WebView can't render PDFs (admit cards, receipts):
                    // send direct .pdf navigations to DownloadManager.
                    if (isPdfUrl(uri)) {
                        handleDownload(uri.toString(), view.settings.userAgentString, null, "application/pdf", view)
                        return true
                    }
                    return false
                }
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
                // Persist session cookies promptly: govt/payment flows often
                // redirect or POST away right after this page sets them.
                try {
                    CookieManager.getInstance().flush()
                } catch (_: Exception) {
                }
                val tab = findTabForWebView(view) ?: return
                tab.url = url ?: tab.url
                tab.title = view.title?.takeIf { it.isNotBlank() } ?: url ?: "New Tab"
                if (tab === currentTab()) {
                    progressBar.visibility = View.GONE
                    swipeRefresh.isRefreshing = false
                    if (!urlInput.hasFocus()) {
                        urlInput.setText(if (isInternalUrl(url)) "" else url)
                    }
                    updateSecurityIcon(url)
                    btnBack.isEnabled = view.canGoBack()
                    btnForward.isEnabled = view.canGoForward()
                }
                // Save history (skip internal pages and secret tabs)
                val finalUrl = url ?: return
                if (!tab.isSecret && !isInternalUrl(finalUrl) &&
                    (finalUrl.startsWith("http://") || finalUrl.startsWith("https://"))
                ) {
                    prefs.addHistory(HistoryEntry(tab.title, finalUrl, System.currentTimeMillis()))
                    prefs.lastUrl = finalUrl
                }
                injectPasswordTools(tab, view, finalUrl)
            }

            override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                super.onReceivedError(view, request, error)
                if (!request.isForMainFrame) return
                val desc = error.description?.toString() ?: "Unknown error"
                val failingUrl = request.url?.toString() ?: ""
                view.loadDataWithBaseURL(null, errorPage(desc, failingUrl), "text/html", "UTF-8", null)
            }

            override fun onReceivedSslError(
                view: WebView,
                handler: android.webkit.SslErrorHandler,
                error: android.net.http.SslError
            ) {
                // Never blindly proceed. Warn explicitly, defaulting to
                // "Go Back"; continuing is a deliberate user choice (some
                // official portals run flaky/broken certificates).
                val url = error.url ?: view.url ?: ""
                val reason = when (error.primaryError) {
                    android.net.http.SslError.SSL_EXPIRED -> "Certificate expired"
                    android.net.http.SslError.SSL_IDMISMATCH -> "Certificate hostname mismatch"
                    android.net.http.SslError.SSL_NOTYETVALID -> "Certificate not yet valid"
                    android.net.http.SslError.SSL_UNTRUSTED -> "Certificate authority not trusted"
                    android.net.http.SslError.SSL_DATE_INVALID -> "Certificate date invalid"
                    android.net.http.SslError.SSL_INVALID -> "Certificate invalid"
                    else -> "SSL error"
                }
                if (findTabForWebView(view) !== currentTab() || isFinishing || isDestroyed) {
                    handler.cancel()
                    view.loadDataWithBaseURL(null, errorPage("Secure connection failed: $reason", url), "text/html", "UTF-8", null)
                    return
                }
                var responded = false
                fun goBack() {
                    if (responded) return
                    responded = true
                    handler.cancel()
                    if (view.canGoBack()) view.goBack()
                    else view.loadDataWithBaseURL(null, errorPage("Secure connection failed: $reason", url), "text/html", "UTF-8", null)
                }
                fun proceed() {
                    if (responded) return
                    responded = true
                    handler.proceed()
                }
                AlertDialog.Builder(this@MainActivity)
                    .setTitle("Secure connection warning")
                    .setMessage(
                        "Null couldn't verify the security certificate for this site.\n\n" +
                            "$reason\n$url\n\n" +
                            "Continue only if you trust this site — for example, an official " +
                            "government portal whose certificate has a problem."
                    )
                    .setPositiveButton("Go Back") { _, _ -> goBack() }
                    .setNegativeButton("Continue anyway") { _, _ -> proceed() }
                    .setOnCancelListener { goBack() }
                    .show()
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

            override fun onCreateWindow(
                view: WebView,
                isDialog: Boolean,
                isUserGesture: Boolean,
                resultMsg: Message
            ): Boolean {
                // Compat mode: payment/CAPTCHA helper windows must open
                // (in a new in-app tab) even when pop-up blocking is on.
                if (prefs.blockPopups && !prefs.chromeCompatEnabled) {
                    showToast("Pop-up blocked")
                    return false
                }
                openNewTab(Prefs.HOME_URL, secret = currentTab()?.isSecret == true)
                val newWebView = currentWebView() ?: return false
                val transport = resultMsg.obj as? WebView.WebViewTransport ?: return false
                transport.webView = newWebView
                resultMsg.sendToTarget()
                return true
            }

            override fun onJsAlert(view: WebView, url: String?, message: String?, result: JsResult?): Boolean {
                AlertDialog.Builder(this@MainActivity)
                    .setTitle(view.title ?: "This page says")
                    .setMessage(message)
                    .setPositiveButton("OK") { _, _ -> result?.confirm() }
                    .setOnCancelListener { result?.cancel() }
                    .show()
                return true
            }

            override fun onJsConfirm(view: WebView, url: String?, message: String?, result: JsResult?): Boolean {
                AlertDialog.Builder(this@MainActivity)
                    .setTitle(view.title ?: "This page says")
                    .setMessage(message)
                    .setPositiveButton("OK") { _, _ -> result?.confirm() }
                    .setNegativeButton("Cancel") { _, _ -> result?.cancel() }
                    .setOnCancelListener { result?.cancel() }
                    .show()
                return true
            }

            override fun onJsPrompt(
                view: WebView,
                url: String?,
                message: String?,
                defaultValue: String?,
                result: JsPromptResult?
            ): Boolean {
                val input = EditText(this@MainActivity)
                input.setText(defaultValue ?: "")
                AlertDialog.Builder(this@MainActivity)
                    .setTitle(view.title ?: "This page says")
                    .setMessage(message)
                    .setView(input)
                    .setPositiveButton("OK") { _, _ -> result?.confirm(input.text.toString()) }
                    .setNegativeButton("Cancel") { _, _ -> result?.cancel() }
                    .setOnCancelListener { result?.cancel() }
                    .show()
                return true
            }

            override fun onShowFileChooser(
                webView: WebView,
                callback: ValueCallback<Array<Uri>>,
                fileChooserParams: WebChromeClient.FileChooserParams
            ): Boolean {
                filePathCallback?.onReceiveValue(null)
                filePathCallback = callback
                return try {
                    fileChooserLauncher.launch(fileChooserParams.createIntent())
                    true
                } catch (e: Exception) {
                    // Fall back to a plain document picker (photos,
                    // signatures, certificates for exam forms) instead of
                    // leaving the page upload silently broken.
                    try {
                        val fallback = Intent(Intent.ACTION_GET_CONTENT).apply {
                            addCategory(Intent.CATEGORY_OPENABLE)
                            type = fileChooserParams.acceptTypes
                                .firstOrNull { it.contains('/') } ?: "*/*"
                            putExtra(
                                Intent.EXTRA_ALLOW_MULTIPLE,
                                fileChooserParams.mode == WebChromeClient.FileChooserParams.MODE_OPEN_MULTIPLE
                            )
                        }
                        fileChooserLauncher.launch(fallback)
                        true
                    } catch (e2: Exception) {
                        filePathCallback = null
                        callback.onReceiveValue(null)
                        showToast("Cannot open file picker")
                        false
                    }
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
                fullscreenContainer.addView(
                    view,
                    FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                )
                bottomBar.visibility = View.GONE
                swipeRefresh.visibility = View.GONE
            }

            override fun onHideCustomView() {
                hideCustomView()
            }
        }

        wv.setDownloadListener(DownloadListener { url, userAgent, contentDisposition, mimeType, _ ->
            handleDownload(url, userAgent, contentDisposition, mimeType, wv)
        })

        return wv
    }

    private fun destroyWebView(wv: WebView) {
        try {
            wv.stopLoading()
            wv.loadUrl("about:blank")
            wv.removeJavascriptInterface(PasswordTools.BRIDGE_NAME)
            wv.removeJavascriptInterface(BLOB_BRIDGE)
            wv.webChromeClient = null
            wv.clearHistory()
            wv.removeAllViews()
            wv.destroy()
        } catch (_: Exception) {
        }
    }

    private fun findTabForWebView(view: WebView): Tab? = tabs.find { it.webView === view }

    private fun isInternalUrl(url: String?): Boolean {
        if (url == null) return true
        return url == Prefs.HOME_URL || url == "about:blank" || url.startsWith("https://blank.local")
    }

    private fun buildUserAgent(existing: String): String {
        // Compat mode: full Chrome-for-Android UA (drop "; wv" and
        // "Version/4.0 "). Off: keep the stock WebView UA untouched.
        return if (prefs.chromeCompatEnabled) ChromeCompat.cleanUserAgent(existing) else existing
    }

    private fun isPdfUrl(uri: Uri): Boolean =
        uri.path?.lowercase()?.endsWith(".pdf") == true

    private fun applyForceDark(wv: WebView) {
        // Prefer algorithmic darkening on newer WebView versions; fall back to force dark.
        if (WebViewFeature.isFeatureSupported(WebViewFeature.ALGORITHMIC_DARKENING)) {
            try {
                WebSettingsCompat.setAlgorithmicDarkeningAllowed(wv.settings, prefs.forceDark)
            } catch (_: Throwable) {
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
        loadUrlInActiveTab(normalizeInput(input))
        hideKeyboard()
    }

    private fun normalizeInput(input: String): String {
        val lower = input.lowercase()
        val hasScheme = lower.startsWith("http://") || lower.startsWith("https://")
        val looksLikeUrl = hasScheme || (input.contains(".") && !input.contains(" "))
        return when {
            hasScheme -> input
            looksLikeUrl -> "https://$input"
            else -> SearchEngines.byId(prefs.searchEngineId).searchUrl.replace("%s", Uri.encode(input))
        }
    }

    private fun loadUrlInActiveTab(url: String) {
        val tab = currentTab() ?: run {
            openNewTab(url)
            return
        }
        loadUrlInTab(tab, url)
    }

    private fun loadUrlInTab(tab: Tab, url: String) {
        if (isInternalUrl(url) || url.isBlank()) {
            tab.url = Prefs.HOME_URL
            tab.title = "New Tab"
            tab.webView.loadDataWithBaseURL(
                "https://blank.local/",
                newTabHtml(),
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

    private fun newTabHtml(): String {
        return NewTabPage.html(
            isDark = prefs.forceDark,
            accentHex = prefs.accentHex,
            shortcuts = prefs.getShortcuts(),
            backgroundDataUri = backgroundDataUri()
        )
    }

    private fun backgroundDataUri(): String? {
        val path = prefs.wallpaperPath.ifBlank { prefs.newTabBackground }
        if (path.isBlank()) return null
        return try {
            val file = File(path)
            if (!file.exists()) return null
            "data:image/jpeg;base64," + Base64.encodeToString(file.readBytes(), Base64.NO_WRAP)
        } catch (_: Exception) {
            null
        }
    }

    /** Apply the chosen wallpaper as the app background (the home screen area). */
    private fun applyWallpaperBackground() {
        val path = prefs.wallpaperPath
        if (path.isBlank()) {
            // Remove the wallpaper background if one was set.
            if (rootContainer.background is BitmapDrawable) {
                rootContainer.background = null
            }
            return
        }
        try {
            val file = File(path)
            if (!file.exists()) return
            val bitmap = BitmapFactory.decodeFile(file.absolutePath)
            if (bitmap == null) return
            rootContainer.background = BitmapDrawable(resources, bitmap)
        } catch (_: Exception) {
        }
    }

    private fun handleExternalUri(uri: Uri): Boolean {
        val scheme = uri.scheme?.lowercase() ?: return false
        // Block javascript/data/file from being launched externally.
        if (scheme == "javascript" || scheme == "data" || scheme == "file") return true

        return try {
            if (scheme == "intent") {
                val parsed = Intent.parseUri(uri.toString(), Intent.URI_INTENT_SCHEME)
                parsed.addCategory(Intent.CATEGORY_BROWSABLE)
                startActivity(parsed)
                true
            } else {
                val intent = Intent(Intent.ACTION_VIEW, uri)
                intent.addCategory(Intent.CATEGORY_BROWSABLE)
                startActivity(intent)
                true
            }
        } catch (_: ActivityNotFoundException) {
            showToast("No app found to open this link")
            true
        } catch (_: Exception) {
            showToast("Could not open link")
            true
        }
    }

    private fun handleDownload(
        url: String,
        userAgent: String,
        contentDisposition: String?,
        mimeType: String?,
        sourceView: WebView? = null
    ) {
        try {
            when (Uri.parse(url).scheme?.lowercase()) {
                // Client-generated files (some admit cards/receipts): save
                // via the page itself; DownloadManager can't fetch blobs.
                "blob" -> {
                    downloadBlob(sourceView ?: currentWebView(), url, mimeType)
                    return
                }
                "data" -> {
                    saveDataUrl(url, fallbackFilename(mimeType), mimeType)
                    return
                }
                "http", "https" -> Unit
                else -> {
                    showToast("Can't download this file")
                    return
                }
            }
            val request = DownloadManager.Request(Uri.parse(url))
            val filename = sanitizeFilename(URLUtil.guessFileName(url, contentDisposition, mimeType))
            val cookies = CookieManager.getInstance().getCookie(url)
            if (userAgent.isNotBlank()) request.addRequestHeader("User-Agent", userAgent)
            if (!cookies.isNullOrBlank()) request.addRequestHeader("Cookie", cookies)
            // Many govt portals reject downloads without the originating page.
            val referer = sourceView?.url
            if (!referer.isNullOrBlank() && referer.startsWith("http")) {
                request.addRequestHeader("Referer", referer)
            }
            request.setMimeType(mimeType ?: guessMimeType(filename))
            request.setTitle(filename)
            request.setDescription("Downloading in Null")
            request.setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            request.setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, filename)
            val dm = getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
            val id = dm.enqueue(request)
            prefs.addDownload(DownloadRecord(id, filename, url, System.currentTimeMillis()))
            showToast("Downloading: $filename")
        } catch (e: Exception) {
            showToast("Download failed: ${e.message ?: "unknown error"}")
        }
    }

    /** Save a `blob:` URL by fetching it inside its own page and posting the bytes back. */
    private fun downloadBlob(wv: WebView?, blobUrl: String, mimeType: String?) {
        val target = wv ?: currentWebView()
        if (target == null) {
            showToast("Download failed: page unavailable")
            return
        }
        val filename = fallbackFilename(mimeType)
        val js = """
            (function(){ try {
              fetch(${JSONObject.quote(blobUrl)}).then(function(r){ return r.blob(); }).then(function(b){
                var fr = new FileReader();
                fr.onload = function(){ try { window.$BLOB_BRIDGE.save(fr.result, ${JSONObject.quote(filename)}, b.type || ${JSONObject.quote(mimeType ?: "application/octet-stream")}); } catch(e){} };
                fr.readAsDataURL(b);
              }).catch(function(){});
            } catch(e){} })();
        """.trimIndent()
        try {
            target.evaluateJavascript(js, null)
            showToast("Preparing download: $filename")
        } catch (_: Exception) {
            showToast("Download failed")
        }
    }

    private fun saveDataUrl(dataUrl: String, filename: String, mimeType: String?) {
        try {
            val comma = dataUrl.indexOf(',')
            if (comma < 0) {
                showToast("Download failed")
                return
            }
            val header = dataUrl.substring(0, comma)
            val payload = dataUrl.substring(comma + 1)
            val bytes = if (header.contains(";base64", ignoreCase = true)) {
                Base64.decode(payload, Base64.DEFAULT)
            } else {
                Uri.decode(payload).toByteArray(Charsets.UTF_8)
            }
            val mime = mimeType
                ?: header.removePrefix("data:").substringBefore(';').takeIf { it.isNotBlank() }
                ?: "application/octet-stream"
            saveDownloadBytes(bytes, sanitizeFilename(filename), mime)
        } catch (e: Exception) {
            showToast("Download failed: ${e.message ?: "unknown error"}")
        }
    }

    private fun saveDownloadBytes(bytes: ByteArray, filename: String, mime: String) {
        try {
            var recordId = -System.currentTimeMillis()
            if (Build.VERSION.SDK_INT >= 29) {
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, filename)
                    put(MediaStore.Downloads.MIME_TYPE, mime)
                    put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                }
                val uri = contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                    ?: throw IllegalStateException("could not create file")
                contentResolver.openOutputStream(uri)?.use { it.write(bytes) }
                recordId = uri.lastPathSegment?.toLongOrNull() ?: recordId
            } else {
                val dir = getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: filesDir
                File(dir, filename).writeBytes(bytes)
            }
            prefs.addDownload(DownloadRecord(recordId, filename, "blob:$filename", System.currentTimeMillis()))
            showToast("Saved to Downloads: $filename")
        } catch (e: Exception) {
            showToast("Download failed: ${e.message ?: "unknown error"}")
        }
    }

    private fun sanitizeFilename(name: String): String {
        val safe = name.replace(Regex("[/\\\\]"), "_").trim().trimStart('.')
        return if (safe.isBlank()) "download" else safe.take(180)
    }

    private fun fallbackFilename(mimeType: String?): String {
        val ext = mimeType?.let { MimeTypeMap.getSingleton().getExtensionFromMimeType(it) } ?: "bin"
        return "download.$ext"
    }

    private fun guessMimeType(filename: String): String {
        val ext = filename.substringAfterLast('.', "").lowercase()
        return MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "application/octet-stream"
    }

    // ---------- Password manager ----------

    inner class PasswordBridge(private val wv: WebView) {
        @JavascriptInterface
        fun onLoginSubmit(data: String) {
            runOnUiThread { handleLoginSubmit(wv, data) }
        }
    }

    /** Receives blob/data file bytes fetched in-page (see downloadBlob). */
    inner class BlobDownloadBridge {
        @JavascriptInterface
        fun save(dataUrl: String, filename: String, mime: String) {
            runOnUiThread { saveDataUrl(dataUrl, filename, mime) }
        }
    }

    private fun handleLoginSubmit(wv: WebView, data: String) {
        val tab = findTabForWebView(wv) ?: return
        if (tab.isSecret) return
        val rawUrl = wv.url ?: return
        val uri = Uri.parse(rawUrl)
        val scheme = uri.scheme?.lowercase()
        if (scheme != "http" && scheme != "https") return
        val site = PasswordTools.normalizeSite(uri.host ?: return)
        if (site.isBlank()) return
        try {
            val json = JSONObject(data)
            val username = json.optString("username", "").trim().take(200)
            val password = json.optString("password", "").take(500)
            if (password.isEmpty()) return
            promptSavePassword(site, username, password)
        } catch (_: Exception) {
        }
    }

    private fun promptSavePassword(site: String, username: String, password: String) {
        if (passwordPromptShowing) return
        val existing = prefs.getSavedPasswords().firstOrNull {
            it.site.equals(site, true) && it.username == username
        }
        if (existing?.password == password) return
        passwordPromptShowing = true
        val masked = "•".repeat(password.length.coerceIn(1, 12))
        val message = buildString {
            append("Save this password for ")
            append(site)
            append("?\n\n")
            if (username.isNotBlank()) append("Username: ").append(username).append('\n')
            append("Password: ").append(masked)
            if (existing != null) append("\n\nThis replaces the password already saved for this site.")
        }
        AlertDialog.Builder(this)
            .setTitle("Save password?")
            .setMessage(message)
            .setPositiveButton("Save") { _, _ ->
                val ok = prefs.savePassword(SavedPassword(site, username, password))
                showToast(if (ok) "Password saved — Settings › Saved passwords" else "Could not save password")
            }
            .setNegativeButton("Not now", null)
            .setOnDismissListener { passwordPromptShowing = false }
            .show()
    }

    private fun injectPasswordTools(tab: Tab, wv: WebView, url: String) {
        if (tab.isSecret) return
        if (!url.startsWith("http://") && !url.startsWith("https://")) return
        try {
            wv.evaluateJavascript(PasswordTools.CAPTURE_JS, null)
        } catch (_: Exception) {
            return
        }
        val host = Uri.parse(url).host ?: return
        val creds = prefs.getSavedPasswords().filter {
            PasswordTools.siteMatches(it.site, host)
        }
        if (creds.isEmpty()) return
        val arr = JSONArray()
        for (c in creds) {
            val obj = JSONObject()
            obj.put("u", c.username)
            obj.put("p", c.password)
            arr.put(obj)
        }
        val js = PasswordTools.autofillJs(arr.toString())
        try {
            wv.evaluateJavascript(js, null)
        } catch (_: Exception) {
        }
        // Retry once for pages that render their login form after load.
        wv.postDelayed({
            try {
                if (findTabForWebView(wv) === tab) wv.evaluateJavascript(js, null)
            } catch (_: Exception) {
            }
        }, 1200)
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

    // ---------- Shield ----------

    private fun toggleShield() {
        prefs.shieldEnabled = !prefs.shieldEnabled
        updateShieldIcon()
        showToast(if (prefs.shieldEnabled) "Shield ON (ads/trackers blocked)" else "Shield OFF")
        currentWebView()?.reload()
    }

    private fun updateShieldIcon() {
        val color = if (prefs.shieldEnabled) accentColor()
        else ContextCompat.getColor(this, R.color.shield_off)
        btnShield.setColorFilter(color)
        btnShield.alpha = if (prefs.shieldEnabled) 1.0f else 0.6f
    }

    // ---------- Menus ----------

    private data class MenuAction(val icon: Int, val label: String, val action: () -> Unit)

    private fun showMenu() {
        showActionSheet(
            listOf(
                MenuAction(R.drawable.ic_add, "New tab") { openNewTab(secret = false) },
                MenuAction(R.drawable.ic_incognito, "New secret tab") { openNewTab(secret = true) },
                MenuAction(R.drawable.ic_close, "Close secret tabs") { closeSecretTabs() },
                MenuAction(R.drawable.ic_bookmark, "Add bookmark") { addBookmarkForCurrent() },
                MenuAction(R.drawable.ic_bookmarks, "Bookmarks") {
                    BrowserDialogs.showBookmarks(this, prefs) { loadUrlInActiveTab(it) }
                },
                MenuAction(R.drawable.ic_history, "History") {
                    BrowserDialogs.showHistory(this, prefs) { loadUrlInActiveTab(it) }
                },
                MenuAction(R.drawable.ic_download, "Downloads") {
                    BrowserDialogs.showDownloads(this, prefs)
                },
                MenuAction(R.drawable.ic_share, "Share page") { shareCurrentPage() },
                MenuAction(R.drawable.ic_page_tools, "Page tools") { showPageTools() },
                MenuAction(R.drawable.ic_settings, "Settings") {
                    startActivity(Intent(this, SettingsActivity::class.java))
                },
            )
        )
    }

    private fun showPageTools() {
        showActionSheet(
            listOf(
                MenuAction(R.drawable.ic_page_tools, "Reader mode") { enableReaderMode() },
                MenuAction(R.drawable.ic_search, "Find in page") { showFindInPage() },
            )
        )
    }

    private fun showActionSheet(actions: List<MenuAction>) {
        val sheet = BottomSheetDialog(this)
        val view = layoutInflater.inflate(R.layout.dialog_menu, null)
        val container = view.findViewById<LinearLayout>(R.id.menuContainer)
        actions.forEach { item ->
            val row = layoutInflater.inflate(R.layout.item_menu_row, container, false)
            row.findViewById<ImageView>(R.id.rowIcon).setImageResource(item.icon)
            row.findViewById<TextView>(R.id.rowLabel).text = item.label
            row.setOnClickListener {
                sheet.dismiss()
                item.action()
            }
            container.addView(row)
        }
        sheet.setContentView(view)
        sheet.show()
    }

    private fun showTabsDialog() {
        val sheet = BottomSheetDialog(this)
        val view = layoutInflater.inflate(R.layout.dialog_tabs, null)
        val container = view.findViewById<LinearLayout>(R.id.tabsContainer)
        view.findViewById<TextView>(R.id.tabsTitle).text = "Tabs (${tabs.size})"
        // Normal tabs and secret tabs get their own section headers so they
        // are clearly distinguishable.
        val hasNormal = tabs.any { !it.isSecret }
        val hasSecret = tabs.any { it.isSecret }
        view.findViewById<TextView>(R.id.tabsSectionNormal).visibility =
            if (hasNormal) View.VISIBLE else View.GONE
        view.findViewById<TextView>(R.id.tabsSectionSecret).visibility =
            if (hasSecret) View.VISIBLE else View.GONE
        view.findViewById<TextView>(R.id.tabsNew).setOnClickListener {
            sheet.dismiss()
            openNewTab(secret = false)
        }
        view.findViewById<TextView>(R.id.tabsSecret).setOnClickListener {
            sheet.dismiss()
            openNewTab(secret = true)
        }
        // Normal tabs first, then secret tabs.
        for (index in tabs.indices) {
            if (!tabs[index].isSecret) addTabRow(container, index, tabs[index], sheet)
        }
        for (index in tabs.indices) {
            if (tabs[index].isSecret) addTabRow(container, index, tabs[index], sheet)
        }
        sheet.setContentView(view)
        sheet.show()
    }

    private fun addTabRow(
        container: LinearLayout,
        index: Int,
        tab: Tab,
        sheet: BottomSheetDialog
    ) {
        val row = layoutInflater.inflate(R.layout.item_tab_row, container, false)
        row.findViewById<ImageView>(R.id.tabIcon)
            .setImageResource(if (tab.isSecret) R.drawable.ic_incognito else R.drawable.ic_tab)
        row.findViewById<TextView>(R.id.tabTitle).text = tab.title.ifBlank { tab.url }
        row.findViewById<TextView>(R.id.tabUrl).text =
            if (tab.isSecret) "Secret tab" else tab.url
        if (tab.isSecret) {
            // Distinct background so secret tabs are visually separate.
            row.setBackgroundResource(R.drawable.tab_row_secret_bg)
        }
        row.findViewById<ImageView>(R.id.tabClose).setOnClickListener {
            sheet.dismiss()
            closeTab(index)
        }
        row.setOnClickListener {
            sheet.dismiss()
            switchToTab(index)
        }
        container.addView(row)
    }

    private fun closeSecretTabs() {
        if (tabs.none { it.isSecret }) {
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
        } catch (_: Exception) {
        }
    }

    // ---------- Page actions ----------

    private fun addBookmarkForCurrent() {
        val tab = currentTab() ?: return
        val url = tab.url
        if (url.isBlank() || isInternalUrl(url)) {
            showToast("Nothing to bookmark")
            return
        }
        prefs.addBookmark(Bookmark(tab.title.ifBlank { url }, url))
        showToast("Bookmarked")
    }

    private fun shareCurrentPage() {
        val url = currentTab()?.url.orEmpty()
        if (url.isBlank() || isInternalUrl(url)) {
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
            .setMessage("This clears cache, cookies, history, form data and closes all tabs. Bookmarks are kept.")
            .setPositiveButton("NUKE") { _, _ -> nukeEverything() }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun nukeEverything() {
        try {
            val cm = CookieManager.getInstance()
            cm.removeAllCookies(null)
            cm.flush()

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

            WebStorageHelper.clearAll(this)
            prefs.clearHistory()

            showToast("All browsing data nuked")
            openNewTab(Prefs.HOME_URL, secret = false)
        } catch (e: Exception) {
            showToast("Nuke failed: ${e.message}")
        }
    }

    // ---------- Misc UI helpers ----------

    private fun updateSecurityIcon(url: String?) {
        val isHttps = url?.startsWith("https://") == true
        urlSecurityIcon.setImageResource(if (isHttps) R.drawable.ic_lock else R.drawable.ic_lock_open)
        urlSecurityIcon.setColorFilter(
            if (isHttps) accentColor() else ContextCompat.getColor(this, R.color.text_secondary_dark)
        )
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
        try {
            CookieManager.getInstance().flush()
        } catch (_: Exception) {
        }
        currentWebView()?.onPause()
    }

    override fun onResume() {
        super.onResume()
        syncPrefsOnResume()
        applyBarPosition()
        applyAccent()
        applyTorProxy()
        applyWallpaperBackground()
        currentWebView()?.onResume()
    }

    override fun onDestroy() {
        tabs.forEach { destroyWebView(it.webView) }
        tabs.clear()
        super.onDestroy()
    }

    companion object {
        const val EXTRA_NUKE = "extra_nuke"
        const val BLOB_BRIDGE = "NullBlobDownload"
        private const val DESKTOP_UA =
            "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"
    }
}

data class Tab(
    val webView: WebView,
    var title: String,
    var url: String,
    val isSecret: Boolean = false
)
