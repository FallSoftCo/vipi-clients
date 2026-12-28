#!/usr/bin/env python3
"""Reference 6-stage deterministic normalizer, FNV-1a 64-bit hash, and VSL1 binary codec.

Designed for bit-for-bit parity with Kotlin `:core` and Swift `VipiCore`.
All binary structures are little-endian with zero implicit padding:
  - Header: 64 bytes (`<4sHH8sIIIIIIIII12s`)
  - Record: 36 bytes (`<QIHHIHHIIHH`)
  - String pool: deduplicated UTF-8 bytes immediately following Section 3
  - `payload_crc32`: IEEE CRC32 over bytes `[64 : EOF]`
"""

from __future__ import annotations

from collections.abc import Sequence
from dataclasses import dataclass
import re
import struct
import unicodedata
import zlib

VSL1_MAGIC = b"VSL1"
VSL1_VERSION = 1
VSL1_HEADER_SIZE = 64
VSL1_RECORD_SIZE = 36

HEADER_STRUCT = struct.Struct("<4sHH8sIIIIIIIII12s")
RECORD_STRUCT = struct.Struct("<QIHHIHHIIHH")

assert HEADER_STRUCT.size == VSL1_HEADER_SIZE
assert RECORD_STRUCT.size == VSL1_RECORD_SIZE

# FNV-1a 64-bit constants
FNV1A_64_OFFSET = 0xCBF29CE484222325
FNV1A_64_PRIME = 0x100000001B3
FNV1A_64_MASK = 0xFFFFFFFFFFFFFFFF

# Entry flag bits (u16)
FLAG_ACCENT_FOLD_SAFE = 1 << 0
FLAG_POLARITY_QUESTION = 1 << 1
FLAG_POLARITY_EXCLAMATION = 1 << 2
FLAG_CLAUSE_OPENER_ONLY = 1 << 3
REGISTER_SHIFT = 4
REGISTER_MASK = 0x000F << REGISTER_SHIFT
FLAG_IS_FOLDED_ALIAS = 1 << 8

REGISTER_NAME_TO_CODE: dict[str, int] = {
    "casual": 0,
    "slang": 1,
    "idiom": 2,
    "internet": 3,
    "polite": 4,
}
REGISTER_CODE_TO_NAME: dict[int, str] = {v: k for k, v in REGISTER_NAME_TO_CODE.items()}

# Stage 2 apostrophe / quote unification table
_QUOTE_TRANSLATION = str.maketrans(
    {
        "\u2019": "'",  # ’
        "\u2018": "'",  # ‘
        "\u201b": "'",  # ‛
        "\u02bc": "'",  # ʼ
        "\u201c": '"',  # “
        "\u201d": '"',  # ”
    }
)

# Stage 3 script folding translation table (Arabic alef/alef-maksura/tatweel, Greek final sigma)
_SCRIPT_FOLD_TRANSLATION = str.maketrans(
    {
        "\u0640": None,  # Arabic tatweel
        "\u0623": "\u0627",  # أ -> ا
        "\u0625": "\u0627",  # إ -> ا
        "\u0622": "\u0627",  # آ -> ا
        "\u0649": "\u064a",  # ى -> ي
        "\u03c2": "\u03c3",  # ς -> σ
    }
)

_WHITESPACE_RUN_RE = re.compile(r"\s+")

# Stage 1 leading laughter wrapper pattern (case-insensitive)
_LAUGHTER_TOKEN_RE = re.compile(
    r"^(?:"
    r"(?:ha){2,}h?|"
    r"(?:he){2,}h?|"
    r"lol|lmao|mdr|"
    r"(?:ja){2,}j?|"
    r"k{3,}|w{3,}|"
    r"\u314b{2,}|\u314e{2,}|"  # ㅋㅋ, ㅎㅎ
    r"5{3,}|"
    r"(?:\u0445\u0430){2,}\u0445?|"  # хаха
    r"\u05d7{3,}|"  # חחח
    r"\u0647{3,}"  # ههه
    r")[,.\s!\uff01]*",
    re.IGNORECASE,
)

