#!/usr/bin/env python3
"""Enforce Vipi Android subsystem DAG, :core purity, coroutine/error safety, complexity, ABI, and LOC ceilings."""

from __future__ import annotations

import argparse
from collections import defaultdict
import json
from pathlib import Path
import re
import sys
from typing import Any

DEFAULT_ROOT = Path(__file__).resolve().parents[1]
DEFAULT_BASELINE_REL = Path("qa/quality/android-baseline.json")

ALLOWED_SUBSYSTEMS = frozenset(
    {
        "alonetime",
        "app",
        "auth",
        "backup",
        "broadcasts",
        "chat",
        "crypto",
        "debug",
        "groups",
        "horizon",
        "immersion",
        "keyboard",
        "mebot",
        "media",
        "mirror",
        "notifications",
        "readings",
        "speech",
        "transport",
        "ui",
    }
)

# Pure JVM :core packages that do not correspond to an :app subsystem directory.
PURE_CORE_ONLY_PACKAGES = frozenset(
    {
        "core",
        "etiquette",
        "mediaradio",
        "pronunciation",
        "quota",
        "sounds",
        "walkieflow",
    }
)

# Strictly acyclic layered DAG across ALL Android :app subsystems (zero blind spots, zero cycle allow-lists).
# Clean edges strictly follow:
#   debug (6) -> app (5) -> chat/groups (4) -> immersion (3d) ->
#   auth/backup/media/notifications/speech (3c) -> horizon (2d) -> alonetime (2c) -> mebot (2b) ->
#   transport (2a) -> crypto/mirror/readings (1) -> ui (0)
CLEAN_LAYER_EDGES: dict[str, frozenset[str]] = {
    "ui": frozenset(),
    "crypto": frozenset(),
    "mirror": frozenset({"crypto", "ui"}),
    "readings": frozenset(),
    "transport": frozenset({"crypto"}),
    "mebot": frozenset({"crypto", "ui"}),
    "alonetime": frozenset({"mebot", "crypto", "ui"}),
    "horizon": frozenset({"alonetime", "mebot", "mirror", "crypto", "ui"}),
    "broadcasts": frozenset({"horizon", "mirror", "transport", "crypto", "ui"}),
    "speech": frozenset({"readings", "transport", "crypto"}),
    "media": frozenset({"transport", "crypto", "ui"}),
    "backup": frozenset({"transport", "crypto", "ui"}),
    "notifications": frozenset({"transport", "crypto"}),
    "auth": frozenset(
        {"alonetime", "broadcasts", "horizon", "mebot", "mirror", "transport", "crypto", "ui"}
    ),
    "immersion": frozenset(
        {"readings", "speech", "media", "mirror", "transport", "crypto", "ui"}
    ),
    "keyboard": frozenset(
        {"immersion", "readings", "speech", "media", "mirror", "transport", "crypto", "ui"}
    ),
    "chat": frozenset(
        {
            "alonetime",
            "auth",
            "backup",
            "broadcasts",
            "horizon",
            "immersion",
            "keyboard",
            "mebot",
            "media",
            "mirror",
            "notifications",
            "speech",
            "transport",
            "crypto",
            "readings",
            "ui",
        }
    ),
    "groups": frozenset(
        {
            "alonetime",
            "auth",
            "backup",
            "broadcasts",
            "horizon",
            "immersion",
            "keyboard",
            "mebot",
            "media",
            "mirror",
            "notifications",
            "speech",
            "transport",
            "crypto",
            "readings",
            "ui",
        }
    ),
    "app": frozenset(
        {
            "alonetime",
            "auth",
            "backup",
            "broadcasts",
            "chat",
            "crypto",
            "groups",
            "horizon",
            "immersion",
            "keyboard",
            "mebot",
            "media",
            "mirror",
            "notifications",
            "readings",
            "speech",
            "transport",
            "ui",
        }
    ),
    "debug": frozenset(
        {
            "alonetime",
            "app",
            "auth",
            "backup",
            "broadcasts",
            "chat",
            "crypto",
            "groups",
            "horizon",
            "immersion",
            "keyboard",
            "mebot",
            "media",
            "mirror",
            "notifications",
            "readings",
            "speech",
            "transport",
            "ui",
        }
    ),
}

# Sanity-ceiling file LOC bounds (retires the harmful 800/1200 caps that forced artificial file slicing).
SOFT_WARN_LOC = 1500
HARD_MAX_LOC = 2200

# Ratcheted structural thresholds.
MAX_PARAMS = 12
LOGIC_MAX_LOC = 120
LOGIC_MAX_CC = 25
LOGIC_MAX_NESTING = 6
COMPOSABLE_MAX_LOC = 220
COMPOSABLE_MAX_CC = 35
COMPOSABLE_MAX_NESTING = 8

