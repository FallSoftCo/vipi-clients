#!/usr/bin/env python3
"""Enforce structural, modularity, debug-isolation, notice, and formatting invariants for iOS."""

from __future__ import annotations

import argparse
import json
import re
import shutil
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
IOS_DIR = ROOT / "ios"
VIPI_DIR = IOS_DIR / "Vipi"
SOFT_WARN_APP_SWIFT_LOC = 700
MAX_APP_SWIFT_LOC = 1100
SOFT_WARN_INTERNAL_STATE_VARS = 10
INTERNAL_STATE_VAR_RE = re.compile(r"^\s*@State\s+(?:internal\s+)?var\b")


def check_no_root_swift_files(errors: list[str]) -> None:
    root_swift = sorted(p.name for p in VIPI_DIR.glob("*.swift"))
    if root_swift:
        errors.append(
            f"Found {len(root_swift)} Swift file(s) at ios/Vipi/ root (must live in subsystem folders): "
            + ", ".join(root_swift)
        )


def check_app_file_sizes(
    errors: list[str], warnings: list[str]
) -> tuple[int, int, str, int]:
    swift_files = sorted(VIPI_DIR.rglob("*.swift"))
    max_loc = 0
    max_file = ""
    soft_warn_count = 0
    for path in swift_files:
        loc = len(path.read_text(encoding="utf-8").splitlines())
        rel = path.relative_to(ROOT).as_posix()
        if loc > max_loc:
            max_loc = loc
            max_file = rel
        if loc > MAX_APP_SWIFT_LOC:
            errors.append(
                f"{rel} exceeds hard cap of {MAX_APP_SWIFT_LOC} LOC ({loc} LOC)"
            )
        elif loc > SOFT_WARN_APP_SWIFT_LOC:
            soft_warn_count += 1
            warnings.append(
                f"{rel} exceeds soft cohesion guideline of {SOFT_WARN_APP_SWIFT_LOC} LOC ({loc} LOC; hard cap {MAX_APP_SWIFT_LOC})"
            )
    return len(swift_files), max_loc, max_file, soft_warn_count


def check_internal_state_proliferation(warnings: list[str]) -> list[dict[str, object]]:
    flagged: list[dict[str, object]] = []
    for path in sorted(VIPI_DIR.rglob("*.swift")):
        lines = path.read_text(encoding="utf-8").splitlines()
        count = sum(1 for line in lines if INTERNAL_STATE_VAR_RE.match(line))
        if count >= SOFT_WARN_INTERNAL_STATE_VARS:
            rel = path.relative_to(ROOT).as_posix()
            flagged.append({"file": rel, "internal_state_vars": count})
            warnings.append(
                f"{rel} declares {count} internal '@State var' properties "
                f"(>= {SOFT_WARN_INTERNAL_STATE_VARS}); prefer private @State with cohesive subviews or explicit @Binding"
            )
    return flagged


def check_debug_qualification_guards(errors: list[str]) -> int:
    dq_dir = VIPI_DIR / "DebugQualification"
    dq_files = sorted(dq_dir.rglob("*.swift"))
    if not dq_files:
        errors.append("ios/Vipi/DebugQualification/ contains no Swift files")
        return 0
    for path in dq_files:
        first_non_empty = next(
            (
                line.strip()
                for line in path.read_text(encoding="utf-8").splitlines()
                if line.strip()
            ),
            "",
        )
        if not first_non_empty.startswith("#if DEBUG"):
            rel = path.relative_to(ROOT).as_posix()
            errors.append(
                f"{rel} must begin with '#if DEBUG' (found: {first_non_empty!r})"
            )
    return len(dq_files)


GENERATED_OR_FETCHED_YML_PATHS = frozenset(
    {
        "../vendor/libsignal/source/swift",
        "Vipi/Info.plist",
        "VipiNotificationService/Info.plist",
    }
)


def check_project_yml_paths(errors: list[str]) -> int:
    project_yml = IOS_DIR / "project.yml"
    checked = 0
    for lineno, line in enumerate(
        project_yml.read_text(encoding="utf-8").splitlines(), 1
    ):
        match = re.match(r"^\s*(?:-\s*)?path:\s*([^\s#]+)", line)
        if not match:
            continue
        raw = match.group(1).strip("'\"")
        if raw in GENERATED_OR_FETCHED_YML_PATHS:
            continue
        resolved = (IOS_DIR / raw).resolve()
        checked += 1
        if not resolved.exists():
            errors.append(
                f"ios/project.yml:{lineno}: explicit path does not exist: {raw}"
            )
    if checked == 0:
        errors.append("No explicit paths found in ios/project.yml")
    return checked


