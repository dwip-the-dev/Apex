/* Apex Tor proxy bridge: receives the Tor configuration from the app over
 * a native-messaging port ("apex-tor") and, when the proxy API exists in
 * this GeckoView, routes requests through the SOCKS endpoint with a
 * per-site username so Tor builds a separate circuit per site
 * (IsolateSOCKSAuth semantics, mirroring tor/TorConfig.kt).
 *
 * Everything is defensive: if browser.proxy is unavailable in this
 * engine, this script does nothing and the app's global GeckoView SOCKS
 * preferences keep routing traffic (without per-site isolation).
 */
(function () {
  'use strict';

  if (typeof browser === 'undefined' || !browser.runtime) {
    return;
  }
  const hasProxyApi = !!browser.proxy;

  const MULTI_LABEL_SUFFIXES = new Set([
    'co.uk', 'org.uk', 'ac.uk', 'com.au', 'net.au', 'org.au',
    'co.jp', 'com.br', 'co.nz', 'com.cn', 'co.kr', 'com.tw',
    'co.in', 'com.mx', 'com.sg', 'com.hk', 'co.za', 'com.pl', 'com.tr',
    'gov.uk',
    // Public-suffix hosting domains: each project site is its own site.
    'github.io', 'gitlab.io', 'netlify.app', 'vercel.app', 'pages.dev'
  ]);

  let config = null;

  function hostOf(url) {
    try {
      return new URL(url).hostname.toLowerCase().replace(/\.$/, '');
    } catch (e) {
      return '';
    }
  }

  function registrableDomain(url) {
    const host = hostOf(url);
    if (!host) return '';
    if (host.endsWith('.onion')) return host;
    if (/^[0-9.]+$/.test(host)) return host;
    const labels = host.split('.').filter(Boolean);
    if (labels.length <= 2) return host;
    const lastTwo = labels.slice(-2).join('.');
    if (MULTI_LABEL_SUFFIXES.has(lastTwo)) {
      return labels.slice(-3).join('.');
    }
    return lastTwo;
  }

  function isolationUsername(url) {
    const root = registrableDomain(url) || 'unknown';
    let hash = 2166136261;
    for (let i = 0; i < root.length; i++) {
      // Mask to a byte, matching TorConfig.isolationUsername (Kotlin
      // hashes c.code & 0xFF per char) so identities agree.
      hash ^= root.charCodeAt(i) & 0xFF;
      hash = Math.imul(hash, 16777619);
    }
    // Unsigned base36, matching TorConfig.isolationUsername.
    return 'apex-' + (hash >>> 0).toString(36);
  }

  function topLevelUrlFor(details) {
    // A main-frame request IS the top-level navigation: its own URL is
    // the site identity, whatever the per-tab map still holds.
    if (details.type === 'main_frame') {
      return details.url || '';
    }
    try {
      // background.js exposes its per-tab main-URL map on window.
      const tabMainUrls = (typeof window !== 'undefined' && window.__apexTabMainUrls) || null;
      if (details.tabId >= 0 && tabMainUrls) {
        const main = tabMainUrls.get(details.tabId);
        if (main) return main;
      }
    } catch (e) { /* fall through to the shared identity below */ }
    // Subresource with no known top-level URL: use one shared identity.
    // Never the subresource's own URL — that would mint a fresh circuit
    // per embedded resource and leak which third parties are embedded.
    return 'apex-shared';
  }

  function handleProxyRequest(details) {
    if (!config || !config.enabled) {
      // NEVER return {type: 'direct'}: that would bypass the global
      // GeckoView SOCKS prefs and fail open. Returning undefined defers
      // to the global proxy configuration (Tor, when Tor is on).
      return undefined;
    }
    const info = {
      type: 'socks',
      host: config.host || '127.0.0.1',
      port: config.port || 9050,
      proxyDNS: true
    };
    if (config.isolate) {
      info.username = isolationUsername(topLevelUrlFor(details));
    }
    // Fail closed: repeat the SOCKS endpoint so proxy failover stays on
    // SOCKS instead of reaching a direct connection when the daemon is
    // unreachable (verified on-device). The browser-defined fallback is
    // also SOCKS (global prefs with failover_direct=false, plus
    // applyGlobalProxy below).
    return [info, info, info];
  }

  function applyGlobalProxy() {
    if (!hasProxyApi || !browser.proxy.settings) return;
    const settings = browser.proxy.settings;
    try {
      if (config && config.enabled) {
        const pending = settings.set({
          proxyType: 'socks5',
          host: config.host || '127.0.0.1',
          port: config.port || 9050,
          proxyDNS: true
        });
        if (pending && pending.catch) pending.catch(() => {});
      } else if (settings.clear) {
        const pending = settings.clear({});
        if (pending && pending.catch) pending.catch(() => {});
      }
    } catch (e) { /* settings API unavailable: onRequest still applies */ }
  }

  function applyListener() {
    if (!hasProxyApi) {
      applyGlobalProxy();
      return;
    }
    try {
      browser.proxy.onRequest.removeListener(handleProxyRequest);
    } catch (e) { /* not registered yet */ }
    if (config && config.enabled) {
      try {
        const pending = browser.proxy.onRequest.addListener(handleProxyRequest, {
          urls: ['<all_urls>']
        });
        if (pending && pending.catch) pending.catch(() => {});
      } catch (e) { /* proxy API present but unusable: global route stands */ }
    }
    applyGlobalProxy();
  }

  try {
    const port = browser.runtime.connectNative('apex-tor');
    port.onMessage.addListener((message) => {
      if (!message || typeof message !== 'object') return;
      if (message.type === 'apex-hide-element' || message.type === 'apex-autofill') {
        // Forward to the active tab's content script (hideelement.js for
        // apex-hide-element, formhelper.js for apex-autofill).
        const forwardType = message.type;
        const tag = forwardType === 'apex-autofill' ? '[apex-autofill]' : '[apex-hideelement]';
        console.log(tag + ' background received request; hasProxyApi=' + hasProxyApi);
        try {
          const done = (tabs) => {
            console.log(tag + ' active tabs=' + JSON.stringify((tabs || []).map((tab) => tab.id)));
            (tabs || []).forEach((tab) => {
            try {
              const pending = browser.tabs.sendMessage(tab.id, { type: forwardType });
              if (pending && pending.catch) pending.catch((error) => console.log(tag + ' send failed tab=' + tab.id + ' error=' + error));
            } catch (e) { console.log(tag + ' send threw tab=' + tab.id + ' error=' + e); }
            });
          };
          const queried = browser.tabs.query({ active: true, currentWindow: true });
          if (queried && queried.then) queried.then(done).catch(() => {});
          else if (Array.isArray(queried)) done(queried);
        } catch (e) { /* tabs API unavailable */ }
        return;
      }
      config = message;
      applyListener();
    });
    port.onDisconnect.addListener(() => {
      config = null;
      applyListener();
    });
  } catch (e) {
    /* Native bridge unavailable: nothing to do. */
  }
})();
