# AGENTS.md — обязательные правила разработки

Ты работаешь над Android-приложением TV Cleaner & Style для пользователя, который не является разработчиком. Поэтому сам управляй процессом, объясняй результат простым языком и не требуй от пользователя писать код или самостоятельно разбираться в ADB.

## Главная цель

Создать на базе проверенного Android-проекта `udhaykumarbala/cleanyourtv-app` полностью локальное бесплатное Android-приложение. В нём должны быть ADB-подключение со смартфона, строгая проверка профиля/прошивки, безопасная очистка, установка CleanYourTV launcher, 35+ актуальных upstream themes (точное число получать импортом), редактор собственных плиточных дизайнов, резервное копирование и восстановление.

## Обязательный первый этап

1. Прочитай `README_RU.md`, `PROMPT_FOR_AGENT.md`, `IMPLEMENTATION_PLAN.md`, `docs/MASTER_TZ.md`, `docs/ACCEPTANCE_CHECKLIST.md`.
2. Просмотри текущие ветки и commits обоих upstream репозиториев. Не полагайся на старые цифры из предыдущих ТЗ.
3. Выполни clone с submodules для Android app и полный clone основного CleanYourTV.
4. Прочитай upstream `AGENTS.md`, `README.md`, `CONTRIBUTING.md`, `SECURITY.md`, `PROMPT.md`, `docs/TROUBLESHOOTING.md`, `tools/native-adb.md`, `themes/README.md`, а также код ADB modules и device/profile import.
5. Сделай письменную карту: готово в upstream app / отсутствует / требует изменения / не подтверждено.
6. Не начинай опасные команды на реальном телевизоре до прохождения аудита.

## Приоритет: использовать существующий код

Android-приложение upstream уже имеет Kotlin-модули для ADB wire, pairing, session, probing, planning, engine, trust, registry, backup, flows и Compose UI. Сначала изучи эти модули. Не переписывай транспорт ADB, криптографическое сопряжение и backup с нуля, если в upstream есть полноценные проверенные реализации.

Набор `starter/android` — reference starter и образец строгого gate/моделей; интегрируй его функции в архитектуру upstream, не создавая вторую параллельную систему.

## Непереговорные требования безопасности

1. **Fail closed.** Пока точная модель + точная прошивка + полный профиль не подтверждены — очистка, Launcher и темы заблокированы.
2. Никакого fallback по бренду, по похожей модели, по Android версии без точного списка прошивок.
3. `CLEANUP_ONLY`, `LAUNCHER_UNSUPPORTED`, `FIRMWARE_MISMATCH`, `REVIEW_REQUIRED`, `INCOMPLETE_PROFILE` и unknown — неподдерживаемые устройства для этого продукта. Не показывать обход.
4. Не считать простое наличие `examples/<folder>/tv.json` доказательством, что все сборки модели совместимы с очисткой И установкой launcher. Сопоставлять с `debloat.txt`, заметками, исключениями, проверками Home, Android API и реальным launcher support.
5. Не придумывать firmware fingerprint и модельные синонимы. Не утверждать поддержку без первичного источника и тестового отчёта.
6. Никогда не использовать `pm uninstall`, `pm uninstall --user`, `rm`, `pm clear`, factory reset, root, bootloader unlock, flashing или команды с неограниченными побочными эффектами.
7. Использовать только пакетные операции, перечисленные в конкретно утверждённом профиле и показанные пользователю до выполнения. Каждая команда — одна операция, журналировать результат.
8. Сделать restore point до первого изменения. Сохранять включённость/выключенность пакета и все значения настроек, которые реально меняются.
9. Системные службы, ввод, HDMI/TV input, тюнер, remote/Bluetooth, Wi-Fi, keyboard, Play Store/Play Services, системный UI/Settings/package installer/permissions/providers и обновления не отключать без точной оговорки проверенного upstream профиля и отдельного явного согласия. Следовать актуальным upstream AGENTS.md/PROMPT.md как минимум не слабее их требований.
10. Home stock launcher отключать только после установки нового, подтверждения его как HOME и успешной проверки возврата Home/ADB. Сохранять upstream Home guard / TV curtain watchdog.
11. Нельзя отключать или удалять отладку молча. После сценария закрывать ADB/debugging по проверенной upstream процедуре; если это может разорвать связь — сообщить, что подтверждено, а что нет.
12. Никакой сетевой передачи пользовательских данных, analytics, crash uploads, advertising, login, telemetry, mandatory update check. Интернет можно использовать только по отдельному пользовательскому действию для обновления приложения, если это будет одобрено; базовые действия локальны.
13. Секреты, ADB private keys, backups, logs, local TV IP/MAC/network name не коммитить.
14. Не писать «поддерживается», «подключено», «готово» без конкретного теста или доказательства.

