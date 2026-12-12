#!/usr/bin/env python3
"""Обновление вендоренного снимка upstream CleanYourTV (Gathin23/cleanyourtv, main).

Скачивает последнее состояние ветки main и заменяет им каталоги examples/themes/launcher
внутри upstream/cleanyourtv, чтобы импортёр профилей всегда видел актуальный список моделей.
Резолвнутый commit пишется в upstream/.commit (его читает tools/import_profiles.py).
Только стандартная библиотека: urllib, tarfile, json, pathlib.
"""
import json, os, shutil, sys, tarfile, tempfile, urllib.request
from pathlib import Path, PurePosixPath

ROOT = Path(__file__).resolve().parent.parent
DEST = ROOT / "upstream" / "cleanyourtv"
COMMIT_FILE = ROOT / "upstream" / ".commit"
REPO = "Gathin23/cleanyourtv"
BRANCH = "main"
USER_AGENT = "tv-cleaner-catalog-sync"
TIMEOUT_SECONDS = 120
# Что переносим из архива в снимок; остальное (tools/, docs/, tests/) приложению не нужно.
KEEP = ("examples", "themes", "launcher", "LICENSE", "README.md")
REPLACE_DIRS = ("examples", "themes", "launcher")


def _open(url: str):
    """GET с обязательным User-Agent и токеном из окружения (токен нигде не печатается)."""
    req = urllib.request.Request(url, headers={
        "Accept": "application/vnd.github+json",
        "User-Agent": USER_AGENT,
    })
    token = os.environ.get("GITHUB_TOKEN")
    if token:
        req.add_header("Authorization", f"Bearer {token}")
    return urllib.request.urlopen(req, timeout=TIMEOUT_SECONDS)


def resolve_sha() -> str:
    """Commit ветки main по GitHub API; "unknown", если API недоступен (лимит/сеть)."""
    url = f"https://api.github.com/repos/{REPO}/commits/{BRANCH}"
    try:
        with _open(url) as resp:
            sha = json.loads(resp.read().decode("utf-8")).get("sha")
    except Exception as exc:
        print(f"предупреждение: sha не получен ({exc.__class__.__name__}), качаем ветку {BRANCH}",
              file=sys.stderr)
        return "unknown"
    return sha if isinstance(sha, str) and sha else "unknown"


def download(sha: str, tmp: Path) -> None:
    """Скачать tar.gz коммита (или ветки, если sha неизвестен) во временный файл."""
    ref = sha if sha != "unknown" else f"refs/heads/{BRANCH}"
    with _open(f"https://codeload.github.com/{REPO}/tar.gz/{ref}") as resp, open(tmp, "wb") as fh:
        shutil.copyfileobj(resp, fh)


def _strip_root(name: str) -> str:
    """Имя элемента архива -> путь без корневой папки cleanyourtv-<sha>/; "" при небезопасном пути.

    Защита от tar-slip: абсолютные пути, буква диска и компоненты ".." отбрасываются.
    """
    parts = PurePosixPath(name.replace("\\", "/")).parts
    if not parts or name.startswith("/") or ".." in parts or parts[0].endswith(":"):
        return ""
    return "/".join(parts[1:]) if len(parts) > 1 else ""


def extract(tar_path: Path) -> tuple[int, int]:
    """Распаковать нужные пути в upstream/cleanyourtv; вернуть (examples, themes)."""
    for sub in REPLACE_DIRS:
        shutil.rmtree(DEST / sub, ignore_errors=True)
    DEST.mkdir(parents=True, exist_ok=True)
    with tarfile.open(tar_path, "r:gz") as tf:
        for member in tf:
            rel = _strip_root(member.name)
            if not rel or rel.split("/", 1)[0] not in KEEP:
                continue
            target = DEST / rel
            if member.isdir():
                target.mkdir(parents=True, exist_ok=True)
            elif member.isfile():
                target.parent.mkdir(parents=True, exist_ok=True)
                with tf.extractfile(member) as src, open(target, "wb") as dst:
                    shutil.copyfileobj(src, dst)
    examples, themes = DEST / "examples", DEST / "themes"
    return (
        sum(1 for p in examples.iterdir() if p.is_dir()) if examples.is_dir() else 0,
        sum(1 for p in themes.iterdir() if p.is_dir()) if themes.is_dir() else 0,
    )


def persist_commit(sha: str) -> str:
    """Записать commit в upstream/.commit и вернуть эффективное значение для лога.

    "unknown" в файл не пишется: иначе импортёр проставит его в sourceCommit профилей.
    При неизвестном sha сохраняется прежнее содержимое файла; если файла нет — он не создаётся.
    """
    if sha != "unknown":
        COMMIT_FILE.parent.mkdir(parents=True, exist_ok=True)
        COMMIT_FILE.write_text(sha, encoding="utf-8")
        return sha
    if COMMIT_FILE.is_file():
        return COMMIT_FILE.read_text(encoding="utf-8").strip() or "unknown"
    return "unknown"


def main(argv: list[str]) -> int:
    dry_run = "--dry-run" in argv
    sha = resolve_sha()
    if dry_run:
        print(f"upstream commit={sha} (dry-run)")
        return 0
    try:
        with tempfile.TemporaryDirectory() as tmp:
            tar_path = Path(tmp) / "upstream.tar.gz"
            download(sha, tar_path)
            examples, themes = extract(tar_path)
    except Exception as exc:
        print(f"ошибка: не удалось обновить upstream ({exc.__class__.__name__}: {exc})", file=sys.stderr)
        return 1
    commit = persist_commit(sha)
    print(f"upstream commit={commit} examples={examples} themes={themes}")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
