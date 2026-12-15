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

from ops.pronunciation_ingest.catalog import DEFAULT_CDN_BASE_URL, merge_catalog
from ops.pronunciation_ingest.downloader import (
    DEFAULT_DOWNLOAD_WORKERS,
    emit_progress,
    is_language_pack_complete,
)

from ops.pronunciation_ingest.dsp_cache import atomic_write_text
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
    VIPI_TO_COMMONS_CATEGORIES,
    VIPI_TO_COMMONS_PREFIXES,
    PoliteHttpClient,
    fetch_common_voice_hf,
    fetch_commons_category_audio,
    fetch_commons_prefix_audio,
    fetch_fleurs_split,
    fetch_kaikki_jsonl,
    fetch_lingualibre_category,
    fetch_shtooka_packs,
    fetch_tatoeba_audio,
    load_common_voice_tsv,
    load_fleurs_tsv,
    load_kaikki_jsonl,
    load_lingualibre_jsonl,
    load_shtooka_pack,
    load_tatoeba_audio,
)

DEFAULT_INGEST_SOURCES: tuple[str, ...] = (
    "lingualibre",
    "commons",
    "shtooka",
    "tatoeba",
    "fleurs",
    "common_voice",
)
ALL_SOURCE_NAMES = DEFAULT_INGEST_SOURCES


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


def load_offline_build_sources(
    *,
    lang: str,
    verifier: LicenseVerifier,
    lingualibre_jsonl: str | None = None,
    kaikki_jsonl: str | None = None,
    fetch_commons_meta: bool = False,
    shtooka_dir: str | None = None,
    common_voice_tsv: str | None = None,
    common_voice_clips: str | None = None,
    common_voice_durations: str | None = None,
    tatoeba_audio_csv: str | None = None,
    tatoeba_sentences_csv: str | None = None,
    tatoeba_audio_dir: str | None = None,
    fleurs_tsv: str | None = None,
    fleurs_locale: str | None = None,
    fleurs_audio_dir: str | None = None,
    audio_root: str | None = None,
) -> tuple[list[AudioCandidate], dict[str, str]]:
    """Load local dump sources specified via `build` CLI flags."""
    candidates: list[AudioCandidate] = []
    ipa_index: dict[str, str] = {}
    root = Path(audio_root) if audio_root else None

    if lingualibre_jsonl:
        candidates.extend(
            load_lingualibre_jsonl(
                Path(lingualibre_jsonl), lang_filter=lang, audio_root=root
            )
        )
    if kaikki_jsonl:
        kres = load_kaikki_jsonl(
            Path(kaikki_jsonl),
            lang_filter=lang,
            fetch_missing_commons=fetch_commons_meta,
            audio_root=root,
        )
        candidates.extend(kres.candidates)
        ipa_index.update(kres.ipa_by_key)
    if shtooka_dir:
        candidates.extend(load_shtooka_pack(Path(shtooka_dir), lang_filter=lang))
    if common_voice_tsv:
        candidates.extend(
            load_common_voice_tsv(
                Path(common_voice_tsv),
                lang=lang,
                clips_dir=Path(common_voice_clips) if common_voice_clips else None,
                durations_tsv=Path(common_voice_durations)
                if common_voice_durations
                else None,
            )
        )
    if tatoeba_audio_csv:
        candidates.extend(
            load_tatoeba_audio(
                Path(tatoeba_audio_csv),
                sentences_csv=Path(tatoeba_sentences_csv)
                if tatoeba_sentences_csv
                else None,
                lang_filter=lang,
                audio_dir=Path(tatoeba_audio_dir) if tatoeba_audio_dir else None,
                verifier=verifier,
                strict_filter=False,
            )
        )
    if fleurs_tsv and fleurs_locale:
        candidates.extend(
            load_fleurs_tsv(
                Path(fleurs_tsv),
                fleurs_locale=fleurs_locale,
                audio_dir=Path(fleurs_audio_dir) if fleurs_audio_dir else None,
            )
        )
    return candidates, ipa_index


