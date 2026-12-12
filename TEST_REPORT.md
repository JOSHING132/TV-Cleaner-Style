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

## Обновление: беспроводное связывание, редизайн, авто-подключение, иконка

Реализовано:

- **Связывание по 6-значному коду (Wireless debugging pairing)** по спецификации AOSP `modules/adb`:
  SPAKE2 на Ed25519 (совместим с BoringSSL `spake25519`: точки M/N, скаляр пароля с «хаком делимости на 8»,
  транскрипт с 8-байтовыми LE-длинами), TLS-экспортёр материала (`SSLSockets.exportKeyingMaterial`,
  лейбл `adb-label` с завершающим нулём, 64 байта), HKDF-SHA256 + AES-128-GCM (`adb pairing_auth aes-128-gcm key`),
  обмен PeerInfo (наш ADB RSA-ключ → GUID телевизора). Сертификат X.509 генерируется из той же RSA-пары
  (ручная DER, как `GenerateX509Certificate` в AOSP).
- **Беспроводное подключение после связывания**: библиотека dadb работает только по чистому TCP, поэтому
  трафик идёт через локальный TLS-прокси на телефоне до `_adb-tls-connect` порта ТВ с нашим клиентским сертификатом.
  Обычное подключение 5555 оставлено запасным ручным путём.
- **Автопоиск**: NSD по трём типам служб — `_adb-tls-connect._tcp`, `_adb-tls-pairing._tcp`, `_adb._tcp`.
  Из найденной службы сопряжения адрес/порт подставляются автоматически.
- **Авто-подключение**: после успешного подключения хост/порт/режим запоминаются; при запуске приложение
  само подключается к последнему ТВ (если supported — сразу меню, иначе экран «не поддерживается»).
- **Инструкция**: экран «Как включить беспроводную отладку» — шаги для Android TV / Google TV
  (меню разработчика: 7 нажатий по «Версия сборки», беспроводная отладка, сопряжение с кодом).
- **Дизайн**: тёмный «стеклянный» интерфейс, четыре оформления на выбор (Apple, Аниме неон, Аврора, Минимализм),
  выбор сохраняется.
- **Иконка**: адаптивная иконка (градиентный фон + ТВ с кнопкой Play), подключена в манифесте.

Проверки:

- Unit-тесты: 17 тестов, failures=0 (CompatibilityEngineTest + Spake2Test: SPAKE2 Alice/Bob, неверный пароль,
  координаты M/N из BoringSSL, HKDF, AES-GCM round-trip).
- Сборки: `testDebugUnitTest assembleDebug assembleRelease` — BUILD SUCCESSFUL.
  APK: debug 26.1 MB (на рабочем столе `Desktop\TV-Cleaner-Style-apk.apk`), release unsigned 19.2 MB.
  В APK проверены: assets/profiles.json, assets/tv-launcher.apk, ресурсы иконки.

Честные ограничения (НЕ проверено на физическом ТВ — телевизора у агента нет):

- Рукопожатие связывания и TLS-подключение на реальном ТВ не проверялись — реализовано по исходникам AOSP/BoringSSL.
- На Android 8 (API 28) TLS-экспортёр недоступен через публичный API; есть рефлексия Conscrypt — не проверена.
- Чтение `layout.json` самим лаунчером остаётся Фазой 9 (нужна пересборка upstream-лаунчера).
- Каталог по-прежнему fail-closed: 0 FULL_SUPPORTED / 19 REVIEW_REQUIRED / 529 INCOMPLETE_PROFILE —
  изменения на ТВ разблокируются только после ручного подтверждения профиля на реальном железе.

## Обновление: стили для телевизора (главный сценарий)

Что изменилось по смыслу: оформления телефона остались второстепенной настройкой, а главным стал раздел
**«Стили для ТВ»** — он ставит оформление на сам телевизор.

Раздел «Стили для ТВ» (пункт меню после подключения, выше плана очистки):

- **5 пресетов** домашнего экрана: `Apple TV Glass`, `Anime Neon`, `Aurora Space`, `Минимализм`, `Кино-ночь`.
- У каждого — **макет домашнего экрана ТВ** (16:9: часы, две строки плиток, док), название и описание на русском.
- Кнопка **«Поставить на телевизор»** реально применяет стиль: приложение собирает `config.json`,
  отправляет его в лаунчер CleanYourTV (`/sdcard/Android/data/com.gathin.tvhome/files/config.json`),
  перезапускает лаунчер (`am force-stop` + `am start` HOME) и проверяет, что файл на месте и процесс жив.
- Перед изменением **текущий конфиг и обои сохраняются** в резервную копию (`filesDir/theme-backups`),
  поэтому есть кнопка **«Вернуть стандартный вид ТВ»**.
- Применение заблокировано, если ТВ не подключён или нет точного проверенного профиля (fail-closed):
  в этом случае приложение честно пишет, что ничего не меняет.

Технические детали:

- Пресеты лежат в `app/src/main/assets/tv_styles.json` (офлайн, 8 КБ): `id`, `title`, `description`,
  цвета предпросмотра (`background`, `tile`, `accent`, `dock`, `text`) и объект `config`.
- Используются только ключи, которые реально читает лаунчер (`Config.java`): `background_color`, `columns`,
  `rows_below_dock`, `dock_glass`, `dock_opacity`, `glass_style`, `glow_style`, `ambient_glow`, `app_glow`,
  `clock_wallpaper`, `clock_wallpaper_dim`, `clock_format`, `cinematic_home`, `cinematic_art`,
  `cinematic_scrim`, `sky_intensity`, `wallpaper_dim`, `icon_only_buttons` и др. Сверено скриптом:
  0 неизвестных ключей, все значения в допустимых диапазонах.
- Применение идёт через существующий `ThemeApplier`, то есть тем же путём, что и 35 встроенных тем
  CleanYourTV — отдельного «второго» механизма записи на ТВ нет.
- Новые unit-тесты `TvStylesAssetTest` (4 теста) проверяют каталог без Android-рантайма: 5 уникальных id,
  наличие названия/описания/конфига, размер каждого конфига меньше лимита лаунчера 64 КБ,
  все цвета в формате `#RRGGBB`.

Проверки:

- Unit-тесты: **21 тест, 0 падений** (11 совместимости + 6 крипто SPAKE2 + 4 каталога стилей).
- Сборки: `testDebugUnitTest assembleDebug assembleRelease` — BUILD SUCCESSFUL.
  APK: debug 26.1 MB (на рабочем столе `Desktop\\TV-Cleaner-Style-apk.apk`), release unsigned 19.3 MB.
  В APK проверено наличие `assets/tv_styles.json`, `assets/themes.json`, `assets/profiles.json`, `assets/tv-launcher.apk`.

Честные ограничения (телевизора у агента нет):

- Применение стиля на живом ТВ не проверялось: код пишет конфиг и перезапускает лаунчер тем же путём,
  что и темы, но фактический вид на экране не подтверждён.
- Стиль ставится только если домашний экран CleanYourTV уже установлен (это делает план очистки).
  Если лаунчера нет, приложение вернёт понятную ошибку и ничего не тронет.
- Каталог профилей по-прежнему fail-closed: 0 FULL_SUPPORTED / 19 REVIEW_REQUIRED / 529 INCOMPLETE_PROFILE.
