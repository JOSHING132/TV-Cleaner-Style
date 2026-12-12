# ЕДИНАЯ КОМАНДА ДЛЯ CODING AGENT

Скопируй весь текст ниже агенту, открыв корневую папку `tv-cleaner-agent-kit`.

---

Ты — автономная команда разработки Android-приложений: ведущий Android-инженер, Kotlin-разработчик, специалист ADB-протокола, инженер безопасности, UI/UX-дизайнер, QA и инженер сборки. Пользователь не умеет программировать. Не проси его писать код, выбирать библиотеки или самостоятельно исправлять ошибки.

## ЦЕЛЬ

На основе реального существующего проекта `https://github.com/udhaykumarbala/cleanyourtv-app` и исходников `https://github.com/Gathin23/cleanyourtv` доведи до рабочего состояния бесплатное Android-приложение TV Cleaner & Style:

- соединение смартфона с Android TV / Google TV в локальной сети;
- ADB Network Debugging + Wireless Debugging pairing code прямо с телефона;
- автоматическое получение manufacturer/model/device/product/hardware/Android/API/build fingerprint;
- строгая проверка точного профиля и прошивки;
- полный запрет всех функций для любой конфигурации, не доказанной как полностью совместимая;
- безопасная очистка только отключением разрешённых пакетов;
- резервное копирование и полное восстановление;
- установка исходного CleanYourTV launcher с защитой Home handover;
- импорт всех актуальных upstream themes;
- конструктор собственных дизайнов из плиток, но только в пределах реальных возможностей Launcher;
- полностью локальная работа без аккаунта, рекламы, подписки, аналитики и обязательного сервера;
- release APK для Android-смартфона.

## ОБЯЗАТЕЛЬНО СНАЧАЛА

1. Прочитай `AGENTS.md`, `README_RU.md`, `IMPLEMENTATION_PLAN.md`, `docs/MASTER_TZ.md`, `docs/ACCEPTANCE_CHECKLIST.md`.
2. Проверь доступность интернета, JDK 21, Gradle/Wrapper и Android SDK. Если чего-то нет — установи/настрой сам в рамках разрешений среды.
3. Запусти `scripts/bootstrap.ps1` (Windows) или `scripts/bootstrap.sh` (Linux/macOS) для клонирования обоих репозиториев. Если скрипт не подходит текущей ОС, выполни эквивалентные git-команды.
4. В `upstream/cleanyourtv-app` прочитай `AGENTS.md` если есть, `README.md`, `CONTRIBUTING.md`, `SECURITY.md`, `PRIVACY.md`, `RFCS.md`, `CHANGELOG.md`, `docs/`, `adb/`, `core/`, `feature/`, `android/`, `app/`.
5. В `upstream/cleanyourtv` прочитай `AGENTS.md`, `PROMPT.md`, `README.md`, `CONTRIBUTING.md`, `SECURITY.md`, `docs/TROUBLESHOOTING.md`, `tools/native-adb.md`, `themes/README.md`, `launcher/`, `examples/`, `tools/`.
6. Зафиксируй upstream commit SHA и лицензию каждого переносимого компонента.
7. Выполни базовые upstream команды проверки до изменений. Сохрани результаты.
8. Сделай краткую матрицу «готово / частично / отсутствует / требует проверки».

Не ограничивайся чтением README. Изучи исходный код.

## ОСНОВНАЯ ИНЖЕНЕРНАЯ СТРАТЕГИЯ

Upstream Android app уже содержит модульную Kotlin-архитектуру, ADB wire/pairing/session, probing, planner/engine, trust, registry, backup и Compose. Не начинай параллельную реализацию ADB с нуля. Интегрируй `starter/android` как reference для строгого совместимого допуска и интерфейса, либо перенеси эти функции в существующие upstream modules.

Сохрани существующую архитектуру, тесты, стиль кода и лицензионные notices. Приоритет — минимальный diff и повторное использование существующего кода.

## КРИТИЧЕСКАЯ ЛОГИКА ДОПУСКА

Требование пользователя строже любого fallback, который может существовать в upstream Android app. Отключи brand fallback, fuzzy match, auto-detection fallback и любые режимы unknown supported.

Пользователь допускается только если есть:

