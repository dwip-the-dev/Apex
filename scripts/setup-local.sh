#!/usr/bin/env bash
# Apex local development setup (Linux/macOS).
#
# Checks (and optionally installs) JDK 21 + Android SDK, writes
# local.properties (sdk.dir), and prints the build/test commands.
# It never writes secrets: stable signing reads KEYSTORE_PASSWORD /
# KEY_PASSWORD from your environment (see docs/LOCAL_BUILD.md).
#
# Usage:
#   scripts/setup-local.sh                # check only + local.properties
#   scripts/setup-local.sh --install      # download JDK 21 + SDK tools if missing
set -euo pipefail

cd "$(dirname "$0")/.."
ROOT="$PWD"
INSTALL=0
[ "${1:-}" = "--install" ] && INSTALL=1

say() { printf '\n==> %s\n' "$*"; }
warn() { printf 'WARNING: %s\n' "$*" >&2; }

OS="$(uname -s)"
ARCH="$(uname -m)"
case "$OS" in
  Linux) ;;
  Darwin) ;;
  *) echo "This script targets Linux/macOS. On Windows use Git Bash or follow docs/LOCAL_BUILD.md manually." >&2; exit 1 ;;
esac
case "$ARCH" in
  x86_64|arm64|aarch64) ;;
  *) warn "Unusual architecture: $ARCH" ;;
esac

# ---- JDK 21 -------------------------------------------------------------
java_version_ok() {
  command -v java >/dev/null 2>&1 || return 1
  local v
  v="$(java -version 2>&1 | head -1)"
  echo "$v" | grep -Eq 'version "21\.' || echo "$v" | grep -Eq 'openjdk version "21\.'
}
if java_version_ok; then
  say "JDK 21 found: $(java -version 2>&1 | head -1)"
else
  warn "JDK 21 not found on PATH."
  if [ "$INSTALL" = 1 ]; then
    JDK_DIR="${HOME}/.apex-jdk/jdk-21"
    mkdir -p "${HOME}/.apex-jdk"
    URL="https://api.adoptium.net/v3/binary/latest/21/ga/${OS,Linux}/x64/jdk/hotspot"
    [ "$ARCH" = "aarch64" ] || [ "$ARCH" = "arm64" ] && URL="https://api.adoptium.net/v3/binary/latest/21/ga/${OS,Linux}/aarch64/jdk/hotspot"
    # macOS uses lowercase os name in the Adoptium API.
    [ "$OS" = "Darwin" ] && URL="${URL/Linux/mac}"
    say "Downloading Temurin JDK 21 -> $JDK_DIR"
    TMP="$(mktemp -d)"
    curl -fL --retry 3 -o "$TMP/jdk.tar.gz" "$URL"
    tar -xzf "$TMP/jdk.tar.gz" -C "$TMP"
    EXTRACTED="$(find "$TMP" -maxdepth 2 -name javac -type f | head -1)"
    [ -n "$EXTRACTED" ] || { echo "ERROR: JDK archive did not contain javac" >&2; exit 1; }
    rm -rf "$JDK_DIR"; mkdir -p "$JDK_DIR"
    cp -R "$(dirname "$(dirname "$EXTRACTED")")/." "$JDK_DIR/"
    export JAVA_HOME="$JDK_DIR"
    export PATH="$JAVA_HOME/bin:$PATH"
    echo "export JAVA_HOME=\"$JDK_DIR\"" >> ~/.bashrc
    echo "Installed JDK 21 at $JDK_DIR (also added to ~/.bashrc PATH export)."
  else
    echo "Install JDK 21 (Temurin/Adoptium recommended), then re-run. Or run with --install to download it automatically."
  fi
fi

# ---- Android SDK ----------------------------------------------------------
SDK_ROOT="${ANDROID_SDK_ROOT:-${ANDROID_HOME:-$HOME/android-sdk}}"
if [ -d "$SDK_ROOT" ]; then
  say "Android SDK dir exists: $SDK_ROOT"
else
  warn "No Android SDK at $SDK_ROOT"
  if [ "$INSTALL" = 1 ]; then
    java_version_ok || { echo "ERROR: --install-sdk needs JDK 21 first (run with --install)." >&2; exit 1; }
    TOOLS_ZIP="commandlinetools-linux-11076708_latest.zip"
    [ "$OS" = "Darwin" ] && TOOLS_ZIP="commandlinetools-mac-11076708_latest.zip"
    mkdir -p "$SDK_ROOT/cmdline-tools"
    say "Downloading Android command-line tools -> $SDK_ROOT/cmdline-tools"
    TMP="$(mktemp -d)"
    curl -fL --retry 3 -o "$TMP/tools.zip" "https://dl.google.com/android/repository/$TOOLS_ZIP"
    (cd "$SDK_ROOT/cmdline-tools" && unzip -q "$TMP/tools.zip" && mv cmdline-tools latest)
    export PATH="$SDK_ROOT/cmdline-tools/latest/bin:$SDK_ROOT/platform-tools:$PATH"
    yes | sdkmanager --licenses >/dev/null
    sdkmanager "platforms;android-37.2" "build-tools;37.0.0" "platform-tools"
    echo "export ANDROID_SDK_ROOT=\"$SDK_ROOT\"" >> ~/.bashrc
    echo "Installed Android SDK at $SDK_ROOT."
  else
    echo "Install the Android SDK (platform 37.2, build-tools 37.0.0), or re-run with --install."
  fi
fi

# ---- local.properties -------------------------------------------------------
if [ -d "$SDK_ROOT" ]; then
  printf 'sdk.dir=%s\n' "$SDK_ROOT" > "$ROOT/local.properties"
  say "Wrote local.properties (sdk.dir=$SDK_ROOT) — gitignored, machine-local."
fi

# ---- Next steps -------------------------------------------------------------
cat <<'EOF'

Next steps:
  ./gradlew testDebugUnitTest          # unit tests
  ./gradlew assembleDebug              # debug APK -> app/build/outputs/apk/debug/

Stable signing (optional locally): export KEYSTORE_PASSWORD and KEY_PASSWORD
from your password manager — never commit them. Without them, debug builds
use an ephemeral key (uninstall needed between local builds).

Device testing over Wi-Fi:
  adb devices                          # after enabling Wireless debugging on the phone
  adb install -r app/build/outputs/apk/debug/app-debug.apk

Full guide: docs/LOCAL_BUILD.md
EOF
