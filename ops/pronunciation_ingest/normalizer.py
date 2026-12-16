"""Script-aware canonical normalizer, SHA-256 key hashing, and k~=100 bucket routing."""

from __future__ import annotations

import hashlib
import math
import re
import unicodedata

from ops.pronunciation_ingest.lang_codes import (
    ALL_SUPPORTED_LANGUAGES,
    BERGAMOT_ONLY_LANGUAGES,
    CORE_LANGUAGES,
    ISO_IMPLIED_REGION,
    ISO_TO_VIPI_LANG,
    MLKIT_EXTRA_LANGUAGES,
)

__all__ = [
    "ALL_SUPPORTED_LANGUAGES",
    "BERGAMOT_ONLY_LANGUAGES",
    "CORE_LANGUAGES",
    "ISO_IMPLIED_REGION",
    "ISO_TO_VIPI_LANG",
    "MLKIT_EXTRA_LANGUAGES",
    "arabic_hamza_folded",
    "bucket_count_for_catalog",
    "bucket_hex",
    "bucket_id_for_hash",
    "canonical_lang_code",
    "canonicalize_language",
    "compute_key_hash64",
    "lookup_candidates",
    "normalize_region_tag",
    "normalize_term",
    "split_compound_fallback",
    "strip_arabic_tashkeel",
    "strip_latin_diacritics",
]

# Arabic tashkeel (vowel diacritics), dagger alef, annotation signs, and tatweel.
_ARABIC_STRIP_RE = re.compile(r"[\u0610-\u061A\u0640\u064B-\u065F\u0670\u06D6-\u06ED]")

# Hebrew niqqud & cantillation marks (U+0591..U+05C7) and word-internal geresh/gershayim.
_HEBREW_NIQQUD_RE = re.compile(r"[\u0591-\u05C7]")
_HEBREW_JOINERS: frozenset[str] = frozenset({"\u05f3", "\u05f4"})

# Persian & Urdu diacritics (U+064B..U+065F, U+0670, U+06D6..U+06ED) and tatweel (U+0640).
_PERSIAN_URDU_STRIP_RE = re.compile(r"[\u0640\u064B-\u065F\u0670\u06D6-\u06ED]")
_MULTI_ZWNJ_RE = re.compile(r"\u200c{2,}")
_TURKIC_I_DOT_RE = re.compile(r"i\u0307+")

_TURKIC_LANGS: frozenset[str] = frozenset({"tr", "az"})
_CYRILLIC_SLAVIC_LANGS: frozenset[str] = frozenset({"ru", "uk", "be", "bg", "sr", "mk"})
_PERSIAN_URDU_LANGS: frozenset[str] = frozenset({"fa", "ur"})
_INDIC_JOINER_LANGS: frozenset[str] = frozenset(
    {"ml", "hi", "bn", "ta", "te", "kn", "mr", "gu", "pa", "si"}
)
_INDIC_VIRAMAS: frozenset[str] = frozenset(
    {
        "\u094d",  # Devanagari
        "\u09cd",  # Bengali
        "\u0a4d",  # Gurmukhi
        "\u0acd",  # Gujarati
        "\u0b4d",  # Oriya
        "\u0bcd",  # Tamil
        "\u0c4d",  # Telugu
        "\u0ccd",  # Kannada
        "\u0d4d",  # Malayalam
        "\u0dca",  # Sinhala
    }
)

# Explicit Romance apostrophe elision maps matching Kotlin :core & Swift VipiCore.
_ELISION_MAP: dict[str, dict[str, str]] = {
    "fr": {
        "l'": "le",
        "d'": "de",
        "j'": "je",
        "n'": "ne",
        "s'": "se",
        "t'": "te",
        "c'": "ce",
        "m'": "me",
        "qu'": "que",
    },
    "it": {
        "l'": "la",
        "d'": "di",
        "c'": "ci",
        "s'": "si",
        "t'": "ti",
        "m'": "mi",
        "n'": "ne",
    },
    "ca": {
        "l'": "el",
        "d'": "de",
        "m'": "me",
        "t'": "te",
        "s'": "se",
        "n'": "ne",
    },
}


