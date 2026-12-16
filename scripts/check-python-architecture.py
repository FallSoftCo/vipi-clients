#!/usr/bin/env python3
"""Enforce Python ingest architecture, complexity, security/lint, encapsulation, and hygiene gates."""

from __future__ import annotations

import argparse
import ast
from collections import Counter
import json
import os
from pathlib import Path
import re
import shlex
import shutil
import subprocess
import sys
from typing import Any

DEFAULT_ROOT = Path(__file__).resolve().parents[1]
DEFAULT_BASELINE_REL = Path("qa/quality/python-baseline.json")
TARGET_SUBDIR = Path("ops/pronunciation_ingest")

# Sanity-ceiling file LOC bounds (retires the arbitrary 600 LOC cap that forced artificial slicing).
SOFT_WARN_LOC = 1200
HARD_MAX_LOC = 1800
MAX_MCCABE_COMPLEXITY = 15

FATAL_RUFF_PREFIXES = ("E9", "F63", "F7", "F82")
HARDCODED_PATH_RE = re.compile(r"(?:/home/ai/|/mnt/extradrive1/)")
C901_MSG_RE = re.compile(r"`([^`]+)` is too complex \((\d+) > \d+\)")


def resolve_ruff_command() -> list[str]:
    env_cmd = os.environ.get("RUFF")
    if env_cmd:
        return shlex.split(env_cmd)
    if shutil.which("uvx"):
        return ["uvx", "--from", "ruff==0.15.13", "ruff"]
    if shutil.which("ruff"):
        return ["ruff"]
    raise RuntimeError(
        "Could not locate 'uvx' or 'ruff' on PATH (set RUFF env var to override)"
    )


def iter_python_files(target_dir: Path) -> list[Path]:
    return sorted(
        p
        for p in target_dir.rglob("*.py")
        if "__pycache__" not in p.parts and ".pytest_cache" not in p.parts
    )


def is_test_file(path: Path, target_dir: Path) -> bool:
    rel_parts = path.relative_to(target_dir).parts
    return "tests" in rel_parts


def check_file_sizes(
    root: Path, py_files: list[Path], errors: list[str], warnings: list[str]
) -> tuple[int, str]:
    max_loc = 0
    max_file = ""
    for path in py_files:
        loc = len(path.read_text(encoding="utf-8").splitlines())
        rel = path.relative_to(root).as_posix()
        if loc > max_loc:
            max_loc = loc
            max_file = rel
        if loc > HARD_MAX_LOC:
            errors.append(
                f"{rel}: {loc} LOC exceeds {HARD_MAX_LOC} LOC hard monolith sanity ceiling"
            )
        elif loc > SOFT_WARN_LOC:
            warnings.append(
                f"{rel}: {loc} LOC exceeds {SOFT_WARN_LOC} LOC soft monolith warning ceiling "
                f"(hard ceiling {HARD_MAX_LOC})"
            )
    return max_loc, max_file


def collect_private_cross_imports(
    root: Path, target_dir: Path, py_files: list[Path], errors: list[str]
) -> dict[str, int]:
    counts: Counter[str] = Counter()
    for path in py_files:
        if is_test_file(path, target_dir):
            continue
        rel = path.relative_to(root).as_posix()
        try:
            tree = ast.parse(path.read_text(encoding="utf-8"), filename=rel)
        except SyntaxError as exc:
            errors.append(f"{rel}:{exc.lineno}: Python syntax error: {exc.msg}")
            continue
        for node in ast.walk(tree):
            if not isinstance(node, ast.ImportFrom):
                continue
            mod = ("." * node.level) + (node.module or "")
            for alias in node.names:
                name = alias.name
                if name.startswith("_") and not (
                    name.startswith("__") and name.endswith("__")
                ):
                    counts[f"{rel}::{mod}::{name}"] += 1
    return dict(sorted(counts.items()))


def collect_hardcoded_paths(root: Path, py_files: list[Path]) -> dict[str, int]:
    counts: dict[str, int] = {}
    for path in py_files:
        text = path.read_text(encoding="utf-8")
        hits = sum(1 for line in text.splitlines() if HARDCODED_PATH_RE.search(line))
        if hits > 0:
            counts[path.relative_to(root).as_posix()] = hits
    return counts


