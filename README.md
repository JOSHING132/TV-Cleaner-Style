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

1. Connect the phone and TV to the same local network. Enable Network debugging on the TV and confirm the access request on the TV if prompted. The app interface is in Russian.
2. Let the app check the TV's firmware fingerprint. On supported firmware, review the plan before applying changes. Firmware without a supported match stays in read-only mode.
3. Use the supported launcher and style options to customize your TV. Cleanup disables packages for the primary Android user while keeping their APKs installed.
4. To undo a change, open **Точки восстановления** (Restore points) and select the saved point for that TV and firmware.

The app checks GitHub for catalog updates and verifies the download against the published manifest. It can use the saved or bundled catalog offline.

### Beta compatibility

Use legacy network ADB only on a trusted local network. TVs that only offer six-digit Wireless debugging pairing cannot connect in this beta. For a supported 2014 Samsung H or HU series, open **Samsung Smart TV** and enter the model code for offline, step-by-step maintenance with the TV remote.

The bundled TvHome now uses the project release signing key. Android may reject updates over an existing TvHome installation signed with another key. The app leaves that installation in place.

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

1. Подключите телефон и телевизор к одной локальной сети. Включите «Отладку по сети» на ТВ и подтвердите запрос доступа на телевизоре, если он появится.
2. Дождитесь проверки точного идентификатора прошивки. На поддерживаемой прошивке просмотрите план перед применением. Для неподдерживаемой прошивки доступен режим чтения.
3. Выберите доступный лаунчер и стиль. Очистка отключает пакеты для основного пользователя Android, сохраняя установленные APK.
4. Чтобы отменить изменения, откройте **Точки восстановления** и выберите сохранённую точку для этого ТВ и прошивки.

Приложение проверяет обновления каталога на GitHub и сверяет скачанный файл с опубликованным манифестом. Без интернета доступна сохранённая или встроенная база.

### Совместимость беты

Обычный сетевой ADB используйте только в доверенной локальной сети. Телевизоры, где отладка доступна только по шестизначному коду, к этой бете не подключаются. Для поддерживаемых Samsung серий H и HU 2014 года откройте **Samsung Smart TV** и введите код модели. Инструкции по обслуживанию пультом работают офлайн.

Встроенный TvHome подписан релизным ключом проекта. Android может отклонить обновление TvHome, подписанного другим ключом. В таком случае установленный лаунчер остаётся на ТВ.

### Сборка и тесты

Нужны JDK 17 и Android SDK 35. На Windows используйте путь к проекту без кириллицы, если Gradle не может загрузить классы тестов.

```powershell
.\gradlew.bat testDebugUnitTest assembleDebug
```

На macOS и Linux запустите те же задачи через **./gradlew**. Тестовый APK появится в папке **app/build/outputs/apk/debug/**.

Проект распространяется по [лицензии MIT](LICENSE). Каталог и лаунчер используют [CleanYourTV](https://github.com/Gathin23/cleanyourtv). Подробности в [уведомлениях о сторонних компонентах](NOTICE.md).
