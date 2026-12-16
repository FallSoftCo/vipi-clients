"""CLI for Vipi Multi-Source Native Pronunciation Ingestion Pipeline.

Subcommands:
    build          Ingest offline dumps -> license audit -> ffmpeg DSP ->
                   anchor selection -> Stage 1 Core Pack + Stage 2 buckets + Bloom.
    ingest         Multi-source 65-language deep ingest with WikIPA, surgical Top-N
                   Zipf head-gap fill, `cv_extracted`, and metadata-first ranking.
    merge-catalog  Merge & verify multi-language CDN shards with `--min-terms` gate.
    zipf-report    Benchmark exact token-mass Zipf coverage across all built packs.
    upload-bunny   Resumable SHA-256 Bunny Storage upload + atomic catalog publish.
    verify         Round-trip verify `.vpack` files and catalog parity.
    smoke-commons  Live Wikimedia Commons / Lingua Libre smoke build.
"""

from __future__ import annotations

import argparse
import json
import multiprocessing
import os
import shutil
import sys
from concurrent.futures import ProcessPoolExecutor
from pathlib import Path

from ops.pronunciation_ingest.audio_dsp import AudioQualityError, condition_candidate
from ops.pronunciation_ingest.bunny_upload import BunnyVoicesConfig, upload_cdn_tree
from ops.pronunciation_ingest.catalog import (
    DEFAULT_CDN_BASE_URL,
    DEFAULT_MAX_CORE_BYTES,
    MAX_ALLOWED_CORE_BYTES,
    merge_catalog,
    validate_catalog_manifest_parity,
)
from ops.pronunciation_ingest.cli_parser import create_cli_parser
from ops.pronunciation_ingest.downloader import (
    DEFAULT_DOWNLOAD_WORKERS,
    clamp_download_workers,
    download_candidates_concurrent,
)
from ops.pronunciation_ingest.freq_ranker import SurfaceFrequencyRanker
from ops.pronunciation_ingest.license_policy import LicenseVerifier
from ops.pronunciation_ingest.models import AudioCandidate, ConditionedClip
from ops.pronunciation_ingest.normalizer import canonical_lang_code
from ops.pronunciation_ingest.orchestrator import (
    DEFAULT_INGEST_SOURCES,
    load_offline_build_sources,
    parse_language_selector,
    run_multi_language_ingest,
)
from ops.pronunciation_ingest.quality_metrics import (
    build_language_quality_report,
    write_language_quality_report,
)
from ops.pronunciation_ingest.selector import select_pack_terms
from ops.pronunciation_ingest.sources import (
    PoliteHttpClient,
    fetch_commons_prefix_audio,
    fetch_commons_studio_language,
    fetch_lingualibre_words,
)
from ops.pronunciation_ingest.vpack_writer import (
    VpackVerifier,
    build_core_pack,
    build_privacy_buckets,
    sha256_file,
    write_catalog_manifest,
)
from ops.pronunciation_ingest.zipf_metrics import (
    compute_cdn_zipf_report,
    load_frequency_counts,
    write_zipf_coverage_report,
)

DEFAULT_SMOKE_WORDS: dict[str, list[str]] = {
    "es": "hola gracias buenos días cafetería hablo mañana estoy quiero agua amigo casa".split(),
    "fr": "bonjour merci suis maison".split(),
    "de": "hallo danke sprechen haus".split(),
    "sw": "habari asante kitabu".split(),
}

DEFAULT_WORKERS = min(4, os.cpu_count() or 1)


def _condition_candidate_task(
    task: tuple[AudioCandidate, int, Path, Path | None],
) -> tuple[ConditionedClip | None, dict[str, str] | None]:
    """Top-level picklable worker for parallel `ProcessPoolExecutor` DSP conditioning."""
    cand, lic_id, audio_path, cache_dir = task
    try:
        clip = condition_candidate(
            cand,
            license_id=lic_id,
            audio_path=audio_path,
            cache_dir=cache_dir,
        )
        return clip, None
    except (AudioQualityError, OSError) as exc:
        return None, {"slug": cand.slug, "reason": str(exc)}


