#!/usr/bin/env python3
"""Enforce structural, purity, transport, encapsulation, complexity, DAG, and formatting invariants for iOS."""

from __future__ import annotations

import argparse
from collections import defaultdict
import json
from pathlib import Path
import re
import shutil
import subprocess
import sys
from typing import Any

DEFAULT_ROOT = Path(__file__).resolve().parents[1]
DEFAULT_BASELINE_REL = Path("qa/quality/ios-baseline.json")

# Sanity-ceiling file LOC bounds (retires the harmful 700/1100 caps that forced artificial slicing).
SOFT_WARN_APP_SWIFT_LOC = 1500
HARD_MAX_APP_SWIFT_LOC = 2200

# Function complexity & length thresholds (ratcheted via ios-baseline.json).
LOGIC_MAX_LOC = 120
LOGIC_MAX_CC = 25
VIEW_MAX_LOC = 220
VIEW_MAX_CC = 35

# VipiCore must stay pure Foundation/CryptoKit/zlib with zero Apple UI/media/device framework imports.
FORBIDDEN_VIPICORE_IMPORTS = frozenset(
    {
        "UIKit",
        "SwiftUI",
        "AVFoundation",
        "WebKit",
        "CoreML",
        "CallKit",
        "PushKit",
        "UserNotifications",
        "Vision",
        "Combine",
    }
)

# Explicit allowlist for dedicated redirect-refusing/ephemeral URLSession owners.
# URLSession.shared is unconditionally forbidden everywhere (zero allowlist).
ALLOWED_URLSESSION_CONFIG_FILES = frozenset(
    {
        "ios/Vipi/Transport/BoundedHTTPClient.swift",
        "ios/Vipi/Transport/ServiceClient.swift",
        "ios/Vipi/Transport/CiphertextTransport.swift",
        "ios/Vipi/Auth/AccountDeletion.swift",
        "ios/Vipi/Auth/AuthenticationManager.swift",
        "ios/Vipi/Notifications/NotificationServiceProcessor.swift",
        "ios/Vipi/Pronunciation/PronunciationCdnClient.swift",
        "ios/Vipi/Immersion/BergamotPackStore.swift",
        "ios/Vipi/Speech/NeuralVoiceDownloader.swift",
        "ios/Vipi/DebugQualification/NativeReadQualification.swift",
    }
)

GENERATED_OR_FETCHED_YML_PATHS = frozenset(
    {
        "../vendor/libsignal/source/swift",
        "../vendor/bergamot",
        "../vendor/onnxruntime",
        "Vipi/Info.plist",
        "VipiNotificationService/Info.plist",
        "VipiShareExtension/Info.plist",
    }
)

# Strictly acyclic layered DAG for ios/Vipi/* folders.
# Every clean edge goes strictly from a higher layer to a lower layer:
#   DebugQualification (6) -> App (5) -> Chat/Groups (4) -> Immersion (3d) ->
#   Auth/Backup/Media/Notifications/Speech (3c) -> Pronunciation (3a) ->
#   Horizon (2d) -> AloneTime (2c) -> MeBot (2b) ->
#   Transport (2a) -> Crypto/Readings (1) -> UI (0, pure leaf; headless layers may not import UI)
CLEAN_LAYER_EDGES: dict[str, frozenset[str]] = {
    "UI": frozenset(),
    "Crypto": frozenset(),
    "Mirror": frozenset({"Crypto", "UI"}),
    "Readings": frozenset(),
    "Transport": frozenset({"Crypto"}),
    "MeBot": frozenset({"Crypto", "UI"}),
    "AloneTime": frozenset({"MeBot", "Crypto", "UI"}),
    "Horizon": frozenset({"AloneTime", "MeBot", "Mirror", "Crypto", "UI"}),
    "Broadcasts": frozenset({"Horizon", "Mirror", "Transport", "Crypto", "UI"}),
    "WalkieFlow": frozenset({"Horizon", "AloneTime", "MeBot", "Crypto", "UI"}),
    "Pronunciation": frozenset({"Readings", "Transport", "Crypto"}),
    "Speech": frozenset({"Pronunciation", "Readings", "Transport", "Crypto"}),
    "Media": frozenset({"Transport", "Crypto", "UI"}),
    "Backup": frozenset({"Transport", "Crypto", "UI"}),
    "Notifications": frozenset({"Transport", "Crypto"}),
    "Auth": frozenset(
        {"AloneTime", "Broadcasts", "Horizon", "MeBot", "Mirror", "Transport", "Crypto", "UI"}
    ),
    "Immersion": frozenset(
        {"Readings", "Pronunciation", "Speech", "Media", "Mirror", "Transport", "Crypto", "UI"}
    ),
    "Keyboard": frozenset(
        {
            "Immersion",
            "Readings",
            "Pronunciation",
            "Speech",
            "Media",
            "Mirror",
            "Transport",
            "Crypto",
            "UI",
        }
    ),
    "Chat": frozenset(
        {
            "AloneTime",
            "Auth",
            "Backup",
            "Broadcasts",
            "Horizon",
            "Immersion",
            "Keyboard",
            "MeBot",
            "Media",
            "Mirror",
            "Notifications",
            "Pronunciation",
            "Speech",
            "Transport",
            "Crypto",
            "Readings",
            "UI",
            "WalkieFlow",
        }
    ),
    "Groups": frozenset(
        {
            "AloneTime",
            "Auth",
            "Backup",
            "Broadcasts",
            "Horizon",
            "Immersion",
            "Keyboard",
            "MeBot",
            "Media",
            "Mirror",
            "Notifications",
            "Pronunciation",
            "Speech",
            "Transport",
            "Crypto",
            "Readings",
            "UI",
            "WalkieFlow",
        }
    ),
    "App": frozenset(
        {
            "AloneTime",
            "Auth",
            "Backup",
            "Broadcasts",
            "Chat",
            "Crypto",
            "Groups",
            "Horizon",
            "Immersion",
            "Keyboard",
            "MeBot",
            "Media",
            "Mirror",
            "Notifications",
            "Pronunciation",
            "Readings",
            "Speech",
            "Transport",
            "UI",
            "WalkieFlow",
        }
    ),
    "DebugQualification": frozenset(
        {
            "AloneTime",
            "App",
            "Auth",
            "Backup",
            "Broadcasts",
            "Chat",
            "Crypto",
            "Groups",
            "Horizon",
            "Immersion",
            "Keyboard",
            "MeBot",
            "Media",
            "Mirror",
            "Notifications",
            "Pronunciation",
            "Readings",
            "Speech",
            "Transport",
            "UI",
            "WalkieFlow",
        }
    ),
}

