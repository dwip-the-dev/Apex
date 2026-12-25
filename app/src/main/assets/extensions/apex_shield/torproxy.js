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

  // The native side sends already-validated values, but never trust the
  // port blindly: a corrupt/legacy config must still land on a sane SOCKS
  // endpoint instead of a nonsensical host/port pair.
  function safeHost() {
    const h = config && config.host;
    if (typeof h === 'string') {
      const trimmed = h.trim();
      if (trimmed.length > 0 && trimmed.length <= 253 &&
          /^[a-zA-Z0-9.\-:[\]]+$/.test(trimmed)) {
        return trimmed;
      }
    }
    return '127.0.0.1';
  }

  function safePort() {
    const portNum = parseInt(config && config.port, 10);
    return (portNum >= 1 && portNum <= 65535) ? portNum : 9050;
  }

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
      host: safeHost(),
      port: safePort(),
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
          value: {
            proxyType: 'socks',
            socksVersion: 5,
            host: safeHost(),
            port: safePort(),
            proxyDNS: true
          }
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

  // ---- Menu action forwarding (apex-hide-element / apex-autofill) ----
  // The old path queried the active tab once and fired a single
  // sendMessage, logging and dropping failures. That silently no-ops
  // whenever the content script is not (yet) listening: the page is
  // still loading, the tab was loaded before the extension was
  // (re)installed/enabled, or the query came back empty. Delivery is
  // idempotent on the receiving side (the picker simply re-enters
  // picking mode; the autofill panel refuses to open twice), so retry
  // aggressively and, as a last resort, inject the content script into
  // the active tab and send once more. The content scripts guard
  // against double injection, so the fallback cannot double-register.
  const FORWARD_FILES = {
    'apex-hide-element': 'hideelement.js',
    'apex-autofill': 'formhelper.js'
  };
  const forwardInFlight = new Set();

  function queryActiveTabs() {
    const queries = [
      { active: true, currentWindow: true },
      { active: true, lastFocusedWindow: true },
      { active: true }
    ];
    const attempt = (index) => {
      if (index >= queries.length) return Promise.resolve([]);
      let queried;
      try {
        queried = browser.tabs.query(queries[index]);
      } catch (e) {
        return attempt(index + 1);
      }
      if (queried && queried.then) {
        return queried.then(
          (tabs) => (tabs && tabs.length ? tabs : attempt(index + 1)),
          () => attempt(index + 1)
        );
      }
      if (Array.isArray(queried)) {
        return queried.length ? Promise.resolve(queried) : attempt(index + 1);
      }
      return attempt(index + 1);
    };
    return attempt(0);
  }

  function sendToTabs(tabs, type, tag) {
    // Resolves true when at least one tab accepted the message. A
    // resolved sendMessage means a listener exists in that tab (our
    // content scripts answer with an ack object); a rejection means
    // "Could not establish connection. Receiving end does not exist."
    return new Promise((resolve) => {
      let remaining = tabs.length;
      let delivered = false;
      if (!remaining) {
        resolve(false);
        return;
      }
      const settle = (ok) => {
        if (ok) delivered = true;
        remaining--;
        if (remaining <= 0) resolve(delivered);
      };
      tabs.forEach((tab) => {
        let pending;
        try {
          pending = browser.tabs.sendMessage(tab.id, { type: type });
        } catch (e) {
          console.log(tag + ' send threw tab=' + tab.id + ' error=' + e);
          settle(false);
          return;
        }
        if (pending && pending.then) {
          pending.then(
            () => settle(true),
            (error) => {
              console.log(tag + ' send failed tab=' + tab.id + ' error=' + error);
              settle(false);
            }
          );
        } else {
          settle(true);
        }
      });
    });
  }

  function forwardTypeToActiveTab(type) {
    const tag = type === 'apex-autofill' ? '[apex-autofill]' : '[apex-hideelement]';
    if (forwardInFlight.has(type)) {
      console.log(tag + ' forward already in flight; ignoring duplicate');
      return;
    }
    forwardInFlight.add(type);
    console.log(tag + ' background received request; hasProxyApi=' + hasProxyApi);
    const gaps = [250, 350, 600, 800, 1200, 1600];
    let attempts = 0;
    let lastTabs = null;
    let timer = null;

    const finish = () => {
      forwardInFlight.delete(type);
      if (timer) clearTimeout(timer);
      timer = null;
    };

    const injectFallback = () => {
      const file = FORWARD_FILES[type];
      const tabs = lastTabs;
      if (!file || !browser.tabs.executeScript || !tabs || !tabs.length) {
        console.log(tag + ' no fallback available (file=' + file + ')');
        finish();
        return;
      }
      console.log(tag + ' injecting ' + file + ' into active tab(s), then resending');
      let remaining = tabs.length;
      let injectedAny = false;
      const afterInject = () => {
        remaining--;
        if (remaining > 0) return;
        if (!injectedAny) {
          finish();
          return;
        }
        sendToTabs(tabs, type, tag).then((ok) => {
          console.log(tag + ' post-inject delivery=' + ok);
          finish();
        });
      };
      tabs.forEach((tab) => {
        let pending;
        try {
          pending = browser.tabs.executeScript(tab.id, { file: file });
        } catch (e) {
          console.log(tag + ' executeScript threw tab=' + tab.id + ' error=' + e);
          afterInject();
          return;
        }
        if (pending && pending.then) {
          pending.then(
            () => { injectedAny = true; afterInject(); },
            (error) => {
              console.log(tag + ' executeScript failed tab=' + tab.id + ' error=' + error);
              afterInject();
            }
          );
        } else {
          injectedAny = true;
          afterInject();
        }
      });
    };

    const scheduleRetry = () => {
      if (attempts > gaps.length) {
        injectFallback();
        return;
      }
      const wait = gaps[attempts - 1];
      timer = setTimeout(trySend, wait);
    };

    const trySend = () => {
      attempts++;
      queryActiveTabs().then((tabs) => {
        lastTabs = tabs;
        if (!tabs || !tabs.length) {
          console.log(tag + ' no active tab (attempt ' + attempts + ')');
          scheduleRetry();
          return;
        }
        console.log(tag + ' active tabs=' + JSON.stringify(tabs.map((tab) => tab.id)) +
          ' (attempt ' + attempts + ')');
        sendToTabs(tabs, type, tag).then((ok) => {
          if (ok) {
            console.log(tag + ' delivered on attempt ' + attempts);
            finish();
          } else {
            scheduleRetry();
          }
        });
      }).catch((error) => {
        console.log(tag + ' tab query failed (attempt ' + attempts + ') error=' + error);
        scheduleRetry();
      });
    };

    trySend();
  }

  try {
    const port = browser.runtime.connectNative('apex-tor');
    port.onMessage.addListener((message) => {
      if (!message || typeof message !== 'object') return;
      if (message.type === 'apex-hide-element' || message.type === 'apex-autofill') {
        // Forward to the active tab's content script (hideelement.js for
        // apex-hide-element, formhelper.js for apex-autofill). Message
        // shape stays {type: <same>} for backward compatibility.
        forwardTypeToActiveTab(message.type);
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
