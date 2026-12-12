#!/usr/bin/env python3
"""Import raw CleanYourTV examples/themes without granting compatibility approvals.

Usage:
  python scripts/import_upstream.py --source upstream/cleanyourtv \
      --output starter/android/app/src/main/assets/catalog/upstream_import

This intentionally produces REVIEW_REQUIRED records. It never writes approved_profiles.json.
"""
from __future__ import annotations

import argparse
import hashlib
import json
import re
import shutil
import subprocess
from datetime import datetime, timezone
from pathlib import Path
from typing import Any

PACKAGE_RE = re.compile(r"^[A-Za-z0-9_]+(?:\.[A-Za-z0-9_]+)+$")


def git_commit(path: Path) -> str:
    try:
        return subprocess.check_output(
            ["git", "-C", str(path), "rev-parse", "HEAD"], text=True, stderr=subprocess.DEVNULL
        ).strip()
    except Exception:
        return "UNKNOWN_NOT_A_GIT_CHECKOUT"


def read_json(path: Path) -> dict[str, Any]:
    with path.open("r", encoding="utf-8") as handle:
        value = json.load(handle)
    if not isinstance(value, dict):
        raise ValueError(f"Expected a JSON object in {path}")
    return value


def parse_debloat(path: Path) -> tuple[list[str], list[str]]:
    packages: list[str] = []
    headers: list[str] = []
    if not path.exists():
        return packages, headers
    for raw in path.read_text(encoding="utf-8", errors="replace").splitlines():
        line = raw.strip()
        if not line:
            continue
        if line.startswith("#"):
            headers.append(line[1:].strip())
            continue
        # Any trailing human note begins at whitespace followed by #.
        package = line.split("#", 1)[0].strip().split()[0] if line.split("#", 1)[0].strip() else ""
        if PACKAGE_RE.fullmatch(package):
            packages.append(package)
    # Preserve source order while de-duplicating.
    return list(dict.fromkeys(packages)), headers


def copy_tree_filtered(source: Path, target: Path) -> None:
    if target.exists():
        shutil.rmtree(target)
    shutil.copytree(source, target, ignore=shutil.ignore_patterns(".git", "__pycache__", ".DS_Store"))


def import_examples(source: Path, output: Path, commit: str) -> list[dict[str, Any]]:
    examples = source / "examples"
    target_root = output / "examples"
    target_root.mkdir(parents=True, exist_ok=True)
    records: list[dict[str, Any]] = []
    if not examples.is_dir():
        raise FileNotFoundError(f"No examples/ directory in {source}")

    for folder in sorted(p for p in examples.iterdir() if p.is_dir()):
        tv_json = folder / "tv.json"
        debloat = folder / "debloat.txt"
        if not tv_json.exists() or not debloat.exists():
            continue
        meta = read_json(tv_json)
        packages, headers = parse_debloat(debloat)
        slug = folder.name
        copied_to = target_root / slug
        copied_to.mkdir(parents=True, exist_ok=True)
        for candidate in ("tv.json", "debloat.txt", "README.md", "config.json"):
            src = folder / candidate
            if src.is_file():
                shutil.copy2(src, copied_to / candidate)
        notes = meta.get("notes", "")
        records.append({
            "id": slug,
            "manufacturer": str(meta.get("brand", "")).strip(),
            "modelLabel": str(meta.get("tv", "")).strip(),
            "declaredOs": str(meta.get("os", "")).strip(),
            "notes": str(notes),
            "sourcePath": f"examples/{slug}",
            "sourceCommit": commit,
            "sourceFiles": {
                "tvJson": f"examples/{slug}/tv.json",
                "debloat": f"examples/{slug}/debloat.txt",
                "readme": f"examples/{slug}/README.md" if (folder / "README.md").exists() else None,
            },
            "debloatPackages": packages,
            "debloatHeaderNotes": headers,
            "cleanupReview": "REVIEW_REQUIRED",
            "firmwareReview": "REVIEW_REQUIRED",
            "launcherReview": "REVIEW_REQUIRED",
            "approvalStatus": "REVIEW_REQUIRED",
            "warning": "Imported source data is not an approval. Review exact model identifiers, firmware, cleanup safety, launcher/Home handover and physical test evidence."
        })
    return records


def import_themes(source: Path, output: Path) -> list[dict[str, Any]]:
    themes = source / "themes"
    target_root = output / "themes"
    target_root.mkdir(parents=True, exist_ok=True)
    index: list[dict[str, Any]] = []
    if not themes.is_dir():
        return index
    for folder in sorted(p for p in themes.iterdir() if p.is_dir()):
        config = folder / "config.json"
        screenshot = folder / "screenshot.jpg"
        if not config.exists():
            continue
        dest = target_root / folder.name
        copy_tree_filtered(folder, dest)
        try:
            config_obj = read_json(config)
            valid_json = True
            error = None
        except Exception as exc:
            config_obj = {}
            valid_json = False
            error = str(exc)
        index.append({
            "id": folder.name,
            "sourcePath": f"themes/{folder.name}",
            "config": f"themes/{folder.name}/config.json",
            "screenshot": f"themes/{folder.name}/screenshot.jpg" if screenshot.exists() else None,
            "creditsFile": f"themes/{folder.name}/CREDITS.md" if (folder / "CREDITS.md").exists() else None,
            "validJson": valid_json,
            "error": error,
            "keys": sorted(config_obj.keys()) if isinstance(config_obj, dict) else [],
            "applyStatus": "REQUIRES_LAUNCHER_SCHEMA_VALIDATION"
        })
    return index


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("--source", required=True, type=Path, help="Path to cloned Gathin23/cleanyourtv")
    parser.add_argument("--output", required=True, type=Path, help="Output directory under app assets")
    args = parser.parse_args()
    source = args.source.resolve()
    output = args.output.resolve()
    if not source.is_dir():
        parser.error(f"Source directory not found: {source}")
    output.mkdir(parents=True, exist_ok=True)
    commit = git_commit(source)
    records = import_examples(source, output, commit)
    themes = import_themes(source, output, commit)
    result = {
        "schemaVersion": 1,
        "upstreamRepository": "https://github.com/Gathin23/cleanyourtv",
        "upstreamCommit": commit,
        "generatedAtUtc": datetime.now(timezone.utc).isoformat(),
        "recordCount": len(records),
        "themeCount": len(themes),
        "records": records,
    }
    (output / "review_queue.json").write_text(json.dumps(result, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    (output / "theme_index.json").write_text(json.dumps({
        "schemaVersion": 1, "upstreamCommit": commit, "themeCount": len(themes), "themes": themes
    }, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    print(f"Imported {len(records)} device records and {len(themes)} themes from {commit}.")
    print("IMPORTANT: every device record is REVIEW_REQUIRED; approved_profiles.json was not changed.")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
