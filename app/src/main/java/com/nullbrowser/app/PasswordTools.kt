package com.nullbrowser.app

/**
 * JavaScript injected into pages for password saving and autofill.
 * Saving is best-effort: it reads login fields at submit/click time and reports them
 * to the native bridge. Saved passwords are only ever pushed into matching sites
 * from native code; pages cannot read the vault.
 */
object PasswordTools {
    const val BRIDGE_NAME = "NullVault"

    /** Normalize a user-entered or parsed host for comparison. */
    fun normalizeSite(site: String): String =
        site.trim().lowercase()
            .removePrefix("https://")
            .removePrefix("http://")
            .substringBefore('/')
            .substringBefore(':')
            .removePrefix("www.")

    fun siteMatches(savedSite: String, host: String): Boolean {
        val s = normalizeSite(savedSite)
        val h = normalizeSite(host)
        if (s.isBlank() || h.isBlank()) return false
        return h == s || h.endsWith(".$s") || s.endsWith(".$h")
    }

    const val CAPTURE_JS = """(function() {
  if (window.__nullPwHooked) return;
  window.__nullPwHooked = true;
  var lastSent = 0;
  function visible(el) {
    return !!(el && (el.offsetWidth || el.offsetHeight || el.getClientRects().length));
  }
  function capture() {
    var now = Date.now();
    if (now - lastSent < 1200) return;
    var pws = document.querySelectorAll('input[type=password]');
    for (var i = 0; i < pws.length; i++) {
      var pw = pws[i];
      if (!visible(pw)) continue;
      var val = pw.value || '';
      if (!val) continue;
      var scope = pw.form || document;
      var inputs = scope.querySelectorAll('input');
      var user = '';
      for (var j = 0; j < inputs.length; j++) {
        var el = inputs[j];
        if (el === pw) break;
        var t = (el.type || 'text').toLowerCase();
        if ((t === 'text' || t === 'email' || t === 'tel') && visible(el) && el.value) {
          user = el.value;
        }
      }
      lastSent = now;
      try {
        NullVault.onLoginSubmit(JSON.stringify({ username: user, password: val }));
      } catch (e) {}
      return;
    }
  }
  document.addEventListener('submit', function() { capture(); }, true);
  document.addEventListener('click', function(e) {
    var t = e.target;
    if (!t || !t.closest) return;
    var btn = t.closest('button, input[type=submit], [role=button]');
    if (!btn) return;
    var txt = ((btn.innerText || btn.value || '') + '').toLowerCase();
    var submit = (btn.type || '').toLowerCase() === 'submit';
    var inPwForm = btn.form && btn.form.querySelector('input[type=password]');
    var loginWord = /log\s*in|sign\s*in|continue|next|submit|enter/.test(txt);
    if (submit || inPwForm || loginWord) capture();
  }, true);
  document.addEventListener('keydown', function(e) {
    if (e.key === 'Enter' && e.target && e.target.tagName === 'INPUT') capture();
  }, true);
  window.addEventListener('pageshow', function() { lastSent = 0; }, true);
})();"""

    private const val AUTOFILL_JS = """function(creds) {
  if (!creds || !creds.length) return;
  function visible(el) {
    return !!(el && (el.offsetWidth || el.offsetHeight || el.getClientRects().length));
  }
  function setVal(el, v) {
    try {
      var proto = el.tagName === 'TEXTAREA' ? HTMLTextAreaElement.prototype : HTMLInputElement.prototype;
      var desc = Object.getOwnPropertyDescriptor(proto, 'value');
      if (desc && desc.set) desc.set.call(el, v); else el.value = v;
    } catch (e) { el.value = v; }
    el.dispatchEvent(new Event('input', { bubbles: true }));
    el.dispatchEvent(new Event('change', { bubbles: true }));
  }
  var pws = document.querySelectorAll('input[type=password]');
  for (var i = 0; i < pws.length; i++) {
    var pw = pws[i];
    if (!visible(pw) || pw.value) continue;
    var scope = pw.form || document;
    var inputs = scope.querySelectorAll('input');
    var userEl = null;
    for (var j = 0; j < inputs.length; j++) {
      var el = inputs[j];
      if (el === pw) break;
      var t = (el.type || 'text').toLowerCase();
      if ((t === 'text' || t === 'email' || t === 'tel') && visible(el)) userEl = el;
    }
    var chosen = null;
    if (userEl && userEl.value) {
      for (var k = 0; k < creds.length; k++) {
        if (creds[k].u === userEl.value) { chosen = creds[k]; break; }
      }
      if (!chosen) continue;
    } else {
      chosen = creds[0];
    }
    if (userEl && !userEl.value && chosen.u) setVal(userEl, chosen.u);
    setVal(pw, chosen.p);
    break;
  }
}"""

    fun autofillJs(credsJson: String): String = "($AUTOFILL_JS)($credsJson);"
}