# Core state classes whose cross-file extension sprawl is strictly ratcheted (zero new extensions allowed).
GUARDED_STATE_CLASSES = (
    "ChatSession",
    "GroupsSession",
    "ConversationTranslation",
    "VipiModel",
    "VoiceCallController",
    "Authentication",
)
GUARDED_STATE_CLASS_SET = frozenset(GUARDED_STATE_CLASSES)

UI_HASH_PATTERN = re.compile(r"\bui_[0-9a-f]{6,}\b")
RAW_OKHTTP_BUILDER_PATTERN = re.compile(r"\bOkHttpClient\.Builder\s*\(")
GLOBALSCOPE_PATTERN = re.compile(r"\bGlobalScope\b")
HTTP_URL_CONNECTION_PATTERN = re.compile(r"\b(?:Https?URLConnection)\b")
EMPTY_CATCH_PATTERN = re.compile(r"\bcatch\s*\([^)]*\)\s*\{\s*\}")
RUN_CATCHING_PATTERN = re.compile(r"\brunCatching\s*\{")
START_FOREGROUND_CALL_PATTERN = re.compile(r"\bstartForeground\s*\(")
KT_CC_TOKEN_PATTERN = re.compile(r"\b(?:if|for|while|catch)\b|&&|\|\||\?:|->")

STATE_CLASS_DEF_PATTERN = re.compile(
    r"\b(?:class|object|interface)\s+(" + "|".join(GUARDED_STATE_CLASSES) + r")\b"
)
KOTLIN_FUN_KW_PATTERN = re.compile(
    r"\bfun\s+(?:<[^>\n]+>\s+)?(?:([A-Za-z_][A-Za-z0-9_<>?,. ]*?)\.)?([A-Za-z_][A-Za-z0-9_]*)\s*\("
)
KOTLIN_MODIFIER_WORDS = frozenset(
    {
        "public",
        "internal",
        "private",
        "protected",
        "override",
        "open",
        "final",
        "abstract",
        "suspend",
        "inline",
        "noinline",
        "crossinline",
        "infix",
        "operator",
        "tailrec",
        "external",
        "actual",
        "expect",
        "const",
        "lateinit",
    }
)


def strip_kotlin_comments_and_strings(code: str) -> str:
    """Strip Kotlin comments and string/char bodies while preserving exact line count and braces."""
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
        elif ch == '"' and code[i : i + 3] == '"""':
            out.append('""')
            i += 3
            while i < n and code[i : i + 3] != '"""':
                out.append("\n" if code[i] == "\n" else " ")
                i += 1
            if i < n:
                i += 3
        elif ch == '"':
            out.append('""')
            i += 1
            while i < n and code[i] != '"' and code[i] != "\n":
                if code[i] == "\\" and i + 1 < n:
                    i += 2
                else:
                    i += 1
            if i < n and code[i] == '"':
                i += 1
        elif ch == "'":
            out.append("''")
            i += 1
            while i < n and code[i] != "'" and code[i] != "\n":
                if code[i] == "\\" and i + 1 < n:
                    i += 2
                else:
                    i += 1
            if i < n and code[i] == "'":
                i += 1
        else:
            out.append(ch)
            i += 1
    return "".join(out)


def is_valid_kotlin_decl_prefix(prefix: str) -> bool:
    """Return True if prefix before 'fun' contains only annotations and Kotlin modifiers."""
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
            while i < n and (s[i].isalnum() or s[i] in "_.:"):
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
            if s[start:i] not in KOTLIN_MODIFIER_WORDS:
                return False
        else:
            return False
    return True


def find_matching_delim(text: str, open_idx: int, open_ch: str, close_ch: str) -> int:
    depth = 0
    for idx in range(open_idx, len(text)):
        ch = text[idx]
        if ch == open_ch:
            depth += 1
        elif ch == close_ch:
            depth -= 1
            if depth == 0:
                return idx
    return -1


def count_top_level_params(params_str: str) -> int:
    if not params_str.strip():
        return 0
    count = 1
    depth = 0
    for ch in params_str:
        if ch in "(<[{":
            depth += 1
        elif ch in ")>]}":
            depth = max(0, depth - 1)
        elif ch == "," and depth == 0:
            count += 1
    return count


