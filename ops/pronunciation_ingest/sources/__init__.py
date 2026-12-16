"""Unified exports for all commercial-safe open pronunciation source connectors."""

from __future__ import annotations

from pathlib import Path

from ops.pronunciation_ingest.license_policy import LicenseVerifier
from ops.pronunciation_ingest.models import AudioCandidate
from ops.pronunciation_ingest.sources.common_voice import (
    fetch_common_voice_hf,
    load_common_voice_tsv,
)
from ops.pronunciation_ingest.sources.commons_studio import (
    COMMONS_STUDIO_SOURCE_ID,
    DEFAULT_API_INTERVAL_SEC,
    DEFAULT_MAX_CATEGORY_FILES,
    DEFAULT_MAX_NEW_WORDS,
    DEFAULT_STUDIO_DIR,
    DEFAULT_STUDIO_LOCK_FILE,
    DEFAULT_TOP_FREQ_WINDOW,
    DEFAULT_UPLOAD_INTERVAL_SEC,
    DEFAULT_UPLOAD_WORKERS,
    GERMAN_GRAMMAR_SUBCATEGORIES,
    STUDIO_USER_AGENT,
    WIKTIONARY_PROBE_TEMPLATES,
    StudioGapPlan,
    acquire_wikimedia_fetch_lock,
    build_wikimedia_api_client,
    build_wikimedia_upload_client,
    build_wiktionary_probe_titles,
    fetch_commons_studio_language,
    load_commons_studio_candidates,
    load_wikipa_covered_words,
    plan_studio_language_gaps,
    studio_categories_for_language,
)
from ops.pronunciation_ingest.sources.cv_extracted import (
    CV_EXTRACTED_SOURCE_ID,
    load_cv_extracted_candidates,
)
from ops.pronunciation_ingest.sources.commons_az import (
    DEFAULT_MAX_TITLE_SCAN,
    ParsedTitleEntry,
    batch_fetch_imageinfo_candidates,
    fetch_category_file_counts,
    fetch_commons_az,
    fetch_lingualibre_category_az,
    load_or_scan_titles_cache,
    parse_titles_for_language,
    scan_allpages_prefix_titles,
    scan_category_titles,
    select_top_az_titles,
)
from ops.pronunciation_ingest.sources.fleurs import (
    FLEURS_LOCALE_MAP,
    fetch_fleurs_split,
    load_fleurs_tsv,
    resolve_fleurs_locale,
)
from ops.pronunciation_ingest.sources.http_client import (
    DEFAULT_USER_AGENT,
    HttpCircuitBreakerOpenError,
    PoliteHttpClient,
    close_thread_connections,
    parse_retry_after,
)
from ops.pronunciation_ingest.sources.lang_catalog import (
    SHTOOKA_COMMONS_CATEGORIES,
    SPARSE_SINGLE_WORD_LANGS,
    ULTRA_SPARSE_LANGS,
    VIPI_TO_COMMONS_CATEGORIES,
    VIPI_TO_COMMONS_PREFIXES,
    VIPI_TO_CV_LOCALE,
    VIPI_TO_FLEURS_LOCALE,
    VIPI_TO_FREQWORDS_CODE,
    VIPI_TO_KAIKKI_NAME,
    VIPI_TO_LL_EXTRA_CATEGORIES,
    VIPI_TO_LL_ISO3,
    VIPI_TO_TATOEBA_ISO3,
)
from ops.pronunciation_ingest.sources.lingualibre import (
    build_lingualibre_sparql_query,
    fetch_lingualibre_category,
    fetch_lingualibre_sparql,
    fetch_lingualibre_words,
    infer_hyphenated_speakers,
    is_lingualibre_style_title,
    load_lingualibre_jsonl,
    parse_lingualibre_filename,
)
from ops.pronunciation_ingest.sources.shtooka import (
    SHTOOKA_ALLOWLISTED_PACKS,
    fetch_shtooka_packs,
    load_shtooka_pack,
    parse_swac_index_tags,
)
from ops.pronunciation_ingest.sources.tatoeba import (
    fetch_tatoeba_audio,
    load_tatoeba_audio,
    load_tatoeba_sentences_map,
)
from ops.pronunciation_ingest.sources.kaikki import (
    KaikkiExtractionResult,
    fetch_kaikki_jsonl,
    load_kaikki_jsonl,
)
from ops.pronunciation_ingest.sources.wikipa import (
    WIKIPA_BASE_URL,
    WIKIPA_DATASET_URL,
    WIKIPA_EXCLUDED_ISO,
    WIKIPA_LICENSE,
    WIKIPA_SOURCE_ID,
    build_or_load_wikipa_index,
    discover_wikipa_shards,
    format_wikipa_ipa,
    load_wikipa_candidates,
    map_wikipa_lang,
    materialize_wikipa_audio,
)
from ops.pronunciation_ingest.sources.wiktionary_commons import (
    CommonsFileMeta,
    fetch_commons_category_audio,
    fetch_commons_file_metadata,
    fetch_commons_prefix_audio,
    parse_commons_audio_filename,
)
from ops.pronunciation_ingest.sources.zipf_head_fill import (
    DEFAULT_ZIPF_HEAD_FILL_TOP,
    fetch_zipf_head_gap_candidates,
    find_missing_zipf_head_words,
    select_surgical_head_titles,
)

