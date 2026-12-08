# Apex Browser

**Private by design. Fast by default.**

Apex is an independent, privacy-focused web browser for Android built on Mozilla GeckoView.

## Features

- 🛡️ **APEX Shields** - Integrated privacy protection using Brave's adblock-rust
- 🚫 **Tracker & Ad Blocking** - Network-level filtering with EasyList, EasyPrivacy, and more
- 🔒 **Fingerprinting Protection** - Canvas, WebGL, Audio, and Font fingerprinting defenses
- 🍪 **Cookie Protection** - Third-party cookie isolation and per-site controls
- 🔐 **HTTPS-Only Mode** - Automatic HTTPS upgrades with clear warnings
- 🌐 **Secure DNS** - DNS-over-HTTPS support (Cloudflare, Google, Quad9, custom)
- 🧅 **Tor Network Engine** - Optional SOCKS routing via Orbot with remote DNS, `.onion` support, fail-closed privacy (see [docs/TOR.md](docs/TOR.md))
- 🎨 **Material 3 Design** - Deep graphite theme, off-white typography, minimal visual noise
- 📱 **Modern Android** - Jetpack Compose, Kotlin, Edge-to-edge, Adaptive layouts
- 💾 **Local-First** - No accounts, no telemetry, no cloud sync by default
- 🌙 **Private Browsing** - Isolated sessions with clear visual distinction

## Architecture

```
┌─────────────────────────────────────────────────────────────┐
│                      Apex Application                        │
├─────────────────────────────────────────────────────────────┤
│  UI Layer (Jetpack Compose)                                 │
│  ├── Browser Screen                                          │
│  ├── Tab Switcher                                            │
│  ├── Shields Panel                                           │
│  ├── Settings                                                │
│  └── New Tab Page                                            │
├─────────────────────────────────────────────────────────────┤
│  Engine Layer                                               │
│  ├── GeckoViewManager → GeckoRuntime/GeckoSession           │
│  ├── NavigationDelegate (URL filtering)                     │
│  ├── PermissionDelegate (Camera, Mic, Location, etc.)       │
│  └── DownloadDelegate                                        │
├─────────────────────────────────────────────────────────────┤
│  Privacy Layer (APEX Shields)                               │
│  ├── ShieldsManager                                          │
│  ├── AdblockEngine (JNI → adblock-rust)                     │
│  ├── FilterListManager (EasyList, EasyPrivacy, Custom)      │
│  └── SiteSettings (Per-site exceptions)                     │
├─────────────────────────────────────────────────────────────┤
│  Data Layer                                                 │
│  ├── Room Database (Bookmarks, History, Tabs, Downloads)    │
│  ├── DataStore (Preferences)                                │
│  └── Repository Pattern                                      │
└─────────────────────────────────────────────────────────────┘
```

## Building

### Prerequisites

- JDK 21
- Android SDK 37 (API 37)
- Android NDK r27c
- Gradle 9.9.3 (via wrapper)

### Debug Build

```bash
./gradlew assembleDebug
```

### Release Build

```bash
# Requires signing keystore
export KEYSTORE_FILE=/path/to/keystore.jks
export KEYSTORE_PASSWORD=***
export KEY_ALIAS=apex
export KEY_PASSWORD=***
./gradlew assembleRelease
```

### Running Tests

```bash
./gradlew testDebugUnitTest
```

## Project Structure

