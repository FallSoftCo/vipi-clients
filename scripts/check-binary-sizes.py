#!/usr/bin/env python3
"""Repeatable Android APK/AAB & iOS .app binary-size and hygiene budget checker."""
from __future__ import annotations

import argparse
import collections
import json
from pathlib import Path
import sys
import zipfile


FORBIDDEN_SUBSTRINGS = (
    "wire-vectors",
    "test-fixture",
    "junit",
    "xctest",
    ".dSYM",
)


def inspect_android_apk(apk_path: Path) -> dict[str, object]:
    resolved = apk_path.resolve()
    by_cat: collections.Counter[str] = collections.Counter()
    arm64_libs: dict[str, int] = {}
    forbidden: list[str] = []
    with zipfile.ZipFile(resolved) as zf:
        for info in zf.infolist():
            name = info.filename
            low = name.lower()
            if any(bad in low for bad in FORBIDDEN_SUBSTRINGS) and not name.startswith("META-INF/"):
                forbidden.append(name)
            sz = info.compress_size
            if name.startswith("lib/"):
                parts = name.split("/")
                abi = parts[1] if len(parts) > 1 else "unknown"
                by_cat[f"lib/{abi}"] += sz
                if abi == "arm64-v8a":
                    arm64_libs[parts[-1]] = info.file_size
            elif name.endswith(".dex"):
                by_cat["dex"] += sz
            elif name.startswith("assets/"):
                by_cat["assets"] += sz
            elif name.startswith("res/"):
                by_cat["res"] += sz
            else:
                by_cat["other"] += sz
    return {
        "path": str(resolved),
        "total_bytes": resolved.stat().st_size,
        "categories_bytes": dict(by_cat),
        "arm64_libs_raw_bytes": dict(sorted(arm64_libs.items(), key=lambda kv: kv[1], reverse=True)),
        "forbidden_entries": forbidden,
    }


def dir_size(path: Path) -> int:
    total = 0
    for p in path.rglob("*"):
        if p.is_file() and not p.is_symlink():
            total += p.stat().st_size
    return total


def inspect_ios_app(app_path: Path) -> dict[str, object]:
    resolved = app_path.resolve()
    main_bin = resolved / "Vipi"
    frameworks_dir = resolved / "Frameworks"
    plugins_dir = resolved / "PlugIns"
    frameworks: dict[str, int] = {}
    if frameworks_dir.is_dir():
        for child in sorted(frameworks_dir.iterdir()):
            frameworks[child.name] = dir_size(child) if child.is_dir() else child.stat().st_size
    plugins: dict[str, int] = {}
    if plugins_dir.is_dir():
        for child in sorted(plugins_dir.iterdir()):
            plugins[child.name] = dir_size(child) if child.is_dir() else child.stat().st_size
    forbidden = [
        str(p.relative_to(resolved))
        for p in resolved.rglob("*")
        if p.is_file() and any(bad in p.name.lower() for bad in FORBIDDEN_SUBSTRINGS)
    ]
    return {
        "path": str(resolved),
        "total_bytes": dir_size(resolved),
        "main_binary_bytes": main_bin.stat().st_size if main_bin.is_file() else 0,
        "frameworks_bytes": dict(sorted(frameworks.items(), key=lambda kv: kv[1], reverse=True)),
        "plugins_bytes": plugins,
        "forbidden_entries": forbidden,
    }


def main() -> int:
    ap = argparse.ArgumentParser(description=__doc__)
    ap.add_argument("--android-apk", type=Path)
    ap.add_argument("--ios-app", type=Path)
    ap.add_argument("--budgets", type=Path)
    ap.add_argument("--json-out", type=Path)
    args = ap.parse_args()

    budgets = json.loads(args.budgets.read_text(encoding="utf-8")) if args.budgets else {}
    report: dict[str, object] = {}
    violations: list[str] = []

    if args.android_apk:
        a = inspect_android_apk(args.android_apk)
        report["android"] = a
        if a["forbidden_entries"]:
            violations.append(f"Android APK contains forbidden entries: {a['forbidden_entries'][:5]}")
        ab = budgets.get("android", {})
        cats = a["categories_bytes"]
        for key, limit_mb in ab.get("max_category_mb", {}).items():
            actual_mb = cats.get(key, 0) / (1024 * 1024)
            if actual_mb > limit_mb:
                violations.append(f"Android {key} {actual_mb:.2f} MB > budget {limit_mb:.2f} MB")

    if args.ios_app:
        i = inspect_ios_app(args.ios_app)
        report["ios"] = i
        if i["forbidden_entries"]:
            violations.append(f"iOS .app contains forbidden entries: {i['forbidden_entries'][:5]}")
        ib = budgets.get("ios", {})
        if "max_total_mb" in ib and i["total_bytes"] / (1024 * 1024) > ib["max_total_mb"]:
            violations.append(
                f"iOS .app total {i['total_bytes'] / (1024 * 1024):.2f} MB > budget {ib['max_total_mb']:.2f} MB"
            )
        if "max_main_binary_mb" in ib and i["main_binary_bytes"] / (1024 * 1024) > ib["max_main_binary_mb"]:
            violations.append(
                f"iOS Vipi Mach-O {i['main_binary_bytes'] / (1024 * 1024):.2f} MB > budget {ib['max_main_binary_mb']:.2f} MB"
            )

    report["violations"] = violations
    report["ok"] = len(violations) == 0
    text = json.dumps(report, indent=2)
    print(text)
    if args.json_out:
        args.json_out.parent.mkdir(parents=True, exist_ok=True)
        args.json_out.write_text(text + "\n", encoding="utf-8")
    return 0 if not violations else 1


if __name__ == "__main__":
    sys.exit(main())
