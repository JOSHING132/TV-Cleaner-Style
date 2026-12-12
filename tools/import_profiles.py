#!/usr/bin/env python3
"""Импортёр каталога CleanYourTV -> app assets/profiles.json + themes.json.

Правила строгости (MASTER_TZ §4.5): статус FULL_SUPPORTED получает только профиль,
у которого в шапке debloat.txt есть ПОЛНЫЙ parseable fingerprint
BRAND/PRODUCT/DEVICE:RELEASE/BUILD_ID/INCREMENTAL:TYPE/TAGS и непустой список пакетов.
Всё остальное -> INCOMPLETE_PROFILE (блокируется приложением; fallback запрещён).
Никакие значения не выдумываются: поля берутся только из upstream-файлов выбранного commit.
"""
import hashlib, json, re, shutil, sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
SRC = ROOT / "upstream" / "cleanyourtv"
COMMIT = "1c3254d68d3f0e530de8d31e0076d179cd578ab9"
OUT = ROOT / "app" / "src" / "main" / "assets"
FP_RE = re.compile(r"Fingerprint\s+([A-Za-z0-9_.-]+)/([A-Za-z0-9_.-]+)/([A-Za-z0-9_.-]+):([0-9][A-Za-z0-9._-]*)/([A-Za-z0-9._-]+)/([A-Za-z0-9._-]+):(userdebug|user|eng)/([A-Za-z0-9._,-]+)", re.I)
PKG_RE = re.compile(r"^([a-z][a-z0-9_]*(?:\.[a-z0-9_]+)+)$")
SDK_RE = re.compile(r"SDK\s*(\d+)", re.I)
BUILD_RE = re.compile(r"build[:\s]+([A-Z]{3,}[0-9A-Z._-]{4,})")
# Защитный denylist (upstream AGENTS.md/PROMPT.md): такие пакеты никогда не отключаем.
# Ядро Android: upstream запрещает отключать всегда (AGENTS.md/PROMPT.md).
DENY_PREFIXES = ("com.android.providers.", "com.google.android.overlay.modules")
DENY_EXACT = {
    "android", "android.ext.services", "android.ext.shared",
    "com.android.systemui", "com.android.shell", "com.android.phone",
    "com.android.settings", "com.android.tv.settings",
    "com.android.permissioncontroller", "com.android.packageinstaller",
    "com.google.android.permissioncontroller",
}
DENY_ALLOWED_PROVIDERS = {
    "com.android.providers.calendar", "com.android.providers.contacts",
    "com.android.providers.userdictionary", "com.android.providers.blockednumber",
}

def sha256(p: Path) -> str:
    h = hashlib.sha256()
    h.update(p.read_bytes())
    return h.hexdigest()

