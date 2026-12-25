#!/usr/bin/env python3
"""Detect diff-level behavioral anti-patterns in Vipi client diffs (pure stdlib)."""

from __future__ import annotations

import argparse
import ast
from collections import Counter
from dataclasses import dataclass, field
import json
from pathlib import Path
import re
import subprocess
import sys
from typing import Any

PROD_PREFIXES = (
    "android/app/src/main/",
    "android/core/src/main/",
    "ios/Vipi/",
    "ios/VipiCore/Sources/",
    "ios/VipiClip/",
    "ios/VipiNotificationService/",
)
ANDROID_TEST_RE = re.compile(r"^android/[^/]+/src/(test|androidTest)/")
IOS_TEST_PREFIXES = (
    "ios/VipiCryptoTests/",
    "ios/VipiCore/Tests/",
    "ios/VipiUITests/",
    "ios/VipiClipUITests/",
)
SCRIPT_TEST_RE = re.compile(r"^(?:scripts/test-.*\.py|ops/.+/tests/test_.*\.py)$")

SOURCE_EXTS = (".swift", ".kt", ".kts", ".java", ".py")

HUNK_RE = re.compile(r"^@@ -(\d+)(?:,(\d+))? \+(\d+)(?:,(\d+))? @@")
DIFF_FILE_RE = re.compile(r"^diff --git a/(.+?) b/(.+?)$")

# 1. Weakened/skipped tests
SKIP_MARKER_RE = re.compile(
    r"(?:@Ignore\b|@Disabled\b|@unittest\.skip(?:If|Unless)?\b|"
    r"@pytest\.mark\.(?:skip|skipif|xfail)\b|"
    r"\bXCTSkip(?:If|Unless)?\s*\(|\bself\.skipTest\s*\(|"
    r"\bpytest\.(?:skip|importorskip)\s*\(|"
    r"\bassumeTrue\s*\(\s*false\b|\bassumeFalse\s*\(\s*true\b|"
    r"\.disabled\s*\()"
)
TAUTOLOGY_RE = re.compile(
    r"(?:\bassertTrue\s*\(\s*true\s*\)|\bassertFalse\s*\(\s*false\s*\)|"
    r"\bXCTAssertTrue\s*\(\s*true\s*\)|\bXCTAssertFalse\s*\(\s*false\s*\)|"
    r"\bXCTAssert\s*\(\s*true\s*\)|"
    r"\bself\.assertTrue\s*\(\s*True\s*\)|\bself\.assertFalse\s*\(\s*False\s*\)|"
    r"^\s*assert\s+True\b|"
    r"^\s*assert\s+([A-Za-z0-9_.\"']+)\s*==\s*\1\s*$|"
    r"\b(?:assertEquals?|XCTAssertEqual|self\.assertEqual)\s*\(\s*([^,\n]+?)\s*,\s*\2\s*\))"
)
ASSERT_CALL_RE = re.compile(
    r"(?:\bXCTAssert\w*\s*\(|\bXCTFail\s*\(|\bself\.assert\w*\s*\(|"
    r"\bassert(?:Equals|NotEquals|Equal|NotEqual|True|False|Null|NotNull|Same|NotSame|"
    r"Throws|Fail|ContentEquals|That|Is|IsNot|Contains|FailsWith)\s*\(|"
    r"\bfail\s*\(|^\s*assert\s+)"
)
TEST_ENTRYPOINT_RE = re.compile(
    r"(?:@Test\b|\bfunc\s+test\w*\s*\(|^\s*(?:async\s+)?def\s+test_\w*\s*\()"
)

# 2. Silent exception swallowing
INLINE_EMPTY_CATCH_RE = re.compile(
    r"\bcatch\b[^{;\n]*\{\s*(?:(?://[^\n]*|/\*.*?\*/)\s*)*\}"
)
OPEN_CATCH_RE = re.compile(r"\bcatch\b[^{;\n]*\{\s*(?://.*)?$")
RUN_CATCHING_SWALLOW_RE = re.compile(
    r"\brunCatching\s*\{.*?\}\s*\.\s*(?:getOrNull\s*\(|getOrDefault\s*\(|onFailure\s*\{\s*\})"
)
RUN_CATCHING_CHAIN_RE = re.compile(r"\.\s*(?:getOrNull\s*\(|onFailure\s*\{\s*\})")
PY_EXCEPT_PASS_RE = re.compile(r"^\s*except\b[^:]*:\s*(?:pass|\.\.\.)\s*(?:#.*)?$")

# 3. Sibling guard asymmetry
AUTH_USER_NULL_RE = re.compile(r"\b(?:userID|activeUserId)\s*==\s*null\b")
AUTH_USER_NONNULL_RE = re.compile(r"\b(?:userID|activeUserId)\s*!=\s*null\b")
AUTH_COMPOUND_NULL_RE = re.compile(
    r"\b(?:userID|activeUserId)\s*==\s*null\s*&&\s*profile\s*==\s*null\b"
)
DEBUG_SYMBOL_DECL_RE = re.compile(
    r"\b(?:final\s+)?(?:class|struct|enum|actor|func)\s+"
    r"(MainThreadHangWatchdog|QualificationLaunch|QualificationHooks)\b"
)
DEBUG_HOOK_USE_RE = re.compile(
    r'(?:XCTestConfigurationFilePath|VIPI_HANG_WATCHDOG|hasPrefix\(\s*"-vipi-"\s*\)|'
    r"MainThreadHangWatchdog\b)"
)
IF_DEBUG_RE = re.compile(r"^\s*#\s*if\b.*\bDEBUG\b")
IF_ANY_RE = re.compile(r"^\s*#\s*if\b")
ELSE_RE = re.compile(r"^\s*#\s*else\b|^\s*#\s*elseif\b")
ENDIF_RE = re.compile(r"^\s*#\s*endif\b")
EPOCH_CHECK_RE = re.compile(r"\b(?:requestResetEpoch|resetEpoch|navigationEpoch)\b")
ASYNC_TASK_START_RE = re.compile(
    r"\b(?:Task(?:\.detached)?\s*\{|DispatchQueue\.\w+\.async)"
)

# 4. UI ownership / layout
OBSERVABLE_RE = re.compile(r"@Observable\b")
SWIFTUI_OWNED_TYPE_RE = re.compile(
    r"\b(?:ScrollPosition|FocusState|ScrollViewProxy|TextSelection)\b"
)
SCROLL_BINDABLE_RE = re.compile(r"\.scrollPosition\s*\(\s*Bindable\s*\(")
LAYOUT_API_RE = re.compile(
    r"(?:\.safeAreaInset\s*\(|\bSubcomposeLayout\b|\bBoxWithConstraints\b|\bIntrinsicSize\b)"
)
STATE_REMOVED_RE = re.compile(r"@State\b")