SWIFT_IMPORT_RE = re.compile(
    r"^[ \t]*(?:@\w+[ \t]+)*(?:(?:public|internal|private|fileprivate|package)[ \t]+)?"
    r"import[ \t]+(?:(?:typealias|struct|class|enum|protocol|let|var|func)[ \t]+)?([A-Za-z_][A-Za-z0-9_]*)\b",
    re.MULTILINE,
)
URLSESSION_SHARED_RE = re.compile(r"\bURLSession\s*\.\s*shared\b")
URLSESSION_CONFIG_RE = re.compile(
    r"\bURLSession\s*(?:\.\s*init)?\s*\(\s*configuration\s*:", re.DOTALL
)
STATE_VAR_LINE_RE = re.compile(r"^\s*(?:@\w+(?:\([^)]*\))?\s+)*@State\b.*\bvar\b")
PRIVATE_MOD_RE = re.compile(r"\b(?:private|fileprivate)\b")
EMPTY_CATCH_RE = re.compile(r"\bcatch\b[^{};]*\{\s*\}")
SWIFT_CC_TOKEN_RE = re.compile(
    r"\b(?:if|for|while|case|catch|guard)\b|&&|\|\||\?\?|(?<=\s)\?(?=\s)"
)
SWIFT_MODIFIER_WORDS = frozenset(
    {
        "public",
        "internal",
        "private",
        "fileprivate",
        "open",
        "static",
        "class",
        "final",
        "override",
        "mutating",
        "nonmutating",
        "nonisolated",
        "async",
        "indirect",
        "required",
        "convenience",
        "dynamic",
        "optional",
    }
)
SWIFT_FUNC_KW_RE = re.compile(r"\bfunc[ \t]+([A-Za-z_][A-Za-z0-9_]*|`[^`]+`)\b")
SWIFT_VIEW_VAR_RE = re.compile(
    r"\bvar[ \t]+([A-Za-z_][A-Za-z0-9_]*)[ \t]*:[ \t]*some[ \t]+View\b"
)
SWIFT_TYPE_DECL_RE = re.compile(
    r"\b(?:struct|class|enum|actor|protocol|typealias)[ \t]+([A-Z][A-Za-z0-9_]*)\b"
)
UPPER_IDENT_RE = re.compile(r"\b([A-Z][A-Za-z0-9_]*)\b")
SCROLL_POSITION_CALL_RE = re.compile(r"\.\s*scrollPosition\s*\(")
OBSERVABLE_CLASS_RE = re.compile(
    r"@Observable\b(?:(?:\s+|@[A-Za-z_][A-Za-z0-9_.]*(?:\([^)]*\))?|\b(?:public|internal|private|fileprivate|final|open|nonisolated)\b))*class\s+([A-Za-z_][A-Za-z0-9_]*)[^{]*\{"
)
SWIFTUI_OWNED_TYPES = ("ScrollPosition", "FocusState", "ScrollViewProxy", "TextSelection")
_SWIFTUI_OWNED_TYPE_ALT = "|".join(SWIFTUI_OWNED_TYPES)
STORED_SWIFTUI_OWNED_RE = re.compile(
    rf"(?:@FocusState\b[^;\n]*\bvar\s+([A-Za-z_][A-Za-z0-9_]*)|"
    rf"\b(?:var|let)\s+([A-Za-z_][A-Za-z0-9_]*)\s*"
    rf"(?::\s*(?:{_SWIFTUI_OWNED_TYPE_ALT})(?:<[^>]+>)?\b|"
    rf"=(?!\s*\{{)\s*(?:{_SWIFTUI_OWNED_TYPE_ALT})(?:<[^>]+>)?\s*\())"
)
DEBUG_WATCHDOG_RE = re.compile(r"\bMainThreadHangWatchdog\b")
DEBUG_XCTEST_ENV_RE = re.compile(r'"XCTestConfigurationFilePath"')
DEBUG_LAUNCH_ARG_RE = re.compile(r'"-vipi-')
PREPROC_DIRECTIVE_RE = re.compile(r"^\s*#(if|elseif|else|endif)\b(.*)$")


