# Tor network engine

Apex has two network engines, chosen in **Settings → Network engine**:

- **Direct** (default) — pages load over the normal network.
- **Tor** — pages load through a Tor SOCKS5 proxy. The Tor daemon is
  chosen separately, in the same card: Apex's **built-in tor** (the
  default; tor 0.4.8 ships in the APK, see below) or **Orbot**
  (`org.torproject.android`, free from F-Droid/Play — the alpha build
  `org.torproject.androidalpha` is detected too). The SOCKS fields also
  accept a custom Tor daemon (e.g. your own `tor` with bridges in its
  torrc, Termux, or a LAN host).

## Why a bundled tor binary *and* Orbot?

A bundled tor daemon means cross-compiling and maintaining several
large native codebases inside the APK, but it makes Tor work out of
the box with no separate app. Orbot *is* that stack, maintained by the
Tor Project ecosystem, and GeckoView speaks SOCKS5 with remote DNS —
exactly what `.onion` browsing needs. Apex therefore ships the
built-in daemon by default and keeps Orbot as a selectable alternative
(Apex detects whichever Orbot-family package is installed, can ask it
to start, and rotate circuits).

## How routing works

When Tor is on **and applied** (Apex restarts), GeckoView starts with:

```
network.proxy.type: 1            # manual proxy
network.proxy.socks: "<host>"    # default 127.0.0.1
network.proxy.socks_port: 9050   # the daemon's SOCKS port
network.proxy.socks_version: 5
network.proxy.socks_remote_dns: true   # .onion resolved by Tor
network.proxy.allow_extensions: true   # Shield extension may set per-site proxy
media.peerconnection.ice.proxy_only: true          # WebRTC must not leak the real IP
media.peerconnection.ice.default_address_only: true
network.connectivity-service.enabled: false
network.trr.mode: 0              # DoH off: DNS must not leak outside Tor
```

`allow_extensions: true` matters: with it false, extensions cannot set
per-site proxies at all, which would silently kill the Shield
extension's per-site circuit isolation (below). The WebRTC ICE prefs
force media traffic through the proxy as well, so a WebRTC session
cannot reveal the local IP around the Tor route.

Proxy prefs are startup-only in GeckoView, so switching the engine
shows **"Restart Apex to apply Tor"** in Settings. The address bar
shows a **Tor** chip while Tor routing is active.

### Fail-closed guarantees

- If Orbot/Tor stops, pages fail to load. Traffic never silently falls
  back to the direct connection.
- `.onion` loads are **blocked** unless Tor routing is actually applied
  in the running process — otherwise the name would leak to the local
  DNS resolver.
- Schemeless `.onion` input loads over `http://` (Tor encrypts the
  transport end-to-end; many onion services have no TLS cert), and
  HTTPS-only mode skips onion services.
- Context-link downloads and download retries use Android
  DownloadManager, which fetches *outside* GeckoView and would bypass
  the proxy. Under Tor they are refused with an explanation; in-page
  downloads still stream through Gecko, i.e. through Tor.

## Using it

With the **built-in** daemon (the default):

1. Settings → Network engine → **Tor**.
2. **Install built-in tor** (once), then **Start built-in**.
3. **Test Tor connection** — a real SOCKS5 handshake to
   `check.torproject.org` that reports the exit IP and whether Tor
   confirmed it.
4. **Restart Apex to apply Tor** when prompted.
5. Paste any `.onion` address in the address bar, or use the
   DuckDuckGo onion shortcuts in the card. Private tabs are
   recommended for onion browsing.

With **Orbot** instead: install Orbot and let it build its first
circuit, select **Orbot** as the Tor daemon, tap **Start Orbot**,
wait for "Connected", then follow steps 3–5 above.

**New Tor circuit** asks the selected daemon (NEWNYM over its control
port for built-in tor, a broadcast to Orbot otherwise) for a fresh
exit node/IP — test afterwards to see the new exit.

## Bridges (when Tor is blocked on your network)

Apex stores your bridge lines and hands them to the daemon that
builds circuits:

1. Get bridge lines from
   [bridges.torproject.org](https://bridges.torproject.org)
   (email/captcha flow there), `obfs4` or `snowflake`.
2. Settings → Network engine → **Tor bridges**: paste the lines,
   **Save bridges** (validated as `transport host:port fingerprint…`).
3. With the **built-in** daemon, saved bridges apply on the next
   built-in tor start (restart built-in tor after saving). With
   **Orbot**, **Copy for Orbot** puts them on the clipboard — paste
   into **Orbot → Settings → Bridges**, then start Tor in Orbot.
4. Custom daemon instead? **Show torrc snippet** (with a Copy button)
   generates a ready `torrc` (`SocksPort`, `UseBridges 1`,
   `Bridge …` lines) for your own `tor`. Note the snippet's comment:
   bridges also need their transport binary (`obfs4proxy` /
   `snowflake-client`) installed and a `ClientTransportPlugin` line —
   the built-in daemon installs these automatically.

Get Tor "Connected" first (built-in bootstrap or Orbot), then use
Apex's Test button to confirm end-to-end (it re-runs automatically
whenever Tor routing becomes live in the settings card).

