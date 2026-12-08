# Product

<!-- impeccable:product-schema 1 -->

## Platform

android

## Users

People choosing a privacy-focused Android web browser. More specific primary audience and usage context are not established in the repository or current brief.

## Product Purpose

APEX is an independent Android browser built on GeckoView. It provides web browsing with local-first history and browser data, private sessions, and browser-managed privacy controls.

## Positioning

APEX combines GeckoView web compatibility with an integrated Shields layer and Android-native browser controls. Do not claim parity with established browsers or absolute anonymity.

## Operating Context

The product runs on Android phones and uses Jetpack Compose for browser chrome and GeckoView for web content. The user navigates with touch, Android system Back, tab switching, address/search entry, and browser menus.

## Capabilities and Constraints

- GeckoView provides web rendering, navigation, content blocking, site permissions, and media permission callbacks.
- APEX includes tabs, history, bookmarks, downloads, extensions, site permissions, private browsing, and Shields settings.
- User data and preferences are stored locally by default. There are no accounts or cloud sync by default.
- Ads served from a site's own host may not be blocked by hostname rules alone.
- The exact audience profile, supported tablet layouts, and online filter-list update policy are undecided.

## Brand Commitments

- Product name: APEX / Apex Browser.
- Existing product line in README: “Private by design. Fast by default.”
- The user requests a modern, privacy-focused browser UI with restrained Material styling and an integrated edge blend between browser chrome and page content.

## Evidence on Hand

- Source repository: Android Kotlin/Compose and GeckoView implementation.
- User-provided screenshots show a crowded address bar, duplicate clear/stop X controls, camera/microphone sites reporting denial, and the previous browser chrome obscuring or crowding the page.
- No validated ad-request capture or runtime screenshot from the current revision is present.

## Product Principles

- Keep page content readable and interactive; browser chrome must not obscure controls.
- Make navigation actions predictable and reachable with one hand.
- Ask before granting sensitive camera or microphone access, and grant only requested, OS-approved sources.
- Present only privacy protections the engine actually applies.
- Keep browsing data local unless the user explicitly opts into another behavior.

## Accessibility & Inclusion

- Use Android/Material interaction patterns, system insets, accessible labels, and minimum 48dp touch targets.
- Respect system font scaling and dark/light theme selection.

## Visual Direction

- Material 3, low-noise browser UI with a graphite dark scheme and a single mint privacy/status accent.
- Browser chrome must be compact, calm, and secondary to web content; the address/search field is the primary control.
- Home is a useful launch surface: search first, then saved/recent destinations, then privacy status and recent activity.
- Avoid purple-heavy accents, nested frosted surfaces, decorative glass effects, and duplicated browser actions.