def strip_swift_comments_and_strings(code: str) -> str:
    """Strip Swift comments and string contents while preserving exact line count and braces."""
    out: list[str] = []
    i = 0
    n = len(code)
    while i < n:
        ch = code[i]
        if ch == "/" and i + 1 < n and code[i + 1] == "/":
            while i < n and code[i] != "\n":
                i += 1
        elif ch == "/" and i + 1 < n and code[i + 1] == "*":
            depth = 1
            i += 2
            while i < n and depth > 0:
                if code[i : i + 2] == "/*":
                    depth += 1
                    i += 2
                elif code[i : i + 2] == "*/":
                    depth -= 1
                    i += 2
                else:
                    if code[i] == "\n":
                        out.append("\n")
                    i += 1
        elif ch == "#":
            # Raw string literal: #"..."# or #"""..."""#
            hashes = 0
            j = i
            while j < n and code[j] == "#":
                hashes += 1
                j += 1
            if j < n and code[j] == '"':
                if code[j : j + 3] == '"""':
                    end_delim = '"""' + ("#" * hashes)
                    out.append('""')
                    i = j + 3
                    while i < n and not code.startswith(end_delim, i):
                        out.append("\n" if code[i] == "\n" else " ")
                        i += 1
                    if i < n:
                        i += len(end_delim)
                else:
                    end_delim = '"' + ("#" * hashes)
                    out.append('""')
                    i = j + 1
                    while i < n and not code.startswith(end_delim, i):
                        if code[i] == "\n":
                            out.append("\n")
                            break
                        i += 1
                    if i < n and code.startswith(end_delim, i):
                        i += len(end_delim)
            else:
                out.append(ch)
                i += 1
        elif ch == '"':
            if code[i : i + 3] == '"""':
                out.append('""')
                i += 3
                while i < n and code[i : i + 3] != '"""':
                    out.append("\n" if code[i] == "\n" else " ")
                    i += 1
                if i < n:
                    i += 3
            else:
                out.append('""')
                i += 1
                while i < n and code[i] != '"' and code[i] != "\n":
                    if code[i] == "\\" and i + 1 < n:
                        i += 2
                    else:
                        i += 1
                if i < n and code[i] == '"':
                    i += 1
        else:
            out.append(ch)
            i += 1
    return "".join(out)


def is_valid_swift_decl_prefix(prefix: str) -> bool:
    """Return True if prefix before func/var/type contains only attributes and Swift modifiers."""
    s = prefix.strip()
    if not s:
        return True
    i = 0
    n = len(s)
    while i < n:
        while i < n and s[i].isspace():
            i += 1
        if i >= n:
            break
        if s[i] == "@":
            i += 1
            while i < n and (s[i].isalnum() or s[i] in "_."):
                i += 1
            if i < n and s[i] == "(":
                depth = 1
                i += 1
                while i < n and depth > 0:
                    if s[i] == "(":
                        depth += 1
                    elif s[i] == ")":
                        depth -= 1
                    i += 1
        elif s[i].isalpha() or s[i] == "_":
            start = i
            while i < n and (s[i].isalnum() or s[i] == "_"):
                i += 1
            word = s[start:i]
            if word == "private" and i < n and s[i] == "(":
                depth = 1
                i += 1
                while i < n and depth > 0:
                    if s[i] == "(":
                        depth += 1
                    elif s[i] == ")":
                        depth -= 1
                    i += 1
            elif word not in SWIFT_MODIFIER_WORDS:
                return False
        else:
            return False
    return True


def find_matching_brace(text: str, open_idx: int) -> int:
    depth = 0
    for idx in range(open_idx, len(text)):
        ch = text[idx]
        if ch == "{":
            depth += 1
        elif ch == "}":
            depth -= 1
            if depth == 0:
                return idx
    return -1


def production_swift_roots(ios_dir: Path) -> list[Path]:
    roots: list[Path] = []
    for sub in ("Vipi", "VipiCore/Sources", "VipiNotificationService"):
        p = ios_dir / sub
        if p.is_dir():
            roots.append(p)
    return roots


def find_matching_paren(text: str, open_idx: int) -> int:
    depth = 0
    for idx in range(open_idx, len(text)):
        ch = text[idx]
        if ch == "(":
            depth += 1
        elif ch == ")":
            depth -= 1
            if depth == 0:
                return idx
    return -1


def strip_swift_comments_preserving_strings(code: str) -> str:
    """Strip Swift // and /* */ comments while preserving string literals and exact line count."""
    out: list[str] = []
    i = 0
    n = len(code)
    while i < n:
        ch = code[i]
        if ch == "/" and i + 1 < n and code[i + 1] == "/":
            while i < n and code[i] != "\n":
                i += 1
        elif ch == "/" and i + 1 < n and code[i + 1] == "*":
            depth = 1
            i += 2
            while i < n and depth > 0:
                if code[i : i + 2] == "/*":
                    depth += 1
                    i += 2
                elif code[i : i + 2] == "*/":
                    depth -= 1
                    i += 2
                else:
                    if code[i] == "\n":
                        out.append("\n")
                    i += 1
        elif ch == '"':
            if code[i : i + 3] == '"""':
                out.append('"""')
                i += 3
                while i < n and code[i : i + 3] != '"""':
                    out.append(code[i])
                    i += 1
                if i < n:
                    out.append('"""')
                    i += 3
            else:
                out.append(ch)
                i += 1
                while i < n and code[i] != '"' and code[i] != "\n":
                    if code[i] == "\\" and i + 1 < n:
                        out.append(code[i : i + 2])
                        i += 2
                    else:
                        out.append(code[i])
                        i += 1
                if i < n:
                    out.append(code[i])
                    i += 1
        else:
            out.append(ch)
            i += 1
    return "".join(out)


