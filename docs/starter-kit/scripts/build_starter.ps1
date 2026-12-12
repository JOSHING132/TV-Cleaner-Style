$ErrorActionPreference = 'Stop'
$Root = Split-Path -Parent $PSScriptRoot
$Project = Join-Path $Root 'starter/android'
if (-not (Get-Command gradle -ErrorAction SilentlyContinue)) {
    throw 'Gradle not found. Install JDK 21, Android Studio/SDK and Gradle, or generate a Gradle wrapper first.'
}
Push-Location $Project
try {
    gradle --no-daemon testDebugUnitTest assembleDebug
    Write-Host "APK: $(Join-Path $Project 'app/build/outputs/apk/debug/app-debug.apk')"
} finally { Pop-Location }
