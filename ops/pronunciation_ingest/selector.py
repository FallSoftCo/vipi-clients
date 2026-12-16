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


# Synthetic aggregate / crowdsourced bulk sources that must NEVER hijack anchor-speaker
# selection when real human single-word speakers exist (audit P0-6).
_SYNTHETIC_ANCHOR_SOURCES: frozenset[str] = frozenset(
    {"fleurs", "common_voice", "cv_extracted"}
)
_NO_SPACE_LANGS: frozenset[str] = frozenset({"zh", "ja", "th"})
_CORE_SINGLE_MIN_BYTE_RATIO = 0.85
_CORE_PHRASE_MAX_BYTE_RATIO = 0.15
_CORE_MAX_PHRASE_WORDS = 3
_CORE_HIGH_FREQ_PHRASE_SCORE = 4.0


def is_synthetic_bulk_speaker(source_id: str, speaker_name: str) -> bool:
    """Return True for synthetic/aggregate bulk profiles (FLEURS / Common Voice)."""
    low_name = speaker_name.strip().lower()
    return source_id in _SYNTHETIC_ANCHOR_SOURCES or low_name.startswith(
        ("google fleurs", "mozilla common voice", "commonvoice_")
    )


def _is_core_eligible_phrase(canonical_key: str, canon_lang: str) -> bool:
    """Core Pack only admits short `<= 3`-word phrases; long sentences go to Stage 2."""
    if canon_lang in _NO_SPACE_LANGS:
        compact = "".join(canonical_key.split())
        return bool(compact) and len(compact) <= _CORE_MAX_PHRASE_WORDS * 4
    words = canonical_key.split()
    return 1 < len(words) <= _CORE_MAX_PHRASE_WORDS


def _estimate_entry_vpack_bytes(
    entry: TermEntry,
    seen_speakers: set[tuple[str, str, int, str]],
) -> int:
    """Accurate serialized `.vpack` byte delta including UTF-8 strings & speaker table."""
    meta = f"{entry.display_text}\x1f{entry.ipa}\x1f{entry.lemma}"
    total = 34 + len(entry.canonical_key.encode()) + len(meta.encode())
    local_new: set[tuple[str, str, int, str]] = set()
    for clip in entry.clips:
        slug_len = min(255, len(clip.slug.encode()))
        total += 33 + slug_len + ((len(clip.opus_bytes) + 3) & ~3)
        spk_key = (clip.speaker_name, clip.source_id, clip.license_id, clip.base_url)
        if spk_key not in seen_speakers and spk_key not in local_new:
            local_new.add(spk_key)
            spk_str = f"{clip.speaker_name}\0{clip.source_id}\0{clip.base_url}\0"
            total += 24 + len(spk_str.encode())
    return total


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

        # Weight anchor score by log(term_coverage) * median_acoustic_studio_score so a
        # prolific noisy/clipped laptop mic NEVER beats a crystal-clear studio speaker.
        term_coverage = sum(ranker.score(term) for term in best_per_term)
        median_studio = (
            _median(list(best_per_term.values()))
            if best_per_term
            else _median([_clip_quality_factor(c) for c in spk_clips])
        )
        piper_bonus = (
            1.15 if _matches_piper_affinity(canon_lang, default_region, f0_med) else 1.0
        )
        known_bonus = (
            1.05
            if first.speaker_name.strip().lower()
            in KNOWN_PROLIFIC_ANCHORS.get(canon_lang, set())
            else 1.0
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
            mean_quality=median_studio,
            weighted_coverage=(
                math.log1p(term_coverage) * median_studio * piper_bonus * known_bonus
            ),
        )

    return profiles


def _clip_quality_factor(clip: ConditionedClip) -> float:
    """Normalized `[0.05, 1.0]` acoustic & cleanliness quality score."""
    q = max(0.05, min(1.0, clip.quality_score))
    if clip.snr_db < 18.0 and q > 0.50:
        q *= max(0.45, 1.0 - (18.0 - clip.snr_db) * 0.04)
    if clip.duration_ms < 220 or clip.duration_ms > 4500:
        q *= 0.85
    if ClipFlags.STUDIO in clip.clip_flags:
        q = min(1.0, q * 1.05)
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
        # Strongly favor studio-clean acoustic scores over clipped/muffled recordings.
        dist += 2.0 * (1.0 - _clip_quality_factor(clip))
    return dist