def _classify_if_condition(cond: str) -> str:
    c = cond.strip()
    if "||" in c:
        return "other"
    if re.match(r"^DEBUG\b", c):
        return "debug"
    if re.match(r"^!\s*DEBUG\b", c):
        return "not_debug"
    return "other"


def _iter_debug_unguarded_lines(text_with_strings: str) -> list[tuple[int, str]]:
    """Return (lineno, line) pairs that are NOT strictly inside a #if DEBUG active branch."""
    # Each stack frame is [branch_kind, active_is_debug_only]
    stack: list[list[Any]] = []
    out: list[tuple[int, str]] = []
    for lineno, line in enumerate(text_with_strings.splitlines(), start=1):
        m = PREPROC_DIRECTIVE_RE.match(line)
        if m:
            directive, rest = m.group(1), m.group(2)
            if directive == "if":
                kind = _classify_if_condition(rest)
                stack.append([kind, kind == "debug"])
            elif directive == "elseif" and stack:
                kind = _classify_if_condition(rest)
                stack[-1] = [kind, kind == "debug"]
            elif directive == "else" and stack:
                kind = stack[-1][0]
                stack[-1] = ["else", kind == "not_debug"]
            elif directive == "endif" and stack:
                stack.pop()
            continue
        if not any(frame[1] for frame in stack):
            out.append((lineno, line))
    return out


def check_runtime_safety_guards(
    root: Path,
    ios_dir: Path,
    vipi_dir: Path,
    stripped_cache: dict[Path, str],
    errors: list[str],
) -> None:
    """Enforce general SwiftUI state-ownership and #if DEBUG harness isolation invariants."""
    # 1. Ban .scrollPosition(Bindable(...)) and SwiftUI framework-owned layout/scroll/focus types
    #    (ScrollPosition, FocusState, ScrollViewProxy, TextSelection) stored inside any @Observable class.
    for path, stripped in sorted(stripped_cache.items()):
        rel = path.relative_to(root).as_posix()
        for m in SCROLL_POSITION_CALL_RE.finditer(stripped):
            open_paren = m.end() - 1
            close_paren = find_matching_paren(stripped, open_paren)
            if close_paren < 0:
                continue
            args_text = stripped[open_paren + 1 : close_paren]
            if re.search(r"\bBindable\s*\(", args_text):
                lineno = stripped.count("\n", 0, m.start()) + 1
                errors.append(
                    f"{rel}:{lineno}: .scrollPosition(Bindable(...)) is forbidden; "
                    f"keep ScrollPosition owned by a leaf View/ViewModifier @State."
                )

        for obs in OBSERVABLE_CLASS_RE.finditer(stripped):
            cls_name = obs.group(1)
            open_brace = obs.end() - 1
            close_brace = find_matching_brace(stripped, open_brace)
            if close_brace < 0:
                continue
            body_start_line = stripped.count("\n", 0, open_brace) + 1
            body = stripped[open_brace + 1 : close_brace]
            depth = 0
            for offset, line in enumerate(body.splitlines(), start=0):
                if depth == 0:
                    prop = STORED_SWIFTUI_OWNED_RE.search(line)
                    if prop:
                        prop_name = prop.group(1) or prop.group(2)
                        after = line[prop.end() :].lstrip()
                        is_computed = (
                            prop.group(1) is None
                            and after.startswith("{")
                            and not re.search(r"\b(?:didSet|willSet)\b", after)
                        )
                        if not is_computed:
                            matched_type = next(
                                (t for t in SWIFTUI_OWNED_TYPES if t in prop.group(0)),
                                "FocusState",
                            )
                            errors.append(
                                f"{rel}:{body_start_line + offset}: SwiftUI-owned type '{matched_type}' "
                                f"stored as property '{prop_name}' inside @Observable class '{cls_name}' "
                                f"is forbidden; keep layout/scroll/focus state in View @State."
                            )
                depth += line.count("{") - line.count("}")

    # 2. Ban test/debug harness symbols outside #if DEBUG in ios/Vipi/ production files.
    dq_dir = (vipi_dir / "DebugQualification").resolve()
    if vipi_dir.is_dir():
        for path in sorted(vipi_dir.rglob("*.swift")):
            if dq_dir in path.resolve().parents:
                continue
            rel = path.relative_to(root).as_posix()
            text_with_strings = strip_swift_comments_preserving_strings(
                path.read_text(encoding="utf-8")
            )
            for lineno, line in _iter_debug_unguarded_lines(text_with_strings):
                if DEBUG_WATCHDOG_RE.search(line):
                    errors.append(
                        f"{rel}:{lineno}: MainThreadHangWatchdog referenced outside #if DEBUG "
                        f"in production ios/Vipi/ file"
                    )
                if DEBUG_XCTEST_ENV_RE.search(line):
                    errors.append(
                        f"{rel}:{lineno}: XCTestConfigurationFilePath check outside #if DEBUG "
                        f"in production ios/Vipi/ file"
                    )
                if DEBUG_LAUNCH_ARG_RE.search(line):
                    errors.append(
                        f"{rel}:{lineno}: '-vipi-' debug launch-arg check outside #if DEBUG "
                        f"in production ios/Vipi/ file"
                    )


def check_no_root_swift_files(vipi_dir: Path, errors: list[str]) -> None:
    root_swift = sorted(p.name for p in vipi_dir.glob("*.swift"))
    if root_swift:
        errors.append(
            f"Found {len(root_swift)} Swift file(s) at ios/Vipi/ root (must live in subsystem folders): "
            + ", ".join(root_swift)
        )


