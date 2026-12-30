#!/usr/bin/env bash
set -euo pipefail

echo "[AETHER-XR] Bootstrapping JDK 17 + Android SDK 35 + Gradle 8.7 + PICO CLI..."
PROJECT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
SDK_DIR="${ANDROID_HOME:-$HOME/android-sdk-pico}"
TOOLS_CACHE="$HOME/.cache/aether_xr_tools"
mkdir -p "$SDK_DIR/cmdline-tools" "$TOOLS_CACHE" "$PROJECT_DIR/dist"

if ! command -v java >/dev/null 2>&1; then
    echo "[ERR] java (JDK 17+) bulunamadi. Kurulum: sudo apt-get update && sudo apt-get install -y openjdk-17-jdk unzip curl"
    exit 1
fi

if [ ! -x "$SDK_DIR/cmdline-tools/latest/bin/sdkmanager" ]; then
    echo "[INFO] Android Command-Line Tools indiriliyor..."
    CMDLINE_ZIP="$TOOLS_CACHE/commandlinetools-linux.zip"
    curl -fsSL "https://dl.google.com/android/repository/commandlinetools-linux-11076708_latest.zip" -o "$CMDLINE_ZIP"
    unzip -q -o "$CMDLINE_ZIP" -d "$TOOLS_CACHE/unpacked"
    rm -rf "$SDK_DIR/cmdline-tools/latest"
    mv "$TOOLS_CACHE/unpacked/cmdline-tools" "$SDK_DIR/cmdline-tools/latest"
fi

export ANDROID_HOME="$SDK_DIR"
export ANDROID_SDK_ROOT="$SDK_DIR"
export PATH="$SDK_DIR/cmdline-tools/latest/bin:$SDK_DIR/platform-tools:$PATH"

yes | sdkmanager --licenses >/dev/null 2>&1 || true
sdkmanager "platform-tools" "platforms;android-35" "build-tools;35.0.0"

GRADLE_BIN="gradle"
if ! command -v gradle >/dev/null 2>&1; then
    if [ ! -x "$TOOLS_CACHE/gradle-8.7/bin/gradle" ]; then
        echo "[INFO] Gradle 8.7 indiriliyor..."
        curl -fsSL "https://services.gradle.org/distributions/gradle-8.7-bin.zip" -o "$TOOLS_CACHE/gradle-8.7.zip"
        unzip -q -o "$TOOLS_CACHE/gradle-8.7.zip" -d "$TOOLS_CACHE"
    fi
    GRADLE_BIN="$TOOLS_CACHE/gradle-8.7/bin/gradle"
fi

if command -v npm >/dev/null 2>&1 && ! command -v pico-cli >/dev/null 2>&1; then
    echo "[INFO] Resmi @picoxr/pico-cli kuruluyor..."
    npm install -g @picoxr/pico-cli --prefix "$HOME/.local" || true
    export PATH="$HOME/.local/bin:$PATH"
fi

cd "$PROJECT_DIR"
"$GRADLE_BIN" testDebugUnitTest assembleDebug assembleRelease --no-daemon
cp app/build/outputs/apk/release/app-release.apk dist/aether-xr-pico-v1.0.0.apk
sha256sum dist/aether-xr-pico-v1.0.0.apk | tee dist/aether-xr-pico-v1.0.0.apk.sha256
echo "[OK] Imzali PICO/Android XR APK hazir: $PROJECT_DIR/dist/aether-xr-pico-v1.0.0.apk"