## Строгий профиль

Приложение допускает действия только при всех true:

- exact device/manufacturer/model identifiers verified;
- exact build fingerprint or explicit allowlisted build identifiers verified;
- Android/API constraints satisfied;
- cleanup list reviewed and approved;
- launcher installation and Home handover explicitly supported;
- profile provenance and version recorded;
- no unresolved warning prohibiting this configuration.

Использовать отдельные статусы `FULL_SUPPORTED`, `CLEANUP_ONLY`, `LAUNCHER_UNSUPPORTED`, `FIRMWARE_MISMATCH`, `INCOMPLETE_PROFILE`, `REVIEW_REQUIRED`, `UNSUPPORTED`. Для пользователя `FULL_SUPPORTED` — единственное разрешающее состояние.

## Не подменять поддержку числом

Импортировать актуальные данные из `Gathin23/cleanyourtv` из `examples/*/tv.json`, `debloat.txt`, per-model README/config, `themes/*`. Генерировать review queue с оригинальными source paths и source commit SHA. Не вписывать вручную 542/548/600. Каталожные цифры рассчитываются автоматически.

Профили, которые не дают точного firmware allowlist и явного launcher compatibility, остаются `REVIEW_REQUIRED`. Автоматически считать их `FULL_SUPPORTED` запрещено.

## Android / memory

- Минимум API 28 (если upstream base уже поддерживает ниже без дополнительных расходов, оставить upstream minSdk).
- Не добавлять тяжёлую DI/navigation/database stack без необходимости. Использовать существующие upstream модули.
- Не держать полные скриншоты/обои/тему в RAM; читать по запросу.
- Не использовать постоянный blur, video backgrounds, animated wallpaper, непрерывную анимацию и polling.
- Ограничить параллелизм ADB и file copy.
- Тяжёлые операции на IO dispatcher; UI state — immutable StateFlow.
- Не запускать длительную очистку в Activity scope; использовать существующий upstream work/lifecycle pattern.
- Не добавлять фоновые службы без доказанной необходимости.
- Сборка с ограниченными Gradle workers, см. `gradle.properties`.

## UI / продукт

- Русский интерфейс по умолчанию.
- Состояние подключения/проверки всегда видно.
- Основные функции выключены до подтверждения `FULL_SUPPORTED`.
- Выбор готовой upstream темы + свой tile editor.
- Только параметры тем, реально поддерживаемые Launcher. Нельзя обещать arbitrary widgets, HDMI tile, folders или app launch, пока не проверен контракт Launcher.
- Редактор должен сохранять дизайн локально и передавать на TV валидную конфигурацию.
- Navigation на TV пультом: DPAD, OK, BACK, HOME.

## Обязательные этапы

1. Upstream audit + commit pinning.
2. Android baseline build + existing tests.
3. Integrate strict device compatibility gate.
4. Import upstream device lists to review queue.
5. Approve explicit exact model/firmware combinations only.
6. Integrate real ADB pairing/session/probe.
7. Integrate safe planner, preview, backup, execution, restore.
8. Integrate launcher installation with watchdog/Home guard.
9. Import upstream themes and create verified theme editor.
10. Add user tile composer only for Launcher-supported tile types.
11. Test matrix, fake-adbd tests, no-network tests, memory/ANR tests.
12. Build release, verify APK, attach logs/screenshots/test evidence.

## Definition of done

- App compiles from clean checkout.
- All automated tests pass.
- Unknown TV is denied before any mutating command.
- Known model with non-allowlisted build is denied.
- Model with `CLEANUP_ONLY` is denied.
- Full supported exact profile reaches preview only after connection and fingerprint probe.
- Preview matches actual commands.
- No uninstall command exists in production code or generated plan.
- Backup and restore tested on fake-adbd and at least one real supported TV.
- Launcher Home handover and recovery verified on real TV.
- At least one real custom tile/theme design persists and is applied.
- No permissions/telemetry/network beyond approved local network and optional explicit update mechanism.
- Final APK installed and smoke-tested on a real Android phone.

## Reporting to the user

User is non-technical. Never ask them to edit code. At each milestone say in Russian:
- что уже реально работает;
- что ещё не работает;
- какие проверки выполнены;
- что нужно от пользователя (только конкретное действие, если неизбежно).

Do not ask broad follow-up questions if repository inspection can answer them. Do not stop after writing a plan: implement, build, test, fix, repeat.
