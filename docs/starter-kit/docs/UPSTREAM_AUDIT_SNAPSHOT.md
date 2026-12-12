# Снимок структуры upstream, проверенный при подготовке starter-kit

Дата проверки: 12 декабря 2026 года. Upstream постоянно меняется; coding agent обязан перепроверить актуальные файлы и commit SHA перед работой.

## Основной проект — Gathin23/cleanyourtv

https://github.com/Gathin23/cleanyourtv

По открытому README текущей ветки:
- каталожная таблица строится из `examples/*/tv.json`;
- папки моделей содержат `tv.json`, `debloat.txt`, иногда `README.md` и `config.json`;
- в README в момент проверки было заявлено 548 TV model records / 149 brands;
- `themes/` содержит тематические папки с `config.json`, обязательным `screenshot.jpg`, иногда wallpaper и credits;
- в README themes описано 35 тем в каталоге (счётчик всё равно должен вычисляться импортом, а не константой);
- лаунчер рассчитан на лёгкую работу на Android TV с небольшим объёмом RAM; его исходники — отдельный проектный компонент;
- некоторые Fire TV устройства поддерживают только очистку, а не передачу Home стороннему Launcher; некоторые TCL configurations не позволяют установить Launcher.

Полезные файлы:
- `AGENTS.md` — обязательные правила агента и safety policy;
- `PROMPT.md` — процедура очистки ТВ;
- `CONTRIBUTING.md` — структура model profiles/themes;
- `examples/README.md` — список устройств;
- `examples/*/tv.json` — модель/бренд/OS/notes;
- `examples/*/debloat.txt` — активные package lines, заголовок, firmware notes и оговорки;
- `themes/README.md` — допустимые настройки темы;
- `themes/*/config.json` — конфиги;
- `tools/native-adb.md` — варианты ADB/Wireless Debugging;
- `launcher/` — исходники телевизионного launcher.

Проверенный пример структуры profile:
`examples/xiaomi-mi-tv-4a/tv.json` содержит `tv`, `os`, `brand`, `notes`. Его `debloat.txt` дополнительно описывает конкретные firmware и исключения, включая сохранение tuner/input related packages. Не считать `tv.json` достаточным для автоматического FULL_SUPPORTED.

## Android app — udhaykumarbala/cleanyourtv-app

https://github.com/udhaykumarbala/cleanyourtv-app

README говорит, что проект написан на Kotlin + Jetpack Compose, использует ADB прямо с телефона и собирается командой `./gradlew check assembleDebug` при JDK 21 и Android SDK.

`settings.gradle.kts` в момент проверки включал следующие функциональные группы:
- `adb:wire`, `adb:pairing`, `adb:session`;
- `core:model`, `spec`, `ops`, `probe`, `planner`, `engine`, `trust`, `registry`, `backup`, `flows`;
- Android `platform`, `work`;
- UI и feature modules для connect/setup/manage/launcher/modules/backup;
- `testing:fixtures`, `testing:fake-adbd`, `e2e`, `benchmark`.

Это зрелая основа. Использовать её, а не реализовывать собственный ADB protocol с нуля.

README текущего Android app в момент проверки всё ещё показывал старую цифру 173 lists / 47 brands. Поэтому нельзя доверять старому счётчику в app README; обновлять источник профилей нужно из актуального главного CleanYourTV commit через importer/review process.

## Источники

- https://raw.githubusercontent.com/Gathin23/cleanyourtv/main/README.md
- https://raw.githubusercontent.com/Gathin23/cleanyourtv/main/AGENTS.md
- https://raw.githubusercontent.com/Gathin23/cleanyourtv/main/CONTRIBUTING.md
- https://raw.githubusercontent.com/Gathin23/cleanyourtv/main/themes/README.md
- https://raw.githubusercontent.com/Gathin23/cleanyourtv/main/examples/xiaomi-mi-tv-4a/tv.json
- https://raw.githubusercontent.com/Gathin23/cleanyourtv/main/examples/xiaomi-mi-tv-4a/debloat.txt
- https://raw.githubusercontent.com/udhaykumarbala/cleanyourtv-app/main/settings.gradle.kts
- https://raw.githubusercontent.com/udhaykumarbala/cleanyourtv-app/main/README.md