def parse_language_selector(raw: str) -> list[str]:
    """Parse `--langs all` or comma-separated language list into canonical Vipi codes."""
    cleaned = raw.strip().lower()
    if cleaned in ("all", "all65", "*"):
        return list(ALL_SUPPORTED_LANGUAGES)
    langs: list[str] = []
    seen: set[str] = set()
    for part in cleaned.split(","):
        tok = part.strip()
        if not tok:
            continue
        code = canonical_lang_code(tok)
        if code not in seen:
            seen.add(code)
            langs.append(code)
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
) -> list[AudioCandidate]:
    """Load cached Commons metadata JSONL if sufficient for `requested_limit`, else crawl."""
    state_path = cache_path.with_suffix(".state.json")
    if not refresh and cache_path.is_file() and state_path.is_file():
        try:
            state = json.loads(state_path.read_text(encoding="utf-8"))
            cached_limit = int(state.get("limit", 0))
            exhausted = bool(state.get("exhausted", False))
            if exhausted or cached_limit >= requested_limit:
                cached = load_candidates_jsonl(cache_path, lang_filter=lang)
                return (
                    cached[:requested_limit]
                    if len(cached) > requested_limit
                    else cached
                )
        except (OSError, ValueError):
            pass

    crawled: list[AudioCandidate] = crawl_fn()
    save_candidates_jsonl(cache_path, crawled)
    atomic_write_text(
        state_path,
        json.dumps(
            {
                "lang": lang,
                "limit": requested_limit,
                "count": len(crawled),
                "exhausted": len(crawled) < requested_limit,
            },
            sort_keys=True,
        )
        + "\n",
    )
    return crawled


