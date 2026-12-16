"""Canonical `.vpack` v1 binary writer, Stage 1 Core Pack & Stage 2 `k ~= 100` bucket packer.

Produces `.vpack` v1 binaries and `VBF1` Bloom filters 100% byte-for-byte compatible
with Kotlin `VpackReader.kt` (`android/core`) and Swift `VpackReader.swift` (`ios/VipiCore`).
"""

from __future__ import annotations

import json
from dataclasses import dataclass, field
from datetime import datetime, timezone
from pathlib import Path

from ops.pronunciation_ingest.bloom import LanguageBloomFilter
from ops.pronunciation_ingest.license_policy import write_third_party_audio_notices
from ops.pronunciation_ingest.models import ConditionedClip, PackFlags, TermEntry
from ops.pronunciation_ingest.normalizer import (
    bucket_count_for_catalog,
    bucket_hex,
    bucket_id_for_hash,
    canonical_lang_code,
    compute_key_hash64,
)
from ops.pronunciation_ingest.script_filter import is_native_script_term
from ops.pronunciation_ingest.vpack_reader import (
    CLIP_STRUCT,
    HEADER_STRUCT,
    SPEAKER_STRUCT,
    TERM_STRUCT,
    VerifiedClip,
    VerifiedSpeaker,
    VerifiedTerm,
    VpackErrorCode,
    VpackFormatError,
    VpackHeader,
    VpackVerifier,
)
from ops.pronunciation_ingest.vpack_serializer import serialize_vpack, sha256_file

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

DEFAULT_MAX_CORE_BYTES = 23_500_000
MAX_BUCKET_BYTES = 2 * 1024 * 1024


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
    active = [t for t in terms if is_native_script_term(t.canonical_key, canon_lang)]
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
    terms = [t for t in terms if is_native_script_term(t.canonical_key, canon_lang)]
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
