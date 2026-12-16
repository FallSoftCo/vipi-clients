"""Fast Zipf token-mass coverage benchmarking for built Vipi pronunciation packs.

Reads ONLY `.vpack` headers, Term Index tables, and String Pools (skipping audio blobs)
plus `VBF1` Bloom filters, allowing all 65 languages to be benchmarked in < 2 seconds
against `hermitdave/FrequencyWords` token counts at Top-100, Top-500, Top-1,000,
Top-3,000, Top-10,000, and Full-50k tiers.
"""

from __future__ import annotations

import json
from datetime import datetime, timezone
from pathlib import Path

from ops.pronunciation_ingest.bloom import LanguageBloomFilter
from ops.pronunciation_ingest.catalog_validation import (
    find_lang_bloom_file,
    find_lang_core_pack,
)
from ops.pronunciation_ingest.dsp_cache import atomic_write_text
from ops.pronunciation_ingest.normalizer import canonical_lang_code, normalize_term
from ops.pronunciation_ingest.quality_metrics import (
    QUALITY_BUCKETS,
    find_language_quality_report,
    summarize_quality_report_with_zipf,
)
from ops.pronunciation_ingest.sources.lang_catalog import VIPI_TO_FREQWORDS_CODE
from ops.pronunciation_ingest.vpack_reader import (
    HEADER_STRUCT,
    TERM_STRUCT,
    VPACK_MAGIC,
    VPACK_VERSION,
)

ZIPF_TIERS: tuple[tuple[str, int], ...] = (
    ("top_100", 100),
    ("top_500", 500),
    ("top_1000", 1000),
    ("top_3000", 3000),
    ("top_10000", 10000),
    ("full_50k", 50000),
)


def read_vpack_canonical_keys(pack_path: Path) -> tuple[str, int, set[str]]:
    """Fast-read `(lang, file_bytes, canonical_keys)` without scanning audio blobs."""
    file_bytes = pack_path.stat().st_size
    with pack_path.open("rb") as fh:
        hdr_raw = fh.read(HEADER_STRUCT.size)
        if len(hdr_raw) < HEADER_STRUCT.size:
            raise ValueError(f"Truncated .vpack header: {pack_path}")
        (
            magic,
            version,
            _flags,
            lang_raw,
            _pack_rev,
            term_cnt,
            _clip_cnt,
            _spk_cnt,
            term_off,
            _clip_off,
            _spk_off,
            str_off,
            blob_off,
            total_bytes,
            _crc,
        ) = HEADER_STRUCT.unpack(hdr_raw)
        if magic != VPACK_MAGIC or version != VPACK_VERSION:
            raise ValueError(f"Invalid .vpack magic/version in {pack_path}")
        if total_bytes != file_bytes or blob_off > file_bytes:
            raise ValueError(f"Corrupt .vpack section bounds in {pack_path}")
        lang = lang_raw.split(b"\x00", 1)[0].decode("ascii")
        if term_cnt == 0:
            return lang, file_bytes, set()
        fh.seek(0)
        prefix = fh.read(blob_off)

    mv = memoryview(prefix)
    keys: set[str] = set()
    for idx in range(term_cnt):
        off = term_off + idx * TERM_STRUCT.size
        _h64, key_off, key_len = TERM_STRUCT.unpack_from(mv, off)[:3]
        start = str_off + key_off
        end = start + key_len
        if end <= blob_off and key_len > 0:
            keys.add(bytes(mv[start:end]).decode("utf-8"))
    return lang, file_bytes, keys


def _count_stage2_bucket_terms(lang_dir: Path) -> tuple[int, int]:
    """Sum `(stage2_terms, emitted_buckets)` from 64-byte bucket `.vpack` headers."""
    b_dir = lang_dir / "b"
    if not b_dir.is_dir():
        return 0, 0
    total_terms = 0
    emitted = 0
    for bpath in b_dir.glob("*.vpack"):
        with bpath.open("rb") as fh:
            hdr_raw = fh.read(HEADER_STRUCT.size)
        if len(hdr_raw) < HEADER_STRUCT.size:
            continue
        fields = HEADER_STRUCT.unpack(hdr_raw)
        if fields[0] == VPACK_MAGIC and fields[1] == VPACK_VERSION:
            total_terms += int(fields[5])
            emitted += 1
    return total_terms, emitted