def collect_and_preselect_language(
    lang: str,
    *,
    cache_dir: Path,
    sources: tuple[str, ...] = DEFAULT_INGEST_SOURCES,
    frequency_files: list[Path] | None = None,
    fetch_freq_words: bool = True,
    fetch_kaikki_ipa: bool = False,
    max_core_terms: int = 5500,
    max_stage2_terms: int = 10000,
    max_meta_records: int = 25000,
    max_download_clips: int | None = None,
    clips_per_core_term: int = 2,
    clips_per_stage2_term: int = 1,
    fleurs_splits: tuple[str, ...] = ("dev", "test"),
    cv_splits: tuple[str, ...] = ("dev", "test"),
    bulk_fallback_only: bool = True,
    refresh_meta: bool = False,
    http_client: PoliteHttpClient | None = None,
) -> LanguageIngestPlan:
    """Gather multi-source metadata, verify licenses, and frequency-preselect top clips.

    When `bulk_fallback_only=True` (default), large HuggingFace audio archives (FLEURS /
    Common Voice 22.0) are automatically fetched whenever single-word Wikimedia/Shtooka
    sources yield fewer unique terms than `max_core_terms + max_stage2_terms` (or for
    all languages in `SPARSE_SINGLE_WORD_LANGS` like `ug`, `bs`, `el`, `hr`, `sw`), while
    high-resource languages avoid unnecessary multi-GB archive downloads.
    """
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

    raw_candidates: list[AudioCandidate] = []
    source_counts: dict[str, int] = {}

    # 1. Wikimedia Commons Lingua Libre (metadata-only 50/batch, 63/65 languages!).
    if "lingualibre" in enabled:
        ll_cands = _load_or_crawl_cached_meta(
            meta_cache_dir / f"{canon_lang}-ll.jsonl",
            lang=canon_lang,
            requested_limit=max_meta_records,
            refresh=refresh_meta,
            crawl_fn=lambda: fetch_lingualibre_category(
                canon_lang, limit=max_meta_records, client=client
            ),
        )
        raw_candidates.extend(ll_cands)
        source_counts["lingualibre"] = len(ll_cands)

    # 2. Wikimedia Commons Wiktionary/Studio categories + studio prefixes (e.g. Sw-ke-*, De-*).
    if "commons" in enabled:
        commons_budget = max_meta_records

        def _crawl_commons() -> list[AudioCandidate]:
            found: list[AudioCandidate] = []
            seen_slugs: set[str] = set()
            sources_spec = (
                (
                    fetch_commons_prefix_audio,
                    VIPI_TO_COMMONS_PREFIXES.get(canon_lang, ()),
                ),
                (
                    fetch_commons_category_audio,
                    VIPI_TO_COMMONS_CATEGORIES.get(canon_lang, ()),
                ),
            )
            for fetch_fn, keys in sources_spec:
                for key in keys:
                    if len(found) >= commons_budget:
                        return found
                    try:
                        batch = fetch_fn(
                            key,
                            limit=commons_budget - len(found),
                            lang_filter=canon_lang,
                            client=client,
                        )
                    except RuntimeError:
                        continue
                    for c in batch:
                        if c.slug not in seen_slugs:
                            seen_slugs.add(c.slug)
                            found.append(c)
            return found

        commons_cands = _load_or_crawl_cached_meta(
            meta_cache_dir / f"{canon_lang}-commons.jsonl",
            lang=canon_lang,
            requested_limit=commons_budget,
            refresh=refresh_meta,
            crawl_fn=_crawl_commons,
        )
        raw_candidates.extend(commons_cands)
        source_counts["commons"] = len(commons_cands)

    # 3. Shtooka SWAC (verified allowlisted packs + Commons Shtooka fallback).
    if "shtooka" in enabled:
        shtooka_cands = fetch_shtooka_packs(
            canon_lang,
            cache_dir,
            http_client=client,
            allow_commons_fallback=("commons" not in enabled),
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

    # Check how many license-allowlisted unique terms we already have from single-word sources.
    target_unique_terms = max_core_terms + max_stage2_terms
    current_unique = len(
        {
            c.canonical_key
            for c in raw_candidates
            if c.lang == canon_lang and classify_license(c.raw_license).allowed
        }
    )
    need_bulk = (not bulk_fallback_only) or (current_unique < target_unique_terms)

    # 5. Google FLEURS (CC-BY-4.0, 60/65 languages) — essential for bs, hr, el, sw, etc.
    if "fleurs" in enabled and need_bulk:
        fleurs_budget = max(100, target_unique_terms - current_unique)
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
        current_unique = len(
            {
                c.canonical_key
                for c in raw_candidates
                if c.lang == canon_lang and classify_license(c.raw_license).allowed
            }
        )

    # 6. Mozilla Common Voice 22.0 (CC0-1.0, 58/65 languages) — essential for ug, eo, ht, sq, el!
    need_cv = (not bulk_fallback_only) or (current_unique < target_unique_terms)
    if "common_voice" in enabled and need_cv:
        cv_budget = max(100, target_unique_terms - current_unique)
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
    max_core_terms: int = 5500,
    max_core_bytes: int = 15_500_000,
    max_stage2_terms: int = 10000,
    max_meta_records: int = 25000,
    max_download_clips: int | None = None,
    download_delay: float = 0.20,
    target_k: int = 100,
    min_buckets: int = 64,
    include_core_in_buckets: bool = False,
    bulk_fallback_only: bool = True,
    refresh_meta: bool = False,
    pack_rev: int = 1,
    cdn_base_url: str = DEFAULT_CDN_BASE_URL,
    workers: int | None = None,
    download_workers: int = DEFAULT_DOWNLOAD_WORKERS,
    skip_existing: bool = True,
    continue_on_error: bool = False,
) -> dict[str, object]:
    """Run full multi-source metadata crawl -> preselect -> download -> DSP -> `.vpack` across `langs`."""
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
            core_stats = build_report.get("core_pack_stats")
            bkt_stats = build_report.get("bucket_report")
            c_terms = (
                core_stats.get("term_cnt", 0) if isinstance(core_stats, dict) else 0
            )
            c_bytes = (
                core_stats.get("total_bytes", 0) if isinstance(core_stats, dict) else 0
            )
            s2_terms = (
                bkt_stats.get("total_terms", 0) if isinstance(bkt_stats, dict) else 0
            )
            s2_bkts = (
                bkt_stats.get("num_buckets", 0) if isinstance(bkt_stats, dict) else 0
            )
            emit_progress(
                f"{prefix} DONE core={c_terms} terms ({int(c_bytes) / 1_000_000:.2f} MB), "
                f"stage2={s2_terms} terms ({s2_bkts} buckets), "
                f"elapsed={time.monotonic() - lang_started:.1f}s"
            )
            results[canon_lang] = {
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
            built_langs.append(canon_lang)
        except Exception as exc:
            emit_progress(f"{prefix} ERROR {type(exc).__name__}: {exc}")
            if not continue_on_error:
                raise
            errors[canon_lang] = f"{type(exc).__name__}: {exc}"

    merged_report: dict[str, object] | None = None
    if built_langs:
        merged_report = merge_catalog(
            [output_dir],
            output_dir,
            cdn_base_url=cdn_base_url,
            copy_assets=False,
        )

    return {
        "requested_langs": [canonical_lang_code(x) for x in langs],
        "built_langs": built_langs,
        "skipped_langs": skipped_langs,
        "errors": errors,
        "merged_catalog": merged_report,
        "languages": results,
    }
