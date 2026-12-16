"""Multi-language CDN shard merger, `--min-terms` quality gate, and Zipf report emitter."""

from __future__ import annotations

import json
import shutil
from datetime import datetime, timezone
from pathlib import Path

from ops.pronunciation_ingest.bloom import LanguageBloomFilter
from ops.pronunciation_ingest.catalog_validation import (
    DEFAULT_CDN_BASE_URL,
    MAX_NUM_BUCKETS,
    CatalogValidationError,
    _is_power_of_two,
    _LANG_CODE_RE,
    find_lang_bloom_file,
    find_lang_core_pack,
    validate_catalog_manifest_parity,
    versioned_bloom_filename,
    versioned_core_filename,
)
from ops.pronunciation_ingest.dsp_cache import atomic_write_text
from ops.pronunciation_ingest.license_policy import (
    ALLOWED_LICENSES,
    CC_BY_SA_SHARE_ALIKE_NOTICE,
    CC_BY_WARRANTY_DISCLAIMER,
    LicenseId,
    build_collection_policy,
)
from ops.pronunciation_ingest.models import PackFlags
from ops.pronunciation_ingest.normalizer import (
    bucket_count_for_catalog,
    bucket_hex,
    bucket_id_for_hash,
    canonical_lang_code,
    compute_key_hash64,
)
from ops.pronunciation_ingest.vpack_reader import (
    HEADER_STRUCT,
    VPACK_MAGIC,
    VPACK_VERSION,
)
from ops.pronunciation_ingest.vpack_writer import VpackVerifier, sha256_file
from ops.pronunciation_ingest.zipf_metrics import (
    compute_cdn_zipf_report,
    write_zipf_coverage_report,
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
            core_pack = find_lang_core_pack(child, lang)
            if core_pack is None:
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
        return bucket_count_for_catalog(total_bucket_terms, target_k=80, min_buckets=64)

    max_bid = max(int(p.stem, 16) for p in bucket_files)
    stem_width = len(bucket_files[0].stem)
    samples = [bucket_files[0]]
    if len(bucket_files) > 1:
        samples.append(bucket_files[-1])

    sample_hashes: list[tuple[int, str]] = []
    for spath in samples:
        sv = VpackVerifier.from_file(spath)
        sterms = sv.all_terms()
        if sterms:
            sample_hashes.append(
                (compute_key_hash64(lang, sterms[0].canonical_key), spath.stem)
            )

    if sample_hashes:
        candidate_b = 64
        while candidate_b <= MAX_NUM_BUCKETS:
            if (
                candidate_b > max_bid
                and len(bucket_hex(0, candidate_b)) == stem_width
                and all(
                    bucket_hex(bucket_id_for_hash(h64, candidate_b), candidate_b)
                    == stem
                    for h64, stem in sample_hashes
                )
            ):
                return candidate_b
            candidate_b *= 2
    return bucket_count_for_catalog(total_bucket_terms, target_k=80, min_buckets=64)


def _fast_bucket_term_count(bucket_files: list[Path]) -> int:
    total = 0
    for bpath in bucket_files:
        with bpath.open("rb") as fh:
            hdr = fh.read(HEADER_STRUCT.size)
        if len(hdr) == HEADER_STRUCT.size:
            fields = HEADER_STRUCT.unpack(hdr)
            if fields[0] == VPACK_MAGIC and fields[1] == VPACK_VERSION:
                total += int(fields[5])
    return total


def _stage_asset(src: Path, dst: Path, copy_assets: bool) -> Path:
    if not copy_assets:
        return src
    if src.resolve() != dst.resolve():
        dst.parent.mkdir(parents=True, exist_ok=True)
        shutil.copy2(src, dst)
    return dst


def _load_existing_pack_revs(catalog_path: Path) -> dict[str, tuple[int, str, str]]:
    """Load `{lang: (pack_rev, core_sha256, bloom_sha256)}` from a prior catalog if present."""
    if not catalog_path.is_file():
        return {}
    try:
        raw = json.loads(catalog_path.read_text(encoding="utf-8"))
    except (OSError, ValueError):
        return {}
    out: dict[str, tuple[int, str, str]] = {}
    for entry in raw.get("languages", []):
        if not isinstance(entry, dict):
            continue
        lang = str(entry.get("lang") or "").strip().lower()
        rev = entry.get("pack_rev")
        core_sha = str((entry.get("core_pack") or {}).get("sha256") or "").lower()
        bloom_sha = str((entry.get("bloom") or {}).get("sha256") or "").lower()
        if lang and isinstance(rev, int) and not isinstance(rev, bool) and rev >= 1:
            out[lang] = (rev, core_sha, bloom_sha)
    return out


def merge_catalog(
    source_dirs: list[Path],
    output_dir: Path,
    *,
    cdn_base_url: str = DEFAULT_CDN_BASE_URL,
    copy_assets: bool = True,
    versioned_assets: bool = True,
    min_terms: int = 0,
    freqwords_dir: Path | None = None,
) -> dict[str, object]:
    """Assemble and strictly verify a unified multi-language CDN tree & `v1/catalog-v1.json`.

    When `copy_assets=True` and `versioned_assets=True` (default), stages content-hashed
    immutable filenames `{lang}-core-v1-{sha8}.vpack` and `bloom-v1-{sha8}.bin` while
    preserving `v1/{lang}/b/{bucket_hex}.vpack` compatibility and monotonic `pack_rev`.
    """
    if min_terms < 0:
        raise ValueError(f"min_terms must be >= 0, got {min_terms}")
    discovered = _discover_source_v1_dirs(source_dirs)
    if not discovered:
        raise CatalogValidationError(
            f"No built v1/<lang>/ packs found under {[str(p) for p in source_dirs]}"
        )

    out_v1 = output_dir / "v1"
    out_v1.mkdir(parents=True, exist_ok=True)
    existing_revs = _load_existing_pack_revs(out_v1 / "catalog-v1.json")

    entries: list[dict[str, object]] = []
    skipped_languages: list[dict[str, object]] = []
    merged_lang_dirs: dict[str, Path] = {}
    master_license_counts: dict[int, int] = {}
    master_languages_notices: list[dict[str, object]] = []

    for lang in sorted(discovered):
        src_lang_dir, hinted_buckets = discovered[lang]
        src_core = find_lang_core_pack(src_lang_dir, lang)
        if src_core is None:
            legacy_core = src_lang_dir.parent.parent / f"{lang}-core-v1.vpack"
            if not legacy_core.is_file():
                raise CatalogValidationError(f"Missing core pack for {lang}")
            src_core = legacy_core

        core_v = VpackVerifier.from_file(src_core)
        if core_v.header.flags != PackFlags.CORE or core_v.header.lang != lang:
            raise CatalogValidationError(
                f"Invalid core pack header for {lang} at {src_core}"
            )

        src_b_dir = src_lang_dir / "b"
        bucket_files = sorted(src_b_dir.glob("*.vpack")) if src_b_dir.is_dir() else []

        if min_terms > 0:
            est_stage2_terms = _fast_bucket_term_count(bucket_files)
            total_lang_terms = core_v.header.term_cnt + est_stage2_terms
            if total_lang_terms < min_terms:
                stale_dst_dir = out_v1 / lang
                if (
                    copy_assets
                    and stale_dst_dir.is_dir()
                    and stale_dst_dir.resolve() != src_lang_dir.resolve()
                ):
                    shutil.rmtree(stale_dst_dir)
                stale_quality = output_dir / f"{lang}-quality-report.json"
                if (
                    copy_assets
                    and stale_quality.is_file()
                    and stale_quality.resolve()
                    != (src_lang_dir / f"{lang}-quality-report.json").resolve()
                    and stale_quality.resolve()
                    != (
                        src_lang_dir.parent.parent / f"{lang}-quality-report.json"
                    ).resolve()
                ):
                    stale_quality.unlink(missing_ok=True)
                skipped_languages.append(
                    {
                        "lang": lang,
                        "core_terms": core_v.header.term_cnt,
                        "stage2_terms": est_stage2_terms,
                        "total_terms": total_lang_terms,
                        "reason": f"below_min_terms:{total_lang_terms}<{min_terms}",
                    }
                )
                continue

        dst_lang_dir = out_v1 / lang
        if copy_assets:
            dst_lang_dir.mkdir(parents=True, exist_ok=True)

        core_sha = sha256_file(src_core)
        core_fname = (
            versioned_core_filename(lang, core_sha)
            if (copy_assets and versioned_assets)
            else src_core.name
        )
        dst_core = _stage_asset(src_core, dst_lang_dir / core_fname, copy_assets)
        if copy_assets:
            for stale_core in dst_lang_dir.glob(f"{lang}-core-v1*.vpack"):
                if stale_core.name != dst_core.name:
                    stale_core.unlink(missing_ok=True)

        src_bloom = find_lang_bloom_file(src_lang_dir)
        if src_bloom is None:
            raise CatalogValidationError(
                f"Missing bloom-v1.bin for {lang} under {src_lang_dir}"
            )
        bloom_sha = sha256_file(src_bloom)
        bloom_fname = (
            versioned_bloom_filename(bloom_sha)
            if (copy_assets and versioned_assets)
            else src_bloom.name
        )
        dst_bloom = _stage_asset(src_bloom, dst_lang_dir / bloom_fname, copy_assets)
        if copy_assets:
            for stale_bloom in dst_lang_dir.glob("bloom-v1*.bin"):
                if stale_bloom.name != dst_bloom.name:
                    stale_bloom.unlink(missing_ok=True)
        LanguageBloomFilter.read(dst_bloom, lang=lang)

        dst_b_dir = dst_lang_dir / "b"
        if copy_assets and dst_b_dir.is_dir():
            for stale in dst_b_dir.glob("*.vpack"):
                stale.unlink(missing_ok=True)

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
        src_quality = src_lang_dir / f"{lang}-quality-report.json"
        if not src_quality.is_file():
            alt_q = src_lang_dir.parent.parent / f"{lang}-quality-report.json"
            if alt_q.is_file():
                src_quality = alt_q
        if src_quality.is_file():
            _stage_asset(
                src_quality, output_dir / f"{lang}-quality-report.json", copy_assets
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

        pack_rev = int(core_v.header.pack_rev)
        prev_meta = existing_revs.get(lang)
        if prev_meta is not None:
            prev_rev, prev_core_sha, prev_bloom_sha = prev_meta
            if (core_sha, bloom_sha) != (prev_core_sha, prev_bloom_sha) and (
                pack_rev <= prev_rev
            ):
                pack_rev = prev_rev + 1
            elif pack_rev < prev_rev:
                pack_rev = prev_rev

        merged_lang_dirs[lang] = dst_lang_dir if copy_assets else src_lang_dir
        entries.append(
            {
                "lang": lang,
                "pack_rev": pack_rev,
                "core_pack": {
                    "path": f"v1/{lang}/{dst_core.name}",
                    "bytes": dst_core.stat().st_size,
                    "sha256": core_sha,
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
                    "path": f"v1/{lang}/{dst_bloom.name}",
                    "bytes": dst_bloom.stat().st_size,
                    "sha256": bloom_sha,
                },
                "notices": f"v1/{lang}/THIRD_PARTY_AUDIO_NOTICES.json",
            }
        )

    if not entries:
        raise CatalogValidationError(
            f"No built languages met --min-terms {min_terms} "
            f"(skipped={len(skipped_languages)})"
        )

    master_notices = {
        "schema_version": 1,
        "generated_at": datetime.now(timezone.utc).isoformat(),
        "collection_policy": build_collection_policy(),
        "warranty_disclaimer": CC_BY_WARRANTY_DISCLAIMER,
        "share_alike_notice": CC_BY_SA_SHARE_ALIKE_NOTICE,
        "languages_count": len(master_languages_notices),
        "total_clips": sum(master_license_counts.values()),
        "license_summary": [
            {
                "spdx_id": ALLOWED_LICENSES[lic_id].spdx_id,
                "license_id": int(lic_id),
                "display_name": ALLOWED_LICENSES[lic_id].display_name,
                "legal_url": ALLOWED_LICENSES[lic_id].legal_url,
                "share_alike": ALLOWED_LICENSES[lic_id].share_alike,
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
        manifest, cdn_root=validation_root, verify_buckets=True
    )

    catalog_path = out_v1 / "catalog-v1.json"
    atomic_write_text(
        catalog_path, json.dumps(manifest, ensure_ascii=False, indent=2) + "\n"
    )

    result: dict[str, object] = {
        "catalog_path": str(catalog_path),
        "master_notices_path": str(master_notices_path),
        "cdn_base_url": manifest["cdn_base_url"],
        "languages": [str(e["lang"]) for e in manifest["languages"]],  # type: ignore[index]
        "skipped_languages": skipped_languages,
        "validation": summary,
    }

    if freqwords_dir is not None:
        zipf_report = compute_cdn_zipf_report(
            output_dir,
            freqwords_dir=freqwords_dir,
            lang_dirs=merged_lang_dirs,
        )
        # Emit OUTSIDE `v1/` so Bunny CDN only receives pure production audio/catalog/notices!
        zipf_report_path = output_dir / "zipf-coverage-report.json"
        write_zipf_coverage_report(zipf_report_path, zipf_report)
        result["zipf_report_path"] = str(zipf_report_path)
        result["zipf_summary"] = zipf_report["summary"]

    return result