# Stage 5 runs of >= 3 identical Unicode letters (never digits or punctuation)
_ELONGATION_RE = re.compile(r"([^\W\d_])\1{2,}", re.UNICODE)

# Token boundary regex for Section 2 shorthand rewriting
_TOKEN_SPAN_RE = re.compile(r"[^\s,.;:!?¿¡()\[\]{}\"'«»“”‘’—–…\u061f\uff1f\uff01]+")

_QUESTION_MARKS = frozenset("?؟？")
_EXCLAMATION_MARKS = frozenset("!！")
_TRAILING_PUNCT_CHARS = frozenset("?؟？!！.…")


def _is_emoji_base_codepoint(cp: int) -> bool:
    """Return True for codepoints that represent emoji / pictographic bases."""
    return (
        (0x1F300 <= cp <= 0x1FAFF)
        or (0x2600 <= cp <= 0x27BF)
        or (0x2300 <= cp <= 0x23FF)
        or (0x1F1E6 <= cp <= 0x1F1FF)
        or (0x2B00 <= cp <= 0x2BFF)
        or cp in (0x203C, 0x2049, 0x2122, 0x2139, 0x24C2, 0x2934, 0x2935, 0x3030, 0x303D, 0x3297, 0x3299)
    )


def _is_emoji_modifier_or_joiner(cp: int) -> bool:
    return (
        cp in (0x200D, 0xFE0E, 0xFE0F, 0x20E3)
        or (0x1F3FB <= cp <= 0x1F3FF)
        or (0xE0020 <= cp <= 0xE007F)
    )


def _peel_trailing_emoji(text: str) -> tuple[str, str]:
    """Peel trailing emoji/ZWJ clusters (plus any whitespace separating them from text)."""
    n = len(text)
    idx = n
    found_emoji = False

    while idx > 0:
        end_cluster = idx
        # Skip trailing variation selectors / skin tones / keycap / tag bytes
        j = idx
        while j > 0 and _is_emoji_modifier_or_joiner(ord(text[j - 1])):
            j -= 1
        if j == 0:
            break
        cp = ord(text[j - 1])
        is_keycap = j < idx and "\u20e3" in text[j:idx] and (text[j - 1] in "0123456789#*")
        if not (_is_emoji_base_codepoint(cp) or is_keycap):
            break
        j -= 1
        # Consume regional indicator partner if paired
        if 0x1F1E6 <= cp <= 0x1F1FF and j > 0 and 0x1F1E6 <= ord(text[j - 1]) <= 0x1F1FF:
            j -= 1
        # Walk backwards across ZWJ chains (e.g. 👨‍👩‍👧‍👦)
        while j > 0 and text[j - 1] == "\u200d":
            k = j - 1
            while k > 0 and _is_emoji_modifier_or_joiner(ord(text[k - 1])):
                k -= 1
            if k == 0 or not _is_emoji_base_codepoint(ord(text[k - 1])):
                break
            j = k - 1
        if j < end_cluster:
            found_emoji = True
            idx = j
        else:
            break

    if not found_emoji:
        return text, ""
    # Do not peel if the entire string is only emoji
    body = text[:idx]
    if not body.strip():
        return text, ""
    # Include whitespace immediately before the peeled emoji cluster so spacing round-trips cleanly
    ws_start = idx
    while ws_start > 0 and text[ws_start - 1].isspace():
        ws_start -= 1
    return text[:ws_start], text[ws_start:]