def run_ruff_metrics(
    root: Path, target_dir: Path, errors: list[str]
) -> tuple[dict[str, int], dict[str, int]]:
    cmd = resolve_ruff_command() + [
        "check",
        "--no-cache",
        "--isolated",
        "--select",
        "E9,F63,F7,F82,C901,BLE,PLW,S",
        "--config",
        f"lint.mccabe.max-complexity={MAX_MCCABE_COMPLEXITY}",
        "--output-format",
        "json",
        str(target_dir),
    ]
    proc = subprocess.run(cmd, cwd=root, capture_output=True, text=True, check=False)
    if proc.returncode not in (0, 1):
        errors.append(
            f"ruff check failed unexpectedly (rc={proc.returncode}): {(proc.stderr or proc.stdout).strip()}"
        )
        return {}, {}

    raw_diags = json.loads(proc.stdout or "[]")
    c901_seen: Counter[str] = Counter()
    c901_complexity: dict[str, int] = {}
    ruff_diags: Counter[str] = Counter()

    for diag in raw_diags:
        code = str(diag.get("code") or "")
        filename = Path(str(diag["filename"])).resolve()
        try:
            rel = filename.relative_to(root).as_posix()
        except ValueError:
            rel = str(filename)
        row = int((diag.get("location") or {}).get("row", 0))
        msg = str(diag.get("message") or "")

        if code.startswith(FATAL_RUFF_PREFIXES) or code == "":
            errors.append(f"{rel}:{row}: [{code or 'SYNTAX'}] {msg}")
            continue

        if is_test_file(filename, target_dir) and code == "S101":
            # pytest tests legitimately rely on `assert`.
            continue

        if code == "C901":
            m = C901_MSG_RE.search(msg)
            fn_name = m.group(1) if m else f"line_{row}"
            score = int(m.group(2)) if m else MAX_MCCABE_COMPLEXITY + 1
            base_key = f"{rel}::{fn_name}"
            c901_seen[base_key] += 1
            key = (
                base_key
                if c901_seen[base_key] == 1
                else f"{base_key}#{c901_seen[base_key]}"
            )
            c901_complexity[key] = score
        else:
            ruff_diags[f"{rel}::{code}"] += 1

    return dict(sorted(c901_complexity.items())), dict(sorted(ruff_diags.items()))


def check_ratchets(
    baseline: dict[str, Any],
    c901_complexity: dict[str, int],
    ruff_diags: dict[str, int],
    private_imports: dict[str, int],
    hardcoded_paths: dict[str, int],
    errors: list[str],
    warnings: list[str],
) -> None:
    # 1. McCabe C901 complexity ratchet
    base_c901: dict[str, int] = baseline.get("c901_complexity", {})
    for key, score in sorted(c901_complexity.items()):
        if key not in base_c901:
            errors.append(
                f"{key}: new function exceeds McCabe C901 limit ({score} > {MAX_MCCABE_COMPLEXITY})"
            )
        elif score > int(base_c901[key]):
            errors.append(
                f"{key}: McCabe C901 complexity regression ({score} > ratcheted baseline {base_c901[key]})"
            )

    # 2. Ruff BLE / PLW / S diagnostics ratchet
    base_diags: dict[str, int] = baseline.get("ruff_diagnostics", {})
    for key, count in sorted(ruff_diags.items()):
        allowed = int(base_diags.get(key, 0))
        if count > allowed:
            errors.append(
                f"{key}: ruff BLE/PLW/S regression ({count} > ratcheted baseline {allowed})"
            )

    # 3. Cross-module private _helper imports ratchet
    base_priv: dict[str, int] = baseline.get("private_cross_imports", {})
    for key, count in sorted(private_imports.items()):
        allowed = int(base_priv.get(key, 0))
        if count > allowed:
            errors.append(
                f"{key}: forbidden new cross-module private '_helper' import "
                f"({count} > ratcheted baseline {allowed}); promote shared helpers to public APIs"
            )

    # 4. Hardcoded /home/ai/ or /mnt/extradrive1/ paths ratchet
    base_paths: dict[str, int] = baseline.get("hardcoded_paths", {})
    for rel, count in sorted(hardcoded_paths.items()):
        allowed = int(base_paths.get(rel, 0))
        if count > allowed:
            errors.append(
                f"{rel}: forbidden new hardcoded '/home/ai/' or '/mnt/extradrive1/' path "
                f"({count} > ratcheted baseline {allowed}); read paths from env vars or CLI args"
            )

    if private_imports:
        warnings.append(
            f"{sum(private_imports.values())} baselined cross-module private '_helper' import(s) remain (ratchet target: 0)"
        )
    if hardcoded_paths:
        warnings.append(
            f"{sum(hardcoded_paths.values())} baselined hardcoded local path(s) remain across {len(hardcoded_paths)} file(s) (ratchet target: 0)"
        )


