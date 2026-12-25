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

  // Host keys in the generated tables can carry a port or bracketed IPv6
  // form ("example.com:8080", "[::]") from filters written that way; URL
  // hostnames never do, so those rules would never be looked up. Normalize
  // keys once at load so every generated rule is reachable.
  function normalizeHostKey(key) {
    let k = String(key).toLowerCase().replace(/\.$/, '');
    if (k.startsWith('[') && k.endsWith(']')) {
      k = k.slice(1, -1);
    } else if (k.indexOf(':') > 0 && k.indexOf(':') === k.lastIndexOf(':')) {
      k = k.slice(0, k.indexOf(':'));
    }
    return k;
  }

  const HOST_SET = new Set(APEX_HOSTS.map(normalizeHostKey));
  const EXCEPTION_HOST_SET = new Set(APEX_EXCEPTION_HOSTS.map(normalizeHostKey));
  const GENERICHIDE_HOST_SET = new Set(APEX_GENERICHIDE_HOSTS || []);
  const SPECIFICHIDE_HOST_SET = new Set(APEX_SPECIFICHIDE_HOSTS || []);
  const COSMETIC_GENERIC_EXCEPTIONS = new Set(APEX_COSMETIC_GENERIC_EXCEPTIONS);

  // Some generated rules still carry their $options inside the pattern:
  // the generator only strips the suffix when EVERY option name is known,
  // so one newer/unknown option (header=, _____, permissions=) left the
  // whole rule as a literal pattern that can never match. Rescue those
  // here with a deliberately conservative parse:
  //  - regex filters rescue only at a "/$" boundary (a "$" that is a regex
  //    end-anchor inside the body stays untouched);
  //  - plain filters rescue only when at least one token name is a
  //    recognized option and every token looks like an option, so a "$"
  //    inside a path is not mistaken for options;
  //  - permissions/csp/rewrite-style and generichide/popup rules are
  //    dropped (they are not network block rules), as is any rescued
  //    pattern that would match literally everything ("*").
  const RESCUE_TYPE_ALIASES = {
    doc: 'document', main_frame: 'document', frame: 'subdocument',
    css: 'stylesheet', xhr: 'xmlhttprequest'
  };
  const RESCUE_TYPES = new Set([
    'script', 'image', 'stylesheet', 'media', 'font', 'object',
    'xmlhttprequest', 'websocket', 'other', 'subdocument', 'ping',
    'beacon', 'document', 'inline-script'
  ]);
  const RESCUE_DEAD_NAMES = new Set([
    'permissions', 'csp', 'rewrite', 'removeparam', 'replace', 'urlskip',
    'uritransform', 'generichide', 'ghide', 'specifichide', 'shide',
    'genericblock', 'elemhide', 'popup', 'badfilter', 'empty',
    // Destination-host restrictions: the rescue matcher only tracks
    // origin domains, so applying these as origin filters would be wrong.
    'to', 'denyallow'
  ]);
  const RESCUE_KNOWN_NAMES = new Set([
    ...RESCUE_TYPES, ...Object.keys(RESCUE_TYPE_ALIASES), ...RESCUE_DEAD_NAMES,
    'third-party', '3p', '1p', 'strict3p', 'strict1p', 'all', 'important',
    'domain', 'to', 'from', 'denyallow', 'redirect', 'redirect-rule',
    'match-case', 'method', 'ipaddress', 'reason', 'cname', 'popunder',
    'header', 'request-method'
  ]);

  function applyRescueToken(token, parsed) {
    const neg = token[0] === '~';
    const body = neg ? token.slice(1) : token;
    const eq = body.indexOf('=');
    const name = (eq >= 0 ? body.slice(0, eq) : body).toLowerCase();
    const value = eq >= 0 ? body.slice(eq + 1) : '';
    if (name === 'third-party' || name === '3p') parsed.tp = neg ? 0 : 1;
    else if (name === '1p') parsed.tp = neg ? 1 : 0;
    else if (name === 'strict3p') parsed.tp = 1;
    else if (name === 'strict1p') parsed.tp = 0;
    else if (name === 'important') parsed.imp = true;
    else if (name === 'redirect' || name === 'redirect-rule') parsed.redir = value.trim();
    else if (name === 'domain' || name === 'from') {
      for (const part of value.split('|')) {
        const d = part.trim().toLowerCase().replace(/\.$/, '');
        if (!d) continue;
        if (d[0] === '~') parsed.exc.push(d.slice(1));
        else parsed.inc.push(d);
      }
    } else if (RESCUE_DEAD_NAMES.has(name)) {
      parsed.dead = true;
    } else {
      const type = RESCUE_TYPE_ALIASES[name] || name;
      if (RESCUE_TYPES.has(type)) {
        (neg ? parsed.typesNeg : parsed.typesPos).push(type);
      }
      // Unknown names (header=, method=, junk tokens) are ignored.
    }
  }

  function rescueOptions(pat, parsed) {
    let stripped = null;
    let suffix = null;
    const slashDollar = pat.lastIndexOf('/$');
    if (slashDollar > 0) {
      stripped = pat.slice(0, slashDollar + 1);
      suffix = pat.slice(slashDollar + 2);
    } else {
      const dollar = pat.lastIndexOf('$');
      if (dollar <= 0) return null;
      stripped = pat.slice(0, dollar);
      suffix = pat.slice(dollar + 1);
    }
    if (!suffix) return null;
    const tokens = suffix.split(',').map((t) => t.trim()).filter(Boolean);
    if (!tokens.length) return null;
    let recognized = false;
    for (const token of tokens) {
      const body = token[0] === '~' ? token.slice(1) : token;
      const eq = body.indexOf('=');
      const name = (eq >= 0 ? body.slice(0, eq) : body).toLowerCase();
      if (!/^[a-z0-9_-]+$/.test(name)) return null;
      if (RESCUE_KNOWN_NAMES.has(name)) recognized = true;
    }
    if (!recognized) return null;
    tokens.forEach((t) => applyRescueToken(t, parsed));
    return stripped;
  }

  function wrapRule(tuple, hostRule) {
    const typeText = tuple[2] || '';
    const tokens = typeText ? typeText.split(',').filter(Boolean) : [];
    let pat = tuple[1] || '';
    const parsed = {
      tp: tuple[3],
      imp: tuple[6] === 1,
      redir: tuple[7] || '',
      typesPos: [],
      typesNeg: [],
      inc: [],
      exc: [],
      dead: false
    };
    if (!hostRule && pat) {
      const stripped = rescueOptions(pat, parsed);
      if (parsed.dead) return null;
      if (stripped !== null) {
        if (stripped === '' || stripped === '*' || stripped === '||*' || stripped === '||') return null;
        pat = stripped;
      }
    }
    return {
      ex: tuple[0] === 1,
      pat: pat,
      typesPos: tokens.filter((t) => t[0] !== '~').concat(parsed.typesPos),
      typesNeg: tokens.filter((t) => t[0] === '~').map((t) => t.slice(1)).concat(parsed.typesNeg),
      tp: parsed.tp,
      inc: (tuple[4] ? tuple[4].split('|').filter(Boolean) : []).concat(parsed.inc),
      exc: (tuple[5] ? tuple[5].split('|').filter(Boolean) : []).concat(parsed.exc),
      imp: parsed.imp,
      redir: parsed.redir,
      hostRule: hostRule,
      re: undefined
    };
  }

  function wrapRules(source, hostRule) {
    const out = {};
    for (const key of Object.keys(source)) {
      const outKey = hostRule ? normalizeHostKey(key) : key;
      if (!out[outKey]) out[outKey] = [];
      for (const tuple of source[key]) {
        const rule = wrapRule(tuple, hostRule);
        if (rule) out[outKey].push(rule);
      }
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
    return host === 'localhost' || host.endsWith('.localhost') ||
      host === '127.0.0.1' || host === '::1' ||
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
    const trimmed = host.replace(/\.$/, '');
    // IP literals are their own site: 1.2.3.4 and 5.6.3.4 must not collapse
    // to a shared "3.4" registrable domain (which would misclassify the
    // first-party/third-party bit of $1p/$3p rules for IP-hosted trackers).
    if (/^[0-9.]+$/.test(trimmed) || trimmed.includes(':')) return trimmed;
    const labels = trimmed.split('.').filter(Boolean);
    if (labels.length <= 2) return trimmed;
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
      p = p.slice(2);
      if (p.startsWith('*')) {
        source = '^[a-z][a-z0-9+.-]*://[^/]*';
      } else {
        // Domain anchor: the pattern host must start the hostname or
        // follow a dot (optionally after userinfo). A bare [^/]* here let
        // "||ads.example.com" also match "notads.example.com".
        source = '^[a-z][a-z0-9+.-]*://(?:[^/@]*@)?(?:[^/]*\\.)?';
      }
    } else if (p.startsWith('|')) {
      source = '^';
      p = p.slice(1);
    }
    let endAnchor = false;
    // Trailing "|" is the ABP end anchor for host-rule remainders too
    // (e.g. "/banner|"); skipping it there left a literal "|" in the
    // regex and the rule could never match.
    if (p.endsWith('|')) {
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
      } else if (!rule.hostRule && rule.pat.startsWith('/')) {
        // Regex filter with trailing flags ("/re/i"): honor i/m/s/u/y but
        // never "g" (a global regex makes .test() stateful via lastIndex).
        const m = rule.pat.match(/^\/(.*)\/([a-z]*)$/s);
        if (m && /^[imsuy]*$/.test(m[2])) {
          rule.re = new RegExp(m[1], m[2]);
        } else {
          rule.re = new RegExp(patternToRegExpSource(rule.pat, rule.hostRule), 'i');
        }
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
    // Scheme tokens matter: over a hundred generated rules are keyed by
    // their longest token run "https"/"http" and could never be selected
    // as candidates without the protocol in the token set.
    add(url.protocol);
    add(url.hostname);
    add(url.pathname);
    try {
      // Percent-encoded path bytes (%61ds for "ads") must still surface
      // the decoded token, or the rule is never even a candidate.
      add(decodeURIComponent(url.pathname));
    } catch (e) { /* malformed escapes: raw pathname tokens already added */ }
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
      // searchParams already percent-decodes once; decoding again would
      // corrupt legitimate targets ("%252F" -> "%2F" -> "/") and throw on
      // bare "%" sequences. Only fall back to a second decode when the
      // value is not a URL as-is (double-encoded redirectors).
      let decoded = null;
      try {
        decoded = new URL(target);
      } catch (e) {
        try {
          decoded = new URL(decodeURIComponent(target));
        } catch (e2) { /* not a URL: keep the original navigation */ }
      }
      if (decoded &&
          (decoded.protocol === 'http:' || decoded.protocol === 'https:')) {
        decoded.username = '';
        decoded.password = '';
        return decoded.href;
      }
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
    if (host === 'youtubei.googleapis.com' ||
        host === 'youtube.com' || host.endsWith('.youtube.com')) {
      if (!url.pathname.startsWith('/youtubei/v1/')) return false;
      // Player metadata/bootstrap is essential; ad-break signalling is
      // not — on BOTH API hosts (the googleapis branch previously
      // allowlisted ad_break beacons that the youtube.com branch denied).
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
          // Prefer a redirecting $important rule over a plain cancel so a
          // later bare $important rule cannot silently downgrade it.
          if (!importantBlock || (!importantBlock.redir && rule.redir)) {
            importantBlock = rule;
          }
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

      // $generichide disables generic hiding entirely, generic #$# CSS
      // included (previously generic CSS leaked through on such sites).
      const cssRules = hostInSet(GENERICHIDE_HOST_SET, host)
        ? new Set()
        : new Set(APEX_CSS_GENERIC);
      if (!specificHidden) {
        for (const suffix of suffixes) {
          for (const css of APEX_CSS_DOMAIN[suffix] || []) cssRules.add(css);
        }
      }
      for (const suffix of suffixes) {
        for (const css of APEX_CSS_GENERIC_EXCLUDED[suffix] || []) cssRules.delete(css);
      }

      // Emit selectors as comma-joined chunks instead of one rule each,
      // and do not cap by count below the size of the generated generic
      // set: the previous 500-rule cap silently dropped ~96% of generic
      // cosmetic selectors (13k+ in the shipped tables) on every page.
      const parts = [];
      let chunk = [];
      const flushChunk = () => {
        if (chunk.length) {
          parts.push(chunk.join(',') + '{display:none!important}');
          chunk = [];
        }
      };
      let hideCount = 0;
      for (const sel of hide) {
        if (hideCount >= 20000) break;
        hideCount++;
        chunk.push(sel);
        if (chunk.length >= 1000) flushChunk();
      }
      flushChunk();
      let cssCount = 0;
      for (const css of cssRules) {
        if (cssCount >= 2000) break;
        cssCount++;
        parts.push(css);
      }
      return parts.join('\n');
    } catch (e) {
      return '';
    }
  }

  // The cosmetic payload is now the full generic selector set (hundreds
  // of KB); sending it twice per navigation (onCommitted +
  // onDOMContentLoaded) is wasteful. Memoize the last payload per
  // tab/frame/URL and skip byte-identical resends.
  const COSMETIC_SENT_MAX = 500;
  const cosmeticSent = new Map();
  function sendCosmetic(details) {
    if (!details || !details.url || details.tabId < 0) return;
    if (details.frameId === 0) rememberTabMainUrl(details.tabId, details.url);
    const css = getCosmeticCss(details.url);
    if (!css || typeof browser === 'undefined' || !browser.tabs) return;
    const key = details.tabId + ':' + (details.frameId || 0) + ':' + details.url;
    if (cosmeticSent.get(key) === css) return;
    if (cosmeticSent.size >= COSMETIC_SENT_MAX) {
      const oldest = cosmeticSent.keys().next().value;
      if (oldest !== undefined) cosmeticSent.delete(oldest);
    }
    cosmeticSent.set(key, css);
    const pending = browser.tabs.sendMessage(
      details.tabId,
      { type: 'apex-cosmetic', css: css },
      { frameId: details.frameId || 0 }
    );
    if (pending && pending.catch) {
      pending.catch(() => {
        // Delivery failed (content script not ready yet): forget the
        // memo so the DOMContentLoaded resend actually retries.
        if (cosmeticSent.get(key) === css) cosmeticSent.delete(key);
      });
    }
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
      browser.tabs.onRemoved.addListener((tabId) => {
        tabMainUrls.delete(tabId);
        const prefix = tabId + ':';
        for (const key of Array.from(cosmeticSent.keys())) {
          if (key.startsWith(prefix)) cosmeticSent.delete(key);
        }
      });
    } catch (e) { /* tab cleanup unavailable: the size cap still bounds the map */ }
  }
})();
