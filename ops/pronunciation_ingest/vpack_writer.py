"""Canonical `.vpack` v1 binary writer, Stage 1 Core Pack & Stage 2 `k ~= 100` bucket packer.

Produces `.vpack` v1 binaries and `VBF1` Bloom filters 100% byte-for-byte compatible
with Kotlin `VpackReader.kt` (`android/core`) and Swift `VpackReader.swift` (`ios/VipiCore`).
"""

from __future__ import annotations

import hashlib
import json
import struct
from dataclasses import dataclass, field
from datetime import datetime, timezone
from pathlib import Path

from ops.pronunciation_ingest.audio_dsp import MAX_OPUS_BYTES, validate_ogg_opus_bytes
from ops.pronunciation_ingest.bloom import LanguageBloomFilter, crc32c_update
from ops.pronunciation_ingest.license_policy import (
    MAX_ALLOWED_LICENSE_ID,
    LicensePolicyError,
    write_third_party_audio_notices,
)
from ops.pronunciation_ingest.models import (
    ConditionedClip,
    PackFlags,
    TermEntry,
    TermFlags,
    TimbreClass,
)
from ops.pronunciation_ingest.normalizer import (
    bucket_count_for_catalog,
    bucket_hex,
    bucket_id_for_hash,
    canonical_lang_code,
    compute_key_hash64,
)
from ops.pronunciation_ingest.vpack_reader import (
    CLIP_STRUCT,
    HEADER_STRUCT,
    MAX_TERMS_PER_PACK,
    SPEAKER_STRUCT,
    TERM_STRUCT,
    VPACK_MAGIC,
    VPACK_VERSION,
    VerifiedClip,
    VerifiedSpeaker,
    VerifiedTerm,
    VpackErrorCode,
    VpackFormatError,
    VpackHeader,
    VpackVerifier,
)

__all__ = [
    "CLIP_STRUCT",
    "HEADER_STRUCT",
    "SPEAKER_STRUCT",
    "TERM_STRUCT",
    "BucketBuildReport",
    "VerifiedClip",
    "VerifiedSpeaker",
    "VerifiedTerm",
    "VpackErrorCode",
    "VpackFormatError",
    "VpackHeader",
    "VpackVerifier",
    "build_core_pack",
    "build_privacy_buckets",
    "fit_core_pack_terms",
    "serialize_vpack",
    "sha256_file",
    "write_catalog_manifest",
]


