"""Multi-source deep pronunciation orchestrator across all 65 supported Vipi languages.

Coordinates bulk-first zero-Wikimedia-throttle sources (Shtooka SWAC, Google FLEURS,
Mozilla Common Voice 22.0, Tatoeba) AND Wikimedia Commons metadata-first crawling
(Lingua Libre + Wiktionary studio categories/prefixes + optional Kaikki IPA), then
filters licenses and frequency-ranks metadata BEFORE downloading raw audio.
"""

from __future__ import annotations

import json
import time
from collections.abc import Callable
from dataclasses import dataclass, field
from pathlib import Path

from ops.pronunciation_ingest.catalog import (
    DEFAULT_CDN_BASE_URL,
    DEFAULT_MAX_CORE_BYTES,
    MAX_ALLOWED_CORE_BYTES,
    merge_catalog,
)
from ops.pronunciation_ingest.downloader import (
    DEFAULT_DOWNLOAD_WORKERS,
    emit_progress,
    is_language_pack_complete,
)

from ops.pronunciation_ingest.dsp_cache import atomic_write_text
from ops.pronunciation_ingest.freq_ranker import SurfaceFrequencyRanker
from ops.pronunciation_ingest.license_policy import LicenseVerifier, classify_license
from ops.pronunciation_ingest.models import AudioCandidate
from ops.pronunciation_ingest.normalizer import (
    ALL_SUPPORTED_LANGUAGES,
    canonical_lang_code,
)
from ops.pronunciation_ingest.preselector import (
    PreselectionResult,
    fetch_frequency_words,
    load_candidates_jsonl,
    preselect_candidates,
    save_candidates_jsonl,
)
from ops.pronunciation_ingest.sources import (
    DEFAULT_ZIPF_HEAD_FILL_TOP,
    PoliteHttpClient,
    fetch_common_voice_hf,
    fetch_commons_az,
    fetch_fleurs_split,
    fetch_kaikki_jsonl,
    fetch_lingualibre_category_az,
    fetch_shtooka_packs,
    fetch_tatoeba_audio,
    fetch_zipf_head_gap_candidates,
    find_missing_zipf_head_words,
    load_commons_studio_candidates,
    load_cv_extracted_candidates,
    load_kaikki_jsonl,
    load_offline_build_sources,
    load_wikipa_candidates,
    materialize_wikipa_audio,
)

__all__ = [
    "ALL_SOURCE_NAMES",
    "DEFAULT_INGEST_SOURCES",
    "LanguageIngestPlan",
    "collect_and_preselect_language",
    "load_offline_build_sources",
    "parse_language_selector",
    "run_multi_language_ingest",
]

DEFAULT_INGEST_SOURCES: tuple[str, ...] = (
    "wikipa",
    "commons_studio",
    "lingualibre",
    "commons",
    "shtooka",
    "tatoeba",
    "cv_extracted",
    "fleurs",
    "common_voice",
)
ALL_SOURCE_NAMES = DEFAULT_INGEST_SOURCES


def _count_allowlisted_single_words(
    candidates: list[AudioCandidate], canon_lang: str
) -> int:
    return len(
        {
            c.canonical_key
            for c in candidates
            if c.lang == canon_lang
            and not c.is_phrase
            and classify_license(c.raw_license).allowed
        }
    )


@dataclass(slots=True)
class LanguageIngestPlan:
    """Prepared, license-verified, frequency-preselected build inputs for one language."""

    lang: str
    candidates: list[AudioCandidate]
    frequency_files: list[Path]
    ipa_index: dict[str, str]
    verifier: LicenseVerifier
    preselection: PreselectionResult
    source_counts: dict[str, int] = field(default_factory=dict)


