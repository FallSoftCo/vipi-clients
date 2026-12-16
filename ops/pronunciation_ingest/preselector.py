"""Metadata-first frequency-prioritized pre-selection & resumable crawl caching.

Ranks license-verified pronunciation candidates BEFORE downloading remote audio so
large languages (e.g. 440K French LL, 881K Dutch Commons) download ONLY the highest-value
conversational clips needed for Stage 1 Core Packs (<= 5,500 terms) + Stage 2 buckets.
"""

from __future__ import annotations

import json
import math
from dataclasses import dataclass
from pathlib import Path

from ops.pronunciation_ingest.dsp_cache import atomic_write_text
from ops.pronunciation_ingest.freq_ranker import SurfaceFrequencyRanker
from ops.pronunciation_ingest.license_policy import LicenseId
from ops.pronunciation_ingest.models import AudioCandidate
from ops.pronunciation_ingest.normalizer import canonical_lang_code
from ops.pronunciation_ingest.script_filter import is_native_script_term
from ops.pronunciation_ingest.selector import (
    KNOWN_PROLIFIC_ANCHORS,
    PIPER_VOICE_AFFINITY,
    is_synthetic_bulk_speaker,
)
from ops.pronunciation_ingest.sources.http_client import PoliteHttpClient
from ops.pronunciation_ingest.sources.lang_catalog import VIPI_TO_FREQWORDS_CODE

FREQWORDS_RAW_BASE = (
    "https://raw.githubusercontent.com/hermitdave/FrequencyWords/master/content/2018"
)

# Source quality hierarchy for tie-breaking when two sources record the same surface term.
_SOURCE_PRIORITY: dict[str, int] = {
    "shtooka_swac": 7,
    "commons_studio": 6,
    "wiktionary_commons": 6,
    "lingualibre": 5,
    "lingualibre_wikipa": 4,
    "common_voice": 3,
    "cv_extracted": 2,
    "fleurs": 2,
    "tatoeba": 2,
}


@dataclass(slots=True)
class PreselectionResult:
    """Result of metadata-first frequency-prioritized candidate pre-selection."""

    lang: str
    selected_candidates: list[AudioCandidate]
    provisional_anchor_key: str | None
    total_verified_input: int
    unique_terms_input: int
    selected_terms: int
    selected_core_pool_terms: int
    selected_stage2_pool_terms: int


def fetch_frequency_words(
    lang: str,
    cache_dir: Path,
    *,
    client: PoliteHttpClient | None = None,
) -> Path | None:
    """Download & cache `hermitdave/FrequencyWords` 2018 50k (or `_full.txt` fallback)."""
    canon_lang = canonical_lang_code(lang)
    fw_code = VIPI_TO_FREQWORDS_CODE.get(canon_lang)
    if not fw_code:
        return None
    fw_dir = cache_dir / "freqwords"
    for suffix in ("50k", "full"):
        existing = fw_dir / f"{canon_lang}_{suffix}.txt"
        if existing.is_file() and existing.stat().st_size > 0:
            return existing

    http = client or PoliteHttpClient()
    for suffix in ("50k", "full"):
        dest = fw_dir / f"{canon_lang}_{suffix}.txt"
        url = f"{FREQWORDS_RAW_BASE}/{fw_code}/{fw_code}_{suffix}.txt"
        try:
            http.download_to_file(url, dest)
            if dest.is_file() and dest.stat().st_size > 0:
                return dest
        except RuntimeError:
            continue
    return None


def _candidate_to_dict(c: AudioCandidate) -> dict[str, object]:
    return {
        "lang": c.lang,
        "display_text": c.display_text,
        "canonical_key": c.canonical_key,
        "speaker_name": c.speaker_name,
        "source_id": c.source_id,
        "raw_license": c.raw_license,
        "source_url": c.source_url,
        "slug": c.slug,
        "audio_url": c.audio_url,
        "local_audio_path": str(c.local_audio_path) if c.local_audio_path else None,
        "region_tag": c.region_tag,
        "ipa": c.ipa,
        "lemma": c.lemma,
        "is_phrase": c.is_phrase,
        "is_studio": c.is_studio,
        "is_cv_extracted": c.is_cv_extracted,
        "base_url": c.base_url,
        "duration_hint_ms": c.duration_hint_ms,
        "up_votes": c.up_votes,
        "down_votes": c.down_votes,
        "quality_score": c.quality_score,
        "extra": dict(c.extra),
    }