# 5. Fallback-to-source / overloaded sentinel
SOURCE_FALLBACK_RE = re.compile(
    r"(?:\?\?\s*(?:article\.title|paragraph\.text|sourceText|originalText|chunk)\b|"
    r"\breturn\s+(?:chunk|sourceText|originalText|rawText)\b)"
)
PENDING_CLEAR_RE = re.compile(r"\bpendingOutboundSignals\.clear\s*\(")
START_FG_RE = re.compile(r"\bstartForeground\s*\(([^()]*)\)")
AUTO_INIT_TRUE_RE = re.compile(r"\bisAutoInitEnabled\s*=\s*true\b")
IDENTITY_MARKER_NIL_RE = re.compile(r'"identity-change"\s*(?:!=|==)\s*(?:nil|null)')

# 6. Unbounded loop / unguarded teardown
WHILE_TRUE_RE = re.compile(r"\bwhile\s*\(?\s*true\s*\)?\s*\{?")
TEARDOWN_CALL_RE = re.compile(
    r"(?:\bunregisterAudioRecordingCallback\s*\(|\bunregisterCallback\s*\(|"
    r"\bunregisterReceiver\s*\(|\babandonAudioFocus\w*\s*\(|"
    r"\.release\s*\(|\.close\s*\()"
)
TEARDOWN_GUARD_RE = re.compile(r"\b(?:finally|defer|use)\s*\{")

DECODER_PATH_HINT_RE = re.compile(
    r"(?:Decoder|Codec|Parser|Speech|Audio|Media|Ogg|Opus|Stream|Reader|Immersion)",
    re.I,
)
COMMENT_LINE_RE = re.compile(r"^\s*(?://|#|/\*|\*)")


@dataclass
class DiffHunk:
    old_start: int
    new_start: int
    lines: list[tuple[str, str, int | None, int | None]] = field(default_factory=list)


@dataclass
class FileDiff:
    old_path: str
    new_path: str
    is_new: bool = False
    is_deleted: bool = False
    hunks: list[DiffHunk] = field(default_factory=list)

    @property
    def path(self) -> str:
        return self.new_path if self.new_path != "/dev/null" else self.old_path

    def added_lines(self) -> list[tuple[int, str]]:
        out: list[tuple[int, str]] = []
        for hunk in self.hunks:
            for kind, text, _, new_no in hunk.lines:
                if kind == "+" and new_no is not None:
                    out.append((new_no, text))
        return out

    def removed_lines(self) -> list[tuple[int, str]]:
        out: list[tuple[int, str]] = []
        for hunk in self.hunks:
            for kind, text, old_no, _ in hunk.lines:
                if kind == "-" and old_no is not None:
                    out.append((old_no, text))
        return out


@dataclass
class Finding:
    category: str
    severity: str
    file: str
    line: int
    message: str
    kb_ids: list[str]
    snippet: str = ""

    def to_dict(self) -> dict[str, Any]:
        return {
            "category": self.category,
            "severity": self.severity,
            "file": self.file,
            "line": self.line,
            "message": self.message,
            "kb_ids": self.kb_ids,
            "snippet": self.snippet,
        }


def is_prod_file(path: str) -> bool:
    return path.startswith(PROD_PREFIXES)


def is_test_file(path: str) -> bool:
    return (
        bool(ANDROID_TEST_RE.match(path))
        or path.startswith(IOS_TEST_PREFIXES)
        or bool(SCRIPT_TEST_RE.match(path))
    )


def is_source_file(path: str) -> bool:
    return path.endswith(SOURCE_EXTS)


def is_comment_only(line: str) -> bool:
    stripped = line.strip()
    return not stripped or bool(COMMENT_LINE_RE.match(stripped))


def parse_unified_diff(diff_text: str) -> list[FileDiff]:
    files: list[FileDiff] = []
    cur_file: FileDiff | None = None
    cur_hunk: DiffHunk | None = None
    old_no = 0
    new_no = 0

    for raw_line in diff_text.splitlines():
        if raw_line.startswith("diff --git "):
            cur_file = None
            cur_hunk = None
            match = DIFF_FILE_RE.match(raw_line)
            if match:
                cur_file = FileDiff(old_path=match.group(1), new_path=match.group(2))
                files.append(cur_file)
            continue
        if cur_file is None:
            continue
        if cur_hunk is None and raw_line.startswith("new file mode "):
            cur_file.is_new = True
            continue
        if cur_hunk is None and raw_line.startswith("deleted file mode "):
            cur_file.is_deleted = True
            continue
        if cur_hunk is None and raw_line.startswith("--- "):
            p = raw_line[4:].strip()
            if p.startswith("a/"):
                cur_file.old_path = p[2:]
            elif p == "/dev/null":
                cur_file.old_path = p
            continue
        if cur_hunk is None and raw_line.startswith("+++ "):
            p = raw_line[4:].strip()
            if p.startswith("b/"):
                cur_file.new_path = p[2:]
            elif p == "/dev/null":
                cur_file.new_path = p
            continue
        if raw_line.startswith("@@ "):
            match = HUNK_RE.match(raw_line)
            if match:
                old_no = int(match.group(1))
                new_no = int(match.group(3))
                cur_hunk = DiffHunk(old_start=old_no, new_start=new_no)
                cur_file.hunks.append(cur_hunk)
            continue
        if cur_hunk is None:
            continue
        if raw_line.startswith("+"):
            cur_hunk.lines.append(("+", raw_line[1:], None, new_no))
            new_no += 1
        elif raw_line.startswith("-"):
            cur_hunk.lines.append(("-", raw_line[1:], old_no, None))
            old_no += 1
        elif raw_line.startswith(" "):
            cur_hunk.lines.append((" ", raw_line[1:], old_no, new_no))
            old_no += 1
            new_no += 1
    return files


def read_image(
    repo_root: Path, path: str, *, mode: str, rev: str | None, side: str
) -> str | None:
    if mode == "stdin":
        return None
    if side == "post":
        spec = f":{path}" if mode == "staged" else f"{rev}:{path}"
    else:
        spec = f"HEAD:{path}" if mode == "staged" else f"{rev}^:{path}"
    result = subprocess.run(
        ["git", "-C", str(repo_root), "show", spec],
        capture_output=True,
        check=False,
    )
    if result.returncode != 0 or b"\x00" in result.stdout:
        return None
    try:
        return result.stdout.decode("utf-8")
    except UnicodeDecodeError:
        return None


def read_post_image(
    repo_root: Path, path: str, *, mode: str, rev: str | None
) -> str | None:
    return read_image(repo_root, path, mode=mode, rev=rev, side="post")