def check_app_file_sizes(
    root: Path, vipi_dir: Path, ios_dir: Path, errors: list[str], warnings: list[str]
) -> tuple[int, int, str, int]:
    app_files = sorted(vipi_dir.rglob("*.swift"))
    core_dir = ios_dir / "VipiCore/Sources"
    core_files = sorted(core_dir.rglob("*.swift")) if core_dir.is_dir() else []

    max_loc = 0
    max_file = ""
    soft_warn_count = 0
    for path in app_files + core_files:
        loc = len(path.read_text(encoding="utf-8").splitlines())
        rel = path.relative_to(root).as_posix()
        if loc > max_loc:
            max_loc = loc
            max_file = rel
        if loc > HARD_MAX_APP_SWIFT_LOC:
            errors.append(
                f"{rel} exceeds hard monolith sanity ceiling of {HARD_MAX_APP_SWIFT_LOC} LOC ({loc} LOC)"
            )
        elif loc > SOFT_WARN_APP_SWIFT_LOC:
            soft_warn_count += 1
            warnings.append(
                f"{rel} exceeds soft monolith warning ceiling of {SOFT_WARN_APP_SWIFT_LOC} LOC "
                f"({loc} LOC; hard ceiling {HARD_MAX_APP_SWIFT_LOC})"
            )
    return len(app_files), max_loc, max_file, soft_warn_count


def check_debug_qualification_guards(
    root: Path, vipi_dir: Path, errors: list[str]
) -> int:
    dq_dir = vipi_dir / "DebugQualification"
    dq_files = sorted(dq_dir.rglob("*.swift")) if dq_dir.is_dir() else []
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
            rel = path.relative_to(root).as_posix()
            errors.append(
                f"{rel} must begin with '#if DEBUG' (found: {first_non_empty!r})"
            )
    return len(dq_files)


def check_project_yml_paths(ios_dir: Path, errors: list[str]) -> int:
    project_yml = ios_dir / "project.yml"
    if not project_yml.is_file():
        errors.append("Missing ios/project.yml")
        return 0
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
        resolved = (ios_dir / raw).resolve()
        checked += 1
        if not resolved.exists():
            errors.append(
                f"ios/project.yml:{lineno}: explicit path does not exist: {raw}"
            )
    if checked == 0:
        errors.append("No explicit paths found in ios/project.yml")
    return checked


def check_third_party_notices(vipi_dir: Path, errors: list[str]) -> int:
    notices_dir = vipi_dir / "ThirdPartyNotices"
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
        for retired in (
            "cld2",
            "immersion-starter-data",
            "immersion-starter",
            "googlemlkit",
            "mlkit",
            "googledatatransport",
            "gtmsessionfetcher",
        ):
            if retired in combined:
                errors.append(
                    f"ThirdPartyNotices/index.json entry {entry_id!r} references retired component {retired!r}"
                )
        if not filename or not (notices_dir / filename).is_file():
            errors.append(
                f"ThirdPartyNotices/index.json entry {entry_id!r} points to missing file {filename!r}"
            )
    return len(entries)


def build_stripped_cache(ios_dir: Path) -> dict[Path, str]:
    cache: dict[Path, str] = {}
    for base in production_swift_roots(ios_dir):
        for path in sorted(base.rglob("*.swift")):
            cache[path] = strip_swift_comments_and_strings(
                path.read_text(encoding="utf-8")
            )
    return cache


def check_vipicore_purity(
    root: Path,
    ios_dir: Path,
    stripped_cache: dict[Path, str],
    errors: list[str],
) -> int:
    core_dir = ios_dir / "VipiCore/Sources"
    if not core_dir.is_dir():
        errors.append("Missing ios/VipiCore/Sources directory")
        return 0
    core_files = sorted(core_dir.rglob("*.swift"))
    for path in core_files:
        stripped = stripped_cache[path]
        rel = path.relative_to(root).as_posix()
        for match in SWIFT_IMPORT_RE.finditer(stripped):
            mod = match.group(1)
            if mod in FORBIDDEN_VIPICORE_IMPORTS:
                lineno = stripped.count("\n", 0, match.start()) + 1
                errors.append(
                    f"{rel}:{lineno}: VipiCore purity violation — forbidden import '{mod}' "
                    f"(forbidden: {sorted(FORBIDDEN_VIPICORE_IMPORTS)})"
                )
    return len(core_files)


def check_pooled_http(
    root: Path,
    ios_dir: Path,
    stripped_cache: dict[Path, str],
    errors: list[str],
) -> int:
    checked = 0
    for base in production_swift_roots(ios_dir):
        for path in sorted(base.rglob("*.swift")):
            checked += 1
            rel = path.relative_to(root).as_posix()
            stripped = stripped_cache[path]
            for match in URLSESSION_SHARED_RE.finditer(stripped):
                lineno = stripped.count("\n", 0, match.start()) + 1
                errors.append(
                    f"{rel}:{lineno}: URLSession.shared is forbidden; route HTTP through Transport/BoundedHTTPClient.swift"
                )
            if rel not in ALLOWED_URLSESSION_CONFIG_FILES:
                for match in URLSESSION_CONFIG_RE.finditer(stripped):
                    lineno = stripped.count("\n", 0, match.start()) + 1
                    errors.append(
                        f"{rel}:{lineno}: raw URLSession(configuration:) is forbidden outside "
                        f"Transport/BoundedHTTPClient.swift and verified redirect-refusing transport owners"
                    )
    return checked