def _peel_punctuation_polarity(text: str) -> tuple[str, str, str, str]:
    """Peel outer inverted `¿`/`¡` and trailing punctuation, returning (leading, core, trailing, polarity)."""
    leading_punct = ""
    core = text
    inv_polarity = "neutral"

    while core and core[0] in ("¿", "¡"):
        ch = core[0]
        leading_punct += ch
        core = core[1:]
        if inv_polarity == "neutral":
            inv_polarity = "question" if ch == "¿" else "exclamation"

    trail_start = len(core)
    while trail_start > 0 and core[trail_start - 1] in _TRAILING_PUNCT_CHARS:
        trail_start -= 1
    trailing_punct = core[trail_start:]
    core = core[:trail_start]

    if any(ch in _QUESTION_MARKS for ch in trailing_punct):
        polarity = "question"
    elif any(ch in _EXCLAMATION_MARKS for ch in trailing_punct):
        polarity = "exclamation"
    elif "..." in trailing_punct or "…" in trailing_punct:
        polarity = "ellipsis"
    else:
        polarity = inv_polarity

    return leading_punct, core, trailing_punct, polarity


def _peel_leading_laughter(text: str) -> tuple[str, str]:
    """Peel one or more leading laughter wrappers if non-empty core text remains."""
    peeled = ""
    cur = text
    while True:
        match = _LAUGHTER_TOKEN_RE.match(cur)
        if not match:
            break
        end = match.end()
        remainder = cur[end:]
        # Only strip when a separator was present OR punctuation/whitespace stopped the token,
        # and NEVER strip the entire utterance to empty.
        if not remainder.strip():
            break
        matched_str = match.group(0)
        if not any(ch in ",.!\uff01" or ch.isspace() for ch in matched_str):
            break
        peeled += matched_str
        cur = remainder
    return peeled, cur


def _detect_capitalization(text: str) -> bool:
    """Return True if the first cased letter of `text` is uppercase (Latin/Cyrillic/Greek)."""
    for ch in text:
        if ch.isalpha():
            if not (ch.islower() or ch.isupper()):
                return False
            return ch.isupper()
    return False


def locale_lower(text: str, lang: str = "") -> str:
    """Locale-safe lowercase handling Turkish/Azerbaijani dotted/dotless I."""
    base_lang = lang.split("-", 1)[0].split("_", 1)[0].lower()
    if base_lang in ("tr", "az"):
        text = text.replace("İ", "i").replace("I", "ı")
    return text.lower()


def locale_upper_first(text: str, lang: str = "") -> str:
    """Capitalize the first cased letter of `text` (skipping leading `¿`/`¡`), honoring Turkish/Azerbaijani I rules."""
    if not text:
        return text
    idx = 0
    while idx < len(text) and text[idx] in ("¿", "¡"):
        idx += 1
    if idx >= len(text):
        return text
    first = text[idx]
    base_lang = lang.split("-", 1)[0].split("_", 1)[0].lower()
    if base_lang in ("tr", "az"):
        if first == "i":
            return text[:idx] + "İ" + text[idx + 1 :]
        if first == "ı":
            return text[:idx] + "I" + text[idx + 1 :]
    return text[:idx] + first.upper() + text[idx + 1 :]


def fold_script(text: str) -> str:
    """Stage 3 script folding: Arabic tashkeel/tatweel/alef, Greek final sigma, Hebrew niqqud."""
    out_chars: list[str] = []
    for ch in text.translate(_SCRIPT_FOLD_TRANSLATION):
        cp = ord(ch)
        if 0x064B <= cp <= 0x065F or cp == 0x0670:
            continue  # Arabic tashkeel
        if 0x0591 <= cp <= 0x05C7:
            continue  # Hebrew niqqud
        out_chars.append(ch)
    return _WHITESPACE_RUN_RE.sub(" ", "".join(out_chars)).strip()


def fold_accents(text: str) -> str:
    """Strip Unicode combining marks (`Mn`) via NFD decomposition and recompose with NFC."""
    decomposed = unicodedata.normalize("NFD", text)
    stripped = "".join(ch for ch in decomposed if unicodedata.category(ch) != "Mn")
    return unicodedata.normalize("NFC", stripped)


def elongation_candidates(text: str) -> list[str]:
    """Generate deterministic elongation candidates: [original, collapse->2, collapse->1]."""
    candidates = [text]
    if _ELONGATION_RE.search(text):
        two = _ELONGATION_RE.sub(lambda m: m.group(1) * 2, text)
        if two not in candidates:
            candidates.append(two)
        one = _ELONGATION_RE.sub(lambda m: m.group(1), text)
        if one not in candidates:
            candidates.append(one)
    return candidates


