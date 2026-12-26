package com.nullbrowser.app

import android.webkit.WebSettings
import androidx.webkit.UserAgentMetadata
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewFeature

/**
 * Chrome Compatibility Mode helpers: make the embedded WebView present
 * itself like Chrome for Android so strict portals (e.g. Indian govt /
 * exam / payment sites) stop rejecting it as an in-app WebView.
 *
 * Everything here is feature-guarded: on WebViews without the backing
 * Chromium feature the call is a no-op and the cleaned UA string (set by
 * the caller) is the only spoof applied.
 */
object ChromeCompat {

    private val CHROME_VERSION = Regex("""Chrome/(\d+)\.(\d+)\.(\d+)\.(\d+)""")

    /**
     * Strip the two markers that identify an app as an Android WebView:
     * `; wv` (e.g. "Android 14; Pixel 8; wv") and `Version/4.0 `
     * (e.g. "Mozilla/5.0 ... Version/4.0 Chrome/126... Mobile").
     */
    fun cleanUserAgent(existing: String): String =
        existing.replace("; wv", "").replace("Version/4.0 ", "")

    /** [major, minor, build, patch] parsed from a Chrome/<v> token, or null. */
    fun chromeVersionParts(ua: String): IntArray? {
        val match = CHROME_VERSION.find(ua) ?: return null
        return IntArray(4) { match.groupValues[it + 1].toIntOrNull() ?: 0 }
    }

    private fun brand(name: String, major: String, full: String): UserAgentMetadata.BrandVersion =
        UserAgentMetadata.BrandVersion.Builder()
            .setBrand(name)
            .setMajorVersion(major)
            .setFullVersion(full)
            .build()

    /**
     * Replace the "Android WebView" brand in Sec-CH-UA client hints with
     * "Google Chrome", keeping the device's Chromium major/full version
     * so the hints stay consistent with the UA string. Only the brand
     * list + full version are overridden; platform/model/etc. still come
     * from the system defaults (null = default), like real Chrome.
     */
    fun applyUserAgentMetadata(settings: WebSettings, ua: String) {
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.USER_AGENT_METADATA)) return
        val parts = chromeVersionParts(ua) ?: return
        val major = parts[0].toString()
        val full = parts.joinToString(".")
        try {
            val brands = listOf(
                brand("Not/A)Brand", "8", "8.0.0.0"),
                brand("Chromium", major, full),
                brand("Google Chrome", major, full),
            )
            val metadata = UserAgentMetadata.Builder()
                .setBrandVersionList(brands)
                .setFullVersion(full)
                .setPlatform("Android")
                .setMobile(true)
                .build()
            WebSettingsCompat.setUserAgentMetadata(settings, metadata)
        } catch (_: Exception) {
            // Optional hardening only; the cleaned UA string still applies.
        }
    }

    /**
     * Stop Chromium adding `X-Requested-With: <app package>` to requests.
     * An empty origin allow-list means no origin receives the header.
     * Guarded no-op where the feature is unsupported (and on very new
     * WebViews, where Chromium ended this origin trial anyway).
     */
    fun removeRequestedWithLeakage(settings: WebSettings) {
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.REQUESTED_WITH_HEADER_ALLOW_LIST)) return
        try {
            WebSettingsCompat.setRequestedWithHeaderOriginAllowList(settings, emptySet())
        } catch (_: Exception) {
        }
    }

    fun applyClientHints(settings: WebSettings, ua: String) {
        applyUserAgentMetadata(settings, ua)
        removeRequestedWithLeakage(settings)
    }
}
