# Building Apex locally

Local builds are the default gate now: **GitHub Actions no longer runs on
push/PR** — it is manual-only (Actions tab → *Build Apex APK* → Run workflow,
or `gh workflow run build.yml`). Build and test locally first, push when
green, trigger CI manually for the distributable APK / release.

## Prerequisites

| Tool | Version | Notes |
| --- | --- | --- |
| JDK | **21** (Temurin/Adoptium recommended) | `java -version` must show 21 |
| Android SDK | platform `android-37.2`, build-tools `37.0.0`, platform-tools | via sdkmanager or Android Studio |
| Git | any recent | for clones/submodules |

## Quick setup (Linux/macOS)

```bash
scripts/setup-local.sh            # checks tools, writes local.properties
scripts/setup-local.sh --install  # downloads JDK 21 + Android SDK if missing
```

The script installs into `~/.apex-jdk` and `~/android-sdk`, appends
`JAVA_HOME`/`ANDROID_SDK_ROOT` exports to `~/.bashrc`, and writes
`local.properties` with `sdk.dir=...` (gitignored — never commit it; a
template is in `local.properties.example`).

### Manual setup (any OS, incl. Windows)

1. Install JDK 21 and put its `bin` on `PATH` (or set `JAVA_HOME`).
2. Install the Android SDK command-line tools, then:
   ```bash
   sdkmanager "platforms;android-37.2" "build-tools;37.0.0" "platform-tools"
   ```
   (Android Studio → SDK Manager can install the same packages.)
3. Point Gradle at the SDK — either copy the template and edit it:
   ```bash
   cp local.properties.example local.properties   # then set sdk.dir
   ```
   or export `ANDROID_SDK_ROOT`/`ANDROID_HOME`.
4. Sanity check: `./gradlew --version` (Windows: `gradlew.bat --version`).

## Build, test, install

```bash
./gradlew testDebugUnitTest                                  # unit tests
./gradlew assembleDebug                                      # app/build/outputs/apk/debug/app-debug.apk
adb install -r app/build/outputs/apk/debug/app-debug.apk     # USB device
adb connect <phone-ip>:<port>                                # Wi-Fi debugging: ID from Developer options
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Device test checklist before pushing (pick what your change touches):

- Cold launch, home page, one real search/browse
- Shields on/off on a real site (e.g. YouTube playback with Shields on)
- Tor: Test Tor on `apex://tools`, `.onion` load, engine toggle + restart relaunch
- Games: open each HTML game from `apex://games` (Snake, Tetris, Pacman,
  Defender, Spider, Bounce, Aim Trainer HTML) — menu, start, controls, sound
- Downloads: start/cancel/complete a real file; check the notification
- Autofill/Hide-element from the 3-dot menu on a form page

## Signing locally

- **Stable signing (same key as releases):** export the two secrets from
  your password manager — never paste them into logs/screenshots/commits:
  ```bash
  export KEYSTORE_PASSWORD='…'   # store password of app/signing.p12
  export KEY_PASSWORD='…'        # key password (alias dwip); currently the same value
  ./gradlew assembleDebug        # now signed with the stable project key
  ```
  `KEY_ALIAS` is optional (defaults to `dwip`; blank is treated as unset).
- **Without them:** Gradle falls back to an ephemeral debug key. Local
  rebuilds then need `adb uninstall com.apex.browser` between installs
  (signature mismatch), and data resets.
- The committed `app/signing.p12` is **encrypted** — the APK-embedded copy is
  safe to publish; the passwords live only in GitHub Actions secrets and
  your password manager.

## Manual CI (when you do want it)

GitHub → repo → **Actions → Build Apex APK → Run workflow**, or:

```bash
gh workflow run build.yml
gh run watch            # follow it
```

The workflow builds `assembleDebug`, runs unit tests, uploads the APK
artifact, and posts a short-lived mirror link in the run summary. Releases
(`v0.1.0-beta` style) are cut from a green manual run: download the artifact
APK from the run, then GitHub → Releases → Draft a new release with that APK
attached (or ask the maintainer agent to do it via API).

## Troubleshooting

- **`java` "Failed to mark memory page as executable" (PaX/grsecurity
  sandboxes, e.g. some Android terminal environments):** the JVM itself
  cannot start — this is an environment restriction, not a project bug.
  Build on a normal Linux/macOS/Windows machine, or use a manual CI run.
- **`SDK location not found`:** create `local.properties` with `sdk.dir`
  (see above) or export `ANDROID_SDK_ROOT`.
- **`INSTALL_FAILED_UPDATE_INCOMPATIBLE`:** the installed build was signed
  with a different key (ephemeral vs stable). Back up data if needed,
  `adb uninstall com.apex.browser`, reinstall — or export the signing
  secrets so local builds use the stable key.
- **Gradle daemon weirdness:** `./gradlew --stop`, delete
  `~/.gradle/daemon`, retry. First build downloads GeckoView/toolchains —
  give it several minutes.
- **HTML games black/white screen:** games are served from
  `https://apex.games/games/<folder>/index.html` via WebViewAssetLoader and
  must be fully offline (relative assets only). If a game you added shows a
  black screen, check for network URLs (fonts/CDN/scripts) it tries to load —
  those are refused by design — and for console errors via
  `chrome://inspect` over USB where available.
