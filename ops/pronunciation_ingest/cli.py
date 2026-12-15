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
import os
import sys
from concurrent.futures import ProcessPoolExecutor
from pathlib import Path

from ops.pronunciation_ingest.audio_dsp import AudioQualityError, condition_candidate
from ops.pronunciation_ingest.dsp_cache import raw_download_filename
from ops.pronunciation_ingest.freq_ranker import SurfaceFrequencyRanker
from ops.pronunciation_ingest.license_policy import LicenseVerifier
from ops.pronunciation_ingest.models import AudioCandidate, ConditionedClip
from ops.pronunciation_ingest.normalizer import canonical_lang_code
from ops.pronunciation_ingest.selector import select_pack_terms
from ops.pronunciation_ingest.sources import (
    HttpCircuitBreakerOpenError,
    PoliteHttpClient,
    fetch_commons_prefix_audio,
    fetch_lingualibre_words,
    load_common_voice_tsv,
    load_fleurs_tsv,
    load_kaikki_jsonl,
    load_lingualibre_jsonl,
    load_shtooka_pack,
    load_tatoeba_audio,
)
from ops.pronunciation_ingest.vpack_writer import (
    VpackVerifier,
    build_core_pack,
    build_privacy_buckets,
    sha256_file,
    write_catalog_manifest,
)

