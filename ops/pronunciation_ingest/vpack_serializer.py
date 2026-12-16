"""Low-level canonical `.vpack` v1 binary image serializer & SHA-256 helper.

Produces `.vpack` v1 binaries 100% byte-for-byte compatible with Kotlin
`VpackReader.kt` (`android/core`) and Swift `VpackReader.swift` (`ios/VipiCore`).
"""

from __future__ import annotations

import hashlib
import statistics
import struct
from pathlib import Path

from ops.pronunciation_ingest.audio_dsp import MAX_OPUS_BYTES, validate_ogg_opus_bytes
from ops.pronunciation_ingest.bloom import crc32c_update
from ops.pronunciation_ingest.license_policy import (
    COMMONS_LANDING_URL,
    MAX_ALLOWED_LICENSE_ID,
    LicensePolicyError,
    _URL_SCHEME_RE,
)
from ops.pronunciation_ingest.models import (
    PackFlags,
    TermEntry,
    TermFlags,
    TimbreClass,
)
from ops.pronunciation_ingest.normalizer import (
    canonical_lang_code,
    compute_key_hash64,
)
from ops.pronunciation_ingest.script_filter import is_native_script_term
from ops.pronunciation_ingest.vpack_reader import (
    CLIP_STRUCT,
    HEADER_STRUCT,
    MAX_TERMS_PER_PACK,
    SPEAKER_STRUCT,
    TERM_STRUCT,
    VPACK_MAGIC,
    VPACK_VERSION,
    VpackErrorCode,
    VpackFormatError,
)

_COMMONS_FILE_PREFIX = "https://commons.wikimedia.org/wiki/File:"


def _normalize_speaker_base_url(source_id: str, base_url: str) -> str:
    trimmed = base_url.strip()
    if source_id == "commons_studio" and (
        not trimmed or trimmed.startswith(_COMMONS_FILE_PREFIX)
    ):
        return COMMONS_LANDING_URL
    return trimmed


def _align(value: int, alignment: int) -> int:
    return (value + alignment - 1) & ~(alignment - 1)


def _pad_to(buf: bytearray, alignment: int) -> None:
    target = _align(len(buf), alignment)
    if target > len(buf):
        buf.extend(b"\x00" * (target - len(buf)))


def _encode_accent_code6(region_tag: str, fallback_lang: str) -> bytes:
    """Encode BCP-47 accent code into 6-byte fixed zero-padded ASCII (e.g. `es-MX\\x00`)."""
    raw = (region_tag or fallback_lang).strip()
    ascii_clean = "".join(ch for ch in raw if 0x20 <= ord(ch) <= 0x7E)
    if len(ascii_clean) > 6:
        # Preserve primary language-region (e.g. "es-419" = 6 chars, "zh-Hans-CN" -> "zh-CN").
        parts = ascii_clean.split("-")
        if len(parts) >= 2 and len(f"{parts[0]}-{parts[-1]}") <= 6:
            ascii_clean = f"{parts[0]}-{parts[-1]}"
        else:
            ascii_clean = ascii_clean[:6]
    return ascii_clean.encode("ascii").ljust(6, b"\x00")


def _truncate_utf8_bytes(text: str, max_bytes: int) -> str:
    encoded = text.encode("utf-8")
    if len(encoded) <= max_bytes:
        return text
    return encoded[:max_bytes].decode("utf-8", errors="ignore")


class _StringPoolBuilder:
    """Deduplicated null-terminated UTF-8 string pool."""

    def __init__(self) -> None:
        self._buf = bytearray()
        self._offsets: dict[str, tuple[int, int]] = {}

    def intern(self, text: str) -> tuple[int, int]:
        cached = self._offsets.get(text)
        if cached is not None:
            return cached
        encoded = text.encode("utf-8")
        if len(encoded) > 0xFFFF:
            raise VpackFormatError(
                VpackErrorCode.INVALID_STRING_BOUNDS,
                f"String exceeds uint16 length limit ({len(encoded)} B)",
            )
        off = len(self._buf)
        self._buf.extend(encoded)
        self._buf.append(0)
        pair = (off, len(encoded))
        self._offsets[text] = pair
        return pair

    def to_bytes(self) -> bytes:
        return bytes(self._buf)