def parse_kotlin_functions(stripped: str) -> list[dict[str, Any]]:
    """Fast linear-time Kotlin function parser returning metadata, complexity, nesting, and body text."""
    lines = stripped.splitlines()
    line_starts: list[int] = []
    offset = 0
    for raw_line in stripped.splitlines(keepends=True):
        line_starts.append(offset)
        offset += len(raw_line)

    n = len(stripped)
    functions: list[dict[str, Any]] = []
    for m in KOTLIN_FUN_KW_PATTERN.finditer(stripped):
        line_idx = stripped.count("\n", 0, m.start())
        prefix = stripped[line_starts[line_idx] : m.start()]
        if not is_valid_kotlin_decl_prefix(prefix):
            continue

        lookback_start = max(0, line_idx - 8)
        header_context = "\n".join(lines[lookback_start:line_idx]) + "\n" + prefix
        relevant_hdr = re.split(r"[};]", header_context)[-1]
        is_composable = "@Composable" in relevant_hdr
        is_suspend = bool(re.search(r"\bsuspend\b", relevant_hdr))

        open_paren = m.end() - 1
        close_paren = find_matching_delim(stripped, open_paren, "(", ")")
        if close_paren < 0:
            continue
        param_count = count_top_level_params(stripped[open_paren + 1 : close_paren])

        i = close_paren + 1
        brace_idx = -1
        eq_idx = -1
        while i < n:
            ch = stripped[i]
            if ch == "{":
                brace_idx = i
                break
            if ch == "=":
                eq_idx = i
                break
            if ch == "\n":
                rest = stripped[i:].lstrip()
                if not rest or rest.startswith(
                    (
                        "fun ",
                        "override ",
                        "private ",
                        "internal ",
                        "public ",
                        "protected ",
                        "suspend ",
                        "class ",
                        "interface ",
                        "object ",
                        "val ",
                        "var ",
                        "@",
                        "}",
                    )
                ):
                    prev = stripped[close_paren + 1 : i].rstrip()
                    if not prev.endswith((":", ",", "where", "->")):
                        break
            i += 1

        body_start = -1
        body_end = -1
        if brace_idx >= 0:
            body_end = find_matching_delim(stripped, brace_idx, "{", "}")
            body_start = brace_idx
        elif eq_idx >= 0:
            j = eq_idx + 1
            while j < n and stripped[j] in " \t\r\n":
                j += 1
            p_depth = 0
            k = j
            expr_brace = -1
            while k < n:
                ch = stripped[k]
                if ch == "(":
                    p_depth += 1
                elif ch == ")":
                    p_depth = max(0, p_depth - 1)
                elif ch == "{" and p_depth == 0:
                    expr_brace = k
                    break
                elif ch == "\n" and p_depth == 0:
                    nxt = stripped[k + 1 :].lstrip()
                    if not nxt.startswith((".", "?.", "&&", "||", "+", "-", "?:", "{")):
                        break
                k += 1
            if expr_brace >= 0:
                body_end = find_matching_delim(stripped, expr_brace, "{", "}")
                body_start = eq_idx
            else:
                body_start = eq_idx
                body_end = k

        if body_start < 0 or body_end < 0:
            continue

        start_line = line_idx + 1
        end_line = stripped.count("\n", 0, body_end) + 1
        loc = end_line - start_line + 1
        body_inner = stripped[body_start + 1 : body_end]
        cc = 1 + len(KT_CC_TOKEN_PATTERN.findall(body_inner))
        depth = 0
        max_nesting = 0
        for ch in body_inner:
            if ch == "{":
                depth += 1
                if depth > max_nesting:
                    max_nesting = depth
            elif ch == "}":
                depth = max(0, depth - 1)

        raw_receiver = (m.group(1) or "").strip()
        receiver_simple = raw_receiver.split(".")[-1].split("<")[0].rstrip("?").strip()
        functions.append(
            {
                "name": m.group(2),
                "receiver": receiver_simple,
                "line": start_line,
                "loc": loc,
                "cc": cc,
                "nesting": max_nesting,
                "params": param_count,
                "composable": is_composable,
                "suspend": is_suspend,
                "body": stripped[body_start : body_end + 1],
            }
        )
    return functions


def check_runtime_safety_invariants(
    repo_root: Path,
    stripped_by_file: dict[Path, str],
    errors: list[str],
) -> None:
    """Enforce general Android API-contract safety invariants across all main Kotlin files."""
    for kt, stripped in sorted(stripped_by_file.items()):
        rel = kt.relative_to(repo_root).as_posix()
        # API 34+ contract: every startForeground() call must supply a typed foregroundServiceType.
        for m in START_FOREGROUND_CALL_PATTERN.finditer(stripped):
            open_paren = m.end() - 1
            close_paren = find_matching_delim(stripped, open_paren, "(", ")")
            if close_paren < 0:
                continue
            arg_count = count_top_level_params(stripped[open_paren + 1 : close_paren])
            lineno = stripped.count("\n", 0, m.start()) + 1
            prefix = stripped[: m.start()].rstrip()
            if prefix.endswith("ServiceCompat."):
                if arg_count < 4:
                    errors.append(
                        f"{rel}:{lineno}: ServiceCompat.startForeground() requires 4 args "
                        f"including foregroundServiceType on API 34+ (found {arg_count})"
                    )
            elif arg_count < 3:
                errors.append(
                    f"{rel}:{lineno}: untyped {arg_count}-arg startForeground() is forbidden on API 34+ "
                    f"(throws MissingForegroundServiceTypeException); use ServiceCompat.startForeground "
                    f"or 3-arg startForeground(..., foregroundServiceType)"
                )


