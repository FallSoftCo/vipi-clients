"""Pure-Python `.vpack` v1 binary reader and strict security/integrity verifier.

Aligned byte-for-byte with `VpackReader.kt` (`android/core`) and `VpackReader.swift`
(`ios/VipiCore`) and validated against `qa/protocol/pronunciation-vectors-v1.json`:
- Fixed `64 B` header (`<8sHH8s11I`), magic `VPK1\\r\\n\\x1a\\n`, version `1`,
  `flags` (`CORE=1` | `BUCKET=2`), full-file CRC32C over `bytes[0:60] + bytes[64:]`.
- Sorted `32 B` Term Index (`<QIHHIIHHI`): unsigned 64-bit big-endian
  `SHA-256(lang + ":" + canonicalKey)[0..7]` stored LE on wire.
- `32 B` Clip Record Table (`<IIIHHHHhHBB6s`): inline 6-byte zero-padded ASCII
  `accent_code`, `slug_len: u8`, anchor clip always first in each term run.
- `24 B` Speaker & License Table (`<IIIHHHHBBH`): allowlist `license_id` in `0..6`.
"""

from __future__ import annotations

import struct
from dataclasses import dataclass
from enum import Enum
from pathlib import Path

from ops.pronunciation_ingest.bloom import crc32c_update
from ops.pronunciation_ingest.license_policy import (
    ALLOWED_LICENSES,
    MAX_ALLOWED_LICENSE_ID,
    LicenseId,
    _URL_SCHEME_RE,
)
from ops.pronunciation_ingest.models import (
    ClipFlags,
    PackFlags,
    TermFlags,
    TimbreClass,
)
from ops.pronunciation_ingest.normalizer import compute_key_hash64, normalize_term

VPACK_MAGIC = b"VPK1\r\n\x1a\n"
VPACK_VERSION = 1
MAX_TERMS_PER_PACK = 100_000
MAX_CLIPS_PER_PACK = 250_000
MAX_SPEAKERS_PER_PACK = 65_535
MAX_AUDIO_CLIP_BYTES = 65_536

HEADER_STRUCT = struct.Struct("<8sHH8s11I")
TERM_STRUCT = struct.Struct("<QIHHIIHHI")
CLIP_STRUCT = struct.Struct("<IIIHHHHhHBB6s")
SPEAKER_STRUCT = struct.Struct("<IIIHHHHBBH")

assert HEADER_STRUCT.size == 64
assert TERM_STRUCT.size == 32
assert CLIP_STRUCT.size == 32
assert SPEAKER_STRUCT.size == 24


class VpackErrorCode(str, Enum):
    """Canonical error codes aligned with `VpackErrorCode` in Kotlin & Swift."""

    TRUNCATED = "truncated"
    INVALID_MAGIC = "invalid_magic"
    UNSUPPORTED_VERSION = "unsupported_version"
    INVALID_PACK_KIND = "invalid_pack_kind"
    INVALID_LANGUAGE = "invalid_language"
    SIZE_MISMATCH = "size_mismatch"
    CHECKSUM_MISMATCH = "checksum_mismatch"
    LIMIT_EXCEEDED = "limit_exceeded"
    INVALID_SECTION_LAYOUT = "invalid_section_layout"
    DISALLOWED_LICENSE = "disallowed_license"
    INVALID_SPEAKER_RECORD = "invalid_speaker_record"
    INVALID_CLIP_BOUNDS = "invalid_clip_bounds"
    INVALID_AUDIO_FORMAT = "invalid_audio_format"
    INVALID_TERM_RECORD = "invalid_term_record"
    UNSORTED_TERM_INDEX = "unsorted_term_index"
    INVALID_STRING_BOUNDS = "invalid_string_bounds"
    INVALID_UTF8 = "invalid_utf8"


class VpackFormatError(ValueError):
    """Raised when a `.vpack` binary fails structural, CRC, bounds, or license checks."""

    def __init__(self, code: VpackErrorCode, message: str) -> None:
        self.code = code
        super().__init__(f"[{code.value}] {message}")