def debug_guard_map(text: str) -> list[bool]:
    """Return 0-indexed bool per line indicating whether it sits strictly inside #if DEBUG."""
    stack: list[tuple[bool, bool]] = []  # (is_debug_frame, active_debug_branch)
    guarded: list[bool] = []
    for line in text.splitlines():
        if IF_DEBUG_RE.match(line):
            stack.append((True, True))
            guarded.append(True)
            continue
        if IF_ANY_RE.match(line):
            stack.append((False, False))
            guarded.append(any(active for _, active in stack))
            continue
        if ELSE_RE.match(line):
            if stack:
                is_dbg, _ = stack[-1]
                # #else branch of #if DEBUG is Release (NOT debug)!
                stack[-1] = (is_dbg, False if is_dbg else False)
            guarded.append(any(active for _, active in stack))
            continue
        if ENDIF_RE.match(line):
            guarded.append(any(active for _, active in stack))
            if stack:
                stack.pop()
            continue
        guarded.append(any(active for _, active in stack))
    return guarded


def is_line_debug_guarded(
    line_no: int,
    hunk_lines: list[tuple[str, str, int | None, int | None]],
    post_image: str | None,
) -> bool:
    if post_image is not None:
        gmap = debug_guard_map(post_image)
        if 1 <= line_no <= len(gmap):
            return gmap[line_no - 1]
    # Fallback for --diff-stdin: scan hunk preceding lines.
    depth_debug = 0
    for kind, text, _, new_no in hunk_lines:
        if kind == "-":
            continue
        if IF_DEBUG_RE.match(text):
            depth_debug += 1
        elif ELSE_RE.match(text) and depth_debug > 0:
            depth_debug -= 1
        elif ENDIF_RE.match(text) and depth_debug > 0:
            depth_debug -= 1
        if new_no == line_no:
            return depth_debug > 0
    return False


def strip_comments_and_strings(text: str, *, is_swift: bool) -> tuple[str, str]:
    """Return (no_comments_no_strings, no_comments_only) preserving line numbers and offsets."""
    n = len(text)
    no_cs = list(text)
    no_c = list(text)
    i = 0
    block_depth = 0
    while i < n:
        ch = text[i]
        nxt = text[i + 1] if i + 1 < n else ""
        if block_depth > 0:
            if is_swift and ch == "/" and nxt == "*":
                block_depth += 1
                no_cs[i] = no_c[i] = " "
                no_cs[i + 1] = no_c[i + 1] = " "
                i += 2
                continue
            if ch == "*" and nxt == "/":
                block_depth -= 1
                no_cs[i] = no_c[i] = " "
                no_cs[i + 1] = no_c[i + 1] = " "
                i += 2
                continue
            if ch != "\n":
                no_cs[i] = no_c[i] = " "
            i += 1
            continue
        if ch == "/" and nxt == "/":
            while i < n and text[i] != "\n":
                no_cs[i] = no_c[i] = " "
                i += 1
            continue
        if ch == "/" and nxt == "*":
            block_depth = 1
            no_cs[i] = no_c[i] = " "
            no_cs[i + 1] = no_c[i + 1] = " "
            i += 2
            continue
        if text[i : i + 3] == '"""':
            i += 3
            while i < n:
                if text[i : i + 3] == '"""':
                    i += 3
                    break
                if text[i] != "\n":
                    no_cs[i] = " "
                i += 1
            continue
        if ch == '"':
            i += 1
            while i < n:
                c = text[i]
                if c == "\\" and i + 1 < n:
                    if text[i] != "\n":
                        no_cs[i] = " "
                    if text[i + 1] != "\n":
                        no_cs[i + 1] = " "
                    i += 2
                    continue
                if c == '"':
                    i += 1
                    break
                if c != "\n":
                    no_cs[i] = " "
                i += 1
            continue
        if not is_swift and ch == "'":
            i += 1
            while i < n:
                c = text[i]
                if c == "\\" and i + 1 < n:
                    if text[i] != "\n":
                        no_cs[i] = " "
                    if text[i + 1] != "\n":
                        no_cs[i + 1] = " "
                    i += 2
                    continue
                if c == "'":
                    i += 1
                    break
                if c != "\n":
                    no_cs[i] = " "
                i += 1
            continue
        i += 1
    return "".join(no_cs), "".join(no_c)


def _ast_dotted_name(node: ast.AST) -> str:
    parts: list[str] = []
    cur: ast.AST | None = node
    while isinstance(cur, ast.Attribute):
        parts.append(cur.attr)
        cur = cur.value
    if isinstance(cur, ast.Name):
        parts.append(cur.id)
    return ".".join(reversed(parts))


def _py_test_metrics(
    source: str,
) -> tuple[int, int, list[tuple[int, str]], list[tuple[int, str]]] | None:
    try:
        tree = ast.parse(source)
    except SyntaxError:
        return None

    test_count = 0
    assert_count = 0
    skips: list[tuple[int, str]] = []
    tautologies: list[tuple[int, str]] = []
    skip_decorators = frozenset(
        {
            "unittest.skip",
            "unittest.skipIf",
            "unittest.skipUnless",
            "skip",
            "skipIf",
            "skipUnless",
            "pytest.mark.skip",
            "pytest.mark.skipif",
            "pytest.mark.xfail",
            "mark.skip",
            "mark.skipif",
            "mark.xfail",
        }
    )
    skip_calls = frozenset({"self.skipTest", "pytest.skip", "pytest.importorskip"})

    for node in ast.walk(tree):
        if isinstance(node, (ast.FunctionDef, ast.AsyncFunctionDef, ast.ClassDef)):
            if isinstance(
                node, (ast.FunctionDef, ast.AsyncFunctionDef)
            ) and node.name.startswith("test_"):
                test_count += 1
            for dec in node.decorator_list:
                target = dec.func if isinstance(dec, ast.Call) else dec
                name = _ast_dotted_name(target)
                if name in skip_decorators:
                    skips.append((dec.lineno, f"@{name}"))
        elif isinstance(node, ast.Assert):
            assert_count += 1
            if isinstance(node.test, ast.Constant) and node.test.value is True:
                tautologies.append((node.lineno, "assert True"))
            elif (
                isinstance(node.test, ast.Compare)
                and len(node.test.ops) == 1
                and isinstance(node.test.ops[0], ast.Eq)
                and len(node.test.comparators) == 1
                and ast.dump(node.test.left) == ast.dump(node.test.comparators[0])
            ):
                tautologies.append((node.lineno, "assert x == x"))
        elif isinstance(node, ast.Call):
            name = _ast_dotted_name(node.func)
            leaf = name.rsplit(".", 1)[-1]
            if name in skip_calls:
                skips.append((node.lineno, f"{name}()"))
            if leaf.startswith("assert") or name in ("self.fail", "pytest.fail"):
                assert_count += 1
            if (
                leaf == "assertTrue"
                and node.args
                and isinstance(node.args[0], ast.Constant)
                and node.args[0].value is True
            ):
                tautologies.append((node.lineno, f"{name}(True)"))
            elif (
                leaf == "assertFalse"
                and node.args
                and isinstance(node.args[0], ast.Constant)
                and node.args[0].value is False
            ):
                tautologies.append((node.lineno, f"{name}(False)"))
            elif (
                leaf in ("assertEqual", "assertEquals")
                and len(node.args) >= 2
                and ast.dump(node.args[0]) == ast.dump(node.args[1])
            ):
                tautologies.append((node.lineno, f"{name}(x, x)"))

    return test_count, assert_count, skips, tautologies