## Per-site circuit isolation (experimental)

Tor Browser builds a separate circuit for each site so sites can't be
linked by sharing a Tor exit. Apex does this with **per-site SOCKS
identities**: every site (registrable domain) gets a stable username
(`apex-<hash>`) sent in the SOCKS5 handshake. A Tor daemon with
`IsolateSOCKSAuth` then keeps circuits separate per identity.

How it is wired:

1. `BrowserEngine` opens a native-messaging port (`apex-tor`) to the
   Shield extension and pushes `{enabled, host, port, isolate}`.
2. `torproxy.js` (Shield extension background) registers
   `browser.proxy.onRequest` and returns the SOCKS endpoint with
   `proxyDNS: true` plus the per-site `username` when isolation is on,
   derived from the tab's top-level URL.
3. Toggle: Settings → Network engine → **Per-site circuit isolation**
   (applies immediately; no restart).

Honest limits: this needs the extension `proxy` API, which some
GeckoView builds don't expose to extensions — when it's missing,
`torproxy.js` does nothing and traffic uses the global SOCKS route
(still Tor, just not isolated per site). The handler also never
*forces* a direct route: when Tor config is absent/disabled it returns
nothing, deferring to the global Gecko prefs (fail-closed). Full
isolation also needs `IsolateSOCKSAuth` on the Tor side: recent Orbot
builds isolate by SOCKS auth; the built-in daemon's generated torrc
adds it to the `SocksPort` line when isolation is on. Subresources
whose tab's top-level URL is unknown share one `apex-shared` identity
rather than minting a circuit per embedded resource. On-device
verification of isolation (built-in and Orbot) is still pending.

## Built-in Tor engine

Apex ships its own bundled tor daemon so Tor works without the
separate Orbot app. The pieces (in `tor/engine/`):

- **`TorBinaryInstaller`** — extracts the tor binary to internal
  storage atomically (unique temp file + rename, executable bit set,
  copy fallback re-chmodded), from `assets/tor/<abi>/tor` first, then
  a classpath jar resource `/<abi>/libtor.so` if present. Preferred
  source is `<nativeLibraryDir>/libtor.so` (jniLibs): Android denies
  execve() from app-writable filesDir (W^X error=13, verified on
  device), so the supervisor executes the APK-bundled library
  directly — the same approach Orbot uses. A
  `tor.version` marker records ABI + byte size; `isStale()` compares
  the bundled source length against the marker so an older build's
  binary is re-extracted. tor 0.4.8 from Guardian Project/Briar
  (`org.briarproject:tor-android:0.4.8.14`, BSD-3) — per-ABI
  `libtor.so` PIE executables, statically linked except system libs.
  Plain-JAR dependencies don't package their `.so` resources into
  the APK with this AGP version, so CI extracts the binaries from
  the Maven jars into `assets/tor/<abi>/tor` (and obfs4 likewise);
  the jar-resource fallback remains for local/AAR builds.
- **`TorrcBuilder`** — generated torrc: loopback-only `SocksPort`
  (always `127.0.0.1`, whatever host is configured), control port +
  cookie auth, bridges, isolation. The control port avoids colliding
  with the SOCKS port (9051, or 9052 when SOCKS itself is 9051). No
  `Log` line (the supervisor redirects process output to the log —
  one logging channel) and no unused DNS-listener lines.
- **`TorControlClient`** — bootstrap progress, NEWNYM, clean shutdown
  over the control port.
- **`TorProcessSupervisor`** — spawn, generation-guarded bootstrap
  watch (stale completions from a stopped/superseded run are ignored),
  clean stop on Dispatchers.IO (`SIGNAL SHUTDOWN`, destroy, wait),
  bootstrap timeout kills the process, bounded log tail (last 8 KB)
  on failure, log truncated when it exceeds 2 MB before spawn.
- **Pluggable transports** — obfs4 ships via
  `org.briarproject:obfs4proxy-android` (same per-ABI PIE layout);
  the Snowflake client is built in CI from the Tor Project snowflake
  repo into `assets/tor-pt/<abi>/snowflake-client` (best-effort step,
  no Maven artifact exists). `TorPluggableTransports` installs
  whichever binaries are present (per-binary markers; stale binaries
  are re-extracted; a failed asset extraction falls back to the jar
  for the same ABI), the torrc gains
  `ClientTransportPlugin <name> exec <path>` lines for the transports
  your bridge lines use, and the supervisor warns when a needed
  transport binary is missing. Bridges configured in Apex therefore
  work with the built-in daemon — no Orbot round-trip.
- **Built-in by default:** new installs (and anyone who never picked
  a source) use the built-in daemon; Apex auto-starts it on launch
  when Tor routing is applied and no restart is pending. Orbot stays
  selectable as an alternative. Circuit rotation goes over the
  built-in daemon's own control port (`SIGNAL NEWNYM`) when built-in
  is selected.