def canonical_lang_code(raw_code: str) -> str:
    """Map ISO-639-1, ISO-639-2/3, legacy aliases, or BCP-47 tags to Vipi canonical code."""
    cleaned = raw_code.strip().replace("_", "-").lower()
    if not cleaned:
        raise ValueError("Language code must not be empty")
    primary = cleaned.split("-", 1)[0]
    if primary in ISO_TO_VIPI_LANG:
        return ISO_TO_VIPI_LANG[primary]
    if 2 <= len(primary) <= 8 and primary.isalpha():
        return primary
    raise ValueError(f"Unsupported language code: {raw_code!r}")


canonicalize_language = canonical_lang_code


def normalize_region_tag(raw_region: str | None, lang: str) -> str:
    """Normalize dialect/region tags (e.g. `es_mx`, `en-uk`, `Sw-ke`) to BCP-47."""
    canon_lang = canonical_lang_code(lang)
    if not raw_region:
        implied = ISO_IMPLIED_REGION.get(lang.strip().lower())
        return implied or canon_lang

    token = raw_region.strip().replace("_", "-")
    if not token:
        return canon_lang

    lower = token.lower()
    if lower in ISO_IMPLIED_REGION:
        return ISO_IMPLIED_REGION[lower]

    parts = [p for p in token.split("-") if p]
    if not parts:
        return canon_lang

    # Handle bare country codes like "MX", "KE", "GB", "UK", "BR", "CA", "US", "FR".
    # Only treat lowercase matching `canon_lang` (e.g. "fr") as generic; uppercase "FR" -> "fr-FR".
    if len(parts) == 1 and len(parts[0]) == 2 and parts[0].isalpha():
        if parts[0] == canon_lang:
            return canon_lang
        country = parts[0].upper()
        if country == "UK":
            country = "GB"
        return f"{canon_lang}-{country}"

    # Handle lang-REGION or lang-REGION-variant.
    try:
        head_lang = canonical_lang_code(parts[0])
    except ValueError:
        head_lang = canon_lang

    if len(parts) == 1:
        return head_lang

    region = parts[1].upper()
    if region == "UK":
        region = "GB"
    if len(parts) == 2:
        return f"{head_lang}-{region}"
    variants = "-".join(p.lower() for p in parts[2:])
    return f"{head_lang}-{region}-{variants}"


def strip_arabic_tashkeel(text: str) -> str:
    """Strip Arabic tashkeel/tatweel and normalize Alef variants (aligned with VipiCore/:core)."""
    stripped = _ARABIC_STRIP_RE.sub("", text)
    return (
        stripped.replace("\u0623", "\u0627")
        .replace("\u0625", "\u0627")
        .replace("\u0622", "\u0627")
        .replace("\u0671", "\u0627")
    )


def arabic_hamza_folded(text: str) -> str:
    """Secondary fallback normalizer folding Alef/Ya/Ta-Marbuta variants for Arabic."""
    return (
        strip_arabic_tashkeel(text)
        .replace("\u0649", "\u064a")
        .replace("\u0629", "\u0647")
    )


def strip_latin_diacritics(text: str) -> str:
    """Secondary fallback normalizer removing Latin combining marks."""
    decomposed = unicodedata.normalize("NFD", text)
    return unicodedata.normalize(
        "NFC", "".join(ch for ch in decomposed if unicodedata.category(ch) != "Mn")
    )


def _is_variation_selector(ch: str) -> bool:
    cp = ord(ch)
    return 0xFE00 <= cp <= 0xFE0F or 0xE0100 <= cp <= 0xE01EF


def _is_letter(ch: str) -> bool:
    return unicodedata.category(ch) in ("Lu", "Ll", "Lt", "Lm", "Lo")


