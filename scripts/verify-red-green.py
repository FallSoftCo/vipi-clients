#!/usr/bin/env python3
"""Causal red-green test proof harness.

Checks out an unfixed base commit in an isolated temporary git worktree, copies
ONLY the specified test file(s) from the fixed revision (or working tree), and
proves the test command:
  1. FAILS on the unfixed base commit for real test-assertion reasons (never
     exit 0, never 0 collected, never command-not-found, never silent skips,
     and never import/syntax errors unless explicitly allowed for new symbols).
  2. PASSES cleanly on the fixed revision (or working tree) with executed > 0
     and zero skips (unless explicitly allowed).

Never modifies the repository's working tree, index, or HEAD.
"""

from __future__ import annotations

import argparse
from dataclasses import asdict, dataclass
import json
import os
from pathlib import Path
import re
import shlex
import shutil
import subprocess
import sys
import tempfile
import time
import xml.etree.ElementTree as ET

PYTEST_COUNT_RE = re.compile(r"\b(\d+)\s+(passed|failed|errors?|skipped|xfailed|xpassed)\b")
PYTEST_NO_TESTS_RE = re.compile(r"\b(?:collected 0 items|no tests ran)\b", re.IGNORECASE)
PYTEST_INTERNAL_OR_USAGE_RE = re.compile(
    r"(?:ERROR: file or directory not found|INTERNALERROR>|usage: pytest)", re.IGNORECASE
)
IMPORT_OR_SYNTAX_ERROR_RE = re.compile(
    r"\b(?:ImportError|ModuleNotFoundError|SyntaxError|IndentationError|unittest\.loader\._FailedTest)\b"
)
COMPILE_ERROR_RE = re.compile(
    r"(?:Unresolved reference:|cannot find symbol|error: cannot find|Compilation failed|"
    r"error: value of type .* has no member|error: cannot find type)"
)
GRADLE_UP_TO_DATE_RE = re.compile(r"\b(?:UP-TO-DATE|NO-SOURCE|FROM-CACHE)\b")
UNITTEST_RAN_RE = re.compile(r"\bRan\s+(\d+)\s+tests?\b")
UNITTEST_FAILED_RE = re.compile(r"\bFAILED\s*\(([^)]+)\)")
UNITTEST_COUNT_KV_RE = re.compile(r"\b(failures|errors|skipped)=(\d+)")
UNITTEST_OK_SKIP_RE = re.compile(r"\bOK\s*\([^)]*skipped=(\d+)")
XCTEST_RE = re.compile(r"Executed\s+(\d+)\s+tests?,\s+with\s+(\d+)\s+failures?")
GRADLE_SUMMARY_RE = re.compile(
    r"(\d+)\s+tests?\s+completed,\s+(\d+)\s+failed(?:,\s+(\d+)\s+skipped)?"
)


@dataclass
class PhaseResult:
    label: str
    returncode: int
    duration_s: float
    runner: str
    executed: int | None
    passed: int | None
    failed: int | None
    errors: int | None
    skipped: int | None
    zero_collected: bool
    output_tail: str


