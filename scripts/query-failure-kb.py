#!/usr/bin/env python3
"""Query and validate the Vipi Clients Failure Knowledge Base (<50ms, pure stdlib)."""

from __future__ import annotations

import argparse
import json
from pathlib import Path
import re
import sys
from typing import Any

VALID_PLATFORMS = frozenset({"ios", "android", "both"})
VALID_PATTERNS = frozenset(
    {
        "sibling-branch",
        "variant-consumer-drift",
        "state-overload",
        "ui-ownership-refactor",
        "queue-interleaving",
        "lifecycle-lock",
        "one-sided-port",
        "release-hygiene",
        "test-assumption",
    }
)
VALID_SEVERITIES = frozenset({"P0", "P1", "P2"})
VALID_ORIGINS = frozenset(
    {
        "ORIGINAL_IMPL",
        "FEATURE_WAVE_ADDITION",
        "RC_FIX_REGRESSION",
        "ONE_SIDED_PORT",
    }
)
SEVERITY_RANK = {"P0": 0, "P1": 1, "P2": 2}
ID_RE = re.compile(r"^KB-(?:IOS|AND|XP)-[A-Za-z0-9.]+$")
SHA_RE = re.compile(r"^(?:[0-9a-f]{7,40}|WIP)$")
TOKEN_RE = re.compile(r"[a-z0-9_@.-]+")

REQUIRED_KEYS = (
    "id",
    "platform",
    "pattern",
    "severity",
    "introducing_sha",
    "fix_sha",
    "title",
    "paths",
    "keywords",
    "wrong_shortcut",
    "required_invariant",
    "stop_and_check",
    "card",
)

STOP_WORDS = frozenset(
    {
        "a",
        "an",
        "and",
        "are",
        "as",
        "at",
        "be",
        "by",
        "for",
        "from",
        "in",
        "into",
        "is",
        "it",
        "of",
        "on",
        "or",
        "that",
        "the",
        "this",
        "to",
        "when",
        "with",
    }
)

SYNONYMS: dict[str, tuple[str, ...]] = {
    "nil": ("null",),
    "null": ("nil",),
    "hide": ("hiding", "hidden", "hid"),
    "hiding": ("hide", "hidden", "hid"),
    "signout": ("sign", "out"),
    "move": ("moving", "moved", "refactor"),
    "moving": ("move", "moved", "refactor"),
    "observable": ("@observable", "bindable"),
    "@observable": ("observable", "bindable"),
    "scroll": ("scrollposition", "scrolling"),
    "scrollposition": ("scroll", "observable"),
    "userid": ("activeuserid", "user"),
    "fgs": ("startforeground", "foregroundservicetype"),
    "watchdog": ("mainthreadhangwatchdog", "debug"),
    "debug": ("#if", "release", "watchdog"),
    "ocr": ("receipt", "currency"),
}


def default_repo_root() -> Path:
    return Path(__file__).resolve().parents[1]


def default_kb_path(repo_root: Path) -> Path:
    return repo_root / "docs/failure-kb/index.json"


_GLOB_CACHE: dict[str, re.Pattern[str]] = {}


def compile_glob(pattern: str) -> re.Pattern[str]:
    cached = _GLOB_CACHE.get(pattern)
    if cached is not None:
        return cached
    pat = pattern.replace("\\", "/")
    out = ["^"]
    i = 0
    n = len(pat)
    while i < n:
        ch = pat[i]
        if ch == "*":
            if i + 1 < n and pat[i + 1] == "*":
                if i + 2 < n and pat[i + 2] == "/":
                    out.append("(?:.*/)?")
                    i += 3
                    continue
                out.append(".*")
                i += 2
                continue
            out.append("[^/]*")
            i += 1
        elif ch == "?":
            out.append("[^/]")
            i += 1
        else:
            out.append(re.escape(ch))
            i += 1
    out.append("$")
    compiled = re.compile("".join(out))
    _GLOB_CACHE[pattern] = compiled
    return compiled


def glob_match(path: str, pattern: str) -> bool:
    norm_path = path.replace("\\", "/").lstrip("./")
    norm_pat = pattern.replace("\\", "/").lstrip("./")
    return bool(compile_glob(norm_pat).match(norm_path))


def load_kb(kb_path: Path) -> dict[str, Any]:
    return json.loads(kb_path.read_text(encoding="utf-8"))