def _is_cased_letter(ch: str) -> bool:
    return unicodedata.category(ch) in ("Lu", "Ll", "Lt")


def _is_word_start_char(ch: str) -> bool:
    return unicodedata.category(ch) in ("Lu", "Ll", "Lt", "Lm", "Lo", "Nd")


def _is_word_char(ch: str) -> bool:
    if _is_variation_selector(ch):
        return False
    cat = unicodedata.category(ch)
    return cat in ("Lu", "Ll", "Lt", "Lm", "Lo", "Nd", "Mn", "Mc")


def _is_apostrophe(ch: str) -> bool:
    return ch in ("'", "\u2019", "\u02bc", "\u2018", "\u02b9", "`")


def _is_hyphen(ch: str) -> bool:
    return ch in ("-", "\u2010", "\u2011")


def _fold_case(text: str, canon_lang: str) -> str:
    """Apply language-aware case folding matching Kotlin `:core` & Swift `VipiCore`."""
    if canon_lang in _TURKIC_LANGS:
        mapped = text.replace("\u0130", "i").replace("I", "\u0131")
        return _TURKIC_I_DOT_RE.sub("i", mapped.lower())
    lowered = text.lower()
    if canon_lang == "el":
        return lowered.replace("\u03f9", "\u03c3").replace("\u03f2", "\u03c3")
    return lowered


def _apply_greek_final_sigma(text: str) -> str:
    """Convert Greek `σ` (`U+03C3`) to final `ς` (`U+03C2`) at token/segment end."""
    if "\u03c3" not in text:
        return text
    chars = list(text)
    n = len(chars)
    for idx, ch in enumerate(chars):
        if ch != "\u03c3":
            continue
        p = idx - 1
        while p >= 0 and unicodedata.category(chars[p]) in ("Mn", "Mc"):
            p -= 1
        if p < 0 or not _is_cased_letter(chars[p]):
            continue
        q = idx + 1
        while q < n and unicodedata.category(chars[q]) in ("Mn", "Mc"):
            q += 1
        if q >= n or not _is_letter(chars[q]):
            chars[idx] = "\u03c2"
    return "".join(chars)


def _strip_cyrillic_combining_acute(text: str) -> str:
    """Strip combining acute accent `U+0301` immediately following a Cyrillic character."""
    if "\u0301" not in text:
        return text
    out: list[str] = []
    for ch in text:
        if ch == "\u0301" and out and 0x0400 <= ord(out[-1]) <= 0x052F:
            continue
        out.append(ch)
    return "".join(out)


def _strip_persian_urdu(text: str) -> str:
    """Strip Persian/Urdu diacritics & tatweel, fold Arabic ي/ك -> ی/ک, collapse ZWNJ."""
    stripped = _PERSIAN_URDU_STRIP_RE.sub("", text)
    folded = stripped.replace("\u064a", "\u06cc").replace("\u0643", "\u06a9")
    return _MULTI_ZWNJ_RE.sub("\u200c", folded)


def _trim_token_edges(text: str, canon_lang: str) -> str:
    """Strip leading/trailing joiners while preserving Indic virama + trailing ZWJ."""
    leading_strip = "'-"
    if canon_lang == "he":
        leading_strip += "\u05f3\u05f4"
    elif canon_lang in _PERSIAN_URDU_LANGS:
        leading_strip += "\u200c"
    elif canon_lang in _INDIC_JOINER_LANGS:
        leading_strip += "\u200c\u200d"

    s = text.lstrip(leading_strip)
    while s:
        last = s[-1]
        if last in ("'", "-"):
            s = s[:-1]
        elif canon_lang == "he" and last in _HEBREW_JOINERS:
            s = s[:-1]
        elif canon_lang in _PERSIAN_URDU_LANGS and last == "\u200c":
            s = s[:-1]
        elif canon_lang in _INDIC_JOINER_LANGS and last == "\u200c":
            s = s[:-1]
        elif canon_lang in _INDIC_JOINER_LANGS and last == "\u200d":
            if len(s) >= 2 and s[-2] in _INDIC_VIRAMAS:
                break
            s = s[:-1]
        else:
            break
    return s