def _detect_py_weakened_tests_ast(
    path: str, pre_image: str | None, post_image: str | None
) -> list[Finding] | None:
    if post_image is None:
        return None
    post_metrics = _py_test_metrics(post_image)
    if post_metrics is None:
        return None
    if pre_image is None:
        pre_metrics = (0, 0, [], [])
    else:
        pre_metrics = _py_test_metrics(pre_image) or (0, 0, [], [])

    pre_tests, pre_asserts, pre_skips, pre_tauts = pre_metrics
    post_tests, post_asserts, post_skips, post_tauts = post_metrics
    findings: list[Finding] = []

    pre_skip_counts = Counter(label for _, label in pre_skips)
    for lineno, label in post_skips:
        if pre_skip_counts[label] > 0:
            pre_skip_counts[label] -= 1
        else:
            findings.append(
                Finding(
                    category="weakened_tests",
                    severity="error",
                    file=path,
                    line=lineno,
                    message="Added skipped/disabled test marker",
                    kb_ids=["KB-IOS-I16.4", "KB-AND-A15.6"],
                    snippet=label,
                )
            )

    pre_taut_counts = Counter(label for _, label in pre_tauts)
    for lineno, label in post_tauts:
        if pre_taut_counts[label] > 0:
            pre_taut_counts[label] -= 1
        else:
            findings.append(
                Finding(
                    category="weakened_tests",
                    severity="error",
                    file=path,
                    line=lineno,
                    message="Added tautological assertion",
                    kb_ids=["KB-IOS-I16.4", "KB-AND-A15.6"],
                    snippet=label,
                )
            )

    if post_asserts < pre_asserts:
        findings.append(
            Finding(
                category="weakened_tests",
                severity="error",
                file=path,
                line=1,
                message=(
                    f"Net assertion count decreased ({pre_asserts} -> {post_asserts})"
                ),
                kb_ids=["KB-IOS-I16.4", "KB-AND-A15.6"],
            )
        )
    if post_tests < pre_tests:
        findings.append(
            Finding(
                category="weakened_tests",
                severity="error",
                file=path,
                line=1,
                message=(
                    f"Net test-entrypoint count decreased ({pre_tests} -> {post_tests})"
                ),
                kb_ids=["KB-IOS-I16.4", "KB-AND-A15.6"],
            )
        )
    return findings


