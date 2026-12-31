#!/usr/bin/env python3
"""Merge, quality-lint, reverse-index, and VSL1-compile translated 5,000-phrase language packs.

For any target language `lang`:
1. Loads the master 5,000 English phrases (`data/slang/canonical_en_phrases_5000_v2.json`).
2. Loads all chunk translations from `<chunks_dir>/<lang>/chunk_*.json`.
3. Runs strict automated linguistic & safety QA:
   - Completeness (all 5,000 IDs present, non-empty)
   - Zero mojibake / control chars / slashes / leaked markdown numbering
   - Native script presence for non-Latin scripts (zero untranslated ASCII leakage)
   - Punctuation hygiene (no trailing '.' / '।' / '。' on statements; proper '?'/'؟'/'？' on questions)
   - Register law linter (`PROFILES[lang].banned_formal_patterns`) — returns exact failing IDs for repair!
4. Merges cleanly with existing `data/slang/sources/<lang>.json`:
   - Preserves 100% of existing curated v1 `whole_utterances`, `shorthand_rewrites`, `sources_checked`
   - Fixes `accent_fold_safe` according to `PROFILES[lang].accent_fold_safe` (preventing Indic/Thai/JA corruption!)
   - Replaces `en_to_local` with all 5,000 casual spoken entries
   - Reverse-indexes unambiguous Sec 3 translations into Sec 1 `whole_utterances` (respecting `--strict` caps & negative corpus)
5. Runs `compile_source_dict(..., strict=True)` and verifies raw size < 1.2 MB and zero FP violations!
"""

from __future__ import annotations

import argparse
import importlib.util
import json
from pathlib import Path
import re
import sys
from typing import Any

ROOT = Path(__file__).resolve().parents[1]
if str(ROOT) not in sys.path:
    sys.path.insert(0, str(ROOT))

from scripts.slang_lang_profiles import PROFILES, SCRIPT_CHAR_REGEX  # noqa: E402
from scripts.slang_normalizer import normalize_for_lookup  # noqa: E402

_build_spec = importlib.util.spec_from_file_location("build_slang_packs", ROOT / "scripts/build-slang-packs.py")
assert _build_spec and _build_spec.loader
BUILD_MOD = importlib.util.module_from_spec(_build_spec)
_build_spec.loader.exec_module(BUILD_MOD)

# International loanwords identical to English that are legitimately valid in Latin-script languages.
INTL_OK_IDENTICAL: frozenset[str] = frozenset(
    {
        "ok", "okay", "ok?", "okay?", "no", "no?", "yes", "wow", "hey", "hi", "bye",
        "bye bye", "cool", "super", "sorry", "nice", "perfect", "deal", "bravo",
        "amen", "bingo", "oops", "haha", "lol", "lmao", "omg", "wtf", "brb", "afk",
        "gg", "meh", "yo", "cheers", "ciao", "hola", "merci", "gracias", "cringe",
        "vibe", "wifi", "online", "offline", "weekend", "party", "pizza", "coffee",
        "taxi", "uber", "bus", "hotel", "bar", "gym", "spam", "link", "app", "chat",
        "selfie", "meme", "viral", "spoiler", "no spoilers", "plan b", "plus", "minus",
        "extra", "normal", "original", "classic", "exact", "total", "real", "valid",
        "respect", "chill", "relax", "stress", "fan", "boss", "team", "test", "exam",
        "match", "goal", "win", "play", "start", "stop", "ready", "free", "busy",
        "on my way", "good", "fine", "true", "same", "next", "done", "pass", "skip",
    }
)

_NUMBER_PREFIX_RE = re.compile(r"^\d+[\.\):\-]\s*")
_CONTROL_RE = re.compile(r"[\x00-\x1f\x7f\ufffd]")


def clean_translation(text: str, lang: str, is_question: bool, polarity: str) -> str:
    profile = PROFILES[lang]
    s = " ".join(str(text).strip().split())
    s = _NUMBER_PREFIX_RE.sub("", s)
    s = s.strip("\"'`«»“”‘’ ")
    # If model accidentally produced "opt1 / opt2", keep only first clean phrase
    if " / " in s:
        s = s.split(" / ", 1)[0].strip()
    # Strip trailing period/danda/fullwidth-stop so envelope reattachment stays crisp
    s = s.rstrip(".।。")
    if lang == "el":
        # Convert trailing Greek semicolon question mark to '?' for cross-platform reattach compatibility
        if s.endswith(";"):
            s = s[:-1] + "?"
    if is_question or polarity == "question":
        qmark = profile.question_mark
        s = s.rstrip("?؟？!; ")
        if s:
            s = s + qmark
        if lang == "es" and s and not s.startswith("¿"):
            s = "¿" + s
    elif polarity == "exclamation":
        s = s.rstrip("!！ ")
        if s:
            s = s + ("！" if lang in ("ja", "zh") else "!")
    else:
        # Neutral statement: strip stray trailing question marks unless genuinely rhetorical
        s = s.rstrip(".।。")
    return s.strip()


