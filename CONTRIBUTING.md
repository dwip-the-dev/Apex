# Contributing to Apex

Thanks for helping build a private, fast Android browser.

## Before you start

- Read the [README](README.md) — especially Privacy model, Tor engine,
  Shields, CI secrets, and Legal sections. The in-app manual at
  `apex://docs` is the canonical user-facing reference.
- For bugs, use the issue templates. For vulnerabilities, use
  [GitHub Security Advisories](SECURITY.md) instead of a public issue.
- Questions and ideas that aren't concrete changes belong in
  [Discussions](https://github.com/dwip-the-dev/Apex/discussions).

## Build and test

Requirements: JDK 21, Android SDK platform 37.2 + build-tools 37.0.0.

```bash
./gradlew assembleDebug
./gradlew testDebugUnitTest
```

Notes:

- Local builds are the default gate (see `docs/LOCAL_BUILD.md` and
  `scripts/setup-local.sh`). CI (`.github/workflows/build.yml`) is
  **manual-only** — trigger it from the Actions tab when you want a
  distributable APK; it fetches GeckoView, builds Snowflake (best-effort),
  fetches tor/obfs4 into `jniLibs`, builds, and runs unit tests.
- Stable signing uses the committed encrypted `app/signing.p12` when the
  `KEYSTORE_PASSWORD` secret/env is present (see README → CI secrets).
  **Never commit passwords or API keys.** If you see a password prompt in a
  log or screenshot, redact it before sharing.
- Shield filter rules are generated: edit
  `tools/generate_shield_rules.py`, not `rules.js` directly, then regenerate.

## Code guidelines

- Kotlin + Jetpack Compose for UI; GeckoView delegates in `engine/`; Tor logic
  in `tor/`; keep changes inside the relevant slice (engine / UI / Tor /
  downloads / panels / shield JS / data) and keep public signatures compatible.
- Fail closed: Tor routing, permission prompts, content permissions, and
  downloads must never silently fall back to a less private path.
- Private tabs must never write to normal history/suggestions/storage.
- User-facing changes should update `apex://docs`
  (`apexInternal/docs/DocsPage.kt`) and README in the same PR.
- Add or update unit tests for pure logic (URL parsing, prefs validation,
  Tor config, download math). JS changes must pass `node --check`.

## Adding an HTML game

Drop a self-contained folder into
`app/src/main/assets/games/<folder>/index.html` (plus local assets). It will
be discovered automatically; the `<title>` becomes its list name. Games must
be fully offline — the loader's WebView refuses all network requests. Include
the upstream `LICENSE` in the folder and credit it in
`assets/games/THIRD-PARTY.md`.

## Pull requests

- Branch from `main`, keep PRs focused, and fill in the PR template honestly
  (especially device testing and Tor/Shields states tested).
- Describe risks and anything needing device verification.
- By contributing, you agree your contribution is licensed under the MIT
  License (see [LICENSE](LICENSE)), with third-party components keeping their
  own licenses.
