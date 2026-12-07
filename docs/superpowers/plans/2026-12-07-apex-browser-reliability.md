# Apex Browser Reliability Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Improve APEX page rendering, make browser navigation familiar and responsive, persist local Shields history, and expose privacy settings backed by GeckoView APIs.

**Architecture:** Keep the existing Compose and GeckoView stack. Remove backdrop capture from the native page surface, keep the extension's request callback synchronous, persist a bounded Shields snapshot through `PreferencesRepository`, and configure documented GeckoView settings at runtime startup.

**Tech Stack:** Kotlin, Android Compose, GeckoView 161, kotlinx.serialization, JUnit.

**Spec:** `docs/superpowers/specs/2026-12-07-apex-browser-reliability-design.md`

## Global Constraints
- Keep all stats and preference data on device.
- Never persist private-tab page history or private URLs.
- Keep 24 quarter-hour buckets, a six-hour window, and bounded nonnegative counters.
- Do not add a new dependency.
- Do not make async native messaging part of synchronous request blocking.
- Do not install APK on a device.

## Review Focus
- A future-dated/corrupt stats timestamp: initialize a safe empty timeline and do not overflow counters.
- App is idle longer than six hours: clear expired buckets on read while preserving totals if policy says totals lifetime; test and document expected behavior (chosen: lifetime totals remain until reset).
- Stats persistence may run on Gecko callbacks: avoid serialization on every request; test persistence throttle or capture counter and save only at cadence.
- Very narrow device width: address field may collapse, but all controls remain tappable and no row overflow occurs.
- Shield extension unavailable/disabled: navigation must still work and the UI must not claim network-list filtering is active.

---

## File responsibilities
- `app/src/main/java/com/apex/browser/data/Models.kt`: settings and serialized Shields snapshot.
- `app/src/main/java/com/apex/browser/data/PreferencesRepository.kt`: local read/write/clear for Shields snapshot and privacy options.
- `app/src/main/java/com/apex/browser/shields/ShieldsManager.kt`: bucket rollover, counters, throttled persistence.
- `app/src/main/java/com/apex/browser/engine/BrowserEngine.kt`: documented GeckoView privacy configuration and shield lifecycle.
- `app/src/main/java/com/apex/browser/ui/MainViewModel.kt`: settings actions, HTTPS upgrade accounting, site exception integration only if supported.
- `app/src/main/java/com/apex/browser/ui/BrowserScreen.kt`: keep page host separate from backdrop sampling.
- `app/src/main/java/com/apex/browser/ui/components/BrowserComponents.kt`: responsive toolbar and accurate chart rendering.
- `app/src/main/java/com/apex/browser/ui/panels/SettingsPanel.kt` and `ShieldsPanel.kt`: concise, accurate privacy controls and labels.
- `app/src/test/java/com/apex/browser/shields/ShieldStatsWindowTest.kt`: test pure timeline policy.

### Task 1: Verify and repair existing draft baseline

**Files:**
- Modify: `app/src/main/java/com/apex/browser/engine/BrowserEngine.kt`
- Modify: `app/src/main/java/com/apex/browser/ApexApplication.kt`
- Modify: `app/src/main/java/com/apex/browser/ui/MainViewModel.kt`
- Modify: `app/src/main/assets/extensions/apex_shield/background.js`

**Interfaces:** Preserve existing `SessionListener`, settings, allowlist and manager accessors unless evidence shows a real need to change them. Remove invented `unavailable()` calls and malformed edits. Keep request blocking synchronous; native settings messages must not delay `onBeforeRequest`.

- [ ] **Step 1: Add a failing test around a pure Shield snapshot aging helper**
- [ ] **Step 2: Run the targeted test and verify it fails for missing/incorrect aging behavior**
- [ ] **Step 3: Repair compile/logic inconsistencies in the existing dirty draft without reverting the user's changes**
- [ ] **Step 4: Run targeted test and inspect `git diff --check`**

### Task 2: Persist and age local Shields history

**Files:**
- Modify: `Models.kt`, `PreferencesRepository.kt`, `ShieldsManager.kt`
- Test: `ShieldStatsWindowTest.kt`

**Interfaces:** `ShieldsStats` keeps lifetime `trackersBlocked`, `adsBlocked`, `httpsUpgrades`; `series` remains 24 oldest-to-newest buckets. Add/retain timestamps needed to age the series. Reset clears counters, series, timestamps and disk state.

- [ ] **Step 1: Test 24-bucket normalization, rollover, six-hour expiry, future timestamps, and lifetime-total preservation**
- [ ] **Step 2: Run tests and verify the intended failures**
- [ ] **Step 3: Implement a pure tested bucket-window helper, then persist its snapshot via PreferencesRepository**
- [ ] **Step 4: Run all unit tests and verify persisted schema tolerates previous/missing fields**

### Task 3: Stabilize page rendering and polish toolbar

**Files:**
- Modify: `BrowserScreen.kt`, `BrowserComponents.kt`

**Interfaces:** Keep `AddressBar` callbacks and consumers compatible. Keep GeckoView default backend and remove backdrop modifier from the webpage host. Keep toolbar targets at least 36dp and give address input remaining width.

- [ ] **Step 1: Add a small pure/layout policy test if current test setup supports Compose UI tests; otherwise add static assertions only for extracted layout policy**
- [ ] **Step 2: Rework the bar to fixed navigation actions plus flexible address field, and maintain narrow-width behavior**
- [ ] **Step 3: Run compile/unit tests; inspect the resulting Compose tree and check accessibility descriptions**

### Task 4: Apply supported privacy settings honestly

**Files:**
- Modify: `BrowserEngine.kt`, `MainViewModel.kt`, `SettingsPanel.kt`, `ShieldsPanel.kt`, `PreferencesRepository.kt`

**Interfaces:** Configure content blocking through `ContentBlocking.Settings.Builder` (including cookie behavior/private behavior, anti-tracking, query stripping, cookie purging and allowlists where supported). Do not rely on arbitrary preference strings for a user-facing toggle unless verified against GeckoView 161. Do not disable/enable the shield extension in a way that loses its native delegate.

- [ ] **Step 1: Verify the exact GeckoView 161 API surface from the resolved dependency or versioned Javadocs**
- [ ] **Step 2: Add tests for settings-to-engine policy decisions**
- [ ] **Step 3: Apply supported configuration and remove/rename controls not enforced by runtime**
- [ ] **Step 4: Verify settings labels accurately describe restart requirements and compatibility tradeoffs**

### Task 5: Final verification and quality review

**Files:** all touched files.

- [ ] **Step 1: Run `./gradlew testDebugUnitTest`**
- [ ] **Step 2: Run `./gradlew assembleDebug` locally when JVM permits; otherwise push and verify the corresponding Actions run**
- [ ] **Step 3: Review all changed files for responsive layout, private-data persistence, request-path sync behavior and honest privacy language**
- [ ] **Step 4: Run `git diff --check`, review status and report CI/device-test limitations**