def lint_translations(
    lang: str,
    phrases: list[dict[str, Any]],
    trans_map: dict[int, str],
) -> tuple[dict[int, str], list[dict[str, Any]]]:
    """Clean and lint all 5,000 translations. Returns (cleaned_map, issues_list)."""
    profile = PROFILES[lang]
    script_re = SCRIPT_CHAR_REGEX[profile.script]
    banned_res = [re.compile(pat, re.IGNORECASE) for pat in profile.banned_formal_patterns]

    cleaned: dict[int, str] = {}
    issues: list[dict[str, Any]] = []

    for p in phrases:
        pid = int(p["id"])
        en = str(p["en"])
        is_q = bool(p.get("is_question", False))
        pol = str(p.get("polarity", "neutral"))
        raw_val = trans_map.get(pid)
        if not raw_val or not str(raw_val).strip():
            issues.append({"id": pid, "en": en, "local": "", "reason": "missing"})
            continue

        val = clean_translation(raw_val, lang, is_q, pol)
        if not val:
            issues.append({"id": pid, "en": en, "local": raw_val, "reason": "empty_after_clean"})
            continue

        if _CONTROL_RE.search(val):
            issues.append({"id": pid, "en": en, "local": val, "reason": "control_or_mojibake"})
            continue

        if len(val) > 120:
            issues.append({"id": pid, "en": en, "local": val, "reason": "too_long"})
            continue

        # Non-Latin script presence check
        if profile.script != "latin":
            if not script_re.search(val):
                issues.append({"id": pid, "en": en, "local": val, "reason": f"missing_{profile.script}_script"})
                continue
            # Also reject mixed raw English words (>= 4 ASCII letters) in non-Latin scripts except rare brand/units
            ascii_words = re.findall(r"[A-Za-z]{4,}", val)
            if ascii_words and lang not in ("ms", "id", "tl"):
                issues.append(
                    {"id": pid, "en": en, "local": val, "reason": f"ascii_leak:{','.join(ascii_words[:2])}"}
                )
                continue
        else:
            # For Latin languages (other than English), flag identical multi-word copies of English
            if lang != "en":
                en_norm = normalize_for_lookup(en, "en").core_norm
                val_norm = normalize_for_lookup(val, lang).core_norm
                if en_norm == val_norm and len(en_norm.split()) >= 2 and en_norm not in INTL_OK_IDENTICAL:
                    issues.append({"id": pid, "en": en, "local": val, "reason": "untranslated_en_copy"})
                    continue

        # Register law formal-leakage check
        formal_hit = None
        for bre in banned_res:
            if bre.search(val):
                formal_hit = bre.pattern
                break
        if formal_hit is not None:
            issues.append({"id": pid, "en": en, "local": val, "reason": f"formal_leak:{formal_hit}"})
            cleaned[pid] = val  # Keep provisional value so repair pass sees what to rewrite
            continue

        cleaned[pid] = val

    return cleaned, issues


def load_chunks(chunks_dir: Path, lang: str) -> dict[int, str]:
    lang_dir = chunks_dir / lang
    merged: dict[int, str] = {}
    if not lang_dir.is_dir():
        return merged
    for path in sorted(lang_dir.glob("chunk_*.json")):
        data = json.loads(path.read_text(encoding="utf-8"))
        if isinstance(data, dict):
            for k, v in data.items():
                if str(k).isdigit():
                    merged[int(k)] = str(v)
        elif isinstance(data, list):
            for item in data:
                if isinstance(item, dict) and "id" in item and "local" in item:
                    merged[int(item["id"])] = str(item["local"])
    # Apply any repair overlays last (repairs override earlier chunks)
    for path in sorted(lang_dir.glob("repair_*.json")):
        data = json.loads(path.read_text(encoding="utf-8"))
        if isinstance(data, dict):
            for k, v in data.items():
                if str(k).isdigit():
                    merged[int(k)] = str(v)
        elif isinstance(data, list):
            for item in data:
                if isinstance(item, dict) and "id" in item and "local" in item:
                    merged[int(item["id"])] = str(item["local"])
    return merged