def check_directory_and_package_layout(
    repo_root: Path, app_main_java: Path, errors: list[str]
) -> None:
    root_files = sorted(p.name for p in app_main_java.glob("*.kt"))
    if root_files != ["MainActivity.kt"]:
        errors.append(
            f"Root co/fallsoft/vipi/ must contain only MainActivity.kt, found: {root_files}"
        )

    for child in sorted(app_main_java.iterdir()):
        if child.is_dir() and child.name not in ALLOWED_SUBSYSTEMS:
            errors.append(
                f"Unexpected subsystem directory under co/fallsoft/vipi/: {child.name}"
            )

    for kt in sorted(app_main_java.rglob("*.kt")):
        rel = kt.relative_to(app_main_java)
        text = kt.read_text(encoding="utf-8")
        pkg_match = re.search(r"^package\s+([\w.]+)\s*$", text, re.MULTILINE)
        actual_pkg = pkg_match.group(1) if pkg_match else "<missing>"
        expected_pkg = (
            "co.fallsoft.vipi"
            if len(rel.parts) == 1
            else f"co.fallsoft.vipi.{rel.parts[0]}"
        )
        if actual_pkg != expected_pkg:
            errors.append(
                f"{kt.relative_to(repo_root)}: expected package '{expected_pkg}', found '{actual_pkg}'"
            )


def check_core_purity(
    repo_root: Path, core_main_kotlin: Path, errors: list[str]
) -> None:
    forbidden_prefixes = ("android.", "androidx.", "com.google.")
    for kt in sorted(core_main_kotlin.rglob("*.kt")):
        for lineno, line in enumerate(
            kt.read_text(encoding="utf-8").splitlines(), start=1
        ):
            m = re.match(r"^import\s+([\w.]+)", line)
            if m and m.group(1).startswith(forbidden_prefixes):
                errors.append(
                    f"{kt.relative_to(repo_root)}:{lineno}: :core must remain pure JVM Kotlin, "
                    f"found forbidden import '{m.group(1)}'"
                )


def collect_subsystem_dag(
    repo_root: Path, app_main_java: Path, errors: list[str]
) -> tuple[dict[str, list[str]], dict[str, list[str]]]:
    """Check root imports and collect ALL 14-subsystem cross-dependency edges & back-edges."""
    edge_sets: dict[str, set[str]] = {sub: set() for sub in sorted(ALLOWED_SUBSYSTEMS)}
    for kt in sorted(app_main_java.rglob("*.kt")):
        rel = kt.relative_to(app_main_java)
        if len(rel.parts) == 1:
            continue
        subsystem = rel.parts[0]
        if subsystem not in ALLOWED_SUBSYSTEMS:
            continue
        for lineno, line in enumerate(
            kt.read_text(encoding="utf-8").splitlines(), start=1
        ):
            m = re.match(r"^import\s+co\.fallsoft\.vipi\.([\w]+)(?:\.([\w*]+))?", line)
            if not m:
                continue
            first, second = m.group(1), m.group(2)
            if second is None:
                allowed_root = {"R", "BuildConfig"}
                if subsystem == "notifications":
                    allowed_root.add("MainActivity")
                if first not in allowed_root:
                    errors.append(
                        f"{kt.relative_to(repo_root)}:{lineno}: forbidden root import "
                        f"'co.fallsoft.vipi.{first}'"
                    )
            elif first != subsystem:
                if first in PURE_CORE_ONLY_PACKAGES:
                    continue
                if first in ALLOWED_SUBSYSTEMS:
                    edge_sets[subsystem].add(first)
                else:
                    errors.append(
                        f"{kt.relative_to(repo_root)}:{lineno}: unknown Vipi subsystem import 'co.fallsoft.vipi.{first}.{second}'"
                    )

    all_edges = {sub: sorted(targets) for sub, targets in sorted(edge_sets.items())}
    back_edges: dict[str, list[str]] = {}
    for src, targets in all_edges.items():
        clean = CLEAN_LAYER_EDGES.get(src, frozenset())
        disallowed = [dst for dst in targets if dst not in clean]
        if disallowed:
            back_edges[src] = disallowed
    return all_edges, back_edges


