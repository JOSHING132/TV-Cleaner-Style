# NOTICE

TV Cleaner & Style includes data and a launcher that come from another project.
This file lists what is borrowed, from where, and under which license.

## CleanYourTV (model catalog and reference launcher)

- Source: https://github.com/Gathin23/cleanyourtv
- License: MIT
- Copyright (c) 2026 Gathin

The TV model catalog (profiles, package lists, themes) and the reference
launcher come from CleanYourTV. This project uses a snapshot of commit
`1c3254d68d3f0e530de8d31e0076d179cd578ab9` and updates the catalog
automatically from the upstream `main` branch.

## Outfit font

The Outfit font (`outfit.ttf`) bundled with the launcher is distributed under
the SIL Open Font License 1.1. The upstream license text is at
`launcher/FONT-LICENSE-OFL.txt` in the CleanYourTV repository.

## Bundled launcher

The built-in launcher `com.gathin.tvhome` is a build of the upstream CleanYourTV
launcher and is distributed under the MIT license. Third-party launcher apps
installed by the user keep their own licenses.

## ADB client

The ADB client uses the `dadb` library, distributed under the Apache License 2.0.

## Trademarks

This project is not affiliated with Google, Android, Xiaomi, Haier, TCL, or any
other brand mentioned in the app or the catalog. All trademarks belong to their
respective owners.

## Disclaimer

Working with a TV is done at your own risk. The app does not delete system
packages: it only runs `pm disable-user`. It requires an exact match of model
and firmware before it makes any change.

---

# NOTICE (по-русски)

TV Cleaner & Style использует данные и лаунчер из другого проекта. Здесь
перечислено, что именно взято, откуда и под какой лицензией.

## CleanYourTV (каталог моделей и эталонный лаунчер)

- Источник: https://github.com/Gathin23/cleanyourtv
- Лицензия: MIT
- Copyright (c) 2026 Gathin

Каталог моделей ТВ (профили, списки пакетов, темы) и эталонный лаунчер взяты
из CleanYourTV. Проект использует снапшот коммита
`1c3254d68d3f0e530de8d31e0076d179cd578ab9` и автоматически обновляет каталог
из ветки `main` апстрима.

## Шрифт Outfit

Шрифт Outfit (`outfit.ttf`) в составе лаунчера распространяется по SIL Open
Font License 1.1. Текст лицензии в апстриме лежит в
`launcher/FONT-LICENSE-OFL.txt` репозитория CleanYourTV.

## Встроенный лаунчер

Встроенный лаунчер `com.gathin.tvhome` — это сборка лаунчера из апстрима
CleanYourTV, распространяется по MIT. Сторонние приложения-лаунчеры, которые
ставит пользователь, имеют собственные лицензии.

## ADB-клиент

ADB-клиент использует библиотеку `dadb`, распространяется по Apache License 2.0.

## Товарные знаки

Проект не связан с Google, Android, Xiaomi, Haier, TCL и другими брендами,
упомянутыми в приложении или каталоге. Все товарные знаки принадлежат их
владельцам.

## Дисклеймер

Работа с ТВ выполняется на свой риск. Приложение не удаляет системные пакеты:
оно выполняет только `pm disable-user`. Перед любым изменением требуется
точное совпадение модели и прошивки.
