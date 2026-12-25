# Apex Browser

A modern, private Android browser built on **Mozilla GeckoView** with a native
**Kotlin / Jetpack Compose** interface. No accounts, no telemetry, no ads in the
browser itself — and a complete built-in Tor engine so `.onion` sites and
Tor-routed browsing work without a separate Orbot install.

> **In-app manual:** open **`apex://docs`** inside Apex for the full manual
> (privacy model, Tor guide, Shields, feature reference, permissions,
> troubleshooting, building, and legal notices). This README is the GitHub
> mirror of the important parts.

---

## Table of contents

- [Features](#features)
- [Privacy model](#privacy-model)
- [Tor engine](#tor-engine)
- [Shields ad/tracker blocking](#shields-adtracker-blocking)
- [Internal pages](#internal-pages-apex)
- [Games](#games)
- [Permissions](#permissions)
- [Building](#building)
- [CI secrets](#ci-secrets-requiredoptional)
- [Project layout](#project-layout)
- [Legal](#legal)
- [Third-party components](#third-party-components-and-licenses)
- [Security reporting](#security-reporting)
- [License](#license)

---

## Features

- **Browser shell** — GeckoView tabs (normal + private), tab search, duplicate
  cleanup, reopen closed tabs, sleeping background tabs, full session restore,
  find-in-page, context menus, fullscreen, custom-tab/deep-link handling.
- **Address-bar gestures** — swipe down to search, swipe left/right to switch
  tabs; pull-to-refresh that only fires when already at the top and still
  pulling outward.
- **Suggestions** — open tabs (tap switches tab), bookmarks, history and web
  search, built locally on-device. Private tabs are never suggested.
- **Reader + Listen** — distraction-free reader view via Gecko's extractor,
  adjustable text size, on-device text-to-speech read-aloud with honest
  speaking/failure states.
- **Translation** — one-tap page translation with view-original (Gecko models).
- **PDF tools** — open PDFs from URL into a native editor: draw, text notes,
  signatures, colour selection, per-page undo/clear; flattened saves go to
  Downloads with collision-safe names. Gecko's PDF viewer handles in-tab PDFs.
- **Downloads** — streamed in-page downloads with Apex notifications
  (progress, speed, ETA, Cancel/Open/Retry), honest indeterminate state for
  unknown sizes, restart-safe ledger, and confirmed file deletion.
- **Form helper + autofill** — per-tab draft autosave/restore (passwords never
  saved by Apex), menu-invoked on-device autofill profile (name/address/etc.).
- **Copy clean link** — strips tracking parameters (`fbclid`, `gclid`, …)
  before copying.
- **Home page** — rotating wallpaper images (Pexels when configured; suppressed
  for private tabs and under Tor), Favorites, Frequently visited top sites,
  Recent (max 5) with real favicons, blocked ads/trackers chart, manual
  bookmark adding, pull-to-refresh. History is grouped by day.
- **Tools page (`apex://tools`)** — PDF opener, calculator, JSON formatter
  (error-aware output), Base64 encode/decode, SHA-256 hash, UUID generator, and
  the Tor diagnostics card (routing status + one-tap Tor test with exit IP).
- **Reading List** — save the current page from the menu (page text captured
  on-device for search), browse and search it from Library → Reading List.
- **Backup & restore** — export bookmarks, history, reading list and search
  engines to a local JSON file you pick the location for, and merge a backup
  back in (validated, de-duplicated; cookies/passwords/private tabs never
  included).
- **Games page (`apex://games`)** — see [Games](#games).
- **Force dark mode** for sites, OLED true-black theme, system/light/dark/OLED
  appearance settings, custom search engines, HTTPS-only mode, encrypted DNS
  (Cloudflare DoH, off by default, always off under Tor).

## Privacy model

**Apex collects nothing.** There is no Apex account, user ID, analytics SDK,
crash-reporting upload, or Apex-operated server in the browsing path. History,
bookmarks, settings, downloads ledger, site permissions, Shields stats, and the
autofill profile live only in the app sandbox on your device; the app opts out
of cloud backup (`allowBackup=false`).

The only network activity beyond the pages you visit:

| Feature | What leaves the device | When |
| --- | --- | --- |
| Search/navigation | The URL/query, to your chosen engine/site | When you navigate/search |
| Encrypted DNS (opt-in) | DNS queries over HTTPS to Cloudflare 1.1.1.1 | When enabled; never under Tor |
| Home wallpapers (optional key) | Image requests to Pexels | Home page; **never** private tabs or Tor |
| Favicons | Icon fetches from visited/bookmarked sites | On visit/bookmark |
| Pre-connect | DNS+TLS handshake only (no request) | On address-bar focus; never private/Tor/.onion |
| Tor test | HTTPS check to check.torproject.org via Tor | On demand (button press) |

**Private tabs** use a separate in-memory Gecko session: no history, cookies,
storage, or suggestion leakage; closing the tab discards the session.
Explicit actions from a private tab (saving a bookmark, downloading a file)
still work as labelled, with referrers/text stripped where coded to do so.

See `apex://docs` chapters 2 and 8 for the complete data-handling reference,
including exactly what the two Settings "clear" actions delete.

## Tor engine

Apex ships a complete Tor engine. Choose in **Settings → Network** (or the Tor
card on `apex://tools`):

- **Direct** — normal browsing.
- **Built-in Tor (default)** — the tor 0.4.8 daemon + obfs4 transport are
  bundled in the APK (fetched in CI from Briar Maven jars into `jniLibs` —
  Android's W^X policy requires execution from the APK native library dir).
  First enable auto-installs (extracts) and auto-starts the daemon; the UI
  shows installing progress, bootstrap %, connected state, and a red
  **Delete built-in tor** action (stops the daemon, removes extracted
  binaries/data/logs; the APK copy stays, as Android owns it).
- **Orbot** — optionally drive the Orbot app instead (start/open, copy bridges).

Routing guarantees:

- Gecko uses SOCKS5 `127.0.0.1:9050` (editable) with **remote DNS**,
  `network.proxy.failover_direct: false` (no silent fallback to direct), DoH
  forced off, and **HTTP/3 (QUIC) disabled** (TCP SOCKS cannot carry UDP —
  QUIC would leak your real IP).
- **Fail closed:** if Tor routing is applied and the daemon is down, loads
  error instead of going direct. `.onion` hosts (including percent-encoded /
  fullwidth obfuscations, normalized before checking) are refused when Tor
  routing is not applied.
- **Tor check** is HTTPS-over-SOCKS with TLS hostname verification and
  requires HTTP 200 + `IsTor: true` — a local fake on port 9050 cannot forge it.
- **Bridges:** paste/validate bridge lines in Settings; they are written to
  torrc (with a copy-to-Orbot flow). obfs4 is bundled; Snowflake is built in CI
  on a best-effort basis.
- **Restart-to-apply:** engine/endpoint changes restart the process (tab state
  persisted first) and the app relaunches itself via alarm PendingIntents
  (activity + broadcast receiver). On Android 13+, grant *Allow exact alarms
  (for auto-restart)* in the Tor card for instant relaunch.
- **Per-site isolation (experimental):** optional `IsolateSOCKSAuth` per-site
  SOCKS usernames (one circuit per registrable domain); falls back to the
  shared circuit when unavailable.
- **Downloads under Tor** stream through Gecko (i.e. through Tor); the system
  DownloadManager path is refused whenever Tor is selected, because it would
  bypass the proxy.

Architecture deep-dive: [`docs/TOR.md`](docs/TOR.md).

## Shields ad/tracker blocking

Shields is a bundled WebExtension implementing uBlock-Origin-style semantics
against EasyList + EasyPrivacy + uBlock lists, compiled by
`tools/generate_shield_rules.py` into a local rules table shipped in the APK
(nothing is downloaded at runtime).

- Network blocking with `$options` (types, first/third-party, `domain=`,
  `to=/from=`, redirects to noop resources, `$important`, exceptions),
  generic + specific cosmetic filtering, and the full generic selector set
  delivered per navigation (memoised).
- **YouTube essential-media allowlist:** `googlevideo.com/videoplayback`,
  `ytimg.com`, and `youtubei` player APIs (except `player/ad_break`) are
  allowed so YouTube works with Shields on; DoubleClick/pagead stay blocked.
- Main-frame navigations are never blocked.
- **Debouncing** of known redirect trackers (Google, DuckDuckGo, Facebook,
  YouTube, Reddit, LinkedIn, TikTok, …).
- Per-site **Block JavaScript**, **Hide element** picker with per-site
  persisted selectors, Gecko Enhanced Tracking Protection, third-party cookie
  restriction, fingerprinting protection, Global Privacy Control / Do Not
  Track, and canvas/audio farbling (best-effort from content scripts; the
  Gecko-level protection is the authoritative layer).
- Toggles are **gated honestly**: e.g. Block trackers does nothing while the
  Shields master switch is off, so the UI disables it (and the panel explains
  what is gated vs. independent, like HTTPS-only and cookie behaviour).

## Internal pages (`apex://`)

| URL | Page |
| --- | --- |
| `apex://home` (alias `apex://newtab`) | New-tab home |
| `apex://tools` | PDF editor opener, calculator, JSON, Base64, UUID, Tor diagnostics |
| `apex://games` | Game list → per-game pages |
| `apex://docs` | This manual, in-app (privacy, Tor, Shields, legal, …) |
| `apex://changelog` | GitHub-style changelog (Added/Changed/Fixed/Security per release) |

Unknown `apex://` hosts are refused rather than canonicalised to home, and
external `VIEW` deep links are whitelist-checked (scheme, host, no userinfo,
no whitespace/control characters) before anything loads.

## Games

`apex://games` is a card list; tapping a card opens that game's own page
(Back returns to the list).

- **Drop-in HTML games:** put a self-contained folder at
  `app/src/main/assets/games/<folder>/index.html` (+ local CSS/JS/assets) and
  rebuild — it appears automatically, titled from its `<title>`. HTML games
  are served over a fake local origin (`https://apex.games`) via
  WebViewAssetLoader and **refuse all network requests** (offline-only: no
  network, no Tor bypass), fitted to phone width.
- **Bundled HTML games:** 2048 (MIT), Flappy Bird (Apache-2.0), Snake
  (MIT, touch controls), Aim Trainer (HTML) — responsive/touch-first
  titles verified in a mobile browser harness (see
  `assets/games/THIRD-PARTY.md` for credits).

## Permissions

- **Camera / microphone / location:** site prompt first (in-app, names the
  site), then the Android system prompt; nothing is granted silently, and
  background tabs cannot trigger prompts over the foreground tab. Engine-side,
  content permissions default to **deny** unless you stored an explicit
  per-site Allow (Settings → Site permissions).
- **Notifications:** download progress only; denying them is harmless.
- **Downloads/PDF saves:** scoped storage (MediaStore) on modern Android.

## Building

Requirements: JDK 21, Android SDK platform 37.2 + build-tools 37.0.0.
Local setup (script + full guide): [`docs/LOCAL_BUILD.md`](docs/LOCAL_BUILD.md)
— `scripts/setup-local.sh` checks/installs the toolchain and writes
`local.properties`.

```bash
./gradlew assembleDebug     # debug APK (signed via app/signing.p12 when KEYSTORE_PASSWORD is set)
./gradlew testDebugUnitTest # unit tests
```

GitHub Actions (`.github/workflows/build.yml`) is **manual-only** (maintainer
choice — pushes/PRs do not trigger builds; run it from the Actions tab or
`gh workflow run build.yml`). A manual run fetches GeckoView, builds the
Snowflake client (best-effort), fetches tor + obfs4 binaries from Briar Maven
jars into `jniLibs`, runs `assembleDebug` and unit tests, and uploads the APK
artifact plus a short-lived mirror link.

### CI secrets (required/optional)

Set under **GitHub repo → Settings → Secrets and variables → Actions**:

| Secret | Required? | Purpose |
| --- | --- | --- |
| `KEYSTORE_PASSWORD` | **Required for stable signing** | Password of the committed encrypted keystore `app/signing.p12`. Without it, CI uses ephemeral debug keys and every build needs an uninstall/reinstall on-device. |
| `KEY_PASSWORD` | **Required for stable signing** | Key (alias) password for `signing.p12`. |
| `KEY_ALIAS` | Optional | Defaults to `dwip`. Set only if a rotated keystore uses another alias. |
| `PEXELS_API_KEY` | Optional | Rotating home wallpapers. **Rotate/restrict any key that was ever pasted publicly.** |
| `PIXELDRAIN_API_KEY` | Optional | Pixeldrain APK mirror in CI (falls back anonymously without it). |

Passwords exist **only** as CI secrets — never commit them or embed them in the
app. After setting `KEYSTORE_PASSWORD`/`KEY_PASSWORD`, re-run Actions once;
signatures stabilise and future APKs install as in-place updates.

Regenerating the shield rules (after updating filter lists):

```bash
python3 tools/generate_shield_rules.py <list-files...> app/src/main/assets/extensions/apex_shield/rules.js
```

## Project layout

```
app/src/main/java/com/apex/browser/
  MainActivity.kt            entry point, deep-link/intent handling
  ApexApplication.kt         app graph (engine, prefs, downloads, shields)
  engine/                    GeckoView runtime, config YAML, delegates, port bridge
  ui/                        Compose UI: BrowserScreen, MainViewModel, components, panels
  apexInternal/              apex://home|tools|games|docs native pages
  tor/                       Tor controller, Orbot, SOCKS test, daemon host (engine/)
  download/                  streamed downloads + notifications
  data/                      preferences/collections with validation + locks
  shields/                   stats windows
app/src/main/assets/
  extensions/apex_shield/    Shield WebExtension (background, torproxy, content scripts, rules.js)
  games/                     drop-in HTML games (+ THIRD-PARTY.md credits)
tools/generate_shield_rules.py
docs/TOR.md                  Tor architecture notes
```

## Legal

**License:** the Apex browser code in this repository (excluding bundled
third-party components, which retain their own licenses) is released under the
**MIT License** — see [`LICENSE`](LICENSE). In short: use, copy, modify, merge,
publish, distribute, sublicense and sell copies freely, provided the copyright
and permission notices are included in all copies or substantial portions.

> THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
> IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
> FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
> AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
> LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
> OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN
> THE SOFTWARE.

**No warranty / your responsibility.** Apex is provided as-is; no promise is
made that it is private against every adversary, correct on every site, or fit
for any purpose. You are responsible for how you use it and for complying with
the laws of your jurisdiction — in particular, **Tor/anonymity tools are
restricted or illegal in some places**, and bypassing network controls may
violate local rules or terms of service. Do not use Apex to commit crimes,
infringe copyright, harass, or harm others. Encryption/anonymity software can
be export-controlled; check your jurisdiction.

**Trademarks / affiliation.** Apex is an independent personal project, not
affiliated with or endorsed by the Tor Project, Guardian Project (Orbot),
Mozilla, Google, Brave, or any filter-list project. Tor/Orbot, Firefox/
GeckoView, and Android are trademarks of their respective owners; names are
used only to describe compatibility and interoperation.

**Privacy policy.** Apex collects, transmits to Apex-controlled servers,
sells, and shares **zero** user data (there are no Apex servers in the browsing
path). Features that contact third parties are listed exhaustively in
[Privacy model](#privacy-model) above and in `apex://docs` chapter 2, which is
the canonical in-app notice.

**Copyright / DMCA.** Rights holders: open an issue on this repository with
the path and license evidence and any asset that should not be bundled will be
removed promptly.

## Third-party components and licenses

Summaries only — each component's own license governs.

- **GeckoView / Firefox (Mozilla)** — Mozilla Public License 2.0.
- **Jetpack Compose / AndroidX (Google), Kotlin (JetBrains)** — Apache License 2.0.
- **Tor daemon (Briar Maven artefacts), obfs4proxy, Snowflake client** — BSD-3-Clause (Tor Project / Briar).
- **Filter lists** — EasyList / EasyPrivacy: GPLv3+ community lists; uBlock Origin lists: GPLv3. The compiled rules table derives from them.
- **Bundled HTML games** — 2048: MIT License, © Gabriele Cirulli; Flappy Bird: Apache License 2.0, © nebez; Snake: MIT License, © Manuel Cerón; Aim Trainer (HTML): original for Apex. See `app/src/main/assets/games/THIRD-PARTY.md` and each folder's license file.
- **Apex launcher logo** — original project artwork.

## Security reporting

Please report vulnerabilities privately via GitHub Security Advisories on this
repository (or an issue without exploit details if advisories are unavailable):
affected version/build, impact, and minimal reproduction steps. Do not post
working exploits against third-party websites publicly.

## License

MIT — see [LICENSE](LICENSE). Bundled third-party components keep their own
licenses (above).
