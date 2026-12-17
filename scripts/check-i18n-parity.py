#!/usr/bin/env python3
"""Verify 100% non-English localization parity across Android XML and iOS .xcstrings catalogs."""

from __future__ import annotations

import json
import re
import sys
import xml.etree.ElementTree as ET
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]

REQUIRED_ANDROID_LOCALES = (
    "values-ar",
    "values-de",
    "values-es",
    "values-fr",
    "values-it",
    "values-ja",
    "values-ko",
    "values-pt",
    "values-pt-rBR",
    "values-pt-rPT",
    "values-sw",
    "values-zh",
    "values-zh-rTW",
)

REQUIRED_IOS_LOCALES = (
    "ar",
    "de",
    "es",
    "fr",
    "it",
    "ja",
    "ko",
    "pt",
    "pt-BR",
    "pt-PT",
    "sw",
    "zh-Hans",
    "zh-Hant",
)

REQUIRED_IOS_CATALOGS = (
    "ios/Vipi/Localizable.xcstrings",
    "ios/Vipi/InfoPlist.xcstrings",
    "ios/Vipi/NativeHelp.xcstrings",
    "ios/Vipi/ConversationStreak.xcstrings",
    "ios/VipiClip/Localizable.xcstrings",
    "ios/VipiNotificationService/Localizable.xcstrings",
)

ANDROID_FMT_RE = re.compile(r"%(?:(\d+)\$)?[+#0,-]*(?:\d+)?(?:\.\d+)?([sdDfF%])")
IOS_FMT_RE = re.compile(r"%(?:(\d+)\$)?[+#0-]*(?:\d+)?(?:\.\d+)?(?:ll|l)?([@dDuUfF%])")

PLURAL_REQUIREMENTS_ANDROID = {
    "values-ar": {"zero", "one", "two", "few", "many", "other"},
    "values-de": {"one", "other"},
    "values-es": {"one", "other"},
    "values-fr": {"one", "other"},
    "values-it": {"one", "other"},
    "values-ja": {"other"},
    "values-ko": {"other"},
    "values-pt": {"one", "other"},
    "values-pt-rBR": {"one", "other"},
    "values-pt-rPT": {"one", "other"},
    "values-sw": {"one", "other"},
    "values-zh": {"other"},
    "values-zh-rTW": {"other"},
}


def canonical_fmt_map(text: str, pattern: re.Pattern[str]) -> dict[int, str]:
    """Return {1-based arg index: normalized conversion type} for format specifiers."""
    result: dict[int, str] = {}
    seq = 0
    for match in pattern.finditer(text):
        conv = match.group(2)
        if conv == "%":
            continue
        pos = match.group(1)
        if pos is not None:
            idx = int(pos)
        else:
            seq += 1
            idx = seq
        norm = "d" if conv in ("d", "i", "u", "D", "U") else conv
        result[idx] = norm
    return result


def has_unescaped_android_apostrophe(raw_text: str) -> bool:
    """Android XML requires apostrophes outside double-quoted strings to be escaped as \\'."""
    stripped = raw_text.strip()
    if len(stripped) >= 2 and stripped[0] == '"' and stripped[-1] == '"':
        return False
    idx = 0
    while idx < len(raw_text):
        ch = raw_text[idx]
        if ch == "\\":
            idx += 2
            continue
        if ch == "'":
            return True
        idx += 1
    return False


def parse_android_strings(
    path: Path,
) -> tuple[dict[str, str], dict[str, dict[str, str]], list[str]]:
    errors: list[str] = []
    strings: dict[str, str] = {}
    plurals: dict[str, dict[str, str]] = {}
    try:
        tree = ET.parse(path)
    except ET.ParseError as exc:
        return strings, plurals, [f"{path.relative_to(ROOT)}: invalid XML: {exc}"]
    root = tree.getroot()
    for elem in root:
        name = elem.attrib.get("name", "")
        translatable = elem.attrib.get("translatable", "true").lower() != "false"
        if not translatable:
            continue
        if elem.tag == "string":
            if name in strings:
                errors.append(
                    f"{path.relative_to(ROOT)}: duplicate <string name='{name}'>"
                )
            val = "".join(elem.itertext())
            if has_unescaped_android_apostrophe(val):
                errors.append(
                    f"{path.relative_to(ROOT)}: unescaped apostrophe in <string name='{name}'>"
                )
            strings[name] = val
        elif elem.tag == "plurals":
            if name in plurals:
                errors.append(
                    f"{path.relative_to(ROOT)}: duplicate <plurals name='{name}'>"
                )
            items: dict[str, str] = {}
            for child in elem:
                if child.tag == "item":
                    qty = child.attrib.get("quantity", "")
                    val = "".join(child.itertext())
                    if has_unescaped_android_apostrophe(val):
                        errors.append(
                            f"{path.relative_to(ROOT)}: unescaped apostrophe in <plurals name='{name}' quantity='{qty}'>"
                        )
                    items[qty] = val
            plurals[name] = items
    return strings, plurals, errors