@dataclass(frozen=True, slots=True)
class VpackHeader:
    """Parsed 64-byte `.vpack` v1 header."""

    version: int
    flags: PackFlags
    lang: str
    pack_rev: int
    term_cnt: int
    clip_cnt: int
    spk_cnt: int
    term_off: int
    clip_off: int
    spk_off: int
    str_off: int
    blob_off: int
    total_bytes: int
    header_crc32c: int


@dataclass(frozen=True, slots=True)
class VerifiedSpeaker:
    """Decoded speaker & allowlisted license attribution record."""

    speaker_idx: int
    name: str
    source_id: str
    base_url: str
    f0_median_hz: int
    license_id: LicenseId
    spdx_id: str
    timbre: TimbreClass


@dataclass(frozen=True, slots=True)
class VerifiedClip:
    """Decoded clip record with validated standalone Ogg Opus slice."""

    clip_idx: int
    audio_rel_off: int
    audio_len: int
    opus_bytes: bytes
    speaker: VerifiedSpeaker
    duration_ms: int
    speech_start_ms: int
    speech_end_ms: int
    lufs: float
    lufs_q8: int
    f0_median_hz: int
    region: str
    clip_flags: ClipFlags
    slug: str


@dataclass(frozen=True, slots=True)
class VerifiedTerm:
    """Decoded term entry returned by `VpackVerifier.lookup()`."""

    key_hash64: int
    canonical_key: str
    display_text: str
    ipa: str
    lemma: str
    term_flags: TermFlags
    freq_rank_bucket: int
    clips: tuple[VerifiedClip, ...]


def _decode_fixed_ascii(raw: bytes) -> str:
    end = raw.find(0)
    trimmed = raw if end == -1 else raw[:end]
    for b in trimmed:
        if b < 0x20 or b > 0x7E:
            raise VpackFormatError(
                VpackErrorCode.INVALID_UTF8,
                f"Invalid ASCII byte {b} in fixed header field",
            )
    return trimmed.decode("ascii")