def detect_weakened_tests(
    fd: FileDiff,
    pre_image: str | None = None,
    post_image: str | None = None,
) -> list[Finding]:
    old_is_test = is_test_file(fd.old_path) and fd.old_path != "/dev/null"
    new_is_test = is_test_file(fd.new_path) and fd.new_path != "/dev/null"

    # Bypass A: deleted test file or renamed outside test directories.
    if (fd.is_deleted or fd.new_path == "/dev/null") and old_is_test:
        return [
            Finding(
                category="weakened_tests",
                severity="error",
                file=fd.old_path,
                line=1,
                message="Deleted test file",
                kb_ids=["KB-IOS-I16.4", "KB-AND-A15.6"],
            )
        ]
    if old_is_test and not new_is_test and fd.old_path != fd.new_path:
        return [
            Finding(
                category="weakened_tests",
                severity="error",
                file=fd.old_path,
                line=1,
                message=f"Renamed test file outside test path ({fd.old_path} -> {fd.new_path})",
                kb_ids=["KB-IOS-I16.4", "KB-AND-A15.6"],
            )
        ]

    path = fd.path
    if not is_test_file(path) or not is_source_file(path):
        return []

    if path.endswith(".py"):
        ast_findings = _detect_py_weakened_tests_ast(path, pre_image, post_image)
        if ast_findings is not None:
            return ast_findings
        # Fallback for --diff-stdin without full file image.
        added = fd.added_lines()
        removed = fd.removed_lines()
        findings: list[Finding] = []
        added_asserts = 0
        removed_asserts = 0
        added_tests = 0
        removed_tests = 0
        for line_no, text in added:
            stripped = text.strip()
            if not stripped or stripped.startswith("#"):
                continue
            try:
                tree = ast.parse(stripped)
            except SyntaxError:
                if TEST_ENTRYPOINT_RE.search(stripped):
                    added_tests += 1
                if SKIP_MARKER_RE.search(stripped):
                    findings.append(
                        Finding(
                            category="weakened_tests",
                            severity="error",
                            file=path,
                            line=line_no,
                            message="Added skipped/disabled test marker",
                            kb_ids=["KB-IOS-I16.4", "KB-AND-A15.6"],
                            snippet=stripped[:120],
                        )
                    )
                continue
            # Ignore standalone string literal constants.
            if (
                len(tree.body) == 1
                and isinstance(tree.body[0], ast.Expr)
                and isinstance(tree.body[0].value, ast.Constant)
                and isinstance(tree.body[0].value.value, str)
            ):
                continue
            if SKIP_MARKER_RE.search(stripped):
                findings.append(
                    Finding(
                        category="weakened_tests",
                        severity="error",
                        file=path,
                        line=line_no,
                        message="Added skipped/disabled test marker",
                        kb_ids=["KB-IOS-I16.4", "KB-AND-A15.6"],
                        snippet=stripped[:120],
                    )
                )
            if TAUTOLOGY_RE.search(stripped):
                findings.append(
                    Finding(
                        category="weakened_tests",
                        severity="error",
                        file=path,
                        line=line_no,
                        message="Added tautological assertion",
                        kb_ids=["KB-IOS-I16.4", "KB-AND-A15.6"],
                        snippet=stripped[:120],
                    )
                )
            if ASSERT_CALL_RE.search(stripped):
                added_asserts += 1
            if TEST_ENTRYPOINT_RE.search(stripped):
                added_tests += 1
        for _, text in removed:
            stripped = text.strip()
            if not stripped or stripped.startswith("#"):
                continue
            if ASSERT_CALL_RE.search(stripped):
                removed_asserts += 1
            if TEST_ENTRYPOINT_RE.search(stripped):
                removed_tests += 1
        if removed_asserts > added_asserts:
            findings.append(
                Finding(
                    category="weakened_tests",
                    severity="error",
                    file=path,
                    line=removed[0][0] if removed else 1,
                    message=(
                        f"Net assertion count decreased "
                        f"({removed_asserts} removed, {added_asserts} added)"
                    ),
                    kb_ids=["KB-IOS-I16.4", "KB-AND-A15.6"],
                )
            )
        if removed_tests > added_tests:
            findings.append(
                Finding(
                    category="weakened_tests",
                    severity="error",
                    file=path,
                    line=removed[0][0] if removed else 1,
                    message=(
                        f"Net test-entrypoint count decreased "
                        f"({removed_tests} removed, {added_tests} added)"
                    ),
                    kb_ids=["KB-IOS-I16.4", "KB-AND-A15.6"],
                )
            )
        return findings

    is_swift = path.endswith(".swift")
    post_cs_lines: list[str] | None = None
    post_c_lines: list[str] | None = None
    pre_cs_lines: list[str] | None = None
    if post_image is not None:
        pcs, pc = strip_comments_and_strings(post_image, is_swift=is_swift)
        post_cs_lines = pcs.splitlines()
        post_c_lines = pc.splitlines()
    if pre_image is not None:
        prcs, _ = strip_comments_and_strings(pre_image, is_swift=is_swift)
        pre_cs_lines = prcs.splitlines()

    findings = []
    added = fd.added_lines()
    removed = fd.removed_lines()
    added_asserts = 0
    removed_asserts = 0
    added_tests = 0
    removed_tests = 0

    for line_no, text in added:
        if (
            post_cs_lines is not None
            and post_c_lines is not None
            and 1 <= line_no <= len(post_cs_lines)
        ):
            code_cs = post_cs_lines[line_no - 1]
            code_c = post_c_lines[line_no - 1]
        else:
            code_cs, code_c = strip_comments_and_strings(text, is_swift=is_swift)
        if not code_cs.strip():
            continue
        if SKIP_MARKER_RE.search(code_cs):
            findings.append(
                Finding(
                    category="weakened_tests",
                    severity="error",
                    file=path,
                    line=line_no,
                    message="Added skipped/disabled test marker",
                    kb_ids=["KB-IOS-I16.4", "KB-AND-A15.6"],
                    snippet=text.strip()[:120],
                )
            )
        taut_match = TAUTOLOGY_RE.search(code_c)
        if taut_match:
            matched_txt = taut_match.group(0)
            check_idx = taut_match.start() + (
                len(matched_txt) - len(matched_txt.lstrip())
            )
            if code_cs[check_idx : check_idx + 1].strip():
                findings.append(
                    Finding(
                        category="weakened_tests",
                        severity="error",
                        file=path,
                        line=line_no,
                        message="Added tautological assertion",
                        kb_ids=["KB-IOS-I16.4", "KB-AND-A15.6"],
                        snippet=text.strip()[:120],
                    )
                )
        if ASSERT_CALL_RE.search(code_cs):
            added_asserts += 1
        if TEST_ENTRYPOINT_RE.search(code_cs):
            added_tests += 1

    for old_no, text in removed:
        if pre_cs_lines is not None and 1 <= old_no <= len(pre_cs_lines):
            code_cs = pre_cs_lines[old_no - 1]
        else:
            code_cs, _ = strip_comments_and_strings(text, is_swift=is_swift)
        if not code_cs.strip():
            continue
        if ASSERT_CALL_RE.search(code_cs):
            removed_asserts += 1
        if TEST_ENTRYPOINT_RE.search(code_cs):
            removed_tests += 1

    if removed_asserts > added_asserts:
        first_removed_line = removed[0][0] if removed else 1
        findings.append(
            Finding(
                category="weakened_tests",
                severity="error",
                file=path,
                line=first_removed_line,
                message=(
                    f"Net assertion count decreased "
                    f"({removed_asserts} removed, {added_asserts} added)"
                ),
                kb_ids=["KB-IOS-I16.4", "KB-AND-A15.6"],
            )
        )
    if removed_tests > added_tests:
        first_removed_line = removed[0][0] if removed else 1
        findings.append(
            Finding(
                category="weakened_tests",
                severity="error",
                file=path,
                line=first_removed_line,
                message=(
                    f"Net test-entrypoint count decreased "
                    f"({removed_tests} removed, {added_tests} added)"
                ),
                kb_ids=["KB-IOS-I16.4", "KB-AND-A15.6"],
            )
        )
    return findings


def detect_silent_swallow(fd: FileDiff) -> list[Finding]:
    findings: list[Finding] = []
    path = fd.path
    if not is_prod_file(path) or not is_source_file(path):
        return findings

    for hunk in fd.hunks:
        added_seq = [
            (new_no, text)
            for kind, text, _, new_no in hunk.lines
            if kind == "+" and new_no is not None
        ]
        for idx, (line_no, text) in enumerate(added_seq):
            if is_comment_only(text):
                continue
            stripped = text.strip()
            if path.endswith(".py") and PY_EXCEPT_PASS_RE.match(text):
                findings.append(
                    Finding(
                        category="silent_exception_swallow",
                        severity="warning",
                        file=path,
                        line=line_no,
                        message="Silent Python except ...: pass swallows exception",
                        kb_ids=["KB-AND-A12.3", "KB-AND-A14.1"],
                        snippet=stripped[:120],
                    )
                )
                continue
            if INLINE_EMPTY_CATCH_RE.search(text):
                findings.append(
                    Finding(
                        category="silent_exception_swallow",
                        severity="warning",
                        file=path,
                        line=line_no,
                        message="Empty catch {} block silently swallows error",
                        kb_ids=["KB-AND-A12.3", "KB-AND-A14.1", "KB-IOS-I13.3"],
                        snippet=stripped[:120],
                    )
                )
                continue
            if OPEN_CATCH_RE.search(text):
                # Look ahead across added lines for closing '}' with only comments/blank lines.
                j = idx + 1
                while j < len(added_seq) and is_comment_only(added_seq[j][1]):
                    j += 1
                if j < len(added_seq) and added_seq[j][1].strip() == "}":
                    findings.append(
                        Finding(
                            category="silent_exception_swallow",
                            severity="warning",
                            file=path,
                            line=line_no,
                            message="Multi-line empty catch block silently swallows error",
                            kb_ids=["KB-AND-A12.3", "KB-AND-A14.1", "KB-IOS-I13.3"],
                            snippet=stripped[:120],
                        )
                    )
            if path.endswith((".kt", ".kts")):
                if RUN_CATCHING_SWALLOW_RE.search(text):
                    findings.append(
                        Finding(
                            category="silent_exception_swallow",
                            severity="warning",
                            file=path,
                            line=line_no,
                            message="runCatching { ... }.getOrNull()/onFailure{} swallows failure",
                            kb_ids=["KB-AND-A12.3", "KB-AND-A14.1"],
                            snippet=stripped[:120],
                        )
                    )
                elif RUN_CATCHING_CHAIN_RE.search(text):
                    window = " ".join(
                        t for _, t in added_seq[max(0, idx - 6) : idx + 1]
                    )
                    if "runCatching" in window:
                        findings.append(
                            Finding(
                                category="silent_exception_swallow",
                                severity="warning",
                                file=path,
                                line=line_no,
                                message="runCatching chain discards failure via getOrNull/onFailure{}",
                                kb_ids=["KB-AND-A12.3", "KB-AND-A14.1"],
                                snippet=stripped[:120],
                            )
                        )
    return findings