def parse_runner_output(text: str) -> dict[str, int | str | bool | None]:
    """Parse summary counts across pytest, unittest, XCTest, and Gradle output."""
    zero_collected = bool(PYTEST_NO_TESTS_RE.search(text))
    passed = failed = errors = skipped = executed = None
    runner = "unknown"

    # Pytest summary lines usually live at the tail; inspect the last matching summary line.
    pytest_summary = None
    for line in reversed(text.splitlines()):
        matches = PYTEST_COUNT_RE.findall(line)
        if matches and ("===" in line or re.match(r"^\s*\d+\s+(?:passed|failed|error)", line)):
            pytest_summary = matches
            break
    if pytest_summary:
        runner = "pytest"
        counts = {"passed": 0, "failed": 0, "error": 0, "skipped": 0, "xfailed": 0, "xpassed": 0}
        for raw_n, label in pytest_summary:
            key = "error" if label.startswith("error") else label
            counts[key] += int(raw_n)
        passed = counts["passed"] + counts["xpassed"]
        failed = counts["failed"]
        errors = counts["error"]
        skipped = counts["skipped"]
        executed = passed + failed + errors + counts["xfailed"]
        return {
            "runner": runner,
            "executed": executed,
            "passed": passed,
            "failed": failed,
            "errors": errors,
            "skipped": skipped,
            "zero_collected": zero_collected or (executed == 0 and skipped == 0),
        }

    # Python unittest summary.
    ut_ran = list(UNITTEST_RAN_RE.finditer(text))
    if ut_ran:
        runner = "unittest"
        total_ran = int(ut_ran[-1].group(1))
        failed = 0
        errors = 0
        skipped = 0
        ut_fail = list(UNITTEST_FAILED_RE.finditer(text))
        if ut_fail:
            for key, raw_n in UNITTEST_COUNT_KV_RE.findall(ut_fail[-1].group(1)):
                if key == "failures":
                    failed = int(raw_n)
                elif key == "errors":
                    errors = int(raw_n)
                elif key == "skipped":
                    skipped = int(raw_n)
        else:
            ok_skip = list(UNITTEST_OK_SKIP_RE.finditer(text))
            if ok_skip:
                skipped = int(ok_skip[-1].group(1))
        passed = max(0, total_ran - failed - errors - skipped)
        executed = passed + failed + errors
        return {
            "runner": runner,
            "executed": executed,
            "passed": passed,
            "failed": failed,
            "errors": errors,
            "skipped": skipped,
            "zero_collected": total_ran == 0,
        }

    # XCTest summary.
    xc = list(XCTEST_RE.finditer(text))
    if xc:
        runner = "xctest"
        total = int(xc[-1].group(1))
        failed = int(xc[-1].group(2))
        passed = max(0, total - failed)
        skipped_m = re.findall(r"Test Case .* skipped", text)
        skipped = len(skipped_m)
        executed = max(0, total - skipped)
        return {
            "runner": runner,
            "executed": executed,
            "passed": max(0, executed - failed),
            "failed": failed,
            "errors": 0,
            "skipped": skipped,
            "zero_collected": total == 0,
        }

    # Gradle test summary.
    gr = list(GRADLE_SUMMARY_RE.finditer(text))
    if gr:
        runner = "gradle"
        total = int(gr[-1].group(1))
        failed = int(gr[-1].group(2))
        skipped = int(gr[-1].group(3) or 0)
        executed = max(0, total - skipped)
        return {
            "runner": runner,
            "executed": executed,
            "passed": max(0, executed - failed),
            "failed": failed,
            "errors": 0,
            "skipped": skipped,
            "zero_collected": total == 0,
        }

    return {
        "runner": runner,
        "executed": None,
        "passed": None,
        "failed": None,
        "errors": None,
        "skipped": None,
        "zero_collected": zero_collected,
    }


def _git(repo: Path, *args: str, check: bool = True) -> subprocess.CompletedProcess[str]:
    return subprocess.run(
        ["git", *args],
        cwd=repo,
        capture_output=True,
        text=True,
        check=check,
    )


def _normalize_rel(path_str: str) -> str:
    p = Path(path_str)
    if p.is_absolute() or ".." in p.parts:
        raise ValueError(f"Path must be relative inside the repository: {path_str}")
    return p.as_posix()


def _export_file_from_rev(repo: Path, rev: str, rel: str, dest: Path) -> None:
    dest.parent.mkdir(parents=True, exist_ok=True)
    if rev == "WORKTREE":
        src = repo / rel
        if not src.is_file():
            raise FileNotFoundError(f"Test file does not exist in working tree: {rel}")
        shutil.copy2(src, dest)
        return
    proc = subprocess.run(
        ["git", "show", f"{rev}:{rel}"],
        cwd=repo,
        capture_output=True,
        check=False,
    )
    if proc.returncode != 0:
        raise FileNotFoundError(f"Test file '{rel}' does not exist at revision '{rev}'")
    dest.write_bytes(proc.stdout)