def parse_language_selector(raw: str) -> list[str]:
    """Parse `--langs all` or comma-separated language list into canonical Vipi codes."""
    cleaned = raw.strip().lower()
    if cleaned in ("all", "all65", "*"):
        return list(ALL_SUPPORTED_LANGUAGES)
    langs = list(
        dict.fromkeys(
            canonical_lang_code(part.strip())
            for part in cleaned.split(",")
            if part.strip()
        )
    )
    if not langs:
        raise ValueError(f"No valid languages parsed from {raw!r}")
    return langs


def _load_or_crawl_cached_meta(
    cache_path: Path,
    *,
    lang: str,
    requested_limit: int,
    refresh: bool,
    crawl_fn,
    client: PoliteHttpClient | None = None,
) -> list[AudioCandidate]:
    """Load cached A–Z Commons metadata JSONL if sufficient for `requested_limit`, else crawl."""
    state_path = cache_path.with_suffix(".state.json")
    if not refresh and cache_path.is_file() and state_path.is_file():
        try:
            st = json.loads(state_path.read_text(encoding="utf-8"))
            if bool(st.get("az_ranked")) and (
                bool(st.get("exhausted")) or int(st.get("limit", 0)) >= requested_limit
            ):
                cached = load_candidates_jsonl(cache_path, lang_filter=lang)
                return cached[:requested_limit]
        except (OSError, ValueError):
            pass

    crawled: list[AudioCandidate] = crawl_fn()
    if not crawled and client is not None and client.circuit_open:
        return crawled
    save_candidates_jsonl(cache_path, crawled)
    state_payload = {
        "lang": lang,
        "limit": requested_limit,
        "count": len(crawled),
        "exhausted": len(crawled) < requested_limit,
        "az_ranked": True,
    }
    atomic_write_text(state_path, json.dumps(state_payload, sort_keys=True) + "\n")
    return crawled


