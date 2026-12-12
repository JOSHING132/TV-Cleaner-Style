# Сборка и установка (BUILD_AND_INSTALL_RU)

## Требования (проверено 2026-12-12 на Windows)

- JDK 17: `C:\Program Files\Eclipse Adoptium\jdk-17.0.21.10002-hotspot` (JAVA_HOME).
- Android SDK: `C:\Users\ruska\Android\sdk` (platforms android-35, build-tools 35.0.0,
  platform-tools/adb). `local.properties` уже содержит `sdk.dir` (в git не коммитится).
- Python 3.10+ — только для повторного импорта каталога (`tools/import_profiles.py`).

## ⚠️ Путь проекта только ASCII

Gradle test-worker ломается на кириллическом пути проекта (ClassNotFoundException в юнит-тестах).
Создать junction и собирать через него:

    mklink /J C:\TV-Cleaner-Style "C:\Users\ruska\Documents\Проект по умолчанию\TV-Cleaner-Style"

## Команды (PowerShell)

    $env:JAVA_HOME="C:\Program Files\Eclipse Adoptium\jdk-17.0.21.10002-hotspot"
    $env:Path="$env:JAVA_HOME\bin;$env:Path"
    & "C:\TV-Cleaner-Style\gradlew.bat" -p C:\TV-Cleaner-Style testDebugUnitTest assembleDebug assembleRelease --console=plain

Артефакты: `app\build\outputs\apk\debug\app-debug.apk`,
`app\build\outputs\apk\release\app-release.apk`.

## Установка на телефон

    adb install -r app\build\outputs\apk\release\app-release.apk

или Android Studio → Run. Нужен телефон Android 9+ (minSdk 28).

## Встроенный лаунчер ТВ

`app\src\main\assets\tv-launcher.apk` — release-сборка upstream TvHome (610 КБ, SHA-256 в
`upstream.lock`), собирается из `upstream\cleanyourtv\launcher` (assembleRelease, JDK 17).
В репозиторий включён force-add, т.к. `*.apk` в .gitignore.

## Переимпорт каталога

Из корня проекта: `python tools\import_profiles.py` — пересоздаёт `profiles.json`, `themes.json`,
assets тем и `COMPATIBILITY_CATALOG_REPORT.md`. Импортёр никогда не ставит FULL_SUPPORTED
(по ТЗ §18.7 это делает только человек после проверки на реальном ТВ).