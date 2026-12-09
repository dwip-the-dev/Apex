/* Apex Force Dark: Dark-Reader-lite for sites without a dark theme.
 *
 * Runs only when the page renders in a dark color scheme (system dark, or
 * Apex's forced-dark runtime preference) yet the page itself is still light.
 * Light surfaces are repainted dark and dark text is repainted light via
 * inline styles; media elements are left untouched. Re-runs (debounced) on
 * DOM changes so SPA navigations stay dark.
 */
(function () {
  'use strict';

  const DARK_BG = '#14161a';
  const LIGHT_FG = '#e8eaed';
  const MAX_ELEMENTS = 1000;
  const processed = typeof WeakSet !== 'undefined'
    ? new WeakSet()
    : { has: () => false, add: () => {} };

  function parseColor(css) {
    if (!css) return null;
    const parts = css.match(/[\d.]+/g);
    if (!parts || parts.length < 3) return null;
    return {
      r: parseFloat(parts[0]),
      g: parseFloat(parts[1]),
      b: parseFloat(parts[2]),
      a: parts.length > 3 ? parseFloat(parts[3]) : 1
    };
  }

  function luminance(p) {
    return (0.2126 * p.r + 0.7152 * p.g + 0.0722 * p.b) / 255;
  }

  function isLightColor(css) {
    const p = parseColor(css);
    return !!p && p.a > 0.05 && luminance(p) > 0.62;
  }

  function isDarkText(css) {
    const p = parseColor(css);
    return !!p && p.a > 0.05 && luminance(p) < 0.35;
  }

  function apply() {
    try {
      if (!window.matchMedia('(prefers-color-scheme: dark)').matches) return;
      const root = document.documentElement;
      const body = document.body;
      if (!root) return;
      const rootLight = isLightColor(getComputedStyle(root).backgroundColor);
      const bodyLight = body ? isLightColor(getComputedStyle(body).backgroundColor) : false;
      if (!rootLight && !bodyLight) return;

      root.style.setProperty('color-scheme', 'dark', 'important');
      root.style.setProperty('background-color', DARK_BG, 'important');
      if (body) {
        body.style.setProperty('background-color', DARK_BG, 'important');
        body.style.setProperty('color', LIGHT_FG, 'important');
      }

      let count = 0;
      const selector = 'div,section,article,header,footer,nav,main,aside,p,li,td,th,' +
        'span,a,button,input,textarea,select,label,h1,h2,h3,h4,h5,h6,table,tr,' +
        'form,fieldset,legend,blockquote,pre,code';
      document.querySelectorAll(selector).forEach((el) => {
        // The cap bounds NEW elements restyled per pass; already-processed
        // elements are still re-checked (pages restyle constantly) but do
        // not permanently starve every element past the first thousand
        // in document order.
        if (!processed.has(el) && count >= MAX_ELEMENTS) return;
        const cs = getComputedStyle(el);
        const isNew = !processed.has(el);
        if (isLightColor(cs.backgroundColor)) {
          el.style.setProperty('background-color', DARK_BG, 'important');
        }
        if (isDarkText(cs.color)) {
          el.style.setProperty('color', LIGHT_FG, 'important');
        }
        if (isNew) {
          processed.add(el);
          count++;
        }
      });
    } catch (e) {
      /* Forced dark is best-effort; never break the page. */
    }
  }

  let timer = null;
  function schedule() {
    if (timer) clearTimeout(timer);
    timer = setTimeout(apply, 250);
  }

  function observe() {
    try {
      new MutationObserver(schedule).observe(document.documentElement, {
        childList: true,
        subtree: true
      });
    } catch (e) { /* ignore */ }
  }

  if (document.readyState === 'loading') {
    document.addEventListener('DOMContentLoaded', () => {
      apply();
      observe();
    }, { once: true });
  } else {
    apply();
    observe();
  }
})();
