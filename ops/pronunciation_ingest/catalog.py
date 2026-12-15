"""Unified multi-language CDN catalog aggregator & Android+iOS manifest parity verifier.

Ensures `v1/catalog-v1.json` and the entire `v1/{lang}/` static CDN tree strictly obey
every invariant checked by BOTH:
- Android `PronunciationCatalogManifest.parse` (`PronunciationCdnClient.kt`)
- iOS `PronunciationCatalogManifest` (`PronunciationCdnClient.swift`)
"""

from __future__ import annotations

import json
import re
import shutil
from datetime import datetime, timezone
from pathlib import Path

from ops.pronunciation_ingest.bloom import LanguageBloomFilter
from ops.pronunciation_ingest.dsp_cache import atomic_write_text
from ops.pronunciation_ingest.license_policy import (
    ALLOWED_LICENSES,
    MAX_ALLOWED_LICENSE_ID,
    LicenseId,
)
from ops.pronunciation_ingest.models import PackFlags
from ops.pronunciation_ingest.normalizer import (
    bucket_count_for_catalog,
    bucket_hex,
    bucket_id_for_hash,
    canonical_lang_code,
    compute_key_hash64,
)
from ops.pronunciation_ingest.vpack_writer import VpackVerifier, sha256_file

DEFAULT_CDN_BASE_URL = "https://voices.mambovipi.app"
MAX_CATALOG_BYTES = 512 * 1024
MAX_BLOOM_BYTES = 4 * 1024 * 1024
MAX_BUCKET_BYTES = 2 * 1024 * 1024
MAX_CORE_PACK_BYTES = 25_000_000
MIN_CORE_PACK_BYTES = 64
MIN_BLOOM_BYTES = 16
MAX_NUM_BUCKETS = 65_536

_LANG_CODE_RE = re.compile(r"^[a-z]{2,8}$")
_SHA256_RE = re.compile(r"^[0-9a-f]{64}$")
_BUCKET_HEX_RE = re.compile(r"^[0-9a-f]{2,4}$")


class CatalogValidationError(ValueError):
    """Raised when a catalog manifest or CDN asset tree fails client parity checks."""


def sanitize_cdn_relative_path(path: str) -> str:
    """Validate relative CDN path against both Android & iOS URL-safety rules."""
    if not isinstance(path, str):
        raise CatalogValidationError(f"CDN path must be string, got {type(path)}")
    trimmed = path.strip()
    if (
        not trimmed
        or trimmed.startswith("/")
        or ".." in trimmed
        or "\\" in trimmed
        or "?" in trimmed
        or "#" in trimmed
        or "://" in trimmed
        or "//" in trimmed
    ):
        raise CatalogValidationError(f"Unsafe CDN relative path: {path!r}")
    return trimmed


def _is_power_of_two(n: int) -> bool:
    return n > 0 and (n & (n - 1)) == 0


def _is_int_in(val: object, lo: int, hi: int) -> bool:
    return isinstance(val, int) and not isinstance(val, bool) and lo <= val <= hi


