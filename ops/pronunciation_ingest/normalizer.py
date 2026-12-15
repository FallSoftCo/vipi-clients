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

# ISO-639-3 / legacy tags / Wikimedia codes -> Vipi canonical 2-letter code.
ISO_TO_VIPI_LANG: dict[str, str] = {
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
    "ar": "ar",
    "ara": "ar",
    "arb": "ar",
    "arz": "ar",
    "arq": "ar",
    "ary": "ar",
    "apc": "ar",
    "sw": "sw",
    "swa": "sw",
    "swh": "sw",
    "swc": "sw",
    # Extended languages supported by Vipi / ML Kit / Bergamot / FLEURS.
    "ru": "ru",
    "rus": "ru",
    "nl": "nl",
    "nld": "nl",
    "dut": "nl",
    "pl": "pl",
    "pol": "pl",
    "uk": "uk",
    "ukr": "uk",
    "el": "el",
    "ell": "el",
    "gre": "el",
    "tr": "tr",
    "tur": "tr",
    "vi": "vi",
    "vie": "vi",
    "hi": "hi",
    "hin": "hi",
    "sv": "sv",
    "swe": "sv",
    "fi": "fi",
    "fin": "fi",
    "hu": "hu",
    "hun": "hu",
    "cs": "cs",
    "ces": "cs",
    "cze": "cs",
    "ro": "ro",
    "ron": "ro",
    "rum": "ro",
    "da": "da",
    "dan": "da",
    "no": "no",
    "nor": "no",
    "nob": "no",
    "nno": "no",
    "ca": "ca",
    "cat": "ca",
    "bg": "bg",
    "bul": "bg",
    "fa": "fa",
    "fas": "fa",
    "per": "fa",
    "hr": "hr",
    "hrv": "hr",
    "sk": "sk",
    "slk": "sk",
    "sl": "sl",
    "slv": "sl",
    "eu": "eu",
    "eus": "eu",
    "baq": "eu",
    "az": "az",
    "aze": "az",
    "bs": "bs",
    "bos": "bs",
    "ml": "ml",
    "mal": "ml",
    "sr": "sr",
    "srp": "sr",
    "ug": "ug",
    "uig": "ug",
    "id": "id",
    "ind": "id",
    "th": "th",
    "tha": "th",
    "he": "he",
    "heb": "he",
    "bn": "bn",
    "ben": "bn",
    "ta": "ta",
    "tam": "ta",
    "te": "te",
    "tel": "te",
    "ur": "ur",
    "urd": "ur",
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

# Curly/modifier apostrophes normalized to ASCII straight apostrophe.
_APOSTROPHE_TRANS = str.maketrans(
    {
        "\u2018": "'",
        "\u2019": "'",
        "\u02bc": "'",
        "\u02b9": "'",
        "`": "'",
        "\u2010": "-",
        "\u2011": "-",
        "\u2013": "-",
        "\u2014": "-",
    }
)

_WHITESPACE_RE = re.compile(r"\s+")

# Edge punctuation stripped from leading/trailing boundaries of a term.
_EDGE_PUNCT_CHARS = " \t\r\n.,;:!?\"'()[]{}<>«»„“”¡¿。、？！「」『』（）【】—–-_/\\|·•…"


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


def _is_word_char(ch: str) -> bool:
    cat = unicodedata.category(ch)
    return cat in ("Lu", "Ll", "Lt", "Lm", "Lo", "Nd", "Mn", "Mc")


def _is_apostrophe(ch: str) -> bool:
    return ch in ("'", "\u2019", "\u02bc", "\u2018", "\u02b9", "`")


def _normalize_single_token(token: str, canon_lang: str) -> str:
    nfkc = unicodedata.normalize("NFKC", token).lower()
    out: list[str] = []
    for ch in nfkc:
        if _is_apostrophe(ch):
            out.append("'")
        elif ch == "-" or _is_word_char(ch):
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
        if _is_word_char(ch):
            start = i
            i += 1
            while i < n:
                nxt = text[i]
                if _is_word_char(nxt):
                    i += 1
                elif (
                    (_is_apostrophe(nxt) or nxt in ("-", "\u2010", "\u2011"))
                    and i + 1 < n
                    and _is_word_char(text[i + 1])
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