def _candidate_from_dict(row: dict[str, object]) -> AudioCandidate | None:
    try:
        lang = canonical_lang_code(str(row["lang"]))
        display_text = str(row["display_text"])
        canonical_key = str(row["canonical_key"])
        speaker_name = str(row["speaker_name"])
        source_id = str(row["source_id"])
        raw_license = str(row["raw_license"])
        source_url = str(row["source_url"])
        slug = str(row["slug"])
    except (KeyError, ValueError):
        return None

    local_raw = row.get("local_audio_path")
    local_path = Path(str(local_raw)) if local_raw else None
    if local_path is not None and not local_path.exists():
        local_path = None
    extra_raw = row.get("extra")
    extra = (
        {str(k): str(v) for k, v in extra_raw.items()}
        if isinstance(extra_raw, dict)
        else {}
    )
    dur_raw = row.get("duration_hint_ms")
    dur_ms = int(dur_raw) if isinstance(dur_raw, int) else None
    return AudioCandidate(
        lang=lang,
        display_text=display_text,
        canonical_key=canonical_key,
        speaker_name=speaker_name,
        source_id=source_id,
        raw_license=raw_license,
        source_url=source_url,
        slug=slug,
        audio_url=str(row["audio_url"]) if row.get("audio_url") else None,
        local_audio_path=local_path,
        region_tag=str(row.get("region_tag") or lang),
        ipa=str(row.get("ipa") or ""),
        lemma=str(row.get("lemma") or ""),
        is_phrase=bool(row.get("is_phrase", False)),
        is_studio=bool(row.get("is_studio", False)),
        is_cv_extracted=bool(row.get("is_cv_extracted", False)),
        base_url=str(row.get("base_url") or ""),
        duration_hint_ms=dur_ms,
        up_votes=int(row.get("up_votes") or 0),
        down_votes=int(row.get("down_votes") or 0),
        quality_score=float(row.get("quality_score") or 0.85),
        extra=extra,
    )


def save_candidates_jsonl(path: Path, candidates: list[AudioCandidate]) -> Path:
    """Persist crawled metadata candidates atomically to JSONL for crash-safe resume."""
    lines = [
        json.dumps(_candidate_to_dict(c), ensure_ascii=False, separators=(",", ":"))
        for c in candidates
    ]
    payload = ("\n".join(lines) + "\n") if lines else ""
    return atomic_write_text(path, payload)


def load_candidates_jsonl(
    path: Path, *, lang_filter: str | None = None
) -> list[AudioCandidate]:
    """Load previously cached metadata candidates from JSONL."""
    if not path.is_file():
        return []
    target_lang = canonical_lang_code(lang_filter) if lang_filter else None
    loaded: list[AudioCandidate] = []
    with path.open("r", encoding="utf-8") as fh:
        for line in fh:
            raw = line.strip()
            if not raw:
                continue
            try:
                row = json.loads(raw)
            except json.JSONDecodeError:
                continue
            if not isinstance(row, dict):
                continue
            cand = _candidate_from_dict(row)
            if cand is None:
                continue
            if target_lang and cand.lang != target_lang:
                continue
            loaded.append(cand)
    return loaded


def _meta_speaker_key(cand: AudioCandidate, lic_id: LicenseId) -> str:
    return f"{cand.source_id}|{int(lic_id)}|{cand.speaker_name.strip().lower()}"


def _candidate_rank_tuple(
    cand: AudioCandidate,
    spk_key: str,
    anchor_key: str | None,
    speaker_scores: dict[str, float],
) -> tuple[int, int, int, int, float, float, str]:
    """Higher tuple = better clip to download for a given canonical term."""
    degraded_isolated = (not cand.is_cv_extracted) and cand.quality_score < 0.55
    return (
        0 if degraded_isolated else 1,
        1 if (anchor_key is not None and spk_key == anchor_key) else 0,
        1 if (cand.is_studio and not degraded_isolated) else 0,
        _SOURCE_PRIORITY.get(cand.source_id, 1),
        float(cand.quality_score)
        + (0.05 if cand.local_audio_path is not None else 0.0),
        speaker_scores.get(spk_key, 0.0),
        cand.slug,
    )