def validate_catalog_manifest_parity(
    manifest: dict[str, object],
    *,
    cdn_root: Path | None = None,
    verify_buckets: bool = True,
    allow_loopback_http: bool = False,
) -> dict[str, object]:
    """Validate `catalog-v1.json` against BOTH Android & iOS strict client parsers."""
    encoded = json.dumps(manifest, ensure_ascii=False).encode("utf-8")
    if len(encoded) > MAX_CATALOG_BYTES:
        raise CatalogValidationError(
            f"catalog-v1.json exceeds {MAX_CATALOG_BYTES} bytes ({len(encoded)} B)"
        )

    if manifest.get("schema_version") != 1:
        raise CatalogValidationError(
            f"Unsupported schema_version: {manifest.get('schema_version')!r}"
        )

    cdn_base = str(manifest.get("cdn_base_url") or DEFAULT_CDN_BASE_URL).strip()
    is_loopback = cdn_base.startswith(
        ("http://127.0.0.1", "http://localhost", "http://[::1]")
    )
    if not (cdn_base.startswith("https://") or (allow_loopback_http and is_loopback)):
        raise CatalogValidationError(f"cdn_base_url must be HTTPS: {cdn_base!r}")

    languages = manifest.get("languages")
    if not isinstance(languages, list) or not languages:
        raise CatalogValidationError("languages must be a non-empty JSON array")

    seen_langs: set[str] = set()
    prev_lang = ""
    total_core_bytes = 0
    total_bucket_bytes = 0
    total_terms = 0
    total_clips = 0

    for item in languages:
        if not isinstance(item, dict):
            raise CatalogValidationError("Each language entry must be an object")
        lang = str(item.get("lang") or "").strip().lower()
        if not _LANG_CODE_RE.fullmatch(lang):
            raise CatalogValidationError(f"Invalid language code: {lang!r}")
        if lang in seen_langs:
            raise CatalogValidationError(f"Duplicate language entry: {lang!r}")
        if prev_lang and lang < prev_lang:
            raise CatalogValidationError(
                f"Languages must be sorted ascending: {lang!r} after {prev_lang!r}"
            )
        seen_langs.add(lang)
        prev_lang = lang

        pack_rev = item.get("pack_rev")
        if not _is_int_in(pack_rev, 1, 0xFFFFFFFF):
            raise CatalogValidationError(f"Invalid pack_rev for {lang}: {pack_rev!r}")

        core = item.get("core_pack")
        if not isinstance(core, dict):
            raise CatalogValidationError(f"Missing core_pack for {lang}")
        core_path = sanitize_cdn_relative_path(str(core.get("path") or ""))
        core_sha = str(core.get("sha256") or "").strip().lower()
        if not _SHA256_RE.fullmatch(core_sha):
            raise CatalogValidationError(f"Invalid core_pack sha256 for {lang}")
        core_bytes = core.get("bytes")
        if not _is_int_in(core_bytes, MIN_CORE_PACK_BYTES, MAX_CORE_PACK_BYTES):
            raise CatalogValidationError(
                f"core_pack bytes out of bounds for {lang}: {core_bytes!r}"
            )
        assert isinstance(core_bytes, int)
        for field_name in ("terms", "clips", "speakers"):
            val = core.get(field_name)
            if not _is_int_in(val, 0, 10_000_000):
                raise CatalogValidationError(
                    f"core_pack.{field_name} invalid for {lang}: {val!r}"
                )

        buckets = item.get("buckets")
        if not isinstance(buckets, dict):
            raise CatalogValidationError(f"Missing buckets for {lang}")
        num_buckets = buckets.get("num_buckets")
        if not _is_int_in(num_buckets, 1, MAX_NUM_BUCKETS) or not _is_power_of_two(
            int(num_buckets)  # type: ignore[arg-type]
        ):
            raise CatalogValidationError(
                f"buckets.num_buckets must be power-of-2 in 1..65536 for {lang}: {num_buckets!r}"
            )
        assert isinstance(num_buckets, int)
        url_template = str(buckets.get("url_template") or "")
        sanitize_cdn_relative_path(url_template.replace("{bucket_hex}", "00"))

        # iOS PronunciationCatalogEntry declares `let bloom: PronunciationCatalogBloom` (NON-OPTIONAL!).
        bloom = item.get("bloom")
        if not isinstance(bloom, dict):
            raise CatalogValidationError(
                f"Missing required non-optional bloom spec for {lang}"
            )
        bloom_path = sanitize_cdn_relative_path(str(bloom.get("path") or ""))
        bloom_sha = str(bloom.get("sha256") or "").strip().lower()
        if not _SHA256_RE.fullmatch(bloom_sha):
            raise CatalogValidationError(f"Invalid bloom sha256 for {lang}")
        bloom_bytes = bloom.get("bytes")
        if not _is_int_in(bloom_bytes, MIN_BLOOM_BYTES, MAX_BLOOM_BYTES):
            raise CatalogValidationError(
                f"bloom bytes out of bounds for {lang}: {bloom_bytes!r}"
            )
        assert isinstance(bloom_bytes, int)

        notices_rel = item.get("notices")
        if notices_rel is not None:
            sanitize_cdn_relative_path(str(notices_rel))

        total_core_bytes += core_bytes
        total_terms += int(core["terms"])
        total_clips += int(core["clips"])
        b_bytes_val = buckets.get("total_bytes")
        if isinstance(b_bytes_val, int):
            total_bucket_bytes += b_bytes_val

        if cdn_root is not None:
            _verify_language_files_on_disk(
                cdn_root=cdn_root,
                lang=lang,
                core_path=core_path,
                core_bytes=core_bytes,
                core_sha=core_sha,
                core_terms=int(core["terms"]),
                core_clips=int(core["clips"]),
                core_speakers=int(core["speakers"]),
                bloom_path=bloom_path,
                bloom_bytes=bloom_bytes,
                bloom_sha=bloom_sha,
                num_buckets=num_buckets,
                notices_rel=str(notices_rel) if notices_rel else None,
                verify_buckets=verify_buckets,
            )

    return {
        "schema_version": 1,
        "languages_count": len(seen_langs),
        "catalog_bytes": len(encoded),
        "total_core_bytes": total_core_bytes,
        "total_bucket_bytes": total_bucket_bytes,
        "total_core_terms": total_terms,
        "total_core_clips": total_clips,
    }