def validate_kb(kb_path: Path, repo_root: Path) -> list[str]:
    errors: list[str] = []
    if not kb_path.is_file():
        return [f"Missing KB index: {kb_path}"]
    try:
        data = load_kb(kb_path)
    except (OSError, json.JSONDecodeError) as exc:
        return [f"Invalid JSON in {kb_path}: {exc}"]

    if not isinstance(data, dict):
        return ["Top-level KB JSON must be an object"]
    if data.get("schema_version") != 1:
        errors.append(
            f"Expected schema_version == 1, got {data.get('schema_version')!r}"
        )
    entries = data.get("entries")
    if not isinstance(entries, list) or not entries:
        errors.append("KB 'entries' must be a non-empty list")
        return errors

    seen_ids: set[str] = set()
    referenced_cards: set[str] = set()
    ios_count = 0
    android_count = 0
    both_count = 0

    for idx, entry in enumerate(entries):
        label = f"entries[{idx}]"
        if not isinstance(entry, dict):
            errors.append(f"{label}: entry must be an object")
            continue
        for key in REQUIRED_KEYS:
            if key not in entry:
                errors.append(f"{label}: missing required key '{key}'")

        eid = entry.get("id")
        if not isinstance(eid, str) or not ID_RE.match(eid):
            errors.append(f"{label}: invalid id {eid!r}")
        elif eid in seen_ids:
            errors.append(f"{label}: duplicate id '{eid}'")
        else:
            seen_ids.add(eid)
            label = eid

        plat = entry.get("platform")
        if plat not in VALID_PLATFORMS:
            errors.append(f"{label}: invalid platform {plat!r}")
        elif plat == "ios":
            ios_count += 1
        elif plat == "android":
            android_count += 1
        else:
            both_count += 1

        if entry.get("pattern") not in VALID_PATTERNS:
            errors.append(f"{label}: invalid pattern {entry.get('pattern')!r}")
        if entry.get("severity") not in VALID_SEVERITIES:
            errors.append(f"{label}: invalid severity {entry.get('severity')!r}")
        if "origin_bucket" in entry and entry["origin_bucket"] not in VALID_ORIGINS:
            errors.append(
                f"{label}: invalid origin_bucket {entry.get('origin_bucket')!r}"
            )

        for sha_key in ("introducing_sha", "fix_sha"):
            sha = entry.get(sha_key)
            if not isinstance(sha, str) or not SHA_RE.match(sha):
                errors.append(f"{label}: invalid {sha_key} {sha!r}")

        for str_key in ("title", "wrong_shortcut", "required_invariant"):
            val = entry.get(str_key)
            if not isinstance(val, str) or len(val.strip()) < 10:
                errors.append(f"{label}: '{str_key}' must be a descriptive string")

        paths = entry.get("paths")
        if (
            not isinstance(paths, list)
            or not paths
            or not all(isinstance(p, str) and p.strip() for p in paths)
        ):
            errors.append(f"{label}: 'paths' must be a non-empty list of strings")

        keywords = entry.get("keywords")
        if (
            not isinstance(keywords, list)
            or not keywords
            or not all(isinstance(k, str) and k.strip() for k in keywords)
        ):
            errors.append(f"{label}: 'keywords' must be a non-empty list of strings")

        checks = entry.get("stop_and_check")
        if (
            not isinstance(checks, list)
            or not (1 <= len(checks) <= 3)
            or not all(isinstance(q, str) and q.strip().endswith("?") for q in checks)
        ):
            errors.append(
                f"{label}: 'stop_and_check' must be 1-3 questions ending with '?'"
            )

        card = entry.get("card")
        if not isinstance(card, str) or not card.startswith("docs/failure-kb/cards/"):
            errors.append(f"{label}: invalid card path {card!r}")
        else:
            referenced_cards.add(card)
            if not (repo_root / card).is_file():
                errors.append(f"{label}: card file does not exist: {card}")

    cards_dir = kb_path.parent / "cards"
    if cards_dir.is_dir():
        on_disk = {
            f"docs/failure-kb/cards/{p.name}"
            for p in cards_dir.iterdir()
            if p.is_file() and p.suffix == ".md"
        }
        unreferenced = sorted(on_disk - referenced_cards)
        for card in unreferenced:
            errors.append(f"Unreferenced card file: {card}")

    readme = kb_path.parent / "README.md"
    if readme.is_file():
        line_count = len(readme.read_text(encoding="utf-8").splitlines())
        if line_count > 35:
            errors.append(f"docs/failure-kb/README.md exceeds 35 lines ({line_count})")

    if not errors:
        print(
            f"KB valid: {len(entries)} entries "
            f"(ios={ios_count}, android={android_count}, both={both_count}), "
            f"{len(referenced_cards)} cards."
        )
    return errors


def normalize_token(tok: str) -> str:
    return tok.lower().strip("`.,;:!?()[]{}'\"")