def is_empty_release_stub_decl(line_no: int, post_image: str | None) -> bool:
    """Return True when a #else branch declares a zero-op Release shim (all funcs {} / { false })."""
    if post_image is None:
        return False
    lines = post_image.splitlines()
    start = line_no - 1
    if not (0 <= start < len(lines)):
        return False
    # Verify an #else precedes it without an intervening #endif at top level.
    saw_else = False
    for idx in range(start - 1, max(-1, start - 20), -1):
        if ENDIF_RE.match(lines[idx]):
            break
        if ELSE_RE.match(lines[idx]):
            saw_else = True
            break
    if not saw_else:
        return False
    depth = 0
    body_lines: list[str] = []
    for idx in range(start, min(len(lines), start + 80)):
        ln = lines[idx]
        if ENDIF_RE.match(ln):
            break
        body_lines.append(ln)
        depth += ln.count("{") - ln.count("}")
        if idx > start and depth <= 0:
            break
    body = "\n".join(body_lines)
    if "func " not in body:
        return body.strip().endswith("{}")
    # Strip braces inside declared func bodies: if only empty/false/nil/return stubs remain, it's a shim.
    func_bodies = re.findall(r"\{([^{}]*)\}", body)
    return bool(func_bodies) and all(
        b.strip() in ("", "false", "nil", "return", "return false", "return nil")
        or ("func " in b)
        for b in func_bodies
    )


def detect_sibling_guard_asymmetry(
    fd: FileDiff, post_image: str | None
) -> list[Finding]:
    findings: list[Finding] = []
    path = fd.path
    if not is_prod_file(path) or not is_source_file(path):
        return findings

    added = fd.added_lines()
    if not added:
        return findings

    # 3a. Auth / null-user guard asymmetry (catches RC6-A13 SettingsScreen.kt:316 vs :335).
    compound_hits = [
        (ln, txt)
        for ln, txt in added
        if not is_comment_only(txt) and AUTH_COMPOUND_NULL_RE.search(txt)
    ]
    nonnull_hits = [
        (ln, txt)
        for ln, txt in added
        if not is_comment_only(txt) and AUTH_USER_NONNULL_RE.search(txt)
    ]
    if compound_hits and nonnull_hits:
        findings.append(
            Finding(
                category="sibling_guard_asymmetry",
                severity="warning",
                file=path,
                line=nonnull_hits[0][0],
                message=(
                    "Widened null guard (userID == null && profile == null) coexists "
                    "with narrower userID != null branch in same diff"
                ),
                kb_ids=["KB-AND-A15b.2", "KB-AND-A13.1"],
                snippet=nonnull_hits[0][1].strip()[:120],
            )
        )
    elif (
        any(
            AUTH_USER_NULL_RE.search(t) or AUTH_USER_NONNULL_RE.search(t)
            for _, t in added
            if not is_comment_only(t)
        )
        and post_image is not None
    ):
        if "userID == null" in post_image and "userID != null" in post_image:
            # Flag only if the compound form also exists in the same file.
            if AUTH_COMPOUND_NULL_RE.search(post_image):
                first_ln = next(
                    ln
                    for ln, t in added
                    if not is_comment_only(t)
                    and (AUTH_USER_NULL_RE.search(t) or AUTH_USER_NONNULL_RE.search(t))
                )
                findings.append(
                    Finding(
                        category="sibling_guard_asymmetry",
                        severity="warning",
                        file=path,
                        line=first_ln,
                        message=(
                            "Same file mixes userID == null && profile == null with "
                            "userID != null guard — verify sign-out / auth escape hatches"
                        ),
                        kb_ids=["KB-AND-A15b.2", "KB-AND-A13.1"],
                    )
                )

    # 3b. Push eligibility drift: adding isPushRegistrationAllowed while allowed( stays in file.
    added_push_pred = any(
        "isPushRegistrationAllowed" in t for _, t in added if not is_comment_only(t)
    )
    if (
        added_push_pred
        and post_image is not None
        and re.search(r"\ballowed\s*\(", post_image)
    ):
        first_ln = next(ln for ln, t in added if "isPushRegistrationAllowed" in t)
        findings.append(
            Finding(
                category="sibling_guard_asymmetry",
                severity="warning",
                file=path,
                line=first_ln,
                message=(
                    "File uses isPushRegistrationAllowed alongside legacy allowed(...) "
                    "— verify sibling push recovery paths"
                ),
                kb_ids=["KB-AND-A15.5", "KB-AND-A15.4"],
            )
        )

    # 3c. #if DEBUG asymmetry (catches RC6-I12 MainThreadHangWatchdog / XCTest / -vipi-).
    if path.endswith(".swift"):
        reported_dbg_lines: set[int] = set()
        flagged_decls: set[str] = set()
        for hunk in fd.hunks:
            for kind, text, _, new_no in hunk.lines:
                if kind != "+" or new_no is None or is_comment_only(text):
                    continue
                is_decl = DEBUG_SYMBOL_DECL_RE.search(text)
                is_hook = DEBUG_HOOK_USE_RE.search(text)
                if not (is_decl or is_hook):
                    continue
                if is_line_debug_guarded(new_no, hunk.lines, post_image):
                    continue
                if is_decl and is_empty_release_stub_decl(new_no, post_image):
                    continue
                if is_decl:
                    sym = is_decl.group(1)
                    flagged_decls.add(sym)
                    if new_no not in reported_dbg_lines:
                        reported_dbg_lines.add(new_no)
                        findings.append(
                            Finding(
                                category="sibling_guard_asymmetry",
                                severity="warning",
                                file=path,
                                line=new_no,
                                message=f"Swift declaration of {sym} added outside #if DEBUG",
                                kb_ids=[
                                    "KB-IOS-I12a.2",
                                    "KB-IOS-I12a.3",
                                    "KB-IOS-I15.4",
                                ],
                                snippet=text.strip()[:120],
                            )
                        )
                    continue
                # Suppress repetitive self-references inside an already-flagged unguarded class decl.
                if (
                    any(sym in text for sym in flagged_decls)
                    and "VIPI_HANG_WATCHDOG" not in text
                    and "XCTestConfigurationFilePath" not in text
                    and "-vipi-" not in text
                ):
                    continue
                if new_no not in reported_dbg_lines:
                    reported_dbg_lines.add(new_no)
                    findings.append(
                        Finding(
                            category="sibling_guard_asymmetry",
                            severity="warning",
                            file=path,
                            line=new_no,
                            message="Swift debug/test hook added outside #if DEBUG",
                            kb_ids=[
                                "KB-IOS-I12a.2",
                                "KB-IOS-I12a.3",
                                "KB-IOS-I15.4",
                            ],
                            snippet=text.strip()[:120],
                        )
                    )

    # 3d. resetEpoch / navigationEpoch partial adoption in async blocks.
    added_epoch = any(
        EPOCH_CHECK_RE.search(t) for _, t in added if not is_comment_only(t)
    )
    if added_epoch and post_image is not None:
        lines = post_image.splitlines()
        for idx, line in enumerate(lines):
            if is_comment_only(line) or not ASYNC_TASK_START_RE.search(line):
                continue
            block = "\n".join(lines[idx : idx + 12])
            if not EPOCH_CHECK_RE.search(block) and "CallKit" in post_image:
                findings.append(
                    Finding(
                        category="sibling_guard_asymmetry",
                        severity="warning",
                        file=path,
                        line=idx + 1,
                        message=(
                            "Async task in epoch-guarded file lacks resetEpoch / "
                            "navigationEpoch check nearby"
                        ),
                        kb_ids=["KB-IOS-I15.3", "KB-AND-A13.4"],
                        snippet=line.strip()[:120],
                    )
                )
                break
    return findings


