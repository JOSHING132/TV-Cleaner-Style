# План реализации и контрольные точки

## Gate 0 — исходная база
- Проверить доступность JDK/Android SDK.
- Clone обоих репозиториев, включая submodules.
- Зафиксировать SHA и лицензии.
- Запустить upstream `check` / `assembleDebug`.
- Если baseline не собирается, сначала отделить upstream issue от локального окружения.

**Условие перехода:** есть зафиксированный baseline build/test report.

## Gate 1 — профиль и каталог
- Импортировать `examples/*` и `themes/*`.
- Сохранить source path/commit/hash.
- Сформировать review queue.
- Схема approved profile должна иметь `FULL_SUPPORTED` только по explicit approval.
- По умолчанию никаких approved profiles.

**Условие перехода:** unknown и review-required TV всегда blocked; unit tests проходят.

## Gate 2 — ADB и discovery
- Использовать существующие ADB modules upstream.
- Убедиться, что connect, pairing, mDNS, TLS connect port, persistence, reconnect и disconnect работают.
- Спрятать mutating APIs за strict gate.

**Условие перехода:** fake-adbd tests проходят, неверная авторизация отвергается, нет утечки ключей.

## Gate 3 — read-only identity/probe
- Собрать manufacturer/model/device/product/hardware/Android/API/build fingerprint.
- Не выполнять mutating shell-команды.
- Показать точную причину совместимости/отказа.

**Условие перехода:** неправильная прошивка не может достичь preview/mutate.

## Gate 4 — preview / planning
- Получить текущий package list и package states.
- Сопоставить строго с approved profile.
- Показать выключаемые и сохраняемые пакеты.
- Проверить запрет uninstall и shell injection.

**Условие перехода:** preview exactly equals generated command plan.

## Gate 5 — backup / safe execution / restore
- Backup до первой команды.
- Мелкие batch операции и read-back.
- Прерывание при потере связи/неожиданном ответе.
- Restore idempotent.

**Условие перехода:** fake-adbd fault tests and one controlled real TV run.

## Gate 6 — launcher / Home handover
- Build/push/install original launcher.
- Home guard/watchdog.
- Проверить возврат stock Home и ADB.

**Условие перехода:** физический TV подтвердил запуск Home после reboot и возврат из аварийного сценария.

## Gate 7 — themes / editor
- Импортировать upstream themes и attribution.
- Реализовать реальные config keys из launcher.
- Добавить custom tile layout только на supported features.
- Сохранять, экспортировать локально, применять и сбрасывать.

**Условие перехода:** валидный custom theme реально применён; navigation remote работает.

## Gate 8 — качество и релиз
- Полный regression suite.
- Lint/static checks/dependency scan.
- Smoke test Android phone.
- Memory/perf/ANR check.
- Release APK и хэш.
- Release notes + known limitations.

**Условие завершения:** сборка и автоматические проверки прошли; физические TV tests имеют явный статус и доказательства.
