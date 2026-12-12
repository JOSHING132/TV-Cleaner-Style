# AUDIT_REPORT_RU — TV Cleaner & Style, Фаза 1 (аудит upstream)

Дата: 2026-12-12. Аудитор: оркестратор FlowDeck (субагенты недоступны по квоте, работа выполнена напрямую агентом с терминалом).

## 1. Зафиксированный upstream (выбран один цельный snapshot)

| Источник | Выбранный commit | Почему выбран |
|---|---|---|
| Gathin23/cleanyourtv | main = 1c3254d68d3f0e530de8d31e0076d179cd578ab9 (2026-12-11) | Свежее v3.7.0 (e48b61303a96f5b1af30b9b879355d3d8863c72a, тег 028cb09). v3.7.0 сохранён как резервная опорная точка; файлы не смешиваются |
| udhaykumarbala/cleanyourtv-app | main = 03ad20ebec68284a362b9d90690876c18e212286 | Референс архитектуры (Kotlin/Compose, собственные adb-модули wire/session/pairing). Не копируем его ограничения |

Полная фиксация — в upstream.lock. Оба репозитория клонированы в upstream/ (в .gitignore, в наш git не коммитятся, не изменяются).

## 2. Фактические цифры основного репозитория на выбранном commit (посчитано сканированием, не из README)

- Папок профилей в examples/: 548 (README main заявляет 548 моделей / 149 брендов — совпало)
- У каждой папки есть tv.json (548/548) и debloat.txt (548/548); README.md есть у 213
- Брендов (по tv.json brand): 149. Топ: TCL 95, Sony 54, Xiaomi 47, Philips 27, Hisense 21, Skyworth 20
- Всего строк пакетов в debloat.txt: 4561 (среднее 8.3 на профиль; в среднем профиль отключает мало — ядро списка маленькое)
- Тем в themes/: 35 (у каждой config.json; у aurora также wallpaper.jpg и screenshot.jpg)
- Launcher: Java, namespace com.gathin.tvhome, minSdk 26, compileSdk/targetSdk 34, AGP 8.5.2, versionName 3.7, versionCode 16. Читает overlay-тему config.json из /sdcard/Android/data/com.gathin.tvhome/files/ (лимит чтения 64 КБ), перезапуск Home подхватывает тему — механизм tools/theme.sh подтверждён в исходниках Config.java

## 3. КЛЮЧЕВАЯ НАХОДКА про строгий допуск (главный риск ТЗ §4)

tv.json НЕ содержит машинных полей идентичности (только свободный текст tv/os/brand/notes).
Точный fingerprint вида BRAND/PRODUCT/DEVICE:REL/BUILD/INC:TYPE/TAGS полностью parseable в шапке debloat.txt только у 19 из 548 профилей (3.5%). Ещё ~30 профилей упоминают fingerprint усечённо (напр. с «...» вместо incremental) — такие значения точной прошивкой не являются.
Ещё у 178 профилей в шапке упомянут build ID, но без полного fingerprint (нет device/product).
Для остальных (~370) допустимую прошивку установить невозможно, не выдумывая правила.

Вывод по ТЗ §4.5 («если нельзя установить допустимую прошивку — профиль не получает FULL_SUPPORTED»):
- 19 профилей с полным parseable fingerprint → кандидаты в FULL_SUPPORTED (только при ТОЧНОМ совпадении fingerprint/build/device/product/sdk с ТВ).
- 529 профилей → INCOMPLETE_PROFILE, заблокированы нашим приложением полностью (нет fallback по бренду, нет CLEANUP_ONLY — как требует ТЗ).
Это сознательное сужение против референс-приложения (173 профиля + fallback по бренду там запрещён нашим ТЗ).

## 4. Референс-приложение (cleanyourtv-app): что брать, что запрещено

Брать как архитектурный референс:
- Многомодульную структуру, adb/wire + adb/session (свой ADB-протокол на телефоне, без adb-бинарника)
- Модуль adb/pairing (в main присутствует build.gradle.kts; реализация pairing — отдельная проверка перед переносом)
- Экраны connect/analyse/clean, restore point, watchdog Home, логи без секретов
- Стек на main: AGP 9.4.1, Kotlin 2.4.21, Compose BOM 2026.09.00 (очень свежий; для нашей первой сборки берём проверенную связку AGP 8.5.2 + Gradle 8.10.2 + Kotlin 2.0.20 + JDK 17)

ЗАПРЕЩЕНО переносить (ТЗ §2.4, §3.2):
- fallback по бренду; общий «безопасный» список для неизвестных моделей
- режим CLEANUP_ONLY
- установка launcher на непроверенные конфигурации
- «Help add this TV» авто-добавление профилей без доказанной прошивки

ADB-библиотека dadb (dev.mobile:dadb, Apache-2.0, проверено на Maven Central 2026-12-12): последняя версия 2.0.0 (2026-06-22).
Даёт Dadb.create(host,port,keyPair), shell/install/uninstall/push/pull, connect по TCP 5555. В README pairing (SPAKE2, 6-значный код) для dadb 2.0.0 НЕ заявлен — для Wireless Debugging pairing потребуется код из adb/pairing референса или собственная реализация протокола; имитировать pairing запрещено. Network ADB путь на dadb реализуем в Фазе 2 честно.

## 5. Что готово в upstream / что разрабатываем мы

Готово (используем, не переписываем):
- 548 каталогов профилей + debloat-списки + tools/disable|restore|check (правила denylist com.android.*/com.google.android.* — берём как защитный список)
- Launcher com.gathin.tvhome (собираем из исходников закреплённого commit, встраиваем в APK, проверяем SHA-256)
- 35 тем с config.json (импортируем все, валидируем JSON-схему и лимит 64 КБ)

Разрабатываем мы:
- Импортер каталога → нормализованный profiles.json со статусами (§4.5) + отчёт COMPATIBILITY_CATALOG_REPORT.md
- CompatibilityEngine (fail-closed, без единого пути изменения при UNSUPPORTED) + негативные unit-тесты §18.2
- Телефонный клиент: discovery (NsdManager/mDNS + ручной IP), dadb-подключение, чтение identity getprop-ами, экран отказа дословно по ТЗ §4.7
- CleanupEngine: restore point ДО изменений, pm disable-user --user 0 только из точного профиля, проверка после каждой команды, rollback по исходным состояниям, запрет uninstall
- Установка launcher до отключения stock Home + подтверждение запуска + откат Home
- Каталог тем с применением push config.json/wallpaper в files-dir launcher + перезапуск Home + откат предыдущей темы
- Редактор плиток: общая layout-модель preview/runtime (§11). Launcher сейчас читает только config.xml/config.json темы — для плиток потребуется расширение runtime launcher (Фаза 9); редактор телефона и валидация layout.json делаются в Фазе 9, применение на ТВ честно помечается до доработки launcher

## 6. Окружение (факт, 2026-12-12)

- Установлено в этой сессии: Eclipse Temurin JDK 17.0.21 (C:\Program Files\Eclipse Adoptium\jdk-17.0.21.10002-hotspot), Android SDK C:\Users\ruska\Android\sdk (platform-tools adb 37.0.3, platforms android-35, build-tools 35.0.0)
- Android Studio JBR 25 на месте, но для AGP 8.5.2 используем JDK 17
- Gradle wrapper 8.10.2 уже в кэше ~/.gradle
- Физического Android TV в доступе агента НЕТ → real-TV проверки (пульт, перезагрузка, Home) невозможны сейчас; все такие пункты помечаем «не проверено на устройстве» в TEST_REPORT.md