@dataclass(slots=True)
class BucketBuildReport:
    """Summary of Stage 2 `k ~= 100` bucket & Bloom filter build outputs."""

    lang: str
    num_buckets: int
    emitted_buckets: int
    total_terms: int
    total_clips: int
    total_bucket_bytes: int
    bucket_paths: dict[str, Path] = field(default_factory=dict)
    bloom_path: Path | None = None
    notices_path: Path | None = None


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

    speaker_rows: list[tuple[str, str, str, int, int, int]] = []
    speaker_index_map: dict[tuple[str, str, int, str], int] = {}

    for _h64, _ck, entry in prepared_terms:
        for clip in entry.clips:
            if clip.license_id < 0 or clip.license_id > MAX_ALLOWED_LICENSE_ID:
                raise LicensePolicyError(
                    f"Illegal license_id {clip.license_id} on clip {clip.slug!r}"
                )
            validate_ogg_opus_bytes(clip.opus_bytes)
            spk_key = (
                clip.speaker_name,
                clip.source_id,
                clip.license_id,
                clip.base_url,
            )
            if spk_key not in speaker_index_map:
                speaker_index_map[spk_key] = len(speaker_rows)
                f0_int = max(0, min(65535, int(round(clip.f0_median_hz))))
                timbre = int(TimbreClass.from_f0(clip.f0_median_hz))
                speaker_rows.append(
                    (
                        clip.speaker_name,
                        clip.source_id,
                        clip.base_url,
                        f0_int,
                        clip.license_id,
                        timbre,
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

            spk_key = (
                clip.speaker_name,
                clip.source_id,
                clip.license_id,
                clip.base_url,
            )
            spk_idx = speaker_index_map[spk_key]
            slug_safe = _truncate_utf8_bytes(clip.slug, 255)
            slug_off, slug_len = pool.intern(slug_safe)

            lufs_q8 = max(-32768, min(32767, int(round(clip.lufs * 256.0))))
            f0_u16 = max(0, min(65535, int(round(clip.f0_median_hz))))
            dur_u16 = max(1, min(65535, int(clip.duration_ms)))
            vad_s = max(0, min(dur_u16, int(clip.speech_start_ms)))
            vad_e = max(vad_s, min(dur_u16, int(clip.speech_end_ms)))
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


DEFAULT_MAX_CORE_BYTES = 23_500_000
MAX_BUCKET_BYTES = 2 * 1024 * 1024


def fit_core_pack_terms(
    *,
    lang: str,
    terms: list[TermEntry],
    max_bytes: int = DEFAULT_MAX_CORE_BYTES,
    pack_rev: int = 1,
) -> tuple[list[TermEntry], list[TermEntry], bytes]:
    """Serialize Core Pack, auto-spilling lowest-ranked trailing terms until `<= max_bytes`.

    Permanently eliminates `+17 KB` `VpackFormatError: [limit_exceeded]` crashes caused by
    long UTF-8 Cyrillic/Indic/Arabic strings or speaker-table overhead.
    """
    canon_lang = canonical_lang_code(lang)
    active = list(terms)
    spilled_rev: list[TermEntry] = []

    while True:
        pack_bytes = serialize_vpack(
            lang=canon_lang, terms=active, flags=PackFlags.CORE, pack_rev=pack_rev
        )
        if len(pack_bytes) <= max_bytes:
            spilled_rev.reverse()
            return active, spilled_rev, pack_bytes
        if len(active) <= 1:
            raise VpackFormatError(
                VpackErrorCode.LIMIT_EXCEEDED,
                f"Core pack {canon_lang} size {len(pack_bytes)} exceeds cap {max_bytes}",
            )
        overflow = len(pack_bytes) - max_bytes
        trimmed = 0
        while len(active) > 1 and trimmed < overflow:
            dropped = active.pop()
            spilled_rev.append(dropped)
            trimmed += 96 + sum(len(c.opus_bytes) + 64 for c in dropped.clips)


def build_core_pack(
    output_dir: Path,
    *,
    lang: str,
    terms: list[TermEntry],
    pack_rev: int = 1,
    max_bytes: int = DEFAULT_MAX_CORE_BYTES,
    spill_to: list[TermEntry] | None = None,
) -> tuple[Path, Path, VpackVerifier]:
    """Write and round-trip verify Stage 1 `{lang}-core-v1.vpack` + notices ledger."""
    canon_lang = canonical_lang_code(lang)
    kept_terms, spilled_terms, pack_bytes = fit_core_pack_terms(
        lang=canon_lang, terms=terms, max_bytes=max_bytes, pack_rev=pack_rev
    )
    if spill_to is not None and spilled_terms:
        spill_to.extend(spilled_terms)

    output_dir.mkdir(parents=True, exist_ok=True)
    pack_path = output_dir / f"{canon_lang}-core-v1.vpack"
    pack_path.write_bytes(pack_bytes)

    verifier = VpackVerifier.from_file(pack_path)
    all_clips = [clip for entry in kept_terms for clip in entry.clips]
    notices_path = output_dir / f"{canon_lang}-core-v1.THIRD_PARTY_AUDIO_NOTICES.json"
    write_third_party_audio_notices(
        notices_path,
        pack_id=f"{canon_lang}-core-v1",
        lang=canon_lang,
        clips=all_clips,
    )
    return pack_path, notices_path, verifier


def build_privacy_buckets(
    output_root: Path,
    *,
    lang: str,
    terms: list[TermEntry],
    pack_rev: int = 1,
    target_k: int = 80,
    min_buckets: int = 64,
    max_bucket_bytes: int = MAX_BUCKET_BYTES,
    emit_empty_buckets: bool = False,
    bloom_target_fpr: float = 0.008,
    extra_notice_clips: list[ConditionedClip] | None = None,
) -> BucketBuildReport:
    """Build Stage 2 privacy CDN buckets (`v1/{lang}/b/{hex}.vpack`) + `VBF1` Bloom filter."""
    canon_lang = canonical_lang_code(lang)
    num_buckets = bucket_count_for_catalog(
        len(terms), target_k=target_k, min_buckets=min_buckets
    )
    hashed_terms = [
        (compute_key_hash64(canon_lang, entry.canonical_key), entry) for entry in terms
    ]

    while True:
        partitioned: dict[int, list[TermEntry]] = {b: [] for b in range(num_buckets)}
        for h64, entry in hashed_terms:
            partitioned[bucket_id_for_hash(h64, num_buckets)].append(entry)

        serialized: list[tuple[str, bytes]] = []
        oversized = False
        for bid, bucket_terms in partitioned.items():
            if not bucket_terms and not emit_empty_buckets:
                continue
            raw = serialize_vpack(
                lang=canon_lang,
                terms=bucket_terms,
                flags=PackFlags.BUCKET,
                pack_rev=pack_rev,
            )
            if len(raw) > max_bucket_bytes and num_buckets < 65_536:
                oversized = True
                break
            serialized.append((bucket_hex(bid, num_buckets), raw))
        if not oversized:
            break
        num_buckets *= 2

    lang_dir = output_root / "v1" / canon_lang
    buckets_dir = lang_dir / "b"
    buckets_dir.mkdir(parents=True, exist_ok=True)
    for stale in buckets_dir.glob("*.vpack"):
        stale.unlink(missing_ok=True)

    report = BucketBuildReport(
        lang=canon_lang,
        num_buckets=num_buckets,
        emitted_buckets=0,
        total_terms=len(terms),
        total_clips=sum(len(e.clips) for e in terms),
        total_bucket_bytes=0,
    )

    for bhex, raw in serialized:
        bpath = buckets_dir / f"{bhex}.vpack"
        bpath.write_bytes(raw)
        VpackVerifier(raw)
        report.bucket_paths[bhex] = bpath
        report.emitted_buckets += 1
        report.total_bucket_bytes += len(raw)

    bloom = LanguageBloomFilter.build(
        canon_lang,
        [t.canonical_key for t in terms],
        target_fpr=bloom_target_fpr,
        num_buckets=num_buckets,
    )
    bloom_path = lang_dir / "bloom-v1.bin"
    bloom.write(bloom_path)
    verified_bloom = LanguageBloomFilter.read(bloom_path, lang=canon_lang)
    for t in terms:
        if not verified_bloom.might_contain_canonical(t.canonical_key):
            raise VpackFormatError(
                VpackErrorCode.INVALID_TERM_RECORD,
                f"Bloom false negative on {t.canonical_key!r}",
            )
    report.bloom_path = bloom_path

    all_clips: list[ConditionedClip] = []
    seen_clip_keys: set[tuple[str, str]] = set()
    for clip in [*(extra_notice_clips or ()), *(c for t in terms for c in t.clips)]:
        ck = (clip.canonical_key, clip.slug)
        if ck not in seen_clip_keys:
            seen_clip_keys.add(ck)
            all_clips.append(clip)
    notices_path = lang_dir / "THIRD_PARTY_AUDIO_NOTICES.json"
    write_third_party_audio_notices(
        notices_path,
        pack_id=f"{canon_lang}-v{pack_rev}",
        lang=canon_lang,
        clips=all_clips,
    )
    report.notices_path = notices_path
    return report


def write_catalog_manifest(
    output_path: Path,
    *,
    entries: list[dict[str, object]],
    cdn_base_url: str = "https://voices.mambovipi.app",
) -> dict[str, object]:
    """Emit SHA-256 verified `catalog-v1.json` covering Stage 1 Core Packs & Stage 2 buckets."""
    manifest = {
        "schema_version": 1,
        "generated_at": datetime.now(timezone.utc).isoformat(),
        "cdn_base_url": cdn_base_url.rstrip("/"),
        "languages": sorted(entries, key=lambda item: str(item["lang"])),
    }
    output_path.parent.mkdir(parents=True, exist_ok=True)
    output_path.write_text(
        json.dumps(manifest, ensure_ascii=False, indent=2) + "\n",
        encoding="utf-8",
    )
    return manifest
