"""Anchor-Speaker Continuity Solver & Core/Long-Tail Pack Selector.

Implements Section 3.1 of native_pronunciation_flagship_blueprint.md:
- Computes frequency-weighted speaker coverage over target surface forms with a
  +15% Piper-voice affinity bonus (dialect + F0 register alignment).
- Always places the primary anchor speaker first for voice consistency during
  word-by-word Human Read-Along playback.
- When the anchor speaker lacks a word, picks the substitute minimizing vocal
  distance:
    d(u, u*) = 0.50 * |F0(u) - F0(u*)| / 50Hz
             + 0.30 * ||mu_MFCC(u) - mu_MFCC(u*)||_2
             + 0.20 * I[dialect(u) != dialect(u*)]
  plus acoustic quality preference (SNR / duration cleanliness).
- Adds secondary distinct regional accent clips for the top high-frequency words.
"""

from __future__ import annotations

import math
from dataclasses import dataclass, field

from ops.pronunciation_ingest.freq_ranker import SurfaceFrequencyRanker
from ops.pronunciation_ingest.models import (
    ClipFlags,
    ConditionedClip,
    SpeakerProfile,
    TermEntry,
    TimbreClass,
)
from ops.pronunciation_ingest.normalizer import canonical_lang_code

# Vipi shipped Piper neural voice affinities (`dialect_prefix`, `expected_f0_hz`).
PIPER_VOICE_AFFINITY: dict[str, tuple[str, float]] = {
    "de": ("de-DE", 120.0),  # de_DE-thorsten-medium (male)
    "en": ("en-US", 205.0),  # en_US-kristin-medium (female)
    "fr": ("fr-FR", 200.0),  # fr_FR-siwis-medium (female)
    "es": ("es-MX", 130.0),  # es_MX-ald-medium (male)
    "it": ("it-IT", 200.0),  # it_IT-paola-medium (female)
    "pt": ("pt-BR", 125.0),  # pt_BR-faber-medium (male)
    "zh": ("zh-CN", 135.0),  # zh_CN-chaowen-medium (male)
    "ar": ("ar", 135.0),  # ar_JO-clartts-medium (male)
    "sw": ("sw", 190.0),  # sw_CD-lanfrica-medium
    "ja": ("ja-JP", 195.0),
    "ko": ("ko-KR", 195.0),
}

# Known prolific high-SNR Commons/Lingua Libre anchor speakers from live corpus audit.
KNOWN_PROLIFIC_ANCHORS: dict[str, set[str]] = {
    "de": {"jeuwre", "mathieu kappler"},
    "fr": {"wikilucas00", "lepticed7", "loquaxfr", "lyokoï", "poslovitch"},
    "en": {"vealhurl", "dvortygirl", "flame, not lame"},
    "es": {"marreromarco", "adrianabdulbaha", "rubýñ"},
    "it": {"xana000", "langpao"},
    "pt": {"nelson ricardo 2500", "santamarcanda", "giuliacastela"},
    "sw": {"waithera were"},
    "ar": {"zinou2go", "shahjina"},
    "ja": {"fukujinzuke", "ckali"},
    "zh": {"luilui6666", "canonni"},
}


@dataclass(slots=True)
class SelectionResult:
    """Output of anchor-speaker solving and Stage 1 Core vs Stage 2 Long-Tail split."""

    lang: str
    anchor_speaker_key: str | None
    speaker_profiles: dict[str, SpeakerProfile]
    core_terms: list[TermEntry] = field(default_factory=list)
    long_tail_terms: list[TermEntry] = field(default_factory=list)


def speaker_key_for_clip(clip: ConditionedClip) -> str:
    """Stable composite key identifying one `(speaker, source, license)` tuple."""
    return f"{clip.source_id}|{clip.license_id}|{clip.speaker_name.strip().lower()}"


def _median(values: list[float]) -> float:
    if not values:
        return 0.0
    ordered = sorted(values)
    mid = len(ordered) // 2
    if len(ordered) % 2 == 1:
        return ordered[mid]
    return 0.5 * (ordered[mid - 1] + ordered[mid])


def _matches_piper_affinity(lang: str, region: str, f0_med: float) -> bool:
    affinity = PIPER_VOICE_AFFINITY.get(lang)
    if affinity is None:
        return False
    target_region, target_f0 = affinity
    region_ok = (
        not target_region
        or region.lower() == target_region.lower()
        or region.lower() == lang
        or target_region.lower() == lang
    )
    f0_ok = f0_med <= 0.0 or abs(f0_med - target_f0) <= 45.0
    return region_ok and f0_ok