def collect_internal_state_vars(
    root: Path, vipi_dir: Path, stripped_cache: dict[Path, str]
) -> dict[str, int]:
    counts: dict[str, int] = {}
    for path in sorted(vipi_dir.rglob("*.swift")):
        stripped = stripped_cache[path]
        count = 0
        for line in stripped.splitlines():
            if STATE_VAR_LINE_RE.match(line) and not PRIVATE_MOD_RE.search(line):
                count += 1
        if count > 0:
            counts[path.relative_to(root).as_posix()] = count
    return counts


def collect_empty_catches(
    root: Path, ios_dir: Path, stripped_cache: dict[Path, str]
) -> dict[str, int]:
    counts: dict[str, int] = {}
    for base in production_swift_roots(ios_dir):
        for path in sorted(base.rglob("*.swift")):
            stripped = stripped_cache[path]
            count = len(EMPTY_CATCH_RE.findall(stripped))
            if count > 0:
                counts[path.relative_to(root).as_posix()] = count
    return counts


def scan_swift_complex_functions(
    root: Path, ios_dir: Path, stripped_cache: dict[Path, str]
) -> dict[str, dict[str, Any]]:
    over_limit: dict[str, dict[str, Any]] = {}
    for base in production_swift_roots(ios_dir):
        for path in sorted(base.rglob("*.swift")):
            rel = path.relative_to(root).as_posix()
            stripped = stripped_cache[path]
            line_starts: list[int] = []
            offset = 0
            for raw_line in stripped.splitlines(keepends=True):
                line_starts.append(offset)
                offset += len(raw_line)

            candidates: list[tuple[int, int, str, str]] = []
            for m in SWIFT_FUNC_KW_RE.finditer(stripped):
                line_idx = stripped.count("\n", 0, m.start())
                prefix = stripped[line_starts[line_idx] : m.start()]
                if is_valid_swift_decl_prefix(prefix):
                    candidates.append((m.start(), m.end(), m.group(1), "func"))
            for m in SWIFT_VIEW_VAR_RE.finditer(stripped):
                line_idx = stripped.count("\n", 0, m.start())
                prefix = stripped[line_starts[line_idx] : m.start()]
                if is_valid_swift_decl_prefix(prefix):
                    candidates.append((m.start(), m.end(), m.group(1), "view_prop"))
            candidates.sort()

            seen_names: dict[str, int] = {}
            n = len(stripped)
            for start, end, name, kind in candidates:
                i = end
                paren = 0
                brace_idx = -1
                while i < n:
                    ch = stripped[i]
                    if ch == "(":
                        paren += 1
                    elif ch == ")":
                        paren = max(0, paren - 1)
                    elif ch == "{" and paren == 0:
                        brace_idx = i
                        break
                    elif ch == "\n" and paren == 0:
                        rest = stripped[i:].lstrip()
                        if not rest or rest.startswith(
                            (
                                "func ",
                                "var ",
                                "let ",
                                "init",
                                "}",
                                "associatedtype",
                                "typealias",
                                "subscript",
                                "@",
                                "static ",
                                "mutating ",
                                "nonisolated ",
                                "public ",
                                "internal ",
                                "private ",
                            )
                        ):
                            prev = stripped[end:i].rstrip()
                            if not prev.endswith(
                                ("->", ",", "where", "throws", "async", "rethrows", "(")
                            ):
                                break
                    i += 1
                if brace_idx < 0:
                    continue
                close_idx = find_matching_brace(stripped, brace_idx)
                if close_idx < 0:
                    continue

                loc = stripped.count("\n", start, close_idx) + 1
                line_start = stripped.rfind("\n", 0, start)
                prev_chunk = stripped[max(0, line_start - 200) : start].split("}")[-1]
                header = stripped[start:brace_idx]
                is_view = (
                    kind == "view_prop"
                    or "@ViewBuilder" in header
                    or "@ViewBuilder" in prev_chunk
                    or re.search(r"->\s*some\s+View\b", header) is not None
                )
                body = stripped[brace_idx + 1 : close_idx]
                cc = 1 + len(SWIFT_CC_TOKEN_RE.findall(body))
                loc_limit = VIEW_MAX_LOC if is_view else LOGIC_MAX_LOC
                cc_limit = VIEW_MAX_CC if is_view else LOGIC_MAX_CC
                if loc > loc_limit or cc > cc_limit:
                    seen_names[name] = seen_names.get(name, 0) + 1
                    key = (
                        f"{rel}::{name}"
                        if seen_names[name] == 1
                        else f"{rel}::{name}#{seen_names[name]}"
                    )
                    over_limit[key] = {
                        "kind": "view" if is_view else "logic",
                        "loc": loc,
                        "cc": cc,
                    }
    return over_limit


