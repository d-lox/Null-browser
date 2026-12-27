# Null

A minimal, anti-bloat Android browser (Kotlin + built-in Android WebView).

## What it is
- **App name:** Null
- Bottom-first, one-handed UI (address bar + controls at the bottom)
- Built-in Android WebView (no Chromium build)
- Local ad/tracker blocking via a bundled hosts-style blocklist
- One-tap **Nuke** to wipe cache, cookies, history, form data, and tabs
- Force dark mode toggle
- Simple Reader Mode (JS-based clean view)
- Lightweight tabs, local bookmarks/history (no cloud)
- **Secret tabs** (private): no history saved, no form data saved, cleared on close
- Tabs list groups normal tabs and secret tabs under their own section headers; secret tab rows have a distinct background, so normal tabs and secret tabs are clearly distinguishable
- DownloadManager support, external intent handling, file upload, fullscreen video
- **Downloads list** (3-dot menu → Downloads and Settings → Downloads): status, tap to open, clear list
- **Saved passwords** (Settings → Saved passwords): save prompt on login, best-effort autofill, manually add/copy/delete. Passwords are encrypted with an AES-GCM key in the Android Keystore and never synced.
- **Wallpaper** (Settings → Wallpaper): pick an image from the gallery; it is used as the browser background and on the home (new tab) screen, and is shown as-is (no dark overlay)
- **Gestures**: swipe right from the left edge to go back, swipe left from the right edge to go forward, swipe left/right on the tab counter to switch tabs
- Single search/address bar (the home page no longer has a duplicate search box)
- **Chrome Compatibility Mode** (Settings → Browsing, **default ON**) so strict portals — Indian government/exam sites (e.g. NTA/NEET forms), payment gateways, and PDF downloads — stop rejecting Null as an in-app WebView:
  - User-Agent cleaned to match Chrome for Android (drops `; wv` and `Version/4.0 `), and `Sec-CH-UA` client hints spoofed via AndroidX WebKit (`WebSettingsCompat.setUserAgentMetadata`): the `Android WebView` brand becomes `Google Chrome`, keeping the device's Chromium version. An empty `X-Requested-With` origin allow-list is also set where the WebView supports it, so the app package doesn't leak.
  - JS, DOM storage, database, wide viewport/overview loading, and mixed-content compatibility enabled; first- **and third-party** cookies allowed (payment/CAPTCHA flows need them), flushed on page finish and on pause.
  - JS windows/pop-ups open in a new in-app tab in compat mode (payment redirects, CAPTCHAs) even if pop-up blocking is on.
  - File uploads (photos/signatures/certificates), and downloads handled via DownloadManager with cookies + UA + Referer — including direct `.pdf` links and client-generated `blob:`/`data:` files (admit cards, receipts).
  - SSL errors are **never** silently bypassed: a warning dialog defaults to **Go Back**; continuing is an explicit user choice.

## What it is NOT
No news feed, no crypto, no AI assistants, no rewards, no telemetry/analytics SDKs.

## Project structure
- `app/src/main/java/com/nullbrowser/app/` — Kotlin source
- `app/src/main/assets/blocklist.txt` — blocklist (one domain per line)
- `app/src/main/res/` — layouts, drawables, theme
- `.github/workflows/build.yml` — GitHub Actions APK build

## Build locally
```bash
gradle assembleDebug
```
APK output: `app/build/outputs/apk/debug/app-debug.apk`

## Signed release builds (GitHub Actions)
The workflow can sign a release APK when these repository secrets are set:
- `ANDROID_KEYSTORE_BASE64` (base64 of the `.jks` keystore)
- `ANDROID_KEYSTORE_PASSWORD`
- `ANDROID_KEY_ALIAS`
- `ANDROID_KEY_PASSWORD`

This keeps the same signing key across updates so installs can upgrade without losing app data.

## Notes
- Blocking is domain-based (`shouldInterceptRequest`) using `blocklist.txt`.
- "Nuke" clears browsing data aggressively but keeps bookmarks.
- Secret tabs do not save browsing history or form data. (WebView cookie storage is global on Android; use Nuke for a full wipe.)
- Reader mode is a best-effort JS cleanup pass.
- Password saving/autofill works on most standard login forms via injected JavaScript; some sites (e.g. logins inside cross-origin frames or unusual multi-step flows) may not trigger the save prompt — use Settings → Saved passwords → Add for those. Secret tabs never save or autofill passwords.
- Clearing all browsing data ("Nuke") keeps bookmarks and saved passwords; delete those separately in Settings.