def run_build_pipeline(
    *,
    lang: str,
    candidates: list[AudioCandidate],
    output_dir: Path,
    frequency_files: list[Path] | None = None,
    ipa_index: dict[str, str] | None = None,
    download_dir: Path | None = None,
    cache_dir: Path | None = None,
    workers: int | None = None,
    download_workers: int | None = None,
    progress_prefix: str = "",
    http_client: PoliteHttpClient | None = None,
    max_core_terms: int = 10_000,
    max_core_bytes: int = DEFAULT_MAX_CORE_BYTES,
    target_k: int = 80,
    min_buckets: int = 64,
    include_core_in_buckets: bool = False,
    pack_rev: int = 1,
    cdn_base_url: str = DEFAULT_CDN_BASE_URL,
    verifier: LicenseVerifier | None = None,
) -> dict[str, object]:
    """Execute end-to-end license verification -> DSP -> selection -> `.vpack` + buckets."""
    effective_workers = DEFAULT_WORKERS if workers is None else workers
    if effective_workers < 1:
        raise ValueError(f"workers must be >= 1, got {effective_workers}")
    if not (64 < max_core_bytes <= MAX_ALLOWED_CORE_BYTES):
        raise ValueError(
            f"max_core_bytes must be in (64, {MAX_ALLOWED_CORE_BYTES}], got {max_core_bytes}"
        )
    eff_dl_workers = (
        (1 if effective_workers == 1 else DEFAULT_DOWNLOAD_WORKERS)
        if download_workers is None
        else clamp_download_workers(download_workers)
    )

    canon_lang = canonical_lang_code(lang)
    gate = verifier or LicenseVerifier()
    accepted = gate.filter_candidates([c for c in candidates if c.lang == canon_lang])

    dl_dir = download_dir or (output_dir / "_raw_downloads")
    conditioned_cache_dir = cache_dir or (output_dir / "_conditioned_cache")
    client = http_client or PoliteHttpClient()

    conditioned: list[ConditionedClip] = []
    ready_tasks, dsp_rejected, download_stats = download_candidates_concurrent(
        accepted,
        dl_dir=dl_dir,
        conditioned_cache_dir=conditioned_cache_dir,
        client=client,
        download_workers=eff_dl_workers,
        progress_prefix=progress_prefix,
    )

    if effective_workers > 1 and len(ready_tasks) > 1:
        pool_workers = min(effective_workers, len(ready_tasks))
        with ProcessPoolExecutor(
            max_workers=pool_workers,
            mp_context=multiprocessing.get_context("spawn"),
        ) as executor:
            task_results = list(executor.map(_condition_candidate_task, ready_tasks))
    else:
        task_results = [_condition_candidate_task(task) for task in ready_tasks]

    for clip, rejection in task_results:
        if clip is not None:
            conditioned.append(clip)
        elif rejection is not None:
            dsp_rejected.append(rejection)

    ranker = SurfaceFrequencyRanker(
        canon_lang,
        frequency_files=frequency_files,
        corpus_terms=[c.canonical_key for c in conditioned],
    )
    selection = select_pack_terms(
        canon_lang,
        conditioned,
        ranker,
        max_core_terms=max_core_terms,
        max_core_bytes=max_core_bytes,
        ipa_index=ipa_index,
    )

    output_dir.mkdir(parents=True, exist_ok=True)
    audit_path = output_dir / f"{canon_lang}-license-audit.json"
    gate.write_audit_log(audit_path)

    spilled_terms = []
    core_path, core_notices, core_verifier = build_core_pack(
        output_dir,
        lang=canon_lang,
        terms=selection.core_terms,
        pack_rev=pack_rev,
        max_bytes=max_core_bytes,
        spill_to=spilled_terms,
    )
    spilled_keys = {t.canonical_key for t in spilled_terms}
    kept_core = (
        [t for t in selection.core_terms if t.canonical_key not in spilled_keys]
        if spilled_keys
        else list(selection.core_terms)
    )
    long_tail = [*spilled_terms, *selection.long_tail_terms]

    # Mirror verified Stage 1 Core Pack into exact CDN tree path `v1/{lang}/{lang}-core-v1.vpack`.
    cdn_lang_dir = output_dir / "v1" / canon_lang
    cdn_lang_dir.mkdir(parents=True, exist_ok=True)
    cdn_core_path = cdn_lang_dir / core_path.name
    shutil.copy2(core_path, cdn_core_path)

    bucket_terms = [*kept_core, *long_tail] if include_core_in_buckets else long_tail
    core_clips_all = [c for t in kept_core for c in t.clips]
    bucket_report = build_privacy_buckets(
        output_dir,
        lang=canon_lang,
        terms=bucket_terms,
        pack_rev=pack_rev,
        target_k=target_k,
        min_buckets=min_buckets,
        extra_notice_clips=core_clips_all,
    )

    assert bucket_report.bloom_path is not None
    catalog_entry: dict[str, object] = {
        "lang": canon_lang,
        "pack_rev": pack_rev,
        "core_pack": {
            "path": f"v1/{canon_lang}/{core_path.name}",
            "bytes": cdn_core_path.stat().st_size,
            "sha256": sha256_file(cdn_core_path),
            "terms": core_verifier.header.term_cnt,
            "clips": core_verifier.header.clip_cnt,
            "speakers": core_verifier.header.spk_cnt,
            "header_crc32c": f"0x{core_verifier.header.header_crc32c:08x}",
        },
        "buckets": {
            "num_buckets": bucket_report.num_buckets,
            "emitted_buckets": bucket_report.emitted_buckets,
            "terms": bucket_report.total_terms,
            "clips": bucket_report.total_clips,
            "total_bytes": bucket_report.total_bucket_bytes,
            "url_template": f"v1/{canon_lang}/b/{{bucket_hex}}.vpack",
        },
        "bloom": {
            "path": f"v1/{canon_lang}/bloom-v1.bin",
            "bytes": bucket_report.bloom_path.stat().st_size,
            "sha256": sha256_file(bucket_report.bloom_path),
        },
        "notices": f"v1/{canon_lang}/THIRD_PARTY_AUDIO_NOTICES.json",
    }
    catalog_path = output_dir / "catalog-v1.json"
    v1_catalog_path = output_dir / "v1" / "catalog-v1.json"
    write_catalog_manifest(
        catalog_path, entries=[catalog_entry], cdn_base_url=cdn_base_url
    )
    write_catalog_manifest(
        v1_catalog_path, entries=[catalog_entry], cdn_base_url=cdn_base_url
    )

    ranked_freq_counts = (
        load_frequency_counts(frequency_files[0], canon_lang)
        if frequency_files and frequency_files[0].is_file()
        else None
    )
    quality_full, quality_summary = build_language_quality_report(
        canon_lang,
        kept_core,
        long_tail,
        ranked_freq_counts=ranked_freq_counts,
    )
    quality_report_path = output_dir / f"{canon_lang}-quality-report.json"
    write_language_quality_report(quality_report_path, quality_full)

    return {
        "lang": canon_lang,
        "anchor_speaker": selection.anchor_speaker_key,
        "quality_breakdown": quality_summary,
        "quality_report_path": str(quality_report_path),
        "license_audit": gate.summary(),
        "dsp_conditioned": len(conditioned),
        "dsp_rejected": dsp_rejected,
        "download_stats": download_stats,
        "workers": effective_workers,
        "conditioned_cache_dir": str(conditioned_cache_dir),
        "core_pack_path": str(core_path),
        "cdn_core_pack_path": str(cdn_core_path),
        "core_pack_stats": core_verifier.stats(),
        "core_notices_path": str(core_notices),
        "bucket_report": {
            "num_buckets": bucket_report.num_buckets,
            "emitted_buckets": bucket_report.emitted_buckets,
            "total_terms": bucket_report.total_terms,
            "total_clips": bucket_report.total_clips,
            "total_bucket_bytes": bucket_report.total_bucket_bytes,
            "bloom_path": str(bucket_report.bloom_path),
            "bloom_bytes": bucket_report.bloom_path.stat().st_size,
        },
        "catalog_path": str(catalog_path),
        "v1_catalog_path": str(v1_catalog_path),
        "audit_path": str(audit_path),
    }


