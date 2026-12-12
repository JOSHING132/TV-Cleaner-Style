# PROGRESS_RU — статус фаз TV Cleaner & Style (12 фаз, §21 ТЗ)

Обновлено 2026-12-12. Фазы 0–11 из MASTER_TZ. Real-TV валидация агентом не выполнялась (нет ТВ).

| Фаза | Содержание | Статус |
|---|---|---|
| 0 | Инвентаризация окружения | ✅ JDK 17, Android SDK 35, adb установлены |
| 1 | Аудит двух upstream-репозиториев | ✅ AUDIT_REPORT_RU.md, upstream.lock (один снапшот) |
| 2 | ADB-прототип (dadb) | ✅ код: connect/getprop/pm/install/push/pull; ⏳ на ТВ не проверялся; pairing нет |
| 3 | Импорт профилей и тем | ✅ 548 профилей, 35 тем; импортёр fail-closed |
| 4 | Compatibility gate | ✅ движок + 11 юнит-тестов PASS; каталог: 0 FULL / 19 REVIEW_REQUIRED / 529 INCOMPLETE |
| 5 | Read-only анализ + экран плана | ✅ код (NSD, идентичность, unsupported экран §4.7, выбор пакетов) |
| 6 | Backup/restore + cleanup | ✅ код (restore point, pm disable-user, порядок launcher→HOME→guarded, rollback); ⏳ на ТВ не проверялся |
| 7 | Сборка и установка launcher | ✅ TvHome release собран (610 КБ) и встроен; установка на ТВ ⏳ |
| 8 | Готовые темы | ✅ 35 тем встроены, apply/reset код; ⏳ push на ТВ не проверялся |
| 9 | Конструктор плиток | 🟡 редактор+layout.json есть; чтение layout лаунчером не сделано |
| 10 | Полное тестирование | 🟡 unit+сборки PASS; real-TV проверки отсутствуют (TEST_REPORT.md) |
| 11 | Релиз | 🟡 APK собран (release unsigned, debug устанавливаемый), README/BUILD docs готовы; подпись/публикация — за владельцем |

Git: c4b2680 (приложение), db6d537 (REVIEW_REQUIRED строгость), d36a7a0 (launcher asset).