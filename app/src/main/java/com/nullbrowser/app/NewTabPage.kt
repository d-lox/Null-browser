package com.nullbrowser.app

object NewTabPage {
    fun html(isDark: Boolean): String {
        val bg = if (isDark) "#121212" else "#F5F5F5"
        val fg = if (isDark) "#F2F2F2" else "#1A1A1A"
        val sub = if (isDark) "#A8A8A8" else "#666666"
        val card = if (isDark) "#1E1E1E" else "#FFFFFF"
        val border = if (isDark) "#2E2E2E" else "#DDDDDD"
        val accent = "#7CB342"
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
  body {
    margin: 0; padding: 28px 20px 40px;
    font-family: -apple-system, Roboto, 'Segoe UI', sans-serif;
    background: $bg; color: $fg;
    min-height: 100vh;
    display: flex; flex-direction: column; align-items: center;
  }
  .brand {
    margin-top: 10vh;
    font-size: 36px; font-weight: 300; letter-spacing: 4px;
    color: $fg;
  }
  .brand span { color: $accent; }
  .tag {
    margin-top: 8px; font-size: 13px; color: $sub; letter-spacing: 1px;
  }
  .search-wrap {
    margin-top: 36px; width: 100%; max-width: 560px;
  }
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
  .label { color: $sub; text-align: center; white-space: nowrap; overflow: hidden; text-overflow: ellipsis; width: 100%; }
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
    <form action="https://duckduckgo.com/" method="GET">
      <input class="search-input" type="text" name="q" placeholder="Search privately..." autocomplete="off" />
    </form>
  </div>

  <div class="shortcuts">
    <a class="shortcut" href="https://duckduckgo.com/">
      <div class="icon">D</div><div class="label">DuckDuckGo</div>
    </a>
    <a class="shortcut" href="https://en.wikipedia.org/">
      <div class="icon">W</div><div class="label">Wikipedia</div>
    </a>
    <a class="shortcut" href="https://news.ycombinator.com/">
      <div class="icon">H</div><div class="label">Hacker News</div>
    </a>
    <a class="shortcut" href="https://github.com/">
      <div class="icon">G</div><div class="label">GitHub</div>
    </a>
    <a class="shortcut" href="https://www.reddit.com/">
      <div class="icon">R</div><div class="label">Reddit</div>
    </a>
    <a class="shortcut" href="https://www.youtube.com/">
      <div class="icon">Y</div><div class="label">YouTube</div>
    </a>
    <a class="shortcut" href="https://mail.proton.me/">
      <div class="icon">P</div><div class="label">Proton Mail</div>
    </a>
    <a class="shortcut" href="https://developer.mozilla.org/">
      <div class="icon">M</div><div class="label">MDN</div>
    </a>
  </div>

  <div class="footer">No feed. No tracking. Just the web.</div>
</body>
</html>
""".trimIndent()
    }
}