def fnv1a_64(data: bytes) -> int:
    """Compute FNV-1a 64-bit hash over raw UTF-8 bytes."""
    h = FNV1A_64_OFFSET
    for byte in data:
        h ^= byte
        h = (h * FNV1A_64_PRIME) & FNV1A_64_MASK
    return h


def fnv1a_64_str(text: str) -> int:
    """Compute FNV-1a 64-bit hash over exact UTF-8 encoding of `text`."""
    return fnv1a_64(text.encode("utf-8"))


def make_entry_flags(
    *,
    accent_fold_safe: bool = False,
    polarity: str = "neutral",
    clause_opener_only: bool = False,
    register: str | int = "casual",
    is_folded_alias: bool = False,
) -> int:
    """Pack VSL1 record `entry_flags` (u16)."""
    flags = 0
    if accent_fold_safe:
        flags |= FLAG_ACCENT_FOLD_SAFE
    if polarity == "question":
        flags |= FLAG_POLARITY_QUESTION
    elif polarity == "exclamation":
        flags |= FLAG_POLARITY_EXCLAMATION
    if clause_opener_only:
        flags |= FLAG_CLAUSE_OPENER_ONLY
    reg_code = REGISTER_NAME_TO_CODE[register] if isinstance(register, str) else int(register)
    if not (0 <= reg_code <= 15):
        raise ValueError(f"register code out of range: {reg_code}")
    flags |= (reg_code << REGISTER_SHIFT) & REGISTER_MASK
    if is_folded_alias:
        flags |= FLAG_IS_FOLDED_ALIAS
    return flags


@dataclass(frozen=True, slots=True)
class NormalizedEnvelope:
    """Output of Stages 1-3 of the 6-stage deterministic normalizer."""

    original: str
    leading_ws: str
    trailing_ws: str
    leading_laughter: str
    leading_punct: str
    core_raw: str
    core_norm: str
    trailing_punct: str
    trailing_emoji: str
    polarity: str
    was_capitalized: bool


def normalize_for_lookup(text: str, lang: str = "") -> NormalizedEnvelope:
    """Run Stages 1-3 of the deterministic normalizer."""
    n = len(text)
    l_end = 0
    while l_end < n and text[l_end].isspace():
        l_end += 1
    r_start = n
    while r_start > l_end and text[r_start - 1].isspace():
        r_start -= 1

    leading_ws = text[:l_end]
    trailing_ws = text[r_start:]
    body = text[l_end:r_start]

    body, trailing_emoji = _peel_trailing_emoji(body)
    leading_laughter, after_laughter = _peel_leading_laughter(body)
    leading_punct, core_raw, trailing_punct, polarity = _peel_punctuation_polarity(after_laughter)
    was_capitalized = _detect_capitalization(core_raw)

    # Stage 2: NFKC + apostrophe/quote unification + locale-safe lowercase
    stage2 = unicodedata.normalize("NFKC", core_raw).translate(_QUOTE_TRANSLATION)
    stage2 = locale_lower(stage2, lang)

    # Stage 3: script folding + internal whitespace collapse
    core_norm = fold_script(stage2)

    return NormalizedEnvelope(
        original=text,
        leading_ws=leading_ws,
        trailing_ws=trailing_ws,
        leading_laughter=leading_laughter,
        leading_punct=leading_punct,
        core_raw=core_raw,
        core_norm=core_norm,
        trailing_punct=trailing_punct,
        trailing_emoji=trailing_emoji,
        polarity=polarity,
        was_capitalized=was_capitalized,
    )