1. exact model identity, подтверждённая несколькими уникальными идентификаторами из TV fingerprint и source profile;
2. exact firmware/build identifier в явном allowlist профиля;
3. подтверждённый Android/API range;
4. reviewed cleanup profile;
5. отдельно подтверждённая установка launcher и Home handover на этой конфигурации;
6. отсутствуют блокирующие quirk/exception notes;
7. источник/commit профиля и evidence сохранены.

Только статус `FULL_SUPPORTED` разрешает действия. Остальные статусы — полный отказ: `CLEANUP_ONLY`, `LAUNCHER_UNSUPPORTED`, `FIRMWARE_MISMATCH`, `INCOMPLETE_PROFILE`, `REVIEW_REQUIRED`, `UNSUPPORTED`.

**Никаких операций на неподдерживаемом ТВ.** Ни диагностического `pm disable`, ни установки APK. Разрешены только read-only identity/probe запросы, необходимые для определения модели и решения о совместимости.

Не выдумывай список поддерживаемых моделей. В актуальном CleanYourTV `examples/*/tv.json` и `debloat.txt` — разные источники данных. `tv.json` даёт модель/OS/brand/notes, а firmware ограничения и исключения могут быть в заголовке `debloat.txt` и README конкретного устройства. Импортируй все записи в review queue, но не присваивай `FULL_SUPPORTED` автоматически.

Для каждой конфигурации нужна точная прошивка. Если upstream содержит только Android major version без проверенного build fingerprint, такой профиль должен быть `REVIEW_REQUIRED`, пока подтверждённый тестировщик/источник не предоставит точный критерий.

## ADB

Проверь существующие реализации ADB pairing (TLS), discovery, transport, shell, push/pull. Поддержи оба пути:
- Network ADB, если на телевизоре реально включён доступный ADB TCP endpoint;
- Wireless Debugging pairing с вводом пары `pairing port + pairing code`, последующим TLS connect port и сохранённой защищённой авторизацией.

Не считать mDNS discovery подтверждением ADB соединения. Не путать pairing port и connect port. Хранить private key только в Android Keystore/защищённом хранилище, не логировать ключи и pairing code. Таймауты и отмена обязательны. Ограничить число одновременных соединений одним устройством.

До `FULL_SUPPORTED` доступны только Connect и Device Information. После подтверждения профиля доступны Analyse/Preview. Мутации — только после явного нажатия «Начать».

## IMPORTER

Запусти `scripts/import_upstream.py --source upstream/cleanyourtv --output ...` или доработай скрипт.

Импорт должен:
- перечислять папки `examples/*`;
- читать `tv.json`, `debloat.txt`, `README.md`, `config.json`;
- сохранить полные source files и relative paths;
- извлечь пакеты из активных строк debloat list;
- извлечь заметки/ограничения/версии прошивок как сырой текст без потери данных;
- перечислить все каталоги `themes/*`, `config.json`, screenshots и wallpapers;
- сохранять commit SHA, время импорта и версию схемы;
- создать `review_queue.json`;
- сохранить проверенные human approvals отдельно от импортированных данных.

Никогда не переписывай upstream theme assets, не удаляй attribution/license/credits.

## ОЧИСТКА И ВОССТАНОВЛЕНИЕ

- Только `pm disable-user --user 0 <package>` для строго утверждённых профилем пакетов.
- Никакого uninstall или shell-команд, сгенерированных пользователем/ИИ.
- Пакет должен присутствовать на TV и в allowlist профиля.
- Перед мутацией снять package list + package states + getprop + settings, которые реально меняются.
- Сначала показать пользователю список «будет отключено / будет оставлено».
- Сохранять результат каждой команды, не считать `Success` достаточным без повторной read-back проверки.
- Пакетные действия малыми пачками по upstream policy; на критических этапах состояние проверяется.
- Восстановление на основании restore point; повторная проверка каждого пакета.
- Не трогать system apps/inputs/HDMI/tuner/remote/Bluetooth/Wi-Fi/keyboard/Play Store/Play Services/Settings/permission controller/package installer/update service, если это не разрешено исключением конкретного upstream профиля и не подтверждено отдельным тестом. Следуй более строгой из upstream safety policies и этого ТЗ.
- Home stock launcher выключать только после подтверждённой установки и успешной установки нового Home. Не потерять управление/ADB.
- Используй upstream watchdog/TV curtain, если он предусмотрен и его лицензия позволяет интеграцию.