def _cmd_build(args: argparse.Namespace) -> int:
    lang = canonical_lang_code(args.lang)
    verifier = LicenseVerifier()
    candidates, ipa_index = load_offline_build_sources(
        lang=lang,
        verifier=verifier,
        lingualibre_jsonl=args.lingualibre_jsonl,
        kaikki_jsonl=args.kaikki_jsonl,
        fetch_commons_meta=args.fetch_commons_meta,
        shtooka_dir=args.shtooka_dir,
        common_voice_tsv=args.common_voice_tsv,
        common_voice_clips=args.common_voice_clips,
        common_voice_durations=args.common_voice_durations,
        studio_dir=args.studio_dir,
        cv_extracted_dir=args.cv_extracted_dir,
        tatoeba_audio_csv=args.tatoeba_audio_csv,
        tatoeba_sentences_csv=args.tatoeba_sentences_csv,
        tatoeba_audio_dir=args.tatoeba_audio_dir,
        fleurs_tsv=args.fleurs_tsv,
        fleurs_locale=args.fleurs_locale,
        fleurs_audio_dir=args.fleurs_audio_dir,
        audio_root=args.audio_root,
    )
    freq_files = [Path(p) for p in (args.freq_file or [])]
    report = run_build_pipeline(
        lang=lang,
        candidates=candidates,
        output_dir=Path(args.output_dir),
        frequency_files=freq_files,
        ipa_index=ipa_index,
        cache_dir=Path(args.cache_dir) if args.cache_dir else None,
        workers=args.workers,
        download_workers=args.download_workers,
        max_core_terms=args.max_core_terms,
        max_core_bytes=args.max_core_bytes,
        target_k=args.target_k,
        min_buckets=args.min_buckets,
        include_core_in_buckets=args.include_core_in_buckets,
        pack_rev=args.pack_rev,
        verifier=verifier,
    )
    print(json.dumps(report, ensure_ascii=False, indent=2))
    return 0


