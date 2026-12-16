"""Polite concurrent raw-audio downloader with circuit-breaker abort & stderr progress."""

from __future__ import annotations

import sys
import time
from concurrent.futures import FIRST_COMPLETED, Future, ThreadPoolExecutor, wait
from pathlib import Path

from ops.pronunciation_ingest.bloom import LanguageBloomFilter
from ops.pronunciation_ingest.catalog_validation import (
    find_lang_bloom_file,
    find_lang_core_pack,
)
from ops.pronunciation_ingest.dsp_cache import raw_download_filename
from ops.pronunciation_ingest.license_policy import LicenseId
from ops.pronunciation_ingest.models import AudioCandidate, PackFlags
from ops.pronunciation_ingest.sources.http_client import (
    HttpCircuitBreakerOpenError,
    PoliteHttpClient,
)
from ops.pronunciation_ingest.sources.wikipa import materialize_wikipa_audio
from ops.pronunciation_ingest.vpack_reader import VpackFormatError, VpackVerifier

DEFAULT_DOWNLOAD_WORKERS = 6
MAX_DOWNLOAD_WORKERS = 12
DEFAULT_PROGRESS_EVERY = 250


def is_language_pack_complete(output_dir: Path, lang: str) -> tuple[bool, int, int]:
    """Return `(True, core_terms, core_bytes)` if `v1/{lang}` core pack & Bloom pass verification."""
    lang_dir = output_dir / "v1" / lang
    core_path = find_lang_core_pack(lang_dir, lang)
    bloom_path = find_lang_bloom_file(lang_dir)
    if (
        core_path is None
        or bloom_path is None
        or core_path.stat().st_size < 64
        or bloom_path.stat().st_size < 16
    ):
        return False, 0, 0
    try:
        verifier = VpackVerifier.from_file(core_path)
        if (
            verifier.header.flags != PackFlags.CORE
            or verifier.header.lang != lang
            or verifier.header.term_cnt < 1
        ):
            return False, 0, 0
        LanguageBloomFilter.read(bloom_path, lang=lang)
        return True, verifier.header.term_cnt, core_path.stat().st_size
    except (VpackFormatError, ValueError, OSError):
        return False, 0, 0


def clamp_download_workers(value: int) -> int:
    """Clamp concurrent download worker count into `[1, 12]`."""
    return max(1, min(MAX_DOWNLOAD_WORKERS, int(value)))


def emit_progress(message: str) -> None:
    """Write one flushed status line to `sys.stderr` (keeping `stdout` pure JSON)."""
    print(message, file=sys.stderr, flush=True)


def _download_one(
    client: PoliteHttpClient, url: str, dest: Path
) -> tuple[Path, str | None]:
    try:
        client.download_to_file(url, dest)
        return dest, None
    except HttpCircuitBreakerOpenError:
        raise
    except RuntimeError as exc:
        return dest, f"download_failed:{exc}"


