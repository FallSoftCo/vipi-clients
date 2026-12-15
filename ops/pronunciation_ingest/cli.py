"""CLI for Vipi Multi-Source Native Pronunciation Ingestion Pipeline.

Subcommands:
    build         Ingest multi-source corpora -> license audit -> ffmpeg DSP ->
                  anchor selection -> Stage 1 Core Pack + Stage 2 k~=100 buckets
                  + Bloom filter + catalog-v1.json + THIRD_PARTY_AUDIO_NOTICES.json.
    verify        Round-trip verify one or more `.vpack` files (CRC32C, bounds,
                  hash order, allowlisted licenses, standalone Ogg Opus streams).
    smoke-commons Live Wikimedia Commons / Lingua Libre smoke build fetching real
                  open-licensed words, transcoding via ffmpeg to 20 kbps Ogg Opus,
                  and building verified Core Pack + k~=100 buckets + Bloom filter.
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
from ops.pronunciation_ingest.bunny_upload import (
    DEFAULT_BUNNY_ENV_PATH,
    BunnyVoicesConfig,
    upload_cdn_tree,
)
from ops.pronunciation_ingest.catalog import (
    DEFAULT_CDN_BASE_URL,
    merge_catalog,
    validate_catalog_manifest_parity,
)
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
from ops.pronunciation_ingest.selector import select_pack_terms
from ops.pronunciation_ingest.sources import (
    PoliteHttpClient,
    fetch_commons_prefix_audio,
    fetch_lingualibre_words,
)
from ops.pronunciation_ingest.vpack_writer import (
    VpackVerifier,
    build_core_pack,
    build_privacy_buckets,
    sha256_file,
    write_catalog_manifest,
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
    max_core_terms: int = 5500,
    max_core_bytes: int = 15_500_000,
    target_k: int = 100,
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

    return {
        "lang": canon_lang,
        "anchor_speaker": selection.anchor_speaker_key,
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
        wikimedia_fallback_only=wikimedia_fallback_only,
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
    report = merge_catalog(
        [Path(p) for p in args.input_dir],
        Path(args.output_dir),
        cdn_base_url=args.cdn_base_url,
        copy_assets=not args.in_place,
    )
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


def build_parser() -> argparse.ArgumentParser:
    parser = argparse.ArgumentParser(
        prog="vipi-pronunciation-ingest",
        description="Vipi Multi-Source Native Pronunciation `.vpack` Ingestion Pipeline",
    )
    sub = parser.add_subparsers(dest="command", required=True)

    p_build = sub.add_parser("build", help="Build Core Pack + Stage 2 k~=100 buckets")
    p_build.add_argument("--lang", required=True, help="Canonical language code")
    p_build.add_argument("--output-dir", required=True, help="Output directory")
    p_build.add_argument("--lingualibre-jsonl", help="Offline Lingua Libre JSONL dump")
    p_build.add_argument("--kaikki-jsonl", help="Kaikki wiktextract JSONL dump")
    p_build.add_argument("--fetch-commons-meta", action="store_true")
    p_build.add_argument("--shtooka-dir", help="Local Shtooka SWAC pack directory")
    p_build.add_argument("--common-voice-tsv", help="Mozilla Common Voice TSV")
    p_build.add_argument("--common-voice-clips", help="Common Voice clips directory")
    p_build.add_argument("--common-voice-durations", help="Common Voice durations TSV")
    p_build.add_argument("--tatoeba-audio-csv", help="Tatoeba sentences_with_audio.csv")
    p_build.add_argument("--tatoeba-sentences-csv", help="Tatoeba sentences.csv")
    p_build.add_argument("--tatoeba-audio-dir", help="Local Tatoeba audio directory")
    p_build.add_argument("--fleurs-tsv", help="Google FLEURS split TSV")
    p_build.add_argument("--fleurs-locale", help="FLEURS locale code")
    p_build.add_argument("--fleurs-audio-dir", help="FLEURS audio directory")
    p_build.add_argument("--audio-root", help="Optional local root dir for audio")
    p_build.add_argument("--freq-file", action="append", help="Frequency TSV file(s)")
    p_build.add_argument("--max-core-terms", type=int, default=5500)
    p_build.add_argument("--max-core-bytes", type=int, default=15_500_000)
    p_build.add_argument("--target-k", type=int, default=100)
    p_build.add_argument("--min-buckets", type=int, default=64)
    p_build.add_argument("--include-core-in-buckets", action="store_true")
    p_build.add_argument("--pack-rev", type=int, default=1)
    p_build.add_argument("--cache-dir", help="Conditioned Opus disk cache dir")
    p_build.add_argument("--workers", type=int, default=DEFAULT_WORKERS)
    p_build.add_argument(
        "--download-workers", type=int, default=DEFAULT_DOWNLOAD_WORKERS
    )
    p_build.set_defaults(func=_cmd_build)

    p_verify = sub.add_parser("verify", help="Verify .vpack integrity & licenses")
    p_verify.add_argument("path", help="Path to a .vpack file or directory")
    p_verify.set_defaults(func=_cmd_verify)

    p_smoke = sub.add_parser("smoke-commons", help="Live Wikimedia Commons smoke build")
    p_smoke.add_argument("--lang", default="es")
    p_smoke.add_argument("--output-dir", required=True)
    p_smoke.add_argument("--words", help="Comma-separated target words to fetch")
    p_smoke.add_argument("--per-word-limit", type=int, default=2)
    p_smoke.add_argument("--commons-prefix", help="Optional Commons prefix")
    p_smoke.add_argument("--prefix-limit", type=int, default=5)
    p_smoke.add_argument("--max-core-terms", type=int, default=50)
    p_smoke.add_argument("--target-k", type=int, default=100)
    p_smoke.add_argument("--min-buckets", type=int, default=64)
    p_smoke.add_argument("--workers", type=int, default=DEFAULT_WORKERS)
    p_smoke.set_defaults(func=_cmd_smoke_commons)

    p_ing = sub.add_parser(
        "ingest",
        help="Multi-source 65-language deep ingest with metadata-first ranking",
    )
    p_ing.add_argument("--langs", required=True, help="Comma-separated codes or 'all'")
    p_ing.add_argument("--output-dir", required=True)
    p_ing.add_argument("--cache-dir", help="Shared corpus/metadata/DSP cache dir")
    p_ing.add_argument("--sources", default=",".join(DEFAULT_INGEST_SOURCES))
    p_ing.add_argument("--freq-file", action="append")
    p_ing.add_argument("--no-freq-words", action="store_true")
    p_ing.add_argument("--fetch-kaikki-ipa", action="store_true")
    p_ing.add_argument("--max-core-terms", type=int, default=5500)
    p_ing.add_argument("--max-core-bytes", type=int, default=15_500_000)
    p_ing.add_argument("--max-stage2-terms", type=int, default=10000)
    p_ing.add_argument("--max-meta-records", type=int, default=25000)
    p_ing.add_argument("--max-download-clips", type=int)
    p_ing.add_argument("--download-delay", type=float, default=0.20)
    p_ing.add_argument("--target-k", type=int, default=100)
    p_ing.add_argument("--min-buckets", type=int, default=64)
    p_ing.add_argument("--include-core-in-buckets", action="store_true")
    p_ing.add_argument("--bulk-always", action="store_true")
    p_ing.add_argument(
        "--wikipa-dir",
        help="Local WikIPA Arrow/Parquet shards dir (fallback: VIPI_WIKIPA_DIR)",
    )
    p_ing.add_argument(
        "--wikimedia-fallback-only",
        action=argparse.BooleanOptionalAction,
        default=True,
        help="Skip Wikimedia crawl when WikIPA satisfies max_core_terms",
    )
    p_ing.add_argument(
        "--wikimedia-always",
        action="store_true",
        help="Always crawl Wikimedia Commons even when WikIPA satisfies max_core_terms",
    )
    p_ing.add_argument("--refresh-meta", action="store_true")
    p_ing.add_argument("--pack-rev", type=int, default=1)
    p_ing.add_argument("--cdn-base-url", default=DEFAULT_CDN_BASE_URL)
    p_ing.add_argument("--workers", type=int, default=DEFAULT_WORKERS)
    p_ing.add_argument("--download-workers", type=int, default=DEFAULT_DOWNLOAD_WORKERS)
    p_ing.add_argument(
        "--skip-existing",
        action=argparse.BooleanOptionalAction,
        default=True,
        help="Skip languages with already verified v1/{lang} core pack + Bloom",
    )
    p_ing.add_argument("--continue-on-error", action="store_true")
    p_ing.set_defaults(func=_cmd_ingest)

    p_merge = sub.add_parser(
        "merge-catalog",
        help="Merge & verify multi-language CDN shards into v1/catalog-v1.json",
    )
    p_merge.add_argument("--input-dir", action="append", required=True)
    p_merge.add_argument("--output-dir", required=True)
    p_merge.add_argument("--cdn-base-url", default=DEFAULT_CDN_BASE_URL)
    p_merge.add_argument("--in-place", action="store_true")
    p_merge.set_defaults(func=_cmd_merge_catalog)

    p_up = sub.add_parser(
        "upload-bunny",
        help="Resumable SHA-256 Bunny Storage upload + atomic catalog publish",
    )
    p_up.add_argument("--cdn-root", required=True)
    p_up.add_argument("--env-file", default=str(DEFAULT_BUNNY_ENV_PATH))
    p_up.add_argument("--concurrency", type=int, default=8)
    p_up.add_argument("--dry-run", action="store_true")
    p_up.add_argument("--skip-remote-check", action="store_true")
    p_up.add_argument("--no-purge", action="store_true")
    p_up.set_defaults(func=_cmd_upload_bunny)

    return parser


def main(argv: list[str] | None = None) -> int:
    parser = build_parser()
    args = parser.parse_args(argv)
    return int(args.func(args))


if __name__ == "__main__":
    raise SystemExit(main())