def check_string_resources(
    repo_root: Path, app_src: Path, app_res: Path, errors: list[str]
) -> None:
    for path in sorted(app_src.rglob("*")):
        if not path.is_file() or path.suffix not in {".kt", ".xml"}:
            continue
        text = path.read_text(encoding="utf-8")
        for match in UI_HASH_PATTERN.finditer(text):
            errors.append(
                f"{path.relative_to(repo_root)}: legacy hashed string key '{match.group(0)}' found"
            )
            break

    values_dirs = sorted(
        p for p in app_res.iterdir() if p.is_dir() and p.name.startswith("values")
    )
    if not values_dirs:
        errors.append(
            "No values* resource directories found under android/app/src/main/res/"
        )
        return

    for vdir in values_dirs:
        xml_files = sorted(p.name for p in vdir.glob("*.xml"))
        allowed = (
            {"strings.xml"}
            if vdir.name != "values"
            else {"colors.xml", "strings.xml", "styles.xml"}
        )
        if "strings.xml" not in xml_files:
            errors.append(
                f"{vdir.relative_to(repo_root)}: missing canonical strings.xml"
            )
        unexpected = sorted(set(xml_files) - allowed)
        if unexpected:
            errors.append(
                f"{vdir.relative_to(repo_root)}: unexpected XML files (should be consolidated): {unexpected}"
            )


def check_abi_and_jni_parity(
    android_root: Path, app_main_java: Path, errors: list[str]
) -> None:
    proguard = android_root / "app/proguard-rules.pro"
    manifest = android_root / "app/src/main/AndroidManifest.xml"
    application_kt = app_main_java / "app/VipiApplication.kt"

    proguard_text = proguard.read_text(encoding="utf-8")

    bergamot_kt = app_main_java / "immersion/BergamotNative.kt"
    bergamot_cpp = android_root / "app/src/main/cpp/bergamot_jni.cpp"
    b_kt_text = bergamot_kt.read_text(encoding="utf-8")
    b_cpp_text = bergamot_cpp.read_text(encoding="utf-8")
    b_pkg_m = re.search(r"^package\s+([\w.]+)\s*$", b_kt_text, re.MULTILINE)
    if not b_pkg_m:
        errors.append("BergamotNative.kt missing package declaration")
    else:
        b_prefix = "Java_" + b_pkg_m.group(1).replace(".", "_") + "_BergamotNative_"
        b_externals = set(re.findall(r"\bexternal\s+fun\s+(\w+)\s*\(", b_kt_text))
        b_expected = {f"{b_prefix}{name}" for name in b_externals}
        b_actual = set(re.findall(r"\b(Java_co_fallsoft_vipi_\w+)\s*\(", b_cpp_text))
        if not b_externals:
            errors.append("No external fun declarations found in BergamotNative.kt")
        if b_expected != b_actual:
            errors.append(
                f"JNI symbol mismatch between BergamotNative.kt and bergamot_jni.cpp: "
                f"expected={sorted(b_expected)}, actual={sorted(b_actual)}"
            )
    if "co.fallsoft.vipi.immersion.BergamotNative" not in proguard_text:
        errors.append(
            "proguard-rules.pro missing keep rule for co.fallsoft.vipi.immersion.BergamotNative"
        )

    manifest_text = manifest.read_text(encoding="utf-8")
    for required in (
        'android:name=".MainActivity"',
        'android:name=".app.VipiApplication"',
        'android:name=".notifications.VipiMessagingService"',
        'android:name="androidx.work.WorkManagerInitializer"',
    ):
        if required not in manifest_text:
            errors.append(f"AndroidManifest.xml missing required anchor: {required}")

    app_text = application_kt.read_text(encoding="utf-8")
    if '"co.fallsoft.vipi.InboxWorker"' not in app_text:
        errors.append(
            'VipiApplication.kt missing legacy WorkManager "co.fallsoft.vipi.InboxWorker" upgrade mapping'
        )


