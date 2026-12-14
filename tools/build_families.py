#!/usr/bin/env python3
"""Сборка данных о семействах ТВ -> app assets/families.json + universal_safe.json.

Ревизия после аудита безопасности (вердикт REJECT). Главное отличие от прежней версии:
частота пакета в корпусе НЕ является сигналом безопасности. Корпус `examples/` — это уже
вывод защищённой процедуры апстрима: топ-частотные записи (com.mitv.tvhome.atv,
com.google.android.tungsten.setupwraith, com.google.android.apps.tv.launcherx) — ровно те
пакеты, которые апстрим отключает ПОСЛЕ охраны Home. Поэтому:

  * universal_safe.json — ЯВНЫЙ allowlist, собранный вручную. Частота только ранжирует
    записи внутри него (поле evidence), но не создаёт список.
  * Блок-листа ключевых слов больше нет: он не ловил com.haier.hkcfac, com.mediatek.autopair,
    com.haier.bt_pair_tips, com.google.android.tv.googletvremotepairer, com.telink.lt и др.
  * Семейство (families.json) даёт только точный предикат brand+product+device+release и
    набор `guarded` (лаунчеры и их контент) — ничего не отмечается по умолчанию.
  * В JSON нет wildcard/шаблонов: данные компилируются в regex, `*` и `.` станут метасимволами.

Корпус считается по основному debloat.txt каждой папки (варианты debloat-*.txt — альтернативные
списки той же папки, в корпус не входят). Комментарии после `#` отрезаются: в базе строка списка
часто выглядит как `com.tcl.channelplus   # TCL Live FAST channels`.

Источник — только upstream/cleanyourtv выбранного commit. Ничего не выдумывается.
"""
import hashlib, json, re, sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
SRC = ROOT / "upstream" / "cleanyourtv"
COMMIT_FILE = ROOT / "upstream" / ".commit"
FALLBACK_COMMIT = "1c3254d68d3f0e530de8d31e0076d179cd578ab9"
COMMIT = (COMMIT_FILE.read_text(encoding="utf-8").strip() if COMMIT_FILE.is_file() else "") or FALLBACK_COMMIT
OUT = ROOT / "app" / "src" / "main" / "assets"

# Корпус, по которому считались цифры аудита. Это сторожевой assert, а не источник данных:
# при смене upstream commit его надо обновить осознанно вместе с пересмотром allowlist.
EXPECTED_CORPUS_DIRS = 548
EXPECTED_CORPUS_PACKAGES = 1932

# Защитный regex — дословно из upstream tools/disable.sh L108. Менять нельзя.
CORE_RE = (r"^(android|android\.ext\.(services|shared)|com\.(google\.)?android\.sdksandbox|"
           r"com\.android\.location\.fused|com\.android\.systemui|com\.android\.shell|com\.android\.phone|"
           r"com\.android\.settings|com\.android\.tv\.settings|"
           r"com\.(google\.)?android\.(permissioncontroller|packageinstaller|ext\.services|ext\.shared|modulemetadata)|"
           r"com\.google\.android\.overlay\.modules.*|com\.android\.providers\..*|com\.cltv\.mal|"
           r"com\.mediatek\.(tis|tv\.service|tv\.agent))$")
# Единственное исключение из CORE_RE — дословно из disable.sh L109.
CORE_OK = r"^com\.android\.providers\.(calendar|contacts|userdictionary|blockednumber)$"

# Лаунчеры, известные апстриму как штатный Home (disable.sh L154).
KNOWN_LAUNCHERS = [
    "com.google.android.tvlauncher", "com.google.android.apps.tv.launcherx",
    "com.google.android.leanbacklauncher", "com.mitv.tvhome", "com.droidlogic.mboxlauncher",
]