def reattach_envelope(
    env: NormalizedEnvelope,
    replacement: str,
    *,
    target_lang: str = "",
    keep_leading_punct: bool | None = None,
) -> str:
    """Stage 6: re-attach whitespace, laughter, casing, polarity punctuation, and emoji."""
    out = replacement
    if env.was_capitalized and out:
        out = locale_upper_first(out, target_lang)

    if keep_leading_punct is None:
        base_target = target_lang.split("-", 1)[0].split("_", 1)[0].lower()
        keep_leading_punct = base_target == "es"

    lead_p = env.leading_punct if (keep_leading_punct and not out.startswith(env.leading_punct)) else ""
    trail_p = env.trailing_punct
    if trail_p and out.endswith(trail_p):
        trail_p = ""
    elif len(trail_p) == 1 and out and out[-1] in _QUESTION_MARKS and trail_p in _QUESTION_MARKS:
        trail_p = ""
    elif len(trail_p) == 1 and out and out[-1] in _EXCLAMATION_MARKS and trail_p in _EXCLAMATION_MARKS:
        trail_p = ""

    return (
        f"{env.leading_ws}{env.leading_laughter}{lead_p}{out}"
        f"{trail_p}{env.trailing_emoji}{env.trailing_ws}"
    )


@dataclass(frozen=True, slots=True)
class Vsl1EntryInput:
    """Unpacked entry input for writing a VSL1 section."""

    key: str
    primary: str
    canon: str = ""
    gloss: str = ""
    entry_flags: int = 0


@dataclass(frozen=True, slots=True)
class Vsl1Record:
    """Decoded record read from a VSL1 binary pack."""

    key_hash: int
    key: str
    entry_flags: int
    primary: str
    canon: str
    gloss: str

    @property
    def is_accent_fold_safe(self) -> bool:
        return bool(self.entry_flags & FLAG_ACCENT_FOLD_SAFE)

    @property
    def is_folded_alias(self) -> bool:
        return bool(self.entry_flags & FLAG_IS_FOLDED_ALIAS)

    @property
    def is_clause_opener_only(self) -> bool:
        return bool(self.entry_flags & FLAG_CLAUSE_OPENER_ONLY)

    @property
    def register(self) -> str:
        code = (self.entry_flags & REGISTER_MASK) >> REGISTER_SHIFT
        return REGISTER_CODE_TO_NAME.get(code, "casual")


class _StringPoolBuilder:
    def __init__(self) -> None:
        self._buf = bytearray()
        self._offsets: dict[bytes, int] = {}

    def intern(self, text: str) -> tuple[int, int]:
        raw = text.encode("utf-8")
        if not raw:
            return 0, 0
        if len(raw) > 0xFFFF:
            raise ValueError(f"VSL1 string exceeds u16 length limit ({len(raw)} bytes)")
        existing = self._offsets.get(raw)
        if existing is not None:
            return existing, len(raw)
        off = len(self._buf)
        self._buf.extend(raw)
        self._offsets[raw] = off
        return off, len(raw)

    def to_bytes(self) -> bytes:
        return bytes(self._buf)


def _expand_section_aliases(entries: Sequence[Vsl1EntryInput]) -> list[Vsl1EntryInput]:
    """Emit collision-free accent-folded alias records for `ACCENT_FOLD_SAFE` entries."""
    base_keys = {e.key for e in entries}
    candidate_aliases: dict[str, list[Vsl1EntryInput]] = {}

    for entry in entries:
        if not (entry.entry_flags & FLAG_ACCENT_FOLD_SAFE):
            continue
        folded = fold_accents(entry.key)
        if folded == entry.key or folded in base_keys:
            continue
        candidate_aliases.setdefault(folded, []).append(entry)

    expanded = list(entries)
    for folded_key, sources in sorted(candidate_aliases.items()):
        # Skip if two distinct base keys fold to the same unaccented form (collision safety!)
        if len(sources) != 1:
            continue
        src = sources[0]
        expanded.append(
            Vsl1EntryInput(
                key=folded_key,
                primary=src.primary,
                canon=src.canon,
                gloss=src.gloss,
                entry_flags=src.entry_flags | FLAG_IS_FOLDED_ALIAS,
            )
        )
    return expanded