def collect_and_preselect_language(
    lang: str,
    *,
    cache_dir: Path,
    sources: tuple[str, ...] = DEFAULT_INGEST_SOURCES,
    frequency_files: list[Path] | None = None,
    fetch_freq_words: bool = True,
    fetch_kaikki_ipa: bool = False,
    max_core_terms: int = 10_000,
    max_stage2_terms: int = 40_000,
    max_meta_records: int = 60_000,
    max_download_clips: int | None = None,
    clips_per_core_term: int = 2,
    clips_per_stage2_term: int = 1,
    fleurs_splits: tuple[str, ...] = ("dev", "test"),
    cv_splits: tuple[str, ...] = ("dev", "test"),
    bulk_fallback_only: bool = True,
    wikipa_dir: Path | None = None,
    studio_dir: Path | None = None,
    cv_extracted_dir: Path | None = None,
    wikimedia_fallback_only: bool = True,
    zipf_head_fill_top: int = DEFAULT_ZIPF_HEAD_FILL_TOP,
    refresh_meta: bool = False,
    http_client: PoliteHttpClient | None = None,
) -> LanguageIngestPlan:
    """Gather multi-source metadata, verify licenses, and frequency-preselect top clips."""
    canon_lang = canonical_lang_code(lang)
    client = http_client or PoliteHttpClient(min_interval_sec=0.20)
    meta_cache_dir = cache_dir / "commons_meta"
    meta_cache_dir.mkdir(parents=True, exist_ok=True)

    enabled = {s.strip().lower() for s in sources}
    freq_paths: list[Path] = list(frequency_files or [])
    if fetch_freq_words:
        fw_path = fetch_frequency_words(canon_lang, cache_dir, client=client)
        if fw_path is not None and fw_path not in freq_paths:
            freq_paths.append(fw_path)

    ipa_index: dict[str, str] = {}
    if fetch_kaikki_ipa:
        kaikki_path = fetch_kaikki_jsonl(canon_lang, cache_dir, client=client)
        if kaikki_path is not None:
            kres = load_kaikki_jsonl(
                kaikki_path, lang_filter=canon_lang, fetch_missing_commons=False
            )
            ipa_index.update(kres.ipa_by_key)

    az_ranker = SurfaceFrequencyRanker(canon_lang, frequency_files=freq_paths)
    enrich_limit = min(
        max_meta_records, max(300, (max_core_terms + max_stage2_terms) * 2 + 200)
    )

    raw_candidates: list[AudioCandidate] = []
    source_counts: dict[str, int] = {}

    # 0. Local zero-throttle isolated studio sources: WikIPA + Commons Studio.
    if "wikipa" in enabled and wikipa_dir is not None:
        wikipa_cands = load_wikipa_candidates(
            canon_lang, wikipa_dir, cache_dir, refresh=refresh_meta
        )
        raw_candidates.extend(wikipa_cands)
        source_counts["wikipa"] = len(wikipa_cands)

    if "commons_studio" in enabled and studio_dir is not None:
        studio_cands = load_commons_studio_candidates(canon_lang, studio_dir)
        raw_candidates.extend(studio_cands)
        source_counts["commons_studio"] = len(studio_cands)

    local_studio_words = _count_allowlisted_single_words(raw_candidates, canon_lang)
    skip_wikimedia = (
        wikimedia_fallback_only
        and (wikipa_dir is not None or studio_dir is not None)
        and local_studio_words > 0
        and local_studio_words >= max_core_terms
    )

    # 0b. Surgical Top-N Zipf head-gap fill from Wikimedia even when full crawl is skipped!
    if (
        skip_wikimedia
        and zipf_head_fill_top > 0
        and ("lingualibre" in enabled or "commons" in enabled)
    ):
        missing_head = find_missing_zipf_head_words(
            canon_lang,
            raw_candidates,
            az_ranker,
            top_n=zipf_head_fill_top,
            allow_seed_fallback=fetch_freq_words,
        )
        if missing_head:
            head_cands = fetch_zipf_head_gap_candidates(
                canon_lang,
                missing_head_words=set(missing_head),
                ranker=az_ranker,
                meta_cache_dir=meta_cache_dir,
                enable_lingualibre=("lingualibre" in enabled),
                enable_commons=("commons" in enabled),
                refresh_meta=refresh_meta,
                client=client,
            )
            raw_candidates.extend(head_cands)
            source_counts["zipf_head_fill"] = len(head_cands)

    # 1. Wikimedia Commons Lingua Libre (2-phase full A–Z title scan -> RAM rank -> imageinfo).
    if "lingualibre" in enabled and not skip_wikimedia:
        ll_cands = _load_or_crawl_cached_meta(
            meta_cache_dir / f"{canon_lang}-ll.jsonl",
            lang=canon_lang,
            requested_limit=enrich_limit,
            refresh=refresh_meta,
            client=client,
            crawl_fn=lambda: fetch_lingualibre_category_az(
                canon_lang,
                ranker=az_ranker,
                limit=enrich_limit,
                core_term_window=max_core_terms,
                titles_cache_path=meta_cache_dir / f"{canon_lang}-ll-titles.txt",
                refresh_titles=refresh_meta,
                client=client,
            ),
        )
        raw_candidates.extend(ll_cands)
        source_counts["lingualibre"] = len(ll_cands)

    # 2. Wikimedia Commons Wiktionary/Studio categories + prefixes (2-phase A–Z ranked).
    if "commons" in enabled and not skip_wikimedia:
        commons_cands = _load_or_crawl_cached_meta(
            meta_cache_dir / f"{canon_lang}-commons.jsonl",
            lang=canon_lang,
            requested_limit=enrich_limit,
            refresh=refresh_meta,
            client=client,
            crawl_fn=lambda: fetch_commons_az(
                canon_lang,
                ranker=az_ranker,
                limit=enrich_limit,
                core_term_window=max_core_terms,
                titles_cache_path=meta_cache_dir / f"{canon_lang}-commons-titles.txt",
                refresh_titles=refresh_meta,
                client=client,
            ),
        )
        raw_candidates.extend(commons_cands)
        source_counts["commons"] = len(commons_cands)

    # 3. Shtooka SWAC (verified allowlisted packs + Commons Shtooka fallback).
    if "shtooka" in enabled:
        shtooka_cands = fetch_shtooka_packs(
            canon_lang,
            cache_dir,
            http_client=client,
            allow_commons_fallback=("commons" not in enabled and not skip_wikimedia),
            commons_limit=min(1000, max_meta_records),
        )
        raw_candidates.extend(shtooka_cands)
        source_counts["shtooka"] = len(shtooka_cands)

    # 4. Tatoeba strictly allowlisted CC0 / CC-BY / CC-BY-SA short utterances.
    if "tatoeba" in enabled:
        tatoeba_cap = min(1000, max_core_terms + max_stage2_terms)
        tatoeba_cands = fetch_tatoeba_audio(
            canon_lang, cache_dir, max_clips=tatoeba_cap, client=client
        )
        raw_candidates.extend(tatoeba_cands)
        source_counts["tatoeba"] = len(tatoeba_cands)

    # 4b. Pre-extracted GPU forced-alignment single-word clips (`cv_extracted`, local zero-throttle).
    if "cv_extracted" in enabled and cv_extracted_dir is not None:
        cv_ext_cands = load_cv_extracted_candidates(canon_lang, cv_extracted_dir)
        raw_candidates.extend(cv_ext_cands)
        source_counts["cv_extracted"] = len(cv_ext_cands)

    # Pull bulk corpora (FLEURS / Common Voice) ONLY when single-word coverage < max_core_terms.
    target_unique_terms = max_core_terms + max_stage2_terms
    current_single_words = _count_allowlisted_single_words(raw_candidates, canon_lang)
    need_bulk = (not bulk_fallback_only) or (current_single_words < max_core_terms)

    # 5. Google FLEURS (CC-BY-4.0, 60/65 languages, <= 2 words normal / <= 3 ultra-sparse).
    if "fleurs" in enabled and need_bulk:
        fleurs_budget = max(100, target_unique_terms - current_single_words)
        eff_splits = (
            ("dev", "test", "train")
            if canon_lang in ("bs", "hr", "lt", "sl")
            and fleurs_splits == ("dev", "test")
            else fleurs_splits
        )
        fleurs_cands = fetch_fleurs_split(
            canon_lang,
            cache_dir,
            splits=eff_splits,
            max_clips=fleurs_budget,
            client=client,
        )
        raw_candidates.extend(fleurs_cands)
        source_counts["fleurs"] = len(fleurs_cands)
        current_single_words = _count_allowlisted_single_words(
            raw_candidates, canon_lang
        )

    # 6. Mozilla Common Voice 22.0 (CC0-1.0, 58/65 languages, <= 2 words / <= 3 ultra-sparse).
    need_cv = (not bulk_fallback_only) or (current_single_words < max_core_terms)
    if "common_voice" in enabled and need_cv:
        cv_budget = max(100, target_unique_terms - current_single_words)
        cv_cands = fetch_common_voice_hf(
            canon_lang,
            cache_dir,
            splits=cv_splits,
            max_clips=cv_budget,
            client=client,
        )
        raw_candidates.extend(cv_cands)
        source_counts["common_voice"] = len(cv_cands)

    # 7. HARD LICENSE GATE ON METADATA FIRST (ZERO disallowed audio downloads!).
    gate = LicenseVerifier()
    verified = gate.filter_candidates(raw_candidates)

    # 8. Frequency-prioritized metadata pre-selection BEFORE downloading raw audio!
    preselection = preselect_candidates(
        canon_lang,
        verified,
        frequency_files=freq_paths,
        max_core_terms=max_core_terms,
        max_stage2_terms=max_stage2_terms,
        clips_per_core_term=clips_per_core_term,
        clips_per_stage2_term=clips_per_stage2_term,
        max_total_clips=max_download_clips,
    )

    return LanguageIngestPlan(
        lang=canon_lang,
        candidates=preselection.selected_candidates,
        frequency_files=freq_paths,
        ipa_index=ipa_index,
        verifier=gate,
        preselection=preselection,
        source_counts=source_counts,
    )


