#!/usr/bin/env python3
"""Reference VSL2 bidirectional direct-pair binary codec and zero-parse reader.

Designed for bit-for-bit parity with Kotlin `:core` (`Vsl2PairPackReader.kt`)
and Swift `VipiCore` (`Vsl2PairPackReader.swift`).

Binary layout (little-endian, zero implicit padding):
  - Header: 64 bytes (`<4sHH8s8sIIIIIII12s`)
  - Section AB (`lang_a -> lang_b`): sorted 32-byte records (`<QIHHIHHIHH`)
  - Section BA (`lang_b -> lang_a`): sorted 32-byte records (`<QIHHIHHIHH`)
  - Shared UTF-8 string pool: deduplicated across keys, targets, and glosses
  - `payload_crc32`: IEEE CRC32 over `data[64 : EOF]`
"""

from __future__ import annotations

from collections.abc import Sequence
from dataclasses import dataclass
import re
import struct
import zlib

from scripts.slang_normalizer import (
    FLAG_ACCENT_FOLD_SAFE,
    FLAG_IS_FOLDED_ALIAS,
    FLAG_POLARITY_EXCLAMATION,
    FLAG_POLARITY_QUESTION,
    REGISTER_MASK,
    REGISTER_SHIFT,
    NormalizedEnvelope,
    elongation_candidates,
    fnv1a_64,
    fnv1a_64_str,
    fold_accents,
    normalize_for_lookup,
)

VSL2_MAGIC = b"VSL2"
VSL2_VERSION = 2
VSL2_HEADER_SIZE = 64
VSL2_RECORD_SIZE = 32

VSL2_HEADER_STRUCT = struct.Struct("<4sHH8s8sIIIIIII12s")
VSL2_RECORD_STRUCT = struct.Struct("<QIHHIHHIHH")

assert VSL2_HEADER_STRUCT.size == VSL2_HEADER_SIZE
assert VSL2_RECORD_STRUCT.size == VSL2_RECORD_SIZE

# Pack-level flags (u16 in header)
PACK_FLAG_DIRECT_REFINED = 1 << 0
ALLOWED_PACK_FLAGS = PACK_FLAG_DIRECT_REFINED

# Entry-level flags (u16 in record)
FLAG_IS_CULTURAL_IDIOM = 1 << 3
FLAG_DIRECT_REFINED = 1 << 9

VSL2_REGISTER_NAME_TO_CODE: dict[str, int] = {
    "casual": 0,
    "slang": 1,
    "idiom": 2,
    "internet": 3,
    "polite": 4,
    "kinship": 5,
    "honorific": 6,
}
VSL2_REGISTER_CODE_TO_NAME: dict[int, str] = {
    v: k for k, v in VSL2_REGISTER_NAME_TO_CODE.items()
}

_LANG_CODE_RE = re.compile(r"^[a-z]{2,8}$")


def canonical_pair_langs(lang1: str, lang2: str) -> tuple[str, str]:
    """Return canonical sorted `(lang_a, lang_b)` with `lang_a < lang_b`."""
    a = lang1.strip().lower()
    b = lang2.strip().lower()
    if not _LANG_CODE_RE.match(a) or not _LANG_CODE_RE.match(b):
        raise ValueError(f"Invalid language code(s) for pair: {lang1!r}, {lang2!r}")
    if a == b:
        raise ValueError(f"Pair languages must be distinct: {a!r}")
    return (a, b) if a < b else (b, a)


def make_vsl2_entry_flags(
    *,
    accent_fold_safe: bool = False,
    polarity: str = "neutral",
    is_cultural_idiom: bool = False,
    register: str | int = "casual",
    is_folded_alias: bool = False,
    direct_refined: bool = False,
) -> int:
    """Pack VSL2 record `entry_flags` (u16)."""
    flags = 0
    if accent_fold_safe:
        flags |= FLAG_ACCENT_FOLD_SAFE
    if polarity == "question":
        flags |= FLAG_POLARITY_QUESTION
    elif polarity == "exclamation":
        flags |= FLAG_POLARITY_EXCLAMATION
    if is_cultural_idiom:
        flags |= FLAG_IS_CULTURAL_IDIOM
    reg_code = (
        VSL2_REGISTER_NAME_TO_CODE[register]
        if isinstance(register, str)
        else int(register)
    )
    if not (0 <= reg_code <= 15):
        raise ValueError(f"register code out of range: {reg_code}")
    flags |= (reg_code << REGISTER_SHIFT) & REGISTER_MASK
    if is_folded_alias:
        flags |= FLAG_IS_FOLDED_ALIAS
    if direct_refined:
        flags |= FLAG_DIRECT_REFINED
    return flags


