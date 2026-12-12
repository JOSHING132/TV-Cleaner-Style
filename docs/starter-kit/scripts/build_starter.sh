#!/usr/bin/env bash
set -euo pipefail
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
PROJECT="$ROOT/starter/android"
command -v gradle >/dev/null 2>&1 || { echo "Gradle not found. Install JDK 21, Android Studio/SDK and Gradle, or generate a Gradle wrapper first." >&2; exit 2; }
cd "$PROJECT"
gradle --no-daemon testDebugUnitTest assembleDebug
printf '\nAPK: %s/app/build/outputs/apk/debug/app-debug.apk\n' "$PROJECT"