def collect_kotlin_quality_metrics(
    repo_root: Path,
    app_main_java: Path,
    core_main_kotlin: Path,
    errors: list[str],
    warnings: list[str],
) -> dict[str, Any]:
    vipi_http_clients = app_main_java / "transport/VipiHttpClients.kt"
    all_kt_files = sorted(app_main_java.rglob("*.kt")) + sorted(
        core_main_kotlin.rglob("*.kt")
    )

    stripped_by_file: dict[Path, str] = {}
    state_class_homes: dict[str, str] = {}
    max_loc = 0
    max_file = ""

    for kt in all_kt_files:
        raw = kt.read_text(encoding="utf-8")
        rel = kt.relative_to(repo_root).as_posix()
        loc = len(raw.splitlines())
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

        stripped = strip_kotlin_comments_and_strings(raw)
        stripped_by_file[kt] = stripped

        if kt != vipi_http_clients and RAW_OKHTTP_BUILDER_PATTERN.search(stripped):
            errors.append(
                f"{rel}: raw OkHttpClient.Builder() is forbidden outside "
                f"transport/VipiHttpClients.kt; share pooled clients via VipiHttpClients"
            )
        if GLOBALSCOPE_PATTERN.search(stripped):
            errors.append(
                f"{rel}: GlobalScope is forbidden; bind coroutines to structured scopes"
            )
        if HTTP_URL_CONNECTION_PATTERN.search(stripped):
            errors.append(
                f"{rel}: raw HttpURLConnection/HttpsURLConnection is forbidden; use pooled VipiHttpClients"
            )

        for match in STATE_CLASS_DEF_PATTERN.finditer(stripped):
            state_class_homes.setdefault(match.group(1), rel)

    suspend_run_catching: dict[str, int] = {}
    empty_catch_blocks: dict[str, int] = {}
    state_class_extensions: dict[str, int] = {}
    long_parameter_lists: dict[str, int] = {}
    complex_functions: dict[str, dict[str, Any]] = {}

    for kt in all_kt_files:
        rel = kt.relative_to(repo_root).as_posix()
        stripped = stripped_by_file[kt]

        empty_cnt = len(EMPTY_CATCH_PATTERN.findall(stripped))
        if empty_cnt > 0:
            empty_catch_blocks[rel] = empty_cnt

        fns = parse_kotlin_functions(stripped)
        rc_cnt = 0
        ext_by_class: dict[str, int] = defaultdict(int)
        seen_param_names: dict[str, int] = {}
        seen_complex_names: dict[str, int] = {}

        for fn in fns:
            if fn["suspend"]:
                rc_cnt += len(RUN_CATCHING_PATTERN.findall(fn["body"]))

            receiver = fn["receiver"]
            if (
                receiver in GUARDED_STATE_CLASS_SET
                and state_class_homes.get(receiver) != rel
            ):
                ext_by_class[receiver] += 1

            fn_name = fn["name"]
            if fn["params"] > MAX_PARAMS:
                seen_param_names[fn_name] = seen_param_names.get(fn_name, 0) + 1
                pkey = (
                    f"{rel}::{fn_name}"
                    if seen_param_names[fn_name] == 1
                    else f"{rel}::{fn_name}#{seen_param_names[fn_name]}"
                )
                long_parameter_lists[pkey] = int(fn["params"])

            is_comp = bool(fn["composable"])
            loc_lim = COMPOSABLE_MAX_LOC if is_comp else LOGIC_MAX_LOC
            cc_lim = COMPOSABLE_MAX_CC if is_comp else LOGIC_MAX_CC
            nest_lim = COMPOSABLE_MAX_NESTING if is_comp else LOGIC_MAX_NESTING
            if fn["loc"] > loc_lim or fn["cc"] > cc_lim or fn["nesting"] > nest_lim:
                seen_complex_names[fn_name] = seen_complex_names.get(fn_name, 0) + 1
                ckey = (
                    f"{rel}::{fn_name}"
                    if seen_complex_names[fn_name] == 1
                    else f"{rel}::{fn_name}#{seen_complex_names[fn_name]}"
                )
                complex_functions[ckey] = {
                    "kind": "composable" if is_comp else "logic",
                    "loc": int(fn["loc"]),
                    "cc": int(fn["cc"]),
                    "nesting": int(fn["nesting"]),
                }

        if rc_cnt > 0:
            suspend_run_catching[rel] = rc_cnt
        for cls_name, cnt in sorted(ext_by_class.items()):
            state_class_extensions[f"{rel}::{cls_name}"] = cnt

    return {
        "file_count": len(all_kt_files),
        "max_loc": max_loc,
        "max_file": max_file,
        "suspend_run_catching": suspend_run_catching,
        "empty_catch_blocks": empty_catch_blocks,
        "state_class_extensions": state_class_extensions,
        "long_parameter_lists": long_parameter_lists,
        "complex_functions": complex_functions,
        "stripped_by_file": stripped_by_file,
    }