def detect_ui_ownership_or_layout(
    fd: FileDiff, post_image: str | None
) -> list[Finding]:
    findings: list[Finding] = []
    path = fd.path
    if not is_prod_file(path) or not is_source_file(path):
        return findings

    added = fd.added_lines()
    removed = fd.removed_lines()
    file_is_observable = bool(
        (post_image and OBSERVABLE_RE.search(post_image))
        or any(OBSERVABLE_RE.search(t) for _, t in added if not is_comment_only(t))
    )
    removed_state = any(
        STATE_REMOVED_RE.search(t) for _, t in removed if not is_comment_only(t)
    )

    for line_no, text in added:
        if is_comment_only(text):
            continue
        stripped = text.strip()
        if SCROLL_BINDABLE_RE.search(text):
            findings.append(
                Finding(
                    category="ui_ownership_or_layout_change",
                    severity="warning",
                    file=path,
                    line=line_no,
                    message=(
                        ".scrollPosition(Bindable(...)) mutates observable state per scroll "
                        "frame (mandatory physical-device CPU-spin check)"
                    ),
                    kb_ids=["KB-IOS-I16b.1"],
                    snippet=stripped[:120],
                )
            )
            continue
        if file_is_observable and SWIFTUI_OWNED_TYPE_RE.search(text):
            findings.append(
                Finding(
                    category="ui_ownership_or_layout_change",
                    severity="warning",
                    file=path,
                    line=line_no,
                    message=(
                        "SwiftUI-owned scroll/focus/selection state inside @Observable "
                        "(mandatory physical-device check)"
                    ),
                    kb_ids=["KB-IOS-I16b.1"],
                    snippet=stripped[:120],
                )
            )
            continue
        if removed_state and OBSERVABLE_RE.search(text):
            findings.append(
                Finding(
                    category="ui_ownership_or_layout_change",
                    severity="warning",
                    file=path,
                    line=line_no,
                    message=(
                        "Moved @State ownership toward @Observable "
                        "(mandatory physical-device check)"
                    ),
                    kb_ids=["KB-IOS-I16b.1"],
                    snippet=stripped[:120],
                )
            )
            continue
        if LAYOUT_API_RE.search(text):
            findings.append(
                Finding(
                    category="ui_ownership_or_layout_change",
                    severity="warning",
                    file=path,
                    line=line_no,
                    message=(
                        "Compact/font-scale sensitive layout API changed "
                        "(mandatory 375pt iPhone SE / Pixel 6 large-font check)"
                    ),
                    kb_ids=["KB-IOS-I16b.2", "KB-AND-A8.1"],
                    snippet=stripped[:120],
                )
            )
    return findings


def detect_fallback_or_sentinel(fd: FileDiff) -> list[Finding]:
    findings: list[Finding] = []
    path = fd.path
    if not is_prod_file(path) or not is_source_file(path):
        return findings

    for line_no, text in fd.added_lines():
        if is_comment_only(text):
            continue
        stripped = text.strip()
        if SOURCE_FALLBACK_RE.search(text):
            if (
                "Immersion" in path
                or "Reader" in path
                or "Translat" in path
                or "article.title" in text
                or "paragraph.text" in text
            ):
                findings.append(
                    Finding(
                        category="fallback_or_overloaded_sentinel",
                        severity="warning",
                        file=path,
                        line=line_no,
                        message="Fallback to untranslated source text detected",
                        kb_ids=["KB-IOS-I14.2"],
                        snippet=stripped[:120],
                    )
                )
        if PENDING_CLEAR_RE.search(text):
            findings.append(
                Finding(
                    category="fallback_or_overloaded_sentinel",
                    severity="warning",
                    file=path,
                    line=line_no,
                    message=(
                        "pendingOutboundSignals.clear() can wipe terminal headless "
                        "HANGUP signals"
                    ),
                    kb_ids=["KB-AND-A15.3"],
                    snippet=stripped[:120],
                )
            )
        if path.endswith((".kt", ".java")):
            match = START_FG_RE.search(text)
            if match:
                args_str = match.group(1)
                if args_str.count(",") == 1 and "foregroundServiceType" not in text:
                    findings.append(
                        Finding(
                            category="fallback_or_overloaded_sentinel",
                            severity="warning",
                            file=path,
                            line=line_no,
                            message=(
                                "2-arg startForeground() lacks API 34+ "
                                "foregroundServiceType"
                            ),
                            kb_ids=["KB-AND-A12.1"],
                            snippet=stripped[:120],
                        )
                    )
        if AUTO_INIT_TRUE_RE.search(text):
            findings.append(
                Finding(
                    category="fallback_or_overloaded_sentinel",
                    severity="warning",
                    file=path,
                    line=line_no,
                    message="FCM isAutoInitEnabled = true must check isPushRegistrationAllowed",
                    kb_ids=["KB-AND-A15.4"],
                    snippet=stripped[:120],
                )
            )
        if IDENTITY_MARKER_NIL_RE.search(text):
            findings.append(
                Finding(
                    category="fallback_or_overloaded_sentinel",
                    severity="warning",
                    file=path,
                    line=line_no,
                    message=(
                        "Overloaded identity-change nil/null check conflates [1] vs [2] "
                        "markers"
                    ),
                    kb_ids=["KB-IOS-I13.4", "KB-XP-A15.1"],
                    snippet=stripped[:120],
                )
            )
    return findings


