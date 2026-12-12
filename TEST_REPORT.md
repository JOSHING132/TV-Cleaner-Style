# TEST_REPORT — TV Cleaner & Style

Дата: 2026-12-12. Окружение: Windows, JDK Temurin 17.0.21, Android SDK 35 (build-tools 35.0.0),
Gradle 8.10.2, AGP 8.5.2, Kotlin 2.0.20, dadb 2.0.0. Сборка через ASCII-junction C:\TV-Cleaner-Style.

## Автоматические проверки — ВЫПОЛНЕНЫ

| Проверка | Результат |
|---|---|
| `testDebugUnitTest` (Gradle, 11 тестов CompatibilityEngineTest) | ✅ PASS (BUILD SUCCESSFUL через junction) |
| Те же тесты вручную JUnitCore | ✅ OK (11 tests) |
| `assembleDebug` приложения | ✅ PASS, app-debug.apk 25.17 МБ |
| `assembleRelease` приложения | ✅ PASS, app-release-unsigned.apk 19.56 МБ (без подписи: keystore нет) |
| `assembleRelease` upstream TvHome | ✅ PASS, 610.5 КБ, SHA-256 F2C82E25…37D03 (в upstream.lock) |
| Ассеты в APK (jar tf) | ✅ profiles.json, themes.json, 35 тем, tv-launcher.apk |

Сценарии юнит-тестов: точное совпадение → FULL_SUPPORTED; неизвестный fingerprint →
NO_EXACT_PROFILE; известная марка/неизвестное устройство → NO_EXACT_PROFILE; та же модель,
другая сборка/прошивка → FIRMWARE_MISMATCH; чужой Android SDK → ANDROID_VERSION_UNSUPPORTED;
два одинаковых профиля → AMBIGUOUS_PROFILE; пустые производитель/модель и мусорный fingerprint →
IDENTITY_INCOMPLETE; INCOMPLETE_PROFILE никогда не матчится; точный REVIEW_REQUIRED профиль →
блокировка до проверки на реальном ТВ; parseFingerprint отвергает мусор.

## НЕ проверено на реальном ТВ (нет физического устройства)

- ADB-подключение и авторизация ключа на ТВ (dadb), NSD-обнаружение в живой сети.
- getprop-идентичность реальных моделей, pm disable-user/enable, установка TvHome,
  `cmd package set-home-activity`, guarded-отключения стокового лаунчера.
- Push темы (config.json/wallpaper.jpg), перезапуск лаунчера, откат.
- Точки восстановления: реальный rollback после сбоя посреди очистки.
- Wireless pairing по 6-цифровому коду: НЕ реализован (dadb 2.0.0 не поддерживает SPAKE2).

## Ограничения по дизайну / фазе

- Каталог: 548 профилей = 0 FULL_SUPPORTED, 19 REVIEW_REQUIRED, 529 INCOMPLETE_PROFILE.
  Мутации недоступны любому ТВ до ручного промоушена после проверки человеком (ТЗ §18.7).
- Layout.json редактора плиток отправляется на ТВ, но runtime-чтение лаунчером — Фаза 9 (не сделано).
- Долгие операции идут в корутине приложения; Foreground Service — hardening позже.
- Release APK не подписан (нет keystore): для установки использовать debug APK или подписать свой.

Команды воспроизведения: см. BUILD_AND_INSTALL_RU.md. Честный вывод: код компилируется,
логика гейта покрыта тестами; рабочее поведение на реальном телевизоре НЕ подтверждено.