def _verify_language_files_on_disk(
    *,
    cdn_root: Path,
    lang: str,
    core_path: str,
    core_bytes: int,
    core_sha: str,
    core_terms: int,
    core_clips: int,
    core_speakers: int,
    bloom_path: str,
    bloom_bytes: int,
    bloom_sha: str,
    num_buckets: int,
    notices_rel: str | None,
    verify_buckets: bool,
) -> None:
    core_file = cdn_root / core_path
    if not core_file.is_file():
        raise CatalogValidationError(f"Missing core pack file: {core_file}")
    if core_file.stat().st_size != core_bytes:
        raise CatalogValidationError(f"Core pack size mismatch for {lang}")
    if sha256_file(core_file) != core_sha:
        raise CatalogValidationError(f"Core pack SHA-256 mismatch for {lang}")
    core_v = VpackVerifier.from_file(core_file)
    if core_v.header.flags != PackFlags.CORE or core_v.header.lang != lang:
        raise CatalogValidationError(
            f"Core pack header mismatch for {lang}: flags={core_v.header.flags} lang={core_v.header.lang}"
        )
    if (
        core_v.header.term_cnt != core_terms
        or core_v.header.clip_cnt != core_clips
        or core_v.header.spk_cnt != core_speakers
    ):
        raise CatalogValidationError(f"Core pack counts mismatch for {lang}")

    bloom_file = cdn_root / bloom_path
    if not bloom_file.is_file():
        raise CatalogValidationError(f"Missing bloom file: {bloom_file}")
    if bloom_file.stat().st_size != bloom_bytes:
        raise CatalogValidationError(f"Bloom size mismatch for {lang}")
    if sha256_file(bloom_file) != bloom_sha:
        raise CatalogValidationError(f"Bloom SHA-256 mismatch for {lang}")
    bloom = LanguageBloomFilter.read(bloom_file, lang=lang)

    if verify_buckets:
        buckets_dir = cdn_root / "v1" / lang / "b"
        if buckets_dir.is_dir():
            for bpath in sorted(buckets_dir.glob("*.vpack")):
                bhex = bpath.stem
                if not _BUCKET_HEX_RE.fullmatch(bhex):
                    raise CatalogValidationError(
                        f"Invalid bucket filename {bpath.name} for {lang}"
                    )
                if bpath.stat().st_size > MAX_BUCKET_BYTES:
                    raise CatalogValidationError(
                        f"Bucket {bpath} exceeds MAX_BUCKET_BYTES ({MAX_BUCKET_BYTES})"
                    )
                bv = VpackVerifier.from_file(bpath)
                if bv.header.flags != PackFlags.BUCKET or bv.header.lang != lang:
                    raise CatalogValidationError(f"Bucket header mismatch on {bpath}")
                for term in bv.all_terms():
                    expected_hex = bucket_hex(
                        bucket_id_for_hash(
                            compute_key_hash64(lang, term.canonical_key), num_buckets
                        ),
                        num_buckets,
                    )
                    if expected_hex != bhex:
                        raise CatalogValidationError(
                            f"Term {term.canonical_key!r} routed to {expected_hex}, found in {bhex} ({lang})"
                        )
                    if not bloom.might_contain_canonical(term.canonical_key):
                        raise CatalogValidationError(
                            f"Bloom false negative on {term.canonical_key!r} ({lang})"
                        )

    if notices_rel:
        notices_file = cdn_root / notices_rel
        if not notices_file.is_file():
            raise CatalogValidationError(f"Missing notices file: {notices_file}")
        notices_data = json.loads(notices_file.read_text(encoding="utf-8"))
        if not isinstance(notices_data, dict):
            raise CatalogValidationError(f"Malformed notices JSON: {notices_file}")
        for lic_row in notices_data.get("license_summary", []):
            if isinstance(lic_row, dict):
                lic_id = lic_row.get("license_id")
                if not isinstance(lic_id, int) or not (
                    0 <= lic_id <= MAX_ALLOWED_LICENSE_ID
                ):
                    raise CatalogValidationError(
                        f"Disallowed license_id in {notices_file}: {lic_id!r}"
                    )