def main() -> int:
    examples = SRC / "examples"
    themes_src = SRC / "themes"
    profiles = []
    review = incomplete = restricted_pkgs = 0
    for d in sorted(p for p in examples.iterdir() if p.is_dir()):
        debloat = (d / "debloat.txt").read_text(encoding="utf-8", errors="replace")
        tvj = json.loads((d / "tv.json").read_text(encoding="utf-8"))
        packages = [m.group(1) for line in debloat.splitlines()
                    for m in [PKG_RE.match(line.strip())] if m]
        deny_hits = [p for p in packages if (p.startswith(DENY_PREFIXES) and p not in DENY_ALLOWED_PROVIDERS) or p in DENY_EXACT]
        restricted_pkgs += len(deny_hits)
        sdk_m = SDK_RE.search(debloat[:4000])
        build_m = BUILD_RE.search(debloat[:4000])
        fp_m = FP_RE.search(debloat)
        fingerprint = None
        if fp_m:
            fingerprint = {
                "brand": fp_m.group(1), "product": fp_m.group(2), "device": fp_m.group(3),
                "release": fp_m.group(4), "buildId": fp_m.group(5),
                "incremental": fp_m.group(6), "buildType": fp_m.group(7),
                "tags": fp_m.group(8),
                "raw": "/".join([fp_m.group(1), fp_m.group(2), fp_m.group(3)]) + ":" +
                       fp_m.group(4) + "/" + fp_m.group(5) + "/" + fp_m.group(6) + ":" +
                       fp_m.group(7) + "/" + fp_m.group(8),
            }
        if fingerprint and packages:
            # ТЗ §18.7 + PROFILE_SCHEMA стартового кита: без real-TV проверки очистки
            # и лаунчера профиль НЕ может быть FULL_SUPPORTED. Точный fingerprint
            # сохранён для ручного подтверждения человеком на реальном ТВ.
            status, reason = "REVIEW_REQUIRED", ("Точный fingerprint разобран из upstream-шапки, но нет real-TV "
                "подтверждения очистки/лаунчера (ТЗ §18.7): FULL_SUPPORTED запрещён до ручной проверки.")
            review += 1
        else:
            status = "INCOMPLETE_PROFILE"
            reason = ("Нет parseable полного fingerprint в upstream (нельзя доказать точную прошивку)."
                      if not fingerprint else "Пустой список пакетов.")
            incomplete += 1
        profiles.append({
            "profileId": d.name,
            "sourcePath": f"examples/{d.name}/debloat.txt",
            "sourceCommit": COMMIT,
            "tvText": tvj.get("tv", ""),
            "brandText": tvj.get("brand", ""),
            "osText": tvj.get("os", ""),
            "notes": tvj.get("notes", ""),
            "hasReadme": (d / "README.md").exists(),
            "fingerprint": fingerprint,
            "androidSdkMentioned": int(sdk_m.group(1)) if sdk_m else None,
            "buildIdMentioned": build_m.group(1) if build_m else None,
            "packages": packages,
            "denylistHits": sorted(set(deny_hits)),
            "compatibilityStatus": status,
            "statusReason": reason,
        })
    themes = []
    assets_themes = OUT / "themes"
    if assets_themes.exists():
        shutil.rmtree(assets_themes)
    assets_themes.mkdir(parents=True, exist_ok=True)
    for t in sorted(p for p in themes_src.iterdir() if p.is_dir()):
        cfg_p = t / "config.json"
        if not cfg_p.exists():
            continue
        cfg = json.loads(cfg_p.read_text(encoding="utf-8"))
        dest = assets_themes / t.name
        dest.mkdir(parents=True, exist_ok=True)
        shutil.copyfile(cfg_p, dest / "config.json")
        has_wp = (t / "wallpaper.jpg").exists()
        if has_wp:
            shutil.copyfile(t / "wallpaper.jpg", dest / "wallpaper.jpg")
        themes.append({
            "id": t.name, "config": cfg, "hasWallpaper": has_wp,
            "hasScreenshot": (t / "screenshot.jpg").exists(),
        })
    OUT.mkdir(parents=True, exist_ok=True)
    profiles_doc = {"schemaVersion": 1, "sourceCommit": COMMIT,
                    "sourceRepo": "https://github.com/Gathin23/cleanyourtv",
                    "profiles": profiles}
    themes_doc = {"schemaVersion": 1, "sourceCommit": COMMIT, "themes": themes}
    (OUT / "profiles.json").write_text(json.dumps(profiles_doc, ensure_ascii=False, indent=1), encoding="utf-8")
    (OUT / "themes.json").write_text(json.dumps(themes_doc, ensure_ascii=False, indent=1), encoding="utf-8")
    brands = sorted({p["brandText"] for p in profiles})
    lines = [
        "# COMPATIBILITY_CATALOG_REPORT — каталог совместимости (сгенерировано импортером)",
        "",
        f"- Upstream commit: {COMMIT}",
        f"- profiles.json SHA-256: {sha256(OUT / 'profiles.json')}",
        f"- themes.json SHA-256: {sha256(OUT / 'themes.json')}",
        f"- Папок профилей импортировано: {len(profiles)}",
        f"- Брендов (tv.json brand): {len(brands)}",
        f"- FULL_SUPPORTED (подтверждены на реальном ТВ человеком): 0",
        f"- REVIEW_REQUIRED (точный fingerprint разобран, ждут проверки): {review}",
        f"- INCOMPLETE_PROFILE (заблокированы приложением): {incomplete}",
        f"- Пакетов всего в планах: {sum(len(p['packages']) for p in profiles)}",
        f"- Попаданий в denylist (движок обязан отказать по этим пакетам): {restricted_pkgs}",
        f"- Тем импортировано: {len(themes)} (с wallpaper: {sum(1 for t in themes if t['hasWallpaper'])})",
        "",
        "Правило: FULL_SUPPORTED только при точном совпадении fingerprint/build/device/product/sdk с ТВ И подтверждённых cleanup/launcher проверках (reviewer + reviewEvidence).",
        "INCOMPLETE_PROFILE не даёт никаких прав на изменения (ТЗ §4.8). Fallback по бренду отсутствует.",
        "",
        "## REVIEW_REQUIRED профили (точный fingerprint; FULL_SUPPORTED = 0 до real-TV проверки)",
    ]
    lines += [f"- {p['profileId']} — {p['fingerprint']['raw']} ({len(p['packages'])} пакетов)" for p in profiles if p["compatibilityStatus"] == "REVIEW_REQUIRED"]
    (ROOT / "COMPATIBILITY_CATALOG_REPORT.md").write_text("\n".join(lines) + "\n", encoding="utf-8")
    print(f"profiles={len(profiles)} FULL=0 REVIEW={review} INCOMPLETE={incomplete} themes={len(themes)} denyhits={restricted_pkgs}")
    return 0

if __name__ == "__main__":
    sys.exit(main())
