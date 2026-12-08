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

Apex deliberately does not configure bridges itself; the daemon that
builds circuits does:

- In **Orbot**: Settings → Bridges — enable **obfs4** or **Snowflake**,
  or paste custom bridge lines obtained from
  [bridges.torproject.org](https://bridges.torproject.org).
- Or run your own Tor with `Bridge` lines in `torrc` / a Snowflake
  client, then point Apex's SOCKS host/port fields at it.

Configure bridges in Orbot first, get Tor "Connected" there, then use
Apex's Test button to confirm end-to-end.

## Code map (`app/src/main/java/com/apex/browser/tor/`)

| File | Role |
|---|---|
| `TorConfig.kt` | Pure helpers: host/port validation, `.onion` detection, Gecko proxy prefs, DoH-vs-Tor precedence. Unit-tested. |
| `TorModels.kt` | `TorTestResult`, `TorApplied` (what the running process actually started with). |
| `TorSocksClient.kt` | SOCKS5 handshake + CONNECT (remote DNS) + Tor-check exit-IP probe. |
| `OrbotController.kt` | Orbot detection, launch, START/NEWNYM broadcasts, store page. |
| `TorController.kt` | UI-facing state + actions (engine toggle, SOCKS save, test, restart). Owned by `MainViewModel.tor`. |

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
