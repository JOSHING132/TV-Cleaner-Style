# Схема профиля полной совместимости

`approved_profiles.json` — единственный источник правды, позволяющий открыть функции. Importer upstream никогда не пишет в этот файл. Он создаёт отдельную очередь `REVIEW_REQUIRED`.

Минимальный пример структуры (демо-значения вымышлены и НЕ должны попадать в production):

```json
{
  "schemaVersion": 1,
  "profiles": [
    {
      "id": "reviewed-brand-model-build-id",
      "manufacturer": "Manufacturer exactly as observed",
      "model": "Exact model value",
      "device": "Exact ro.product.device value",
      "product": "Exact ro.product.name value",
      "hardware": "Exact ro.hardware value",
      "androidReleases": ["12"],
      "minSdk": 31,
      "maxSdk": 31,
      "allowedBuildFingerprints": ["full exact ro.build.fingerprint"],
      "allowedBuildDisplayIds": ["exact display id if explicitly tested"],
      "cleanupVerified": true,
      "launcherVerified": true,
      "cleanupPackages": ["com.vendor.reviewed.package"],
      "keepPackages": ["com.vendor.keep.package"],
      "sourceRepository": "https://github.com/Gathin23/cleanyourtv",
      "sourceCommit": "40-character git SHA",
      "sourcePath": "examples/exact-device-folder",
      "reviewer": "reviewer or test report id",
      "reviewEvidence": "link or immutable local report with actual TV/firmware and checks"
    }
  ]
}
```

## Правила

- Не использовать wildcard, regex или диапазон вместо точного build allowlist.
- Если указаны одновременно `allowedBuildFingerprints` и `allowedBuildDisplayIds`, оба значения должны совпасть.
- `manufacturer` и `model` обязательны. `device`, `product`, `hardware`, если заполнены, также должны точно совпасть.
- `cleanupPackages` должны быть только из активных строк точного upstream `debloat.txt`, после review.
- `keepPackages` имеют приоритет над cleanup list.
- `cleanupVerified` означает, что список проверен и операции очистки разрешены.
- `launcherVerified` означает, что отдельно проверены APK install, Home handover, boot, remote navigation и аварийный откат на этой точной конфигурации.
- Reviewer и evidence обязательны. Комментарий из `tv.json` сам по себе не является тестовым доказательством.
- Если точный Build fingerprint неизвестен — `REVIEW_REQUIRED`; не допускать только по модели и версии Android.
- В production нельзя использовать примерный профиль выше.