def check_third_party_notices(errors: list[str]) -> int:
    notices_dir = VIPI_DIR / "ThirdPartyNotices"
    index_path = notices_dir / "index.json"
    if not index_path.exists():
        errors.append("Missing ios/Vipi/ThirdPartyNotices/index.json")
        return 0
    entries = json.loads(index_path.read_text(encoding="utf-8"))
    if not isinstance(entries, list) or not entries:
        errors.append(
            "ios/Vipi/ThirdPartyNotices/index.json must be a non-empty JSON list"
        )
        return 0
    for idx, entry in enumerate(entries):
        entry_id = str(entry.get("id", f"index[{idx}]"))
        title = str(entry.get("title", ""))
        filename = str(entry.get("file", ""))
        origin = str(entry.get("origin", ""))
        if not title.strip():
            errors.append(
                f"ThirdPartyNotices/index.json entry {entry_id!r} has a blank title"
            )
        combined = f"{entry_id} {title} {filename} {origin}".lower()
        for retired in ("cld2", "immersion-starter-data", "immersion-starter"):
            if retired in combined:
                errors.append(
                    f"ThirdPartyNotices/index.json entry {entry_id!r} references retired component {retired!r}"
                )
        if not filename or not (notices_dir / filename).is_file():
            errors.append(
                f"ThirdPartyNotices/index.json entry {entry_id!r} points to missing file {filename!r}"
            )
    return len(entries)


def check_swift_format(errors: list[str]) -> int:
    config = IOS_DIR / ".swift-format"
    if not config.is_file():
        errors.append("Missing ios/.swift-format")
        return 0
    swift_files = sorted(
        p
        for p in IOS_DIR.rglob("*.swift")
        if ".build" not in p.parts
        and "Pods" not in p.parts
        and "DerivedData" not in p.parts
    )
    if not swift_files:
        errors.append("No Swift files found under ios/")
        return 0
    proc = subprocess.run(
        [
            "xcrun",
            "swift-format",
            "lint",
            "--strict",
            "--configuration",
            str(config),
            *[str(p) for p in swift_files],
        ],
        cwd=ROOT,
        capture_output=True,
        text=True,
    )
    if proc.returncode != 0:
        details = (proc.stderr or proc.stdout).strip().splitlines()
        sample = "\n  ".join(details[:20])
        suffix = f"\n  ... ({len(details) - 20} more)" if len(details) > 20 else ""
        errors.append(
            f"swift-format lint --strict failed ({len(details)} diagnostic(s)):\n  {sample}{suffix}"
        )
    return len(swift_files)


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument(
        "--skip-swift-format",
        action="store_true",
        help="Skip xcrun swift-format lint (useful on non-macOS CI hosts)",
    )
    args = parser.parse_args()
    errors: list[str] = []
    warnings: list[str] = []
    check_no_root_swift_files(errors)
    app_count, max_loc, max_file, soft_loc_warnings = check_app_file_sizes(
        errors, warnings
    )
    internal_state_flagged = check_internal_state_proliferation(warnings)
    dq_count = check_debug_qualification_guards(errors)
    yml_paths = check_project_yml_paths(errors)
    notice_count = check_third_party_notices(errors)
    run_swift_format = not args.skip_swift_format and shutil.which("xcrun") is not None
    formatted_count = check_swift_format(errors) if run_swift_format else 0

    if errors:
        print("iOS structural check FAILED:", file=sys.stderr)
        for err in errors:
            print(f"  - {err}", file=sys.stderr)
        return 1

    if warnings:
        print(
            f"iOS structural warnings ({len(warnings)}):",
            file=sys.stderr,
        )
        for warn in warnings:
            print(f"  ! {warn}", file=sys.stderr)

    print(
        json.dumps(
            {
                "ok": True,
                "vipi_app_swift_files": app_count,
                "vipi_app_max_loc": max_loc,
                "vipi_app_largest_file": max_file,
                "soft_loc_guideline": SOFT_WARN_APP_SWIFT_LOC,
                "hard_loc_cap": MAX_APP_SWIFT_LOC,
                "soft_loc_warning_files": soft_loc_warnings,
                "internal_state_proliferation_warnings": internal_state_flagged,
                "debug_qualification_files": dq_count,
                "project_yml_paths_verified": yml_paths,
                "third_party_notices_verified": notice_count,
                "swift_format_checked_files": formatted_count,
            },
            indent=2,
        )
    )
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