def run_multi_language_ingest(
    *,
    langs: list[str],
    output_dir: Path,
    cache_dir: Path,
    build_fn: Callable[..., dict[str, object]],
    sources: tuple[str, ...] = DEFAULT_INGEST_SOURCES,
    frequency_files: list[Path] | None = None,
    fetch_freq_words: bool = True,
    fetch_kaikki_ipa: bool = False,
    max_core_terms: int = 10_000,
    max_core_bytes: int = DEFAULT_MAX_CORE_BYTES,
    max_stage2_terms: int = 40_000,
    max_meta_records: int = 60_000,
    max_download_clips: int | None = None,
    download_delay: float = 0.20,
    target_k: int = 80,
    min_buckets: int = 64,
    include_core_in_buckets: bool = False,
    bulk_fallback_only: bool = True,
    wikipa_dir: Path | None = None,
    studio_dir: Path | None = None,
    cv_extracted_dir: Path | None = None,
    wikimedia_fallback_only: bool = True,
    zipf_head_fill_top: int = DEFAULT_ZIPF_HEAD_FILL_TOP,
    refresh_meta: bool = False,
    pack_rev: int = 1,
    cdn_base_url: str = DEFAULT_CDN_BASE_URL,
    workers: int | None = None,
    download_workers: int = DEFAULT_DOWNLOAD_WORKERS,
    skip_existing: bool = True,
    continue_on_error: bool = False,
) -> dict[str, object]:
    """Run full multi-source metadata crawl -> preselect -> download -> DSP -> `.vpack` across `langs`."""
    if not (64 < max_core_bytes <= MAX_ALLOWED_CORE_BYTES):
        raise ValueError(
            f"max_core_bytes must be in (64, {MAX_ALLOWED_CORE_BYTES}], got {max_core_bytes}"
        )
    output_dir.mkdir(parents=True, exist_ok=True)
    cache_dir.mkdir(parents=True, exist_ok=True)
    client = PoliteHttpClient(min_interval_sec=max(0.0, download_delay))
    conditioned_cache = cache_dir / "conditioned_opus"
    raw_dl_dir = cache_dir / "raw_downloads"

    results: dict[str, object] = {}
    errors: dict[str, str] = {}
    built_langs: list[str] = []
    skipped_langs: list[str] = []
    total_langs = len(langs)

    for idx, raw_lang in enumerate(langs, start=1):
        canon_lang = canonical_lang_code(raw_lang)
        prefix = f"[{idx}/{total_langs} {canon_lang}]"
        lang_started = time.monotonic()
        if skip_existing:
            ok, existing_terms, existing_bytes = is_language_pack_complete(
                output_dir, canon_lang
            )
            if ok:
                emit_progress(
                    f"{prefix} SKIP already built & verified "
                    f"(core={existing_terms} terms, {existing_bytes / 1_000_000:.2f} MB)"
                )
                built_langs.append(canon_lang)
                skipped_langs.append(canon_lang)
                results[canon_lang] = {
                    "skipped": True,
                    "core_terms": existing_terms,
                    "core_bytes": existing_bytes,
                }
                continue
        try:
            emit_progress(f"{prefix} crawling metadata...")
            plan = collect_and_preselect_language(
                canon_lang,
                cache_dir=cache_dir,
                sources=sources,
                frequency_files=frequency_files,
                fetch_freq_words=fetch_freq_words,
                fetch_kaikki_ipa=fetch_kaikki_ipa,
                max_core_terms=max_core_terms,
                max_stage2_terms=max_stage2_terms,
                max_meta_records=max_meta_records,
                max_download_clips=max_download_clips,
                bulk_fallback_only=bulk_fallback_only,
                wikipa_dir=wikipa_dir,
                studio_dir=studio_dir,
                cv_extracted_dir=cv_extracted_dir,
                wikimedia_fallback_only=wikimedia_fallback_only,
                zipf_head_fill_top=zipf_head_fill_top,
                refresh_meta=refresh_meta,
                http_client=client,
            )
            plan.verifier.write_audit_log(
                output_dir / f"{canon_lang}-crawl-license-audit.json"
            )
            if not plan.candidates:
                raise RuntimeError(
                    f"No allowlisted audio candidates discovered for {canon_lang} "
                    f"(sources={plan.source_counts})"
                )
            wikipa_mat: dict[str, int] | None = None
            if wikipa_dir is not None:
                wikipa_mat = materialize_wikipa_audio(
                    plan.candidates, wikipa_dir, cache_dir
                )
                if wikipa_mat["extracted"] or wikipa_mat["already_cached"]:
                    emit_progress(
                        f"{prefix} wikipa audio ready "
                        f"(extracted={wikipa_mat['extracted']}, "
                        f"cached={wikipa_mat['already_cached']}, "
                        f"shards={wikipa_mat['shards_read']})"
                    )

            build_report = build_fn(
                lang=canon_lang,
                candidates=plan.candidates,
                output_dir=output_dir,
                frequency_files=plan.frequency_files,
                ipa_index=plan.ipa_index,
                download_dir=raw_dl_dir,
                cache_dir=conditioned_cache,
                workers=workers,
                download_workers=download_workers,
                progress_prefix=prefix,
                http_client=client,
                max_core_terms=max_core_terms,
                max_core_bytes=max_core_bytes,
                target_k=target_k,
                min_buckets=min_buckets,
                include_core_in_buckets=include_core_in_buckets,
                pack_rev=pack_rev,
                cdn_base_url=cdn_base_url,
            )
            cs = build_report.get("core_pack_stats")
            bs = build_report.get("bucket_report")
            c_terms = cs.get("term_cnt", 0) if isinstance(cs, dict) else 0
            c_bytes = cs.get("total_bytes", 0) if isinstance(cs, dict) else 0
            s2_terms = bs.get("total_terms", 0) if isinstance(bs, dict) else 0
            s2_bkts = bs.get("num_buckets", 0) if isinstance(bs, dict) else 0
            emit_progress(
                f"{prefix} DONE core={c_terms} terms ({int(c_bytes) / 1_000_000:.2f} MB), "
                f"stage2={s2_terms} terms ({s2_bkts} buckets), "
                f"elapsed={time.monotonic() - lang_started:.1f}s"
            )
            lang_entry: dict[str, object] = {
                "source_counts": plan.source_counts,
                "preselection": {
                    "provisional_anchor": plan.preselection.provisional_anchor_key,
                    "verified_input": plan.preselection.total_verified_input,
                    "unique_terms_input": plan.preselection.unique_terms_input,
                    "selected_clips": len(plan.candidates),
                    "selected_terms": plan.preselection.selected_terms,
                },
                "build": build_report,
            }
            if wikipa_mat is not None:
                lang_entry["wikipa_materialized"] = wikipa_mat
            results[canon_lang] = lang_entry
            built_langs.append(canon_lang)
        except Exception as exc:
            emit_progress(f"{prefix} ERROR {type(exc).__name__}: {exc}")
            if not continue_on_error:
                raise
            errors[canon_lang] = f"{type(exc).__name__}: {exc}"
            if client.circuit_open:
                client.reset_circuit_breaker()
                client.min_interval_sec = min(
                    2.5, max(client.min_interval_sec * 1.5, 1.0)
                )
                time.sleep(15.0)

    merged_report = (
        merge_catalog(
            [output_dir], output_dir, cdn_base_url=cdn_base_url, copy_assets=False
        )
        if built_langs
        else None
    )

    return {
        "requested_langs": [canonical_lang_code(x) for x in langs],
        "built_langs": built_langs,
        "skipped_langs": skipped_langs,
        "errors": errors,
        "merged_catalog": merged_report,
        "languages": results,
    }
