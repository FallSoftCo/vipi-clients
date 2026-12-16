"""Strict native-script predicate rejecting non-native ASCII/Latin junk in non-Latin packs.

Eliminates romanized filename junk (e.g., Thai `faa4laep3`, `english`, `tokyo`, or ASCII
filenames inside `ja`/`zh`/`ar` Wikimedia categories) across Commons Studio, preselection,
selection, and `.vpack` serialization while keeping legitimate mixed terms (e.g. `Tシャツ`).
"""

from __future__ import annotations

import unicodedata

from ops.pronunciation_ingest.normalizer import canonical_lang_code

_NATIVE_LETTER_CATEGORIES: frozenset[str] = frozenset(
    {"Lu", "Ll", "Lt", "Lm", "Lo", "Nd"}
)

_CYRILLIC_RANGES: tuple[tuple[int, int], ...] = (
    (0x0400, 0x052F),  # Cyrillic + Cyrillic Supplement
    (0x1C80, 0x1C8F),  # Cyrillic Extended-C
    (0x2DE0, 0x2DFF),  # Cyrillic Extended-A
    (0xA640, 0xA69F),  # Cyrillic Extended-B
)

_ARABIC_RANGES: tuple[tuple[int, int], ...] = (
    (0x0600, 0x06FF),  # Arabic
    (0x0750, 0x077F),  # Arabic Supplement
    (0x0870, 0x08FF),  # Arabic Extended-A / B
    (0xFB50, 0xFDFF),  # Arabic Presentation Forms-A
    (0xFE70, 0xFEFF),  # Arabic Presentation Forms-B
)

_CJK_RANGES: tuple[tuple[int, int], ...] = (
    (0x3400, 0x4DBF),  # CJK Unified Ideographs Extension A
    (0x4E00, 0x9FFF),  # CJK Unified Ideographs
    (0xF900, 0xFAFF),  # CJK Compatibility Ideographs
    (0x20000, 0x2EE5F),  # CJK Unified Ideographs Extensions B-I
)

_DEVANAGARI_RANGES: tuple[tuple[int, int], ...] = (
    (0x0900, 0x097F),  # Devanagari
    (0xA8E0, 0xA8FF),  # Devanagari Extended
)

# Canonical non-Latin languages that MUST contain >= 1 native-script character per term.
# Note: Serbian (`sr`) is intentionally omitted because Serbian legitimately uses both
# Cyrillic and Latin orthographies.
NON_LATIN_SCRIPT_RANGES: dict[str, tuple[tuple[int, int], ...]] = {
    "th": ((0x0E01, 0x0E3A), (0x0E40, 0x0E4E), (0x0E50, 0x0E59)),
    "ja": (
        (0x3040, 0x309F),  # Hiragana
        (0x30A0, 0x30FF),  # Katakana
        (0x31F0, 0x31FF),  # Katakana Phonetic Extensions
        (0xFF66, 0xFF9F),  # Halfwidth Katakana
        (0x3005, 0x3006),  # Ideographic iteration / closing marks
        *_CJK_RANGES,
    ),
    "zh": (
        *_CJK_RANGES,
        (0x3100, 0x312F),  # Bopomofo
        (0x31A0, 0x31BF),  # Bopomofo Extended
    ),
    "ar": _ARABIC_RANGES,
    "fa": _ARABIC_RANGES,
    "ur": _ARABIC_RANGES,
    "ug": _ARABIC_RANGES,
    "ko": (
        (0x1100, 0x11FF),  # Hangul Jamo
        (0x3130, 0x318F),  # Hangul Compatibility Jamo
        (0xA960, 0xA97F),  # Hangul Jamo Extended-A
        (0xAC00, 0xD7A3),  # Hangul Syllables
        (0xD7B0, 0xD7FF),  # Hangul Jamo Extended-B
    ),
    "he": (
        (0x0590, 0x05FF),  # Hebrew
        (0xFB1D, 0xFB4F),  # Alphabetic Presentation Forms (Hebrew)
    ),
    "ru": _CYRILLIC_RANGES,
    "uk": _CYRILLIC_RANGES,
    "be": _CYRILLIC_RANGES,
    "bg": _CYRILLIC_RANGES,
    "mk": _CYRILLIC_RANGES,
    "el": (
        (0x0370, 0x03FF),  # Greek and Coptic
        (0x1F00, 0x1FFF),  # Greek Extended
    ),
    "hi": _DEVANAGARI_RANGES,
    "mr": _DEVANAGARI_RANGES,
    "bn": ((0x0980, 0x09FF),),
    "gu": ((0x0A80, 0x0AFF),),
    "ta": ((0x0B80, 0x0BFF),),
    "te": ((0x0C00, 0x0C7F),),
    "kn": ((0x0C80, 0x0CFF),),
    "ml": ((0x0D00, 0x0D7F),),
    "ka": (
        (0x10A0, 0x10FF),  # Georgian
        (0x1C90, 0x1CBF),  # Georgian Extended
        (0x2D00, 0x2D2F),  # Georgian Supplement
    ),
    "hy": (
        (0x0530, 0x058F),  # Armenian
        (0xFB13, 0xFB17),  # Armenian Ligatures
    ),
    "am": (
        (0x1200, 0x137F),  # Ethiopic
        (0x1380, 0x139F),  # Ethiopic Supplement
        (0x2D80, 0x2DDF),  # Ethiopic Extended
        (0xAB00, 0xAB2F),  # Ethiopic Extended-A
    ),
    "my": (
        (0x1000, 0x109F),  # Myanmar
        (0xA9E0, 0xA9FF),  # Myanmar Extended-B
        (0xAA60, 0xAA7F),  # Myanmar Extended-A
    ),
    "km": (
        (0x1780, 0x17FF),  # Khmer
        (0x19E0, 0x19FF),  # Khmer Symbols
    ),
    "lo": ((0x0E80, 0x0EFF),),
}

NON_LATIN_SCRIPT_LANGUAGES: frozenset[str] = frozenset(NON_LATIN_SCRIPT_RANGES.keys())


def is_native_script_term(term: str, lang: str) -> bool:
    """Return True iff `term` is non-empty and satisfies the native-script gate for `lang`.

    For non-Latin languages in `NON_LATIN_SCRIPT_LANGUAGES`, requires at least one
    character inside the language's native Unicode script range(s). Latin-script and
    digraphic languages pass any non-empty term.
    """
    if not term or not term.strip():
        return False
    canon = canonical_lang_code(lang)
    ranges = NON_LATIN_SCRIPT_RANGES.get(canon)
    if ranges is None:
        return True
    for ch in term:
        if ch == "\u0640" or unicodedata.category(ch) not in _NATIVE_LETTER_CATEGORIES:
            continue
        cp = ord(ch)
        for lo, hi in ranges:
            if lo <= cp <= hi:
                return True
    return False
