package com.lamsa.agent.control

/**
 * WP-10 browser automation bridge (browser-use style, L6 Web level).
 *
 * Lamsa renders target pages in an off-screen [android.webkit.WebView] and drives them with the
 * scripts below: first number every interactable element ([numberingScript]), let the model pick
 * an index, then click / type / read through the remaining scripts. All scripts are plain
 * JavaScript strings so they are unit-testable without an Android device.
 */
object WebAutomationBridge {

    /** Must be evaluated before any element interaction: defines window.__lamsaDom(). */
    const val JS_PREFIX = "window.__lamsaDom && window.__lamsaDom()"

    /**
     * Numbers every visible, interactable element (buttons, links, inputs, selects, textareas,
     * ARIA buttons, onclick handlers, summary, labelled controls), tags them with
     * `data-lamsa-idx` and returns a JSON inventory. Mirrors the SoM numbering used for L4 vision.
     */
    fun numberingScript(maxElements: Int = 100): String = """
        (function(){
          if (!window.__lamsaDom) {
            window.__lamsaNodes = [];
            window.__lamsaDom = function(){ return JSON.stringify(window.__lamsaNodes); };
          }
          var selector = 'a[href], button, input, select, textarea, [role=button], [onclick], summary, label[for]';
          var all = document.querySelectorAll(selector);
          var inventory = [];
          var idx = 0;
          for (var i = 0; i < all.length && idx < $maxElements; i++) {
            var el = all[i];
            var rect = el.getBoundingClientRect();
            if (rect.width <= 0 || rect.height <= 0) continue;
            if (el.offsetParent === null && getComputedStyle(el).position !== 'fixed') continue;
            var style = getComputedStyle(el);
            if (style.visibility === 'hidden' || style.display === 'none') continue;
            var type = el.tagName.toLowerCase();
            if (type === 'input') type = el.getAttribute('type') || 'text';
            var text = (el.innerText || el.value || el.getAttribute('aria-label') || el.getAttribute('title') || '').trim();
            text = text.length > 120 ? text.substring(0, 120) + '…' : text;
            el.setAttribute('data-lamsa-idx', idx);
            window.__lamsaNodes[idx] = el;
            inventory.push({ n: idx, tag: type, type: (el.getAttribute('type') || ''), text: text, href: el.href || '' });
            idx++;
          }
          return JSON.stringify(inventory);
        })();
    """.trimIndent()

    /** Clicks the element numbered [index] (button/link/role=button). */
    fun clickScript(index: Int): String = """
        (function(){
          var el = window.__lamsaNodes && window.__lamsaNodes[$index];
          if (!el) return JSON.stringify({ ok: false, error: 'element $index not found' });
          el.scrollIntoView({ block: 'center' });
          el.click();
          return JSON.stringify({ ok: true, clicked: $index });
        })();
    """.trimIndent()

    /**
     * Types [text] into the input numbered [index], dispatching input + change events so reactive
     * frameworks (React/Vue) notice the value.
     */
    fun typeScript(index: Int, text: String): String {
        val escaped = text
            .replace("\\", "\\\\")
            .replace("'", "\\'")
            .replace("\"", "\\\"")
            .replace("\n", "\\n")
            .replace("\r", "")
        return """
            (function(){
              var el = window.__lamsaNodes && window.__lamsaNodes[$index];
              if (!el) return JSON.stringify({ ok: false, error: 'element $index not found' });
              el.focus();
              el.value = '$escaped';
              el.dispatchEvent(new Event('input', { bubbles: true }));
              el.dispatchEvent(new Event('change', { bubbles: true }));
              return JSON.stringify({ ok: true, typed: $index });
            })();
        """.trimIndent()
    }

    /** Reads the visible text of element [index], or the whole page body when null. */
    fun readScript(index: Int? = null): String = """
        (function(){
          var out;
          if ($index === null) {
            out = document.body ? document.body.innerText : '';
          } else {
            var el = window.__lamsaNodes && window.__lamsaNodes[$index];
            if (!el) return JSON.stringify({ ok: false, error: 'element $index not found' });
            out = el.innerText || el.value || '';
          }
          if (out.length > 4000) out = out.substring(0, 4000) + '…';
          return JSON.stringify({ ok: true, text: out });
        })();
    """.trimIndent()
}