def collect_folder_dag(
    vipi_dir: Path, stripped_cache: dict[Path, str]
) -> tuple[dict[str, list[str]], dict[str, list[str]]]:
    """Return (all_edges, back_edges) across all ios/Vipi/* Swift folders."""
    folders = sorted(
        p.name for p in vipi_dir.iterdir() if p.is_dir() and any(p.rglob("*.swift"))
    )
    symbols_to_folders: dict[str, set[str]] = defaultdict(set)

    for folder in folders:
        for path in sorted((vipi_dir / folder).rglob("*.swift")):
            stripped = stripped_cache[path]
            depth = 0
            for line in stripped.splitlines():
                if depth == 0:
                    m = SWIFT_TYPE_DECL_RE.search(line)
                    if m:
                        prefix = line[: m.start()]
                        if is_valid_swift_decl_prefix(
                            prefix
                        ) and not PRIVATE_MOD_RE.search(prefix):
                            symbols_to_folders[m.group(1)].add(folder)
                depth += line.count("{") - line.count("}")

    unique_symbols = {
        sym: next(iter(fset))
        for sym, fset in symbols_to_folders.items()
        if len(fset) == 1
    }

    edge_sets: dict[str, set[str]] = {f: set() for f in folders}
    for folder in folders:
        for path in sorted((vipi_dir / folder).rglob("*.swift")):
            stripped = stripped_cache[path]
            for m in UPPER_IDENT_RE.finditer(stripped):
                target = unique_symbols.get(m.group(1))
                if target and target != folder:
                    edge_sets[folder].add(target)

    all_edges = {f: sorted(targets) for f, targets in sorted(edge_sets.items())}
    back_edges: dict[str, list[str]] = {}
    for src, targets in all_edges.items():
        clean = CLEAN_LAYER_EDGES.get(src, frozenset())
        disallowed = [dst for dst in targets if dst not in clean]
        if disallowed:
            back_edges[src] = disallowed
    return all_edges, back_edges


def check_ratchets(
    baseline: dict[str, Any],
    internal_state: dict[str, int],
    empty_catches: dict[str, int],
    complex_fns: dict[str, dict[str, Any]],
    all_dag_edges: dict[str, list[str]],
    back_dag_edges: dict[str, list[str]],
    errors: list[str],
    warnings: list[str],
) -> None:
    # 1. Encapsulation ratchet: internal @State var
    base_state: dict[str, int] = baseline.get("internal_state_vars", {})
    for rel, count in sorted(internal_state.items()):
        allowed = int(base_state.get(rel, 0))
        if count > allowed:
            errors.append(
                f"{rel}: internal '@State var' regression ({count} > ratcheted baseline {allowed}); "
                f"use private @State or an encapsulated @Observable store"
            )
        elif count > 0:
            warnings.append(
                f"{rel}: carries {count} baselined internal '@State var' properties (cap {allowed}; burn down to 0)"
            )

    # 2. Empty catch {} ratchet
    base_catch: dict[str, int] = baseline.get("empty_catch_blocks", {})
    for rel, count in sorted(empty_catches.items()):
        allowed = int(base_catch.get(rel, 0))
        if count > allowed:
            errors.append(
                f"{rel}: empty catch {{}} regression ({count} > ratcheted baseline {allowed}); "
                f"handle or log the error explicitly"
            )

    # 3. Function complexity & length ratchet
    base_fns: dict[str, dict[str, Any]] = baseline.get("complex_functions", {})
    for key, metrics in sorted(complex_fns.items()):
        loc = int(metrics["loc"])
        cc = int(metrics["cc"])
        kind = str(metrics["kind"])
        loc_lim = VIEW_MAX_LOC if kind == "view" else LOGIC_MAX_LOC
        cc_lim = VIEW_MAX_CC if kind == "view" else LOGIC_MAX_CC
        if key not in base_fns:
            errors.append(
                f"{key} [{kind}]: new over-complex function (LOC={loc} [max {loc_lim}], CC={cc} [max {cc_lim}])"
            )
        else:
            b_loc = int(base_fns[key]["loc"])
            b_cc = int(base_fns[key]["cc"])
            if loc > b_loc or cc > b_cc:
                errors.append(
                    f"{key} [{kind}]: complexity/length regression "
                    f"(LOC={loc} vs baseline {b_loc}, CC={cc} vs baseline {b_cc})"
                )

    # 4. Layered folder DAG ratchet + hard UI leaf invariant
    base_back: dict[str, list[str]] = baseline.get("dag_back_edges", {})
    base_all: dict[str, list[str]] = baseline.get("dag_all_edges", {})
    for src, targets in sorted(all_dag_edges.items()):
        if src == "UI":
            for dst in targets:
                errors.append(
                    f"iOS folder DAG violation: pure leaf 'UI' must never depend on '{dst}'"
                )

    for src, disallowed in sorted(back_dag_edges.items()):
        if src == "UI":
            continue  # Already reported as unconditional UI leaf failure above
        allowed_legacy = set(base_back.get(src, []))
        for dst in disallowed:
            if dst not in allowed_legacy:
                if dst == "UI":
                    extra = " (headless folder may not add new dependency into UI leaf)"
                elif dst == "DebugQualification":
                    extra = " (production folder may not add new dependency on DebugQualification)"
                else:
                    extra = ""
                errors.append(
                    f"iOS folder DAG violation: forbidden new back-edge '{src}' -> '{dst}'{extra}"
                )

    # Also block any brand-new direct 2-cycle not present in baseline.
    for src, targets in sorted(all_dag_edges.items()):
        base_targets = set(base_all.get(src, []))
        for dst in targets:
            if dst in base_targets:
                continue
            if src in all_dag_edges.get(dst, []):
                errors.append(
                    f"iOS folder DAG violation: new edge '{src}' -> '{dst}' creates a mutual 2-cycle with '{dst}' -> '{src}'"
                )