@dataclass(frozen=True, slots=True)
class Vsl2EntryInput:
    """Unpacked entry input for writing one direction (`A -> B` or `B -> A`) of a VSL2 pack."""

    key: str
    target: str
    gloss: str = ""
    entry_flags: int = 0
    concept_id: int = 0


@dataclass(frozen=True, slots=True)
class Vsl2Record:
    """Decoded 32-byte record from a VSL2 binary direct-pair pack."""

    key_hash: int
    key: str
    entry_flags: int
    target: str
    gloss: str
    concept_id: int

    @property
    def is_accent_fold_safe(self) -> bool:
        return bool(self.entry_flags & FLAG_ACCENT_FOLD_SAFE)

    @property
    def is_folded_alias(self) -> bool:
        return bool(self.entry_flags & FLAG_IS_FOLDED_ALIAS)

    @property
    def is_cultural_idiom(self) -> bool:
        return bool(self.entry_flags & FLAG_IS_CULTURAL_IDIOM)

    @property
    def is_direct_refined(self) -> bool:
        return bool(self.entry_flags & FLAG_DIRECT_REFINED)

    @property
    def register(self) -> str:
        code = (self.entry_flags & REGISTER_MASK) >> REGISTER_SHIFT
        return VSL2_REGISTER_CODE_TO_NAME.get(code, "casual")


class _SharedStringPool:
    def __init__(self) -> None:
        self._buf = bytearray()
        self._offsets: dict[bytes, int] = {}

    def intern(self, text: str) -> tuple[int, int]:
        raw = text.encode("utf-8")
        if not raw:
            return 0, 0
        if len(raw) > 0xFFFF:
            raise ValueError(f"VSL2 string exceeds u16 length limit ({len(raw)} bytes)")
        existing = self._offsets.get(raw)
        if existing is not None:
            return existing, len(raw)
        off = len(self._buf)
        self._buf.extend(raw)
        self._offsets[raw] = off
        return off, len(raw)

    def to_bytes(self) -> bytes:
        return bytes(self._buf)


def _expand_vsl2_aliases(entries: Sequence[Vsl2EntryInput]) -> list[Vsl2EntryInput]:
    """Emit strictly collision-free accent-folded aliases ONLY for `FLAG_ACCENT_FOLD_SAFE` entries."""
    base_keys = {e.key for e in entries}
    candidate_aliases: dict[str, list[Vsl2EntryInput]] = {}

    for entry in entries:
        if not (entry.entry_flags & FLAG_ACCENT_FOLD_SAFE):
            continue
        folded = fold_accents(entry.key)
        if folded == entry.key or folded in base_keys:
            continue
        candidate_aliases.setdefault(folded, []).append(entry)

    expanded = list(entries)
    for folded_key, sources in sorted(candidate_aliases.items()):
        if len(sources) != 1:
            continue
        src = sources[0]
        expanded.append(
            Vsl2EntryInput(
                key=folded_key,
                target=src.target,
                gloss=src.gloss,
                entry_flags=src.entry_flags | FLAG_IS_FOLDED_ALIAS,
                concept_id=src.concept_id,
            )
        )
    return expanded