def _normalize_single_token(token: str, canon_lang: str) -> str:
    nfkc = unicodedata.normalize("NFKC", token)
    folded = _fold_case(nfkc, canon_lang)

    keep_hebrew_joiners = canon_lang == "he"
    keep_zwnj = canon_lang in _PERSIAN_URDU_LANGS or canon_lang in _INDIC_JOINER_LANGS
    keep_zwj = canon_lang in _INDIC_JOINER_LANGS

    out: list[str] = []
    for ch in folded:
        if _is_apostrophe(ch):
            out.append("'")
        elif _is_hyphen(ch):
            out.append("-")
        elif keep_hebrew_joiners and ch in _HEBREW_JOINERS:
            out.append(ch)
        elif keep_zwnj and ch == "\u200c":
            out.append(ch)
        elif keep_zwj and ch == "\u200d":
            out.append(ch)
        elif _is_word_char(ch):
            out.append(ch)

    cleaned = "".join(out)
    if canon_lang == "ar":
        cleaned = strip_arabic_tashkeel(cleaned)
    elif canon_lang == "he":
        cleaned = _HEBREW_NIQQUD_RE.sub("", cleaned)
    elif canon_lang in _CYRILLIC_SLAVIC_LANGS:
        cleaned = _strip_cyrillic_combining_acute(cleaned)
    elif canon_lang in _PERSIAN_URDU_LANGS:
        cleaned = _strip_persian_urdu(cleaned)

    trimmed = _trim_token_edges(cleaned, canon_lang)
    nfc = unicodedata.normalize("NFC", trimmed)
    if canon_lang == "el":
        nfc = _apply_greek_final_sigma(nfc)
    return nfc


def normalize_term(text: str, lang: str) -> str:
    """Produce the canonical `.vpack` lookup key for `(lang, text)`.

    Aligned byte-for-byte with `PronunciationTextNormalizer.normalize` in Kotlin `:core`
    and Swift `VipiCore` (`qa/protocol/pronunciation-vectors-v1.json`).
    """
    canon_lang = canonical_lang_code(lang)
    tokens: list[str] = []
    n = len(text)
    i = 0
    while i < n:
        ch = text[i]
        if _is_word_start_char(ch):
            start = i
            i += 1
            while i < n:
                nxt = text[i]
                if _is_word_char(nxt):
                    i += 1
                elif (
                    (_is_apostrophe(nxt) or _is_hyphen(nxt))
                    and i + 1 < n
                    and _is_word_start_char(text[i + 1])
                ):
                    i += 1
                elif (
                    canon_lang == "he"
                    and nxt in _HEBREW_JOINERS
                    and i + 1 < n
                    and _is_word_start_char(text[i + 1])
                ):
                    i += 1
                elif canon_lang in _PERSIAN_URDU_LANGS and nxt == "\u200c":
                    j = i
                    while j < n and text[j] == "\u200c":
                        j += 1
                    if j < n and _is_word_start_char(text[j]):
                        i = j
                    else:
                        break
                elif canon_lang in _INDIC_JOINER_LANGS and nxt in ("\u200c", "\u200d"):
                    j = i
                    while j < n and text[j] in ("\u200c", "\u200d"):
                        j += 1
                    if j < n and _is_word_start_char(text[j]):
                        i = j
                    elif (
                        nxt == "\u200d" and i > start and text[i - 1] in _INDIC_VIRAMAS
                    ):
                        i += 1
                    else:
                        break
                else:
                    break
            norm_tok = _normalize_single_token(text[start:i], canon_lang)
            if norm_tok:
                tokens.append(norm_tok)
        else:
            i += 1
    return " ".join(tokens)