```
app/
├── src/main/
│   ├── java/com/apex/browser/
│   │   ├── ApexApplication.kt          # Application class
│   │   ├── MainActivity.kt             # Main browser activity
│   │   ├── MainViewModel.kt            # Main UI state
│   │   ├── engine/
│   │   │   └── GeckoViewManager.kt     # GeckoView wrapper
│   │   ├── shields/
│   │   │   └── ShieldsManager.kt       # Privacy protection
│   │   ├── download/
│   │   │   ├── DownloadManager.kt      # Download handling
│   │   │   └── DownloadService.kt      # Foreground service
│   │   ├── data/
│   │   │   ├── local/                  # Room entities & DAOs
│   │   │   ├── preferences/            # DataStore preferences
│   │   │   └── repository/             # Repository layer
│   │   ├── ui/
│   │   │   ├── theme/                  # Material 3 theme
│   │   │   ├── components/             # Reusable composables
│   │   │   └── screens/                # Settings, Bookmarks, etc.
│   │   └── util/
│   │       └── AppExecutors.kt         # Coroutine dispatchers
│   ├── res/
│   │   ├── values/                     # Strings, colors, dims
│   │   ├── xml/                        # Network config, file paths
│   │   └── drawable/                   # Icons, splash
│   └── AndroidManifest.xml
├── build.gradle.kts
├── proguard-rules.pro
└── gradle/
    └── libs.versions.toml              # Version catalog
```

## Privacy Features

### APEX Shields Modes

| Mode | Description |
|------|-------------|
| **Standard** | Strong everyday protection against known ads & trackers |
| **Strict** | Aggressive filtering, may break some sites |
| **Custom** | Per-category control (trackers, ads, annoyances, etc.) |

### Built-in Filter Lists

- EasyList (ads)
- EasyPrivacy (trackers)
- EasyList Cookie & Annoyances
- Regional lists (optional)
- Custom user rules

### Per-Site Controls

Tap the shields icon in the address bar to:
- View blocked request counts
- Toggle protection categories
- Add site exceptions
- Manage permissions

## GeckoView Integration

Apex uses Mozilla GeckoView as its rendering engine:

- **Version**: 161.0.20261130185826 (stable)
- **Source**: maven.mozilla.org
- **Architectures**: arm64-v8a, x86_64

GeckoView provides:
- Modern web standards support
- WebGL, WebAssembly, WebRTC
- Media playback (H.264, VP9, AV1)
- Extension API (WebExtensions)

## Adblock Integration (adblock-rust)

Apex integrates Brave's [adblock-rust](https://github.com/brave/adblock-rust) via JNI:

- Network request filtering
- Cosmetic filtering (element hiding)
- Filter list compilation to optimized bytecode
- Per-site rule matching

The native library is built from the `adblock-rust` crate and exposed through `AdblockEngine` class.

## Configuration

### Network Security

Configured in `res/xml/network_security_config.xml`:
- HTTPS-only by default
- Cleartext allowed for localhost (debug)
- Certificate pinning ready

### File Paths

Configured in `res/xml/file_paths.xml` for FileProvider.

## Roadmap

See [PRODUCT_HANDOFF.md](PRODUCT_HANDOFF.md) for full product specification.

### V1 - Core Browser ✓
- [x] GeckoView integration
- [x] Native Compose UI
- [x] Navigation, Tabs, Bookmarks, History
- [x] Downloads, Private browsing
- [x] Dark/Light themes

### V1.1 - APEX Shields
- [ ] adblock-rust JNI integration
- [ ] Network filtering
- [ ] Filter list management
- [ ] Cosmetic filtering
- [ ] Privacy dashboard

### V1.2 - Security & Polish
- [ ] Advanced permissions
- [ ] Fingerprinting protections
- [ ] Secure DNS
- [ ] Reader mode
- [ ] Accessibility

## Contributing

1. Fork the repository
2. Create a feature branch
3. Make your changes
4. Run tests and lint
5. Submit a PR

## License

MIT License - see [LICENSE](LICENSE) for details.

## Acknowledgments

- [Mozilla GeckoView](https://github.com/mozilla/geckoview) - Browser engine
- [Brave adblock-rust](https://github.com/brave/adblock-rust) - Content blocking
- [Jetpack Compose](https://developer.android.com/jetpack/compose) - UI toolkit
- [Material 3](https://m3.material.io/) - Design system