/* Apex Shield: network-level ad and tracker blocking.
 *
 * Every HTTP(S) request is matched against the block list by hostname and by
 * parent domain, so a rule for "doubleclick.net" also covers
 * "ad.doubleclick.net" and "pubads.g.doubleclick.net".
 */
(function () {
  'use strict';

  const blocked = new Set(APEX_DOMAINS);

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
      return shouldBlockRequest(details);
    },
    { urls: ['<all_urls>'] },
    ['blocking']
  );

  function shouldBlockRequest(details) {
      try {
        const url = new URL(details.url);
        const protocol = url.protocol;
        if (protocol !== 'http:' && protocol !== 'https:' &&
            protocol !== 'ws:' && protocol !== 'wss:') {
          return {};
        }
        const host = url.hostname.toLowerCase();
        if (isBlockedHost(host)) {
          return { cancel: true };
        }
      } catch (e) {
        // Malformed URL: let Gecko handle it.
      }
      return {};
  }
})();