def lookup_candidates(text: str, lang: str) -> list[str]:
    """Return phonetically faithful lookup candidates (identical to Kotlin `:core` & Swift `VipiCore`).

    Never strips Latin diacritics, Swahili verbal prefixes, or Arabic `"ال"` / proclitics.
    """
    primary = normalize_term(text, lang)
    return [primary] if primary else []


def split_compound_fallback(token: str, lang: str) -> list[str]:
    """Safe sequential compound/elision fallback splitter (identical to `:core` & `VipiCore`)."""
    canon_lang = canonical_lang_code(lang)
    canonical = normalize_term(token, canon_lang)
    if not canonical or " " in canonical:
        return []
    if "-" in canonical:
        parts = [p for p in canonical.split("-") if p]
        return parts if len(parts) >= 2 else []
    elision_table = _ELISION_MAP.get(canon_lang)
    if not elision_table or "'" not in canonical:
        return []
    apos_idx = canonical.find("'")
    if apos_idx <= 0 or apos_idx + 1 >= len(canonical):
        return []
    rest = canonical[apos_idx + 1 :]
    if "'" in rest:
        return []
    prefix = canonical[: apos_idx + 1]
    if canon_lang == "fr" and prefix == "s'" and rest in ("il", "ils"):
        return ["si", rest]
    expanded = elision_table.get(prefix)
    return [expanded, rest] if expanded else []


def compute_key_hash64(lang: str, canonical_key: str) -> int:
    """Compute unsigned 64-bit big-endian hash `SHA-256(lang + ':' + key)[0..7]`."""
    canon_lang = canonical_lang_code(lang)
    payload = f"{canon_lang}:{canonical_key}".encode("utf-8")
    digest = hashlib.sha256(payload).digest()
    return int.from_bytes(digest[:8], byteorder="big", signed=False)


def bucket_count_for_catalog(
    num_terms: int,
    *,
    target_k: int = 100,
    min_buckets: int = 64,
    max_buckets: int = 65536,
) -> int:
    """Compute power-of-two bucket count `B` yielding `~target_k` terms per bucket.

    Matches `VpackBucketKey.recommendedBucketCount` in `:core` & `VipiCore`
    (`qa/protocol/pronunciation-vectors-v1.json`).
    """
    if target_k <= 0:
        raise ValueError("target_k must be positive")
    if min_buckets <= 0 or (min_buckets & (min_buckets - 1)) != 0:
        raise ValueError("min_buckets must be a positive power of two")
    if max_buckets < min_buckets or (max_buckets & (max_buckets - 1)) != 0:
        raise ValueError("max_buckets must be a power of two >= min_buckets")
    if num_terms <= 0:
        return min_buckets

    target = max(min_buckets, (num_terms + target_k // 2) // target_k)
    if target >= max_buckets:
        return max_buckets
    lo = min_buckets
    while lo * 2 <= target:
        lo *= 2
    hi = lo * 2
    return hi if (hi <= max_buckets and (hi - target) <= (target - lo)) else lo


def bucket_id_for_hash(key_hash64: int, num_buckets: int) -> int:
    """Route `key_hash64` into `[0, num_buckets)` using the top `b = log2(B)` bits."""
    if num_buckets <= 0 or (num_buckets & (num_buckets - 1)) != 0:
        raise ValueError(f"num_buckets must be a positive power of two: {num_buckets}")
    bits = num_buckets.bit_length() - 1
    if bits == 0:
        return 0
    return (key_hash64 >> (64 - bits)) & (num_buckets - 1)


def bucket_hex(bucket_id: int, num_buckets: int) -> str:
    """Format `bucket_id` as fixed-width lowercase hex string (e.g. `0a3`)."""
    if bucket_id < 0 or bucket_id >= num_buckets:
        raise ValueError(f"bucket_id {bucket_id} out of range for {num_buckets}")
    bits = max(1, num_buckets.bit_length() - 1)
    width = max(2, math.ceil(bits / 4))
    return f"{bucket_id:0{width}x}"