# ЯВНЫЙ allowlist универсального уровня (SAFE_GENERIC). Только Google/AOSP-пакеты, отключаемые
# на любом Android TV без потери функций: обратная связь, телеметрия, печать, резервные копии,
# календарь-синк, скринсейвер по умолчанию. Ни одного вендорского пакета, ни одного претендента
# на HOME, ни одного медиа/голос/cast/OTA-пакета. Собрано вручную по аудиту.
UNIVERSAL_AUTO_SAFE = [
    "com.google.android.feedback",
    "com.android.printspooler",
    "com.google.android.syncadapters.calendar",
    "com.android.tv.feedbackconsent",
    "com.google.android.tv.bugreportsender",
    "com.android.health.connect.backuprestore",
    "com.android.wallpaperbackup",
    "com.android.providers.calendar",
    "com.android.backupconfirm",
    "com.android.sharedstoragebackup",
    "com.android.dreams.basic",
]
# Перенесены из autoSafe в ask по аудиту: заметны пользователю (рекомендации, экран здоровья,
# просмотрщик HTML). Отключаются только с явного согласия.
UNIVERSAL_ASK_FIRST = [
    "com.google.android.tvrecommendations",
    "com.android.healthconnect.controller",
    "com.android.htmlviewer",
]
# Явный блок-лист сверх CORE_RE (аудит: претенденты на HOME, прошивка, пульт/паринг, CVTE,
# MediaTek-мидлварь, установщик пакетов). Точные имена, без шаблонов.
NEVER_LIST = [
    "com.google.android.tvlauncher",
    "com.google.android.apps.tv.launcherx",
    "com.google.android.leanbacklauncher",
    "com.mitv.tvhome",
    "com.droidlogic.mboxlauncher",
    "com.google.android.tungsten.setupwraith",
    "com.android.tv.settings",
    "com.android.settings",
    "com.android.provision",
    "com.cvte.tv.hkcfac",
    "mediatek.factorymenu.ui",
    "com.mediatek.autopair",
    "com.haier.bt_pair_tips",
    "com.google.android.tv.googletvremotepairer",
    "com.telink.lt",
    "com.mediatek.extservice",
    "com.haier.appmanager.dispatcher",
    "com.mediatek.tv.oneworld.wizardkt",
    "com.cltv.mal",
    "com.mediatek.tis",
    "com.mediatek.tv.service",
    "com.mediatek.tv.agent",
]
# Лаунчеры и их контент: уходят в guarded-фазу семьи, никогда не отмечаются по умолчанию.
GUARDED_PACKAGES = [
    "com.google.android.tvlauncher",
    "com.google.android.apps.tv.launcherx",
    "com.google.android.leanbacklauncher",
    "com.mitv.tvhome",
    "com.mitv.tvhome.atv",
    "com.mitv.tvhome.michannel",
    "com.mitv.tvhome.mitvplus",
    "com.mitv.tvhome.oemtab",
    "com.droidlogic.mboxlauncher",
    "com.haier.launcher.haiermatrix",
    "com.mediatek.android.leanbacklauncher.partnercustomizer",
    "com.mediatek.tv.launcher.partner",
]
# Подстроки, которых не должно быть ни в одной записи autoSafe (assert в конце).
FORBIDDEN_SUBSTRINGS = ("factory", "test", "setupwraith", "gms", "gsf", "vending", "tvinput")

MIN_EXAMPLES = 5          # порог: пакет должен встречаться в >=5 разных папках этой семьи
MIN_FAMILY_SIGNATURE = 2  # <2 общих пакетов = у семьи нет общего ядра: evidence "low", autoSafe пуст
MIN_UNIVERSAL_EXAMPLES = 15   # самая редкая запись allowlist должна иметь >=15 примеров

# id семьи. Xiaomi и Amazon сохраняют прежние имена, остальные — slug точного бренда.
FAMILY_IDS = {"Xiaomi": "xiaomi-mitv", "Amazon Fire TV": "amazon-firetv"}

PKG_RE = re.compile(r"^([A-Za-z_][A-Za-z0-9_]*(?:\.[A-Za-z0-9_]+)+)$")
FP_RE = re.compile(
    r"Fingerprint[ \t]*:?[ \t]*(?:\r?\n[ \t]*#?[ \t]*)?"
    r"([A-Za-z0-9_.-]+)/([A-Za-z0-9_.-]+)/([A-Za-z0-9_.-]+):(\d{1,2})", re.I)
RELEASE_RE = re.compile(r"(?:Android(?:\s*TV)?|Google\s*TV|Fire\s*OS)\s*(\d{1,2})", re.I)


def slug(text):
    return re.sub(r"[^a-z0-9]+", "-", text.lower()).strip("-")


def read_packages(path):
    """Пакеты из debloat.txt: комментарий после '#' отрезается, мусорные строки отбрасываются."""
    pkgs = set()
    for line in path.read_text(encoding="utf-8", errors="replace").splitlines():
        s = line.split("#", 1)[0].strip()
        if not s:
            continue
        m = PKG_RE.match(s)
        if m:
            pkgs.add(m.group(1))
    return pkgs


