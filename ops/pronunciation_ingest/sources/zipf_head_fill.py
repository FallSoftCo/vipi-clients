"""Surgical Top-N Zipf head-gap filler for Wikimedia Lingua Libre + Commons.

When local WikIPA shards satisfy `max_core_terms` (so full Wikimedia crawling is skipped),
high-frequency function words (e.g. Spanish `de, a, y, estoy, tengo, puedo, quiero...`)
may still be absent from WikIPA while existing in Wikimedia Lingua Libre / Commons.

This module performs a fast Phase 1 cached title-only scan, filters parsed titles STRICTLY
to `entry.canonical_key in missing_head_words`, selects top 1-2 clips per missing word
(preferring prolific anchor speakers and `.flac`/`.wav`), and batches `prop=imageinfo`
ONLY for those missing head words.
"""

from __future__ import annotations

import hashlib
import json
from pathlib import Path

from ops.pronunciation_ingest.dsp_cache import atomic_write_text
from ops.pronunciation_ingest.freq_ranker import SurfaceFrequencyRanker
from ops.pronunciation_ingest.license_policy import classify_license
from ops.pronunciation_ingest.models import AudioCandidate
from ops.pronunciation_ingest.normalizer import canonical_lang_code
from ops.pronunciation_ingest.preselector import (
    load_candidates_jsonl,
    save_candidates_jsonl,
)
from ops.pronunciation_ingest.selector import KNOWN_PROLIFIC_ANCHORS
from ops.pronunciation_ingest.sources.commons_az import (
    DEFAULT_MAX_TITLE_SCAN,
    ParsedTitleEntry,
    batch_fetch_imageinfo_candidates,
    load_or_scan_titles_cache,
    parse_titles_for_language,
)
from ops.pronunciation_ingest.sources.http_client import PoliteHttpClient
from ops.pronunciation_ingest.sources.lang_catalog import (
    VIPI_TO_COMMONS_CATEGORIES,
    VIPI_TO_COMMONS_PREFIXES,
    VIPI_TO_LL_EXTRA_CATEGORIES,
    VIPI_TO_LL_ISO3,
)

DEFAULT_ZIPF_HEAD_FILL_TOP = 2000


def find_missing_zipf_head_words(
    lang: str,
    existing_candidates: list[AudioCandidate],
    ranker: SurfaceFrequencyRanker,
    *,
    top_n: int = DEFAULT_ZIPF_HEAD_FILL_TOP,
    allow_seed_fallback: bool = False,
) -> list[str]:
    """Return ordered single words in Top-N frequency table absent from `existing_candidates`."""
    if top_n <= 0:
        return []
    canon_lang = canonical_lang_code(lang)
    head_words = ranker.top_single_words(
        top_n, from_frequency_files_only=not allow_seed_fallback
    )
    if not head_words:
        return []
    covered = {
        c.canonical_key
        for c in existing_candidates
        if c.lang == canon_lang
        and not c.is_phrase
        and classify_license(c.raw_license).allowed
    }
    return [w for w in head_words if w not in covered]


def select_surgical_head_titles(
    entries: list[ParsedTitleEntry],
    *,
    lang: str,
    missing_head_words: set[str],
    ranker: SurfaceFrequencyRanker,
    per_word_quota: dict[str, int] | None = None,
    clips_per_word: int = 2,
) -> list[str]:
    """Filter parsed titles STRICTLY to `missing_head_words` and pick top 1-2 per word."""
    if not entries or not missing_head_words or clips_per_word <= 0:
        return []
    canon_lang = canonical_lang_code(lang)
    known_anchors = KNOWN_PROLIFIC_ANCHORS.get(canon_lang, set())

    # Measure speaker prolificness across all single-word entries in RAM to favor real anchors.
    speaker_totals: dict[str, int] = {}
    matched_dedup: dict[tuple[str, str], ParsedTitleEntry] = {}
    for entry in entries:
        if entry.is_phrase:
            continue
        speaker_totals[entry.speaker_key] = speaker_totals.get(entry.speaker_key, 0) + 1
        if entry.canonical_key not in missing_head_words:
            continue
        pair = (entry.canonical_key, entry.speaker_key)
        prev = matched_dedup.get(pair)
        if prev is None or (entry.is_studio, entry.ext_priority, entry.title) > (
            prev.is_studio,
            prev.ext_priority,
            prev.title,
        ):
            matched_dedup[pair] = entry

    by_word: dict[str, list[ParsedTitleEntry]] = {}
    for entry in matched_dedup.values():
        by_word.setdefault(entry.canonical_key, []).append(entry)

    ordered_words = sorted(
        by_word.keys(),
        key=lambda ck: (-ranker.score(ck), ck),
    )

    selected: list[str] = []
    for ck in ordered_words:
        quota = (
            per_word_quota.get(ck, clips_per_word)
            if per_word_quota is not None
            else clips_per_word
        )
        if quota <= 0:
            continue
        ranked = sorted(
            by_word[ck],
            key=lambda e: (
                1 if e.speaker_key.split("|", 1)[-1] in known_anchors else 0,
                1 if e.is_studio else 0,
                e.ext_priority,
                speaker_totals.get(e.speaker_key, 0),
                e.title,
            ),
            reverse=True,
        )
        selected.extend(e.title for e in ranked[:quota])
    return selected


def _missing_fingerprint(
    canon_lang: str,
    missing_words: set[str],
    *,
    enable_lingualibre: bool,
    enable_commons: bool,
    clips_per_word: int,
) -> str:
    payload = json.dumps(
        {
            "lang": canon_lang,
            "ll": enable_lingualibre,
            "cm": enable_commons,
            "k": clips_per_word,
            "words": sorted(missing_words),
        },
        ensure_ascii=False,
        separators=(",", ":"),
    ).encode("utf-8")
    return hashlib.sha256(payload).hexdigest()


