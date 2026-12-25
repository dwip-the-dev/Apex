package com.apex.browser.apexInternal.docs

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.apex.browser.apexInternal.InternalHeader
import com.apex.browser.apexInternal.ToolCard

/**
 * apex://docs — the complete in-app manual: privacy model, Tor guide,
 * Shields, feature reference, permissions, data handling,
 * troubleshooting, building, and the legal notices. Content is bundled
 * with the app; nothing here is fetched from the network.
 */
@Composable
fun ApexDocsPage() {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
    ) {
        InternalHeader(
            "Documentation",
            "apex://docs · the complete Apex manual — privacy, Tor, Shields, features, and legal notices"
        )

        DocsSection(
            title = "1. What Apex is (quick start)",
            initiallyExpanded = true,
            body = """Apex is a private Android browser built with Mozilla's GeckoView engine and a native Kotlin/Jetpack Compose interface. There is no account, no sign-in, no cloud sync, no telemetry, and no analytics SDK anywhere in the app.

Getting started takes about a minute:

• Open Apex — you land on the home page (apex://home) with the search field, your recent pages, shortcuts to Tools/Games/Docs, and a privacy strip showing what Shields has blocked.

• Type in the search field or address bar to search or navigate. Swipe down on the address bar to jump into search; swipe left or right on it to switch tabs.

• Tap the lock icon in the address bar for the Shields panel (ads/trackers blocked on this page, per-site controls). Tap the tab-count button for tabs, and the three-dot menu for everything else (bookmarks, history, downloads, reader, translate, hide element, autofill).

• Read the Tor section below (chapter 3) before deciding whether to route traffic through Tor. Tor is off by default and changes where your traffic exits; understand the trade-offs first.

• Everything on this page — and the whole app — works offline except the pages and services you yourself choose to use (your search engine, the sites you visit, optional DoH, optional home wallpapers, and Tor if you enable it)."""
        )
        Spacer(Modifier.height(14.dp))

        DocsSection(
            title = "2. Privacy promise — what Apex does and does not collect",
            body = """The short version: Apex itself collects nothing. There is no Apex account, no user ID, no analytics, no advertising SDK, no crash-reporting phone-home, and no server operated by Apex that your browsing touches.

What stays on your phone, under Android's per-app sandbox (only Apex, root, or a device backup you control can read it): history, bookmarks (including text you save with a bookmark), open-tab state for normal tabs, downloads ledger, site permissions, Shields statistics, form-helper drafts (in the tab's session only), your autofill profile, and settings. Uninstalling Apex deletes all of it.

Things that DO leave the phone, only because the feature inherently needs a network — and only from the feature you invoked:

• Pages you visit and searches you run go to the sites/search engine you chose (default DuckDuckGo; changeable in Settings → Search). That is normal browsing; those services see what any browser would send them.

• Encrypted DNS (DoH) is OFF by default. If you turn it on in Settings, DNS queries go over HTTPS to Cloudflare (1.1.1.1) instead of your ISP resolver. Under Tor, DoH is always disabled and DNS stays inside Tor.

• Home-page wallpaper photos are fetched from Pexels when a Pexels API key is configured in the build. Fetches are suppressed entirely for private tabs and while Tor routing is active, and images are cached on-device afterwards. No page you visit is ever sent to Pexels.

• Favicons (site icons) are fetched from the sites you visit/bookmark and cached locally.

• When you focus the address bar, Apex may pre-connect (DNS + TLS handshake only, no request) to your search engine or a typed host to make navigation feel faster. Pre-connect never runs for private tabs, under Tor, or to .onion hosts.

• The Tor connectivity test (chapter 3) contacts check.torproject.org through Tor, on demand only, when you press the button.

Private tabs: a private tab uses a separate, in-memory Gecko session. Its history, cookies, storage, and downloads-referrer are not written to the normal profile, suggestions never include it, and closing it discards the session. Explicit actions you take from a private tab (saving a bookmark, downloading a file you chose to download) still do what they say — Apex does not silently pretend those did not happen; bookmark text capture and download referrers are stripped for private-origin items.

What Apex never does: sell data (it has none), show ads (the browser itself contains no advertising), fingerprint you for third parties (Shields farbles canvas/audio readbacks — see chapter 4), or quietly change your search engine, homepage, or network route. Engine changes that need a restart (Tor on/off, encrypted DNS, force-dark for sites) tell you so and wait for your tap."""
        )
        Spacer(Modifier.height(14.dp))

        DocsSection(
            title = "3. Tor — complete guide",
            body = """Tor routes your browsing through volunteer-run relays so websites see a Tor exit relay's IP instead of yours, and your network provider cannot see which sites you visit (it sees only Tor traffic). Apex ships a complete Tor engine: no separate Orbot app is required.

Choosing the engine (Settings → Network, or the Tor card on apex://tools):

• Direct — normal browsing, your real IP visible to sites and your provider sees destinations from DNS/SNI metadata as with any browser.

• Built-in Tor (default when Tor is enabled) — Apex bundles the tor 0.4.8 binary and obfs4 transport in the APK. On first use it installs (extracts) the bundled binary locally and starts the daemon automatically; there is nothing to tap. The Settings card shows live status: not installed / installing (with progress) / installed-stopped / starting / bootstrapping percentage / connected. When installed and stopped there is also a red Delete action: it stops the daemon and removes the extracted binary, transports, data directory (keys, caches, logs) — a fresh identity on reinstall. The copy inside the APK itself is Android-owned and always remains; Install simply reuses it.

• Orbot — if you prefer, Apex can drive the Orbot app (org.torproject.android) instead: Start Orbot / Open Orbot buttons, a one-tap copy-bridges-to-Orbot flow, and detection of whether Orbot is installed. Apex never forces Orbot; the built-in engine is the default.

How routing works in Apex: Gecko is configured with a SOCKS5 proxy at 127.0.0.1:9050 (editable in Settings) with remote DNS resolution (your device never resolves visited hostnames locally), proxy failover to direct connections is disabled (failover_direct: false), and DoH is forced off while Tor is on. HTTP/3 (QUIC) is disabled under Tor because the SOCKS proxy is TCP-only — QUIC traffic would bypass it over UDP. If the daemon is down while Tor routing is applied, page loads fail closed with a network error instead of silently going direct. An orange/green Tor chip in the address bar shows routing is active.

.onion sites: .onion addresses only resolve inside Tor. Apex refuses to load them when Tor routing is not applied (they error instead of leaking to your local resolver) — this includes obfuscated forms (percent-encoded or fullwidth spellings are normalized before the check). The Settings card has one-tap shortcuts for the DuckDuckGo onion service in a normal tab and in a private tab.

Testing: the Tor diagnostics card (apex://tools) has a Test Tor button. It performs an HTTPS request to check.torproject.org THROUGH the configured SOCKS endpoint, verifies the TLS certificate hostname, and only an HTTP 200 response containing IsTor true counts as confirmed — it then shows your exit IP. Anything that squats on localhost:9050 without valid Tor credentials cannot fake a pass this way.

Bridges and censorship circumvention: if your provider blocks Tor, paste bridge lines into Settings → Bridges. Apex validates them, writes them into the daemon's torrc, and can copy them for Orbot. obfs4 bridge support is bundled; Snowflake support is built by CI where the toolchain succeeds (its absence degrades to obfs4/relays, never to direct). Bridge lines are secrets — anyone holding them can use your bridge — treat exports accordingly; Apex keeps them only on-device.

Restart-to-apply: switching engine, SOCKS endpoint, or isolation needs a process restart so Gecko picks up new network preferences, and so the daemon can be stopped cleanly. The Tor card shows a Restart Apex to apply Tor button in that state, and the app relaunches itself after exiting (activity + broadcast alarm paths). On Android 13+, exact alarms are denied by default; if asked, grant Allow exact alarms (for auto-restart) — one system toggle — so the relaunch is instant instead of batched by the OS.

Per-site circuit isolation (experimental, off by default): with IsolateSOCKSAuth on the Tor side, Apex passes a per-site SOCKS username derived from the registrable domain, giving each site a separate circuit. It silently falls back to the shared circuit when the proxy API is unavailable. Results are experimental — verify with the Test Tor/exit-IP readout if you depend on it.

Downloads under Tor: in-page downloads stream through Gecko, i.e. through Tor. The system DownloadManager path is refused whenever Tor is selected (it would bypass the proxy and leak your real IP), including context-menu downloads and retries — download again from the page instead.

Limits you should know: Tor hides your IP from websites; it does not make you anonymous to a website you log into, does not encrypt data end-to-end (use HTTPS — Apex's HTTPS-only mode helps), and exit relays can see unencrypted (http) traffic. Latency is higher. Tor is illegal or restricted in some jurisdictions — see the legal chapter before enabling it where you live."""
        )
        Spacer(Modifier.height(14.dp))

        DocsSection(
            title = "4. Shields — ads, trackers, and fingerprinting",
            body = """Shields is Apex's built-in protection layer, driven by a WebExtension that implements uBlock-Origin-style filter semantics against EasyList, EasyPrivacy, and uBlock Origin lists, compiled at build time into a local rules table (tools/generate_shield_rules.py). Nothing is fetched at runtime; the lists ship inside the app.

What Shields blocks: ad and tracker network requests (including first/third-party distinctions, domain= restrictions, redirect-to-resource replacements such as noop.js, and important/exception rules), generic cosmetic hiding (13,000+ generic selectors applied per page, memoised per navigation), and specific cosmetic rules (#@# exceptions honoured). Main-frame navigations are never blocked — a rule can stop a page's subresources, never your ability to navigate.

Protection toggles and what they actually gate (the UI greys out toggles the engine would ignore):

• Shields (master) — when off, tracker blocking and the Shield extension pause; cookie behaviour, HTTPS-only mode, and DoH keep their own independent settings (the panel tells you this instead of pretending everything is inert).

• Block trackers — Enhanced Tracking Protection in Gecko plus the Shield extension. Essential-media allowlist: googlevideo.com videoplayback, ytimg.com images, and youtubei player API calls (except the ad-break endpoint) are allowed so YouTube keeps working with Shields on, while DoubleClick/pagead ad calls stay blocked. If a page breaks, first try toggling Shields for the site to confirm it is Shields; then report the site.

• Block third-party cookies — Gecko cookie behaviour set to reject third-party cookies (with cookie purging). Applies after restart.

• Fingerprinting protection — Gecko fingerprinting resistance, active only when Shields and Block trackers are both on (applies after restart). The farble content script additionally adds deterministic noise to canvas/audio readbacks; note farbling from an isolated content-script world may be inert to page-world code in some GeckoView builds — the Gecko-level protection is the reliable layer.

• HTTPS only — upgrades http:// navigations to https:// (except .onion). Toggle anytime; takes effect on next navigation.

• Encrypted DNS (DoH) — Cloudflare over HTTPS; off by default; always off under Tor; applies after restart.

Debouncing: known redirector/tracker-bounce services (Google, DuckDuckGo, Facebook, YouTube, Reddit, LinkedIn, TikTok and others) are unwrapped to their final destination in-page, without a network round trip, so bounce-trackers never fire.

Per-site JavaScript blocking: the lock/Shields panel or page menu can block JavaScript for the current site only (persisted per host). Camera/microphone site prompts always ask first (see chapter 7).

Hide element: Page menu → Hide element starts a picker: tap any element to hide it on this site, permanently (stored per site; cosmetic rules rebuild from storage). If the picker does not appear on a page loaded before the Shield extension copy was updated, reload the page first.

Statistics: the Shields panel counters (trackers/ads/HTTPS upgrades) count since the last Reset statistics — Gecko content-blocking events only for that view; engine request decisions are separate. The home-page chart shows blocked totals over the last 24 six-hour windows stored on-device.

Legal note for filter lists: EasyList/EasyPrivacy/uBlock lists are GPL-licensed community projects; see chapter 11."""
        )
        Spacer(Modifier.height(14.dp))

        DocsSection(
            title = "5. Everyday browsing — tabs, gestures, reader, PDF, downloads",
            body = """Tabs: count button opens the tab sheet (search tabs by title/URL, switch, close, close duplicates, reopen closed tabs, new normal/private tab). Tabs sleep after 30 minutes idle in the background to save memory; tap to wake. The 100-tab cap protects stability — past it, new-tab requests are refused gracefully. Pull down on the home page to rotate its wallpaper.

Gestures: swipe down on the address bar to search (focus + suggestions); swipe left/right on the address bar to switch tabs; pull-to-refresh on a web page fires only when you are already at the top and still pulling outward at release (scrolling up never triggers it). The page content honours overscroll from the site itself.

Address bar: shows the hostname when idle (full URL when focused/editing, always full for apex:// pages). One trailing action at a time: clear while editing, stop while loading, reload when idle. The lock is mint when Shields protection is actually applied and red when it is off; a Tor chip appears while Tor routing is active. Suggestions (when enabled) combine your open tabs (tap switches tab — private tabs excluded), bookmarks, history, and a plain web search. Nothing leaves the device to build suggestions.

Back behaviour, in order: close suggestions/address editing → reader/PDF/media overlays → prompts → panels/sheets → find bar/fullscreen → Tools/Games/Docs go home (apex://home) → page history → new-tab page → close tab (if more than one) → exit app. System Back and toolbar Back follow this chain; overlays and panels never destroy a tab from underneath.

Reader + Listen: Page menu → Reader mode extracts readable text via Gecko's page extractor into a distraction-free view (font size adjustable, Back closes the reader itself). Listen uses Android on-device text-to-speech chunk-by-chunk; the button returns to Listen when speech finishes or errors, Stop halts it, and if the device has no TTS engine the panel says voice is unavailable instead of failing silently.

Translation: when Gecko detects a foreign-language page, a Translate this page pill appears (suppressed while pull-to-refresh is animating). Translate converts the page; View original restores it. Translation uses Gecko's built-in translation models where available.

Find in page: menu/toolbar find with live match counts (e.g. 1/2), next/previous, and clean close. It never fires on blank queries.

PDF: apex://tools → PDF editor opens a PDF from an https URL. Draw, add text, and sign with colour selection (the selected colour is ringed), undo per page (acts on the last-touched page and disables when empty), clear page. Save flattens annotations into a new PDF written to public Downloads with a collision-safe name; failures surface in the editor instead of vanishing. The Gecko built-in PDF viewer handles PDFs opened directly in tabs (including its Download button, which streams through Apex's download manager — and through Tor when Tor is on).

Downloads: triggered from links/context menus in-page, streamed through Gecko to Downloads storage, with Apex notifications showing progress, speed, and ETA, plus Cancel/Open/Retry actions. Completed-row delete really deletes the file (with confirmation); queued/downloading/paused rows can be cancelled or removed; failed rows retry (the old failed row is retired once the new download starts). Percentages are honest: unknown sizes show bytes transferred with an indeterminate bar, and overshoot counts are reported as unknown rather than a fake 100%. Under Tor, system-DownloadManager paths are refused (chapter 3). Downloads survive restarts (rows restore; in-flight streams are failed safely rather than half-written).

Form helper & autofill: drafts typed into forms are autosaved per tab (session storage; passwords are never saved by Apex) and restored after reloads/failed submissions with a tap-to-clear chip. Page menu → Autofill opens the on-device profile panel (name/email/phone/address/company): Save & fill stores it in extension storage on this device only; Fill only applies without saving. Passwords are never filled by Apex — use your password manager for credentials.

Copy-link hygiene: context-menu Copy clean link strips known tracking parameters (fbclid, gclid, and friends) before the URL reaches your clipboard.

Home page: rotating Pexels-backed wallpapers (tap the lock strip for photo credit; pull to refresh for a new one), Favorites (bookmarks) with an Add shortcut, Frequently visited top sites from local history, Recent capped at five entries with See all → History, a blocked-trackers/ads chart when Shields is on, manual bookmark adding (typed URL + name), real favicons everywhere, and shortcuts to apex://tools, apex://games, and this manual (type apex://docs). History is grouped by day. A Safari-style Reading List saves pages for later from the menu (Library → Reading List) and is included in local backups.

Internal pages: apex://home (new tab), apex://tools (PDF, calculator, JSON formatter with error-aware output and copy of results, Base64 encode/decode, SHA-256 hash, UUID generator that survives collapsing the card, and Tor diagnostics), Settings → Backup & restore for a local JSON export/import of bookmarks, history and search engines, apex://games (chapter 6), apex://docs (this page), apex://changelog (GitHub-style release changelog). Unknown apex:// hosts are refused, and external deep links can only open the canonical internal pages."""
        )
        Spacer(Modifier.height(14.dp))

        DocsSection(
            title = "6. Games — drop-in HTML games",
            body = """apex://games is a card list in the same style as apex://tools. Tapping a card opens that game's own full page (with a back header; system Back returns to the list).

HTML games (drop-in): any self-contained HTML/CSS/JS game folder placed at app/src/main/assets/games/<folder-name>/index.html is discovered automatically at runtime and listed by its HTML title element (falling back to a prettified folder name). No Kotlin changes and no code registration are needed — rebuild the APK and the game appears. Examples you can paste in: a snake folder, a 2048 folder, a memory-match folder — anything that runs from a single index.html plus local relative assets.

Rules for HTML games in Apex: they must be fully offline/self-contained. Games are served from APK assets over a fake local origin (https://apex.games) via WebViewAssetLoader — that origin is what lets ES-module game scripts load (module scripts are CORS-blocked on file://), while every request to any other origin is refused and network loads are blocked at the WebView level, so games cannot phone home, cannot bypass Tor, and cannot read other app data. Games run in a separate WebView, outside Gecko: Shields, cosmetic filtering, farbling, forcedark, and form-helper content scripts never apply to them. JavaScript and DOM storage are enabled for the game sandbox; file-access flags are off. Desktop-sized layouts are fitted to phone width automatically, keyboard games (Tetris, Pacman, Bounce) get an on-screen D-pad, and Bounce also forwards touch drags to the paddle. If a game page fails to load, Apex shows a Retry prompt instead of a blank screen. A folder without index.html (such as the shared utils library some imported games use) is treated as a library, not a game.

Bundled today: 2048 (MIT, by Gabriele Cirulli; touch swipe + keyboard, fully responsive), Flappy Bird (Apache-2.0, by nebez; tap to flap), Snake (MIT, by Manuel Cerón; built-in touch D-pad), and Aim Trainer (HTML) written for Apex. Earlier desktop-layout games (Tetris, Pacman, Bounce, Defender, Spider) were removed in favor of these purpose-built responsive titles. Keyboard-first imported games may want on-screen controls on touch devices — that is a per-game addition, made in the game's folder."""
        )
        Spacer(Modifier.height(14.dp))

        DocsSection(
            title = "7. Permissions — camera, microphone, location, and asks",
            body = """Android permissions Apex can request, and why:

• Camera + microphone (CAMERA, RECORD_AUDIO, MODIFY_AUDIO_SETTINGS): only when a website uses WebRTC (video calls, voice search, web recordings). Flow: the website asks Gecko → Apex shows an in-app prompt naming the site → only after you allow there does Apex ask Android for the OS permission → only after both does the site get access. Denying either layer denies cleanly; nothing is granted silently, and background tabs cannot pop these prompts over your current tab.

• Location (ACCESS_FINE/COARSE_LOCATION): only when a site requests geolocation, through the same site-prompt-first flow, and only if you previously allowed that site in Settings → Site permissions. Default for geolocation prompts without a stored user choice is deny.

• Notifications (POST_NOTIFICATIONS): download progress/completion notifications. Denying only silences notifications; downloads still work.

• Storage/Downloads: saving downloads and edited PDFs to public Downloads uses scoped storage (MediaStore) on modern Android; no broad storage permission is needed.

Stored per-site choices (Settings → Site permissions) are Allow / Ask / Deny per site and capability, applied by the engine: only an explicit stored Allow is honoured by the engine for content permissions; Ask-prompt capabilities (geolocation, notifications, storage, DRM, autoplay and similar) are denied by default rather than left hanging. Tracking-related permission requests are always denied. There is deliberately no silent auto-grant path.

Removing Apex's Android permissions (system Settings → Apps → Apex → Permissions) is always safe: features that need them simply ask again next time."""
        )
        Spacer(Modifier.height(14.dp))

        DocsSection(
            title = "8. Your data, clearing, and keeping or removing Apex",
            body = """Where things live (all inside the app sandbox on this device): settings and collections (history/bookmarks/search engines/downloads ledger/site permissions) in app preferences; Gecko profile data (cookies, cache, storage, certificates) in the Gecko profile directory; Tor keys/state/logs in the Tor data directory; HTML games copied into cache; wallpapers/favicons cached locally. Android's full-device encryption protects the sandbox at rest; Apex adds no extra plaintext stores anywhere else, and (by design choice) the app opts out of cloud backup (allowBackup=false) so Apex data is not uploaded to Google Drive backups.

Clearing controls (Settings):

• Clear browsing history — permanently deletes history entries (confirmed first).

• Clear cookies, cache and site data — deletes cookies/cache/site storage AND your history, and resets Shields statistics (tabs, bookmarks, and downloads are retained). The confirmation lists all of this before you confirm.

• Per-entry deletes in History/Bookmarks/Downloads/Search engines all confirm first. Deleting a completed download deletes the underlying file; deleting queued/active rows removes the ledger entry and cancels work.

• Reset statistics (Shields panel) zeroes counters only; protection settings are untouched.

Private tabs leave no persisted trace in Apex's own stores (chapter 2); Gecko private-session data dies with the tab/process.

Updating: installing a newer signed build over Apex keeps your data. Builds signed with a different key cannot update in place (Android refuses) — that is the signature growing teeth, not data loss: back up first (settings are the sensitive part), uninstall, install, restore. Stable CI signing (chapter 10) exists precisely to avoid this churn.

Uninstalling Apex deletes the sandbox completely, including Tor keys — a reinstall starts with a fresh Tor identity."""
        )
        Spacer(Modifier.height(14.dp))

        DocsSection(
            title = "9. Troubleshooting & FAQ",
            body = """Tor will not connect / Test Tor fails: confirm the Tor chip and routing state on apex://tools; press Test Tor and read the exact result (confirmed shows the exit IP; failures name the endpoint). If the daemon is installed but stopped, Start it from Settings. If bridges are configured they must be valid and reachable from your network. If nothing works on your network (hotel/café captive portals and some ISPs block Tor), bridges (chapter 3) or a different network are the next steps. Exit relays being slow is normal; New circuit (Tor card) rotates the exit.

Restart-to-apply seems to do nothing: some settings only apply to a fresh Gecko runtime (Tor engine/endpoint, DoH, force-dark for sites, cookie/fingerprinting behaviour). Use the Restart Apex to apply buttons offered in those cards. If the app closes but does not relaunch, grant exact alarms: Settings (in Apex) → Network → Allow exact alarms (for auto-restart), flip the system toggle for Apex, then restart again. On aggressive battery optimizers, also exempt Apex from battery optimization (system Settings → Battery → Apex → Unrestricted) so the relaunch alarm is not deferred.

A page is blank or broken with Shields on: open the Shields panel and note the lock state; test with Shields off to isolate. Common causes are per-site JavaScript blocking (turn it back on for that site), aggressive cosmetic filtering on news sites (hide-element rules are per-site — delete/reload), or the site requiring third-party cookies (Settings → Privacy: uncheck Block third-party cookies, restart, retest). YouTube is allowlisted for essential media (chapter 4); if the player is black, check that Block trackers is actually on (its toggle is gated by the Shields master switch) and reload.

Downloads stuck or refused: under Tor, DownloadManager-based downloads are refused on purpose (they would bypass Tor) — download from the page instead (in-page downloads stream through Tor). Unknown-size files legitimately show an indeterminate bar with bytes-so-far. A paused row can be cancelled/removed and retried; there is no resume API yet. If a completed file will not open, use Open from the row (it resolves through the stored URI) rather than a file manager guess.

Camera/microphone not working: allow the site at BOTH prompts (Apex's in-app site prompt, then Android's system prompt), check Settings → Site permissions for that site is not Deny, and confirm no other app is holding the camera. Reload the page after granting.

PDF editor niggles: Undo/Clear act on the last page you actually drew/texted on (label shows the page number) and disable when empty. Save failures are shown in-editor (usually storage permission or a corrupted source PDF). The URL opener requires a well-formed http/https PDF URL.

Text is tiny/huge in Reader: A−/A+ clamp at 13sp–32sp and disable at the bounds. Listen saying voice unavailable means the device TTS engine failed to initialise — install any TTS engine (system Settings → Accessibility → Text-to-speech) or use Reader without Listen.

Games will not load / black screen: reload the game page; HTML games are offline by design (a game that waits on CDN/network assets will never load — that is the sandbox working). Keyboard-first games need their keyboard/touch controls; report which game and device.

Everything seems stuck after an update: restart Apex once (Settings → Data has clears if needed), then Test Tor / reload the page. Engine-level changes (chapter 3/4 restart list) explain most one-time weirdness."""
        )
        Spacer(Modifier.height(14.dp))

        DocsSection(
            title = "10. Building Apex, CI, and the repository secrets",
            body = """Source: github.com/dwip-the-dev/Apex (Kotlin/Jetpack Compose + GeckoView; Shield rules generated by tools/generate_shield_rules.py from EasyList/EasyPrivacy/uBlock lists).

Building locally: JDK 21, Android SDK platform 37.2 + build-tools 37.0.0, then ./gradlew assembleDebug. Debug APKs are signed with the committed encrypted owner keystore (app/signing.p12, alias dwip) when KEYSTORE_PASSWORD is present in the environment, otherwise with the ephemeral debug key. Release builds take signing from KEYSTORE_FILE/KEYSTORE_PASSWORD/KEY_ALIAS/KEY_PASSWORD environment variables when set.

CI (GitHub Actions, .github/workflows/build.yml) is manual-only by maintainer choice (Actions tab → Run workflow, or gh workflow run build.yml; pushes and PRs do not trigger builds): JDK 21, GeckoView fetch/cache, Snowflake client build (best-effort), tor + obfs4 binaries fetched from Briar Maven jars into jniLibs, assembleDebug, unit tests, APK artifact plus a short-lived mirror link. Local builds are the default gate — see docs/LOCAL_BUILD.md. The workflow token is read-only.

Repository secrets (Settings → Secrets and variables → Actions on GitHub) — exactly these names:

• KEYSTORE_PASSWORD — REQUIRED for stable signing. The password of file app/signing.p12. Without it, CI falls back to ephemeral debug keys and every build needs an uninstall/reinstall on device.

• KEY_PASSWORD — REQUIRED for stable signing. The key (alias) password inside signing.p12. (Both passwords are the owner's keystore passwords; they exist only as CI secrets and must never be committed, pasted into issues, or embedded in the app.)

• KEY_ALIAS — OPTIONAL. Key alias; defaults to dwip for the committed keystore. Set only if you rotate to a keystore with a different alias.

• PEXELS_API_KEY — OPTIONAL. Enables rotating home wallpapers. Rotate/restrict any key that was ever pasted anywhere public; the app suppresses wallpaper fetches for private tabs and under Tor regardless.

• PIXELDRAIN_API_KEY — OPTIONAL. Enables the Pixeldrain APK mirror upload in CI; without it the workflow falls back to another anonymous mirror (and always uploads the Actions artifact).

Until KEYSTORE_PASSWORD/KEY_PASSWORD are set, treat every CI APK as uniquely signed. After they are set, re-run Actions once: signatures stabilise and future updates install in place over older Apex builds (same keystore), keeping your data."""
        )
        Spacer(Modifier.height(14.dp))

        DocsSection(
            title = "11. Legal — license, warranties, trademarks, third parties",
            body = """License: Apex (the browser code in this repository, excluding bundled third-party components which keep their own licenses below) is released under the MIT License:

Permission is hereby granted, free of charge, to any person obtaining a copy of this software and associated documentation files (the Software), to deal in the Software without restriction, including without limitation the rights to use, copy, modify, merge, publish, distribute, sublicense, and/or sell copies of the Software, and to permit persons to whom the Software is furnished to do so, subject to the following conditions: The above copyright notice and this permission notice shall be included in all copies or substantial portions of the Software. THE SOFTWARE IS PROVIDED AS IS, WITHOUT WARRANTY OF ANY KIND, EXPRESS OR IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY, FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM, OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE SOFTWARE.

No warranty, no liability: Apex is provided as-is. The authors make no promises that it will be private against every adversary, correct on every site, or fit for any particular purpose. Browser security is a moving target; combine Apex with sensible habits (HTTPS, updates, least-privilege permissions) and your own judgment.

Your responsibilities and the law: you are responsible for how you use Apex and anything you download or view with it, and for complying with the laws of your country and locality. In particular: Tor and anonymity tools are restricted or illegal in some jurisdictions, and circumventing network controls may violate local rules or terms of service — check before you enable Tor. Do not use Apex (or Tor) to commit crimes, infringe copyright, harass, or harm others; blocking ads on sites you use is a local filtering tool, and site terms/network policies still apply to you. Filter lists are community data files shipped for filtering; Apex does not republish the underlying web content they reference.

Trademarks and affiliation (important): Apex is an independent personal project. It is NOT affiliated with, endorsed, or sponsored by the Tor Project, the Guardian Project (Orbot), Mozilla, Google, Brave, or any filter-list project. Tor and Orbot are trademarks of their respective owners; Firefox and GeckoView are trademarks of the Mozilla Foundation; Android is a trademark of Google LLC. Names are used only to describe compatibility/interoperation. The Tor onion addresses and bridges you choose to use are third-party services with their own terms.

Third-party components and their licenses (summaries — the component licenses govern; see each project's license text):

• GeckoView / Firefox (Mozilla) — Mozilla Public License 2.0. GeckoView is the rendering/network engine; its source is available from Mozilla.

• Jetpack Compose, AndroidX, Kotlin (Google/JetBrains) — Apache License 2.0.

• Tor daemon binary (via Briar Project Maven artefacts) — BSD-3-Clause (Tor Project). obfs4proxy — BSD-3-Clause. Snowflake client (built in CI when available) — BSD-3-Clause.

• Filter lists — EasyList and EasyPrivacy are GPLv3 (or later) community lists; uBlock Origin lists are GPLv3. The generated rules table in the app derives from them; list authors' terms apply to the list data.

• Bundled HTML games: 2048 (MIT, Gabriele Cirulli), Flappy Bird (Apache-2.0, nebez), Snake (MIT, Manuel Cerón), Aim Trainer HTML (original) — each folder in assets/games carries its LICENSE; credit in assets/games/THIRD-PARTY.md.

• Icons/emoji/workspace assets — the Apex launcher logo is original artwork for this project.

Privacy policy (the whole policy, because there is no data collection to describe): Apex collects, transmits to Apex-controlled servers, sells, and shares ZERO user data. There are no Apex servers in the browsing path. Features that contact third parties (your chosen search engine, visited sites, optional Cloudflare DoH, optional Pexels wallpapers, Tor relays you route through, favicon hosts) are listed exhaustively in chapter 2; those third parties see what the feature inherently sends them, under their own privacy policies. Web extensions bundled with Apex (Shield) process everything locally in the browser process. This page (apex://docs) is the canonical in-app privacy notice; the GitHub repository carries the same text in README.md.

Copyright/DMCA and contact: rights holders and users can reach the maintainer through the GitHub repository (dwip-the-dev/Apex) — issues for security reports (please do not post working exploits of third-party sites publicly; describe impact and affected versions), and pull requests for corrections. If any bundled third-party asset should not have been included, open an issue with the path and license evidence and it will be removed promptly.

Government/export note: encryption and anonymity software can be export-controlled or import-restricted in some countries. By downloading or using Apex you accept responsibility for checking your jurisdiction."""
        )
        Spacer(Modifier.height(14.dp))

        DocsSection(
            title = "12. Known issues & honest limitations",
            body = """• Snowflake transport: CI builds the Snowflake client from source when the Go toolchain succeeds; on builds where it is missing, Snowflake bridges are unavailable (obfs4 and plain relays still work). Check the build summary if you depend on Snowflake.

• Autofill / Hide element delivery: menu actions travel native-port → Shield background → active-tab content script. Delivery now retries for several seconds and falls back to script injection, and the engine queues actions until the port connects — but a page loaded before the Shield extension was first installed/enabled may still need one reload. If a panel never appears after reload, that is a bug to report with the page URL type (not credentials).

• Farbling: canvas/audio noise injection from a content script may not reach page-world code under GeckoView's isolated worlds in all builds; Gecko-level fingerprinting resistance is the dependable layer.

• Per-site circuit isolation is experimental (chapter 3).

• Cosmetic filtering payload: the full generic selector set ships per navigation (memoised); very low-end devices may feel page-load cost on selector-heavy sites.

• Downloads resume: paused downloads cannot resume in place yet (cancel/retry works honestly instead).

• Reader extraction depends on Gecko's extractor; some pages (paywalls, script-only apps) yield little text — that is reported in-app rather than hidden.

• Tor exit relays vary; latency and occasional site CAPTCHAs/bot-checks are properties of the Tor network, not Apex bugs. Direct-connection sites that require your real IP (some banking/DRM flows) will not work over Tor — switch engine to Direct for those.

• This manual ships inside the APK: after updating Apex, apex://docs always matches the build you are running."""
        )
        Spacer(Modifier.height(28.dp))
    }
}

@Composable
private fun DocsSection(title: String, initiallyExpanded: Boolean = false, body: String) {
    ToolCard(title, initiallyExpanded = initiallyExpanded) {
        body.split("\n\n").forEachIndexed { index, paragraph ->
            if (index > 0) {
                Spacer(Modifier.height(10.dp))
            }
            Text(
                paragraph,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(end = 4.dp)
            )
        }
    }
}