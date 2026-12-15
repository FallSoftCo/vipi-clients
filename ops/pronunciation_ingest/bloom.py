"""Deterministic SHA-256 double-hashing Bloom filter (`VBF1` binary container).

Aligned byte-for-byte with `VpackBloomFilter` in Kotlin `:core` & Swift `VipiCore`
(`qa/protocol/pronunciation-vectors-v1.json`):

Binary header (`16 B`, little-endian):
    [0..3]   magic[4] = "VBF1"
    [4]      version: u8 = 1
    [5]      hash_count: u8 (1..16)
    [6..7]   reserved: u16 = 0
    [8..11]  bit_count: u32 (64..64_000_000)
    [12..15] crc32c: u32 (Castagnoli CRC32C over `header[0:12] + bit_array`)
    [16..]   bit_array (`(bit_count + 7) // 8` bytes, LSB-first within each byte)

Hashing uses Kirsch-Mitzenmacher double hashing over `SHA-256(lang + ":" + key)`:
    h1 = uint64_be(digest[0:8])
    h2 = uint64_be(digest[8:16]) | 1
    pos_j = ((h1 + j * h2) & 0xFFFFFFFFFFFFFFFF) % bit_count   for j in 0..hash_count-1
"""

from __future__ import annotations

import hashlib
import math
import struct
from pathlib import Path

from ops.pronunciation_ingest.normalizer import canonical_lang_code, normalize_term

BLOOM_MAGIC = b"VBF1"
BLOOM_VERSION = 1
BLOOM_HEADER_STRUCT = struct.Struct("<4sBBHII")
MIN_BIT_COUNT = 64
MAX_BIT_COUNT = 64_000_000
MAX_HASH_COUNT = 16
UINT64_MASK = 0xFFFFFFFFFFFFFFFF

assert BLOOM_HEADER_STRUCT.size == 16


def _make_crc32c_table() -> tuple[int, ...]:
    poly = 0x82F63B78
    table: list[int] = []
    for i in range(256):
        crc = i
        for _ in range(8):
            if crc & 1:
                crc = (crc >> 1) ^ poly
            else:
                crc >>= 1
        table.append(crc)
    return tuple(table)


_CRC32C_TABLE = _make_crc32c_table()


def crc32c_update(crc_init: int, data: bytes | memoryview) -> int:
    """Update an in-progress Castagnoli CRC-32C state (unfinalized)."""
    crc = crc_init & 0xFFFFFFFF
    table = _CRC32C_TABLE
    for b in data:
        crc = table[(crc ^ b) & 0xFF] ^ (crc >> 8)
    return crc


def crc32c(data: bytes | memoryview) -> int:
    """Compute Castagnoli CRC-32C (`crc32c(b'123456789') == 0xE3069283`)."""
    return crc32c_update(0xFFFFFFFF, data) ^ 0xFFFFFFFF


def _bloom_hashes(lang: str, canonical_key: str) -> tuple[int, int]:
    digest = hashlib.sha256(f"{lang}:{canonical_key}".encode("utf-8")).digest()
    h1 = int.from_bytes(digest[0:8], "big", signed=False)
    h2 = int.from_bytes(digest[8:16], "big", signed=False) | 1
    return h1, h2


def bloom_bit_position(h1: int, h2: int, j: int, bit_count: int) -> int:
    """Compute unsigned 64-bit wrapped double-hash bit position matching Kotlin/Swift."""
    return ((h1 + j * h2) & UINT64_MASK) % bit_count


