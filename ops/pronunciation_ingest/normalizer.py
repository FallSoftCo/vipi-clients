"""Script-aware canonical normalizer, SHA-256 key hashing, and k~=100 bucket routing."""

from __future__ import annotations

import hashlib
import math
import re
import unicodedata

# Core 11 Vipi practice languages (aligned with PracticeLanguages.kt).
CORE_LANGUAGES: tuple[str, ...] = (
    "en",
    "es",
    "fr",
    "de",
    "it",
    "pt",
    "ja",
    "ko",
    "zh",
    "ar",
    "sw",
)

# 48 additional ML Kit languages supported by Vipi.
MLKIT_EXTRA_LANGUAGES: tuple[str, ...] = (
    "af",
    "be",
    "bg",
    "bn",
    "ca",
    "cs",
    "cy",
    "da",
    "el",
    "eo",
    "et",
    "fa",
    "fi",
    "ga",
    "gl",
    "gu",
    "he",
    "hi",
    "hr",
    "ht",
    "hu",
    "id",
    "is",
    "ka",
    "kn",
    "lt",
    "lv",
    "mk",
    "mr",
    "ms",
    "mt",
    "nl",
    "no",
    "pl",
    "ro",
    "ru",
    "sk",
    "sl",
    "sq",
    "sv",
    "ta",
    "te",
    "th",
    "tl",
    "tr",
    "uk",
    "ur",
    "vi",
)

# 6 Bergamot-only Android languages supported by Vipi.
BERGAMOT_ONLY_LANGUAGES: tuple[str, ...] = (
    "az",
    "bs",
    "eu",
    "ml",
    "sr",
    "ug",
)

# Canonical sorted tuple of all 65 supported Vipi languages (11 Core + 48 ML Kit + 6 Bergamot).
ALL_SUPPORTED_LANGUAGES: tuple[str, ...] = tuple(
    sorted((*CORE_LANGUAGES, *MLKIT_EXTRA_LANGUAGES, *BERGAMOT_ONLY_LANGUAGES))
)