def build_baseline_payload(
    c901_complexity: dict[str, int],
    ruff_diags: dict[str, int],
    private_imports: dict[str, int],
    hardcoded_paths: dict[str, int],
) -> dict[str, Any]:
    return {
        "schema_version": 1,
        "thresholds": {
            "soft_warn_loc": SOFT_WARN_LOC,
            "hard_max_loc": HARD_MAX_LOC,
            "max_mccabe_complexity": MAX_MCCABE_COMPLEXITY,
        },
        "c901_complexity": c901_complexity,
        "ruff_diagnostics": ruff_diags,
        "private_cross_imports": private_imports,
        "hardcoded_paths": hardcoded_paths,
    }


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument(
        "--root",
        type=Path,
        default=DEFAULT_ROOT,
        help="Repository root directory (default: script parent repo)",
    )
    parser.add_argument(
        "--baseline",
        type=Path,
        default=None,
        help="Path to ratcheted Python baseline JSON (default: <root>/qa/quality/python-baseline.json)",
    )
    parser.add_argument(
        "--write-baseline",
        action="store_true",
        help="Write current metrics to baseline JSON and exit 0",
    )
    args = parser.parse_args()

    root = args.root.resolve()
    target_dir = root / TARGET_SUBDIR
    baseline_path = (
        args.baseline.resolve() if args.baseline else root / DEFAULT_BASELINE_REL
    )

    if not target_dir.is_dir():
        print(f"ERROR: Missing Python ingest directory: {target_dir}", file=sys.stderr)
        return 1

    py_files = iter_python_files(target_dir)
    if not py_files:
        print(f"ERROR: No Python files found under {target_dir}", file=sys.stderr)
        return 1

    errors: list[str] = []
    warnings: list[str] = []

    max_loc, max_file = check_file_sizes(root, py_files, errors, warnings)
    private_imports = collect_private_cross_imports(root, target_dir, py_files, errors)
    hardcoded_paths = collect_hardcoded_paths(root, py_files)
    c901_complexity, ruff_diags = run_ruff_metrics(root, target_dir, errors)

    if args.write_baseline:
        payload = build_baseline_payload(
            c901_complexity, ruff_diags, private_imports, hardcoded_paths
        )
        baseline_path.parent.mkdir(parents=True, exist_ok=True)
        baseline_path.write_text(
            json.dumps(payload, indent=2, sort_keys=True) + "\n", encoding="utf-8"
        )
        print(f"Wrote Python quality baseline to {baseline_path}")
        return 0

    if not baseline_path.is_file():
        errors.append(
            f"Missing Python quality baseline file: {baseline_path} (run with --write-baseline to generate)"
        )
    else:
        baseline = json.loads(baseline_path.read_text(encoding="utf-8"))
        check_ratchets(
            baseline,
            c901_complexity,
            ruff_diags,
            private_imports,
            hardcoded_paths,
            errors,
            warnings,
        )

    if errors:
        print("Python architecture check FAILED:", file=sys.stderr)
        for err in errors:
            print(f"  - {err}", file=sys.stderr)
        return 1

    if warnings:
        print(f"Python architecture warnings ({len(warnings)}):", file=sys.stderr)
        for warn in warnings:
            print(f"  ! {warn}", file=sys.stderr)

    print(
        json.dumps(
            {
                "ok": True,
                "python_files_checked": len(py_files),
                "max_loc": max_loc,
                "largest_file": max_file,
                "soft_loc_guideline": SOFT_WARN_LOC,
                "hard_loc_cap": HARD_MAX_LOC,
                "c901_baselined_functions": len(c901_complexity),
                "ruff_ble_plw_s_baselined_total": sum(ruff_diags.values()),
                "private_cross_imports_total": sum(private_imports.values()),
                "hardcoded_paths_total": sum(hardcoded_paths.values()),
            },
            indent=2,
        )
    )
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