class VpackVerifier:
    """Pure-Python `.vpack` v1 reader and strict integrity/security verifier."""

    def __init__(self, data: bytes) -> None:
        self._data = data
        self._mv = memoryview(data)
        self.header = self._parse_and_validate_header()
        self.speakers = self._parse_and_validate_speakers()
        self._clips = self._parse_and_validate_clips()
        self._validate_all_terms()

    @classmethod
    def from_file(cls, path: Path) -> VpackVerifier:
        return cls(path.read_bytes())

    def _read_pool_str(self, rel_off: int, length: int) -> str:
        pool_len = self.header.blob_off - self.header.str_off
        if rel_off < 0 or length < 0 or rel_off + length > pool_len:
            raise VpackFormatError(
                VpackErrorCode.INVALID_STRING_BOUNDS,
                f"String pool slice out of bounds: off={rel_off} len={length} pool={pool_len}",
            )
        if length == 0:
            return ""
        start = self.header.str_off + rel_off
        raw = bytes(self._mv[start : start + length])
        try:
            return raw.decode("utf-8", errors="strict")
        except UnicodeDecodeError as exc:
            raise VpackFormatError(
                VpackErrorCode.INVALID_UTF8,
                f"Malformed UTF-8 in string pool at {rel_off}",
            ) from exc

    def _parse_and_validate_header(self) -> VpackHeader:
        size = len(self._data)
        if size < HEADER_STRUCT.size:
            raise VpackFormatError(
                VpackErrorCode.TRUNCATED, f"File shorter than 64-byte header ({size} B)"
            )

        (
            magic,
            ver,
            flags_raw,
            lang_raw,
            pack_rev,
            term_cnt,
            clip_cnt,
            spk_cnt,
            term_off,
            clip_off,
            spk_off,
            str_off,
            blob_off,
            total_bytes,
            stored_crc,
        ) = HEADER_STRUCT.unpack_from(self._mv, 0)

        if magic != VPACK_MAGIC:
            raise VpackFormatError(
                VpackErrorCode.INVALID_MAGIC, f"Invalid .vpack magic: {magic!r}"
            )
        if ver != VPACK_VERSION:
            raise VpackFormatError(
                VpackErrorCode.UNSUPPORTED_VERSION, f"Unsupported .vpack version: {ver}"
            )
        if flags_raw not in (int(PackFlags.CORE), int(PackFlags.BUCKET)):
            raise VpackFormatError(
                VpackErrorCode.INVALID_PACK_KIND,
                f"Invalid .vpack pack kind flags={flags_raw}",
            )

        lang = _decode_fixed_ascii(lang_raw)
        if not lang:
            raise VpackFormatError(
                VpackErrorCode.INVALID_LANGUAGE, "Empty language field in header"
            )

        if total_bytes != size:
            raise VpackFormatError(
                VpackErrorCode.SIZE_MISMATCH,
                f"total_bytes header ({total_bytes}) != actual file size ({size})",
            )

        # Full-file CRC32C over bytes[0:60] + bytes[64:total_bytes] (matches VpackReader.kt).
        crc = crc32c_update(0xFFFFFFFF, self._mv[:60])
        actual_crc = crc32c_update(crc, self._mv[HEADER_STRUCT.size :]) ^ 0xFFFFFFFF
        if stored_crc != actual_crc:
            raise VpackFormatError(
                VpackErrorCode.CHECKSUM_MISMATCH,
                f"CRC32C mismatch: stored=0x{stored_crc:08x} actual=0x{actual_crc:08x}",
            )

        if (
            term_cnt > MAX_TERMS_PER_PACK
            or clip_cnt > MAX_CLIPS_PER_PACK
            or spk_cnt > MAX_SPEAKERS_PER_PACK
        ):
            raise VpackFormatError(
                VpackErrorCode.LIMIT_EXCEEDED, "Section record count exceeds safety cap"
            )

        term_end = term_off + term_cnt * TERM_STRUCT.size
        clip_end = clip_off + clip_cnt * CLIP_STRUCT.size
        spk_end = spk_off + spk_cnt * SPEAKER_STRUCT.size
        if (
            term_off < HEADER_STRUCT.size
            or term_end > clip_off
            or clip_end > spk_off
            or spk_end > str_off
            or str_off > blob_off
            or blob_off > total_bytes
        ):
            raise VpackFormatError(
                VpackErrorCode.INVALID_SECTION_LAYOUT,
                "Non-monotonic or overlapping sections",
            )

        return VpackHeader(
            version=ver,
            flags=PackFlags(flags_raw),
            lang=lang,
            pack_rev=pack_rev,
            term_cnt=term_cnt,
            clip_cnt=clip_cnt,
            spk_cnt=spk_cnt,
            term_off=term_off,
            clip_off=clip_off,
            spk_off=spk_off,
            str_off=str_off,
            blob_off=blob_off,
            total_bytes=total_bytes,
            header_crc32c=stored_crc,
        )

    def _parse_and_validate_speakers(self) -> tuple[VerifiedSpeaker, ...]:
        speakers: list[VerifiedSpeaker] = []
        base = self.header.spk_off
        for idx in range(self.header.spk_cnt):
            (
                name_off,
                src_off,
                url_off,
                name_len,
                src_len,
                url_len,
                f0_med,
                license_id_raw,
                timbre_raw,
                reserved,
            ) = SPEAKER_STRUCT.unpack_from(self._mv, base + idx * SPEAKER_STRUCT.size)

            if license_id_raw > MAX_ALLOWED_LICENSE_ID:
                raise VpackFormatError(
                    VpackErrorCode.DISALLOWED_LICENSE,
                    f"Disallowed license_id={license_id_raw} on speaker #{idx}",
                )
            if reserved != 0:
                raise VpackFormatError(
                    VpackErrorCode.INVALID_SPEAKER_RECORD,
                    f"Non-zero reserved field on speaker #{idx}",
                )
            lic_enum = LicenseId(license_id_raw)
            name = self._read_pool_str(name_off, name_len)
            src = self._read_pool_str(src_off, src_len)
            base_url = self._read_pool_str(url_off, url_len)
            if not name.strip() or not src.strip():
                raise VpackFormatError(
                    VpackErrorCode.INVALID_SPEAKER_RECORD,
                    f"Empty speaker_name or source_id on speaker #{idx}",
                )
            if base_url and not _URL_SCHEME_RE.match(base_url.strip()):
                raise VpackFormatError(
                    VpackErrorCode.INVALID_SPEAKER_RECORD,
                    f"Invalid non-HTTPS base_url on speaker #{idx}: {base_url!r}",
                )
            timbre = (
                TimbreClass(timbre_raw)
                if timbre_raw <= int(TimbreClass.HIGH)
                else TimbreClass.UNKNOWN
            )
            speakers.append(
                VerifiedSpeaker(
                    speaker_idx=idx,
                    name=name,
                    source_id=src,
                    base_url=base_url,
                    f0_median_hz=f0_med,
                    license_id=lic_enum,
                    spdx_id=ALLOWED_LICENSES[lic_enum].spdx_id,
                    timbre=timbre,
                )
            )
        return tuple(speakers)

    def _parse_and_validate_clips(self) -> tuple[VerifiedClip, ...]:
        clips: list[VerifiedClip] = []
        blob_len = self.header.total_bytes - self.header.blob_off
        for idx in range(self.header.clip_cnt):
            off = self.header.clip_off + idx * CLIP_STRUCT.size
            (
                audio_rel_off,
                audio_len,
                slug_off,
                speaker_idx,
                duration_ms,
                vad_start_ms,
                vad_end_ms,
                lufs_q8,
                f0_median_hz,
                slug_len,
                clip_flags_raw,
                accent_raw,
            ) = CLIP_STRUCT.unpack_from(self._mv, off)

            if (
                audio_len < 4
                or audio_len > MAX_AUDIO_CLIP_BYTES
                or audio_rel_off + audio_len > blob_len
                or speaker_idx >= self.header.spk_cnt
                or duration_ms == 0
                or vad_start_ms >= vad_end_ms
                or vad_end_ms > duration_ms
            ):
                raise VpackFormatError(
                    VpackErrorCode.INVALID_CLIP_BOUNDS,
                    f"Invalid clip bounds at clip #{idx}",
                )

            abs_start = self.header.blob_off + audio_rel_off
            opus_bytes = bytes(self._mv[abs_start : abs_start + audio_len])
            if opus_bytes[:4] != b"OggS":
                raise VpackFormatError(
                    VpackErrorCode.INVALID_AUDIO_FORMAT,
                    f"Clip #{idx} does not start with OggS capture pattern",
                )

            accent_code = _decode_fixed_ascii(accent_raw)
            slug = self._read_pool_str(slug_off, slug_len)
            clips.append(
                VerifiedClip(
                    clip_idx=idx,
                    audio_rel_off=audio_rel_off,
                    audio_len=audio_len,
                    opus_bytes=opus_bytes,
                    speaker=self.speakers[speaker_idx],
                    duration_ms=duration_ms,
                    speech_start_ms=vad_start_ms,
                    speech_end_ms=vad_end_ms,
                    lufs=lufs_q8 / 256.0,
                    lufs_q8=lufs_q8,
                    f0_median_hz=f0_median_hz,
                    region=accent_code,
                    clip_flags=ClipFlags(clip_flags_raw),
                    slug=slug,
                )
            )
        return tuple(clips)

    def _decode_term_at(self, idx: int) -> VerifiedTerm:
        off = self.header.term_off + idx * TERM_STRUCT.size
        (
            key_hash64,
            key_off,
            key_len,
            clip_run_len,
            first_clip_idx,
            meta_off,
            meta_len,
            term_flags_u16,
            reserved,
        ) = TERM_STRUCT.unpack_from(self._mv, off)

        if (
            key_len == 0
            or clip_run_len == 0
            or first_clip_idx + clip_run_len > self.header.clip_cnt
            or reserved != 0
        ):
            raise VpackFormatError(
                VpackErrorCode.INVALID_TERM_RECORD,
                f"Invalid term record at entry #{idx}",
            )

        key_str = self._read_pool_str(key_off, key_len)
        meta_str = self._read_pool_str(meta_off, meta_len) if meta_len > 0 else ""
        meta_parts = meta_str.split("\x1f") if meta_str else []
        display = meta_parts[0] if len(meta_parts) >= 1 and meta_parts[0] else key_str
        ipa = meta_parts[1] if len(meta_parts) >= 2 else ""
        lemma = meta_parts[2] if len(meta_parts) >= 3 else ""

        return VerifiedTerm(
            key_hash64=key_hash64,
            canonical_key=key_str,
            display_text=display,
            ipa=ipa,
            lemma=lemma,
            term_flags=TermFlags(term_flags_u16 & 0xFF),
            freq_rank_bucket=(term_flags_u16 >> 8) & 0xFF,
            clips=self._clips[first_clip_idx : first_clip_idx + clip_run_len],
        )

    def _validate_all_terms(self) -> None:
        prev_hash: int | None = None
        for idx in range(self.header.term_cnt):
            term = self._decode_term_at(idx)
            if prev_hash is not None and term.key_hash64 < prev_hash:
                raise VpackFormatError(
                    VpackErrorCode.UNSORTED_TERM_INDEX,
                    f"Term index unsorted at entry #{idx}",
                )
            expected_hash = compute_key_hash64(self.header.lang, term.canonical_key)
            if term.key_hash64 != expected_hash:
                raise VpackFormatError(
                    VpackErrorCode.INVALID_TERM_RECORD,
                    f"Term #{idx} key_hash64 mismatch for {term.canonical_key!r}",
                )
            prev_hash = term.key_hash64

    def lookup(self, raw_term: str) -> VerifiedTerm | None:
        """Normalize `raw_term` and execute O(log N) binary search."""
        canonical_key = normalize_term(raw_term, self.header.lang)
        if not canonical_key or self.header.term_cnt == 0:
            return None
        return self.lookup_canonical(canonical_key)

    def lookup_canonical(self, canonical_key: str) -> VerifiedTerm | None:
        """O(log N) binary search on unsigned `key_hash64` + exact UTF-8 verification."""
        if not canonical_key or self.header.term_cnt == 0:
            return None
        target_hash = compute_key_hash64(self.header.lang, canonical_key)

        lo = 0
        hi = self.header.term_cnt
        while lo < hi:
            mid = (lo + hi) >> 1
            mid_hash = struct.unpack_from(
                "<Q", self._mv, self.header.term_off + mid * TERM_STRUCT.size
            )[0]
            if mid_hash < target_hash:
                lo = mid + 1
            else:
                hi = mid

        idx = lo
        while idx < self.header.term_cnt:
            cur_hash = struct.unpack_from(
                "<Q", self._mv, self.header.term_off + idx * TERM_STRUCT.size
            )[0]
            if cur_hash != target_hash:
                break
            term = self._decode_term_at(idx)
            if term.canonical_key == canonical_key:
                return term
            idx += 1
        return None

    def all_terms(self) -> list[VerifiedTerm]:
        """Return all verified terms in sorted `key_hash64` order."""
        return [self._decode_term_at(i) for i in range(self.header.term_cnt)]

    def stats(self) -> dict[str, object]:
        """Return compact pack verification summary metrics."""
        total_audio_bytes = self.header.total_bytes - self.header.blob_off
        avg_clip_bytes = (
            total_audio_bytes / self.header.clip_cnt if self.header.clip_cnt else 0.0
        )
        license_counts: dict[str, int] = {}
        for spk in self.speakers:
            license_counts[spk.spdx_id] = license_counts.get(spk.spdx_id, 0) + 1
        return {
            "lang": self.header.lang,
            "flags": self.header.flags.name,
            "pack_rev": self.header.pack_rev,
            "term_cnt": self.header.term_cnt,
            "clip_cnt": self.header.clip_cnt,
            "spk_cnt": self.header.spk_cnt,
            "total_bytes": self.header.total_bytes,
            "audio_blob_bytes": total_audio_bytes,
            "avg_bytes_per_clip": round(avg_clip_bytes, 1),
            "checksum_crc32c": f"0x{self.header.header_crc32c:08x}",
            "speakers_by_license": dict(sorted(license_counts.items())),
        }