def check_swift_format(root: Path, ios_dir: Path, errors: list[str]) -> int:
    config = ios_dir / ".swift-format"
    if not config.is_file():
        errors.append("Missing ios/.swift-format")
        return 0
    swift_files = sorted(
        p
        for p in ios_dir.rglob("*.swift")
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
        cwd=root,
        capture_output=True,
        text=True,
        check=False,
    )
    if proc.returncode != 0:
        details = (proc.stderr or proc.stdout).strip().splitlines()
        sample = "\n  ".join(details[:20])
        suffix = f"\n  ... ({len(details) - 20} more)" if len(details) > 20 else ""
        errors.append(
            f"swift-format lint --strict failed ({len(details)} diagnostic(s)):\n  {sample}{suffix}"
        )
    return len(swift_files)


def build_baseline_payload(
    internal_state: dict[str, int],
    empty_catches: dict[str, int],
    complex_fns: dict[str, dict[str, Any]],
    all_dag_edges: dict[str, list[str]],
    back_dag_edges: dict[str, list[str]],
) -> dict[str, Any]:
    return {
        "schema_version": 1,
        "thresholds": {
            "soft_warn_loc": SOFT_WARN_APP_SWIFT_LOC,
            "hard_max_loc": HARD_MAX_APP_SWIFT_LOC,
            "logic_max_loc": LOGIC_MAX_LOC,
            "logic_max_cc": LOGIC_MAX_CC,
            "view_max_loc": VIEW_MAX_LOC,
            "view_max_cc": VIEW_MAX_CC,
        },
        "internal_state_vars": internal_state,
        "empty_catch_blocks": empty_catches,
        "complex_functions": complex_fns,
        "dag_back_edges": back_dag_edges,
        "dag_all_edges": all_dag_edges,
    }


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument(
        "--skip-swift-format",
        action="store_true",
        help="Skip xcrun swift-format lint (useful on non-macOS CI hosts)",
    )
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
        help="Path to ratcheted iOS baseline JSON (default: <root>/qa/quality/ios-baseline.json)",
    )
    parser.add_argument(
        "--write-baseline",
        action="store_true",
        help="Write current metrics to baseline JSON and exit 0",
    )
    args = parser.parse_args()

    root = args.root.resolve()
    ios_dir = root / "ios"
    vipi_dir = ios_dir / "Vipi"
    baseline_path = (
        args.baseline.resolve() if args.baseline else root / DEFAULT_BASELINE_REL
    )

    stripped_cache = build_stripped_cache(ios_dir)
    internal_state = collect_internal_state_vars(root, vipi_dir, stripped_cache)
    empty_catches = collect_empty_catches(root, ios_dir, stripped_cache)
    complex_fns = scan_swift_complex_functions(root, ios_dir, stripped_cache)
    all_dag_edges, back_dag_edges = collect_folder_dag(vipi_dir, stripped_cache)

    if args.write_baseline:
        payload = build_baseline_payload(
            internal_state, empty_catches, complex_fns, all_dag_edges, back_dag_edges
        )
        baseline_path.parent.mkdir(parents=True, exist_ok=True)
        baseline_path.write_text(
            json.dumps(payload, indent=2, sort_keys=True) + "\n", encoding="utf-8"
        )
        print(f"Wrote iOS quality baseline to {baseline_path}")
        return 0

    errors: list[str] = []
    warnings: list[str] = []

    check_no_root_swift_files(vipi_dir, errors)
    app_count, max_loc, max_file, soft_loc_warnings = check_app_file_sizes(
        root, vipi_dir, ios_dir, errors, warnings
    )
    dq_count = check_debug_qualification_guards(root, vipi_dir, errors)
    yml_paths = check_project_yml_paths(ios_dir, errors)
    notice_count = check_third_party_notices(vipi_dir, errors)
    core_files = check_vipicore_purity(root, ios_dir, stripped_cache, errors)
    http_checked = check_pooled_http(root, ios_dir, stripped_cache, errors)
    check_runtime_safety_guards(root, ios_dir, vipi_dir, stripped_cache, errors)

    if not baseline_path.is_file():
        errors.append(
            f"Missing iOS quality baseline file: {baseline_path} (run with --write-baseline to generate)"
        )
    else:
        baseline = json.loads(baseline_path.read_text(encoding="utf-8"))
        check_ratchets(
            baseline,
            internal_state,
            empty_catches,
            complex_fns,
            all_dag_edges,
            back_dag_edges,
            errors,
            warnings,
        )

    run_swift_format = not args.skip_swift_format and shutil.which("xcrun") is not None
    formatted_count = (
        check_swift_format(root, ios_dir, errors) if run_swift_format else 0
    )

    if errors:
        print("iOS structural check FAILED:", file=sys.stderr)
        for err in errors:
            print(f"  - {err}", file=sys.stderr)
        return 1

    if warnings:
        print(f"iOS structural warnings ({len(warnings)}):", file=sys.stderr)
        for warn in warnings:
            print(f"  ! {warn}", file=sys.stderr)

    print(
        json.dumps(
            {
                "ok": True,
                "vipi_app_swift_files": app_count,
                "vipi_core_swift_files": core_files,
                "vipi_app_max_loc": max_loc,
                "vipi_app_largest_file": max_file,
                "soft_loc_guideline": SOFT_WARN_APP_SWIFT_LOC,
                "hard_loc_cap": HARD_MAX_APP_SWIFT_LOC,
                "soft_loc_warning_files": soft_loc_warnings,
                "pooled_http_checked_files": http_checked,
                "internal_state_vars_total": sum(internal_state.values()),
                "empty_catch_blocks_total": sum(empty_catches.values()),
                "complex_functions_baselined": len(complex_fns),
                "dag_back_edges_total": sum(len(v) for v in back_dag_edges.values()),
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
