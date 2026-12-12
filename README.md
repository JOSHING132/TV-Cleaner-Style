# TV Cleaner & Style

Чистит и переодевает Android TV / Google TV по Wi-Fi, с телефона. Без root.

## Что это

- Подключается к телевизору по Wi-Fi через штатный ADB. Вводите 6-значный код
  с экрана ТВ — и всё.
- Сверяет модель и прошивку с базой CleanYourTV. Нет точного совпадения —
  приложение не трогает телевизор.
- Перед изменениями делает точку восстановления.
- Отключает лишние предустановленные приложения и ставит чистый лаунчер с
  одним из 6 стилей оформления.

## Скриншоты

<!-- screenshots -->

Скриншоты появятся после теста на реальных ТВ.

## Как это работает

1. На телевизоре откройте «Настройки» → «Система» → «Для разработчиков» и
   включите «Отладка по Wi-Fi».
2. На телефоне откройте приложение. Оно само найдёт ТВ в той же Wi-Fi-сети.
3. Введите 6-значный код сопряжения с экрана ТВ.
4. Проверьте статус «подтверждено базой CleanYourTV». Если написано другое —
   приложение остановится.
5. Посмотрите план: какие пакеты отключатся и какой лаунчер поставится.
   Нажмите «Применить».

## Безопасность и обратимость

- Перед изменениями создаётся точка восстановления.
- Отключение идёт только командой `pm disable-user --user 0`. Ничего не
  удаляется: пакеты остаются на месте, их просто можно вернуть.
- В разделе «Точки восстановления» есть «Восстановить всё из этой точки» и
  «Вернуть только домашний экран». Это и есть «вернуть как было».
- Если прошивка не совпала с базой, приложение отказывается работать. Лучше
  так, чем сломать незнакомый телевизор.

## Стили

| Стиль | Как выглядит |
|-------|--------------|
| CleanYourTV Standard | Родной вид лаунчера CleanYourTV: чёрный фон, 4 колонки, док из Netflix, Prime Video, YouTube и Hotstar. Возвращает заводские значения лаунчера. |
| Apple TV | Тёмно-синий фон, стеклянный док, мягкое свечение под фокусом и часы поверх обоев. Спокойный премиальный вид. |
| Anime Neon | Неоновый розово-бирюзовый свет, свечение в цвет иконки, кинематографичная полка в доке. Яркий ночной стиль. |
| Aurora Space | Глубокий космос с бирюзовым горизонтом, обводка вместо стекла и медленная смена обоев. Холодный футуризм. |
| Minimal | Чистый чёрный экран, подписи под иконками, никакого свечения и анимаций. Максимум спокойствия и читаемости. |
| Cinema Night | Кинематографичная полка с постером в фокусе, затемнение под ним и белая рамка фокуса. Для вечернего просмотра. |

CleanYourTV Standard — это не новый дизайн, а возврат к штатному виду лаунчера.

## База моделей

- 548 записей в каталоге.
- 79 подтверждены точным совпадением прошивки.
- 469 с неполными данными. Они заблокированы, пока данных не хватает.

Каталог обновляется с GitHub сам при запуске, а ещё есть кнопка «Проверить
обновления на GitHub». Проверка идёт не чаще раза в 24 часа, скачанный файл
сверяется по SHA-256.

## Сборка

```
gradlew.bat assembleDebug
```

Нужны JDK 17 и Android SDK 35.

Важно: собирайте проект по пути без кириллицы. Gradle-тесты спотыкаются о
русские буквы в пути. Если проект лежит в папке с русским названием, сделайте
junction:

```
mklink /J C:\TV-Cleaner-Style "полный путь к папке проекта"
```

И собирайте уже из `C:\TV-Cleaner-Style`.

## Тесты

```
gradlew.bat testDebugUnitTest
```

Сейчас 36 unit-тестов.

## Ограничения

- На физическом телевизоре на момент публикации не проверялось. Проверим на
  Xiaomi и Haier.
- 469 моделей с неполными данными остаются заблокированы.
- 6 значений fingerprint встречаются в нескольких записях базы. Такие ТВ
  блокируются как неоднозначные.

## Лицензия и атрибуция