def parse_gradle_junit_xml(
    worktree: Path, started_wall: float
) -> dict[str, int | str | bool | None] | None:
    """Sum fresh JUnit XML <testsuite> files written under build/test-results during this phase."""
    xml_files: list[Path] = []
    for results_dir in worktree.rglob("build/test-results"):
        if not results_dir.is_dir():
            continue
        for xml_path in results_dir.rglob("TEST-*.xml"):
            try:
                if xml_path.stat().st_mtime >= started_wall:
                    xml_files.append(xml_path)
            except OSError:
                continue
    if not xml_files:
        return None
    total = failures = errors = skipped = 0
    for xml_path in xml_files:
        try:
            root = ET.parse(xml_path).getroot()
        except ET.ParseError:
            continue
        suites = [root] if root.tag == "testsuite" else list(root.findall(".//testsuite"))
        for suite in suites:
            total += int(suite.attrib.get("tests", "0"))
            failures += int(suite.attrib.get("failures", "0"))
            errors += int(suite.attrib.get("errors", "0"))
            skipped += int(suite.attrib.get("skipped", "0"))
    executed = max(0, total - skipped)
    passed = max(0, executed - failures - errors)
    return {
        "runner": "gradle-junit-xml",
        "executed": executed,
        "passed": passed,
        "failed": failures,
        "errors": errors,
        "skipped": skipped,
        "zero_collected": total == 0,
    }


def _find_repo_path_leak(test_cmd: str, repo: Path, raw_repo: Path) -> str | None:
    """Reject fixed-repo absolute paths in test_cmd except a command-position .venv interpreter."""
    candidates = {str(repo.resolve())}
    raw_str = str(raw_repo)
    if Path(raw_str).is_absolute():
        candidates.add(raw_str.rstrip("/") or "/")

    def _is_allowed_venv_bin(tok: str, base_str: str) -> bool:
        if ".." in Path(tok).parts:
            return False
        pat = re.compile(
            rf"^{re.escape(base_str)}/(?:[^/]+/)*\.venv/bin/(?:pytest|python(?:\d+(?:\.\d+)*)?)$"
        )
        return pat.match(tok) is not None

    def _contains_repo(tok: str, base_str: str) -> bool:
        return re.search(rf"{re.escape(base_str)}(?=$|[/:])", tok) is not None

    try:
        tokens = shlex.split(test_cmd)
    except ValueError:
        for base_str in candidates:
            if _contains_repo(test_cmd, base_str):
                return f"test command references fixed repo path '{base_str}'"
        return None

    separators = {"&&", "||", ";", "|"}
    at_cmd_pos = True
    for tok in tokens:
        if tok in separators:
            at_cmd_pos = True
            continue
        # Handle inline env assignments like PYTHONPATH=... before the actual executable.
        if at_cmd_pos and re.match(r"^[A-Za-z_][A-Za-z0-9_]*=", tok):
            for base_str in candidates:
                if base_str in tok:
                    return (
                        f"env assignment '{tok}' leaks fixed repo path '{base_str}' "
                        f"into RED base worktree"
                    )
            continue
        for base_str in candidates:
            if _contains_repo(tok, base_str):
                if at_cmd_pos and _is_allowed_venv_bin(tok, base_str):
                    break
                return (
                    f"argument '{tok}' leaks fixed repo path '{base_str}' "
                    f"into RED base worktree"
                )
        at_cmd_pos = False
    return None


