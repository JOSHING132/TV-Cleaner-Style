#!/usr/bin/env python3
"""Импортёр каталога CleanYourTV -> app assets/profiles.json + themes.json.

Правила строгости (MASTER_TZ §4.5): статус DB_CONFIRMED получает только профиль,
у которого в шапке debloat.txt есть ПОЛНЫЙ parseable fingerprint
BRAND/PRODUCT/DEVICE:RELEASE/BUILD_ID/INCREMENTAL:TYPE/TAGS и непустой список пакетов —
такая запись в базе CleanYourTV и есть подтверждение совместимости.
Всё остальное -> INCOMPLETE_PROFILE (блокируется приложением; fallback запрещён).
Никакие значения не выдумываются: поля берутся только из upstream-файлов выбранного commit.
"""
import hashlib, json, re, shutil, sys
from datetime import datetime, timezone
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
SRC = ROOT / "upstream" / "cleanyourtv"
# Commit берётся из upstream/.commit (его пишет tools/fetch_upstream.py), иначе — исходный.
COMMIT_FILE = ROOT / "upstream" / ".commit"
FALLBACK_COMMIT = "1c3254d68d3f0e530de8d31e0076d179cd578ab9"
COMMIT = (COMMIT_FILE.read_text(encoding="utf-8").strip() if COMMIT_FILE.is_file() else "") or FALLBACK_COMMIT
OUT = ROOT / "app" / "src" / "main" / "assets"
FP_RE = re.compile(r"Fingerprint(?:\s*:\s*|\s+)([A-Za-z0-9_.-]+)/([A-Za-z0-9_.-]+)/([A-Za-z0-9_.-]+):([0-9][A-Za-z0-9._-]*)/([A-Za-z0-9._-]+)/([A-Za-z0-9._-]+):(userdebug|user|eng)/([A-Za-z0-9._,-]+)", re.I)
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

README_LIMIT = 1400

def clean_readme(text: str, limit: int = README_LIMIT) -> str:
    """README.md -> плоский текст без markdown-разметки (обрезан по границе слова)."""
    text = re.sub(r"```.*?```", "", text, flags=re.S)
    lines = []
    for line in text.splitlines():
        s = line.strip()
        if s.startswith("#"):
            continue
        s = s.replace("|", " ")
        s = re.sub(r"\[([^\]]*)\]\([^)]*\)", r"\1", s)
        s = s.replace("**", "").replace("*", "").replace("`", "")
        s = re.sub(r"[ \t]+", " ", s).strip()
        if s:
            lines.append(s)
    flat = re.sub(r"\n{2,}", "\n", "\n".join(lines)).strip()
    if len(flat) <= limit:
        return flat
    cut = flat[:limit]
    space = cut.rfind(" ")
    if space > limit // 2:
        cut = cut[:space]
    return cut.rstrip()

def read_theme_config(path: Path):
    """examples/<id>/config.json -> dict или None, если файла нет / не парсится."""
    if not path.is_file():
        return None
    try:
        cfg = json.loads(path.read_text(encoding="utf-8"))
    except (ValueError, OSError):
        return None
    return cfg if isinstance(cfg, dict) else None

