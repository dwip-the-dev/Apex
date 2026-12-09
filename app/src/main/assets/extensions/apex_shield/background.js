/* Apex Shield: ABP/uBlock-style filter engine (Brave adblock-rust semantics,
 * implemented for GeckoView's WebExtension webRequest API).
 *
 *-blocking rules come from rules.js, compiled by
 * tools/generate_shield_rules.py from EasyList + EasyPrivacy. Matching
 * honors the parts host-only blocking cannot express: path patterns,
 * resource types, third-party and per-site domain options, @@ exception
 * rules, $important precedence, regex rules and redirect resources.
 * Main-frame navigations are never blocked, which keeps page loads stable.
 */
(function () {
  'use strict';

  const HOST_SET = new Set(APEX_HOSTS);
  const EXCEPTION_HOST_SET = new Set(APEX_EXCEPTION_HOSTS);
  const GENERICHIDE_HOST_SET = new Set(APEX_GENERICHIDE_HOSTS || []);
  const SPECIFICHIDE_HOST_SET = new Set(APEX_SPECIFICHIDE_HOSTS || []);
  const COSMETIC_GENERIC_EXCEPTIONS = new Set(APEX_COSMETIC_GENERIC_EXCEPTIONS);

  function wrapRule(tuple, hostRule) {
    const typeText = tuple[2] || '';
    const tokens = typeText ? typeText.split(',').filter(Boolean) : [];
    return {
      ex: tuple[0] === 1,
      pat: tuple[1] || '',
      typesPos: tokens.filter((t) => t[0] !== '~'),
      typesNeg: tokens.filter((t) => t[0] === '~').map((t) => t.slice(1)),
      tp: tuple[3],
      inc: tuple[4] ? tuple[4].split('|').filter(Boolean) : [],
      exc: tuple[5] ? tuple[5].split('|').filter(Boolean) : [],
      imp: tuple[6] === 1,
      redir: tuple[7] || '',
      hostRule: hostRule,
      re: undefined
    };
  }

  function wrapRules(source, hostRule) {
    const out = {};
    for (const key of Object.keys(source)) {
      out[key] = source[key].map((tuple) => wrapRule(tuple, hostRule));
    }
    return out;
  }

  const HOST_RULES = wrapRules(APEX_HOST_RULES, true);
  const TOKEN_RULES = wrapRules(APEX_TOKEN_RULES, false);
  const tabMainUrls = new Map();
  // Shared with torproxy.js (per-site Tor circuit isolation) — same
  // background page, separate script file.
  try { window.__apexTabMainUrls = tabMainUrls; } catch (e) { /* no window */ }
  // Eviction: cap the map (oldest entry first) so long sessions cannot
  // grow it unboundedly; tabs.onRemoved below drops closed-tab entries.
  const TAB_MAIN_URLS_MAX = 500;
  function rememberTabMainUrl(tabId, url) {
    if (tabId < 0 || !url) return;
    if (!tabMainUrls.has(tabId) && tabMainUrls.size >= TAB_MAIN_URLS_MAX) {
      const oldest = tabMainUrls.keys().next().value;
      if (oldest !== undefined) tabMainUrls.delete(oldest);
    }
    tabMainUrls.set(tabId, url);
  }

  const REDIRECT_FILES = {
    'noop.js': 'noop.js',
    'noopjs': 'noop.js',
    'noop.txt': 'noop.txt',
    'nooptext': 'noop.txt',
    'noopjson': 'noop.txt',
    'noopmp3': 'noop.txt',
    'noopmp3-0.1s': 'noop.txt',
    'noop.css': 'noop.css',
    'blank-mp4': 'blank.mp4',
    '1x1.gif': '1x1.gif',
    '2x2.png': '1x1.gif',
    '32x32.png': '1x1.gif'
  };

  const TYPE_MAP = {
    main_frame: 'document',
    sub_frame: 'subdocument',
    stylesheet: 'stylesheet',
    script: 'script',
    image: 'image',
    font: 'font',
    object: 'object',
    xmlhttprequest: 'xmlhttprequest',
    beacon: 'beacon',
    ping: 'ping',
    media: 'media',
    websocket: 'websocket',
    other: 'other'
  };

  const MULTI_LEVEL_SUFFIXES = new Set([
    'co.uk', 'org.uk', 'ac.uk', 'gov.uk', 'com.au', 'net.au', 'org.au',
    'co.nz', 'com.br', 'com.cn', 'co.jp', 'co.kr', 'com.tw', 'com.mx',
    'com.sg', 'com.hk', 'co.in', 'com.ar', 'com.pl', 'co.za'
  ]);

  function isLocalHost(host) {
    return host === 'localhost' || host === '127.0.0.1' || host === '::1' ||
      host.endsWith('.local');
  }

  function hostSuffixes(host) {
    const labels = host.split('.').filter(Boolean);
    const suffixes = [];
    for (let i = 0; i < labels.length; i++) {
      suffixes.push(labels.slice(i).join('.'));
    }
    return suffixes;
  }

  function hostInSet(set, host) {
    return hostSuffixes(host).some((suffix) => set.has(suffix));
  }

  function registrableDomain(host) {
    if (!host) return '';
    const labels = host.split('.').filter(Boolean);
    if (labels.length <= 2) return host;
    const lastTwo = labels.slice(-2).join('.');
    return MULTI_LEVEL_SUFFIXES.has(lastTwo)
      ? labels.slice(-3).join('.')
      : lastTwo;
  }

  function hostMatchesDomain(host, domain) {
    return host === domain || host.endsWith('.' + domain);
  }

  function parseHost(urlText) {
    if (!urlText) return null;
    try {
      return new URL(urlText).hostname.toLowerCase() || null;
    } catch (e) {
      return null;
    }
  }

  function isThirdParty(requestHost, originHost) {
    if (!originHost) return null;
    if (isLocalHost(requestHost) || isLocalHost(originHost)) {
      return requestHost !== originHost;
    }
    return registrableDomain(requestHost) !== registrableDomain(originHost);
  }

  function matchesOptions(rule, details, originHost) {
    const mapped = TYPE_MAP[details.type] || 'other';
    if (rule.typesPos.length && !rule.typesPos.includes(mapped)) return false;
    if (rule.typesNeg.includes(mapped)) return false;
    if (rule.tp >= 0) {
      const thirdParty = isThirdParty(details._host, originHost);
      if (thirdParty === null) return false;
      if (rule.tp === 1 && !thirdParty) return false;
      if (rule.tp === 0 && thirdParty) return false;
    }
    if (rule.inc.length || rule.exc.length) {
      if (!originHost) return false;
      if (rule.inc.length && !rule.inc.some((d) => hostMatchesDomain(originHost, d))) {
        return false;
      }
      if (rule.exc.some((d) => hostMatchesDomain(originHost, d))) return false;
    }
    return true;
  }

  function escapeChar(c) {
    return c.replace(/[.*+?^${}()|[\]\\]/g, '\\$&');
  }

  function patternToRegExpSource(pat, hostRule) {
    let source = '';
    let p = pat;
    if (hostRule) {
      source = '^[a-z][a-z0-9+.-]*://[^/]*';
    } else if (p.startsWith('||')) {
      source = '^[a-z][a-z0-9+.-]*://[^/]*';
      p = p.slice(2);
    } else if (p.startsWith('|')) {
      source = '^';
      p = p.slice(1);
    }
    let endAnchor = false;
    if (!hostRule && p.endsWith('|')) {
      endAnchor = true;
      p = p.slice(0, -1);
    }
    for (let i = 0; i < p.length; i++) {
      const c = p[i];
      if (c === '*') {
        source += '.*';
      } else if (c === '^') {
        source += '(?:[^a-zA-Z0-9_\\-.%]|$)';
      } else {
        source += escapeChar(c);
      }
    }
    if (endAnchor) source += '$';
    return source;
  }

  function compileRule(rule) {
    if (rule.re !== undefined) return rule.re;
    try {
      // Only full filter patterns may be regexes (/.../). Host-rule
      // remainders are path patterns: "/t/" must match the literal path,
      // never compile to the regex /t/ (which matches any URL with a "t").
      if (!rule.hostRule && rule.pat.length > 1 && rule.pat.startsWith('/') && rule.pat.endsWith('/')) {
        rule.re = new RegExp(rule.pat.slice(1, -1));
      } else {
        rule.re = new RegExp(patternToRegExpSource(rule.pat, rule.hostRule), 'i');
      }
    } catch (e) {
      rule.re = null;
    }
    return rule.re;
  }

  function urlTokens(url) {
    const tokens = new Set();
    const add = (text) => {
      for (const token of String(text).toLowerCase().split(/[^a-z0-9]+/)) {
        if (token) tokens.add(token);
      }
    };
    add(url.hostname);
    add(url.pathname);
    url.searchParams.forEach((value, key) => {
      add(key);
      add(value);
    });
    return tokens;
  }

  function candidateRules(url, host) {
    const out = [];
    for (const suffix of hostSuffixes(host)) {
      const rules = HOST_RULES[suffix];
      if (rules) out.push(...rules);
    }
    const seen = new Set();
    for (const token of urlTokens(url)) {
      const rules = TOKEN_RULES[token];
      if (!rules) continue;
      for (const rule of rules) {
        if (!seen.has(rule)) {
          seen.add(rule);
          out.push(rule);
        }
      }
    }
    const always = TOKEN_RULES[''];
    if (always) out.push(...always);
    return out;
  }

  function actionFor(rule, requestType) {
    let file = rule && rule.redir ? REDIRECT_FILES[rule.redir] : null;
    if (!file && rule && rule.redir) {
      // Unmapped redirect alias: serve a type-appropriate noop resource
      // instead of cancelling (which breaks media/players outright).
      file = requestType === 'image' ? '1x1.gif'
        : requestType === 'stylesheet' ? 'noop.css'
        : requestType === 'script' ? 'noop.js'
        : requestType === 'media' ? 'blank.mp4'
        : 'noop.txt';
    }
    if (file && typeof browser !== 'undefined' && browser.runtime) {
      return { redirectUrl: browser.runtime.getURL('resources/' + file) };
    }
    return { cancel: true };
  }

  // Debouncing (Brave-style): known redirector links are unwrapped straight
  // to their destination on navigation, skipping the tracker hop entirely.
  const DEBOUNCE_RULES = [
    { host: 'google.com', path: '/url', prefix: false, param: 'q' },
    { host: 'duckduckgo.com', path: '/l/', prefix: true, param: 'uddg' },
    { host: 'l.facebook.com', path: '/l.php', prefix: false, param: 'u' },
    { host: 'youtube.com', path: '/redirect', prefix: false, param: 'q' },
    { host: 'out.reddit.com', path: '/', prefix: true, param: 'url' },
    { host: 'linkedin.com', path: '/slink', prefix: false, param: 'url' },
    { host: 'tiktok.com', path: '/link/v2', prefix: false, param: 'target' }
  ];

  function debounceRedirect(url) {
    for (const rule of DEBOUNCE_RULES) {
      const hostMatch = url.hostname === rule.host ||
        url.hostname.endsWith('.' + rule.host);
      if (!hostMatch) continue;
      const pathMatch = rule.prefix
        ? url.pathname.startsWith(rule.path)
        : url.pathname === rule.path;
      if (!pathMatch) continue;
      const target = url.searchParams.get(rule.param);
      if (!target) continue;
      try {
        const decoded = new URL(decodeURIComponent(target));
        if (decoded.protocol === 'http:' || decoded.protocol === 'https:') {
          return decoded.href;
        }
      } catch (e) { /* not a URL: keep the original navigation */ }
    }
    return null;
  }

  // YouTube essential media must never be collateral damage from broad
  // ad/tracker rules. Verified on-device: these requests were cancelled
  // with Shields on (blank player/thumbnails) and worked with Shields off.
  // Keep ad delivery hosts (doubleclick/googlesyndication/pagead) blocked,
  // but allow the actual video file, thumbnails and player runtime.
  function isEssentialYouTubeMedia(url, host) {
    if (host === 'googlevideo.com' || host.endsWith('.googlevideo.com')) {
      return url.pathname === '/videoplayback' || url.pathname.startsWith('/videoplayback');
    }
    if (host === 'ytimg.com' || host.endsWith('.ytimg.com')) {
      return true;
    }
    if (host === 'youtubei.googleapis.com') {
      return url.pathname.startsWith('/youtubei/v1/');
    }
    if ((host === 'youtube.com' || host.endsWith('.youtube.com')) &&
        url.pathname.startsWith('/youtubei/v1/')) {
      // Player metadata/bootstrap is essential; ad-break signalling is not.
      return !url.pathname.startsWith('/youtubei/v1/player/ad_break');
    }
    return false;
  }

  function shouldBlockRequest(details) {
    try {
      if (details.type === 'main_frame') {
        rememberTabMainUrl(details.tabId, details.url);
        try {
          const debounced = debounceRedirect(new URL(details.url));
          if (debounced) return { redirectUrl: debounced };
        } catch (e) { /* fall through to the normal allow below */ }
        return {};
      }
      const url = new URL(details.url);
      if (!['http:', 'https:', 'ws:', 'wss:'].includes(url.protocol)) return {};
      const host = url.hostname.toLowerCase();
      if (!host || isLocalHost(host)) return {};
      if (isEssentialYouTubeMedia(url, host)) return {};
      details._host = host;

      const originHost = parseHost(details.originUrl || details.documentUrl) ||
        parseHost(tabMainUrls.get(details.tabId));

      let blockRule = null;
      let redirectRule = null;
      let hasException = false;
      let importantBlock = null;
      let importantException = false;

      if (hostInSet(EXCEPTION_HOST_SET, host)) {
        hasException = true;
      } else if (hostInSet(HOST_SET, host)) {
        blockRule = { redir: '' };
      }

      for (const rule of candidateRules(url, host)) {
        if (!matchesOptions(rule, details, originHost)) continue;
        const re = compileRule(rule);
        if (!re || !re.test(details.url)) continue;
        if (rule.ex) {
          if (rule.imp) importantException = true;
          else hasException = true;
        } else if (rule.imp) {
          importantBlock = rule;
        } else {
          if (rule.redir && !redirectRule) redirectRule = rule;
          if (!blockRule) blockRule = rule;
        }
      }

      if (importantBlock && !importantException) return actionFor(importantBlock, details.type);
      if (importantException || hasException) return {};
      if (redirectRule) return actionFor(redirectRule, details.type);
      if (blockRule) return actionFor(blockRule, details.type);
      return {};
    } catch (e) {
      return {};
    }
  }

  function getCosmeticCss(pageUrl) {
    try {
      const host = parseHost(pageUrl);
      if (!host || isLocalHost(host)) return '';
      const suffixes = hostSuffixes(host);

      const specificHidden = hostInSet(SPECIFICHIDE_HOST_SET, host);
      const hide = hostInSet(GENERICHIDE_HOST_SET, host)
        ? new Set()
        : new Set(APEX_COSMETIC_GENERIC);
      if (!specificHidden) {
        for (const suffix of suffixes) {
          for (const sel of APEX_COSMETIC_DOMAIN[suffix] || []) hide.add(sel);
        }
      }
      for (const sel of COSMETIC_GENERIC_EXCEPTIONS) hide.delete(sel);
      for (const suffix of suffixes) {
        for (const sel of APEX_COSMETIC_GENERIC_EXCLUDED[suffix] || []) hide.delete(sel);
        for (const sel of APEX_COSMETIC_DOMAIN_EXCEPTIONS[suffix] || []) hide.delete(sel);
      }

      const cssRules = new Set(APEX_CSS_GENERIC);
      if (!specificHidden) {
        for (const suffix of suffixes) {
          for (const css of APEX_CSS_DOMAIN[suffix] || []) cssRules.add(css);
        }
      }
      for (const suffix of suffixes) {
        for (const css of APEX_CSS_GENERIC_EXCLUDED[suffix] || []) cssRules.delete(css);
      }

      const parts = [];
      for (const sel of hide) {
        if (parts.length >= 500) break;
        parts.push(sel + '{display:none!important}');
      }
      for (const css of cssRules) {
        if (parts.length >= 700) break;
        parts.push(css);
      }
      return parts.join('\n');
    } catch (e) {
      return '';
    }
  }

  function sendCosmetic(details) {
    if (!details || !details.url || details.tabId < 0) return;
    if (details.frameId === 0) rememberTabMainUrl(details.tabId, details.url);
    const css = getCosmeticCss(details.url);
    if (!css || typeof browser === 'undefined' || !browser.tabs) return;
    browser.tabs.sendMessage(
      details.tabId,
      { type: 'apex-cosmetic', css: css },
      { frameId: details.frameId || 0 }
    ).catch(() => {});
  }

  globalThis.APEX_SHIELD_TEST = { shouldBlockRequest, getCosmeticCss, patternToRegExpSource };

  if (typeof browser !== 'undefined' && browser.webRequest) {
    browser.webRequest.onBeforeRequest.addListener(
      (details) => shouldBlockRequest(details),
      { urls: ['<all_urls>'] },
      ['blocking']
    );
  }
  if (typeof browser !== 'undefined' && browser.webNavigation) {
    const filter = { url: [{ schemes: ['http', 'https'] }] };
    browser.webNavigation.onCommitted.addListener(sendCosmetic, filter);
    browser.webNavigation.onDOMContentLoaded.addListener(sendCosmetic, filter);
  }
  if (typeof browser !== 'undefined' && browser.tabs && browser.tabs.onRemoved) {
    try {
      browser.tabs.onRemoved.addListener((tabId) => { tabMainUrls.delete(tabId); });
    } catch (e) { /* tab cleanup unavailable: the size cap still bounds the map */ }
  }
})();