def _run_phase(
    label: str,
    worktree: Path,
    cwd_subdir: str | None,
    test_cmd: str,
    timeout_s: int,
) -> tuple[PhaseResult, str]:
    run_cwd = (worktree / cwd_subdir) if cwd_subdir else worktree
    if not run_cwd.is_dir():
        raise FileNotFoundError(f"--cwd-subdir does not exist in worktree: {cwd_subdir}")

    env = os.environ.copy()
    existing_pp = env.get("PYTHONPATH", "")
    # Prepend run_cwd so editable installs pointing back to the main repo cannot shadow base worktree code.
    env["PYTHONPATH"] = f"{run_cwd}{os.pathsep}{existing_pp}" if existing_pp else str(run_cwd)
    env["PYTHONDONTWRITEBYTECODE"] = "1"

    started_wall = time.time()
    started = time.monotonic()
    try:
        proc = subprocess.run(
            ["bash", "-c", test_cmd],
            cwd=run_cwd,
            env=env,
            capture_output=True,
            text=True,
            timeout=timeout_s,
            check=False,
        )
        duration = round(time.monotonic() - started, 3)
        combined = proc.stdout + ("\n" if proc.stdout and proc.stderr else "") + proc.stderr
        rc = proc.returncode
    except subprocess.TimeoutExpired as exc:
        duration = round(time.monotonic() - started, 3)
        stdout = exc.stdout.decode() if isinstance(exc.stdout, bytes) else (exc.stdout or "")
        stderr = exc.stderr.decode() if isinstance(exc.stderr, bytes) else (exc.stderr or "")
        combined = stdout + "\n" + stderr + f"\nTIMEOUT after {timeout_s}s"
        rc = 124

    parsed = parse_runner_output(combined)
    if parsed["runner"] == "unknown":
        gradle_xml = parse_gradle_junit_xml(worktree, started_wall)
        if gradle_xml is not None:
            parsed = gradle_xml
    tail = "\n".join(combined.strip().splitlines()[-20:])
    return (
        PhaseResult(
            label=label,
            returncode=rc,
            duration_s=duration,
            runner=str(parsed["runner"]),
            executed=parsed["executed"],  # type: ignore[arg-type]
            passed=parsed["passed"],  # type: ignore[arg-type]
            failed=parsed["failed"],  # type: ignore[arg-type]
            errors=parsed["errors"],  # type: ignore[arg-type]
            skipped=parsed["skipped"],  # type: ignore[arg-type]
            zero_collected=bool(parsed["zero_collected"]),
            output_tail=tail,
        ),
        combined,
    )


def _validate_red(
    red: PhaseResult, combined: str, *, allow_import_error: bool
) -> list[str]:
    reasons: list[str] = []
    if red.returncode == 0:
        reasons.append(
            "RED phase PASSED (exit 0) on the unfixed base commit — test does not reproduce the bug!"
        )
    if red.returncode in {126, 127}:
        reasons.append(
            f"RED phase failed with shell/command error (exit {red.returncode}), not a test failure"
        )
    if red.returncode == 124:
        reasons.append("RED phase timed out instead of deterministically reproducing the bug")
    if red.returncode == 5 or red.zero_collected:
        reasons.append("RED phase collected/executed 0 tests")
    if red.returncode in {3, 4} and (
        red.runner == "pytest" or PYTEST_INTERNAL_OR_USAGE_RE.search(combined)
    ):
        reasons.append(
            f"RED phase hit pytest internal/usage error (exit {red.returncode}); never allowed"
        )
    if red.runner == "pytest" and red.returncode == 2 and not allow_import_error:
        reasons.append(
            "RED phase hit pytest collection/import/syntax error (exit 2); "
            "pass --allow-import-error only when testing a genuinely brand-new public symbol"
        )
    imp_match = IMPORT_OR_SYNTAX_ERROR_RE.search(combined)
    if imp_match and not allow_import_error:
        reasons.append(
            f"RED phase hit import/syntax/loader error ({imp_match.group(0)}); "
            "pass --allow-import-error only when testing a genuinely brand-new public symbol"
        )
    if red.runner == "unknown":
        is_compile_or_import = bool(imp_match or COMPILE_ERROR_RE.search(combined))
        if not (
            allow_import_error
            and is_compile_or_import
            and red.returncode not in {0, 3, 4, 5, 124, 126, 127}
        ):
            hint = ""
            if GRADLE_UP_TO_DATE_RE.search(combined):
                hint = " (Gradle output showed UP-TO-DATE/cached with no fresh TEST-*.xml — pass --rerun-tasks)"
            reasons.append(
                f"RED phase runner output is unknown/unrecognized{hint}; "
                "cannot prove a real test failure occurred"
            )
    elif not (red.returncode == 2 and allow_import_error):
        fail_total = (red.failed or 0) + (red.errors or 0)
        if fail_total == 0:
            reasons.append(
                f"RED phase reported 0 failures/errors in {red.runner} summary (exit {red.returncode})"
            )
    return reasons