def encode_vsl1(
    lang: str,
    sec1: Sequence[Vsl1EntryInput],
    sec2: Sequence[Vsl1EntryInput],
    sec3: Sequence[Vsl1EntryInput],
    *,
    flags: int = 0,
) -> bytes:
    """Compile three entry sections into a canonical little-endian VSL1 binary buffer."""
    lang_bytes = lang.encode("utf-8")
    if len(lang_bytes) > 8:
        raise ValueError(f"lang_code exceeds 8 UTF-8 bytes: {lang!r}")
    lang_padded = lang_bytes.ljust(8, b"\x00")

    pool = _StringPoolBuilder()
    encoded_sections: list[bytes] = []
    counts: list[int] = []

    for section in (sec1, sec2, sec3):
        expanded = _expand_section_aliases(section)
        keyed = [(fnv1a_64_str(e.key), e.key.encode("utf-8"), e) for e in expanded]
        keyed.sort(key=lambda item: (item[0], item[1]))
        for i in range(1, len(keyed)):
            if keyed[i - 1][1] == keyed[i][1]:
                raise ValueError(f"Duplicate VSL1 key in section: {keyed[i][2].key!r}")

        buf = bytearray()
        for key_hash, key_raw, entry in keyed:
            k_off, k_len = pool.intern(entry.key)
            p_off, p_len = pool.intern(entry.primary)
            c_off, c_len = pool.intern(entry.canon)
            g_off, g_len = pool.intern(entry.gloss)
            buf.extend(
                RECORD_STRUCT.pack(
                    key_hash,
                    k_off,
                    k_len,
                    entry.entry_flags & 0xFFFF,
                    p_off,
                    p_len,
                    c_len,
                    c_off,
                    g_off,
                    g_len,
                    0,
                )
            )
        encoded_sections.append(bytes(buf))
        counts.append(len(keyed))

    sec1_off = VSL1_HEADER_SIZE
    sec2_off = sec1_off + len(encoded_sections[0])
    sec3_off = sec2_off + len(encoded_sections[1])
    pool_off = sec3_off + len(encoded_sections[2])
    pool_bytes = pool.to_bytes()

    payload = b"".join(encoded_sections) + pool_bytes
    crc = zlib.crc32(payload) & 0xFFFFFFFF

    header = HEADER_STRUCT.pack(
        VSL1_MAGIC,
        VSL1_VERSION,
        flags & 0xFFFF,
        lang_padded,
        sec1_off,
        counts[0],
        sec2_off,
        counts[1],
        sec3_off,
        counts[2],
        pool_off,
        len(pool_bytes),
        crc,
        b"\x00" * 12,
    )
    return header + payload


def _is_url_or_email_boundary(text: str, start: int, end: int) -> bool:
    """Return True if token span `text[start:end]` sits inside a URL, hostname, path, or email."""
    if start >= 2 and text[start - 1] in "./@_-" and not text[start - 2].isspace():
        return True
    if end + 1 < len(text) and text[end] == "." and not text[end + 1].isspace():
        return True
    if text[end : end + 3] == "://":
        return True
    if end + 1 < len(text) and text[end] in "@/" and not text[end + 1].isspace():
        return True
    return False


