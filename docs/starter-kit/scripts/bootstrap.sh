#!/usr/bin/env bash
set -euo pipefail
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
mkdir -p "$ROOT/upstream"
if [ ! -d "$ROOT/upstream/cleanyourtv-app/.git" ]; then
  git clone --recurse-submodules https://github.com/udhaykumarbala/cleanyourtv-app.git "$ROOT/upstream/cleanyourtv-app"
else
  git -C "$ROOT/upstream/cleanyourtv-app" submodule update --init --recursive
  git -C "$ROOT/upstream/cleanyourtv-app" fetch --all --tags
fi
if [ ! -d "$ROOT/upstream/cleanyourtv/.git" ]; then
  git clone https://github.com/Gathin23/cleanyourtv.git "$ROOT/upstream/cleanyourtv"
else
  git -C "$ROOT/upstream/cleanyourtv" fetch --all --tags
fi
printf '\n--- upstream commit pins ---\n'
git -C "$ROOT/upstream/cleanyourtv-app" rev-parse HEAD
git -C "$ROOT/upstream/cleanyourtv" rev-parse HEAD
printf '\nRepositories are ready under %s/upstream\n' "$ROOT"