def _validate_green(
    green: PhaseResult, combined: str, red: PhaseResult, *, allow_skips: bool
) -> list[str]:
    reasons: list[str] = []
    if green.returncode != 0:
        reasons.append(f"GREEN phase FAILED (exit {green.returncode}) on the fixed revision")
    if green.zero_collected:
        reasons.append("GREEN phase collected/executed 0 tests")
    if green.runner == "unknown":
        hint = ""
        if GRADLE_UP_TO_DATE_RE.search(combined):
            hint = " (Gradle output showed UP-TO-DATE/cached with no fresh TEST-*.xml — pass --rerun-tasks)"
        reasons.append(
            f"GREEN phase runner output is unknown/unrecognized{hint}; "
            "cannot prove tests actually executed and passed"
        )
    else:
        if (green.executed or 0) <= 0:
            reasons.append(
                f"GREEN phase executed 0 tests in {green.runner} (skipped={green.skipped})"
            )
        if not allow_skips and (green.skipped or 0) > 0:
            reasons.append(
                f"GREEN phase skipped {green.skipped} test(s); skips are rejected without --allow-skips"
            )
        if (
            red.executed is not None
            and green.executed is not None
            and green.executed < red.executed
        ):
            reasons.append(
                f"GREEN phase executed fewer tests ({green.executed}) than RED ({red.executed})"
            )
    return reasons