def merge_into_source_and_compile(
    lang: str,
    phrases_path: Path,
    chunks_dir: Path,
    sources_dir: Path,
    dist_dir: Path,
    allow_minor_issues: bool = False,
) -> dict[str, Any]:
    profile = PROFILES[lang]
    phrases_doc = json.loads(phrases_path.read_text(encoding="utf-8"))
    phrases: list[dict[str, Any]] = phrases_doc["phrases"]

    if lang == "en":
        trans_map = {int(p["id"]): str(p["en"]) for p in phrases}
    else:
        trans_map = load_chunks(chunks_dir, lang)

    cleaned, issues = lint_translations(lang, phrases, trans_map)
    missing_or_hard = [x for x in issues if not x["reason"].startswith("formal_leak:")]
    formal_issues = [x for x in issues if x["reason"].startswith("formal_leak:")]

    if missing_or_hard and not allow_minor_issues:
        return {
            "ok": False,
            "lang": lang,
            "translated": len(cleaned),
            "hard_issues": len(missing_or_hard),
            "formal_issues": len(formal_issues),
            "sample_issues": (missing_or_hard + formal_issues)[:25],
            "all_issue_ids": sorted({x["id"] for x in issues}),
        }
    if formal_issues and not allow_minor_issues:
        return {
            "ok": False,
            "lang": lang,
            "translated": len(cleaned),
            "hard_issues": 0,
            "formal_issues": len(formal_issues),
            "sample_issues": formal_issues[:25],
            "all_issue_ids": sorted({x["id"] for x in formal_issues}),
        }

    src_path = sources_dir / f"{lang}.json"
    src = json.loads(src_path.read_text(encoding="utf-8"))

    # Collect negative corpus keys for this language so we never reverse-index a negative sentence.
    neg_keys = {
        normalize_for_lookup(sent, lang).core_norm
        for sent_lang, sent in BUILD_MOD.NEGATIVE_CORPUS
        if sent_lang == lang
    }

    # 1. Preserve ALL existing curated v1 whole_utterances, fixing accent_fold_safe for non-Latin scripts!
    sec1_out: list[dict[str, Any]] = []
    seen_sec1: set[str] = set()
    for item in src.get("whole_utterances", []):
        entry = dict(item)
        if not profile.accent_fold_safe:
            entry["accent_fold_safe"] = False
        try:
            nk, pol = BUILD_MOD._normalize_entry_key(str(entry["key"]), lang)
        except ValueError:
            continue
        exp_pol = str(entry.get("polarity") or "").strip().lower()
        if exp_pol in ("question", "exclamation", "neutral"):
            bare = nk.rstrip("?!")
            nk = bare + "?" if exp_pol == "question" else (bare + "!" if exp_pol == "exclamation" else bare)
        if nk in seen_sec1:
            continue
        seen_sec1.add(nk)
        sec1_out.append(entry)

    # 2. Fix accent_fold_safe on existing shorthand_rewrites too (prevents Indic/JA Sec 2 alias bloat!).
    sec2_out: list[dict[str, Any]] = []
    for item in src.get("shorthand_rewrites", []):
        entry = dict(item)
        if not profile.accent_fold_safe:
            entry["accent_fold_safe"] = False
        sec2_out.append(entry)

    # 3. Build new 5,000-phrase en_to_local (Sec 3) AND reverse-index unambiguous entries into Sec 1!
    sec3_out: list[dict[str, Any]] = []
    seen_sec3: set[str] = set()
    added_sec1 = 0

    for p in phrases:
        pid = int(p["id"])
        en = str(p["en"])
        pol = str(p.get("polarity", "neutral"))
        reg = str(p.get("register", "casual"))
        is_q = bool(p.get("is_question", False))
        local = cleaned.get(pid)
        if not local:
            continue

        nk3, _ = BUILD_MOD._normalize_entry_key(en, "en")
        if pol == "question":
            nk3 = nk3.rstrip("?!") + "?"
        elif pol == "exclamation":
            nk3 = nk3.rstrip("?!") + "!"
        else:
            nk3 = nk3.rstrip("?!")
        if nk3 in seen_sec3:
            continue
        seen_sec3.add(nk3)

        sec3_out.append(
            {
                "en": en,
                "local": local,
                "polarity": pol,
                "register": reg,
                "origin": "vipi_casual_5k_v2",
            }
        )

        # Reverse-index into Sec 1 (skip identity en->en, skip >6 tokens or >72 chars, skip negative corpus)
        if lang == "en":
            continue
        try:
            env_loc = normalize_for_lookup(local, lang)
        except Exception:
            continue
        loc_bare = env_loc.core_norm
        if not loc_bare or loc_bare in neg_keys:
            continue
        # Mirror neutral key strategy for grammatical questions (unless polarity-distinct) so
        # both with '?' and without '?' match on L -> en!
        if pol == "question":
            sec1_key_raw = loc_bare + "?"
            sec1_pol = "question"
        elif pol == "exclamation":
            sec1_key_raw = loc_bare + "!"
            sec1_pol = "exclamation"
        else:
            sec1_key_raw = loc_bare
            sec1_pol = "neutral"

        if len(sec1_key_raw.split()) > 6 or len(sec1_key_raw) > 72:
            continue
        if sec1_key_raw in seen_sec1:
            continue

        # Ensure English target carries '?' if source is a grammatical question
        en_display = en
        if is_q and not en_display.endswith("?"):
            en_display = en_display + "?"

        seen_sec1.add(sec1_key_raw)
        sec1_out.append(
            {
                "key": sec1_key_raw,
                "en": en_display,
                "canonical": local,
                "gloss": "",
                "register": reg,
                "polarity": sec1_pol,
                "accent_fold_safe": profile.accent_fold_safe and len(loc_bare.split()) >= 2,
                "origin": "vipi_casual_5k_v2",
            }
        )
        added_sec1 += 1

    sources_checked = list(src.get("sources_checked", []))
    tag = "vipi-casual-5000-v2-curated-spoken-register"
    if tag not in sources_checked:
        sources_checked.append(tag)

    updated_src = {
        "schema": "vipi-slang-source-1",
        "lang": lang,
        "language_name": src.get("language_name", profile.name),
        "sources_checked": sources_checked,
        "whole_utterances": sec1_out,
        "shorthand_rewrites": sec2_out,
        "en_to_local": sec3_out,
    }

    # Compile & safety-gate strictly BEFORE writing back to repo!
    raw, _pack, meta = BUILD_MOD.compile_source_dict(updated_src, strict=True)
    gz = BUILD_MOD._gzip_deterministic(raw)

    # Write updated source JSON + staged binary artifacts
    src_path.write_text(json.dumps(updated_src, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")
    dist_dir.mkdir(parents=True, exist_ok=True)
    (dist_dir / f"slang-{lang}-v1.vsl1").write_bytes(raw)
    (dist_dir / f"slang-{lang}-v1.vsl1.gz").write_bytes(gz)

    return {
        "ok": True,
        "lang": lang,
        "sec1_src": len(sec1_out),
        "sec1_added": added_sec1,
        "sec1_compiled": meta["sec1_count"],
        "sec2_compiled": meta["sec2_count"],
        "sec3_compiled": meta["sec3_count"],
        "raw_bytes": meta["raw_bytes"],
        "gzip_bytes": meta["gzip_bytes"],
        "hard_issues": len(missing_or_hard),
        "formal_issues": len(formal_issues),
    }


def main() -> int:
    parser = argparse.ArgumentParser(description="Lint, merge, and VSL1-compile 5,000-phrase language packs.")
    parser.add_argument("--langs", required=True, help="Comma-separated language codes or 'all'.")
    parser.add_argument(
        "--phrases",
        type=Path,
        default=ROOT / "data/slang/canonical_en_phrases_5000_v2.json",
    )
    parser.add_argument(
        "--chunks-dir",
        type=Path,
        default=Path.home() / ".gemini/antigravity-cli/scratch/vipi-slang-5k/chunks",
    )
    parser.add_argument("--sources-dir", type=Path, default=ROOT / "data/slang/sources")
    parser.add_argument(
        "--dist-dir",
        type=Path,
        default=Path.home() / ".gemini/antigravity-cli/scratch/vipi-slang-5k/dist",
    )
    parser.add_argument("--lint-only", action="store_true")
    parser.add_argument("--allow-minor-issues", action="store_true")
    args = parser.parse_args()

    langs = sorted(PROFILES.keys()) if args.langs.strip().lower() == "all" else [c.strip().lower() for c in args.langs.split(",") if c.strip()]
    phrases_doc = json.loads(args.phrases.read_text(encoding="utf-8"))
    phrases = phrases_doc["phrases"]

    results = []
    any_fail = False
    for lang in langs:
        if args.lint_only:
            tmap = {int(p["id"]): str(p["en"]) for p in phrases} if lang == "en" else load_chunks(args.chunks_dir, lang)
            cleaned, issues = lint_translations(lang, phrases, tmap)
            res = {
                "lang": lang,
                "loaded": len(tmap),
                "cleaned": len(cleaned),
                "issues": len(issues),
                "issue_ids": sorted({x["id"] for x in issues}),
                "sample": issues[:20],
            }
            if issues:
                any_fail = True
        else:
            res = merge_into_source_and_compile(
                lang,
                args.phrases,
                args.chunks_dir,
                args.sources_dir,
                args.dist_dir,
                allow_minor_issues=args.allow_minor_issues,
            )
            if not res.get("ok"):
                any_fail = True
        results.append(res)
    print(json.dumps(results, indent=2, ensure_ascii=False))
    return 1 if any_fail else 0


if __name__ == "__main__":
    raise SystemExit(main())