def main() -> int:
    examples = SRC / "examples"
    themes_src = SRC / "themes"
    profiles = []
    db_confirmed = review = incomplete = restricted_pkgs = 0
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
            # Запись в базе CleanYourTV с точным fingerprint и непустым списком пакетов
            # И ЕСТЬ подтверждение совместимости: инструкция «что и как делать»
            # прилагается к профилю (readmeExcerpt/themeConfig).
            status, reason = "DB_CONFIRMED", ("Модель и прошивка точно совпадают с записью в базе CleanYourTV "
                f"(examples/{d.name}). Подтверждение взято из базы; очистка разрешена.")
            db_confirmed += 1
        else:
            status = "INCOMPLETE_PROFILE"
            reason = ("Нет parseable полного fingerprint в upstream (нельзя доказать точную прошивку)."
                      if not fingerprint else "Пустой список пакетов.")
            incomplete += 1
        theme_config = read_theme_config(d / "config.json")
        profiles.append({
            "profileId": d.name,
            "sourcePath": f"examples/{d.name}/debloat.txt",
            "sourceCommit": COMMIT,
            "tvText": tvj.get("tv", ""),
            "brandText": tvj.get("brand", ""),
            "osText": tvj.get("os", ""),
            "notes": tvj.get("notes", ""),
            "hasReadme": (d / "README.md").exists(),
            "readmeExcerpt": clean_readme((d / "README.md").read_text(encoding="utf-8", errors="replace"))
                             if (d / "README.md").is_file() else "",
            "themeConfig": theme_config,
            "fingerprint": fingerprint,
            "androidSdkMentioned": int(sdk_m.group(1)) if sdk_m else None,
            "buildIdMentioned": build_m.group(1) if build_m else None,
            "packages": packages,
            "denylistHits": sorted(set(deny_hits)),
            "compatibilityStatus": status,
            "statusReason": reason,
        })
        if theme_config is None:
            profiles[-1].pop("themeConfig", None)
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
    # Манифест каталога: его читает приложение, чтобы понять, что данные свежие.
    # Хеш считается по байтам, реально записанным на диск, а не по пересобранной строке.
    profiles_path = OUT / "profiles.json"
    now = datetime.now(timezone.utc)
    manifest = {
        "schemaVersion": 1,
        "catalogVersion": now.strftime("%Y-%m-%d"),
        "sourceCommit": COMMIT,
        "sourceRepo": "https://github.com/Gathin23/cleanyourtv",
        "profilesSha256": sha256(profiles_path),
        "profilesBytes": profiles_path.stat().st_size,
        "profilesCount": len(profiles),
        "dbConfirmedCount": db_confirmed,
        "generatedAt": now.strftime("%Y-%m-%dT%H:%M:%SZ"),
    }
    manifest_path = ROOT / "catalog" / "manifest.json"
    manifest_path.parent.mkdir(parents=True, exist_ok=True)
    manifest_path.write_text(json.dumps(manifest, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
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
        f"- DB_CONFIRMED (запись в базе CleanYourTV с точным fingerprint и пакетами): {db_confirmed}",
        f"- REVIEW_REQUIRED (ждут ручной проверки): {review}",
        f"- INCOMPLETE_PROFILE (заблокированы приложением): {incomplete}",
        f"- Пакетов всего в планах: {sum(len(p['packages']) for p in profiles)}",
        f"- Попаданий в denylist (движок обязан отказать по этим пакетам): {restricted_pkgs}",
        f"- Тем импортировано: {len(themes)} (с wallpaper: {sum(1 for t in themes if t['hasWallpaper'])})",
        "",
        "Правило: подтверждение совместимости — запись в базе CleanYourTV с точным fingerprint "
        "(brand/product/device/release/buildId/incremental/type/tags) и непустым списком пакетов.",
        "DB_CONFIRMED — такая запись найдена; инструкция «что и как делать» берётся из README записи (readmeExcerpt).",
        "INCOMPLETE_PROFILE не даёт никаких прав на изменения (ТЗ §4.8). Fallback по бренду отсутствует.",
        "",
        f"## DB_CONFIRMED профили (точный fingerprint из базы CleanYourTV, {db_confirmed} шт.)",
    ]
    lines += [f"- {p['profileId']} — {p['fingerprint']['raw']} — {len(p['packages'])} пакетов"
              for p in profiles if p["compatibilityStatus"] == "DB_CONFIRMED"]
    (ROOT / "COMPATIBILITY_CATALOG_REPORT.md").write_text("\n".join(lines) + "\n", encoding="utf-8")
    print(f"profiles={len(profiles)} FULL=0 DB_CONFIRMED={db_confirmed} REVIEW={review} "
          f"INCOMPLETE={incomplete} themes={len(themes)} denyhits={restricted_pkgs} "
          f"manifest={manifest_path.relative_to(ROOT).as_posix()} "
          f"profiles_sha256={manifest['profilesSha256']}")
    return 0

if __name__ == "__main__":
    sys.exit(main())
