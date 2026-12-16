"""Argument parser registration for `ops.pronunciation_ingest` CLI subcommands."""

from __future__ import annotations

import argparse
from collections.abc import Callable

from ops.pronunciation_ingest.bunny_upload import DEFAULT_BUNNY_ENV_PATH
from ops.pronunciation_ingest.catalog import (
    DEFAULT_CDN_BASE_URL,
    DEFAULT_MAX_CORE_BYTES,
)
from ops.pronunciation_ingest.downloader import DEFAULT_DOWNLOAD_WORKERS
from ops.pronunciation_ingest.orchestrator import DEFAULT_INGEST_SOURCES
from ops.pronunciation_ingest.sources import (
    DEFAULT_API_INTERVAL_SEC,
    DEFAULT_MAX_CATEGORY_FILES,
    DEFAULT_MAX_NEW_WORDS,
    DEFAULT_STUDIO_DIR,
    DEFAULT_STUDIO_LOCK_FILE,
    DEFAULT_TOP_FREQ_WINDOW,
    DEFAULT_UPLOAD_INTERVAL_SEC,
    DEFAULT_UPLOAD_WORKERS,
    DEFAULT_ZIPF_HEAD_FILL_TOP,
)

CommandHandler = Callable[[argparse.Namespace], int]


def create_cli_parser(
    *,
    handlers: dict[str, CommandHandler],
    default_workers: int,
) -> argparse.ArgumentParser:
    """Build the full `vipi-pronunciation-ingest` CLI `ArgumentParser`."""
    parser = argparse.ArgumentParser(
        prog="vipi-pronunciation-ingest",
        description="Vipi Multi-Source Native Pronunciation `.vpack` Ingestion Pipeline",
    )
    sub = parser.add_subparsers(dest="command", required=True)

    p_build = sub.add_parser("build", help="Build Core Pack + Stage 2 privacy buckets")
    p_build.add_argument("--lang", required=True, help="Canonical language code")
    p_build.add_argument("--output-dir", required=True, help="Output directory")
    p_build.add_argument("--lingualibre-jsonl", help="Offline Lingua Libre JSONL dump")
    p_build.add_argument("--kaikki-jsonl", help="Kaikki wiktextract JSONL dump")
    p_build.add_argument("--fetch-commons-meta", action="store_true")
    p_build.add_argument("--shtooka-dir", help="Local Shtooka SWAC pack directory")
    p_build.add_argument("--common-voice-tsv", help="Mozilla Common Voice TSV")
    p_build.add_argument("--common-voice-clips", help="Common Voice clips directory")
    p_build.add_argument("--common-voice-durations", help="Common Voice durations TSV")
    p_build.add_argument(
        "--studio-dir",
        default=None,
        help="Local Wikimedia Commons Studio isolated audio dir (default: None)",
    )
    p_build.add_argument(
        "--cv-extracted-dir",
        help="Pre-extracted GPU forced-alignment single-word clips directory",
    )
    p_build.add_argument("--tatoeba-audio-csv", help="Tatoeba sentences_with_audio.csv")
    p_build.add_argument("--tatoeba-sentences-csv", help="Tatoeba sentences.csv")
    p_build.add_argument("--tatoeba-audio-dir", help="Local Tatoeba audio directory")
    p_build.add_argument("--fleurs-tsv", help="Google FLEURS split TSV")
    p_build.add_argument("--fleurs-locale", help="FLEURS locale code")
    p_build.add_argument("--fleurs-audio-dir", help="FLEURS audio directory")
    p_build.add_argument("--audio-root", help="Optional local root dir for audio")
    p_build.add_argument("--freq-file", action="append", help="Frequency TSV file(s)")
    p_build.add_argument("--max-core-terms", type=int, default=10_000)
    p_build.add_argument("--max-core-bytes", type=int, default=DEFAULT_MAX_CORE_BYTES)
    p_build.add_argument("--target-k", type=int, default=80)
    p_build.add_argument("--min-buckets", type=int, default=64)
    p_build.add_argument("--include-core-in-buckets", action="store_true")
    p_build.add_argument("--pack-rev", type=int, default=1)
    p_build.add_argument("--cache-dir", help="Conditioned Opus disk cache dir")
    p_build.add_argument("--workers", type=int, default=default_workers)
    p_build.add_argument(
        "--download-workers", type=int, default=DEFAULT_DOWNLOAD_WORKERS
    )
    p_build.set_defaults(func=handlers["build"])

    p_verify = sub.add_parser("verify", help="Verify .vpack integrity & licenses")
    p_verify.add_argument("path", help="Path to a .vpack file or directory")
    p_verify.set_defaults(func=handlers["verify"])

    p_smoke = sub.add_parser("smoke-commons", help="Live Wikimedia Commons smoke build")
    p_smoke.add_argument("--lang", default="es")
    p_smoke.add_argument("--output-dir", required=True)
    p_smoke.add_argument("--words", help="Comma-separated target words to fetch")
    p_smoke.add_argument("--per-word-limit", type=int, default=2)
    p_smoke.add_argument("--commons-prefix", help="Optional Commons prefix")
    p_smoke.add_argument("--prefix-limit", type=int, default=5)
    p_smoke.add_argument("--max-core-terms", type=int, default=50)
    p_smoke.add_argument("--target-k", type=int, default=80)
    p_smoke.add_argument("--min-buckets", type=int, default=64)
    p_smoke.add_argument("--workers", type=int, default=default_workers)
    p_smoke.set_defaults(func=handlers["smoke-commons"])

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
    p_ing.add_argument("--max-core-terms", type=int, default=10_000)
    p_ing.add_argument("--max-core-bytes", type=int, default=DEFAULT_MAX_CORE_BYTES)
    p_ing.add_argument("--max-stage2-terms", type=int, default=40_000)
    p_ing.add_argument("--max-meta-records", type=int, default=60_000)
    p_ing.add_argument("--max-download-clips", type=int)
    p_ing.add_argument("--download-delay", type=float, default=0.20)
    p_ing.add_argument("--target-k", type=int, default=80)
    p_ing.add_argument("--min-buckets", type=int, default=64)
    p_ing.add_argument("--include-core-in-buckets", action="store_true")
    p_ing.add_argument("--bulk-always", action="store_true")
    p_ing.add_argument(
        "--wikipa-dir",
        help="Local WikIPA Arrow/Parquet shards dir (fallback: VIPI_WIKIPA_DIR)",
    )
    p_ing.add_argument(
        "--studio-dir",
        default=None,
        help="Local Wikimedia Commons Studio isolated audio dir (default: None)",
    )
    p_ing.add_argument(
        "--cv-extracted-dir",
        help="Local GPU forced-alignment clips dir (fallback: VIPI_CV_EXTRACTED_DIR)",
    )
    p_ing.add_argument(
        "--wikimedia-fallback-only",
        action=argparse.BooleanOptionalAction,
        default=True,
        help="Skip full Wikimedia crawl when WikIPA satisfies max_core_terms",
    )
    p_ing.add_argument(
        "--wikimedia-always",
        action="store_true",
        help="Always crawl Wikimedia Commons even when WikIPA satisfies max_core_terms",
    )
    p_ing.add_argument(
        "--zipf-head-fill-top",
        type=int,
        default=DEFAULT_ZIPF_HEAD_FILL_TOP,
        help="Surgically fill missing Top-N FrequencyWords head words from Wikimedia (0 to disable)",
    )
    p_ing.add_argument("--refresh-meta", action="store_true")
    p_ing.add_argument("--pack-rev", type=int, default=1)
    p_ing.add_argument("--cdn-base-url", default=DEFAULT_CDN_BASE_URL)
    p_ing.add_argument("--workers", type=int, default=default_workers)
    p_ing.add_argument("--download-workers", type=int, default=DEFAULT_DOWNLOAD_WORKERS)
    p_ing.add_argument(
        "--skip-existing",
        action=argparse.BooleanOptionalAction,
        default=True,
        help="Skip languages with already verified v1/{lang} core pack + Bloom",
    )
    p_ing.add_argument("--continue-on-error", action="store_true")
    p_ing.set_defaults(func=handlers["ingest"])

    p_merge = sub.add_parser(
        "merge-catalog",
        help="Merge & verify multi-language CDN shards into v1/catalog-v1.json",
    )
    p_merge.add_argument("--input-dir", action="append", required=True)
    p_merge.add_argument("--output-dir", required=True)
    p_merge.add_argument("--cdn-base-url", default=DEFAULT_CDN_BASE_URL)
    p_merge.add_argument("--in-place", action="store_true")
    p_merge.add_argument(
        "--min-terms",
        type=int,
        default=0,
        help="Quality gate: skip languages with fewer than N total terms (e.g. 250 for production)",
    )
    p_merge.add_argument(
        "--freqwords-dir",
        help="Optional FrequencyWords cache dir to emit <output-dir>/zipf-coverage-report.json",
    )
    p_merge.set_defaults(func=handlers["merge-catalog"])

    p_zipf = sub.add_parser(
        "zipf-report",
        help="Compute exact token-mass weighted Zipf coverage across built v1/{lang} packs",
    )
    p_zipf.add_argument("--cdn-root", required=True, help="CDN root dir containing v1/")
    p_zipf.add_argument(
        "--freqwords-dir", help="Directory containing {lang}_50k.txt files"
    )
    p_zipf.add_argument("--langs", help="Optional comma-separated codes or 'all'")
    p_zipf.add_argument("--output", help="Optional path to save JSON coverage report")
    p_zipf.set_defaults(func=handlers["zipf-report"])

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
    p_up.add_argument(
        "--purge-pullzone",
        action=argparse.BooleanOptionalAction,
        default=True,
        help="Purge whole Pull Zone cache when >10 assets change and pull zone ID is configured",
    )
    p_up.set_defaults(func=handlers["upload-bunny"])

    p_studio = sub.add_parser(
        "fetch-studio",
        help="One-whole-language-at-a-time polite Wikimedia Studio fetcher",
    )
    p_studio.add_argument(
        "--lang", required=True, help="Single canonical language code"
    )
    p_studio.add_argument(
        "--studio-dir",
        default=str(DEFAULT_STUDIO_DIR),
        help="Root dir for 4-stage checkpoints & studio audio (<studio-dir>/<lang>/)",
    )
    p_studio.add_argument(
        "--cache-dir",
        default="/mnt/extradrive1/vipi-builds/pronunciation-cache",
        help="Shared pronunciation cache dir (for wikipa_index/ and freqwords/)",
    )
    p_studio.add_argument("--wikipa-index", help="Optional explicit wikipa_index JSONL")
    p_studio.add_argument(
        "--freq-file", action="append", help="Optional frequency file(s)"
    )
    p_studio.add_argument(
        "--lock-file",
        default=str(DEFAULT_STUDIO_LOCK_FILE),
        help="Host-wide exclusive flock path serializing Wikimedia access",
    )
    p_studio.add_argument("--max-new-words", type=int, default=DEFAULT_MAX_NEW_WORDS)
    p_studio.add_argument(
        "--top-freq-window", type=int, default=DEFAULT_TOP_FREQ_WINDOW
    )
    p_studio.add_argument(
        "--max-category-files", type=int, default=DEFAULT_MAX_CATEGORY_FILES
    )
    p_studio.add_argument(
        "--probe-wiktionary",
        action=argparse.BooleanOptionalAction,
        default=True,
        help="Run batched 50-title deterministic Wiktionary checks on missing Top-N words",
    )
    p_studio.add_argument(
        "--api-interval", type=float, default=DEFAULT_API_INTERVAL_SEC
    )
    p_studio.add_argument(
        "--upload-interval", type=float, default=DEFAULT_UPLOAD_INTERVAL_SEC
    )
    p_studio.add_argument(
        "--download-workers", type=int, default=DEFAULT_UPLOAD_WORKERS
    )
    p_studio.add_argument("--refresh", action="store_true")
    p_studio.set_defaults(func=handlers["fetch-studio"])

    return parser