class Vsl1Pack:
    """Zero-parse reader supporting O(log N) binary-search lookups over a VSL1 buffer."""

    def __init__(self, data: bytes) -> None:
        if len(data) < VSL1_HEADER_SIZE:
            raise ValueError(f"VSL1 buffer too short: {len(data)} bytes")
        (
            magic,
            version,
            flags,
            lang_raw,
            sec1_off,
            sec1_cnt,
            sec2_off,
            sec2_cnt,
            sec3_off,
            sec3_cnt,
            pool_off,
            pool_bytes,
            payload_crc32,
            reserved,
        ) = HEADER_STRUCT.unpack_from(data, 0)

        if magic != VSL1_MAGIC:
            raise ValueError(f"Invalid VSL1 magic: {magic!r}")
        if version != VSL1_VERSION:
            raise ValueError(f"Unsupported VSL1 version: {version}")
        if reserved != b"\x00" * 12:
            raise ValueError("Non-zero reserved header bytes in VSL1")

        actual_crc = zlib.crc32(memoryview(data)[VSL1_HEADER_SIZE:]) & 0xFFFFFFFF
        if actual_crc != payload_crc32:
            raise ValueError(
                f"VSL1 payload CRC32 mismatch: expected 0x{payload_crc32:08x}, got 0x{actual_crc:08x}"
            )
        if pool_off + pool_bytes != len(data):
            raise ValueError("VSL1 string pool bounds do not match file length")

        sections = ((sec1_off, sec1_cnt), (sec2_off, sec2_cnt), (sec3_off, sec3_cnt))
        for off, cnt in sections:
            if off < VSL1_HEADER_SIZE or off + cnt * VSL1_RECORD_SIZE > pool_off:
                raise ValueError(f"VSL1 section out of bounds: offset={off}, count={cnt}")

        self._data = data
        self.flags = flags
        self.lang = lang_raw.rstrip(b"\x00").decode("utf-8")
        self._sections = sections
        self._pool_off = pool_off
        self._pool_bytes = pool_bytes
        self.payload_crc32 = payload_crc32

    @property
    def sec1_count(self) -> int:
        return self._sections[0][1]

    @property
    def sec2_count(self) -> int:
        return self._sections[1][1]

    @property
    def sec3_count(self) -> int:
        return self._sections[2][1]

    def _read_str(self, off: int, length: int) -> str:
        if length == 0:
            return ""
        if off + length > self._pool_bytes:
            raise ValueError(f"VSL1 string out of bounds: off={off}, len={length}")
        start = self._pool_off + off
        return self._data[start : start + length].decode("utf-8")

    def _decode_record_at(self, sec_idx: int, index: int) -> Vsl1Record:
        off, cnt = self._sections[sec_idx]
        if not (0 <= index < cnt):
            raise IndexError(index)
        (
            k_hash,
            k_off,
            k_len,
            entry_flags,
            p_off,
            p_len,
            c_len,
            c_off,
            g_off,
            g_len,
            _reserved,
        ) = RECORD_STRUCT.unpack_from(self._data, off + index * VSL1_RECORD_SIZE)
        return Vsl1Record(
            key_hash=k_hash,
            key=self._read_str(k_off, k_len),
            entry_flags=entry_flags,
            primary=self._read_str(p_off, p_len),
            canon=self._read_str(c_off, c_len),
            gloss=self._read_str(g_off, g_len),
        )

    def iter_section(self, section: int) -> list[Vsl1Record]:
        """Return all records in section 1, 2, or 3 (1-indexed)."""
        sec_idx = section - 1
        return [self._decode_record_at(sec_idx, i) for i in range(self._sections[sec_idx][1])]

    def lookup_exact(self, section: int, key: str) -> Vsl1Record | None:
        """O(log N) binary search by `(FNV-1a u64, exact UTF-8 bytes)`."""
        sec_idx = section - 1
        sec_off, count = self._sections[sec_idx]
        if count == 0:
            return None
        target_raw = key.encode("utf-8")
        target_hash = fnv1a_64(target_raw)

        lo = 0
        hi = count - 1
        while lo <= hi:
            mid = (lo + hi) >> 1
            rec_off = sec_off + mid * VSL1_RECORD_SIZE
            rec_hash, k_off, k_len = struct.unpack_from("<QIH", self._data, rec_off)
            if rec_hash < target_hash:
                lo = mid + 1
            elif rec_hash > target_hash:
                hi = mid - 1
            else:
                start = self._pool_off + k_off
                rec_key = self._data[start : start + k_len]
                if rec_key < target_raw:
                    lo = mid + 1
                elif rec_key > target_raw:
                    hi = mid - 1
                else:
                    return self._decode_record_at(sec_idx, mid)
        return None

    def lookup_with_stages(self, section: int, env: NormalizedEnvelope) -> Vsl1Record | None:
        """Stages 4-5 lookup: polarity-specific exact first, then neutral + elongation collapse."""
        if not env.core_norm:
            return None
        candidates = elongation_candidates(env.core_norm)
        for cand in candidates:
            if env.polarity == "question":
                rec = self.lookup_exact(section, cand + "?")
                if rec is not None:
                    return rec
            elif env.polarity == "exclamation":
                rec = self.lookup_exact(section, cand + "!")
                if rec is not None:
                    return rec
            rec = self.lookup_exact(section, cand)
            if rec is not None:
                return rec
        return None

    def lookup_utterance(self, text: str, *, section: int = 1, lang: str | None = None) -> tuple[Vsl1Record, NormalizedEnvelope] | None:
        """Normalize `text` and look up a whole-utterance match in `section` (default 1)."""
        env = normalize_for_lookup(text, lang if lang is not None else self.lang)
        rec = self.lookup_with_stages(section, env)
        return (rec, env) if rec is not None else None

    def apply_shorthand_rewrites(self, text: str, *, lang: str | None = None) -> tuple[str, list[Vsl1Record]]:
        """Apply Section 2 unambiguous shorthand & clause-opener rewrites pre-NMT.

        Preserves laughter wrappers as regular tokens so shorthand entries like `mdr`
        can still be canonicalized when requested.
        """
        if self.sec2_count == 0:
            return text, []
        src_lang = lang if lang is not None else self.lang
        n = len(text)
        l_end = 0
        while l_end < n and text[l_end].isspace():
            l_end += 1
        r_start = n
        while r_start > l_end and text[r_start - 1].isspace():
            r_start -= 1
        body, trailing_emoji = _peel_trailing_emoji(text[l_end:r_start])
        leading_punct, core, trailing_punct, polarity = _peel_punctuation_polarity(body)
        if not core:
            return text, []
        env = NormalizedEnvelope(
            original=text,
            leading_ws=text[:l_end],
            trailing_ws=text[r_start:],
            leading_laughter="",
            leading_punct=leading_punct,
            core_raw=core,
            core_norm="",
            trailing_punct=trailing_punct,
            trailing_emoji=trailing_emoji,
            polarity=polarity,
            was_capitalized=_detect_capitalization(core),
        )

        matched: list[Vsl1Record] = []
        prefix_out = ""

        # Check multi-word / clause-opener prefixes first (longest match up to 6 tokens).
        spans = list(_TOKEN_SPAN_RE.finditer(core))
        if not spans:
            return text, []

        start_idx = 0
        for tok_count in range(min(6, len(spans)), 1, -1):
            end_pos = spans[tok_count - 1].end()
            cand_raw = core[:end_pos]
            cand_norm = fold_script(locale_lower(unicodedata.normalize("NFKC", cand_raw).translate(_QUOTE_TRANSLATION), src_lang))
            rec = self.lookup_exact(2, cand_norm)
            if rec is not None and not _is_url_or_email_boundary(core, 0, end_pos):
                prefix_out = rec.canon or rec.primary
                matched.append(rec)
                start_idx = tok_count
                core_rest_start = end_pos
                break
        else:
            core_rest_start = 0

        # Rewrite standalone unambiguous tokens in the remaining text.
        out_parts: list[str] = [prefix_out] if prefix_out else []
        cursor = core_rest_start
        for idx in range(start_idx, len(spans)):
            sp = spans[idx]
            out_parts.append(core[cursor : sp.start()])
            tok_raw = sp.group(0)
            tok_norm = fold_script(locale_lower(unicodedata.normalize("NFKC", tok_raw).translate(_QUOTE_TRANSLATION), src_lang))
            rec = self.lookup_exact(2, tok_norm)
            if (
                rec is not None
                and (not rec.is_clause_opener_only or idx == 0)
                and not _is_url_or_email_boundary(core, sp.start(), sp.end())
            ):
                out_parts.append(rec.canon or rec.primary)
                matched.append(rec)
            else:
                out_parts.append(tok_raw)
            cursor = sp.end()
        out_parts.append(core[cursor:])

        if not matched:
            return text, []

        rewritten = "".join(out_parts)
        final = reattach_envelope(env, rewritten, target_lang=src_lang, keep_leading_punct=True)
        return final, matched