Код проекта — MIT. Данные каталога и лаунчер — из CleanYourTV
(https://github.com/Gathin23/cleanyourtv), MIT, Copyright (c) 2026 Gathin.
Подробности в [NOTICE.md](NOTICE.md).

## Дисклеймер

Проект не связан с Google, Android, Xiaomi, Haier, TCL и другими брендами. Все
товарные знаки принадлежат их владельцам. Работа с телевизором — на свой риск.

## Другие документы

- [BUILD_AND_INSTALL_RU.md](BUILD_AND_INSTALL_RU.md) — сборка и установка.
- [TEST_REPORT.md](TEST_REPORT.md) — отчёт по тестам.
- [PROGRESS_RU.md](PROGRESS_RU.md) — журнал работы.
- [COMPATIBILITY_CATALOG_REPORT.md](COMPATIBILITY_CATALOG_REPORT.md) — разбор
  каталога совместимости.
- [START_HERE_TV_CLEANER_RU.md](START_HERE_TV_CLEANER_RU.md) — с чего начать.

<details>
<summary>English</summary>

# TV Cleaner & Style

Cleans up and re-dresses Android TV / Google TV over Wi-Fi, from your phone.
No root.

## What it does

- Connects to the TV over Wi-Fi through the built-in ADB. You enter the 6-digit
  code shown on the TV, and that is it.
- Checks the model and firmware against the CleanYourTV database. No exact
  match, no changes.
- Creates a restore point before touching anything.
- Disables extra preinstalled apps and installs a clean launcher with one of
  6 visual styles.

## Screenshots

<!-- screenshots -->

Screenshots will appear after testing on real TVs.

## How it works

1. On the TV, open Settings → System → Developer options and turn on
   "Wireless debugging".
2. Open the app on your phone. It finds the TV on the same Wi-Fi network by
   itself.
3. Enter the 6-digit pairing code from the TV screen.
4. Check the status: "confirmed by the CleanYourTV database". If it says
   anything else, the app stops.
5. Review the plan: which packages will be disabled and which launcher will be
   installed. Tap "Apply".

## Safety and reversibility

- A restore point is created before any change.
- Disabling uses only `pm disable-user --user 0`. Nothing is deleted: packages
  stay on the TV and can be brought back.
- The "Restore points" screen has "Restore everything from this point" and
  "Restore only the home screen". That is the "put it back" button.
- If the firmware does not match the database, the app refuses to work. Better
  that than breaking an unfamiliar TV.

## Styles

| Style | What it looks like |
|-------|--------------------|
| CleanYourTV Standard | The launcher's native look: black background, 4 columns, a dock with Netflix, Prime Video, YouTube and Hotstar. Restores the launcher's factory values. |
| Apple TV | Dark blue background, glass dock, soft glow under focus and a clock over the wallpaper. A calm premium look. |
| Anime Neon | Neon pink and teal light, icon-colored glow, a cinematic shelf in the dock. A bright night style. |
| Aurora Space | Deep space with a teal horizon, an outline instead of glass and slowly changing wallpapers. Cold futurism. |
| Minimal | A clean black screen, labels under icons, no glow and no animation. Maximum calm and readability. |
| Cinema Night | A cinematic shelf with the focused poster, a dim layer under it and a white focus frame. Made for evening watching. |

CleanYourTV Standard is not a new design. It brings back the launcher's stock
look.

## Model database

- 548 records in the catalog.
- 79 confirmed by an exact firmware match.
- 469 with incomplete data. They stay blocked until the data is enough.

The catalog updates from GitHub by itself at launch, and there is also a
"Check for updates on GitHub" button. It checks at most once every 24 hours and
verifies the downloaded file with SHA-256.

## Build

```
gradlew.bat assembleDebug
```

You need JDK 17 and Android SDK 35.

Important: build from a path without Cyrillic characters. Gradle tests stumble
over Russian letters in the path. If the project sits in a folder with a Russian
name, make a junction:

```
mklink /J C:\TV-Cleaner-Style "full path to the project folder"
```

Then build from `C:\TV-Cleaner-Style`.

## Tests

```
gradlew.bat testDebugUnitTest
```

Currently 36 unit tests.

## Limitations

- It has not been tested on a physical TV at the time of publication. We will
  test it on Xiaomi and Haier.
- 469 models with incomplete data remain blocked.
- 6 fingerprint values appear in more than one database record. Such TVs are
  blocked as ambiguous.

## License and attribution

The project code is MIT. The catalog data and the launcher come from
CleanYourTV (https://github.com/Gathin23/cleanyourtv), MIT, Copyright (c) 2026
Gathin. See [NOTICE.md](NOTICE.md) for details.

## Disclaimer

This project is not affiliated with Google, Android, Xiaomi, Haier, TCL, or any
other brand. All trademarks belong to their respective owners. Working with a
TV is at your own risk.

## Other documents

- [BUILD_AND_INSTALL_RU.md](BUILD_AND_INSTALL_RU.md) — build and install.
- [TEST_REPORT.md](TEST_REPORT.md) — test report.
- [PROGRESS_RU.md](PROGRESS_RU.md) — work log.
- [COMPATIBILITY_CATALOG_REPORT.md](COMPATIBILITY_CATALOG_REPORT.md) — catalog
  compatibility breakdown.
- [START_HERE_TV_CLEANER_RU.md](START_HERE_TV_CLEANER_RU.md) — where to start.

</details>