def parse_fingerprint(text):
    """Fingerprint BRAND/PRODUCT/DEVICE:RELEASE -> dict или None."""
    m = FP_RE.search(text)
    if not m:
        return None
    return {"brand": m.group(1), "product": m.group(2), "device": m.group(3),
            "release": int(m.group(4))}


def collect():
    """Одна запись на папку примера: бренд, fingerprint, releases, пакеты."""
    examples = SRC / "examples"
    records = []
    for d in sorted(p for p in examples.iterdir() if p.is_dir()):
        debloat = d / "debloat.txt"
        if not debloat.is_file():
            continue
        tvj = json.loads((d / "tv.json").read_text(encoding="utf-8"))
        text = debloat.read_text(encoding="utf-8", errors="replace")
        fp = parse_fingerprint(text)
        releases = {int(n) for n in RELEASE_RE.findall(f"{tvj.get('os', '')} {tvj.get('tv', '')}")}
        releases = {n for n in releases if 4 <= n <= 16}
        if fp:
            releases.add(fp["release"])
        records.append({
            "dir": d.name,
            "brand": (tvj.get("brand") or "").strip() or (fp["brand"] if fp else d.name.split("-")[0]),
            "fingerprint": fp,
            "releases": sorted(releases),
            "packages": read_packages(debloat),
        })
    return records


def corpus_sha256(records):
    """Стабильный отпечаток корпуса: папки + отсортированные пакеты каждой папки."""
    h = hashlib.sha256()
    for r in records:
        h.update(r["dir"].encode("utf-8"))
        h.update(b"\n")
        for p in sorted(r["packages"]):
            h.update(p.encode("utf-8"))
            h.update(b"\n")
    return h.hexdigest()


def build_universal(records):
    """universal_safe.json: ручной allowlist + честный подсчёт доказательств под него."""
    per_pkg = {p: {"dirs": 0, "brands": set()} for p in UNIVERSAL_AUTO_SAFE + UNIVERSAL_ASK_FIRST}
    for r in records:
        for p in r["packages"]:
            if p in per_pkg:
                per_pkg[p]["dirs"] += 1
                per_pkg[p]["brands"].add(r["brand"])
    return {
        "schemaVersion": 1,
        "generatedFrom": COMMIT,
        "corpusDirs": len(records),
        "corpusPackages": len({p for r in records for p in r["packages"]}),
        "corpusSha256": corpus_sha256(records),
        "minExamples": MIN_UNIVERSAL_EXAMPLES,
        "autoSafe": sorted(UNIVERSAL_AUTO_SAFE),
        "askFirst": sorted(UNIVERSAL_ASK_FIRST),
        "evidence": {p: per_pkg[p]["dirs"] for p in sorted(per_pkg)},
        "evidenceBrands": {p: len(per_pkg[p]["brands"]) for p in sorted(per_pkg)},
        "neverRegex": [CORE_RE],
        "coreOkRegex": CORE_OK,
        "knownLaunchers": KNOWN_LAUNCHERS,
        "neverList": sorted(NEVER_LIST),
        "notes": ("Явный allowlist SAFE_GENERIC, собранный вручную. Частота в корпусе только "
                  "ранжирует записи (evidence), но не создаёт список: корпус — вывод уже "
                  "защищённой процедуры апстрима. Лаунчеры, setupwraith и всё, что может "
                  "отвечать на HOME, исключены полностью."),
    }


def build_families(records):
    """families.json: по одной семье на точный бренд с >= MIN_EXAMPLES папками."""
    brands = {}
    for r in records:
        brands.setdefault(r["brand"], []).append(r)

    universal = build_universal(records)
    families = []
    for brand, recs in brands.items():
        if len(recs) < MIN_EXAMPLES:
            continue
        counts = {}
        for r in recs:
            for p in r["packages"]:
                counts[p] = counts.get(p, 0) + 1
        auto = sorted(p for p in universal["autoSafe"] if counts.get(p, 0) >= MIN_EXAMPLES)
        ask = sorted(p for p in universal["askFirst"] if counts.get(p, 0) >= MIN_EXAMPLES)
        guarded = sorted(p for p in GUARDED_PACKAGES if counts.get(p, 0) >= MIN_EXAMPLES)
        # Одна общая запись — это универсальный пакет, а не признак семьи: семья без ядра
        # не получает autoSafe вовсе (аудит: Haier нельзя выдавать за семейное ядро).
        low = len(auto) < MIN_FAMILY_SIGNATURE
        spread = spread_of(counts)
        fps = [r["fingerprint"] for r in recs if r["fingerprint"]]
        releases = sorted({n for r in recs for n in r["releases"]})
        families.append({
            "familyId": FAMILY_IDS.get(brand, slug(brand)),
            "brand": brand,
            "match": {
                "brandExact": [brand],
                "productExact": sorted({f["product"] for f in fps}),
                "deviceExact": sorted({f["device"] for f in fps}),
                "releases": releases,
            },
            "exampleCount": len(recs),
            "fingerprintCount": len(fps),
            "evidenceLevel": "low" if low else "ok",
            "autoSafe": [] if low else auto,
            "askFirst": ask,
            "guarded": guarded,
            "spread": spread,
            "evidence": {p: counts[p] for p in sorted(set(auto) | set(ask) | set(guarded))},
            "notes": family_notes(brand, len(recs), len(fps), auto, low, spread),
        })
    families.sort(key=lambda f: (-f["exampleCount"], f["familyId"]))
    return families


