#!/usr/bin/env python3
"""Validate the human-approved profile manifest. No profiles are approved by this script."""
from __future__ import annotations
import argparse
import json
from pathlib import Path

REQUIRED_STRINGS = ["id", "manufacturer", "model", "sourceRepository", "sourceCommit", "sourcePath", "reviewer", "reviewEvidence"]
REQUIRED_LISTS = ["allowedBuildFingerprints", "allowedBuildDisplayIds", "cleanupPackages"]


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("manifest", type=Path)
    args = parser.parse_args()
    data = json.loads(args.manifest.read_text(encoding="utf-8"))
    profiles = data.get("profiles", [])
    if not isinstance(profiles, list):
        raise SystemExit("ERROR: profiles must be an array")
    errors = []
    seen_ids = set()
    seen_keys = set()
    for i, profile in enumerate(profiles):
        label = f"profiles[{i}]"
        for key in REQUIRED_STRINGS:
            if not isinstance(profile.get(key), str) or not profile[key].strip():
                errors.append(f"{label}: required non-empty string {key}")
        for key in REQUIRED_LISTS:
            value = profile.get(key)
            if not isinstance(value, list) or not all(isinstance(x, str) and x.strip() for x in value):
                errors.append(f"{label}: {key} must be a list of non-empty strings")
        if not profile.get("allowedBuildFingerprints") and not profile.get("allowedBuildDisplayIds"):
            errors.append(f"{label}: exact firmware allowlist is empty")
        if profile.get("cleanupVerified") is not True:
            errors.append(f"{label}: cleanupVerified must be true")
        if profile.get("launcherVerified") is not True:
            errors.append(f"{label}: launcherVerified must be true")
        if profile.get("sourceCommit") in (None, "UNKNOWN_NOT_A_GIT_CHECKOUT"):
            errors.append(f"{label}: source commit is not pinned")
        if profile.get("id") in seen_ids:
            errors.append(f"{label}: duplicate id {profile.get('id')}")
        seen_ids.add(profile.get("id"))
        key = (str(profile.get("manufacturer", "")).casefold(), str(profile.get("model", "")).casefold(), str(profile.get("device", "")).casefold(), str(profile.get("product", "")).casefold())
        if key in seen_keys:
            errors.append(f"{label}: duplicated identity tuple {key}")
        seen_keys.add(key)
        for field in REQUIRED_LISTS:
            values = profile.get(field, [])
            if isinstance(values, list) and any("*" in x or "?" in x for x in values):
                errors.append(f"{label}: wildcard is forbidden in {field}")
    if errors:
        print("PROFILE MANIFEST INVALID:")
        for error in errors:
            print(" -", error)
        return 1
    print(f"Profile manifest valid: {len(profiles)} explicit records. Validation does not replace real-device evidence.")
    return 0

if __name__ == "__main__":
    raise SystemExit(main())
