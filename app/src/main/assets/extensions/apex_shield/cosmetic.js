/* Apex Shield cosmetic filtering: receives the per-site CSS assembled by
 * the background engine and inserts it as early as possible. */
(function () {
  'use strict';
  if (typeof browser === 'undefined' || !browser.runtime || !browser.runtime.onMessage) {
    return;
  }
  browser.runtime.onMessage.addListener((message) => {
    if (!message || message.type !== 'apex-cosmetic' || !message.css) return;
    try {
      let style = document.getElementById('apex-shield-cosmetic');
      if (!style) {
        style = document.createElement('style');
        style.id = 'apex-shield-cosmetic';
        style.type = 'text/css';
      }
      style.textContent = message.css;
      const parent = document.head || document.documentElement;
      if (parent) parent.appendChild(style);
    } catch (e) {
      /* Cosmetic hiding is best-effort; never break the page. */
    }
  });
})();
