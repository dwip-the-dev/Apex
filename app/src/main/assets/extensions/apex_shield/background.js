/* Apex Shield: network-level ad and tracker blocking.
 *
 * Every HTTP(S) request is matched against the block list by hostname and by
 * parent domain, so a rule for "doubleclick.net" also covers
 * "ad.doubleclick.net" and "pubads.g.doubleclick.net".
 */
(function () {
  'use strict';

  const blocked = new Set(APEX_DOMAINS);
  let allowedHosts = new Set();
  let protectionEnabled = true;
  let settingsVersion = 0;

  function isAllowedHost(host) {
    let candidate = host;
    while (candidate) {
      if (allowedHosts.has(candidate)) return true;
      const dot = candidate.indexOf('.');
      if (dot < 0) return false;
      candidate = candidate.slice(dot + 1);
    }
    return false;
  }

  function loadNativeSettings() {
    const requestVersion = ++settingsVersion;
    Promise.all([
      browser.runtime.sendNativeMessage('apex_shield', { type: 'getAllowlist' }),
      browser.runtime.sendNativeMessage('apex_shield', { type: 'isShieldEnabled' })
    ]).then(function (results) {
      if (requestVersion !== settingsVersion) return;
      const allowlist = results[0] && results[0].hosts;
      if (Array.isArray(allowlist)) allowedHosts = new Set(allowlist);
      if (results[1] && typeof results[1].enabled === 'boolean') {
        protectionEnabled = results[1].enabled;
      }
    }).catch(function () {
      // Keep blocking enabled if native preferences are temporarily unavailable.
    });
  }

  loadNativeSettings();
  browser.runtime.onMessage.addListener(function (message) {
    if (message && message.type === 'refreshSettings') loadNativeSettings();
  });

  // Never block requests to the page's own origin or to local/development hosts.
  function isLocal(host) {
    return host === 'localhost' ||
      host === '127.0.0.1' ||
      host === '::1' ||
      host.endsWith('.local');
  }

  function isBlockedHost(host) {
    if (!host || isLocal(host)) return false;
    let candidate = host;
    // Walk up the domain labels: a.b.c.example.com -> example.com
    while (candidate) {
      if (blocked.has(candidate)) return true;
      const dot = candidate.indexOf('.');
      if (dot < 0) return false;
      candidate = candidate.slice(dot + 1);
    }
    return false;
  }

  browser.webRequest.onBeforeRequest.addListener(
    function (details) {
      try {
        const url = new URL(details.url);
        const protocol = url.protocol;
        if (protocol !== 'http:' && protocol !== 'https:' &&
            protocol !== 'ws:' && protocol !== 'wss:') {
          return {};
        }
        const host = url.hostname.toLowerCase();
        if (protectionEnabled && !isAllowedHost(host) && isBlockedHost(host)) {
          return { cancel: true };
        }
      } catch (e) {
        // Malformed URL: let Gecko handle it.
      }
      return {};
    },
    { urls: ['<all_urls>'] },
    ['blocking']
  );
})();