def find_freqwords_file(lang: str, freqwords_dir: Path | None) -> Path | None:
    """Locate a cached FrequencyWords `*_50k.txt` or `*_full.txt` file under `freqwords_dir`."""
    if freqwords_dir is None or not freqwords_dir.is_dir():
        return None
    canon_lang = canonical_lang_code(lang)
    fw_code = VIPI_TO_FREQWORDS_CODE.get(canon_lang)
    names: list[str] = []
    for suffix in ("50k", "full"):
        for code in (canon_lang, fw_code):
            if code:
                fname = f"{code}_{suffix}.txt"
                if fname not in names:
                    names.append(fname)
    for base in (freqwords_dir, freqwords_dir / "freqwords"):
        for name in names:
            cand = base / name
            if cand.is_file() and cand.stat().st_size > 0:
                return cand
    return None


def load_frequency_counts(path: Path, lang: str) -> list[tuple[str, float]]:
    """Load `(canonical_key, raw_count)` sorted descending for exact token-mass metrics."""
    canon_lang = canonical_lang_code(lang)
    counts: dict[str, float] = {}
    with path.open("r", encoding="utf-8", errors="replace") as fh:
        for line_no, raw_line in enumerate(fh):
            line = raw_line.strip()
            if not line or line.startswith("#"):
                continue
            parts = line.split("\t") if "\t" in line else line.rsplit(" ", 1)
            if len(parts) < 2:
                continue
            tok_raw, val_raw = parts[0].strip(), parts[1].strip()
            if line_no == 0 and tok_raw.lower() in ("word", "term", "token"):
                continue
            try:
                val = float(val_raw)
            except ValueError:
                continue
            if val <= 0.0:
                continue
            key = normalize_term(tok_raw, canon_lang)
            if not key or len(key.split()) != 1:
                continue
            counts[key] = counts.get(key, 0.0) + val

    ranked = sorted(counts.items(), key=lambda kv: (-kv[1], kv[0]))
    return ranked


