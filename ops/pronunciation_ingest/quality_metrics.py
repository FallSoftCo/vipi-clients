"""Explicit studio-quality vs. non-studio quality coverage metrics per language & CDN.

Splits every packed term's primary clip (`entry.clips[0]`) into four explicit buckets:
- `isolated_fullband_studio`: `!CV_EXTRACTED` and `acoustic_studio_score >= 0.55`
- `isolated_non_studio`:      `!CV_EXTRACTED` and `acoustic_studio_score < 0.55`
- `extracted_fullband`:       `CV_EXTRACTED`  and `acoustic_studio_score >= 0.55`
- `extracted_non_studio`:     `CV_EXTRACTED`  and `acoustic_studio_score < 0.55`

Persists `{lang}-quality-report.json` alongside built packs so `merge-catalog` and
`zipf-report` compute both term counts/% and Top-1,000 Zipf token mass % covered by
true fullband studio audio vs. non-studio audio across all 65 languages.
"""

from __future__ import annotations

import json
from pathlib import Path

from ops.pronunciation_ingest.dsp_cache import (
    CONDITION_CACHE_VERSION,
    atomic_write_text,
)
from ops.pronunciation_ingest.models import ClipFlags, ConditionedClip, TermEntry
from ops.pronunciation_ingest.normalizer import canonical_lang_code

QUALITY_REPORT_SCHEMA_VERSION = 1
FULLBAND_STUDIO_THRESHOLD = 0.55
QUALITY_BUCKETS: tuple[str, ...] = (
    "isolated_fullband_studio",
    "isolated_non_studio",
    "extracted_fullband",
    "extracted_non_studio",
)
NON_STUDIO_BUCKETS: tuple[str, ...] = (
    "isolated_non_studio",
    "extracted_fullband",
    "extracted_non_studio",
)


def classify_clip_quality_bucket(
    clip: ConditionedClip, *, threshold: float = FULLBAND_STUDIO_THRESHOLD
) -> str:
    """Classify one primary `ConditionedClip` into the 4 explicit studio/non-studio buckets."""
    is_cv = ClipFlags.CV_EXTRACTED in clip.clip_flags
    is_fullband = float(clip.quality_score) >= threshold
    if not is_cv:
        return "isolated_fullband_studio" if is_fullband else "isolated_non_studio"
    return "extracted_fullband" if is_fullband else "extracted_non_studio"


def _pct_map(counts: dict[str, int], total: int) -> dict[str, float]:
    if total <= 0:
        return {b: 0.0 for b in QUALITY_BUCKETS}
    return {b: round((counts[b] / total) * 100.0, 2) for b in QUALITY_BUCKETS}


def compute_tier_zipf_mass_by_bucket(
    term_to_bucket: dict[str, str],
    ranked_freq_counts: list[tuple[str, float]],
    *,
    tier_limit: int = 1000,
) -> dict[str, float]:
    """Compute exact token-mass % within Top-N FrequencyWords split by quality bucket."""
    n_slice = min(tier_limit, len(ranked_freq_counts))
    if n_slice <= 0:
        return {
            **{b: 0.0 for b in QUALITY_BUCKETS},
            "total_covered": 0.0,
            "non_studio_total": 0.0,
        }
    tier_mass = 0.0
    bucket_mass: dict[str, float] = {b: 0.0 for b in QUALITY_BUCKETS}
    for idx in range(n_slice):
        word, cnt = ranked_freq_counts[idx]
        tier_mass += cnt
        bkt = term_to_bucket.get(word)
        if bkt in bucket_mass:
            bucket_mass[bkt] += cnt
    if tier_mass <= 0.0:
        return {
            **{b: 0.0 for b in QUALITY_BUCKETS},
            "total_covered": 0.0,
            "non_studio_total": 0.0,
        }
    out = {b: round((bucket_mass[b] / tier_mass) * 100.0, 2) for b in QUALITY_BUCKETS}
    non_studio = sum(bucket_mass[b] for b in NON_STUDIO_BUCKETS)
    total_cov = sum(bucket_mass.values())
    out["total_covered"] = round((total_cov / tier_mass) * 100.0, 2)
    out["non_studio_total"] = round((non_studio / tier_mass) * 100.0, 2)
    return out