def preselect_candidates(
    lang: str,
    verified_candidates: list[tuple[AudioCandidate, LicenseId]],
    *,
    frequency_files: list[Path] | None = None,
    max_core_terms: int = 10_000,
    max_stage2_terms: int = 40_000,
    clips_per_core_term: int = 2,
    clips_per_stage2_term: int = 1,
    core_headroom_ratio: float = 1.15,
    stage2_headroom_ratio: float = 1.10,
    max_total_clips: int | None = None,
) -> PreselectionResult:
    """Rank license-verified metadata BEFORE downloading audio and select top clips.

    Preserves anchor-speaker voice consistency across top conversational terms while
    eliminating wasted audio downloads on low-frequency/duplicate recordings.
    """
    canon_lang = canonical_lang_code(lang)
    filtered = [
        (c, lic)
        for c, lic in verified_candidates
        if c.lang == canon_lang and is_native_script_term(c.canonical_key, canon_lang)
    ]
    if not filtered:
        return PreselectionResult(
            lang=canon_lang,
            selected_candidates=[],
            provisional_anchor_key=None,
            total_verified_input=0,
            unique_terms_input=0,
            selected_terms=0,
            selected_core_pool_terms=0,
            selected_stage2_pool_terms=0,
        )

    # 1. Deduplicate by (canonical_key, speaker_key), retaining highest-quality/studio clip.
    dedup: dict[tuple[str, str], tuple[AudioCandidate, LicenseId]] = {}
    for cand, lic in filtered:
        spk_key = _meta_speaker_key(cand, lic)
        pair = (cand.canonical_key, spk_key)
        prev = dedup.get(pair)
        if prev is None:
            dedup[pair] = (cand, lic)
        else:
            prev_c, _ = prev
            cand_prio = (
                1 if cand.is_studio else 0,
                1 if cand.local_audio_path is not None else 0,
                cand.quality_score,
                _SOURCE_PRIORITY.get(cand.source_id, 1),
            )
            prev_prio = (
                1 if prev_c.is_studio else 0,
                1 if prev_c.local_audio_path is not None else 0,
                prev_c.quality_score,
                _SOURCE_PRIORITY.get(prev_c.source_id, 1),
            )
            if cand_prio > prev_prio:
                dedup[pair] = (cand, lic)

    by_term: dict[str, list[tuple[AudioCandidate, LicenseId, str]]] = {}
    consensus_terms: list[str] = []
    for (ck, spk_key), (cand, lic) in dedup.items():
        by_term.setdefault(ck, []).append((cand, lic, spk_key))
        consensus_terms.append(ck)

    # 2. Rank ALL unique terms (single words prioritized first for core pool!).
    ranker = SurfaceFrequencyRanker(
        canon_lang,
        frequency_files=frequency_files,
        corpus_terms=consensus_terms,
    )
    ranked_raw = ranker.rank_terms(list(by_term.keys()))
    single_ranked = [
        item
        for item in ranked_raw
        if len(item[0].split()) == 1
        and not any(c.is_phrase for c, _, _ in by_term[item[0]])
    ]
    phrase_ranked = [
        item
        for item in ranked_raw
        if len(item[0].split()) > 1 or any(c.is_phrase for c, _, _ in by_term[item[0]])
    ]
    core_limit = max(0, int(math.ceil(max_core_terms * max(1.0, core_headroom_ratio))))
    stage2_limit = max(
        0, int(math.ceil(max_stage2_terms * max(1.0, stage2_headroom_ratio)))
    )
    high_phrases = [item for item in phrase_ranked if item[1] >= 4.0]
    other_phrases = [item for item in phrase_ranked if item[1] < 4.0]
    phrase_core_cap = max(0, int(core_limit * 0.10))
    single_core_cut = max(0, core_limit - min(len(high_phrases), phrase_core_cap))
    ranked_terms = (
        single_ranked[:single_core_cut]
        + high_phrases[:phrase_core_cap]
        + single_ranked[single_core_cut:]
        + high_phrases[phrase_core_cap:]
        + other_phrases
    )
    top_core_vocab = (
        {term for term, _, _ in single_ranked[:core_limit]}
        if single_ranked
        else {term for term, _, _ in ranked_terms[:core_limit]}
    )

    # 3. Compute metadata-only speaker coverage over top single-word core terms to lock anchor.
    # Never let synthetic FLEURS / Common Voice profiles hijack real human anchors!
    piper_affinity = PIPER_VOICE_AFFINITY.get(canon_lang)
    known_anchors = KNOWN_PROLIFIC_ANCHORS.get(canon_lang, set())
    speaker_scores: dict[str, float] = {}
    speaker_meta: dict[str, tuple[str, str, str, bool]] = {}
    for ck in top_core_vocab:
        term_weight = ranker.score(ck)
        for cand, _lic, spk_key in by_term[ck]:
            speaker_scores[spk_key] = (
                speaker_scores.get(spk_key, 0.0) + term_weight * cand.quality_score
            )
            if spk_key not in speaker_meta:
                speaker_meta[spk_key] = (
                    cand.source_id,
                    cand.speaker_name.strip().lower(),
                    cand.region_tag.lower(),
                    cand.is_studio,
                )

    for spk_key in list(speaker_scores):
        _src_id, spk_name_low, reg_low, is_studio = speaker_meta[spk_key]
        bonus = 1.0
        if piper_affinity and (
            reg_low == piper_affinity[0].lower() or reg_low == canon_lang
        ):
            bonus *= 1.15
        if spk_name_low in known_anchors:
            bonus *= 1.10
        if is_studio:
            bonus *= 1.08
        speaker_scores[spk_key] *= bonus

    real_speaker_scores = {
        k: v
        for k, v in speaker_scores.items()
        if not is_synthetic_bulk_speaker(speaker_meta[k][0], speaker_meta[k][1])
    }
    anchor_pool = real_speaker_scores or speaker_scores
    provisional_anchor: str | None = (
        max(anchor_pool.items(), key=lambda kv: (kv[1], kv[0]))[0]
        if anchor_pool
        else None
    )

    # 4. Select top clips per term within core + stage2 budgets.
    selected: list[AudioCandidate] = []
    core_terms_selected = 0
    stage2_terms_selected = 0
    total_term_cap = core_limit + stage2_limit

    for idx, (ck, _score, _bucket) in enumerate(ranked_terms):
        if idx >= total_term_cap:
            break
        if max_total_clips is not None and len(selected) >= max_total_clips:
            break

        in_core_pool = idx < core_limit
        clip_quota = max(
            1, clips_per_core_term if in_core_pool else clips_per_stage2_term
        )
        entries = sorted(
            by_term[ck],
            key=lambda item: _candidate_rank_tuple(
                item[0], item[2], provisional_anchor, speaker_scores
            ),
            reverse=True,
        )

        primary_clean_isolated = (not entries[0][0].is_cv_extracted) and (
            entries[0][0].quality_score >= 0.55
        )
        chosen: list[AudioCandidate] = [entries[0][0]]
        used_regions = {entries[0][0].region_tag.lower()}
        used_speakers = {entries[0][2]}

        if clip_quota > 1 and len(entries) > 1:
            # First try to pick distinct regional accent(s).
            for cand, _lic, spk_key in entries[1:]:
                if len(chosen) >= clip_quota:
                    break
                if primary_clean_isolated and cand.is_cv_extracted:
                    continue
                if (
                    cand.region_tag.lower() not in used_regions
                    and spk_key not in used_speakers
                ):
                    chosen.append(cand)
                    used_regions.add(cand.region_tag.lower())
                    used_speakers.add(spk_key)
            # Fill remaining core-pool backup slot (in case primary fails DSP/download).
            for cand, _lic, spk_key in entries[1:]:
                if len(chosen) >= clip_quota:
                    break
                if primary_clean_isolated and cand.is_cv_extracted:
                    continue
                if spk_key not in used_speakers:
                    chosen.append(cand)
                    used_speakers.add(spk_key)

        if max_total_clips is not None:
            remaining = max_total_clips - len(selected)
            chosen = chosen[:remaining]
        if not chosen:
            break

        selected.extend(chosen)
        if in_core_pool:
            core_terms_selected += 1
        else:
            stage2_terms_selected += 1

    return PreselectionResult(
        lang=canon_lang,
        selected_candidates=selected,
        provisional_anchor_key=provisional_anchor,
        total_verified_input=len(filtered),
        unique_terms_input=len(by_term),
        selected_terms=core_terms_selected + stage2_terms_selected,
        selected_core_pool_terms=core_terms_selected,
        selected_stage2_pool_terms=stage2_terms_selected,
    )