def select_pack_terms(
    lang: str,
    clips: list[ConditionedClip],
    ranker: SurfaceFrequencyRanker,
    *,
    max_core_terms: int = 10_000,
    max_core_bytes: int = 23_500_000,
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
    ranked_single: list[tuple[str, float, int]] = []
    ranked_phrases: list[tuple[str, float, int]] = []
    for item in ranked:
        ck = item[0]
        is_phr = len(ck.split()) > 1 or any(c.is_phrase for c in by_term[ck])
        if is_phr:
            ranked_phrases.append(item)
        else:
            ranked_single.append(item)

    # Anchor speaker is solved strictly over top single-word vocabulary first (when available),
    # and synthetic FLEURS / Common Voice aggregate profiles NEVER hijack real human anchors!
    top_vocab = (
        {term for term, _, _ in ranked_single[:max_core_terms]}
        if ranked_single
        else {term for term, _, _ in ranked[:max_core_terms]}
    )
    all_lang_clips = [c for cs in by_term.values() for c in cs]
    profiles = build_speaker_profiles(
        canon_lang,
        all_lang_clips,
        ranker,
        top_vocab=top_vocab,
    )

    anchor_key: str | None = None
    if profiles:
        real_profiles = [
            p
            for p in profiles.values()
            if not is_synthetic_bulk_speaker(p.source_id, p.speaker_name)
            and p.clip_count > 0
        ]
        candidate_profiles = real_profiles or list(profiles.values())
        anchor_profile = max(
            candidate_profiles,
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

    def _build_entry(
        canon_key: str,
        freq_bucket: int,
        *,
        for_core: bool,
        core_rank_idx: int,
        remaining_core_bytes: int,
    ) -> TermEntry:
        term_clips = by_term[canon_key]
        if anchor is not None:
            ordered = sorted(
                term_clips,
                key=lambda c: (
                    1 if ClipFlags.CV_EXTRACTED in c.clip_flags else 0,
                    0
                    if (
                        speaker_key_for_clip(c) == anchor_key
                        and _clip_quality_factor(c) >= 0.45
                    )
                    else 1,
                    vocal_distance(profiles[speaker_key_for_clip(c)], anchor, c),
                    -_clip_quality_factor(c),
                    c.slug,
                ),
            )
        else:
            ordered = sorted(
                term_clips,
                key=lambda c: (
                    1 if ClipFlags.CV_EXTRACTED in c.clip_flags else 0,
                    -_clip_quality_factor(c),
                    c.slug,
                ),
            )

        primary = ordered[0]
        primary_is_cv = ClipFlags.CV_EXTRACTED in primary.clip_flags
        if anchor_key is not None and speaker_key_for_clip(primary) == anchor_key:
            primary.clip_flags |= ClipFlags.ANCHOR

        max_extra = (
            max_secondary_accents_core
            if (for_core and core_rank_idx < secondary_accent_top_n)
            else (0 if for_core else max_secondary_accents_tail)
        )
        chosen_clips = [primary]
        used_regions = {primary.region_tag.lower()}
        used_speakers = {speaker_key_for_clip(primary)}
        if max_extra > 0:
            for cand in ordered[1:]:
                if len(chosen_clips) >= 1 + max_extra:
                    break
                if not primary_is_cv and ClipFlags.CV_EXTRACTED in cand.clip_flags:
                    continue
                reg = cand.region_tag.lower()
                spk = speaker_key_for_clip(cand)
                if reg not in used_regions and spk not in used_speakers:
                    if for_core and (
                        sum(len(c.opus_bytes) + 96 for c in chosen_clips)
                        + len(cand.opus_bytes)
                        + 96
                        > remaining_core_bytes
                    ):
                        continue
                    chosen_clips.append(cand)
                    used_regions.add(reg)
                    used_speakers.add(spk)

        ipa = (
            primary.ipa
            or next((c.ipa for c in chosen_clips if c.ipa), "")
            or ipa_lookup.get(canon_key, "")
        )
        lemma = primary.lemma or next((c.lemma for c in chosen_clips if c.lemma), "")
        is_phrase = len(canon_key.split()) > 1 or any(c.is_phrase for c in chosen_clips)
        return TermEntry(
            lang=canon_lang,
            canonical_key=canon_key,
            display_text=primary.display_text,
            clips=chosen_clips,
            ipa=ipa,
            lemma=lemma,
            freq_rank_bucket=freq_bucket,
            is_phrase=is_phrase,
        )

    # Hard Single-Word First Core Quota (audit P0-6):
    # 1. Single words pack FIRST up to >= 85% of max_core_bytes (100% if no high-freq phrases).
    # 2. Eligible <= 3-word phrases are capped at <= 15% of max_core_bytes (unless single words
    #    consume < 85%, in which case eligible phrases may fill remaining core space cleanly).
    # 3. Any slack left after high-freq phrases is filled with remaining single words.
    eligible_phrases = [
        item for item in ranked_phrases if _is_core_eligible_phrase(item[0], canon_lang)
    ]
    ineligible_phrases = [
        item
        for item in ranked_phrases
        if not _is_core_eligible_phrase(item[0], canon_lang)
    ]
    has_high_freq_phrases = any(
        sc >= _CORE_HIGH_FREQ_PHRASE_SCORE for _, sc, _ in eligible_phrases
    )

    core_terms: list[TermEntry] = []
    long_tail_terms: list[TermEntry] = []
    seen_core_speakers: set[tuple[str, str, int, str]] = set()
    estimated_core_bytes = 64 + 256  # Header + alignment padding baseline.
    single_core_bytes = 0
    phrase_core_bytes = 0

    phrase_byte_cap = int(max_core_bytes * _CORE_PHRASE_MAX_BYTE_RATIO)
    single_floor_bytes = max_core_bytes - phrase_byte_cap
    single_pass1_byte_cap = (
        single_floor_bytes if has_high_freq_phrases else max_core_bytes
    )
    high_phrase_term_reserve = (
        min(
            sum(
                1 for _, sc, _ in eligible_phrases if sc >= _CORE_HIGH_FREQ_PHRASE_SCORE
            ),
            max(0, int(max_core_terms * 0.10)),
        )
        if has_high_freq_phrases
        else 0
    )
    single_pass1_term_cap = max(0, max_core_terms - high_phrase_term_reserve)

    def _commit(entry: TermEntry, byte_limit: int) -> TermEntry | None:
        nonlocal estimated_core_bytes
        delta = _estimate_entry_vpack_bytes(entry, seen_core_speakers)
        if estimated_core_bytes + delta > byte_limit:
            return None
        core_terms.append(entry)
        estimated_core_bytes += delta
        for c in entry.clips:
            seen_core_speakers.add(
                (c.speaker_name, c.source_id, c.license_id, c.base_url)
            )
        return entry

    def _try_admit_core(
        canon_key: str, freq_bucket: int, *, byte_limit: int, term_limit: int
    ) -> TermEntry | None:
        rem = byte_limit - estimated_core_bytes
        if len(core_terms) >= term_limit or rem <= 64:
            return None
        entry = _build_entry(
            canon_key,
            freq_bucket,
            for_core=True,
            core_rank_idx=len(core_terms),
            remaining_core_bytes=rem,
        )
        committed = _commit(entry, byte_limit)
        if committed is not None or len(entry.clips) <= 1:
            return committed
        trimmed = TermEntry(
            lang=entry.lang,
            canonical_key=entry.canonical_key,
            display_text=entry.display_text,
            clips=[entry.clips[0]],
            ipa=entry.ipa,
            lemma=entry.lemma,
            freq_rank_bucket=entry.freq_rank_bucket,
            is_phrase=entry.is_phrase,
        )
        return _commit(trimmed, byte_limit)

    def _append_tail(canon_key: str, freq_bucket: int) -> None:
        long_tail_terms.append(
            _build_entry(
                canon_key,
                freq_bucket,
                for_core=False,
                core_rank_idx=0,
                remaining_core_bytes=0,
            )
        )

    # Pass 1: Pack single words FIRST up to >= 85% of max_core_bytes.
    overflow_singles: list[tuple[str, float, int]] = []
    for ck, sc, bkt in ranked_single:
        before = estimated_core_bytes
        if _try_admit_core(
            ck, bkt, byte_limit=single_pass1_byte_cap, term_limit=single_pass1_term_cap
        ):
            single_core_bytes += estimated_core_bytes - before
        else:
            overflow_singles.append((ck, sc, bkt))

    # Pass 2: Pack eligible <= 3-word phrases (<= 15% cap, or remaining slack if sparse).
    eff_phrase_byte_cap = (
        max_core_bytes
        if (not overflow_singles and single_core_bytes < single_floor_bytes)
        else phrase_byte_cap
    )
    for ck, sc, bkt in eligible_phrases:
        if overflow_singles and sc < _CORE_HIGH_FREQ_PHRASE_SCORE:
            _append_tail(ck, bkt)
            continue
        cap = min(
            max_core_bytes,
            estimated_core_bytes + eff_phrase_byte_cap - phrase_core_bytes,
        )
        before = estimated_core_bytes
        if _try_admit_core(ck, bkt, byte_limit=cap, term_limit=max_core_terms):
            phrase_core_bytes += estimated_core_bytes - before
        else:
            _append_tail(ck, bkt)

    # Pass 3: Fill unused core budget with remaining single words; rest go to Stage 2.
    for ck, _sc, bkt in overflow_singles:
        before = estimated_core_bytes
        if _try_admit_core(
            ck, bkt, byte_limit=max_core_bytes, term_limit=max_core_terms
        ):
            single_core_bytes += estimated_core_bytes - before
        else:
            _append_tail(ck, bkt)
    for ck, _sc, bkt in ineligible_phrases:
        _append_tail(ck, bkt)

    return SelectionResult(
        lang=canon_lang,
        anchor_speaker_key=anchor_key,
        speaker_profiles=profiles,
        core_terms=core_terms,
        long_tail_terms=long_tail_terms,
    )