def _cmd_verify(args: argparse.Namespace) -> int:
    target = Path(args.path)
    files = sorted(target.rglob("*.vpack")) if target.is_dir() else [target]
    if not files:
        print(f"No .vpack files found under {target}", file=sys.stderr)
        return 1
    results = []
    for path in files:
        verifier = VpackVerifier.from_file(path)
        results.append({"file": str(path), **verifier.stats()})
    catalog_path = target / "v1" / "catalog-v1.json" if target.is_dir() else None
    if catalog_path and catalog_path.is_file():
        manifest = json.loads(catalog_path.read_text(encoding="utf-8"))
        summary = validate_catalog_manifest_parity(
            manifest, cdn_root=target, verify_buckets=True
        )
        print(
            json.dumps(
                {"catalog": summary, "vpacks": results}, ensure_ascii=False, indent=2
            )
        )
        return 0
    print(json.dumps(results, ensure_ascii=False, indent=2))
    return 0


def _cmd_ingest(args: argparse.Namespace) -> int:
    langs = parse_language_selector(args.langs)
    sources = (
        tuple(s.strip().lower() for s in args.sources.split(",") if s.strip())
        or DEFAULT_INGEST_SOURCES
    )
    output_dir = Path(args.output_dir)
    cache_dir = Path(args.cache_dir) if args.cache_dir else (output_dir / "_cache")
    raw_wikipa = (args.wikipa_dir or os.environ.get("VIPI_WIKIPA_DIR") or "").strip()
    wikipa_dir = Path(raw_wikipa) if raw_wikipa else None
    raw_studio = (args.studio_dir or "").strip()
    studio_dir = Path(raw_studio) if raw_studio else None
    raw_cv_ext = (
        args.cv_extracted_dir or os.environ.get("VIPI_CV_EXTRACTED_DIR") or ""
    ).strip()
    cv_extracted_dir = Path(raw_cv_ext) if raw_cv_ext else None
    wikimedia_fallback_only = (
        False if args.wikimedia_always else bool(args.wikimedia_fallback_only)
    )
    report = run_multi_language_ingest(
        langs=langs,
        output_dir=output_dir,
        cache_dir=cache_dir,
        build_fn=run_build_pipeline,
        sources=sources,
        frequency_files=[Path(p) for p in (args.freq_file or [])],
        fetch_freq_words=not args.no_freq_words,
        fetch_kaikki_ipa=args.fetch_kaikki_ipa,
        max_core_terms=args.max_core_terms,
        max_core_bytes=args.max_core_bytes,
        max_stage2_terms=args.max_stage2_terms,
        max_meta_records=args.max_meta_records,
        max_download_clips=args.max_download_clips,
        download_delay=args.download_delay,
        target_k=args.target_k,
        min_buckets=args.min_buckets,
        include_core_in_buckets=args.include_core_in_buckets,
        bulk_fallback_only=not args.bulk_always,
        wikipa_dir=wikipa_dir,
        studio_dir=studio_dir,
        cv_extracted_dir=cv_extracted_dir,
        wikimedia_fallback_only=wikimedia_fallback_only,
        zipf_head_fill_top=args.zipf_head_fill_top,
        refresh_meta=args.refresh_meta,
        pack_rev=args.pack_rev,
        cdn_base_url=args.cdn_base_url,
        workers=args.workers,
        download_workers=args.download_workers,
        skip_existing=args.skip_existing,
        continue_on_error=args.continue_on_error,
    )
    print(json.dumps(report, ensure_ascii=False, indent=2))
    return 1 if report["errors"] else 0