def build_language_quality_report(
    lang: str,
    core_terms: list[TermEntry],
    long_tail_terms: list[TermEntry],
    *,
    ranked_freq_counts: list[tuple[str, float]] | None = None,
) -> tuple[dict[str, object], dict[str, object]]:
    """Build `(full_disk_report, concise_summary)` for all packed Core + Stage 2 terms."""
    canon = canonical_lang_code(lang)
    core_by_bkt: dict[str, list[str]] = {b: [] for b in QUALITY_BUCKETS}
    stage2_by_bkt: dict[str, list[str]] = {b: [] for b in QUALITY_BUCKETS}
    term_to_bucket: dict[str, str] = {}
    scores: list[float] = []

    for entry in core_terms:
        if not entry.clips or entry.canonical_key in term_to_bucket:
            continue
        primary = entry.clips[0]
        bkt = classify_clip_quality_bucket(primary)
        term_to_bucket[entry.canonical_key] = bkt
        core_by_bkt[bkt].append(entry.canonical_key)
        scores.append(float(primary.quality_score))

    for entry in long_tail_terms:
        if not entry.clips or entry.canonical_key in term_to_bucket:
            continue
        primary = entry.clips[0]
        bkt = classify_clip_quality_bucket(primary)
        term_to_bucket[entry.canonical_key] = bkt
        stage2_by_bkt[bkt].append(entry.canonical_key)
        scores.append(float(primary.quality_score))

    core_counts = {b: len(core_by_bkt[b]) for b in QUALITY_BUCKETS}
    total_counts = {
        b: len(core_by_bkt[b]) + len(stage2_by_bkt[b]) for b in QUALITY_BUCKETS
    }
    core_total = sum(core_counts.values())
    stage2_total = sum(len(stage2_by_bkt[b]) for b in QUALITY_BUCKETS)
    total_terms = core_total + stage2_total

    median_score = 0.0
    if scores:
        ordered_scores = sorted(scores)
        mid = len(ordered_scores) // 2
        median_score = round(
            ordered_scores[mid]
            if len(ordered_scores) % 2 == 1
            else 0.5 * (ordered_scores[mid - 1] + ordered_scores[mid]),
            4,
        )

    studio_n = total_counts["isolated_fullband_studio"]
    non_studio_n = sum(total_counts[b] for b in NON_STUDIO_BUCKETS)
    summary: dict[str, object] = {
        "lang": canon,
        "dsp_version": CONDITION_CACHE_VERSION,
        "studio_score_threshold": FULLBAND_STUDIO_THRESHOLD,
        "total_terms": total_terms,
        "core_terms": core_total,
        "stage2_terms": stage2_total,
        "median_acoustic_studio_score": median_score,
        "counts": total_counts,
        "pct": _pct_map(total_counts, total_terms),
        "core_counts": core_counts,
        "core_pct": _pct_map(core_counts, core_total),
        "studio_total_terms": studio_n,
        "studio_total_pct": round((studio_n / total_terms) * 100.0, 2)
        if total_terms
        else 0.0,
        "non_studio_total_terms": non_studio_n,
        "non_studio_total_pct": round((non_studio_n / total_terms) * 100.0, 2)
        if total_terms
        else 0.0,
    }
    if ranked_freq_counts:
        summary["top_100_zipf_mass_pct"] = compute_tier_zipf_mass_by_bucket(
            term_to_bucket, ranked_freq_counts, tier_limit=100
        )
        summary["top_1000_zipf_mass_pct"] = compute_tier_zipf_mass_by_bucket(
            term_to_bucket, ranked_freq_counts, tier_limit=1000
        )
        summary["full_50k_zipf_mass_pct"] = compute_tier_zipf_mass_by_bucket(
            term_to_bucket, ranked_freq_counts, tier_limit=50000
        )

    full_report: dict[str, object] = {
        "schema_version": QUALITY_REPORT_SCHEMA_VERSION,
        **summary,
        "core_terms_by_bucket": core_by_bkt,
        "stage2_terms_by_bucket": stage2_by_bkt,
    }
    return full_report, summary


def write_language_quality_report(path: Path, report: dict[str, object]) -> Path:
    """Atomically write `{lang}-quality-report.json` to disk."""
    return atomic_write_text(
        path, json.dumps(report, ensure_ascii=False, separators=(",", ":")) + "\n"
    )


def find_language_quality_report(lang: str, lang_dir: Path) -> Path | None:
    """Locate persisted `{lang}-quality-report.json` inside `lang_dir` or CDN root."""
    canon = canonical_lang_code(lang)
    fname = f"{canon}-quality-report.json"
    for cand in (lang_dir / fname, lang_dir.parent.parent / fname):
        if cand.is_file() and cand.stat().st_size > 0:
            return cand
    return None


def summarize_quality_report_with_zipf(
    report_path: Path,
    ranked_freq_counts: list[tuple[str, float]] | None = None,
) -> dict[str, object] | None:
    """Load persisted `{lang}-quality-report.json` and enrich with exact Zipf mass %."""
    try:
        raw = json.loads(report_path.read_text(encoding="utf-8"))
    except (OSError, ValueError):
        return None
    if not isinstance(raw, dict):
        return None

    core_map = raw.get("core_terms_by_bucket")
    stage2_map = raw.get("stage2_terms_by_bucket")
    term_to_bucket: dict[str, str] = {}
    if isinstance(core_map, dict):
        for bkt in QUALITY_BUCKETS:
            words = core_map.get(bkt)
            if isinstance(words, list):
                for w in words:
                    if isinstance(w, str) and w:
                        term_to_bucket[w] = bkt
    if isinstance(stage2_map, dict):
        for bkt in QUALITY_BUCKETS:
            words = stage2_map.get(bkt)
            if isinstance(words, list):
                for w in words:
                    if isinstance(w, str) and w and w not in term_to_bucket:
                        term_to_bucket[w] = bkt

    concise = {
        k: v
        for k, v in raw.items()
        if k not in ("schema_version", "core_terms_by_bucket", "stage2_terms_by_bucket")
    }
    if ranked_freq_counts and term_to_bucket:
        concise["top_100_zipf_mass_pct"] = compute_tier_zipf_mass_by_bucket(
            term_to_bucket, ranked_freq_counts, tier_limit=100
        )
        concise["top_1000_zipf_mass_pct"] = compute_tier_zipf_mass_by_bucket(
            term_to_bucket, ranked_freq_counts, tier_limit=1000
        )
        concise["full_50k_zipf_mass_pct"] = compute_tier_zipf_mass_by_bucket(
            term_to_bucket, ranked_freq_counts, tier_limit=50000
        )
    return concise