Honest status: the binary ships and the host code is complete, but
on-device verification (built-in bootstrap end-to-end, bridges,
per-site isolation, the CI-built Snowflake binary) is still pending —
treat the built-in path as shipped-but-unverified on real hardware
until that pass is done.

Note: built-in tor and Orbot both bind SOCKS 9050 / control 9051 —
run one daemon at a time.

## Implementation progress

| Capability | Status |
|---|---|
| Engine selector (Direct/Tor) + persisted SOCKS endpoint | ✅ done |
| Gecko SOCKS5 routing with remote DNS, DoH disabled under Tor | ✅ done |
| `.onion` browsing (fail-closed guard, http scheme, private tab shortcut) | ✅ done |
| Orbot detect / start / open / store fallback | ✅ done |
| Live Tor test (SOCKS handshake + Tor Project exit check) | ✅ done |
| Circuit rotation (NEWNYM) | ✅ done |
| Bridges: paste/validate/store in Apex, copy to Orbot, torrc snippet | ✅ done (Orbot/custom daemon applies them) |
| Status surfaces: address-bar chip, tab badges, `apex://tools` diagnostics | ✅ done |
| Per-site/per-tab circuit isolation (SOCKS identity per site) | ✅ done (experimental — needs extension proxy API + IsolateSOCKSAuth) |
| Auto-start Orbot when Apex launches on Tor | ✅ done |
| Built-in engine: installer (atomic + staleness markers) + torrc + control client + supervisor lifecycle | ✅ done |
| Built-in engine: tor binary ships in APK (0.4.8, arm64/x86_64) | ✅ done |
| Built-in engine: obfs4 + Snowflake transports | ✅ done (obfs4 via Maven; Snowflake built in CI, best-effort) |
| Built-in engine is the default daemon | ✅ done |
| WebRTC/ICE leak prefs under Tor (`proxy_only`, default-address-only) | ✅ done |
| Onion *service* hosting | n/a — browsers don't host services |

The code is functionally complete; what remains is on-device
verification (built-in bootstrap, bridges over obfs4/Snowflake,
per-site isolation against both daemons, the Snowflake CI binary)
and keeping tor updated in the bundled artifacts.

## Code map (`app/src/main/java/com/apex/browser/tor/`)

| File | Role |
|---|---|
| `TorConfig.kt` | Pure helpers: host/port validation (incl. bracketed IPv6), `.onion` detection (authority-first host parsing), Gecko proxy prefs (extensions allowed, ICE leak prefs), DoH-vs-Tor precedence, bridge validation, per-site identities. Unit-tested. |
| `TorModels.kt` | `TorTestResult`, `TorApplied` (what the running process actually started with). |
| `TorSocksClient.kt` | SOCKS5 handshake + CONNECT (remote DNS) + Tor-check exit-IP probe (bounded reads, cancellation-aware). |
| `OrbotController.kt` | Orbot detection (targets the actually-installed package), launch, START/NEWNYM broadcasts, store page. |
| `TorController.kt` | UI-facing state + actions (engine toggle, SOCKS save, bridges, test with stale-completion guards, restart). Owned by `MainViewModel.tor`. |
| `engine/TorEngineTypes.kt` | Engine source constants, daemon phases (`STARTING`…`FAILED`), install results. |
| `engine/TorBinaryInstaller.kt` | Atomic tor-binary extraction, install markers, `isStale()` vs bundled length. |
| `engine/TorrcBuilder.kt` | Generated torrc: loopback SOCKS, collision-free control port, bridges, transport plugins, isolation. Unit-tested. |
| `engine/TorControlClient.kt` | Control-port client: bootstrap progress, NEWNYM, SHUTDOWN. |
| `engine/TorProcessSupervisor.kt` | Daemon lifecycle: spawn, generation-guarded bootstrap watch, IO stop/`shutdownAndWait()`, bounded log handling. |
| `engine/TorPluggableTransports.kt` | obfs4/Snowflake extraction with per-binary staleness markers. |
| `assets/extensions/apex_shield/torproxy.js` | Extension proxy bridge: per-site SOCKS identities for circuit isolation; never forces a direct route. |
| `assets/extensions/apex_shield/background.js` | Shield background; owns the per-tab main-URL map `torproxy.js` reads (size-capped, evicted on tab close). |

UI: `ui/panels/TorSettingsSection.kt` (Settings card + `apex://tools` diagnostics card).

## Known limits

- App-internal fetches that don't go through GeckoView (favicon and
  wallpaper image downloads) are not proxied. Page traffic, page
  downloads, and `.onion` resolution are.
- Tor is slower than direct browsing; video-heavy sites may struggle.
- Website media (WebRTC) can reveal local IPs in *any* browser via ICE.
  Under Tor Apex sets `media.peerconnection.ice.proxy_only` and
  `default_address_only` and blocks local-network access at the engine
  level (LNA), but for onion work prefer private tabs and don't sign
  in with identifying accounts.
- On-device verification of the built-in daemon (bootstrap, bridges,
  isolation, Snowflake) is pending; Orbot remains the battle-tested
  path if the built-in engine misbehaves on your device.