def _discover_source_v1_dirs(
    source_dirs: list[Path],
) -> dict[str, tuple[Path, int | None]]:
    """Find all `v1/{lang}` directories across one or more build roots."""
    discovered: dict[str, tuple[Path, int | None]] = {}
    for root in source_dirs:
        v1_dir = root if root.name == "v1" else root / "v1"
        if not v1_dir.is_dir():
            continue

        # Load any existing catalog-v1.json hint for exact `num_buckets`.
        hinted_buckets: dict[str, int] = {}
        for cat_candidate in (v1_dir / "catalog-v1.json", root / "catalog-v1.json"):
            if cat_candidate.is_file():
                try:
                    raw = json.loads(cat_candidate.read_text(encoding="utf-8"))
                    for entry in raw.get("languages", []):
                        if isinstance(entry, dict) and entry.get("lang"):
                            nb = (entry.get("buckets") or {}).get("num_buckets")
                            if isinstance(nb, int) and _is_power_of_two(nb):
                                hinted_buckets[str(entry["lang"]).lower()] = nb
                except (OSError, ValueError):
                    pass

        for child in sorted(v1_dir.iterdir()):
            if not child.is_dir() or not _LANG_CODE_RE.fullmatch(child.name):
                continue
            lang = canonical_lang_code(child.name)
            core_pack = child / f"{lang}-core-v1.vpack"
            if not core_pack.is_file():
                # Support legacy root layout where core pack lived one directory up.
                legacy_core = root / f"{lang}-core-v1.vpack"
                if not legacy_core.is_file():
                    continue
            discovered[lang] = (child, hinted_buckets.get(lang))
    return discovered


def _infer_num_buckets(
    lang: str,
    bucket_files: list[Path],
    hinted: int | None,
    total_bucket_terms: int,
) -> int:
    if (
        hinted is not None
        and _is_power_of_two(hinted)
        and 1 <= hinted <= MAX_NUM_BUCKETS
    ):
        return hinted
    if not bucket_files:
        return bucket_count_for_catalog(
            total_bucket_terms, target_k=100, min_buckets=64
        )
    # Probe powers of 2 from 64..65536 to find the exact bucket count matching all bucket filenames.
    sample_bpath = bucket_files[0]
    sample_v = VpackVerifier.from_file(sample_bpath)
    sample_terms = sample_v.all_terms()
    if sample_terms:
        h64 = compute_key_hash64(lang, sample_terms[0].canonical_key)
        candidate_b = 64
        while candidate_b <= MAX_NUM_BUCKETS:
            if (
                bucket_hex(bucket_id_for_hash(h64, candidate_b), candidate_b)
                == sample_bpath.stem
            ):
                return candidate_b
            candidate_b *= 2
    return bucket_count_for_catalog(total_bucket_terms, target_k=100, min_buckets=64)