def spread_of(counts):
    """Честное распределение: сколько пакетов семьи живёт в 1-3 папках, сколько в >=5."""
    return {
        "packages": len(counts),
        "in1to3": sum(1 for n in counts.values() if n <= 3),
        "shared5plus": sum(1 for n in counts.values() if n >= MIN_EXAMPLES),
    }


def family_notes(brand, dirs, fps, auto, low, spread):
    """Короткое русское пояснение источника и честная оценка доказательств."""
    base = (f"{dirs} папок бренда {brand} в базе CleanYourTV, fingerprint есть у {fps}; "
            f"autoSafe — только записи универсального allowlist, встречающиеся в >={MIN_EXAMPLES} "
            f"папках этой семьи.")
    if low:
        return (base + f" Доказательств мало: из {spread['packages']} пакетов "
                f"{spread['in1to3']} встречаются всего в 1-3 папках, общих записей allowlist "
                f"меньше {MIN_FAMILY_SIGNATURE}. autoSafe пуст: семья даёт только точный предикат "
                "и guarded, отметок по умолчанию нет.")
    return (base + f" Общих записей {len(auto)}; из {spread['packages']} пакетов семьи "
            f"{spread['in1to3']} встречаются лишь в 1-3 папках и в autoSafe не попадают.")


def verify_universal(doc):
    """Ассерты по allowlist. Возвращает список нарушений (пустой = всё хорошо)."""
    errors = []
    core, core_ok = re.compile(CORE_RE), re.compile(CORE_OK)
    auto, ask, never = set(doc["autoSafe"]), set(doc["askFirst"]), set(doc["neverList"])
    for pkg in sorted(auto | ask):
        if pkg not in doc["evidence"] or doc["evidence"][pkg] < MIN_UNIVERSAL_EXAMPLES:
            errors.append(f"{pkg}: нет доказательств >={MIN_UNIVERSAL_EXAMPLES} в корпусе")
    for pkg in sorted(auto):
        if core.match(pkg) and not core_ok.match(pkg):
            errors.append(f"autoSafe: {pkg} matches CORE_RE")
        if pkg in KNOWN_LAUNCHERS or pkg in set(GUARDED_PACKAGES):
            errors.append(f"autoSafe: {pkg} is a launcher / guarded")
        if pkg in never:
            errors.append(f"autoSafe: {pkg} is in neverList")
        for bad in FORBIDDEN_SUBSTRINGS:
            if bad in pkg:
                errors.append(f"autoSafe: {pkg} contains '{bad}'")
    for pkg in sorted(never | set(doc["knownLaunchers"])):
        if pkg in auto:
            errors.append(f"autoSafe ∩ neverList/knownLaunchers: {pkg}")
    return errors


def match_tv(brand, product, device, release, families):
    """Семьи, чей точный предикат совпал. Пустые наборы = предикат невыполним."""
    hits = []
    for f in families:
        m = f["match"]
        if not (m["brandExact"] and m["productExact"] and m["deviceExact"] and m["releases"]):
            continue
        if brand not in m["brandExact"]:
            continue
        if product not in m["productExact"] or device not in m["deviceExact"]:
            continue
        if release not in m["releases"]:
            continue
        hits.append(f["familyId"])
    return hits


# Реальные ТВ пользователя. В корпусе их device НЕТ (ближайший Haier — HR9676EUF/omonia),
# поэтому ожидаемый и правильный результат — ноль совпадений, то есть SAFE_GENERIC.
REAL_TVS = [
    ("Xiaomi/stepup/stepup:14", "Xiaomi", "stepup", "stepup", 14),
    ("Haier/HR9676EUR/holargos:14", "Haier", "HR9676EUR", "holargos", 14),
]