# ISO-639-1 / ISO-639-2(B/T) / ISO-639-3 / macrolanguage & dialect codes -> Vipi canonical code.
ISO_TO_VIPI_LANG: dict[str, str] = {
    # 11 Core languages
    "en": "en",
    "eng": "en",
    "es": "es",
    "spa": "es",
    "fr": "fr",
    "fra": "fr",
    "fre": "fr",
    "de": "de",
    "deu": "de",
    "ger": "de",
    "it": "it",
    "ita": "it",
    "pt": "pt",
    "por": "pt",
    "ja": "ja",
    "jpn": "ja",
    "ko": "ko",
    "kor": "ko",
    "zh": "zh",
    "zho": "zh",
    "chi": "zh",
    "cmn": "zh",
    "yue": "zh",
    "wuu": "zh",
    "ar": "ar",
    "ara": "ar",
    "arb": "ar",
    "arz": "ar",
    "arq": "ar",
    "ary": "ar",
    "apc": "ar",
    "ars": "ar",
    "acm": "ar",
    "acw": "ar",
    "ajp": "ar",
    "sw": "sw",
    "swa": "sw",
    "swh": "sw",
    "swc": "sw",
    # 48 Additional ML Kit languages
    "af": "af",
    "afr": "af",
    "be": "be",
    "bel": "be",
    "bg": "bg",
    "bul": "bg",
    "bn": "bn",
    "ben": "bn",
    "ca": "ca",
    "cat": "ca",
    "cs": "cs",
    "ces": "cs",
    "cze": "cs",
    "cy": "cy",
    "cym": "cy",
    "wel": "cy",
    "da": "da",
    "dan": "da",
    "el": "el",
    "ell": "el",
    "gre": "el",
    "eo": "eo",
    "epo": "eo",
    "et": "et",
    "est": "et",
    "ekk": "et",
    "fa": "fa",
    "fas": "fa",
    "pes": "fa",
    "per": "fa",
    "prs": "fa",
    "fi": "fi",
    "fin": "fi",
    "ga": "ga",
    "gle": "ga",
    "gl": "gl",
    "glg": "gl",
    "gu": "gu",
    "guj": "gu",
    "he": "he",
    "heb": "he",
    "iw": "he",
    "hi": "hi",
    "hin": "hi",
    "hr": "hr",
    "hrv": "hr",
    "ht": "ht",
    "hat": "ht",
    "hu": "hu",
    "hun": "hu",
    "id": "id",
    "ind": "id",
    "in": "id",
    "is": "is",
    "isl": "is",
    "ice": "is",
    "ka": "ka",
    "kat": "ka",
    "geo": "ka",
    "kn": "kn",
    "kan": "kn",
    "lt": "lt",
    "lit": "lt",
    "lv": "lv",
    "lav": "lv",
    "lvs": "lv",
    "mk": "mk",
    "mkd": "mk",
    "mac": "mk",
    "mr": "mr",
    "mar": "mr",
    "ms": "ms",
    "msa": "ms",
    "zsm": "ms",
    "zlm": "ms",
    "may": "ms",
    "mt": "mt",
    "mlt": "mt",
    "nl": "nl",
    "nld": "nl",
    "dut": "nl",
    "no": "no",
    "nor": "no",
    "nob": "no",
    "nno": "no",
    "nb": "no",
    "nn": "no",
    "pl": "pl",
    "pol": "pl",
    "ro": "ro",
    "ron": "ro",
    "rum": "ro",
    "mo": "ro",
    "mol": "ro",
    "ru": "ru",
    "rus": "ru",
    "sk": "sk",
    "slk": "sk",
    "slo": "sk",
    "sl": "sl",
    "slv": "sl",
    "sq": "sq",
    "sqi": "sq",
    "alb": "sq",
    "als": "sq",
    "aln": "sq",
    "sv": "sv",
    "swe": "sv",
    "ta": "ta",
    "tam": "ta",
    "te": "te",
    "tel": "te",
    "th": "th",
    "tha": "th",
    "tl": "tl",
    "tgl": "tl",
    "fil": "tl",
    "tr": "tr",
    "tur": "tr",
    "uk": "uk",
    "ukr": "uk",
    "ur": "ur",
    "urd": "ur",
    "vi": "vi",
    "vie": "vi",
    # 6 Bergamot-only Android languages
    "az": "az",
    "aze": "az",
    "azj": "az",
    "azb": "az",
    "bs": "bs",
    "bos": "bs",
    "eu": "eu",
    "eus": "eu",
    "baq": "eu",
    "ml": "ml",
    "mal": "ml",
    "sr": "sr",
    "srp": "sr",
    "ug": "ug",
    "uig": "ug",
}

# ISO-639-3 dialect tags that imply a regional BCP-47 tag automatically.
ISO_IMPLIED_REGION: dict[str, str] = {
    "arz": "ar-EG",
    "arq": "ar-DZ",
    "ary": "ar-MA",
    "apc": "ar-LB",
    "cmn": "zh-CN",
    "swh": "sw-KE",
    "swc": "sw-CD",
}

# Arabic tashkeel (vowel diacritics), dagger alef, annotation signs, and tatweel.
_ARABIC_STRIP_RE = re.compile(r"[\u0610-\u061A\u0640\u064B-\u065F\u0670\u06D6-\u06ED]")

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
    """Map ISO-639-1, ISO-639-3, or BCP-47 language tag to Vipi canonical code."""
    cleaned = raw_code.strip().replace("_", "-").lower()
    if not cleaned:
        raise ValueError("Language code must not be empty")
    primary = cleaned.split("-", 1)[0]
    if primary in ISO_TO_VIPI_LANG:
        return ISO_TO_VIPI_LANG[primary]
    if 2 <= len(primary) <= 8 and primary.isalpha():
        return primary
    raise ValueError(f"Unsupported language code: {raw_code!r}")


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


def _normalize_single_token(token: str, canon_lang: str) -> str:
    nfkc = unicodedata.normalize("NFKC", token).lower()
    out: list[str] = []
    for ch in nfkc:
        if _is_apostrophe(ch):
            out.append("'")
        elif _is_hyphen(ch):
            out.append("-")
        elif _is_word_char(ch):
            out.append(ch)
    trimmed = "".join(out).strip("'-")
    if canon_lang == "ar":
        trimmed = strip_arabic_tashkeel(trimmed)
    return unicodedata.normalize("NFC", trimmed)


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