def encode_vsl2(
    lang_a: str,
    lang_b: str,
    ab_entries: Sequence[Vsl2EntryInput],
    ba_entries: Sequence[Vsl2EntryInput],
    *,
    flags: int = PACK_FLAG_DIRECT_REFINED,
) -> bytes:
    """Compile bidirectional `A -> B` and `B -> A` tables into canonical little-endian `VSL2` bytes."""
    a = lang_a.strip().lower()
    b = lang_b.strip().lower()
    if not _LANG_CODE_RE.match(a) or not _LANG_CODE_RE.match(b):
        raise ValueError(f"Invalid VSL2 language codes: {lang_a!r}, {lang_b!r}")
    if not (a < b):
        raise ValueError(
            f"VSL2 requires canonical sorted lang_a < lang_b, got {a!r} >= {b!r}"
        )
    if flags & ~ALLOWED_PACK_FLAGS:
        raise ValueError(f"Non-zero reserved VSL2 pack flags: 0x{flags:04x}")

    a_padded = a.encode("utf-8").ljust(8, b"\x00")
    b_padded = b.encode("utf-8").ljust(8, b"\x00")

    pool = _SharedStringPool()
    encoded_tables: list[bytes] = []
    counts: list[int] = []

    for section_label, entries in (("ab", ab_entries), ("ba", ba_entries)):
        expanded = _expand_vsl2_aliases(entries)
        keyed = [(fnv1a_64_str(e.key), e.key.encode("utf-8"), e) for e in expanded]
        keyed.sort(key=lambda item: (item[0], item[1]))
        for i in range(1, len(keyed)):
            if keyed[i - 1][1] == keyed[i][1]:
                raise ValueError(
                    f"Duplicate VSL2 key in {section_label}: {keyed[i][2].key!r}"
                )

        buf = bytearray()
        for key_hash, _key_raw, entry in keyed:
            if not (0 <= entry.concept_id <= 0xFFFF):
                raise ValueError(f"concept_id out of u16 range: {entry.concept_id}")
            k_off, k_len = pool.intern(entry.key)
            t_off, t_len = pool.intern(entry.target)
            g_off, g_len = pool.intern(entry.gloss)
            buf.extend(
                VSL2_RECORD_STRUCT.pack(
                    key_hash,
                    k_off,
                    k_len,
                    entry.entry_flags & 0xFFFF,
                    t_off,
                    t_len,
                    g_len,
                    g_off,
                    entry.concept_id & 0xFFFF,
                    0,
                )
            )
        encoded_tables.append(bytes(buf))
        counts.append(len(keyed))

    ab_off = VSL2_HEADER_SIZE
    ba_off = ab_off + len(encoded_tables[0])
    pool_off = ba_off + len(encoded_tables[1])
    pool_bytes = pool.to_bytes()

    payload = encoded_tables[0] + encoded_tables[1] + pool_bytes
    crc = zlib.crc32(payload) & 0xFFFFFFFF

    header = VSL2_HEADER_STRUCT.pack(
        VSL2_MAGIC,
        VSL2_VERSION,
        flags & 0xFFFF,
        a_padded,
        b_padded,
        ab_off,
        counts[0],
        ba_off,
        counts[1],
        pool_off,
        len(pool_bytes),
        crc,
        b"\x00" * 12,
    )
    return header + payload