def main() -> int:
    records = collect()
    universal = build_universal(records)
    families = build_families(records)
    errors = verify_universal(universal)
    if universal["corpusDirs"] != EXPECTED_CORPUS_DIRS:
        errors.append(f"corpusDirs={universal['corpusDirs']} != {EXPECTED_CORPUS_DIRS}")
    if universal["corpusPackages"] != EXPECTED_CORPUS_PACKAGES:
        errors.append(f"corpusPackages={universal['corpusPackages']} != {EXPECTED_CORPUS_PACKAGES}")
    if errors:
        print("ASSERT FAILED:")
        for e in errors:
            print(f"  - {e}")
        return 1

    fam_doc = {"schemaVersion": 1, "generatedFrom": COMMIT,
               "corpusDirs": universal["corpusDirs"], "corpusPackages": universal["corpusPackages"],
               "corpusSha256": universal["corpusSha256"], "minExamples": MIN_EXAMPLES,
               "matchRule": ("brandExact AND productExact AND deviceExact (точное равенство строк) "
                             "AND release in releases; пустой набор = предикат невыполним"),
               "families": families}
    fam_text = json.dumps(fam_doc, ensure_ascii=False, indent=1)
    uni_text = json.dumps(universal, ensure_ascii=False, indent=1)
    # Wildcard-проверка только по данным-именам пакетов: neverRegex/coreOkRegex — это regex
    # дословно из disable.sh, `.*` в CORE_RE легитимен и обязан остаться как есть.
    names = (universal["autoSafe"] + universal["askFirst"] + universal["neverList"]
             + universal["knownLaunchers"]
             + [p for f in families for p in f["autoSafe"] + f["askFirst"] + f["guarded"]]
             + [v for f in families for v in f["match"]["brandExact"]
                + f["match"]["productExact"] + f["match"]["deviceExact"]])
    bad = sorted({n for n in names if "*" in n or "?" in n})
    if bad:
        print("ASSERT FAILED: wildcard in package names:")
        for n in bad:
            print(f"  - {n}")
        return 1
    OUT.mkdir(parents=True, exist_ok=True)
    (OUT / "families.json").write_text(fam_text, encoding="utf-8")
    (OUT / "universal_safe.json").write_text(uni_text, encoding="utf-8")

    print(f"corpus dirs={universal['corpusDirs']} packages={universal['corpusPackages']} "
          f"sha256={universal['corpusSha256'][:16]} commit={COMMIT}")
    print(f"assert: autoSafe={len(universal['autoSafe'])} "
          f"askFirst={len(universal['askFirst'])} neverList={len(universal['neverList'])} — OK")
    print(f"families={len(families)}")
    for f in families:
        s = f["spread"]
        print(f"  {f['familyId']:22s} brand={f['brand']:16s} dirs={f['exampleCount']:3d} "
              f"fp={f['fingerprintCount']:3d} {f['evidenceLevel']:3s} "
              f"autoSafe={len(f['autoSafe']):2d} askFirst={len(f['askFirst']):2d} "
              f"guarded={len(f['guarded'])} pkgs={s['packages']:3d} in1-3={s['in1to3']:3d} "
              f"shared>=5={s['shared5plus']:2d}")
    print("match (ожидается NONE: этих device в корпусе нет):")
    ok = True
    for label, brand, product, device, release in REAL_TVS:
        hits = match_tv(brand, product, device, release, families)
        good = hits == []
        ok = ok and good
        print(f"  {label} -> {hits or 'NONE'} -> "
              f"{'SAFE_GENERIC (правильно)' if good else 'FAIL: совпало семейство'}")

    # Честная правда по Haier (аудит, п.6): семейного ядра нет, общий только universal-пакет.
    haier = next((f for f in families if f["familyId"] == "haier"), None)
    if haier:
        s = haier["spread"]
        print(f"haier truth: dirs={haier['exampleCount']} fingerprints={haier['fingerprintCount']} "
              f"packages={s['packages']}, из них в 1-3 папках={s['in1to3']} "
              f"({s['in1to3'] * 100 // s['packages']}%), общих >=5={s['shared5plus']}; "
              f"autoSafe={len(haier['autoSafe'])}, evidenceLevel={haier['evidenceLevel']}")
    return 0 if ok else 1


if __name__ == "__main__":
    sys.exit(main())