def fetch_zipf_head_gap_candidates(
    lang: str,
    *,
    missing_head_words: set[str],
    ranker: SurfaceFrequencyRanker,
    meta_cache_dir: Path,
    enable_lingualibre: bool = True,
    enable_commons: bool = True,
    clips_per_word: int = 2,
    max_title_scan: int = DEFAULT_MAX_TITLE_SCAN,
    refresh_meta: bool = False,
    client: PoliteHttpClient | None = None,
) -> list[AudioCandidate]:
    """Surgically fetch Lingua Libre + Commons candidates ONLY for `missing_head_words`."""
    canon_lang = canonical_lang_code(lang)
    missing = {w for w in missing_head_words if w and len(w.split()) == 1}
    if not missing or (not enable_lingualibre and not enable_commons):
        return []

    http = client or PoliteHttpClient()
    meta_cache_dir.mkdir(parents=True, exist_ok=True)
    cache_path = meta_cache_dir / f"{canon_lang}-head-fill.jsonl"
    state_path = cache_path.with_suffix(".state.json")
    fp = _missing_fingerprint(
        canon_lang,
        missing,
        enable_lingualibre=enable_lingualibre,
        enable_commons=enable_commons,
        clips_per_word=clips_per_word,
    )

    if not refresh_meta and cache_path.is_file() and state_path.is_file():
        try:
            state = json.loads(state_path.read_text(encoding="utf-8"))
            if state.get("fingerprint") == fp:
                return load_candidates_jsonl(cache_path, lang_filter=canon_lang)
        except (OSError, ValueError):
            pass

    results: list[AudioCandidate] = []
    seen_slugs: set[str] = set()
    covered_counts: dict[str, int] = {}
    had_error = False

    if enable_lingualibre:
        iso_codes = VIPI_TO_LL_ISO3.get(canon_lang, (canon_lang,))
        ll_cats = [f"Category:Lingua Libre pronunciation-{iso3}" for iso3 in iso_codes]
        for extra_cat in VIPI_TO_LL_EXTRA_CATEGORIES.get(canon_lang, ()):
            if extra_cat not in ll_cats:
                ll_cats.append(extra_cat)
        try:
            ll_titles = load_or_scan_titles_cache(
                meta_cache_dir / f"{canon_lang}-ll-titles.txt",
                categories=ll_cats,
                max_title_scan=max_title_scan,
                refresh=refresh_meta,
                client=http,
            )
            ll_entries = parse_titles_for_language(
                ll_titles, canon_lang, mode="lingualibre", max_phrase_words=1
            )
            ll_selected = select_surgical_head_titles(
                ll_entries,
                lang=canon_lang,
                missing_head_words=missing,
                ranker=ranker,
                clips_per_word=clips_per_word,
            )
            if ll_selected:
                ll_cands = batch_fetch_imageinfo_candidates(
                    ll_selected, lang=canon_lang, mode="lingualibre", client=http
                )
                for cand in ll_cands:
                    if cand.canonical_key not in missing or cand.slug in seen_slugs:
                        continue
                    seen_slugs.add(cand.slug)
                    results.append(cand)
                    if classify_license(cand.raw_license).allowed:
                        covered_counts[cand.canonical_key] = (
                            covered_counts.get(cand.canonical_key, 0) + 1
                        )
        except RuntimeError:
            had_error = True

    if enable_commons and not http.circuit_open:
        remaining_quota = {
            w: clips_per_word - covered_counts.get(w, 0)
            for w in missing
            if covered_counts.get(w, 0) < clips_per_word
        }
        cm_cats = list(VIPI_TO_COMMONS_CATEGORIES.get(canon_lang, ()))
        cm_prefixes = VIPI_TO_COMMONS_PREFIXES.get(canon_lang, ())
        if remaining_quota and (cm_cats or cm_prefixes):
            try:
                cm_titles = load_or_scan_titles_cache(
                    meta_cache_dir / f"{canon_lang}-commons-titles.txt",
                    categories=cm_cats,
                    prefixes=cm_prefixes,
                    max_title_scan=max_title_scan,
                    refresh=refresh_meta,
                    client=http,
                )
                cm_entries = parse_titles_for_language(
                    cm_titles, canon_lang, mode="commons", max_phrase_words=1
                )
                cm_selected = select_surgical_head_titles(
                    cm_entries,
                    lang=canon_lang,
                    missing_head_words=set(remaining_quota.keys()),
                    ranker=ranker,
                    per_word_quota=remaining_quota,
                    clips_per_word=clips_per_word,
                )
                if cm_selected:
                    cm_cands = batch_fetch_imageinfo_candidates(
                        cm_selected, lang=canon_lang, mode="commons", client=http
                    )
                    for cand in cm_cands:
                        if (
                            cand.canonical_key not in remaining_quota
                            or cand.slug in seen_slugs
                        ):
                            continue
                        seen_slugs.add(cand.slug)
                        results.append(cand)
            except RuntimeError:
                had_error = True

    if not had_error and not http.circuit_open:
        save_candidates_jsonl(cache_path, results)
        atomic_write_text(
            state_path,
            json.dumps(
                {
                    "lang": canon_lang,
                    "fingerprint": fp,
                    "missing_requested": len(missing),
                    "candidates_found": len(results),
                },
                sort_keys=True,
            )
            + "\n",
        )
    return results