def check_android(errors: list[str]) -> dict[str, object]:
    res_dir = ROOT / "android/app/src/main/res"
    base_path = res_dir / "values/strings.xml"
    base_strings, base_plurals, base_errs = parse_android_strings(base_path)
    errors.extend(base_errs)

    actual_locales = sorted(
        p.name for p in res_dir.iterdir() if p.is_dir() and p.name.startswith("values-")
    )
    missing_dirs = sorted(set(REQUIRED_ANDROID_LOCALES) - set(actual_locales))
    if missing_dirs:
        errors.append(f"Android missing required locale directories: {missing_dirs}")

    for loc in actual_locales:
        xml_path = res_dir / loc / "strings.xml"
        if not xml_path.is_file():
            errors.append(f"Android locale {loc} missing strings.xml")
            continue
        loc_strings, loc_plurals, loc_errs = parse_android_strings(xml_path)
        errors.extend(loc_errs)

        missing_keys = sorted(set(base_strings) - set(loc_strings))
        extra_keys = sorted(set(loc_strings) - set(base_strings))
        if missing_keys:
            errors.append(
                f"Android {loc}: {len(missing_keys)} missing string(s), e.g. {missing_keys[:5]}"
            )
        if extra_keys:
            errors.append(
                f"Android {loc}: {len(extra_keys)} extra/orphan string(s), e.g. {extra_keys[:5]}"
            )

        for key, base_val in base_strings.items():
            if key not in loc_strings:
                continue
            loc_val = loc_strings[key]
            if base_val.strip() and not loc_val.strip():
                errors.append(f"Android {loc}: empty translation for '{key}'")
            base_fmt = canonical_fmt_map(base_val, ANDROID_FMT_RE)
            loc_fmt = canonical_fmt_map(loc_val, ANDROID_FMT_RE)
            if base_fmt != loc_fmt:
                errors.append(
                    f"Android {loc}: format mismatch for '{key}': expected {base_fmt}, got {loc_fmt}"
                )

        missing_plurals = sorted(set(base_plurals) - set(loc_plurals))
        extra_plurals = sorted(set(loc_plurals) - set(base_plurals))
        if missing_plurals:
            errors.append(
                f"Android {loc}: {len(missing_plurals)} missing plural(s): {missing_plurals}"
            )
        if extra_plurals:
            errors.append(
                f"Android {loc}: {len(extra_plurals)} extra/orphan plural(s): {extra_plurals}"
            )
        required_qtys = PLURAL_REQUIREMENTS_ANDROID.get(loc, {"other"})
        for key, base_items in base_plurals.items():
            if key not in loc_plurals:
                continue
            loc_items = loc_plurals[key]
            missing_qtys = sorted(required_qtys - set(loc_items))
            if missing_qtys:
                errors.append(
                    f"Android {loc}: plural '{key}' missing quantities {missing_qtys}"
                )
            base_other_fmt = canonical_fmt_map(
                base_items.get("other", ""), ANDROID_FMT_RE
            )
            for qty, qval in loc_items.items():
                if not qval.strip():
                    errors.append(f"Android {loc}: empty plural '{key}'[{qty}]")
                q_fmt = canonical_fmt_map(qval, ANDROID_FMT_RE)
                if q_fmt and q_fmt != base_other_fmt:
                    errors.append(
                        f"Android {loc}: plural format mismatch for '{key}'[{qty}]: expected {base_other_fmt}, got {q_fmt}"
                    )

    return {
        "base_strings": len(base_strings),
        "base_plurals": len(base_plurals),
        "locales_checked": len(actual_locales),
    }