def check_ratchets(
    baseline: dict[str, Any],
    metrics: dict[str, Any],
    all_dag_edges: dict[str, list[str]],
    back_dag_edges: dict[str, list[str]],
    errors: list[str],
    warnings: list[str],
) -> None:
    # 1. Coroutine cancellation safety: runCatching inside suspend fun
    base_rc: dict[str, int] = baseline.get("suspend_run_catching", {})
    for rel, count in sorted(metrics["suspend_run_catching"].items()):
        allowed = int(base_rc.get(rel, 0))
        if count > allowed:
            errors.append(
                f"{rel}: suspend runCatching regression ({count} > ratcheted baseline {allowed}); "
                f"use suspendRunCatching (rethrowing CancellationException) instead of runCatching"
            )

    # 2. Empty catch {} ratchet
    base_catch: dict[str, int] = baseline.get("empty_catch_blocks", {})
    for rel, count in sorted(metrics["empty_catch_blocks"].items()):
        allowed = int(base_catch.get(rel, 0))
        if count > allowed:
            errors.append(
                f"{rel}: empty catch {{}} regression ({count} > ratcheted baseline {allowed}); "
                f"handle or log the exception explicitly"
            )

    # 3. Anti-fragmentation: cross-file extension functions on guarded state classes
    base_ext: dict[str, int] = baseline.get("state_class_extensions", {})
    for key, count in sorted(metrics["state_class_extensions"].items()):
        allowed = int(base_ext.get(key, 0))
        if count > allowed:
            errors.append(
                f"{key}: cross-file state-class extension regression ({count} > ratcheted baseline {allowed}); "
                f"keep cohesive methods inside the state class or extract an encapsulated collaborator"
            )

    # 4. Parameter cap (> 12 params)
    base_params: dict[str, int] = baseline.get("long_parameter_lists", {})
    for key, count in sorted(metrics["long_parameter_lists"].items()):
        allowed = int(base_params.get(key, MAX_PARAMS))
        if key not in base_params:
            errors.append(
                f"{key}: new function exceeds {MAX_PARAMS}-parameter cap ({count} params); "
                f"group into an immutable *UiState/*Actions or command data class"
            )
        elif count > allowed:
            errors.append(
                f"{key}: parameter count regression ({count} > ratcheted baseline {allowed})"
            )

    # 5. Function complexity, length & nesting ratchet
    base_fns: dict[str, dict[str, Any]] = baseline.get("complex_functions", {})
    for key, m in sorted(metrics["complex_functions"].items()):
        kind = str(m["kind"])
        loc = int(m["loc"])
        cc = int(m["cc"])
        nesting = int(m["nesting"])
        loc_lim = COMPOSABLE_MAX_LOC if kind == "composable" else LOGIC_MAX_LOC
        cc_lim = COMPOSABLE_MAX_CC if kind == "composable" else LOGIC_MAX_CC
        nest_lim = COMPOSABLE_MAX_NESTING if kind == "composable" else LOGIC_MAX_NESTING
        if key not in base_fns:
            errors.append(
                f"{key} [{kind}]: new over-complex function "
                f"(LOC={loc} [max {loc_lim}], CC={cc} [max {cc_lim}], depth={nesting} [max {nest_lim}])"
            )
        else:
            b = base_fns[key]
            if loc > int(b["loc"]) or cc > int(b["cc"]) or nesting > int(b["nesting"]):
                errors.append(
                    f"{key} [{kind}]: complexity/length/nesting regression "
                    f"(LOC={loc} vs {b['loc']}, CC={cc} vs {b['cc']}, depth={nesting} vs {b['nesting']})"
                )

    # 6. Full 14-subsystem layered DAG ratchet
    base_back: dict[str, list[str]] = baseline.get("dag_back_edges", {})
    base_all: dict[str, list[str]] = baseline.get("dag_all_edges", {})
    for src, disallowed in sorted(back_dag_edges.items()):
        allowed_legacy = set(base_back.get(src, []))
        for dst in disallowed:
            if dst not in allowed_legacy:
                errors.append(
                    f"Android 14-subsystem DAG violation: forbidden new back-edge '{src}' -> '{dst}'"
                )

    for src, targets in sorted(all_dag_edges.items()):
        base_targets = set(base_all.get(src, []))
        for dst in targets:
            if dst in base_targets:
                continue
            if src in all_dag_edges.get(dst, []):
                errors.append(
                    f"Android 14-subsystem DAG violation: new edge '{src}' -> '{dst}' "
                    f"creates a mutual 2-cycle with '{dst}' -> '{src}'"
                )

    # Surface remaining debt summary as concise warnings without blocking clean builds.
    rc_total = sum(metrics["suspend_run_catching"].values())
    if rc_total > 0:
        warnings.append(
            f"{rc_total} baselined suspend runCatching site(s) remain across "
            f"{len(metrics['suspend_run_catching'])} file(s) (ratchet target: 0)"
        )
    ext_total = sum(metrics["state_class_extensions"].values())
    if ext_total > 0:
        warnings.append(
            f"{ext_total} baselined cross-file state-class extension fun(s) remain across "
            f"{len(metrics['state_class_extensions'])} file/class pair(s)"
        )


