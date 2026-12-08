# Tor network engine

Apex has two network engines, chosen in **Settings → Network engine**:

- **Direct** (default) — pages load over the normal network.
- **Tor** — pages load through a Tor SOCKS5 proxy. Tor itself runs in
  **Orbot** (`org.torproject.android`, free from F-Droid/Play), Android's
  standard Tor daemon app. Apex detects Orbot, can ask it to start,
  rotate circuits, and verifies the exit with a live test.

## Why Orbot instead of a bundled tor binary?

Bundling `tor` + pluggable transports (obfs4, Snowflake) as native libs
means cross-compiling and maintaining several large native codebases
inside the APK. Orbot *is* that stack, maintained by the Tor Project
ecosystem, and GeckoView speaks SOCKS5 with remote DNS — exactly what
`.onion` browsing needs. Apex integrates with Orbot the same way other
Android browsers do, and the SOCKS fields also accept a custom Tor
daemon (e.g. your own `tor` with bridges in its torrc, Termux, or a
LAN host).

## How routing works

When Tor is on **and applied** (Apex restarts), GeckoView starts with:

```
network.proxy.type: 1            # manual proxy
network.proxy.socks: "<host>"    # default 127.0.0.1
network.proxy.socks_port: 9050   # Orbot's SOCKS port
network.proxy.socks_version: 5
network.proxy.socks_remote_dns: true   # .onion resolved by Tor
network.proxy.allow_extensions: false
network.trr.mode: 0              # DoH off: DNS must not leak outside Tor
```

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

1. Install **Orbot** and let it build its first circuit.
2. Settings → Network engine → **Tor**.
3. **Start Orbot** (button in the same card), wait for "Connected".
4. **Test Tor connection** — a real SOCKS5 handshake to
   `check.torproject.org` that reports the exit IP and whether Tor
   confirmed it.
5. **Restart Apex to apply Tor** when prompted.
6. Paste any `.onion` address in the address bar, or use the
   DuckDuckGo onion shortcuts in the card. Private tabs are
   recommended for onion browsing.

**New Tor circuit** asks Orbot (NEWNYM) for a fresh exit node/IP —
test afterwards to see the new exit.

## Bridges (when Tor is blocked on your network)

Apex stores your bridge lines and hands them to the daemon that
builds circuits:

1. Get bridge lines from
   [bridges.torproject.org](https://bridges.torproject.org)
   (email/captcha flow there), `obfs4` or `snowflake`.
2. Settings → Network engine → **Tor bridges**: paste the lines,
   **Save bridges** (validated as `transport host:port fingerprint…`).
3. **Copy for Orbot** puts them on the clipboard — paste into
   **Orbot → Settings → Bridges**, then start Tor in Orbot.
4. Custom daemon instead? **Show torrc snippet** generates a ready
   `torrc` (`SocksPort`, `UseBridges 1`, `Bridge …` lines) for your
   own `tor`.

Configure bridges in Orbot first, get Tor "Connected" there, then use
Apex's Test button to confirm end-to-end (it re-runs automatically
when you open the Tor settings card while routing is live).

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
(still Tor, just not isolated per site). Full isolation also needs
`IsolateSOCKSAuth` on the Tor side: recent Orbot builds isolate by
SOCKS auth; for your own daemon the generated torrc snippet adds it
to the `SocksPort` line. Bundling a tor daemon in the APK is deferred
as a separate project.

## Built-in Tor engine (in progress, part by part)

Apex is growing its own bundled tor daemon so Tor works without the
separate Orbot app. Parts:

- **Part 1 — daemon host (this build):** `tor/engine/` package —
  `TorBinaryInstaller` (extracts `assets/tor/<abi>/tor` to internal
  storage), `TorrcBuilder` (generated torrc: SOCKS, control port +
  cookie auth, bridges, isolation), `TorControlClient` (bootstrap
  progress, NEWNYM, shutdown over the control port),
  `TorProcessSupervisor` (spawn, bootstrap watch, clean stop, log
  tail on failure). Settings can already select
  **Tor daemon: Orbot | Built-in**; the built-in path honestly
  reports “not included in this build yet” until Part 2.
