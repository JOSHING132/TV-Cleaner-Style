# Состояние каркаса на момент упаковки

| Компонент | Состояние |
|---|---|
| Android Gradle project | Создан, не собран в этом окружении |
| Compose UI | Базовые экраны подключение / обзор / очистка / темы / редактор / restore placeholders |
| Compatibility evaluator | Реализован, fail-closed |
| Approved profile asset | Создан пустым по умолчанию |
| Safe operation planner | Реализован для preview disable-only |
| ADB production transport | НЕ интегрирован; default gateway всегда отказывает |
| Wireless debugging pairing | Нужно интегрировать из upstream app |
| Automatic device discovery | Нужно интегрировать из upstream app |
| Real package execution / backup / restore | Нужно интегрировать и протестировать |
| Launcher install / Home guard | Нужно интегрировать из upstream app |
| Theme editor model / validation / local save | Частично реализовано |
| Theme push to TV | Нужно интегрировать после проверки launcher schema |
| Import upstream models and themes | Скрипт создан; upstream checkout required |
| Unit tests for core logic | Созданы, but not run through Gradle in this environment |
| Real TV testing | Не выполнялось |

## Проверки, выполненные при создании ZIP

- `python3 -m py_compile` для importer и validator — успешно.
- Pure Kotlin core compilation via `kotlinc` — успешно.
- Full Android/Compose build — не выполнялся: в среде нет установленного Gradle/Android SDK и сетевой доступ к Maven не предоставлен.
- ADB with a physical TV — не выполнялся.
