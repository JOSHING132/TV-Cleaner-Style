# TV Cleaner & Style

> [!CAUTION]
> **USE AT YOUR OWN RISK · ИСПОЛЬЗУЙТЕ НА СВОЙ СТРАХ И РИСК**
>
> **EN.** This software is provided as is, without warranty. To the extent permitted by applicable law, the author and maintainers accept no liability for device damage, data loss, loss of functionality, or other consequences of use.
>
> **RU.** Приложение предоставляется «как есть», без гарантий. В пределах, допускаемых применимым законом, автор и сопровождающие проекта не несут ответственности за повреждение устройства, потерю данных, сбои функций и другие последствия использования.

[English](#english) · [Русский](#русский) · [GitHub Releases](https://github.com/JOSHING132/TV-Cleaner-Style/releases)

## English

TV Cleaner & Style is an Android app for managing and customizing Android TV and Google TV over your local Wi-Fi network. It uses Android Debug Bridge (ADB) and requires no root access.

### Get started

1. Connect the phone and TV to the same local network. Enable wireless debugging on the TV and follow the pairing prompts in the app. The app interface is in Russian.
2. Let the app check the TV's firmware fingerprint. On supported firmware, review the plan before applying changes. Firmware without a supported match stays in read-only mode.
3. Use the supported launcher and style options to customize your TV. Cleanup disables packages for the primary Android user while keeping their APKs installed.
4. To undo a change, open **Точки восстановления** (Restore points) and select the saved point for that TV and firmware.

The app checks GitHub for catalog updates and verifies the download against the published manifest. It can use the saved or bundled catalog offline.

### Build and test

Install JDK 17 and Android SDK 35. On Windows, use a project path without Cyrillic characters if Gradle cannot load the test classes.

```powershell
.\gradlew.bat testDebugUnitTest assembleDebug
```

On macOS and Linux, use the same tasks with the Gradle wrapper **./gradlew**. The debug APK is generated under **app/build/outputs/apk/debug/**.

The project is licensed under [MIT](LICENSE). The catalog and launcher use [CleanYourTV](https://github.com/Gathin23/cleanyourtv). See [third-party notices](NOTICE.md).

## Русский

TV Cleaner & Style — Android-приложение для обслуживания и оформления Android TV и Google TV по домашней сети Wi-Fi. Оно подключается через Android Debug Bridge (ADB) и работает без root.

### Как начать

1. Подключите телефон и телевизор к одной локальной сети. Включите беспроводную отладку на ТВ и пройдите сопряжение по подсказкам приложения.
2. Дождитесь проверки точного идентификатора прошивки. На поддерживаемой прошивке просмотрите план перед применением. Для неподдерживаемой прошивки доступен режим чтения.
3. Выберите доступный лаунчер и стиль. Очистка отключает пакеты для основного пользователя Android, сохраняя установленные APK.
4. Чтобы отменить изменения, откройте **Точки восстановления** и выберите сохранённую точку для этого ТВ и прошивки.

Приложение проверяет обновления каталога на GitHub и сверяет скачанный файл с опубликованным манифестом. Без интернета доступна сохранённая или встроенная база.

### Сборка и тесты

Нужны JDK 17 и Android SDK 35. На Windows используйте путь к проекту без кириллицы, если Gradle не может загрузить классы тестов.

```powershell
.\gradlew.bat testDebugUnitTest assembleDebug
```

На macOS и Linux запустите те же задачи через **./gradlew**. Тестовый APK появится в папке **app/build/outputs/apk/debug/**.

Проект распространяется по [лицензии MIT](LICENSE). Каталог и лаунчер используют [CleanYourTV](https://github.com/Gathin23/cleanyourtv). Подробности в [уведомлениях о сторонних компонентах](NOTICE.md).
