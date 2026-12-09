/* Apex Hide Element: activated from the browser's 3-dot menu ("Hide
 * element") — no persistent chip is shown while browsing. Picking shows
 * a temporary chip (tap again to cancel; after a hide, tap to undo).
 * Selectors are stored in extension storage and re-applied on every
 * visit via an injected style element.
 */
(function () {
  'use strict';

  // torproxy.js may inject this script as a delivery fallback when the
  // page was loaded before the extension was enabled; never register
  // the picker listeners twice in the same frame.
  if (window.__apexHideElementLoaded) return;
  window.__apexHideElementLoaded = true;

  const STORE_KEY = 'apexHiddenSelectors';
  const STYLE_ID = 'apex-user-hidden';
  const chipCss = 'position:fixed;left:12px;bottom:calc(12px + env(safe-area-inset-bottom));' +
    'z-index:2147483647;background:rgba(17,19,24,.88);color:#fff;border:1px solid rgba(255,255,255,.3);' +
    'border-radius:999px;padding:8px 14px;font:500 13px system-ui,sans-serif;' +
    'box-shadow:0 4px 16px rgba(0,0,0,.4);cursor:pointer;touch-action:manipulation';

  let hiddenByHost = {};
  let mode = 'idle'; // idle | picking | undo
  let picking = false;
  let lastToggle = 0;
  let chip = null;
  // Stored selectors load asynchronously in init(); a pick/undo that
  // lands before that resolves would save() an (almost) empty map over
  // the previously stored selectors. Gate mutations on the load.
  let storageLoaded = false;
  let storageReady = null; // Promise, never rejects (set in init)
  function whenLoaded(task) {
    if (storageLoaded || !storageReady) {
      task();
      return;
    }
    storageReady.then(task);
  }

  function hostKey() {
    return location.hostname.toLowerCase();
  }

  function selectorsForHost() {
    return hiddenByHost[hostKey()] || [];
  }

  function applyStyle() {
    let style = document.getElementById(STYLE_ID);
    // Defense in depth: only well-formed selector strings may reach the
    // stylesheet text, even if stored data was corrupted/tampered with.
    const selectors = selectorsForHost().filter(
      (s) => typeof s === 'string' && s.length > 0 && s.length <= 500 &&
        !/[{}<>\n\r]/.test(s)
    );
    if (!selectors.length) {
      if (style) style.remove();
      return;
    }
    if (!style) {
      style = document.createElement('style');
      style.id = STYLE_ID;
      (document.head || document.documentElement).appendChild(style);
    }
    style.textContent = selectors.map((s) => s + '{display:none!important}').join('\n');
  }

  function save() {
    try {
      browser.storage.local.set({ [STORE_KEY]: hiddenByHost }).catch(() => {});
    } catch (e) { /* storage unavailable */ }
  }

  function cssEscapeIdent(value) {
    // Prefer the native CSS.escape: a naive backslash-prefix produces
    // wrong selectors for identifiers starting with a digit or "-"
    // ("\123abc" is a hex escape, not the literal id), which made
    // hide rules for such elements match nothing (or the wrong node).
    if (typeof CSS !== 'undefined' && CSS && typeof CSS.escape === 'function') {
      return CSS.escape(String(value));
    }
    return String(value).replace(/[^a-zA-Z0-9_-]/g, '\\$&')
      .replace(/^([0-9])/, '\\3$1 ');
  }

  function selectorFor(el) {
    if (!el || el === document.body || el === document.documentElement) return null;
    if (el.id) return '#' + cssEscapeIdent(el.id);
    const parts = [];
    let node = el;
    while (node && node !== document.body && parts.length < 5) {
      let part = node.tagName.toLowerCase();
      const classes = Array.from(node.classList || [])
        .filter((c) => /^[a-zA-Z0-9_-]+$/.test(c))
        .slice(0, 3);
      if (classes.length) part += classes.map((c) => '.' + cssEscapeIdent(c)).join('');
      const parent = node.parentElement;
      if (parent) {
        const siblings = Array.from(parent.children).filter((c) => c.tagName === node.tagName);
        if (siblings.length > 1) {
          part += ':nth-of-type(' + (siblings.indexOf(node) + 1) + ')';
        }
      }
      parts.unshift(part);
      node = node.parentElement;
    }
    return parts.join(' > ');
  }

  function showChip(label, sticky) {
    hideChip();
    chip = document.createElement('button');
    chip.style.cssText = chipCss;
    chip.textContent = label;
    // Pointerdown fires reliably for touch in GeckoView content scripts
    // (verified on-device: plain click missed taps); click kept for
    // keyboard/mouse, debounced so one tap toggles exactly once.
    const toggleFromChip = (event) => {
      const now = Date.now();
      if (now - lastToggle < 600) return;
      lastToggle = now;
      if (event) {
        event.preventDefault();
        event.stopPropagation();
      }
      try { console.log('[apex-hideelement] chip toggle mode=' + mode); } catch (e) {}
      if (mode === 'picking') {
        setMode('idle');
      } else if (mode === 'undo') {
        undoLast();
        setMode('idle');
      } else {
        setMode('picking');
      }
    };
    chip.addEventListener('pointerdown', toggleFromChip);
    chip.addEventListener('click', toggleFromChip);
    (document.body || document.documentElement).appendChild(chip);
    if (!sticky) {
      setTimeout(hideChip, 4000);
    }
  }

  function hideChip() {
    if (chip) chip.remove();
    chip = null;
  }

  function setMode(next) {
    mode = next;
    picking = next === 'picking';
    document.documentElement.style.cursor = picking ? 'crosshair' : '';
    if (next === 'idle') {
      hideChip();
      return;
    }
    showChip(
      next === 'picking'
        ? 'Tap an element to hide it · tap again to cancel'
        : 'Hidden on this site · tap to undo last',
      true
    );
  }

  function undoLast() {
    whenLoaded(() => {
      const host = hostKey();
      const current = hiddenByHost[host] || [];
      current.pop();
      hiddenByHost[host] = current;
      save();
      applyStyle();
    });
  }

  // Activated from the browser 3-dot menu via the Shield background page.
  try {
    console.log('[apex-hideelement] content listener registered');
    browser.runtime.onMessage.addListener((message) => {
      console.log('[apex-hideelement] content received ' + JSON.stringify(message));
      if (message && message.type === 'apex-hide-element') {
        setMode('picking');
        // Synchronous ack object: torproxy treats a resolved
        // sendMessage as delivered and stops retrying.
        return { __apexAck: true };
      }
      return undefined;
    });
  } catch (e) { console.log('[apex-hideelement] listener failed ' + e); }

  document.addEventListener('click', (event) => {
    if (mode !== 'picking') return;
    const target = event.target;
    if (!target || target === chip) return;
    event.preventDefault();
    event.stopPropagation();
    const selector = selectorFor(target);
    if (!selector) {
      setMode('idle');
      return;
    }
    try { target.style.setProperty('display', 'none', 'important'); } catch (e) { /* ignore */ }
    whenLoaded(() => {
      const host = hostKey();
      const list = hiddenByHost[host] || [];
      const added = !list.includes(selector);
      if (added) {
        list.push(selector);
        hiddenByHost[host] = list;
        save();
        applyStyle();
      }
      setMode(added ? 'undo' : 'idle');
    });
  }, true);

  function init() {
    // No persistent chip while browsing (menu-triggered only); just
    // re-apply this site's saved hidden selectors.
    const finish = () => {
      storageLoaded = true;
      applyStyle();
    };
    try {
      if (browser.storage && browser.storage.local) {
        const pending = browser.storage.local.get(STORE_KEY);
        storageReady = Promise.resolve(pending).then((res) => {
          // Storage is written only by this script, but validate the
          // shape anyway: a corrupt value must not poison applyStyle()
          // with non-string "selectors".
          const stored = res && res[STORE_KEY];
          if (stored && typeof stored === 'object') {
            hiddenByHost = stored;
          }
        }).catch(() => {}).then(finish);
      } else {
        finish();
      }
    } catch (e) {
      finish();
    }
  }

  if (document.readyState === 'loading') {
    document.addEventListener('DOMContentLoaded', init, { once: true });
  } else {
    init();
  }
})();