def compute_language_zipf_coverage(
    lang: str,
    lang_dir: Path,
    *,
    freqwords_dir: Path | None = None,
    freqwords_path: Path | None = None,
    top_missed: int = 15,
) -> dict[str, object]:
    """Compute exact token-mass weighted Zipf coverage for one built `v1/{lang}` pack."""
    canon_lang = canonical_lang_code(lang)
    core_path = find_lang_core_pack(lang_dir, canon_lang)
    if core_path is None:
        raise FileNotFoundError(
            f"Missing core pack for {canon_lang}: {lang_dir / f'{canon_lang}-core-v1.vpack'}"
        )

    _hdr_lang, core_bytes, core_keys = read_vpack_canonical_keys(core_path)
    stage2_terms, emitted_buckets = _count_stage2_bucket_terms(lang_dir)

    bloom_path = find_lang_bloom_file(lang_dir)
    bloom: LanguageBloomFilter | None = None
    bloom_bytes = 0
    if bloom_path is not None and bloom_path.is_file():
        bloom_bytes = bloom_path.stat().st_size
        bloom = LanguageBloomFilter.read(bloom_path, lang=canon_lang)

    quality_path = find_language_quality_report(canon_lang, lang_dir)
    fw_file = freqwords_path or find_freqwords_file(canon_lang, freqwords_dir)
    if fw_file is None or not fw_file.is_file():
        quality_bd = (
            summarize_quality_report_with_zipf(quality_path) if quality_path else None
        )
        return {
            "lang": canon_lang,
            "core_terms": len(core_keys),
            "core_bytes": core_bytes,
            "stage2_terms": stage2_terms,
            "emitted_buckets": emitted_buckets,
            "bloom_bytes": bloom_bytes,
            "has_freqwords": False,
            "tiers": {},
            "missed_head_words": [],
            "missed_core_head_words": [],
            "quality_breakdown": quality_bd,
        }

    ranked = load_frequency_counts(fw_file, canon_lang)
    quality_bd = (
        summarize_quality_report_with_zipf(quality_path, ranked_freq_counts=ranked)
        if quality_path
        else None
    )
    total_mass_all = sum(cnt for _, cnt in ranked)

    # Precompute membership once across the frequency vocabulary for O(N) tier slicing.
    in_core_flags = [w in core_keys for w, _ in ranked]
    in_total_flags = [
        in_core
        or (bloom is not None and bloom.might_contain_canonical(w, lang=canon_lang))
        for (w, _), in_core in zip(ranked, in_core_flags, strict=True)
    ]

    tiers: dict[str, dict[str, object]] = {}
    for label, limit in ZIPF_TIERS:
        n_slice = min(limit, len(ranked))
        if n_slice == 0:
            tiers[label] = {
                "tier_words": 0,
                "core_words": 0,
                "core_plus_stage2_words": 0,
                "core_type_pct": 0.0,
                "core_plus_stage2_type_pct": 0.0,
                "core_token_mass_pct": 0.0,
                "core_plus_stage2_token_mass_pct": 0.0,
            }
            continue

        tier_mass = 0.0
        core_mass = 0.0
        total_mass = 0.0
        core_hits = 0
        total_hits = 0
        for idx in range(n_slice):
            cnt = ranked[idx][1]
            tier_mass += cnt
            if in_core_flags[idx]:
                core_hits += 1
                core_mass += cnt
            if in_total_flags[idx]:
                total_hits += 1
                total_mass += cnt

        tiers[label] = {
            "tier_words": n_slice,
            "core_words": core_hits,
            "core_plus_stage2_words": total_hits,
            "core_type_pct": round((core_hits / n_slice) * 100.0, 2),
            "core_plus_stage2_type_pct": round((total_hits / n_slice) * 100.0, 2),
            "core_token_mass_pct": round((core_mass / tier_mass) * 100.0, 2)
            if tier_mass > 0.0
            else 0.0,
            "core_plus_stage2_token_mass_pct": round(
                (total_mass / tier_mass) * 100.0, 2
            )
            if tier_mass > 0.0
            else 0.0,
        }

    missed_head: list[dict[str, object]] = []
    missed_core_head: list[dict[str, object]] = []
    for rank_idx, ((word, cnt), in_core, in_total) in enumerate(
        zip(ranked, in_core_flags, in_total_flags, strict=True), start=1
    ):
        share = round((cnt / total_mass_all) * 100.0, 4) if total_mass_all > 0 else 0.0
        if not in_total and len(missed_head) < top_missed:
            missed_head.append(
                {"rank": rank_idx, "word": word, "count": cnt, "token_share_pct": share}
            )
        if not in_core and len(missed_core_head) < top_missed:
            missed_core_head.append(
                {"rank": rank_idx, "word": word, "count": cnt, "token_share_pct": share}
            )
        if len(missed_head) >= top_missed and len(missed_core_head) >= top_missed:
            break

    return {
        "lang": canon_lang,
        "core_terms": len(core_keys),
        "core_bytes": core_bytes,
        "stage2_terms": stage2_terms,
        "emitted_buckets": emitted_buckets,
        "bloom_bytes": bloom_bytes,
        "has_freqwords": True,
        "freqwords_vocab_size": len(ranked),
        "tiers": tiers,
        "missed_head_words": missed_head,
        "missed_core_head_words": missed_core_head,
        "quality_breakdown": quality_bd,
    }