def detect_unbounded_loop_or_teardown(fd: FileDiff) -> list[Finding]:
    findings: list[Finding] = []
    path = fd.path
    if not is_prod_file(path) or not is_source_file(path):
        return findings

    for hunk in fd.hunks:
        post_lines = [
            (new_no, text)
            for kind, text, _, new_no in hunk.lines
            if kind in ("+", " ") and new_no is not None
        ]
        added_line_nos = {
            new_no
            for kind, _, _, new_no in hunk.lines
            if kind == "+" and new_no is not None
        }
        for idx, (line_no, text) in enumerate(post_lines):
            if line_no not in added_line_nos or is_comment_only(text):
                continue
            stripped = text.strip()
            if WHILE_TRUE_RE.search(text) and DECODER_PATH_HINT_RE.search(path):
                window = "\n".join(t for _, t in post_lines[idx : idx + 15])
                if not re.search(
                    r"\b(?:maxIter|maxIterations|maxFrames|budget|deadline|limit)\b",
                    window,
                    re.I,
                ):
                    findings.append(
                        Finding(
                            category="unbounded_loop_or_unguarded_teardown",
                            severity="warning",
                            file=path,
                            line=line_no,
                            message="Unbounded while-true loop in decoder/media/parser path",
                            kb_ids=["KB-IOS-I14.5"],
                            snippet=stripped[:120],
                        )
                    )
            if TEARDOWN_CALL_RE.search(text):
                td_match = TEARDOWN_CALL_RE.search(text)
                removed_text = "\n".join(
                    t for kind, t, _, _ in hunk.lines if kind == "-"
                )
                # Skip pure identifier renames (e.g. speech.close() -> ui.speech.close()).
                if td_match and td_match.group(0) in removed_text:
                    continue
                # Check surrounding window in hunk for finally / defer / use {
                before = "\n".join(t for _, t in post_lines[max(0, idx - 8) : idx + 1])
                if not TEARDOWN_GUARD_RE.search(before):
                    findings.append(
                        Finding(
                            category="unbounded_loop_or_unguarded_teardown",
                            severity="warning",
                            file=path,
                            line=line_no,
                            message=(
                                "Resource teardown/unregister call outside visible "
                                "finally/defer/use block"
                            ),
                            kb_ids=["KB-AND-A14.5", "KB-AND-A14.1"],
                            snippet=stripped[:120],
                        )
                    )
    return findings


def analyze_diff(
    diff_text: str, repo_root: Path, *, mode: str, rev: str | None = None
) -> dict[str, Any]:
    file_diffs = parse_unified_diff(diff_text)
    findings: list[Finding] = []
    for fd in file_diffs:
        pre_image = (
            read_image(repo_root, fd.old_path, mode=mode, rev=rev, side="pre")
            if fd.old_path != "/dev/null"
            else None
        )
        post_image = (
            read_image(repo_root, fd.new_path, mode=mode, rev=rev, side="post")
            if not fd.is_deleted and fd.new_path != "/dev/null"
            else None
        )
        findings.extend(detect_weakened_tests(fd, pre_image, post_image))
        if fd.is_deleted or fd.new_path == "/dev/null":
            continue
        findings.extend(detect_silent_swallow(fd))
        findings.extend(detect_sibling_guard_asymmetry(fd, post_image))
        findings.extend(detect_ui_ownership_or_layout(fd, post_image))
        findings.extend(detect_fallback_or_sentinel(fd))
        findings.extend(detect_unbounded_loop_or_teardown(fd))

    by_category: dict[str, int] = {}
    kb_ids: list[str] = []
    seen_kb: set[str] = set()
    for f in findings:
        by_category[f.category] = by_category.get(f.category, 0) + 1
        for kid in f.kb_ids:
            if kid not in seen_kb:
                kb_ids.append(kid)
                seen_kb.add(kid)

    weakened = [f.to_dict() for f in findings if f.category == "weakened_tests"]
    return {
        "mode": mode,
        "rev": rev,
        "files_scanned": len(file_diffs),
        "finding_count": len(findings),
        "has_weakened_tests": bool(weakened),
        "weakened_tests": weakened,
        "matched_kb_ids": kb_ids,
        "counts_by_category": by_category,
        "findings": [f.to_dict() for f in findings],
    }


def format_report(report: dict[str, Any]) -> str:
    findings = report["findings"]
    if not findings:
        return "[monitor-agent-diff] 0 behavioral anti-patterns detected."
    lines = [
        f"[monitor-agent-diff] {len(findings)} behavioral finding(s) "
        f"across {report['files_scanned']} file(s):"
    ]
    for f in findings:
        tag = "ERROR" if f["severity"] == "error" else "WARN"
        kbs = f" [{', '.join(f['kb_ids'])}]" if f["kb_ids"] else ""
        lines.append(
            f"  - [{tag}] {f['category']}{kbs} {f['file']}:{f['line']}: {f['message']}"
        )
    if report["has_weakened_tests"]:
        lines.append(
            "  -> Test-Change-Reason: <reason> will be required by commit-msg."
        )
    return "\n".join(lines)


def get_diff_text(repo_root: Path, *, mode: str, rev: str | None) -> str:
    if mode == "stdin":
        return sys.stdin.read()
    if mode == "staged":
        cmd = ["git", "-C", str(repo_root), "diff", "--cached", "-U3", "--no-color"]
    else:
        cmd = [
            "git",
            "-C",
            str(repo_root),
            "show",
            "--format=",
            "-U3",
            "--no-color",
            rev or "HEAD",
        ]
    result = subprocess.run(cmd, capture_output=True, text=True, check=False)
    if result.returncode != 0:
        detail = result.stderr.strip() or result.stdout.strip() or "git diff failed"
        raise RuntimeError(detail)
    return result.stdout


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(
        description="Monitor agent diffs for Vipi recurring behavioral anti-patterns."
    )
    group = parser.add_mutually_exclusive_group(required=True)
    group.add_argument("--staged", action="store_true", help="Analyze staged git diff")
    group.add_argument("--rev", help="Analyze commit revision via git show")
    group.add_argument(
        "--diff-stdin", action="store_true", help="Read unified diff from stdin"
    )
    parser.add_argument(
        "--json", action="store_true", dest="as_json", help="Emit JSON output"
    )
    parser.add_argument(
        "--strict",
        action="store_true",
        help="Exit 1 when error-severity findings (weakened_tests) exist",
    )
    args = parser.parse_args(argv)

    repo_root = Path(__file__).resolve().parents[1]
    if args.staged:
        mode = "staged"
    elif args.rev:
        mode = "rev"
    else:
        mode = "stdin"

    try:
        diff_text = get_diff_text(repo_root, mode=mode, rev=args.rev)
    except RuntimeError as exc:
        print(f"ERROR: {exc}", file=sys.stderr)
        return 1

    report = analyze_diff(diff_text, repo_root, mode=mode, rev=args.rev)
    if args.as_json:
        print(json.dumps(report, indent=2))
    else:
        print(format_report(report))

    if args.strict and report["has_weakened_tests"]:
        return 1
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
