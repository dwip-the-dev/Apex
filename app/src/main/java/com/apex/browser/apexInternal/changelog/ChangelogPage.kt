package com.apex.browser.apexInternal.changelog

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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.apex.browser.apexInternal.InternalHeader
import com.apex.browser.apexInternal.ToolCard

/**
 * apex://changelog — GitHub-style changelog (Keep a Changelog grouping:
 * Added / Changed / Fixed / Removed / Security), newest first. Bundled
 * with the app; mirrors the GitHub Releases pages.
 */
@Composable
fun ApexChangelogPage() {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
    ) {
        InternalHeader(
            "Changelog",
            "apex://changelog · what's new in Apex — mirrors GitHub Releases"
        )

        VersionCard(
            title = "0.1.4-beta",
            badge = "2026-12-25 · prerelease",
            initiallyExpanded = true
        ) {
            Group("Added") {
                item("apex://tools — SHA-256 hash tool, URL encode/decode, and an on-device password generator alongside calculator, JSON, Base64 and UUID.")
                item("Settings → Backup & restore: export bookmarks, history and search engines to a local JSON file and merge a backup back in (validated, de-duplicated; cookies, passwords and private tabs are never included).")
                item("Home → Frequently visited (iOS Safari-style top sites from local history) and History grouped by day (Today / Yesterday / date).")
                item("Long-press a link → Open in private tab.")
                item("Settings → Set Apex as your default browser (Android 10+ role request), Downloads → Clear completed, and Tabs → Close private.")
                item("Safari-style Reading List: save the current page from the menu, browse/search it under Library → Reading List, and include it in local backups.")
            }
            Group("Changed") {
                item("Apple/iOS-inspired UI polish: floating translucent capsule address bar with hairline border, soft chrome fade into the page, large bold screen titles, grouped rounded cards with hairline row separators, and a destructive-red action row.")
                item("Shields stats writes are serialized under one lock so HTTPS-upgrade counts cannot be lost.")
                item("Theme: semantic status colors now meet contrast on light and dark surfaces; missing surface roles defined for all schemes.")
            }
            Group("Fixed") {
                item("Tor stop/start race: stopping no longer cancels or kills a newer start; Tor settings no longer auto-contact the check service.")
                item(".onion guard normalizes NFKC before separators and percent-decodes Unicode dots (e.g. “abc｡onion”, %EF%BD%A1) so they cannot bypass the fail-closed guard.")
                item("Favicon fetches respect Tor routing (no direct fetch leaks while Tor is applied), verify redirects, and the in-memory cache is bounded.")
                item("Media viewer / image viewer refuse non-http(s) URLs and private/Tor sessions instead of fetching outside the proxy; the load guard fails closed for unknown URL schemes.")
                item("Extension switches refresh after the async enable/disable completes; download Retry stays usable after a blocked retry; search engine dialog validates the URL.")
                item("Restart-to-apply waits for the tab snapshot to persist before exiting; restored tabs are persisted after restore.")
                item("Address bar no longer drops what you are typing when the page URL changes; background tabs cannot raise a context menu over the foreground tab; new tabs suspend the outgoing session.")
                item("PDF save cleans up its MediaStore row on any failure; Reader Listen tracks the last accepted TTS chunk; JSON tool trailing-content check fixed.")
                item("Wallpapers reject absurd image dimensions; game error screen no longer cleared by onPageFinished; home blocked-count no longer double-counts ads.")
                item("Shields rescue parser no longer applies \$to/\$denyallow as origin filters; Clear browsing data in the menu asks for confirmation.")
                item("Shield proxy settings API call sends the proper { value: { proxyType: ‘socks’ … } } payload; autofill fills first/last name correctly.")
                item("Clear browsing data confirmation from the menu now actually shows; picking a suggestion releases keyboard focus; Tabs header actions no longer squeeze/clip the title and tab search updates live; suggestions list scrolls on short screens.")
                item("Private tabs cannot be pinned to the home screen; direct PDF/download fetches refuse while Tor is enabled (even restart-pending); favicon fetch gate no longer retains the view model; Save as PDF runs off the main thread and cleans up on failure; final tab state is flushed and Gecko sessions closed on clear.")
            }
        }
        Spacer(Modifier.height(14.dp))

        VersionCard(
            title = "0.1.3-beta",
            badge = "2026-12-10 · prerelease",
            initiallyExpanded = true
        ) {
            Group("Added") {
                item("apex://changelog — the changelog now ships inside the app and tracks GitHub Releases.")
                item("Mobile game fit: desktop HTML layouts are zoom-fitted to phone width, and game pages get a device-width viewport.")
                item("Responsive game catalog: 2048 (swipe + keys), Flappy Bird (tap), and a touch-controlled Snake; every bundled game is verified in a mobile browser harness (load, fit, input, screenshots).")
            }
            Group("Removed") {
                item("Desktop-layout games (Tetris, Pacman, Bounce, Defender, Spider) removed from the games catalog in favor of responsive titles.")
            }
            Group("Changed") {
                item("Game WebViews block network loads entirely and run outside Gecko/Shields by design (separate WebView; no content scripts ever apply).")
            }
        }
        Spacer(Modifier.height(14.dp))

        VersionCard(
            title = "0.1.1-beta",
            badge = "2026-12-09 · prerelease",
            initiallyExpanded = true
        ) {
            Group("Added") {
                item("Local development setup: scripts/setup-local.sh plus docs/LOCAL_BUILD.md (JDK 21 + Android SDK checks/install, local.properties, signing, device testing, troubleshooting).")
                item("GitHub templates: bug/feature/documentation issue forms, pull request template, discussion template, SECURITY.md and CONTRIBUTING.md. No sponsor/funding file.")
                item("Stable signing is now proven in CI: the committed encrypted signing.p12 was regenerated with a standard library writer (the previous hand-written file failed Java integrity checks), and GitHub secrets activate it.")
            }
            Group("Changed") {
                item("CI is manual-only now (workflow_dispatch). Pushes and PRs no longer trigger builds; local builds are the default gate.")
                item("Games are HTML-only. The native Kotlin Dino Runner and Aim Trainer pages were removed.")
                item("HTML games are served over a local origin (https://apex.games via WebViewAssetLoader), fitted to phone width, with a Retry overlay instead of black screens.")
                item("Theme pills (System/Light/Dark/OLED) are truly centered whether selected or not.")
                item("Restart-to-apply now uses two relaunch paths (alarm activity intent + broadcast receiver) plus an exact-alarms grant affordance.")
            }
            Group("Fixed") {
                item("HTML games black/white screens: ES-module scripts are CORS-blocked over file:// and desktop layouts rendered at desktop viewport width — both fixed by the asset-loader serving and wide-viewport fitting.")
                item("Signing: PKCS12 regenerated correctly (password encoding, MacData HMAC OID, real certificate); blank KEY_ALIAS from GitHub secrets no longer breaks alias lookup.")
                item("Compiler warnings cleaned to zero in the release build log.")
            }
            Group("Removed") {
                item("Native Kotlin games (Dino Runner, Aim Trainer pages). HTML equivalents remain: Snake, Aim Trainer (HTML), Tetris, Pacman, Bounce, Defender, Spider.")
                item("Dead adblock-jni Rust module and stale tracked bytecode (tools/__pycache__).")
            }
            Text(
                "Full changelog: github.com/dwip-the-dev/Apex/compare/v0.1.0-beta...v0.1.1-beta",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(Modifier.height(14.dp))

        VersionCard(title = "0.1.0-beta", badge = "2026-12-09 · prerelease") {
            Group("Added") {
                item("Complete Android browser on GeckoView + Jetpack Compose: tabs/private tabs, history, bookmarks, downloads, find-in-page, context menus, fullscreen.")
                item("Built-in Tor engine: auto-installed/auto-started daemon, obfs4 transport, bridges, .onion browsing, Tor diagnostics and connection test with exit IP; Orbot supported as an alternative engine.")
                item("Shields: EasyList/EasyPrivacy/uBlock-based ad and tracker blocking with cosmetic filtering, debouncing, per-site JavaScript blocking, and hide-element.")
                item("apex://tools (PDF editor, calculator, JSON, Base64, UUID, Tor diagnostics), apex://games (drop-in HTML games), and apex://docs (complete in-app manual).")
                item("Reader + Listen (on-device TTS), translation, form-helper drafts and menu autofill, PDF editor with annotations/signatures saved to Downloads.")
                item("Home page with rotating wallpapers, blocked-stats chart, real favicons, and Recent capped at five entries.")
                item("GitHub issue/PR/discussion templates and security policy (see SECURITY.md).")
            }
            Group("Changed") {
                item("Collapsible 3-dot menu sections and ToolCards; Settings sub-panels now pop back to Settings with scroll preserved.")
                item("Downloads rewritten around streamed Gecko downloads with honest progress (speed/ETA), notifications, and confirmed deletion.")
                item("Address bar: hostname when idle, full URL when focused, swipe gestures, unified local suggestions.")
            }
            Group("Fixed") {
                item("YouTube blank player with Shields on — essential-media allowlist (googlevideo videoplayback, ytimg, youtubei player except ad breaks).")
                item("Tor check false negatives after check.torproject.org moved to HTTPS; restart-to-apply now relaunches the app.")
                item("Resume black screen: GeckoView is recreated on resume with stale-release guards.")
                item("Camera/microphone permission flow end-to-end (site prompt, then system prompt).")
            }
            Group("Security") {
                item("QUIC/HTTP3 disabled under Tor (UDP would bypass the TCP SOCKS proxy and leak the real IP).")
                item("Tor check requires TLS hostname verification and HTTP 200 — a local fake on port 9050 cannot forge a pass.")
                item(".onion guard hardened against percent-encoded and fullwidth host obfuscations; encoded hosts fail closed.")
                item("Private-tab leaks closed: search-selection, context-link, and tab-suggestion paths can no longer write private activity into normal history; background tabs cannot raise prompts over the foreground tab.")
                item("apex-tor native port verifies its sender; deep links reject control-char/userinfo tricks; extension installs deny by default behind a permission dialog with signature checks on.")
                item("Download races fixed with terminal-claim single-writer semantics; DownloadManager fallback refused whenever Tor is selected (it would bypass the proxy).")
            }
            Text(
                "Full changelog: github.com/dwip-the-dev/Apex/compare/...v0.1.0-beta (pre-beta test builds below)",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(Modifier.height(14.dp))

        VersionCard(title = "Pre-beta test builds", badge = "internal · Dec 2026") {
            Group("Added") {
                item("Tor engine milestones: daemon host, bundled tor binary in the APK, obfs4/Snowflake transport plumbing, bridges paste/validate/copy-to-Orbot.")
                item("Internal pages apex://home, apex://tools, apex://games; address-bar gestures; tab search and duplicate cleanup.")
                item("Force dark mode, OLED theme, PDF signing/editor, Reader+Listen, debouncing, farbling, clean-link copying.")
                item("Bundled HTML games import path (assets/games/<folder>/index.html) with the first sample games.")
            }
            Group("Changed") {
                item("UI sweep: no duplicate menu rows, collapsible sections, spacing fixes, panel polish (confirmations, honest toggles, download status text).")
                item("Original launcher logo restored at all densities from the source artwork.")
            }
            Group("Fixed") {
                item("Camera/microphone permissions, Brave-style filter engine dead dollar-options rules (~5,000 revived), download notifications with progress/speed/ETA.")
                item("Two full-coverage bug-bounty rounds (5 parallel agents each): session/prompt races, tab caps, PDF save safety, prefs mutexes, dialog hardening, CI hardening.")
            }
            Group("Known issues carried forward") {
                item("Snowflake client binary is built in CI best-effort and may be absent from some builds; obfs4 ships bundled.")
                item("Autofill and Hide-element delivery from the menu was unreliable on device; delivery was hardened in 0.1.0-beta (retry + injection fallback + engine queue) and remains under device verification.")
            }
        }
        Spacer(Modifier.height(28.dp))
    }
}

@Composable
private fun VersionCard(
    title: String,
    badge: String,
    initiallyExpanded: Boolean = false,
    content: @Composable () -> Unit
) {
    ToolCard(title = "$title — $badge", initiallyExpanded = initiallyExpanded) {
        content()
    }
}

@Composable
private fun Group(title: String, content: @Composable () -> Unit) {
    Text(
        title,
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.primary
    )
    Spacer(Modifier.height(6.dp))
    content()
    Spacer(Modifier.height(14.dp))
}

@Composable
private fun item(text: String) {
    Text(
        "•  $text",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.padding(bottom = 6.dp, end = 4.dp)
    )
}