def download_candidates_concurrent(
    accepted: list[tuple[AudioCandidate, LicenseId]],
    *,
    dl_dir: Path,
    conditioned_cache_dir: Path,
    client: PoliteHttpClient,
    download_workers: int = DEFAULT_DOWNLOAD_WORKERS,
    progress_prefix: str = "",
    progress_every: int = DEFAULT_PROGRESS_EVERY,
    wikipa_dir: Path | None = None,
    wikipa_cache_dir: Path | None = None,
) -> tuple[
    list[tuple[AudioCandidate, int, Path, Path | None]],
    list[dict[str, str]],
    dict[str, int],
]:
    """Resolve local/cached clips and politely download missing remote audio concurrently.

    Guarantees:
    - Materializes lazy local WikIPA clips BEFORE any HTTP dispatch (0 Wikimedia hits).
    - Reuses existing non-empty files in `dl_dir` (0 redundant HTTP calls).
    - Bounded sliding window (`2 * workers`) over `ThreadPoolExecutor` sharing one
      thread-safe `PoliteHttpClient` (global rate-limit + `Retry-After` + circuit breaker).
    - Immediately cancels remaining pending futures if `HttpCircuitBreakerOpenError` trips.
    - Preserves deterministic `accepted` ordering for downstream DSP & pack writing.
    """
    eff_workers = clamp_download_workers(download_workers)
    dl_dir.mkdir(parents=True, exist_ok=True)

    if wikipa_dir is not None:
        materialize_wikipa_audio(
            [cand for cand, _ in accepted],
            wikipa_dir,
            wikipa_cache_dir or dl_dir.parent,
        )

    resolved_paths: list[Path | None] = []
    unique_jobs: dict[Path, str] = {}
    cached_count = 0

    for cand, _lic_id in accepted:
        audio_path = cand.local_audio_path
        if audio_path is not None:
            resolved_paths.append(audio_path)
            if audio_path.exists() and audio_path.stat().st_size > 0:
                cached_count += 1
            continue
        if cand.audio_url:
            dest = dl_dir / raw_download_filename(cand.source_id, cand.slug)
            resolved_paths.append(dest)
            if dest.exists() and dest.stat().st_size > 0:
                cached_count += 1
            elif dest not in unique_jobs:
                unique_jobs[dest] = cand.audio_url
            continue
        resolved_paths.append(None)

    total_to_dl = len(unique_jobs)
    if progress_prefix:
        emit_progress(
            f"{progress_prefix} preselected {len(accepted)} clips "
            f"({cached_count} cached, {total_to_dl} to download)"
        )

    download_errors: dict[Path, str] = {}
    downloaded_ok = 0
    failed_count = 0
    started_at = time.monotonic()

    if total_to_dl > 0:
        job_items = list(unique_jobs.items())
        if eff_workers == 1 or total_to_dl == 1:
            for idx, (dest, url) in enumerate(job_items, start=1):
                _, err = _download_one(client, url, dest)
                if err is not None:
                    download_errors[dest] = err
                    failed_count += 1
                else:
                    downloaded_ok += 1
                if progress_prefix and progress_every > 0 and idx % progress_every == 0:
                    elapsed = max(0.001, time.monotonic() - started_at)
                    emit_progress(
                        f"{progress_prefix} downloaded {idx}/{total_to_dl} "
                        f"({idx / elapsed:.1f} clips/s)"
                    )
        else:
            pool_size = min(eff_workers, total_to_dl)
            max_in_flight = pool_size * 2
            job_iter = iter(job_items)
            done_count = 0
            in_flight: dict[Future[tuple[Path, str | None]], Path] = {}

            aborted = False
            executor = ThreadPoolExecutor(max_workers=pool_size)
            try:
                while len(in_flight) < max_in_flight:
                    item = next(job_iter, None)
                    if item is None:
                        break
                    dest, url = item
                    fut = executor.submit(_download_one, client, url, dest)
                    in_flight[fut] = dest

                while in_flight:
                    done_set, _ = wait(in_flight.keys(), return_when=FIRST_COMPLETED)
                    for fut in done_set:
                        dest = in_flight.pop(fut)
                        try:
                            _, err = fut.result()
                        except HttpCircuitBreakerOpenError:
                            aborted = True
                            for pending in in_flight:
                                pending.cancel()
                            raise
                        done_count += 1
                        if err is not None:
                            download_errors[dest] = err
                            failed_count += 1
                        else:
                            downloaded_ok += 1
                        if (
                            progress_prefix
                            and progress_every > 0
                            and done_count % progress_every == 0
                        ):
                            elapsed = max(0.001, time.monotonic() - started_at)
                            emit_progress(
                                f"{progress_prefix} downloaded {done_count}/{total_to_dl} "
                                f"({done_count / elapsed:.1f} clips/s)"
                            )

                    while len(in_flight) < max_in_flight and not client.circuit_open:
                        item = next(job_iter, None)
                        if item is None:
                            break
                        dest, url = item
                        fut = executor.submit(_download_one, client, url, dest)
                        in_flight[fut] = dest
            finally:
                executor.shutdown(wait=not aborted, cancel_futures=aborted)

    ready_tasks: list[tuple[AudioCandidate, int, Path, Path | None]] = []
    dsp_rejected: list[dict[str, str]] = []
    for (cand, lic_id), audio_path in zip(accepted, resolved_paths, strict=True):
        if audio_path is not None and audio_path in download_errors:
            dsp_rejected.append(
                {"slug": cand.slug, "reason": download_errors[audio_path]}
            )
            continue
        if audio_path is None or not audio_path.exists():
            dsp_rejected.append({"slug": cand.slug, "reason": "missing_audio_file"})
            continue
        ready_tasks.append((cand, int(lic_id), audio_path, conditioned_cache_dir))

    stats = {
        "cached": cached_count,
        "to_download": total_to_dl,
        "downloaded": downloaded_ok,
        "download_failed": failed_count,
        "download_workers": eff_workers,
    }
    return ready_tasks, dsp_rejected, stats