def _changed_files_between(repo: Path, base_sha: str, fixed_rev: str) -> set[str]:
    if fixed_rev == "WORKTREE":
        tracked = _git(repo, "diff", "--name-only", base_sha).stdout.splitlines()
        untracked = _git(
            repo, "ls-files", "--others", "--exclude-standard"
        ).stdout.splitlines()
        return {line.strip() for line in tracked + untracked if line.strip()}
    return {
        line.strip()
        for line in _git(repo, "diff", "--name-only", base_sha, fixed_rev).stdout.splitlines()
        if line.strip()
    }


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--repo", type=Path, default=Path.cwd(), help="Target git repo path")
    parser.add_argument("--base", required=True, help="Unfixed base commit/ref")
    parser.add_argument(
        "--fixed-rev",
        default="WORKTREE",
        help="Fixed revision commit/ref, or WORKTREE for the current working tree (default)",
    )
    parser.add_argument(
        "--test-file",
        action="append",
        required=True,
        help="Relative path of new/changed test file copied onto --base (repeatable)",
    )
    parser.add_argument(
        "--prod-file",
        action="append",
        required=True,
        help="Relative path of production file claimed fixed (every entry must differ from --base; never copied to --base)",
    )
    parser.add_argument(
        "--cwd-subdir",
        default=None,
        help="Subdirectory relative to repo root where --test-cmd runs",
    )
    parser.add_argument("--test-cmd", required=True, help="Test command to run in both phases")
    parser.add_argument("--timeout", type=int, default=300, help="Per-phase timeout in seconds")
    parser.add_argument(
        "--allow-import-error",
        action="store_true",
        help="Allow pytest exit 2 on RED phase when testing a genuinely brand-new public symbol",
    )
    parser.add_argument(
        "--allow-skips",
        action="store_true",
        help="Allow skipped tests in GREEN phase (default: reject any skip)",
    )
    args = parser.parse_args()

    repo = args.repo.resolve()
    try:
        test_files = [_normalize_rel(p) for p in args.test_file]
        prod_files = [_normalize_rel(p) for p in args.prod_file]
    except ValueError as exc:
        print(f"ERROR: {exc}", file=sys.stderr)
        return 2

    overlap = sorted(set(test_files) & set(prod_files))
    if overlap:
        print(
            f"ERROR: --test-file and --prod-file must not overlap: {overlap}",
            file=sys.stderr,
        )
        return 2

    base_check = _git(repo, "rev-parse", "--verify", f"{args.base}^{{commit}}", check=False)
    if base_check.returncode != 0:
        print(f"ERROR: invalid --base commit '{args.base}' in {repo}", file=sys.stderr)
        return 2
    base_sha = base_check.stdout.strip()

    fixed_rev = args.fixed_rev
    if fixed_rev != "WORKTREE":
        fix_check = _git(repo, "rev-parse", "--verify", f"{fixed_rev}^{{commit}}", check=False)
        if fix_check.returncode != 0:
            print(f"ERROR: invalid --fixed-rev commit '{fixed_rev}' in {repo}", file=sys.stderr)
            return 2
        fixed_rev = fix_check.stdout.strip()

    leak_error = _find_repo_path_leak(args.test_cmd, repo, args.repo)
    if leak_error is not None:
        print(f"ERROR: {leak_error}", file=sys.stderr)
        return 2

    changed = _changed_files_between(repo, base_sha, fixed_rev)
    unchanged_prod = [p for p in prod_files if p not in changed]
    if unchanged_prod:
        print(
            f"ERROR: declared --prod-file path(s) did not change between "
            f"{base_sha[:8]} and {fixed_rev[:8] if fixed_rev != 'WORKTREE' else 'WORKTREE'}: "
            f"{unchanged_prod}",
            file=sys.stderr,
        )
        return 1
    missing_from_changed: list[str] = []

    base_wt_dir = Path(tempfile.mkdtemp(prefix="vipi-red-green-base-"))
    green_wt_dir: Path | None = None
    red: PhaseResult | None = None
    green: PhaseResult | None = None
    failures: list[str] = []

    try:
        _git(repo, "worktree", "add", "--detach", str(base_wt_dir), base_sha)
        for rel in test_files:
            _export_file_from_rev(repo, fixed_rev, rel, base_wt_dir / rel)

        red, red_combined = _run_phase(
            "red", base_wt_dir, args.cwd_subdir, args.test_cmd, args.timeout
        )
        failures.extend(
            _validate_red(red, red_combined, allow_import_error=args.allow_import_error)
        )

        if fixed_rev == "WORKTREE":
            green_root = repo
        else:
            green_wt_dir = Path(tempfile.mkdtemp(prefix="vipi-red-green-fix-"))
            _git(repo, "worktree", "add", "--detach", str(green_wt_dir), fixed_rev)
            green_root = green_wt_dir

        green, green_combined = _run_phase(
            "green", green_root, args.cwd_subdir, args.test_cmd, args.timeout
        )
        failures.extend(
            _validate_green(green, green_combined, red, allow_skips=args.allow_skips)
        )
    except Exception as exc:  # noqa: BLE001 - report setup error cleanly after worktree cleanup
        failures.append(f"Harness error: {exc}")
    finally:
        for wt in (base_wt_dir, green_wt_dir):
            if wt is not None and wt.exists():
                _git(repo, "worktree", "remove", "--force", str(wt), check=False)
                if wt.exists():
                    shutil.rmtree(wt, ignore_errors=True)
        _git(repo, "worktree", "prune", check=False)

    payload = {
        "verdict": "CAUSAL_RED_GREEN_VERIFIED" if not failures else "REJECTED",
        "repo": str(repo),
        "base_commit": base_sha,
        "fixed_rev": fixed_rev,
        "test_files": test_files,
        "prod_files": prod_files,
        "unchanged_prod_files": missing_from_changed,
        "red": asdict(red) if red else None,
        "green": asdict(green) if green else None,
        "reasons": failures,
    }
    print(json.dumps(payload, indent=2))
    return 0 if not failures else 1


if __name__ == "__main__":
    raise SystemExit(main())
