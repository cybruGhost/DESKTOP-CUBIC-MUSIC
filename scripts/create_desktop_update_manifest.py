#!/usr/bin/env python3
"""Create the checksummed update.json shipped with a desktop GitHub release."""

from __future__ import annotations

import argparse
import hashlib
import json
from pathlib import Path

REPOSITORY = "cybruGhost/DESKTOP-CUBIC-MUSIC"


def sha256(path: Path) -> str:
    digest = hashlib.sha256()
    with path.open("rb") as source:
        for chunk in iter(lambda: source.read(1024 * 1024), b""):
            digest.update(chunk)
    return digest.hexdigest()


def describe(path: Path, version: str) -> tuple[str, str, str] | None:
    name = path.name
    lower = name.lower()
    if lower.endswith(".tar.gz"):
        return "linux-x64", "portable", name
    if lower.endswith(".deb"):
        return "linux-x64", "deb", name
    if lower.endswith(".rpm"):
        return "linux-x64", "rpm", name
    if lower.endswith(".zip"):
        return "windows-x64", "portable", name
    if lower.endswith(".exe"):
        return "windows-x64", "exe", name
    if lower.endswith(".msi"):
        return "windows-x64", "msi", name
    return None


def main() -> None:
    parser = argparse.ArgumentParser()
    parser.add_argument("--version", required=True)
    parser.add_argument("--assets-dir", type=Path, required=True)
    parser.add_argument("--output", type=Path, required=True)
    args = parser.parse_args()

    assets: dict[str, list[dict[str, object]]] = {
        "linux-x64": [],
        "windows-x64": [],
    }
    expected = {
        ("linux-x64", "portable"),
        ("linux-x64", "deb"),
        ("linux-x64", "rpm"),
        ("windows-x64", "portable"),
        ("windows-x64", "exe"),
        ("windows-x64", "msi"),
    }
    found: set[tuple[str, str]] = set()

    for path in sorted(args.assets_dir.rglob("*")):
        if not path.is_file():
            continue
        description = describe(path, args.version)
        if description is None:
            continue
        platform, kind, name = description
        if args.version not in name:
            raise SystemExit(f"Asset name does not include version {args.version}: {name}")
        key = (platform, kind)
        if key in found:
            raise SystemExit(f"More than one {platform} {kind} package was found")
        found.add(key)
        url = f"https://github.com/{REPOSITORY}/releases/download/v{args.version}/{name}"
        assets[platform].append(
            {
                "kind": kind,
                "name": name,
                "url": url,
                "sizeBytes": path.stat().st_size,
                "sha256": sha256(path),
            }
        )

    missing = expected - found
    if missing:
        raise SystemExit("Missing release packages: " + ", ".join(f"{platform}/{kind}" for platform, kind in sorted(missing)))

    manifest = {
        "schemaVersion": 1,
        "app": "Cubic Music",
        "version": args.version,
        "tag": f"v{args.version}",
        "releaseUrl": f"https://github.com/{REPOSITORY}/releases/tag/v{args.version}",
        "manualUrl": f"https://github.com/{REPOSITORY}/blob/main/DESKTOP_USER_GUIDE.md",
        "assets": assets,
    }
    args.output.parent.mkdir(parents=True, exist_ok=True)
    args.output.write_text(json.dumps(manifest, indent=2) + "\n", encoding="utf-8")


if __name__ == "__main__":
    main()