DEFAULT_SMOKE_WORDS: dict[str, list[str]] = {
    "es": [
        "hola",
        "gracias",
        "buenos",
        "días",
        "cafetería",
        "hablo",
        "mañana",
        "estoy",
        "quiero",
        "agua",
        "amigo",
        "casa",
    ],
    "fr": ["bonjour", "merci", "suis", "maison"],
    "de": ["hallo", "danke", "sprechen", "haus"],
    "sw": ["habari", "asante", "kitabu"],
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
    http_client: PoliteHttpClient | None = None,
    max_core_terms: int = 5500,
    max_core_bytes: int = 15_500_000,
    target_k: int = 100,
    min_buckets: int = 64,
    include_core_in_buckets: bool = False,
    pack_rev: int = 1,
    verifier: LicenseVerifier | None = None,
) -> dict[str, object]:
    """Execute end-to-end license verification -> DSP -> selection -> `.vpack` + buckets."""
    effective_workers = DEFAULT_WORKERS if workers is None else workers
    if effective_workers < 1:
        raise ValueError(f"workers must be >= 1, got {effective_workers}")

    canon_lang = canonical_lang_code(lang)
    gate = verifier or LicenseVerifier()
    accepted = gate.filter_candidates([c for c in candidates if c.lang == canon_lang])

    dl_dir = download_dir or (output_dir / "_raw_downloads")
    conditioned_cache_dir = cache_dir or (output_dir / "_conditioned_cache")
    client = http_client or PoliteHttpClient()

    conditioned: list[ConditionedClip] = []
    dsp_rejected: list[dict[str, str]] = []
    ready_tasks: list[tuple[AudioCandidate, int, Path, Path | None]] = []

    for cand, lic_id in accepted:
        audio_path = cand.local_audio_path
        if audio_path is None and cand.audio_url:
            audio_path = dl_dir / raw_download_filename(cand.source_id, cand.slug)
            if not audio_path.exists() or audio_path.stat().st_size == 0:
                try:
                    client.download_to_file(cand.audio_url, audio_path)
                except HttpCircuitBreakerOpenError:
                    raise
                except RuntimeError as exc:
                    dsp_rejected.append(
                        {"slug": cand.slug, "reason": f"download_failed:{exc}"}
                    )
                    continue

        if audio_path is None or not audio_path.exists():
            dsp_rejected.append({"slug": cand.slug, "reason": "missing_audio_file"})
            continue

        ready_tasks.append((cand, int(lic_id), audio_path, conditioned_cache_dir))

    if effective_workers > 1 and len(ready_tasks) > 1:
        pool_workers = min(effective_workers, len(ready_tasks))
        with ProcessPoolExecutor(max_workers=pool_workers) as executor:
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

    core_path, core_notices, core_verifier = build_core_pack(
        output_dir,
        lang=canon_lang,
        terms=selection.core_terms,
        pack_rev=pack_rev,
        max_bytes=max_core_bytes,
    )

    bucket_terms = (
        list(selection.core_terms) + list(selection.long_tail_terms)
        if include_core_in_buckets
        else list(selection.long_tail_terms)
    )
    bucket_report = build_privacy_buckets(
        output_dir,
        lang=canon_lang,
        terms=bucket_terms,
        pack_rev=pack_rev,
        target_k=target_k,
        min_buckets=min_buckets,
    )

    assert bucket_report.bloom_path is not None
    catalog_entry: dict[str, object] = {
        "lang": canon_lang,
        "pack_rev": pack_rev,
        "core_pack": {
            "path": f"v1/{canon_lang}/{core_path.name}",
            "bytes": core_path.stat().st_size,
            "sha256": sha256_file(core_path),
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
    write_catalog_manifest(catalog_path, entries=[catalog_entry])

    return {
        "lang": canon_lang,
        "anchor_speaker": selection.anchor_speaker_key,
        "license_audit": gate.summary(),
        "dsp_conditioned": len(conditioned),
        "dsp_rejected": dsp_rejected,
        "workers": effective_workers,
        "conditioned_cache_dir": str(conditioned_cache_dir),
        "core_pack_path": str(core_path),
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
        "audit_path": str(audit_path),
    }


def _cmd_build(args: argparse.Namespace) -> int:
    lang = canonical_lang_code(args.lang)
    verifier = LicenseVerifier()
    candidates: list[AudioCandidate] = []
    ipa_index: dict[str, str] = {}

    if args.lingualibre_jsonl:
        candidates.extend(
            load_lingualibre_jsonl(
                Path(args.lingualibre_jsonl),
                lang_filter=lang,
                audio_root=Path(args.audio_root) if args.audio_root else None,
            )
        )
    if args.kaikki_jsonl:
        kres = load_kaikki_jsonl(
            Path(args.kaikki_jsonl),
            lang_filter=lang,
            fetch_missing_commons=args.fetch_commons_meta,
            audio_root=Path(args.audio_root) if args.audio_root else None,
        )
        candidates.extend(kres.candidates)
        ipa_index.update(kres.ipa_by_key)
    if args.shtooka_dir:
        candidates.extend(load_shtooka_pack(Path(args.shtooka_dir), lang_filter=lang))
    if args.common_voice_tsv:
        candidates.extend(
            load_common_voice_tsv(
                Path(args.common_voice_tsv),
                lang=lang,
                clips_dir=Path(args.common_voice_clips)
                if args.common_voice_clips
                else None,
                durations_tsv=Path(args.common_voice_durations)
                if args.common_voice_durations
                else None,
            )
        )
    if args.tatoeba_audio_csv:
        candidates.extend(
            load_tatoeba_audio(
                Path(args.tatoeba_audio_csv),
                sentences_csv=Path(args.tatoeba_sentences_csv)
                if args.tatoeba_sentences_csv
                else None,
                lang_filter=lang,
                audio_dir=Path(args.tatoeba_audio_dir)
                if args.tatoeba_audio_dir
                else None,
                verifier=verifier,
                strict_filter=False,  # Verified uniformly by run_build_pipeline
            )
        )
    if args.fleurs_tsv and args.fleurs_locale:
        candidates.extend(
            load_fleurs_tsv(
                Path(args.fleurs_tsv),
                fleurs_locale=args.fleurs_locale,
                audio_dir=Path(args.fleurs_audio_dir)
                if args.fleurs_audio_dir
                else None,
            )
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
        entry = {"file": str(path), **verifier.stats()}
        results.append(entry)
    print(json.dumps(results, ensure_ascii=False, indent=2))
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
    p_build.add_argument(
        "--lang", required=True, help="Canonical language code (e.g. es, de, sw)"
    )
    p_build.add_argument("--output-dir", required=True, help="Output directory")
    p_build.add_argument("--lingualibre-jsonl", help="Offline Lingua Libre JSONL dump")
    p_build.add_argument("--kaikki-jsonl", help="Kaikki wiktextract JSONL dump")
    p_build.add_argument("--fetch-commons-meta", action="store_true")
    p_build.add_argument("--shtooka-dir", help="Local Shtooka SWAC pack directory")
    p_build.add_argument(
        "--common-voice-tsv", help="Mozilla Common Voice validated.tsv"
    )
    p_build.add_argument("--common-voice-clips", help="Common Voice clips directory")
    p_build.add_argument(
        "--common-voice-durations", help="Common Voice clip_durations.tsv"
    )
    p_build.add_argument("--tatoeba-audio-csv", help="Tatoeba sentences_with_audio.csv")
    p_build.add_argument("--tatoeba-sentences-csv", help="Tatoeba sentences.csv")
    p_build.add_argument("--tatoeba-audio-dir", help="Local Tatoeba audio directory")
    p_build.add_argument("--fleurs-tsv", help="Google FLEURS split TSV")
    p_build.add_argument(
        "--fleurs-locale", help="FLEURS locale code (e.g. sw_ke, ar_eg)"
    )
    p_build.add_argument("--fleurs-audio-dir", help="FLEURS audio directory")
    p_build.add_argument(
        "--audio-root", help="Optional local root dir for LL/Commons audio"
    )
    p_build.add_argument(
        "--freq-file", action="append", help="FrequencyWords or TSV file(s)"
    )
    p_build.add_argument("--max-core-terms", type=int, default=5500)
    p_build.add_argument("--max-core-bytes", type=int, default=15_500_000)
    p_build.add_argument("--target-k", type=int, default=100)
    p_build.add_argument("--min-buckets", type=int, default=64)
    p_build.add_argument("--include-core-in-buckets", action="store_true")
    p_build.add_argument("--pack-rev", type=int, default=1)
    p_build.add_argument(
        "--cache-dir",
        help="Disk cache directory for conditioned Opus clips (default: <output-dir>/_conditioned_cache)",
    )
    p_build.add_argument(
        "--workers",
        type=int,
        default=DEFAULT_WORKERS,
        help="Parallel ProcessPoolExecutor DSP workers (default: min(4, cpu_count))",
    )
    p_build.set_defaults(func=_cmd_build)

    p_verify = sub.add_parser(
        "verify", help="Verify .vpack binary integrity & licenses"
    )
    p_verify.add_argument(
        "path", help="Path to a .vpack file or directory of .vpack files"
    )
    p_verify.set_defaults(func=_cmd_verify)

    p_smoke = sub.add_parser(
        "smoke-commons",
        help="Live smoke build fetching real open-licensed audio from Wikimedia Commons",
    )
    p_smoke.add_argument("--lang", default="es")
    p_smoke.add_argument("--output-dir", required=True)
    p_smoke.add_argument("--words", help="Comma-separated target words to fetch")
    p_smoke.add_argument("--per-word-limit", type=int, default=2)
    p_smoke.add_argument(
        "--commons-prefix", help="Optional Commons prefix (e.g. Sw-ke-)"
    )
    p_smoke.add_argument("--prefix-limit", type=int, default=5)
    p_smoke.add_argument("--max-core-terms", type=int, default=50)
    p_smoke.add_argument("--target-k", type=int, default=100)
    p_smoke.add_argument("--min-buckets", type=int, default=64)
    p_smoke.add_argument(
        "--workers",
        type=int,
        default=DEFAULT_WORKERS,
        help="Parallel ProcessPoolExecutor DSP workers (default: min(4, cpu_count))",
    )
    p_smoke.set_defaults(func=_cmd_smoke_commons)

    return parser


def main(argv: list[str] | None = None) -> int:
    parser = build_parser()
    args = parser.parse_args(argv)
    return int(args.func(args))


if __name__ == "__main__":
    raise SystemExit(main())
