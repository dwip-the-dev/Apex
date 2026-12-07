# Apex browser reliability and privacy design

## Intent
Make APEX more reliable and comfortable for everyday browsing: render pages consistently, make navigation familiar, keep a local protection timeline, and use privacy controls that are backed by GeckoView rather than UI-only claims.

## Goals
- Preserve GeckoView's default rendering backend for site content, away from Compose backdrop capture.
- Use a responsive, standard browser address/search bar with visible back, forward, home, reload, protection, tabs, and menu actions.
- Persist bounded local Shields totals and 24 quarter-hour buckets, aging old buckets out after six hours. Private-mode browsing never adds page history; the protection aggregate remains local app data until cleared.
- Apply documented GeckoView tracking, cookie isolation, query stripping, safe browsing, HTTPS-first, and web-font settings. Expose compatibility-affecting choices with clear labels.
- Keep dependencies unchanged and do not install the resulting APK on the device.

## Non-goals
- Claim absolute anonymity or parity with mature browsers.
- Put asynchronous native-messaging calls on the synchronous WebExtension request-blocking path.
- Add cloud sync, telemetry, account systems, VPN, or fingerprinting preference names that GeckoView does not expose as supported APIs.
- Add features unrelated to reliability, navigation, local privacy reporting, and applicable privacy settings.

## Approaches considered
1. Keep the composed frosted top bar and adjust colors only. Rejected because it leaves dense controls and backdrop interaction close to page rendering.
2. Replace GeckoView with another engine. Rejected because it is a large compatibility and migration risk, with no evidence it fixes the current partial-render symptom.
3. Keep GeckoView, stop sampling the web surface into Compose, and simplify the browser chrome while adding testable local stats and using its documented privacy APIs. Chosen because it addresses the likely rendering interaction with the smallest engine risk and preserves existing browser behavior.

## Design calls
- Platform and engine: existing Android Compose UI and GeckoView dependency.
- Page surface: native GeckoView default backend, no `layerBackdrop` modifier on its content host.
- Toolbar: light neutral Material surface, compact familiar navigation controls, address field gets flexible width, lower-priority controls retain fixed tap targets.
- Protection history: local SharedPreferences serialization following the existing repository pattern; 24 buckets of 15 minutes each, six-hour rolling window, aggregate totals persisted with the bucket data, reset clears totals and buckets.
- Privacy: configure only documented GeckoView `ContentBlocking.Settings` and runtime APIs. Keep blocklist extension's request callback synchronous; do not make a per-request native-messaging round-trip.
- Testing: add JVM-testable pure policy/window helpers where possible, then run unit tests and CI Android build. Device validation remains desirable but do not install without the user's request.

## Constraints and open limitations
- The current environment's local JVM previously failed to start due to executable-memory restrictions; use GitHub Actions for Android compilation if still unavailable.
- The existing repository draft is uncommitted and will be repaired in place. Do not discard unrelated user changes.
- A browser engine cannot promise absolute privacy. Report exactly which local settings and protections are actually enabled.