def serialize_vpack(
    *,
    lang: str,
    terms: list[TermEntry],
    flags: PackFlags = PackFlags.CORE,
    pack_rev: int = 1,
) -> bytes:
    """Compile `terms` into a canonical `.vpack` v1 binary image."""
    canon_lang = canonical_lang_code(lang)
    if flags not in (PackFlags.CORE, PackFlags.BUCKET):
        raise VpackFormatError(
            VpackErrorCode.INVALID_PACK_KIND, f"Invalid PackFlags: {flags!r}"
        )
    if len(terms) > MAX_TERMS_PER_PACK:
        raise VpackFormatError(
            VpackErrorCode.LIMIT_EXCEEDED,
            f"Term count {len(terms)} exceeds limit {MAX_TERMS_PER_PACK}",
        )

    lang_bytes = canon_lang.encode("ascii")
    if len(lang_bytes) > 8:
        raise VpackFormatError(
            VpackErrorCode.INVALID_LANGUAGE,
            f"Language code exceeds 8 ASCII bytes: {canon_lang!r}",
        )
    lang_padded = lang_bytes.ljust(8, b"\x00")

    seen_keys: set[str] = set()
    prepared_terms: list[tuple[int, str, TermEntry]] = []
    for entry in terms:
        if entry.lang != canon_lang:
            raise VpackFormatError(
                VpackErrorCode.INVALID_LANGUAGE,
                f"Term lang {entry.lang!r} does not match pack lang {canon_lang!r}",
            )
        if not entry.canonical_key:
            raise VpackFormatError(
                VpackErrorCode.INVALID_TERM_RECORD,
                "Term canonical_key must not be empty",
            )
        if not is_native_script_term(entry.canonical_key, canon_lang):
            raise VpackFormatError(
                VpackErrorCode.INVALID_TERM_RECORD,
                f"Term {entry.canonical_key!r} contains no native-script characters for {canon_lang!r}",
            )
        if entry.canonical_key in seen_keys:
            raise VpackFormatError(
                VpackErrorCode.INVALID_TERM_RECORD,
                f"Duplicate canonical_key in pack: {entry.canonical_key!r}",
            )
        if not entry.clips:
            raise VpackFormatError(
                VpackErrorCode.INVALID_TERM_RECORD,
                f"Term {entry.canonical_key!r} has zero clips",
            )
        seen_keys.add(entry.canonical_key)
        h64 = compute_key_hash64(canon_lang, entry.canonical_key)
        prepared_terms.append((h64, entry.canonical_key, entry))

    prepared_terms.sort(key=lambda item: (item[0], item[1].encode("utf-8")))

    speaker_order: list[tuple[str, str, int, str]] = []
    speaker_index_map: dict[tuple[str, str, int, str], int] = {}
    speaker_f0s: dict[tuple[str, str, int, str], list[float]] = {}

    for _h64, _ck, entry in prepared_terms:
        for clip in entry.clips:
            if clip.license_id < 0 or clip.license_id > MAX_ALLOWED_LICENSE_ID:
                raise LicensePolicyError(
                    f"Illegal license_id {clip.license_id} on clip {clip.slug!r}"
                )
            if not clip.speaker_name.strip() or not clip.source_id.strip():
                raise VpackFormatError(
                    VpackErrorCode.INVALID_SPEAKER_RECORD,
                    f"Empty speaker_name or source_id on clip {clip.slug!r}",
                )
            spk_base_url = _normalize_speaker_base_url(clip.source_id, clip.base_url)
            if spk_base_url and not _URL_SCHEME_RE.match(spk_base_url):
                raise VpackFormatError(
                    VpackErrorCode.INVALID_SPEAKER_RECORD,
                    f"Non-HTTPS base_url on clip {clip.slug!r}: {spk_base_url!r}",
                )
            dur = int(clip.duration_ms)
            vad_s, vad_e = int(clip.speech_start_ms), int(clip.speech_end_ms)
            if dur <= 0 or dur > 0xFFFF or vad_s < 0 or vad_s >= vad_e or vad_e > dur:
                raise VpackFormatError(
                    VpackErrorCode.INVALID_CLIP_BOUNDS,
                    f"Invalid VAD/duration bounds on {clip.slug!r}: ({vad_s},{vad_e})/{dur}",
                )
            validate_ogg_opus_bytes(clip.opus_bytes)
            spk_key = (clip.speaker_name, clip.source_id, clip.license_id, spk_base_url)
            if spk_key not in speaker_index_map:
                speaker_index_map[spk_key] = len(speaker_order)
                speaker_order.append(spk_key)
                speaker_f0s[spk_key] = []
            if clip.f0_median_hz > 0.0:
                speaker_f0s[spk_key].append(float(clip.f0_median_hz))

    speaker_rows: list[tuple[str, str, str, int, int, int]] = []
    for spk_key in speaker_order:
        spk_name, spk_src, spk_lic, spk_url = spk_key
        f0_vals = speaker_f0s[spk_key]
        med_f0 = float(statistics.median(f0_vals)) if f0_vals else 0.0
        f0_int = max(0, min(65535, int(round(med_f0))))
        speaker_rows.append(
            (
                spk_name,
                spk_src,
                spk_url,
                f0_int,
                spk_lic,
                int(TimbreClass.from_f0(med_f0)),
            )
        )

    pool = _StringPoolBuilder()
    term_table = bytearray()
    clip_table = bytearray()
    audio_blob = bytearray()
    clip_cursor = 0

    for h64, canon_key, entry in prepared_terms:
        key_off, key_len = pool.intern(canon_key)
        meta_str = f"{entry.display_text}\x1f{entry.ipa}\x1f{entry.lemma}"
        meta_off, meta_len = pool.intern(meta_str)

        low_flags = TermFlags.LEMMA if entry.is_lemma_only else TermFlags.SURFACE
        if entry.is_phrase:
            low_flags |= TermFlags.PHRASE
        freq_byte = max(0, min(255, int(entry.freq_rank_bucket)))
        term_flags_u16 = (freq_byte << 8) | (int(low_flags) & 0xFF)

        first_clip_idx = clip_cursor
        clip_run_len = len(entry.clips)
        if clip_run_len > 0xFFFF:
            raise VpackFormatError(
                VpackErrorCode.LIMIT_EXCEEDED, f"Too many clips for term {canon_key!r}"
            )

        term_table.extend(
            TERM_STRUCT.pack(
                h64,
                key_off,
                key_len,
                clip_run_len,
                first_clip_idx,
                meta_off,
                meta_len,
                term_flags_u16,
                0,
            )
        )

        for clip in entry.clips:
            _pad_to(audio_blob, 4)
            audio_rel_off = len(audio_blob)
            audio_len = len(clip.opus_bytes)
            if audio_len > MAX_OPUS_BYTES:
                raise VpackFormatError(
                    VpackErrorCode.INVALID_CLIP_BOUNDS,
                    f"Clip {clip.slug!r} exceeds {MAX_OPUS_BYTES} bytes ({audio_len})",
                )
            audio_blob.extend(clip.opus_bytes)

            spk_base_url = _normalize_speaker_base_url(clip.source_id, clip.base_url)
            spk_idx = speaker_index_map[
                (clip.speaker_name, clip.source_id, clip.license_id, spk_base_url)
            ]
            slug_safe = _truncate_utf8_bytes(clip.slug, 255)
            slug_off, slug_len = pool.intern(slug_safe)

            lufs_q8 = max(-32768, min(32767, int(round(clip.lufs * 256.0))))
            f0_u16 = max(0, min(65535, int(round(clip.f0_median_hz))))
            dur_u16 = int(clip.duration_ms)
            vad_s = int(clip.speech_start_ms)
            vad_e = int(clip.speech_end_ms)
            accent6 = _encode_accent_code6(clip.region_tag, canon_lang)

            clip_table.extend(
                CLIP_STRUCT.pack(
                    audio_rel_off,
                    audio_len,
                    slug_off,
                    spk_idx,
                    dur_u16,
                    vad_s,
                    vad_e,
                    lufs_q8,
                    f0_u16,
                    slug_len,
                    int(clip.clip_flags) & 0xFF,
                    accent6,
                )
            )
            clip_cursor += 1

    speaker_table = bytearray()
    for name, src, base_url, f0_med, lic_id, timbre in speaker_rows:
        name_off, name_len = pool.intern(name)
        src_off, src_len = pool.intern(src)
        url_off, url_len = pool.intern(base_url)
        speaker_table.extend(
            SPEAKER_STRUCT.pack(
                name_off,
                src_off,
                url_off,
                name_len,
                src_len,
                url_len,
                f0_med,
                lic_id,
                timbre,
                0,
            )
        )

    str_pool_bytes = pool.to_bytes()

    term_off = HEADER_STRUCT.size  # 64
    clip_off = _align(term_off + len(term_table), 8)
    spk_off = _align(clip_off + len(clip_table), 8)
    str_off = _align(spk_off + len(speaker_table), 8)
    blob_off = _align(str_off + len(str_pool_bytes), 8)
    total_bytes = blob_off + len(audio_blob)

    header_prefix = struct.pack(
        "<8sHH8s10I",
        VPACK_MAGIC,
        VPACK_VERSION,
        int(flags),
        lang_padded,
        int(pack_rev),
        len(prepared_terms),
        clip_cursor,
        len(speaker_rows),
        term_off,
        clip_off,
        spk_off,
        str_off,
        blob_off,
        total_bytes,
    )

    out = bytearray(total_bytes)
    out[0:60] = header_prefix
    out[term_off : term_off + len(term_table)] = term_table
    out[clip_off : clip_off + len(clip_table)] = clip_table
    out[spk_off : spk_off + len(speaker_table)] = speaker_table
    out[str_off : str_off + len(str_pool_bytes)] = str_pool_bytes
    out[blob_off : blob_off + len(audio_blob)] = audio_blob

    # Full-file CRC32C over bytes[0:60] + bytes[64:total_bytes] (matches VpackReader.kt).
    mv = memoryview(out)
    crc = crc32c_update(0xFFFFFFFF, mv[:60])
    full_crc = crc32c_update(crc, mv[HEADER_STRUCT.size :]) ^ 0xFFFFFFFF
    struct.pack_into("<I", out, 60, full_crc)
    return bytes(out)


def sha256_file(path: Path) -> str:
    """Compute lowercase hex SHA-256 of a file."""
    h = hashlib.sha256()
    with path.open("rb") as fh:
        while chunk := fh.read(65536):
            h.update(chunk)
    return h.hexdigest()