class LanguageBloomFilter:
    """Canonical `VBF1` Bloom filter with binary serialization & CRC32C verification."""

    def __init__(
        self,
        *,
        bit_count: int,
        hash_count: int,
        bits: bytearray | None = None,
        lang: str | None = None,
        item_count: int = 0,
        num_buckets: int = 64,
    ) -> None:
        if not (MIN_BIT_COUNT <= bit_count <= MAX_BIT_COUNT):
            raise ValueError(f"bit_count out of range: {bit_count}")
        if not (1 <= hash_count <= MAX_HASH_COUNT):
            raise ValueError(
                f"hash_count must be in [1, {MAX_HASH_COUNT}]: {hash_count}"
            )
        self.bit_count = bit_count
        self.hash_count = hash_count
        self.lang = canonical_lang_code(lang) if lang else None
        self.item_count = item_count
        self.num_buckets = num_buckets
        expected_bytes = (bit_count + 7) // 8
        if bits is None:
            self._bits = bytearray(expected_bytes)
        else:
            if len(bits) != expected_bytes:
                raise ValueError(
                    f"Expected {expected_bytes} bitset bytes, got {len(bits)}"
                )
            self._bits = bytearray(bits)

    @classmethod
    def build_exact(
        cls,
        lang: str,
        canonical_keys: list[str],
        *,
        bit_count: int,
        hash_count: int,
        num_buckets: int = 64,
    ) -> LanguageBloomFilter:
        """Build a `VBF1` Bloom filter with explicit `(bit_count, hash_count)`."""
        canon_lang = canonical_lang_code(lang)
        unique_keys = list(dict.fromkeys(k for k in canonical_keys if k))
        bf = cls(
            bit_count=bit_count,
            hash_count=hash_count,
            lang=canon_lang,
            item_count=len(unique_keys),
            num_buckets=num_buckets,
        )
        for key in unique_keys:
            bf.add_canonical(key, lang=canon_lang)
        return bf

    @classmethod
    def build(
        cls,
        lang: str,
        canonical_keys: list[str],
        *,
        target_fpr: float = 0.008,
        num_buckets: int = 64,
    ) -> LanguageBloomFilter:
        """Build an optimally sized `VBF1` Bloom filter for `canonical_keys`."""
        canon_lang = canonical_lang_code(lang)
        unique_keys = list(dict.fromkeys(k for k in canonical_keys if k))
        n = len(unique_keys)
        if not (1e-6 < target_fpr < 0.5):
            raise ValueError(f"target_fpr must be in (1e-6, 0.5): {target_fpr}")

        effective_n = max(1, n)
        ln2 = math.log(2.0)
        raw_bits = math.ceil(-effective_n * math.log(target_fpr) / (ln2 * ln2))
        bit_count = max(MIN_BIT_COUNT, ((raw_bits + 7) // 8) * 8)
        hash_count = max(1, min(MAX_HASH_COUNT, round((bit_count / effective_n) * ln2)))
        return cls.build_exact(
            canon_lang,
            unique_keys,
            bit_count=bit_count,
            hash_count=hash_count,
            num_buckets=num_buckets,
        )

    def _resolve_lang(self, lang: str | None) -> str:
        chosen = lang or self.lang
        if not chosen:
            raise ValueError("Language must be specified for Bloom lookup/insert")
        return canonical_lang_code(chosen)

    def add_canonical(self, canonical_key: str, *, lang: str | None = None) -> None:
        canon_lang = self._resolve_lang(lang)
        h1, h2 = _bloom_hashes(canon_lang, canonical_key)
        m = self.bit_count
        bits = self._bits
        for j in range(self.hash_count):
            pos = ((h1 + j * h2) & UINT64_MASK) % m
            bits[pos >> 3] |= 1 << (pos & 7)

    def might_contain_canonical(
        self, canonical_key: str, *, lang: str | None = None
    ) -> bool:
        """Return False if definitely absent; True if possibly present."""
        canon_lang = self._resolve_lang(lang)
        h1, h2 = _bloom_hashes(canon_lang, canonical_key)
        m = self.bit_count
        bits = self._bits
        for j in range(self.hash_count):
            pos = ((h1 + j * h2) & UINT64_MASK) % m
            if not (bits[pos >> 3] & (1 << (pos & 7))):
                return False
        return True

    def might_contain(self, raw_term: str, *, lang: str | None = None) -> bool:
        """Normalize `raw_term` and test Bloom membership."""
        canon_lang = self._resolve_lang(lang)
        key = normalize_term(raw_term, canon_lang)
        if not key:
            return False
        return self.might_contain_canonical(key, lang=canon_lang)

    def to_bytes(self) -> bytes:
        prefix = struct.pack(
            "<4sBBHI",
            BLOOM_MAGIC,
            BLOOM_VERSION,
            self.hash_count,
            0,
            self.bit_count,
        )
        crc = crc32c_update(0xFFFFFFFF, prefix)
        crc = crc32c_update(crc, self._bits) ^ 0xFFFFFFFF
        return prefix + struct.pack("<I", crc) + bytes(self._bits)

    def write(self, path: Path) -> Path:
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_bytes(self.to_bytes())
        return path

    @classmethod
    def from_bytes(cls, data: bytes, *, lang: str | None = None) -> LanguageBloomFilter:
        if len(data) < BLOOM_HEADER_STRUCT.size:
            raise ValueError("Bloom filter truncated (< 16 bytes)")
        magic, version, hash_count, reserved, bit_count, stored_crc = (
            BLOOM_HEADER_STRUCT.unpack_from(data, 0)
        )
        if magic != BLOOM_MAGIC:
            raise ValueError(f"Invalid VBF1 magic: {magic!r}")
        if version != BLOOM_VERSION:
            raise ValueError(f"Unsupported Bloom version: {version}")
        if not (1 <= hash_count <= MAX_HASH_COUNT) or reserved != 0:
            raise ValueError(
                f"Invalid Bloom header parameters: hash_count={hash_count} reserved={reserved}"
            )
        if not (MIN_BIT_COUNT <= bit_count <= MAX_BIT_COUNT):
            raise ValueError(f"Bloom bit_count out of range: {bit_count}")

        expected_len = BLOOM_HEADER_STRUCT.size + ((bit_count + 7) // 8)
        if len(data) != expected_len:
            raise ValueError(
                f"Bloom size mismatch: got {len(data)}, expected {expected_len}"
            )

        mv = memoryview(data)
        crc = crc32c_update(0xFFFFFFFF, mv[:12])
        actual_crc = crc32c_update(crc, mv[BLOOM_HEADER_STRUCT.size :]) ^ 0xFFFFFFFF
        if stored_crc != actual_crc:
            raise ValueError(
                f"Bloom CRC32C mismatch: stored=0x{stored_crc:08x} "
                f"expected=0x{actual_crc:08x}"
            )

        return cls(
            bit_count=bit_count,
            hash_count=hash_count,
            bits=bytearray(data[BLOOM_HEADER_STRUCT.size :]),
            lang=lang,
        )

    @classmethod
    def read(cls, path: Path, *, lang: str | None = None) -> LanguageBloomFilter:
        return cls.from_bytes(path.read_bytes(), lang=lang)