def compute_cdn_zipf_report(
    cdn_root: Path,
    *,
    freqwords_dir: Path | None = None,
    langs: list[str] | None = None,
    lang_dirs: dict[str, Path] | None = None,
    top_missed: int = 15,
) -> dict[str, object]:
    """Benchmark Zipf token-mass coverage across all built languages under `cdn_root`."""
    discovered: dict[str, Path] = {}
    if lang_dirs is not None:
        discovered = {canonical_lang_code(k): v for k, v in lang_dirs.items()}
    else:
        v1_dir = cdn_root if cdn_root.name == "v1" else cdn_root / "v1"
        if v1_dir.is_dir():
            for child in sorted(v1_dir.iterdir()):
                if not child.is_dir():
                    continue
                if find_lang_core_pack(child, child.name) is not None:
                    discovered[canonical_lang_code(child.name)] = child

    target_langs = (
        [canonical_lang_code(x) for x in langs if canonical_lang_code(x) in discovered]
        if langs
        else sorted(discovered)
    )

    per_lang: dict[str, dict[str, object]] = {}
    for lang in target_langs:
        per_lang[lang] = compute_language_zipf_coverage(
            lang,
            discovered[lang],
            freqwords_dir=freqwords_dir,
            top_missed=top_missed,
        )

    scored_rows = [row for row in per_lang.values() if row.get("has_freqwords")]

    def _mean_tier(tier_name: str, metric: str) -> float:
        if not scored_rows:
            return 0.0
        vals = [
            float(row["tiers"][tier_name][metric])  # type: ignore[index]
            for row in scored_rows
            if tier_name in row["tiers"]  # type: ignore[operator]
        ]
        return round(sum(vals) / len(vals), 2) if vals else 0.0

    quality_rows = [
        row["quality_breakdown"]
        for row in per_lang.values()
        if isinstance(row.get("quality_breakdown"), dict)
    ]
    total_q_counts: dict[str, int] = {b: 0 for b in QUALITY_BUCKETS}
    top1k_studio_vals: list[float] = []
    top1k_non_studio_vals: list[float] = []
    for qrow in quality_rows:
        counts_obj = qrow.get("counts")  # type: ignore[union-attr]
        if isinstance(counts_obj, dict):
            for b in QUALITY_BUCKETS:
                total_q_counts[b] += int(counts_obj.get(b, 0))
        t1k = qrow.get("top_1000_zipf_mass_pct")  # type: ignore[union-attr]
        if isinstance(t1k, dict):
            top1k_studio_vals.append(float(t1k.get("isolated_fullband_studio", 0.0)))
            top1k_non_studio_vals.append(float(t1k.get("non_studio_total", 0.0)))
    total_q_terms = sum(total_q_counts.values())
    total_q_pct = {
        b: round((total_q_counts[b] / total_q_terms) * 100.0, 2)
        if total_q_terms
        else 0.0
        for b in QUALITY_BUCKETS
    }

    summary = {
        "languages_evaluated": len(per_lang),
        "languages_with_freqwords": len(scored_rows),
        "languages_with_quality_report": len(quality_rows),
        "total_core_terms": sum(int(r["core_terms"]) for r in per_lang.values()),
        "total_stage2_terms": sum(int(r["stage2_terms"]) for r in per_lang.values()),
        "mean_core_top_1000_mass_pct": _mean_tier("top_1000", "core_token_mass_pct"),
        "mean_total_top_1000_mass_pct": _mean_tier(
            "top_1000", "core_plus_stage2_token_mass_pct"
        ),
        "mean_core_full_50k_mass_pct": _mean_tier("full_50k", "core_token_mass_pct"),
        "mean_total_full_50k_mass_pct": _mean_tier(
            "full_50k", "core_plus_stage2_token_mass_pct"
        ),
        "total_terms_by_quality_bucket": total_q_counts,
        "total_terms_pct_by_quality_bucket": total_q_pct,
        "mean_top_1000_isolated_fullband_studio_mass_pct": round(
            sum(top1k_studio_vals) / len(top1k_studio_vals), 2
        )
        if top1k_studio_vals
        else 0.0,
        "mean_top_1000_non_studio_mass_pct": round(
            sum(top1k_non_studio_vals) / len(top1k_non_studio_vals), 2
        )
        if top1k_non_studio_vals
        else 0.0,
    }

    return {
        "schema_version": 1,
        "generated_at": datetime.now(timezone.utc).isoformat(),
        "cdn_root": str(cdn_root),
        "freqwords_dir": str(freqwords_dir) if freqwords_dir else None,
        "summary": summary,
        "languages": per_lang,
    }


def write_zipf_coverage_report(output_path: Path, report: dict[str, object]) -> Path:
    """Atomically persist a Zipf coverage report JSON file."""
    return atomic_write_text(
        output_path, json.dumps(report, ensure_ascii=False, indent=2) + "\n"
    )