def tokenize_text(text: str) -> list[str]:
    lowered = text.lower().replace("sign out", "signout")
    raw = [normalize_token(t) for t in TOKEN_RE.findall(lowered)]
    tokens = [t for t in raw if t and t not in STOP_WORDS and len(t) >= 2]
    expanded: list[str] = []
    seen: set[str] = set()
    for tok in tokens:
        if tok not in seen:
            expanded.append(tok)
            seen.add(tok)
        stripped = tok.lstrip("@")
        if stripped and stripped not in seen:
            expanded.append(stripped)
            seen.add(stripped)
        for syn in SYNONYMS.get(tok, ()):
            if syn not in seen:
                expanded.append(syn)
                seen.add(syn)
    return expanded


def score_files(entry: dict[str, Any], files: list[str]) -> tuple[int, list[str]]:
    score = 0
    reasons: list[str] = []
    entry_paths = [p.replace("\\", "/") for p in entry.get("paths", ())]
    entry_basenames = {p.rsplit("/", 1)[-1].lower() for p in entry_paths}
    for raw_file in files:
        norm = raw_file.replace("\\", "/").lstrip("./")
        base = norm.rsplit("/", 1)[-1].lower()
        if any(norm == pat for pat in entry_paths):
            score += 120
            reasons.append(f"file:{norm}")
        elif any(glob_match(norm, pat) for pat in entry_paths):
            score += 80
            reasons.append(f"glob:{norm}")
        elif "/" not in norm and base in entry_basenames:
            score += 50
            reasons.append(f"basename:{base}")
    return score, reasons


def score_text(entry: dict[str, Any], raw_query: str) -> tuple[int, list[str]]:
    q_low = raw_query.lower()
    tokens = tokenize_text(raw_query)
    if not tokens:
        return 0, []

    eid_low = entry["id"].lower()
    title_low = entry["title"].lower()
    pattern_low = entry["pattern"].lower()
    keywords_low = [k.lower() for k in entry["keywords"]]
    shortcut_low = entry["wrong_shortcut"].lower()
    invariant_low = entry["required_invariant"].lower()
    checks_low = " ".join(entry["stop_and_check"]).lower()
    bases_low = [p.rsplit("/", 1)[-1].lower() for p in entry["paths"]]

    score = 0
    matched: list[str] = []

    if q_low.strip() == eid_low or eid_low in q_low:
        score += 150
        matched.append(f"id:{entry['id']}")
    if q_low.strip() == pattern_low:
        score += 80
        matched.append(f"pattern:{pattern_low}")

    for kw in keywords_low:
        if " " in kw and kw in q_low:
            score += 36
            matched.append(f"phrase:{kw}")

    # Direct normalized compact match (e.g. "sign out" vs "signout", "userid" vs "userID").
    compact_query = re.sub(r"[^a-z0-9]+", "", q_low)
    for kw in keywords_low:
        compact_kw = re.sub(r"[^a-z0-9]+", "", kw)
        if len(compact_kw) >= 4 and compact_kw in compact_query and kw not in q_low:
            score += 20
            matched.append(f"kw:{kw}")

    # Score individual tokens.
    kw_set = set(keywords_low)
    for tok in tokens:
        hit = False
        if tok in kw_set:
            score += 28
            matched.append(f"kw:{tok}")
            hit = True
        elif any(tok == part for kw in keywords_low for part in kw.split()):
            score += 20
            matched.append(f"kw:{tok}")
            hit = True
        elif len(tok) >= 4 and any(tok in kw for kw in keywords_low):
            score += 14
            matched.append(f"kw~:{tok}")
            hit = True
        if tok in title_low:
            score += 14
            if not hit:
                matched.append(f"title:{tok}")
            hit = True
        if any(tok in b for b in bases_low):
            score += 12
            if not hit:
                matched.append(f"path:{tok}")
            hit = True
        if tok in pattern_low:
            score += 10
            if not hit:
                matched.append(f"pattern:{tok}")
            hit = True
        if not hit and len(tok) >= 4:
            if tok in shortcut_low or tok in invariant_low or tok in checks_low:
                score += 6
                matched.append(f"body:{tok}")

    # Deduplicate reasons preserving order.
    dedup = list(dict.fromkeys(matched))
    return score, dedup[:6]


def staged_files(repo_root: Path) -> list[str]:
    import subprocess

    result = subprocess.run(
        [
            "git",
            "-C",
            str(repo_root),
            "diff",
            "--cached",
            "--name-only",
            "--no-renames",
        ],
        capture_output=True,
        text=True,
        check=False,
    )
    if result.returncode != 0:
        detail = result.stderr.strip() or result.stdout.strip() or "git diff failed"
        raise RuntimeError(detail)
    return sorted(
        {
            line.strip().replace("\\", "/")
            for line in result.stdout.splitlines()
            if line.strip()
        }
    )


