package com.nullbrowser.app

object NewTabPage {
    fun html(
        isDark: Boolean,
        accentHex: String,
        shortcuts: List<Shortcut>,
        backgroundDataUri: String?
    ): String {
        val hasBg = !backgroundDataUri.isNullOrBlank()
        val bodyBackground = if (hasBg) {
            "background: linear-gradient(rgba(0,0,0,0.50), rgba(0,0,0,0.72)), url('$backgroundDataUri') center / cover no-repeat fixed;"
        } else {
            "background: ${if (isDark) "#121212" else "#F5F5F5"};"
        }
        val fg = if (hasBg || isDark) "#F2F2F2" else "#1A1A1A"
        val sub = if (hasBg) "#D8D8D8" else if (isDark) "#A8A8A8" else "#666666"
        val card = if (hasBg) "rgba(28,28,28,0.72)" else if (isDark) "#1E1E1E" else "#FFFFFF"
        val border = if (hasBg) "rgba(255,255,255,0.16)" else if (isDark) "#2E2E2E" else "#DDDDDD"
        val accent = accentHex

        val shortcutHtml = shortcuts.joinToString("\n") { sc ->
            val initial = sc.title.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "•"
            """    <a class="shortcut" href="${escape(sc.url)}">
      <div class="icon">${escape(initial)}</div><div class="label">${escape(sc.title)}</div>
    </a>"""
        }

        return """
<!DOCTYPE html>
<html>
<head>
<meta name="viewport" content="width=device-width, initial-scale=1.0, maximum-scale=1.0">
<meta charset="utf-8">
<title>New Tab</title>
<style>
  :root { color-scheme: ${if (isDark) "dark" else "light"}; }
  * { box-sizing: border-box; -webkit-tap-highlight-color: transparent; }
  html, body { min-height: 100%; }
  body {
    margin: 0; padding: 28px 20px 40px;
    font-family: -apple-system, Roboto, 'Segoe UI', sans-serif;
    $bodyBackground color: $fg;
    min-height: 100vh;
    display: flex; flex-direction: column; align-items: center;
  }
  .brand {
    margin-top: 10vh;
    font-size: 36px; font-weight: 300; letter-spacing: 6px;
    color: $fg;
  }
  .brand span { color: $accent; }
  .tag {
    margin-top: 8px; font-size: 13px; color: $sub; letter-spacing: 1px;
  }
  .search-wrap { margin-top: 36px; width: 100%; max-width: 560px; }
  .search-wrap form { width: 100%; }
  .search-input {
    width: 100%; padding: 14px 18px;
    border-radius: 28px; border: 1px solid $border;
    background: $card; color: $fg; font-size: 16px;
    outline: none;
  }
  .search-input:focus { border-color: $accent; }
  .shortcuts {
    margin-top: 36px;
    width: 100%; max-width: 560px;
    display: grid;
    grid-template-columns: repeat(4, 1fr);
    gap: 16px 10px;
  }
  .shortcut {
    text-decoration: none; color: $fg;
    display: flex; flex-direction: column; align-items: center;
    font-size: 12px;
  }
  .icon {
    width: 48px; height: 48px; border-radius: 14px;
    background: $card; border: 1px solid $border;
    display: flex; align-items: center; justify-content: center;
    font-size: 18px; margin-bottom: 8px; color: $accent;
    font-weight: 600;
  }
  .label {
    color: $sub; text-align: center;
    white-space: nowrap; overflow: hidden; text-overflow: ellipsis;
    width: 100%;
  }
  .footer {
    margin-top: auto; padding-top: 40px;
    font-size: 11px; color: $sub; text-align: center;
  }
</style>
</head>
<body>
  <div class="brand">NU<span>L</span>L</div>
  <div class="tag">quiet, clean browsing</div>

  <div class="search-wrap">
    <form action="https://null.search/" method="GET">
      <input class="search-input" type="text" name="q" placeholder="Search the web..." autocomplete="off" />
    </form>
  </div>

  <div class="shortcuts">
$shortcutHtml
  </div>

  <div class="footer">No feed. No tracking. Just the web.</div>
</body>
</html>
""".trimIndent()
    }

    private fun escape(s: String): String = s
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
        .replace("'", "&#39;")
}