def _cmd_merge_catalog(args: argparse.Namespace) -> int:
    freqwords_dir = Path(args.freqwords_dir) if args.freqwords_dir else None
    report = merge_catalog(
        [Path(p) for p in args.input_dir],
        Path(args.output_dir),
        cdn_base_url=args.cdn_base_url,
        copy_assets=not args.in_place,
        min_terms=args.min_terms,
        freqwords_dir=freqwords_dir,
    )
    print(json.dumps(report, ensure_ascii=False, indent=2))
    return 0


def _cmd_zipf_report(args: argparse.Namespace) -> int:
    langs = parse_language_selector(args.langs) if args.langs else None
    freqwords_dir = Path(args.freqwords_dir) if args.freqwords_dir else None
    report = compute_cdn_zipf_report(
        Path(args.cdn_root),
        freqwords_dir=freqwords_dir,
        langs=langs,
    )
    if args.output:
        write_zipf_coverage_report(Path(args.output), report)
    print(json.dumps(report, ensure_ascii=False, indent=2))
    return 0


def _cmd_upload_bunny(args: argparse.Namespace) -> int:
    config = BunnyVoicesConfig.from_env_file(Path(args.env_file))
    report = upload_cdn_tree(
        Path(args.cdn_root),
        config,
        concurrency=args.concurrency,
        dry_run=args.dry_run,
        skip_remote_check=args.skip_remote_check,
        purge_catalog=not args.no_purge,
        purge_pullzone=(not args.no_purge) and bool(args.purge_pullzone),
    )
    print(json.dumps(report, ensure_ascii=False, indent=2))
    return 0


def _cmd_smoke_commons(args: argparse.Namespace) -> int:
    output_dir = Path(args.output_dir)
    lang = canonical_lang_code(args.lang)
    words = (
        [w.strip() for w in args.words.split(",") if w.strip()]
        if args.words
        else list(DEFAULT_SMOKE_WORDS.get(lang, ["hola", "gracias"]))
    )
    client = PoliteHttpClient(min_interval_sec=0.25)
    candidates = fetch_lingualibre_words(
        lang, words, per_word_limit=args.per_word_limit, client=client
    )
    if args.commons_prefix:
        candidates.extend(
            fetch_commons_prefix_audio(
                args.commons_prefix, limit=args.prefix_limit, client=client
            )
        )

    report = run_build_pipeline(
        lang=lang,
        candidates=candidates,
        output_dir=output_dir,
        workers=args.workers,
        max_core_terms=args.max_core_terms,
        target_k=args.target_k,
        min_buckets=args.min_buckets,
        include_core_in_buckets=True,
        http_client=client,
    )
    print(json.dumps(report, ensure_ascii=False, indent=2))
    return 0


def _cmd_fetch_studio(args: argparse.Namespace) -> int:
    report = fetch_commons_studio_language(
        args.lang,
        studio_dir=Path(args.studio_dir),
        cache_dir=Path(args.cache_dir) if args.cache_dir else None,
        wikipa_index_path=Path(args.wikipa_index) if args.wikipa_index else None,
        frequency_files=[Path(p) for p in (args.freq_file or [])] or None,
        lock_path=Path(args.lock_file) if args.lock_file else None,
        max_new_words=args.max_new_words,
        top_freq_window=args.top_freq_window,
        max_category_files=args.max_category_files,
        probe_wiktionary=bool(args.probe_wiktionary),
        api_interval_sec=args.api_interval,
        upload_interval_sec=args.upload_interval,
        download_workers=args.download_workers,
        refresh=bool(args.refresh),
    )
    print(json.dumps(report, ensure_ascii=False, indent=2))
    return 0 if report.get("status") == "complete" else 2


def build_parser() -> argparse.ArgumentParser:
    return create_cli_parser(
        handlers={
            "build": _cmd_build,
            "verify": _cmd_verify,
            "smoke-commons": _cmd_smoke_commons,
            "ingest": _cmd_ingest,
            "merge-catalog": _cmd_merge_catalog,
            "zipf-report": _cmd_zipf_report,
            "upload-bunny": _cmd_upload_bunny,
            "fetch-studio": _cmd_fetch_studio,
        },
        default_workers=DEFAULT_WORKERS,
    )


def main(argv: list[str] | None = None) -> int:
    parser = build_parser()
    args = parser.parse_args(argv)
    return int(args.func(args))


if __name__ == "__main__":
    raise SystemExit(main())