def build_speaker_profiles(
    lang: str,
    clips: list[ConditionedClip],
    ranker: SurfaceFrequencyRanker,
    *,
    top_vocab: set[str] | None = None,
) -> dict[str, SpeakerProfile]:
    """Compute per-speaker acoustic profiles and frequency-weighted coverage scores."""
    canon_lang = canonical_lang_code(lang)
    by_spk: dict[str, list[ConditionedClip]] = {}
    for clip in clips:
        by_spk.setdefault(speaker_key_for_clip(clip), []).append(clip)

    profiles: dict[str, SpeakerProfile] = {}
    for spk_key, spk_clips in by_spk.items():
        first = spk_clips[0]
        f0s = [c.f0_median_hz for c in spk_clips if c.f0_median_hz > 0.0]
        f0_med = _median(f0s)

        # Pick most common non-generic regional tag for this speaker.
        region_counts: dict[str, int] = {}
        for c in spk_clips:
            tag = c.region_tag or canon_lang
            region_counts[tag] = region_counts.get(tag, 0) + 1
        default_region = max(
            region_counts.items(),
            key=lambda kv: (kv[1], 1 if "-" in kv[0] else 0, kv[0]),
        )[0]

        # Compute unique-term frequency-weighted coverage (best clip per term).
        best_per_term: dict[str, float] = {}
        for c in spk_clips:
            if top_vocab is not None and c.canonical_key not in top_vocab:
                continue
            q = _clip_quality_factor(c)
            best_per_term[c.canonical_key] = max(
                best_per_term.get(c.canonical_key, 0.0), q
            )

        raw_cov = sum(ranker.score(term) * q for term, q in best_per_term.items())
        piper_bonus = (
            1.15 if _matches_piper_affinity(canon_lang, default_region, f0_med) else 1.0
        )
        known_bonus = (
            1.05
            if first.speaker_name.strip().lower()
            in KNOWN_PROLIFIC_ANCHORS.get(canon_lang, set())
            else 1.0
        )

        mean_q = sum(_clip_quality_factor(c) for c in spk_clips) / max(
            1, len(spk_clips)
        )
        profiles[spk_key] = SpeakerProfile(
            speaker_key=spk_key,
            speaker_name=first.speaker_name,
            source_id=first.source_id,
            license_id=first.license_id,
            base_url=first.base_url,
            default_region=default_region,
            f0_median_hz=f0_med,
            timbre=TimbreClass.from_f0(f0_med),
            clip_count=len(best_per_term),
            mean_quality=mean_q,
            weighted_coverage=raw_cov * piper_bonus * known_bonus,
        )

    return profiles


def _clip_quality_factor(clip: ConditionedClip) -> float:
    """Normalized `[0.1, 1.0]` acoustic & cleanliness quality score."""
    q = max(0.2, min(1.0, clip.quality_score))
    if clip.snr_db < 18.0:
        q *= max(0.45, 1.0 - (18.0 - clip.snr_db) * 0.04)
    if clip.duration_ms < 220 or clip.duration_ms > 4500:
        q *= 0.85
    if ClipFlags.STUDIO in clip.clip_flags:
        q = min(1.0, q * 1.08)
    return q


def vocal_distance(
    candidate: SpeakerProfile,
    anchor: SpeakerProfile,
    clip: ConditionedClip | None = None,
) -> float:
    """Blueprint Section 3.1 vocal distance `d(u, u*)` (lower = closer timbre to anchor)."""
    if candidate.speaker_key == anchor.speaker_key:
        return 0.0

    # F0 distance term (weight 0.50).
    if candidate.f0_median_hz > 0.0 and anchor.f0_median_hz > 0.0:
        f0_term = abs(candidate.f0_median_hz - anchor.f0_median_hz) / 50.0
    else:
        f0_term = 0.6

    # MFCC L2 distance term (weight 0.30); fallback to timbre/SNR consistency if absent.
    if (
        candidate.mfcc_signature
        and anchor.mfcc_signature
        and len(candidate.mfcc_signature) == len(anchor.mfcc_signature)
    ):
        mfcc_term = math.sqrt(
            sum(
                (a - b) ** 2
                for a, b in zip(
                    candidate.mfcc_signature, anchor.mfcc_signature, strict=True
                )
            )
        )
    else:
        mfcc_term = 0.0 if candidate.timbre == anchor.timbre else 0.5

    # Dialect mismatch penalty (weight 0.20).
    dialect_mismatch = (
        0.0
        if candidate.default_region.lower() == anchor.default_region.lower()
        else 1.0
    )

    dist = 0.50 * f0_term + 0.30 * mfcc_term + 0.20 * dialect_mismatch
    if clip is not None:
        # Mild acoustic cleanliness tie-breaker (prefer clean SNR & studio recordings).
        dist += 0.15 * (1.0 - _clip_quality_factor(clip))
    return dist