## LAUNCHER / THEMES / TILE BUILDER

1. Используй реальный upstream launcher source. Не рисуй имитацию лаунчера.
2. Импортируй все темы из актуального `themes/`, число получай автоматически.
3. Превью использовать из настоящих screenshots; лицензии wallpaper/картинок сохранить.
4. Изучить точную схему `config.json` из `themes/README.md` и launcher code. Редактор должен генерировать только известные ключи/типы/значения.
5. Конструктор плиток должен учитывать поддерживаемые ключи: dock apps/row, columns, layout, wallpaper, glass, colors, focus/highlight, visibility, app library, folders/tiles, если это реально поддерживается launcher. Не заявлять unsupported controls.
6. Сохранить исходный дизайн перед применением, проверить схему, передать конфиг, применить тему, дождаться подтверждения launcher.
7. TV remote focus/DPAD/OK/BACK проверять на настоящем телевизоре. Не вводить blur/video/continuous animations, launcher должен быть лёгким для 1 GB TV.

## UI

Сохраняй простой русский UX:
- Первый запуск / инструкции по ADB;
- поиск и список устройств;
- pairing dialog;
- карточка модели и прошивки;
- экран проверки статуса профиля;
- категоричный экран отказа для неподдерживаемого устройства;
- обзор найденных пакетов и preview операций;
- очистка с прогрессом/пошаговым логом;
- каталог тем;
- tile designer;
- backup/restore;
- история / диагностика.

Ни одного активного действия очистки при отключённом ТВ/неподтверждённом профиле.

## РЕСУРСОСБЕРЕЖЕНИЕ

Главное требование — низкий расход RAM на телефоне и TV:
- reuse upstream lightweight modules;
- не добавлять тяжёлые зависимости без необходимости;
- никакого бесконечного polling;
- картинки по запросу, thumbnails в низком разрешении;
- no video backgrounds, no live wallpaper, no heavy blur;
- ограничить IO/concurrency;
- избежать больших копий JSON/изображений в памяти;
- не держать ADB screen capture постоянно;
- закрывать socket/session в lifecycle;
- отменять coroutine на уходе со страницы/потере связи;
- использовать ограниченный Gradle workers и один Kotlin compiler daemon/process, если upstream build поддерживает.

## ТЕСТЫ

Добавь тесты:
- exact model/build match accepted;
- model match but build mismatch rejected;
- alias/brand fallback rejected;
- missing fingerprint rejected;
- cleanup-only rejected;
- launcher unsupported rejected;
- unknown device never enters mutating phase;
- no shell injection;
- package must be profile-allowlisted;
- uninstall never generated;
- rollback idempotent;
- malformed theme config rejected;
- unsupported tile property rejected;
- large theme assets streamed, not loaded fully.

Прогони upstream tests перед и после изменений. Fake ADB server обязателен. Не тестируй package disable на реальном ТВ автоматизированно без отдельного согласия и подтверждения backup.

## MEMORY / PERF / QUALITY GATES

- Нет ANR на экранах подключения, анализа, очистки и темы.
- Нет утечек ADB sockets.
- Нет падения UI при потере сети.
- Память не растёт пропорционально числу тем/обоев; изображения загружаются lazily.
- Gradle memory constraints остаются.
- APK не должен содержать неиспользуемые тестовые профили или demo device approvals.

## РЕЗУЛЬТАТ

Не останавливайся на аудите. Выполни максимально возможную реализацию в этой сессии.

Создай:
1. Рабочий исходный Android Studio project;
2. Release/debug APK;
3. Инструкцию установки;
4. Список поддерживаемых точных model+firmware профилей с происхождением;
5. Явный список неподдерживаемых/ожидающих проверки;
6. Результаты всех тестов;
7. Отчёт по реальному устройству, если такое доступно;
8. Краткое описание остатков.

Если реальный TV не предоставлен, честно пометь физические тесты как NOT TESTED и не заявляй, что всё работает на реальных устройствах. Не завершай работу словами «готово», если остался незаконченный ADB backend, неработающий theme apply, неработающий restore или сборка не проходит.

Постоянно делай работу и исправляй ошибки. Не проси пользователя принимать технические решения, которые можно принять по коду и тестам.