def _stage_asset(src: Path, dst: Path, copy_assets: bool) -> Path:
    if not copy_assets:
        return src
    if src.resolve() != dst.resolve():
        dst.parent.mkdir(parents=True, exist_ok=True)
        shutil.copy2(src, dst)
    return dst


def merge_catalog(
    source_dirs: list[Path],
    output_dir: Path,
    *,
    cdn_base_url: str = DEFAULT_CDN_BASE_URL,
    copy_assets: bool = True,
) -> dict[str, object]:
    """Assemble and strictly verify a unified multi-language CDN tree & `v1/catalog-v1.json`."""
    discovered = _discover_source_v1_dirs(source_dirs)
    if not discovered:
        raise CatalogValidationError(
            f"No built v1/<lang>/ packs found under {[str(p) for p in source_dirs]}"
        )

    out_v1 = output_dir / "v1"
    out_v1.mkdir(parents=True, exist_ok=True)

    entries: list[dict[str, object]] = []
    master_license_counts: dict[int, int] = {}
    master_languages_notices: list[dict[str, object]] = []

    for lang in sorted(discovered):
        src_lang_dir, hinted_buckets = discovered[lang]
        dst_lang_dir = out_v1 / lang
        dst_lang_dir.mkdir(parents=True, exist_ok=True)

        src_core = src_lang_dir / f"{lang}-core-v1.vpack"
        if not src_core.is_file():
            src_core = src_lang_dir.parent.parent / f"{lang}-core-v1.vpack"
        dst_core = _stage_asset(
            src_core, dst_lang_dir / f"{lang}-core-v1.vpack", copy_assets
        )

        core_v = VpackVerifier.from_file(dst_core)
        if core_v.header.flags != PackFlags.CORE or core_v.header.lang != lang:
            raise CatalogValidationError(
                f"Invalid core pack header for {lang} at {dst_core}"
            )

        src_bloom = src_lang_dir / "bloom-v1.bin"
        if not src_bloom.is_file():
            raise CatalogValidationError(
                f"Missing bloom-v1.bin for {lang} at {src_bloom}"
            )
        dst_bloom = _stage_asset(src_bloom, dst_lang_dir / "bloom-v1.bin", copy_assets)
        LanguageBloomFilter.read(dst_bloom, lang=lang)

        src_b_dir = src_lang_dir / "b"
        dst_b_dir = dst_lang_dir / "b"
        bucket_files = sorted(src_b_dir.glob("*.vpack")) if src_b_dir.is_dir() else []
        bucket_terms_total = bucket_clips_total = bucket_bytes_total = 0
        final_bucket_files: list[Path] = []
        for src_b in bucket_files:
            dst_b = _stage_asset(src_b, dst_b_dir / src_b.name, copy_assets)
            bv = VpackVerifier.from_file(dst_b)
            if bv.header.flags != PackFlags.BUCKET or bv.header.lang != lang:
                raise CatalogValidationError(f"Invalid bucket pack at {dst_b}")
            bucket_terms_total += bv.header.term_cnt
            bucket_clips_total += bv.header.clip_cnt
            bucket_bytes_total += dst_b.stat().st_size
            final_bucket_files.append(dst_b)

        num_buckets = _infer_num_buckets(
            lang, final_bucket_files, hinted_buckets, bucket_terms_total
        )

        src_notices = src_lang_dir / "THIRD_PARTY_AUDIO_NOTICES.json"
        if not src_notices.is_file():
            alt_notices = (
                src_lang_dir.parent.parent
                / f"{lang}-core-v1.THIRD_PARTY_AUDIO_NOTICES.json"
            )
            if alt_notices.is_file():
                src_notices = alt_notices
        if not src_notices.is_file():
            raise CatalogValidationError(
                f"Missing THIRD_PARTY_AUDIO_NOTICES.json for {lang}"
            )
        dst_notices = _stage_asset(
            src_notices, dst_lang_dir / "THIRD_PARTY_AUDIO_NOTICES.json", copy_assets
        )

        notices_obj = json.loads(dst_notices.read_text(encoding="utf-8"))
        for row in notices_obj.get("license_summary", []):
            if isinstance(row, dict) and isinstance(row.get("license_id"), int):
                lic_id = int(row["license_id"])
                master_license_counts[lic_id] = master_license_counts.get(
                    lic_id, 0
                ) + int(row.get("clip_count", 0))
        master_languages_notices.append(
            {
                "lang": lang,
                "notices_path": f"v1/{lang}/THIRD_PARTY_AUDIO_NOTICES.json",
                "total_clips": int(notices_obj.get("total_clips", 0)),
                "contributors_count": len(notices_obj.get("contributors", [])),
                "license_summary": notices_obj.get("license_summary", []),
            }
        )

        entries.append(
            {
                "lang": lang,
                "pack_rev": int(core_v.header.pack_rev),
                "core_pack": {
                    "path": f"v1/{lang}/{lang}-core-v1.vpack",
                    "bytes": dst_core.stat().st_size,
                    "sha256": sha256_file(dst_core),
                    "terms": core_v.header.term_cnt,
                    "clips": core_v.header.clip_cnt,
                    "speakers": core_v.header.spk_cnt,
                    "header_crc32c": f"0x{core_v.header.header_crc32c:08x}",
                },
                "buckets": {
                    "num_buckets": num_buckets,
                    "emitted_buckets": len(final_bucket_files),
                    "terms": bucket_terms_total,
                    "clips": bucket_clips_total,
                    "total_bytes": bucket_bytes_total,
                    "url_template": f"v1/{lang}/b/{{bucket_hex}}.vpack",
                },
                "bloom": {
                    "path": f"v1/{lang}/bloom-v1.bin",
                    "bytes": dst_bloom.stat().st_size,
                    "sha256": sha256_file(dst_bloom),
                },
                "notices": f"v1/{lang}/THIRD_PARTY_AUDIO_NOTICES.json",
            }
        )

    master_notices = {
        "schema_version": 1,
        "generated_at": datetime.now(timezone.utc).isoformat(),
        "collection_policy": {
            "audio_only_collection": True,
            "no_video_sync": True,
            "no_drm": True,
            "format_conversion_note": (
                "Standalone Ogg Opus clips normalized to -16.0 LUFS for uniform playback; "
                "no expressive modifications or adaptations."
            ),
        },
        "languages_count": len(master_languages_notices),
        "total_clips": sum(master_license_counts.values()),
        "license_summary": [
            {
                "spdx_id": ALLOWED_LICENSES[lic_id].spdx_id,
                "license_id": int(lic_id),
                "display_name": ALLOWED_LICENSES[lic_id].display_name,
                "legal_url": ALLOWED_LICENSES[lic_id].legal_url,
                "clip_count": master_license_counts[int(lic_id)],
            }
            for lic_id in LicenseId
            if int(lic_id) in master_license_counts
        ],
        "languages": master_languages_notices,
    }
    master_notices_path = out_v1 / "THIRD_PARTY_AUDIO_NOTICES.json"
    atomic_write_text(
        master_notices_path,
        json.dumps(master_notices, ensure_ascii=False, indent=2) + "\n",
    )

    manifest: dict[str, object] = {
        "schema_version": 1,
        "generated_at": datetime.now(timezone.utc).isoformat(),
        "cdn_base_url": cdn_base_url.rstrip("/"),
        "languages": sorted(entries, key=lambda item: str(item["lang"])),
    }

    validation_root = (
        output_dir
        if copy_assets
        or (len(source_dirs) == 1 and source_dirs[0].resolve() == output_dir.resolve())
        else None
    )
    summary = validate_catalog_manifest_parity(
        manifest,
        cdn_root=validation_root,
        verify_buckets=True,
    )

    catalog_path = out_v1 / "catalog-v1.json"
    atomic_write_text(
        catalog_path,
        json.dumps(manifest, ensure_ascii=False, indent=2) + "\n",
    )

    return {
        "catalog_path": str(catalog_path),
        "master_notices_path": str(master_notices_path),
        "cdn_base_url": manifest["cdn_base_url"],
        "languages": [str(e["lang"]) for e in manifest["languages"]],  # type: ignore[index]
        "validation": summary,
    }