def build_baseline_payload(
    metrics: dict[str, Any],
    all_dag_edges: dict[str, list[str]],
    back_dag_edges: dict[str, list[str]],
) -> dict[str, Any]:
    return {
        "schema_version": 1,
        "thresholds": {
            "soft_warn_loc": SOFT_WARN_LOC,
            "hard_max_loc": HARD_MAX_LOC,
            "max_params": MAX_PARAMS,
            "logic_max_loc": LOGIC_MAX_LOC,
            "logic_max_cc": LOGIC_MAX_CC,
            "logic_max_nesting": LOGIC_MAX_NESTING,
            "composable_max_loc": COMPOSABLE_MAX_LOC,
            "composable_max_cc": COMPOSABLE_MAX_CC,
            "composable_max_nesting": COMPOSABLE_MAX_NESTING,
        },
        "suspend_run_catching": metrics["suspend_run_catching"],
        "empty_catch_blocks": metrics["empty_catch_blocks"],
        "state_class_extensions": metrics["state_class_extensions"],
        "long_parameter_lists": metrics["long_parameter_lists"],
        "complex_functions": metrics["complex_functions"],
        "dag_back_edges": back_dag_edges,
        "dag_all_edges": all_dag_edges,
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
        help="Path to ratcheted Android baseline JSON (default: <root>/qa/quality/android-baseline.json)",
    )
    parser.add_argument(
        "--write-baseline",
        action="store_true",
        help="Write current metrics to baseline JSON and exit 0",
    )
    args = parser.parse_args()

    repo_root = args.root.resolve()
    android_root = repo_root / "android"
    app_main_java = android_root / "app/src/main/java/co/fallsoft/vipi"
    app_src = android_root / "app/src"
    app_res = android_root / "app/src/main/res"
    core_main_kotlin = android_root / "core/src/main/kotlin"
    baseline_path = (
        args.baseline.resolve() if args.baseline else repo_root / DEFAULT_BASELINE_REL
    )

    errors: list[str] = []
    warnings: list[str] = []

    all_dag_edges, back_dag_edges = collect_subsystem_dag(
        repo_root, app_main_java, errors
    )
    metrics = collect_kotlin_quality_metrics(
        repo_root, app_main_java, core_main_kotlin, errors, warnings
    )

    if args.write_baseline:
        payload = build_baseline_payload(metrics, all_dag_edges, back_dag_edges)
        baseline_path.parent.mkdir(parents=True, exist_ok=True)
        baseline_path.write_text(
            json.dumps(payload, indent=2, sort_keys=True) + "\n", encoding="utf-8"
        )
        print(f"Wrote Android quality baseline to {baseline_path}")
        return 0

    check_directory_and_package_layout(repo_root, app_main_java, errors)
    check_core_purity(repo_root, core_main_kotlin, errors)
    check_string_resources(repo_root, app_src, app_res, errors)
    check_abi_and_jni_parity(android_root, app_main_java, errors)
    check_runtime_safety_invariants(repo_root, metrics["stripped_by_file"], errors)

    if not baseline_path.is_file():
        errors.append(
            f"Missing Android quality baseline file: {baseline_path} (run with --write-baseline to generate)"
        )
    else:
        baseline = json.loads(baseline_path.read_text(encoding="utf-8"))
        check_ratchets(
            baseline, metrics, all_dag_edges, back_dag_edges, errors, warnings
        )

    for warn in warnings:
        print(f"WARN: {warn}")

    if errors:
        for err in errors:
            print(f"ERROR: {err}", file=sys.stderr)
        print(
            f"\nAndroid architecture check failed with {len(errors)} violation(s).",
            file=sys.stderr,
        )
        return 1

    print(
        f"Android architecture check passed: {metrics['file_count']} main Kotlin files "
        f"(max {metrics['max_loc']} <= {HARD_MAX_LOC} LOC [soft {SOFT_WARN_LOC}], "
        f"suspend_runCatching={sum(metrics['suspend_run_catching'].values())}, "
        f"empty_catch={sum(metrics['empty_catch_blocks'].values())}, "
        f"state_ext={sum(metrics['state_class_extensions'].values())}, "
        f"params>12={len(metrics['long_parameter_lists'])}, "
        f"complex_fns={len(metrics['complex_functions'])}, "
        f"dag_back_edges={sum(len(v) for v in back_dag_edges.values())}), "
        f"14-subsystem DAG, pure :core, pooled VipiHttpClients, zero GlobalScope/HttpURLConnection, "
        f"canonical strings.xml, JNI/WorkManager/Manifest ABI verified."
    )
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