def check_ios_entry_fmt(
    rel: str,
    key: str,
    loc: str,
    entry: dict[str, object],
    base_fmt: dict[int, str],
    errors: list[str],
) -> None:
    if "stringUnit" in entry:
        unit = entry["stringUnit"]
        if not isinstance(unit, dict):
            errors.append(f"{rel}: '{key}'[{loc}] invalid stringUnit")
            return
        state = unit.get("state")
        val = str(unit.get("value", ""))
        if state != "translated":
            errors.append(
                f"{rel}: '{key}'[{loc}] state='{state}' (expected 'translated')"
            )
        if key.strip() and not val.strip():
            errors.append(f"{rel}: '{key}'[{loc}] empty translation value")
        if (key.startswith(" ") and not val.startswith(" ")) or (
            key.endswith(" ") and not val.endswith(" ")
        ):
            errors.append(
                f"{rel}: '{key}'[{loc}] dropped leading/trailing whitespace: {val!r}"
            )
        loc_fmt = canonical_fmt_map(val, IOS_FMT_RE)
        if loc_fmt != base_fmt:
            errors.append(
                f"{rel}: '{key}'[{loc}] format mismatch: expected {base_fmt}, got {loc_fmt} (value={val!r})"
            )
    elif "variations" in entry:
        variations = entry["variations"]
        plural = variations.get("plural") if isinstance(variations, dict) else None
        if not isinstance(plural, dict) or "other" not in plural:
            errors.append(f"{rel}: '{key}'[{loc}] variations missing plural.other")
            return
        for qty, qentry in plural.items():
            unit = qentry.get("stringUnit") if isinstance(qentry, dict) else None
            if not isinstance(unit, dict):
                errors.append(f"{rel}: '{key}'[{loc}] plural[{qty}] missing stringUnit")
                continue
            if unit.get("state") != "translated":
                errors.append(
                    f"{rel}: '{key}'[{loc}] plural[{qty}] state='{unit.get('state')}' (expected 'translated')"
                )
            val = str(unit.get("value", ""))
            if not val.strip():
                errors.append(f"{rel}: '{key}'[{loc}] plural[{qty}] empty value")
            loc_fmt = canonical_fmt_map(val, IOS_FMT_RE)
            if loc_fmt and loc_fmt != base_fmt:
                errors.append(
                    f"{rel}: '{key}'[{loc}] plural[{qty}] format mismatch: expected {base_fmt}, got {loc_fmt}"
                )
    else:
        errors.append(f"{rel}: '{key}'[{loc}] has neither stringUnit nor variations")


def check_ios(errors: list[str]) -> dict[str, object]:
    for req_rel in REQUIRED_IOS_CATALOGS:
        if not (ROOT / req_rel).is_file():
            errors.append(f"iOS missing required string catalog: {req_rel}")

    catalogs = sorted((ROOT / "ios").rglob("*.xcstrings"))
    summary: dict[str, int] = {}
    for path in catalogs:
        rel = path.relative_to(ROOT).as_posix()
        try:
            data = json.loads(path.read_text(encoding="utf-8"))
        except json.JSONDecodeError as exc:
            errors.append(f"{rel}: invalid JSON: {exc}")
            continue
        if data.get("sourceLanguage") != "en":
            errors.append(
                f"{rel}: expected sourceLanguage='en', got {data.get('sourceLanguage')!r}"
            )
        strings = data.get("strings", {})
        if not isinstance(strings, dict):
            errors.append(f"{rel}: 'strings' must be an object")
            continue

        translatable_count = 0
        for key, entry in strings.items():
            if not isinstance(entry, dict):
                errors.append(f"{rel}: key '{key}' is not an object")
                continue
            if entry.get("shouldTranslate") is False:
                continue
            if entry.get("extractionState") == "stale":
                errors.append(f"{rel}: stale key '{key}' should be pruned or updated")
                continue
            translatable_count += 1
            locs = entry.get("localizations", {})
            if not isinstance(locs, dict):
                errors.append(f"{rel}: key '{key}' missing localizations object")
                continue
            base_fmt = canonical_fmt_map(key, IOS_FMT_RE)
            missing_locs = [loc for loc in REQUIRED_IOS_LOCALES if loc not in locs]
            if missing_locs:
                errors.append(
                    f"{rel}: key {key!r} missing {len(missing_locs)} locale(s): {missing_locs[:5]}"
                )
                continue
            for loc in REQUIRED_IOS_LOCALES:
                check_ios_entry_fmt(rel, key, loc, locs[loc], base_fmt, errors)
        summary[rel] = translatable_count
    return {"catalogs": summary, "required_locales": len(REQUIRED_IOS_LOCALES)}


def main() -> int:
    errors: list[str] = []
    android_summary = check_android(errors)
    ios_summary = check_ios(errors)
    if errors:
        print(f"i18n parity check FAILED with {len(errors)} error(s):", file=sys.stderr)
        for err in errors[:60]:
            print(f"  - {err}", file=sys.stderr)
        if len(errors) > 60:
            print(f"  ... and {len(errors) - 60} more error(s)", file=sys.stderr)
        return 1
    print(
        json.dumps(
            {"ok": True, "android": android_summary, "ios": ios_summary},
            indent=2,
            sort_keys=True,
        )
    )
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