- **Part 2 — ship the tor binary (this build):** tor 0.4.8 from
  Guardian Project/Briar (`org.briarproject:tor-android:0.4.8.14`,
  BSD-3) — per-ABI `libtor.so` PIE executables, statically linked
  except system libs. The installer extracts `/<abi>/libtor.so` from
  the jar (assets `tor/<abi>/tor` still take precedence for custom
  builds), and the supervisor from Part 1 launches it unchanged.
  Unused ABIs (x86, armeabi-v7a) are excluded from the APK.
- **Part 3 — pluggable transports (this build):** obfs4 ships via
  `org.briarproject:obfs4proxy-android` (same per-ABI PIE layout);
  the Snowflake client is built in CI from the Tor Project snowflake
  repo into `assets/tor-pt/<abi>/snowflake-client` (best-effort step,
  no Maven artifact exists). `TorPluggableTransports` installs
  whichever binaries are present, torrc gains
  `ClientTransportPlugin <name> exec <path>` lines for the transports
  your bridge lines use, and the supervisor warns when a needed
  transport binary is missing. Bridges configured in Apex now work
  with the built-in daemon — no Orbot round-trip.
- **Part 4 — built-in by default (this build):** new installs (and
  anyone who never picked a source) use the built-in daemon;
  Apex auto-starts it on launch when Tor routing is applied and no
  restart is pending. Orbot stays selectable as an alternative.
  Circuit rotation goes over the built-in daemon's own control port
  (`SIGNAL NEWNYM`) when built-in is selected.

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
| Built-in engine Part 1: installer + torrc + control client + supervisor | ✅ done (daemon host complete) |
| Built-in engine Part 2: tor binary ships in APK (0.4.8, arm64/x86_64) | ✅ done |
| Built-in engine Part 3: obfs4 + Snowflake transports | ✅ done (obfs4 via Maven; Snowflake built in CI, best-effort) |
| Built-in engine Part 4: built-in is the default daemon | ✅ done |
| Onion *service* hosting | n/a — browsers don't host services |

Roughly **95%** of a complete browser Tor integration: the last
functional part (Part 4) is in. What remains is on-device
verification (built-in bootstrap, bridges, isolation, Snowflake CI
binary) and keeping tor updated in the bundled artifacts.

## Code map (`app/src/main/java/com/apex/browser/tor/`)

| File | Role |
|---|---|
| `TorConfig.kt` | Pure helpers: host/port validation, `.onion` detection, Gecko proxy prefs, DoH-vs-Tor precedence. Unit-tested. |
| `TorModels.kt` | `TorTestResult`, `TorApplied` (what the running process actually started with). |
| `TorSocksClient.kt` | SOCKS5 handshake + CONNECT (remote DNS) + Tor-check exit-IP probe. |
| `OrbotController.kt` | Orbot detection, launch, START/NEWNYM broadcasts, store page. |
| `TorController.kt` | UI-facing state + actions (engine toggle, SOCKS save, test, restart). Owned by `MainViewModel.tor`. |
| `assets/extensions/apex_shield/torproxy.js` | Extension proxy bridge: per-site SOCKS identities for circuit isolation. |

UI: `ui/panels/TorSettingsSection.kt` (Settings card).

## Known limits

- App-internal fetches that don't go through GeckoView (favicon and
  wallpaper image downloads) are not proxied. Page traffic, page
  downloads, and `.onion` resolution are.
- Tor is slower than direct browsing; video-heavy sites may struggle.
- Website media (WebRTC) can reveal local IPs in *any* browser via ICE;
  Apex blocks local-network access at the engine level (LNA), but for
  onion work prefer private tabs and don't sign in with identifying
  accounts.