class Vsl2PairPack:
    """Zero-parse reader supporting O(log N) binary-search lookups over a bidirectional `VSL2` buffer."""

    def __init__(self, data: bytes) -> None:
        if len(data) < VSL2_HEADER_SIZE:
            raise ValueError(f"VSL2 buffer too short: {len(data)} bytes")
        (
            magic,
            version,
            flags,
            lang_a_raw,
            lang_b_raw,
            ab_off,
            ab_cnt,
            ba_off,
            ba_cnt,
            pool_off,
            pool_bytes,
            payload_crc32,
            reserved,
        ) = VSL2_HEADER_STRUCT.unpack_from(data, 0)

        if magic != VSL2_MAGIC:
            raise ValueError(f"Invalid VSL2 magic: {magic!r}")
        if version != VSL2_VERSION:
            raise ValueError(f"Unsupported VSL2 version: {version}")
        if flags & ~ALLOWED_PACK_FLAGS:
            raise ValueError(f"Non-zero reserved VSL2 pack flags: 0x{flags:04x}")
        if reserved != b"\x00" * 12:
            raise ValueError("Non-zero reserved header bytes in VSL2")

        lang_a = lang_a_raw.rstrip(b"\x00").decode("utf-8")
        lang_b = lang_b_raw.rstrip(b"\x00").decode("utf-8")
        if not _LANG_CODE_RE.match(lang_a) or not _LANG_CODE_RE.match(lang_b):
            raise ValueError(
                f"Invalid VSL2 language codes in header: {lang_a!r}, {lang_b!r}"
            )
        if not (lang_a < lang_b):
            raise ValueError(
                f"Non-canonical VSL2 pair order in header: {lang_a!r} >= {lang_b!r}"
            )

        actual_crc = zlib.crc32(memoryview(data)[VSL2_HEADER_SIZE:]) & 0xFFFFFFFF
        if actual_crc != payload_crc32:
            raise ValueError(
                f"VSL2 payload CRC32 mismatch: expected 0x{payload_crc32:08x}, got 0x{actual_crc:08x}"
            )
        if (
            pool_off < VSL2_HEADER_SIZE
            or pool_off > len(data)
            or pool_off + pool_bytes != len(data)
        ):
            raise ValueError("VSL2 string pool bounds do not match file length")

        directions = ((ab_off, ab_cnt), (ba_off, ba_cnt))
        for off, cnt in directions:
            if off < VSL2_HEADER_SIZE or off + cnt * VSL2_RECORD_SIZE > pool_off:
                raise ValueError(
                    f"VSL2 direction table out of bounds: offset={off}, count={cnt}"
                )
        ab_end = ab_off + ab_cnt * VSL2_RECORD_SIZE
        ba_end = ba_off + ba_cnt * VSL2_RECORD_SIZE
        if ab_cnt > 0 and ba_cnt > 0 and not (ab_end <= ba_off or ba_end <= ab_off):
            raise ValueError(
                f"Overlapping VSL2 direction tables: ab=[{ab_off},{ab_end}), ba=[{ba_off},{ba_end})"
            )

        self._data = data
        self.flags = flags
        self.lang_a = lang_a
        self.lang_b = lang_b
        self._directions = directions
        self._pool_off = pool_off
        self._pool_bytes = pool_bytes
        self.payload_crc32 = payload_crc32

    @property
    def pair_id(self) -> str:
        return f"{self.lang_a}-{self.lang_b}"

    @property
    def ab_count(self) -> int:
        return self._directions[0][1]

    @property
    def ba_count(self) -> int:
        return self._directions[1][1]

    def direction_for(self, source_lang: str, target_lang: str) -> int | None:
        src = source_lang.strip().lower()
        dst = target_lang.strip().lower()
        if src == self.lang_a and dst == self.lang_b:
            return 0
        if src == self.lang_b and dst == self.lang_a:
            return 1
        return None

    def _read_str(self, off: int, length: int) -> str:
        if length == 0:
            return ""
        if off + length > self._pool_bytes:
            raise ValueError(f"VSL2 string out of bounds: off={off}, len={length}")
        start = self._pool_off + off
        return self._data[start : start + length].decode("utf-8")

    def _decode_record_at(self, direction: int, index: int) -> Vsl2Record:
        off, cnt = self._directions[direction]
        if not (0 <= index < cnt):
            raise IndexError(index)
        (
            k_hash,
            k_off,
            k_len,
            entry_flags,
            t_off,
            t_len,
            g_len,
            g_off,
            concept_id,
            rec_reserved,
        ) = VSL2_RECORD_STRUCT.unpack_from(self._data, off + index * VSL2_RECORD_SIZE)
        if rec_reserved != 0:
            raise ValueError(f"Non-zero reserved record bytes in VSL2 record {index}")
        return Vsl2Record(
            key_hash=k_hash,
            key=self._read_str(k_off, k_len),
            entry_flags=entry_flags,
            target=self._read_str(t_off, t_len),
            gloss=self._read_str(g_off, g_len),
            concept_id=concept_id,
        )

    def iter_direction(self, direction: int) -> list[Vsl2Record]:
        """Return all records for `direction` (`0` = A->B, `1` = B->A)."""
        return [
            self._decode_record_at(direction, i)
            for i in range(self._directions[direction][1])
        ]

    def lookup_exact(self, direction: int, key: str) -> Vsl2Record | None:
        """O(log N) binary search by `(FNV-1a u64, exact UTF-8 bytes)`."""
        sec_off, count = self._directions[direction]
        if count == 0:
            return None
        target_raw = key.encode("utf-8")
        target_hash = fnv1a_64(target_raw)

        lo = 0
        hi = count - 1
        while lo <= hi:
            mid = (lo + hi) >> 1
            rec_off = sec_off + mid * VSL2_RECORD_SIZE
            rec_hash, k_off, k_len = struct.unpack_from("<QIH", self._data, rec_off)
            if rec_hash < target_hash:
                lo = mid + 1
            elif rec_hash > target_hash:
                hi = mid - 1
            else:
                if k_off + k_len > self._pool_bytes:
                    return None
                start = self._pool_off + k_off
                rec_key = self._data[start : start + k_len]
                if rec_key < target_raw:
                    lo = mid + 1
                elif rec_key > target_raw:
                    hi = mid - 1
                else:
                    return self._decode_record_at(direction, mid)
        return None

    def lookup_with_stages(
        self, direction: int, env: NormalizedEnvelope
    ) -> Vsl2Record | None:
        """Stages 4-5 lookup: polarity-specific exact first, then neutral + elongation collapse."""
        if not env.core_norm:
            return None
        for cand in elongation_candidates(env.core_norm):
            if env.polarity == "question":
                rec = self.lookup_exact(direction, cand + "?")
                if rec is not None:
                    return rec
            elif env.polarity == "exclamation":
                rec = self.lookup_exact(direction, cand + "!")
                if rec is not None:
                    return rec
            rec = self.lookup_exact(direction, cand)
            if rec is not None:
                return rec
        return None

    def lookup_direct(
        self,
        text: str,
        *,
        source_lang: str,
        target_lang: str,
    ) -> tuple[Vsl2Record, NormalizedEnvelope] | None:
        """Normalize `text` using `source_lang` and look up a direct translation into `target_lang`."""
        direction = self.direction_for(source_lang, target_lang)
        if direction is None:
            return None
        env = normalize_for_lookup(text, source_lang)
        rec = self.lookup_with_stages(direction, env)
        return (rec, env) if rec is not None else None