def select_pack_terms(
    lang: str,
    clips: list[ConditionedClip],
    ranker: SurfaceFrequencyRanker,
    *,
    max_core_terms: int = 5500,
    max_core_bytes: int = 15_500_000,
    secondary_accent_top_n: int = 500,
    max_secondary_accents_core: int = 1,
    max_secondary_accents_tail: int = 2,
    ipa_index: dict[str, str] | None = None,
) -> SelectionResult:
    """Solve primary anchor speaker, order clips per term, and split Core vs Long-Tail.

    Guarantees:
    - Single most prolific high-SNR speaker matching language/Piper profile becomes
      anchor `u*` and is flagged `ClipFlags.ANCHOR`.
    - Within every term, anchor speaker clip (if present) is ALWAYS index 0.
    - When anchor lacks a term, the substitute minimizes `vocal_distance(u, u*)`.
    - Top `secondary_accent_top_n` core words receive distinct regional accent clips
      when available (`es-MX` + `es-ES`, `fr-FR` + `fr-CA`, `en-US` + `en-GB`, etc.).
    - Stage 1 Core Pack respects BOTH `max_core_terms` and `max_core_bytes`.
    """
    canon_lang = canonical_lang_code(lang)
    if not clips:
        return SelectionResult(
            lang=canon_lang, anchor_speaker_key=None, speaker_profiles={}
        )

    by_term: dict[str, list[ConditionedClip]] = {}
    for clip in clips:
        if clip.lang != canon_lang:
            continue
        by_term.setdefault(clip.canonical_key, []).append(clip)

    ranked = ranker.rank_terms(list(by_term.keys()))
    top_vocab = {term for term, _, _ in ranked[:max_core_terms]}

    profiles = build_speaker_profiles(
        canon_lang,
        [c for cs in by_term.values() for c in cs],
        ranker,
        top_vocab=top_vocab,
    )

    anchor_key: str | None = None
    if profiles:
        anchor_profile = max(
            profiles.values(),
            key=lambda p: (
                p.weighted_coverage,
                p.clip_count,
                p.mean_quality,
                p.speaker_key,
            ),
        )
        anchor_profile.is_anchor = True
        anchor_key = anchor_profile.speaker_key

    anchor = profiles[anchor_key] if anchor_key else None
    ipa_lookup = ipa_index or {}

    core_terms: list[TermEntry] = []
    long_tail_terms: list[TermEntry] = []
    estimated_core_bytes = 64 + 4096  # Header + baseline pool overhead.

    for rank_idx, (canon_key, _score, freq_bucket) in enumerate(ranked):
        term_clips = by_term[canon_key]

        # Select primary clip: anchor speaker first, else closest vocal distance to anchor.
        if anchor is not None:
            ordered = sorted(
                term_clips,
                key=lambda c: (
                    0 if speaker_key_for_clip(c) == anchor_key else 1,
                    vocal_distance(profiles[speaker_key_for_clip(c)], anchor, c),
                    -_clip_quality_factor(c),
                    c.slug,
                ),
            )
        else:
            ordered = sorted(
                term_clips,
                key=lambda c: (-_clip_quality_factor(c), c.slug),
            )

        primary = ordered[0]
        if anchor_key is not None and speaker_key_for_clip(primary) == anchor_key:
            primary.clip_flags |= ClipFlags.ANCHOR

        in_core_budget = (
            len(core_terms) < max_core_terms
            and estimated_core_bytes + len(primary.opus_bytes) + 128 <= max_core_bytes
        )

        # Pick secondary distinct regional accents (for top N core terms or long-tail).
        max_extra = (
            max_secondary_accents_core
            if (in_core_budget and rank_idx < secondary_accent_top_n)
            else (0 if in_core_budget else max_secondary_accents_tail)
        )

        chosen_clips = [primary]
        used_regions = {primary.region_tag.lower()}
        used_speakers = {speaker_key_for_clip(primary)}
        if max_extra > 0:
            for cand in ordered[1:]:
                if len(chosen_clips) >= 1 + max_extra:
                    break
                reg = cand.region_tag.lower()
                spk = speaker_key_for_clip(cand)
                # Prefer genuinely distinct regional dialect (e.g. es-MX vs es-ES).
                if reg not in used_regions and spk not in used_speakers:
                    if in_core_budget and (
                        estimated_core_bytes
                        + sum(len(c.opus_bytes) + 64 for c in chosen_clips)
                        + len(cand.opus_bytes)
                        + 64
                        > max_core_bytes
                    ):
                        continue
                    chosen_clips.append(cand)
                    used_regions.add(reg)
                    used_speakers.add(spk)

        # Pick best display text (prefer voweled Arabic / primary speaker display form) & IPA.
        display_text = primary.display_text
        ipa = (
            primary.ipa
            or next((c.ipa for c in chosen_clips if c.ipa), "")
            or ipa_lookup.get(canon_key, "")
        )
        lemma = primary.lemma or next((c.lemma for c in chosen_clips if c.lemma), "")
        is_phrase = any(c.is_phrase for c in chosen_clips)

        entry = TermEntry(
            lang=canon_lang,
            canonical_key=canon_key,
            display_text=display_text,
            clips=chosen_clips,
            ipa=ipa,
            lemma=lemma,
            freq_rank_bucket=freq_bucket,
            is_phrase=is_phrase,
        )

        entry_est_bytes = 96 + sum(len(c.opus_bytes) + 96 for c in chosen_clips)
        if in_core_budget and estimated_core_bytes + entry_est_bytes <= max_core_bytes:
            core_terms.append(entry)
            estimated_core_bytes += entry_est_bytes
        else:
            long_tail_terms.append(entry)

    return SelectionResult(
        lang=canon_lang,
        anchor_speaker_key=anchor_key,
        speaker_profiles=profiles,
        core_terms=core_terms,
        long_tail_terms=long_tail_terms,
    )