__all__ = [
    "COMMONS_STUDIO_SOURCE_ID",
    "CV_EXTRACTED_SOURCE_ID",
    "CommonsFileMeta",
    "DEFAULT_API_INTERVAL_SEC",
    "DEFAULT_MAX_CATEGORY_FILES",
    "DEFAULT_MAX_NEW_WORDS",
    "DEFAULT_MAX_TITLE_SCAN",
    "DEFAULT_STUDIO_DIR",
    "DEFAULT_STUDIO_LOCK_FILE",
    "DEFAULT_TOP_FREQ_WINDOW",
    "DEFAULT_UPLOAD_INTERVAL_SEC",
    "DEFAULT_UPLOAD_WORKERS",
    "DEFAULT_USER_AGENT",
    "DEFAULT_ZIPF_HEAD_FILL_TOP",
    "FLEURS_LOCALE_MAP",
    "GERMAN_GRAMMAR_SUBCATEGORIES",
    "HttpCircuitBreakerOpenError",
    "KaikkiExtractionResult",
    "ParsedTitleEntry",
    "PoliteHttpClient",
    "SHTOOKA_ALLOWLISTED_PACKS",
    "SHTOOKA_COMMONS_CATEGORIES",
    "SPARSE_SINGLE_WORD_LANGS",
    "STUDIO_USER_AGENT",
    "StudioGapPlan",
    "ULTRA_SPARSE_LANGS",
    "VIPI_TO_COMMONS_CATEGORIES",
    "VIPI_TO_COMMONS_PREFIXES",
    "VIPI_TO_CV_LOCALE",
    "VIPI_TO_FLEURS_LOCALE",
    "VIPI_TO_FREQWORDS_CODE",
    "VIPI_TO_KAIKKI_NAME",
    "VIPI_TO_LL_EXTRA_CATEGORIES",
    "VIPI_TO_LL_ISO3",
    "VIPI_TO_TATOEBA_ISO3",
    "WIKIPA_BASE_URL",
    "WIKIPA_DATASET_URL",
    "WIKIPA_EXCLUDED_ISO",
    "WIKIPA_LICENSE",
    "WIKIPA_SOURCE_ID",
    "WIKTIONARY_PROBE_TEMPLATES",
    "acquire_wikimedia_fetch_lock",
    "batch_fetch_imageinfo_candidates",
    "build_lingualibre_sparql_query",
    "build_or_load_wikipa_index",
    "build_wikimedia_api_client",
    "build_wikimedia_upload_client",
    "build_wiktionary_probe_titles",
    "close_thread_connections",
    "discover_wikipa_shards",
    "fetch_category_file_counts",
    "fetch_common_voice_hf",
    "fetch_commons_az",
    "fetch_commons_category_audio",
    "fetch_commons_file_metadata",
    "fetch_commons_prefix_audio",
    "fetch_commons_studio_language",
    "fetch_fleurs_split",
    "fetch_kaikki_jsonl",
    "fetch_lingualibre_category",
    "fetch_lingualibre_category_az",
    "fetch_lingualibre_sparql",
    "fetch_lingualibre_words",
    "fetch_shtooka_packs",
    "fetch_tatoeba_audio",
    "fetch_zipf_head_gap_candidates",
    "find_missing_zipf_head_words",
    "format_wikipa_ipa",
    "infer_hyphenated_speakers",
    "is_lingualibre_style_title",
    "load_common_voice_tsv",
    "load_commons_studio_candidates",
    "load_cv_extracted_candidates",
    "load_fleurs_tsv",
    "load_kaikki_jsonl",
    "load_lingualibre_jsonl",
    "load_offline_build_sources",
    "load_or_scan_titles_cache",
    "load_shtooka_pack",
    "load_tatoeba_audio",
    "load_tatoeba_sentences_map",
    "load_wikipa_candidates",
    "load_wikipa_covered_words",
    "map_wikipa_lang",
    "materialize_wikipa_audio",
    "parse_commons_audio_filename",
    "parse_lingualibre_filename",
    "parse_retry_after",
    "parse_swac_index_tags",
    "parse_titles_for_language",
    "plan_studio_language_gaps",
    "resolve_fleurs_locale",
    "scan_allpages_prefix_titles",
    "scan_category_titles",
    "select_surgical_head_titles",
    "select_top_az_titles",
    "studio_categories_for_language",
]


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
    studio_dir: str | None = None,
    cv_extracted_dir: str | None = None,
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
    if studio_dir:
        candidates.extend(load_commons_studio_candidates(lang, Path(studio_dir)))
    if cv_extracted_dir:
        candidates.extend(load_cv_extracted_candidates(lang, Path(cv_extracted_dir)))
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