def format_text_output(matches: list[dict[str, Any]], mode: list[str]) -> str:
    if not matches:
        return f"No failure-KB matches ({', '.join(mode)})."
    lines = [f"Failure-KB matches ({', '.join(mode)}; {len(matches)} shown):"]
    for m in matches:
        lines.append(
            f"- {m['id']} [{m['platform']} | {m['pattern']} | {m['severity']}] {m['title']}"
        )
        lines.append(f"  Avoid: {m['wrong_shortcut']}")
        lines.append(f"  Invariant: {m['required_invariant']}")
        for idx, q in enumerate(m["stop_and_check"], start=1):
            lines.append(f"  Check {idx}: {q}")
        lines.append(f"  Card: {m['card']}")
    return "\n".join(lines)


def build_parser() -> argparse.ArgumentParser:
    parser = argparse.ArgumentParser(
        description="Query or validate Vipi Clients Failure Knowledge Base."
    )
    parser.add_argument(
        "--files", nargs="+", help="Repo-relative or basename file paths"
    )
    parser.add_argument("--staged", action="store_true", help="Query staged git files")
    parser.add_argument("--topic", help="Single topic keyword, pattern, or KB ID")
    parser.add_argument(
        "--plan", help="Short implementation plan/idea to check before editing"
    )
    parser.add_argument("--limit", type=int, help="Max results to return")
    parser.add_argument(
        "--json", action="store_true", dest="as_json", help="Emit JSON output"
    )
    parser.add_argument(
        "--validate", action="store_true", help="Validate index.json and cards"
    )
    parser.add_argument("--kb", type=Path, help="Override path to index.json")
    return parser


def main(argv: list[str] | None = None) -> int:
    parser = build_parser()
    args = parser.parse_args(argv)
    repo_root = default_repo_root()
    kb_path = args.kb.resolve() if args.kb else default_kb_path(repo_root)

    if args.validate:
        errors = validate_kb(kb_path, repo_root)
        if errors:
            for err in errors:
                print(f"ERROR: {err}", file=sys.stderr)
            return 1
        return 0

    query_files: list[str] = []
    mode: list[str] = []
    if args.staged:
        try:
            query_files.extend(staged_files(repo_root))
        except RuntimeError as exc:
            print(f"ERROR: {exc}", file=sys.stderr)
            return 1
        mode.append("staged")
    if args.files:
        query_files.extend(args.files)
        mode.append("files")
    text_queries: list[str] = []
    if args.topic:
        text_queries.append(args.topic)
        mode.append("topic")
    if args.plan:
        text_queries.append(args.plan)
        mode.append("plan")

    if not mode:
        parser.error(
            "Provide at least one of --validate, --staged, --files, --topic, --plan"
        )

    if not kb_path.is_file():
        print(f"ERROR: Missing KB index: {kb_path}", file=sys.stderr)
        return 1
    data = load_kb(kb_path)
    entries = data["entries"]

    if args.limit is not None:
        limit = args.limit
    elif "plan" in mode or "topic" in mode:
        limit = 5
    else:
        limit = 0

    scored: list[tuple[int, int, str, dict[str, Any], list[str]]] = []
    for entry in entries:
        total = 0
        reasons: list[str] = []
        if query_files:
            fs, fr = score_files(entry, query_files)
            total += fs
            reasons.extend(fr)
        for q in text_queries:
            ts, tr = score_text(entry, q)
            total += ts
            reasons.extend(tr)
        if total > 0:
            scored.append(
                (
                    -total,
                    SEVERITY_RANK.get(entry["severity"], 9),
                    entry["id"],
                    entry,
                    list(dict.fromkeys(reasons)),
                )
            )

    scored.sort(key=lambda item: (item[0], item[1], item[2]))
    top = scored[: max(limit, 0)] if limit > 0 else scored

    matches = [
        {
            "id": entry["id"],
            "platform": entry["platform"],
            "pattern": entry["pattern"],
            "severity": entry["severity"],
            "title": entry["title"],
            "wrong_shortcut": entry["wrong_shortcut"],
            "required_invariant": entry["required_invariant"],
            "stop_and_check": entry["stop_and_check"],
            "card": entry["card"],
            "score": -neg_score,
            "reasons": reasons,
        }
        for neg_score, _, _, entry, reasons in top
    ]

    if args.as_json:
        print(
            json.dumps(
                {
                    "schema_version": data.get("schema_version", 1),
                    "mode": mode,
                    "matched_ids": [m["id"] for m in matches],
                    "matches": matches,
                },
                indent=2,
            )
        )
    else:
        print(format_text_output(matches, mode))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
