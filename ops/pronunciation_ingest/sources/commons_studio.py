"""One-Whole-Language-At-A-Time Polite Wikimedia Commons Studio Fetcher & Connector.

Guarantees:
1. Host-wide exclusive `fcntl.flock` lock so ONLY ONE language ever touches Wikimedia at once.
2. Two dedicated polite rate limiters with `VipiPronunciationBot/1.1` User-Agent:
   - `commons.wikimedia.org/w/api.php`: 1 worker (sequential), `1.00 s` min interval, `Retry-After`.
   - `upload.wikimedia.org`: max 2 workers, `0.55 s` global interval, `Retry-After` + 5-wave
     circuit breaker that saves checkpoints cleanly instead of hammering.
3. 4-Stage crash-safe disk checkpoints under `<studio_dir>/<lang>/` via `commons_studio_stages`.
4. Local connector `load_commons_studio_candidates(lang, studio_dir)` emitting isolated studio
   audio (`is_studio=True`, `is_cv_extracted=False`), strictly above `cv_extracted` in ranking.
"""

from __future__ import annotations

import contextlib
import fcntl
import hashlib
import json
import os
import time
import urllib.parse
from collections.abc import Iterator
from concurrent.futures import ThreadPoolExecutor, as_completed
from datetime import datetime, timezone
from pathlib import Path

from ops.pronunciation_ingest.audio_dsp import score_raw_audio_file
from ops.pronunciation_ingest.downloader import emit_progress
from ops.pronunciation_ingest.dsp_cache import (
    atomic_write_text,
    raw_download_filename,
    sha256_path,
)
from ops.pronunciation_ingest.freq_ranker import SurfaceFrequencyRanker
from ops.pronunciation_ingest.license_policy import (
    COMMONS_LANDING_URL,
    classify_license,
)
from ops.pronunciation_ingest.models import AudioCandidate
from ops.pronunciation_ingest.normalizer import (
    canonical_lang_code,
    normalize_region_tag,
    normalize_term,
)
from ops.pronunciation_ingest.preselector import fetch_frequency_words
from ops.pronunciation_ingest.script_filter import is_native_script_term
from ops.pronunciation_ingest.sources.commons_studio_catalog import (
    DEFAULT_MAX_CATEGORY_FILES,
    DEFAULT_MAX_NEW_WORDS,
    DEFAULT_STUDIO_DIR,
    DEFAULT_STUDIO_LOCK_FILE,
    DEFAULT_TOP_FREQ_WINDOW,
    GERMAN_GRAMMAR_SUBCATEGORIES,
    STUDIO_USER_AGENT,
    WIKTIONARY_PROBE_TEMPLATES,
    StudioGapPlan,
    build_wiktionary_probe_titles,
    load_wikipa_covered_words,
    plan_studio_language_gaps,
    studio_categories_for_language,
)
from ops.pronunciation_ingest.sources.commons_studio_stages import (
    COMMONS_STUDIO_SOURCE_ID,
    MAX_UPLOAD_WORKERS,
    load_jsonl_dicts,
    stage1_scan_titles,
    stage3_verify_metadata,
)
from ops.pronunciation_ingest.sources.http_client import (
    HttpCircuitBreakerOpenError,
    PoliteHttpClient,
    close_thread_connections,
)
from ops.pronunciation_ingest.sources.lingualibre import COMMONS_FILE_BASE_URL
from ops.pronunciation_ingest.sources.ll_title_parser import infer_hyphenated_speakers

DEFAULT_API_INTERVAL_SEC = 1.00
DEFAULT_UPLOAD_INTERVAL_SEC = 0.55
DEFAULT_UPLOAD_WORKERS = 2

__all__ = [
    "COMMONS_STUDIO_SOURCE_ID",
    "DEFAULT_API_INTERVAL_SEC",
    "DEFAULT_MAX_CATEGORY_FILES",
    "DEFAULT_MAX_NEW_WORDS",
    "DEFAULT_STUDIO_DIR",
    "DEFAULT_STUDIO_LOCK_FILE",
    "DEFAULT_TOP_FREQ_WINDOW",
    "DEFAULT_UPLOAD_INTERVAL_SEC",
    "DEFAULT_UPLOAD_WORKERS",
    "GERMAN_GRAMMAR_SUBCATEGORIES",
    "MAX_UPLOAD_WORKERS",
    "STUDIO_USER_AGENT",
    "WIKTIONARY_PROBE_TEMPLATES",
    "StudioGapPlan",
    "acquire_wikimedia_fetch_lock",
    "build_wikimedia_api_client",
    "build_wikimedia_upload_client",
    "build_wiktionary_probe_titles",
    "fetch_commons_studio_language",
    "load_commons_studio_candidates",
    "load_wikipa_covered_words",
    "plan_studio_language_gaps",
    "studio_categories_for_language",
]


@contextlib.contextmanager
def acquire_wikimedia_fetch_lock(
    lock_path: Path = DEFAULT_STUDIO_LOCK_FILE,
) -> Iterator[Path]:
    """Acquire a host-wide exclusive `fcntl.flock` so only one language touches Wikimedia."""
    lock_path.parent.mkdir(parents=True, exist_ok=True)
    fd = os.open(str(lock_path), os.O_CREAT | os.O_RDWR, 0o644)
    try:
        try:
            fcntl.flock(fd, fcntl.LOCK_EX | fcntl.LOCK_NB)
        except BlockingIOError:
            emit_progress(
                f"[commons-studio] waiting for exclusive Wikimedia lock {lock_path}..."
            )
            fcntl.flock(fd, fcntl.LOCK_EX)
        os.ftruncate(fd, 0)
        os.lseek(fd, 0, os.SEEK_SET)
        os.write(
            fd,
            f"pid={os.getpid()} acquired={datetime.now(timezone.utc).isoformat()}\n".encode(
                "utf-8"
            ),
        )
        yield lock_path
    finally:
        try:
            fcntl.flock(fd, fcntl.LOCK_UN)
        finally:
            os.close(fd)


def build_wikimedia_api_client(
    *, min_interval_sec: float = DEFAULT_API_INTERVAL_SEC
) -> PoliteHttpClient:
    """Create a strictly sequential 1-worker polite API client for `commons.wikimedia.org`."""
    return PoliteHttpClient(
        user_agent=STUDIO_USER_AGENT,
        min_interval_sec=max(0.0, float(min_interval_sec)),
        timeout_sec=30.0,
        max_retries=3,
        circuit_breaker_threshold=5,
        base_cooldown_sec=3.0,
    )


def build_wikimedia_upload_client(
    *, min_interval_sec: float = DEFAULT_UPLOAD_INTERVAL_SEC
) -> PoliteHttpClient:
    """Create a polite global-rate-limited download client for `upload.wikimedia.org`."""
    return PoliteHttpClient(
        user_agent=STUDIO_USER_AGENT,
        min_interval_sec=max(0.0, float(min_interval_sec)),
        timeout_sec=40.0,
        max_retries=3,
        circuit_breaker_threshold=5,
        base_cooldown_sec=4.0,
    )


def _stage4_download_audio(
    canon_lang: str,
    lang_dir: Path,
    *,
    verified_rows: list[dict[str, object]],
    upload_client: PoliteHttpClient,
    download_workers: int,
) -> dict[str, object]:
    """Stage 4: Polite 2-worker download to `04_audio/` + `04_manifest.jsonl` + `COMPLETE.json`."""
    audio_dir = lang_dir / "04_audio"
    audio_dir.mkdir(parents=True, exist_ok=True)
    manifest_path = lang_dir / "04_manifest.jsonl"

    existing_manifest: dict[str, dict[str, object]] = {}
    for row in load_jsonl_dicts(manifest_path):
        slug = str(row.get("slug") or "")
        rel = str(row.get("local_audio_path") or "")
        if slug and rel:
            fpath = lang_dir / rel
            if fpath.is_file() and fpath.stat().st_size > 0:
                existing_manifest[slug] = row

    pending: list[tuple[dict[str, object], Path]] = []
    skipped_existing = 0
    for row in verified_rows:
        slug = str(row.get("slug") or "").strip()
        audio_url = str(row.get("audio_url") or "").strip()
        if not slug or not audio_url:
            continue
        if not classify_license(str(row.get("raw_license") or "")).allowed:
            continue
        row_key = normalize_term(
            str(row.get("canonical_key") or row.get("display_text") or ""), canon_lang
        )
        if not row_key or not is_native_script_term(row_key, canon_lang):
            continue
        fname = raw_download_filename(COMMONS_STUDIO_SOURCE_ID, slug)
        dest = audio_dir / fname
        if dest.is_file() and dest.stat().st_size > 0:
            skipped_existing += 1
            if slug not in existing_manifest:
                existing_manifest[slug] = {
                    **row,
                    "local_audio_path": f"04_audio/{fname}",
                    "bytes": dest.stat().st_size,
                    "sha256": sha256_path(dest),
                }
            continue
        pending.append((row, dest))

    def _flush_manifest() -> None:
        lines = [
            json.dumps(r, ensure_ascii=False, separators=(",", ":"))
            for r in existing_manifest.values()
        ]
        atomic_write_text(manifest_path, ("\n".join(lines) + "\n") if lines else "")

    _flush_manifest()
    downloaded = 0
    failed = 0
    circuit_tripped = False
    eff_workers = max(1, min(MAX_UPLOAD_WORKERS, int(download_workers)))
    started = time.monotonic()

    def _dl_one(
        item: tuple[dict[str, object], Path],
    ) -> tuple[str, dict[str, object] | None, str]:
        row, dest = item
        try:
            upload_client.download_to_file(str(row["audio_url"]), dest)
            if not dest.is_file() or dest.stat().st_size <= 0:
                return "failed", None, "empty download"
            studio_score = score_raw_audio_file(dest)
            mrow: dict[str, object] = {
                **row,
                "local_audio_path": f"04_audio/{dest.name}",
                "bytes": dest.stat().st_size,
                "sha256": sha256_path(dest),
            }
            if studio_score is not None:
                mrow["acoustic_studio_score"] = studio_score
            return "ok", mrow, ""
        except HttpCircuitBreakerOpenError as exc:
            return "circuit_open", None, str(exc)
        except (RuntimeError, OSError) as exc:
            return "failed", None, str(exc)
        finally:
            close_thread_connections()

    if pending:
        emit_progress(
            f"[studio:{canon_lang}] stage4 downloading {len(pending)} files "
            f"(skipped_existing={skipped_existing}, workers={eff_workers})"
        )
        with ThreadPoolExecutor(max_workers=eff_workers) as pool:
            futures = {pool.submit(_dl_one, item): item for item in pending}
            done_since_flush = 0
            for fut in as_completed(futures):
                status, mrow, _err = fut.result()
                if status == "ok" and mrow is not None:
                    existing_manifest[str(mrow["slug"])] = mrow
                    downloaded += 1
                    done_since_flush += 1
                elif status == "circuit_open":
                    circuit_tripped = True
                    for other in futures:
                        other.cancel()
                    break
                else:
                    failed += 1
                if done_since_flush >= 20:
                    _flush_manifest()
                    done_since_flush = 0
                    elapsed = max(0.1, time.monotonic() - started)
                    emit_progress(
                        f"[studio:{canon_lang}] stage4 progress "
                        f"{downloaded + failed}/{len(pending)} "
                        f"(ok={downloaded}, failed={failed}, {downloaded / elapsed:.2f} files/s)"
                    )
        _flush_manifest()

    excessive_failures = bool(pending) and failed > max(
        5, int(len(verified_rows) * 0.15)
    )
    complete = (not circuit_tripped) and (not excessive_failures)
    summary: dict[str, object] = {
        "lang": canon_lang,
        "status": (
            "circuit_breaker_paused"
            if circuit_tripped
            else ("complete" if complete else "partial_failures")
        ),
        "verified_total": len(verified_rows),
        "manifest_total": len(existing_manifest),
        "downloaded_this_run": downloaded,
        "skipped_existing": skipped_existing,
        "failed": failed,
        "circuit_breaker_tripped": circuit_tripped,
        "completed_at": datetime.now(timezone.utc).isoformat(),
    }
    if complete:
        atomic_write_text(
            lang_dir / "COMPLETE.json",
            json.dumps(summary, ensure_ascii=False, indent=2) + "\n",
        )
    return summary


def fetch_commons_studio_language(
    lang: str,
    *,
    studio_dir: Path = DEFAULT_STUDIO_DIR,
    cache_dir: Path | None = None,
    wikipa_index_path: Path | None = None,
    frequency_files: list[Path] | None = None,
    lock_path: Path | None = DEFAULT_STUDIO_LOCK_FILE,
    max_new_words: int = DEFAULT_MAX_NEW_WORDS,
    top_freq_window: int = DEFAULT_TOP_FREQ_WINDOW,
    max_category_files: int = DEFAULT_MAX_CATEGORY_FILES,
    probe_wiktionary: bool = True,
    api_interval_sec: float = DEFAULT_API_INTERVAL_SEC,
    upload_interval_sec: float = DEFAULT_UPLOAD_INTERVAL_SEC,
    download_workers: int = DEFAULT_UPLOAD_WORKERS,
    refresh: bool = False,
    api_client: PoliteHttpClient | None = None,
    upload_client: PoliteHttpClient | None = None,
) -> dict[str, object]:
    """Run the 4-stage crash-safe polite Wikimedia Studio fetcher for ONE language."""
    canon_lang = canonical_lang_code(lang)
    lang_dir = studio_dir / canon_lang
    lang_dir.mkdir(parents=True, exist_ok=True)
    complete_path = lang_dir / "COMPLETE.json"

    if not refresh and complete_path.is_file():
        try:
            existing = json.loads(complete_path.read_text(encoding="utf-8"))
            if isinstance(existing, dict) and existing.get("status") == "complete":
                return {**existing, "already_complete": True}
        except (OSError, ValueError):
            pass

    lock_cm = (
        acquire_wikimedia_fetch_lock(lock_path)
        if lock_path is not None
        else contextlib.nullcontext()
    )
    with lock_cm:
        api = api_client or build_wikimedia_api_client(
            min_interval_sec=api_interval_sec
        )
        upload = upload_client or build_wikimedia_upload_client(
            min_interval_sec=upload_interval_sec
        )

        # Stage 1: Resumable `cmcontinue` category title scan.
        titles, stage1_ok = stage1_scan_titles(
            canon_lang,
            lang_dir,
            api_client=api,
            max_category_files=max_category_files,
            refresh=refresh,
        )
        if not stage1_ok:
            return {
                "lang": canon_lang,
                "status": "circuit_breaker_paused",
                "paused_stage": "stage1_titles",
                "titles_scanned": len(titles),
            }

        # Stage 2: Gap diff vs `wikipa_index/{lang}.jsonl` + Top-10k FrequencyWords ranking.
        plan_path = lang_dir / "02_gap_plan.json"
        if not refresh and plan_path.is_file():
            plan = StudioGapPlan.from_dict(
                json.loads(plan_path.read_text(encoding="utf-8"))
            )
        else:
            freq_paths = list(frequency_files or [])
            if not freq_paths and cache_dir is not None:
                fw = fetch_frequency_words(canon_lang, cache_dir, client=api)
                if fw is not None:
                    freq_paths.append(fw)
            ranker = SurfaceFrequencyRanker(canon_lang, frequency_files=freq_paths)
            wikipa_covered = load_wikipa_covered_words(
                canon_lang, cache_dir=cache_dir, wikipa_index_path=wikipa_index_path
            )
            plan = plan_studio_language_gaps(
                canon_lang,
                titles=titles,
                wikipa_covered=wikipa_covered,
                ranker=ranker,
                max_new_words=max_new_words,
                top_freq_window=top_freq_window,
                probe_wiktionary=probe_wiktionary,
            )
            atomic_write_text(
                plan_path,
                json.dumps(plan.to_dict(), ensure_ascii=False, indent=2) + "\n",
            )

        emit_progress(
            f"[studio:{canon_lang}] stage2 plan: wikipa={plan.wikipa_covered_words}, "
            f"missing_in_titles={plan.total_missing_from_titles}, "
            f"top_freq={len(plan.top_freq_targets)}, "
            f"wikt_probes={len(plan.wiktionary_probe_words)}, "
            f"tail={len(plan.tail_targets)}"
        )

        # Stage 3: Batched 50-title `imageinfo` + strict commercial license verification.
        known_speakers = infer_hyphenated_speakers(titles)
        verified_rows, stage3_ok = stage3_verify_metadata(
            canon_lang,
            lang_dir,
            plan=plan,
            api_client=api,
            known_speakers=known_speakers,
            refresh=refresh,
        )
        if not stage3_ok:
            return {
                "lang": canon_lang,
                "status": "circuit_breaker_paused",
                "paused_stage": "stage3_verify",
                "verified_count": len(verified_rows),
            }

        # Stage 4: Polite 2-worker audio download + crash-safe manifest + COMPLETE.json.
        stage4_summary = _stage4_download_audio(
            canon_lang,
            lang_dir,
            verified_rows=verified_rows,
            upload_client=upload,
            download_workers=download_workers,
        )
        return {
            **stage4_summary,
            "studio_dir": str(lang_dir),
            "wikipa_covered_words": plan.wikipa_covered_words,
            "titles_scanned": plan.total_scanned_titles,
            "missing_in_titles": plan.total_missing_from_titles,
        }


def _resolve_safe_studio_audio(raw_path: str, base_dir: Path) -> Path | None:
    cleaned = raw_path.strip()
    if not cleaned:
        return None
    cand = Path(cleaned)
    if cand.is_absolute():
        resolved = cand
    else:
        if ".." in cand.parts:
            return None
        base_resolved = base_dir.resolve()
        resolved = (base_resolved / cand).resolve()
        try:
            resolved.relative_to(base_resolved)
        except ValueError:
            return None
    if not resolved.is_file() or resolved.stat().st_size <= 0:
        return None
    return resolved


def load_commons_studio_candidates(lang: str, studio_dir: Path) -> list[AudioCandidate]:
    """Load verified isolated studio recordings from `<studio_dir>/<lang>/04_manifest.jsonl`."""
    canon = canonical_lang_code(lang)
    if studio_dir.is_file():
        manifest_path, base_dir = studio_dir, studio_dir.parent
    else:
        base_dir = studio_dir / canon
        manifest_path = base_dir / "04_manifest.jsonl"
    if not manifest_path.is_file():
        return []

    candidates: list[AudioCandidate] = []
    seen_slugs: set[str] = set()
    for idx, row in enumerate(load_jsonl_dicts(manifest_path)):
        row_lang = str(row.get("lang") or "").strip()
        if row_lang:
            try:
                if canonical_lang_code(row_lang) != canon:
                    continue
            except ValueError:
                continue
        raw_license = str(row.get("raw_license") or "").strip()
        if not classify_license(raw_license).allowed:
            continue
        audio_path = _resolve_safe_studio_audio(
            str(row.get("local_audio_path") or ""), base_dir
        )
        if audio_path is None:
            continue
        display_text = " ".join(
            str(row.get("display_text") or row.get("canonical_key") or "").split()
        )
        canon_key = normalize_term(str(row.get("canonical_key") or display_text), canon)
        if (
            not canon_key
            or len(canon_key.split()) != 1
            or not is_native_script_term(canon_key, canon)
        ):
            continue
        slug = str(row.get("slug") or "").strip() or (
            f"commons_studio/{canon}/{idx}_"
            f"{hashlib.sha256(audio_path.name.encode()).hexdigest()[:12]}"
        )
        if slug in seen_slugs:
            continue
        seen_slugs.add(slug)
        speaker = (
            " ".join(str(row.get("speaker_name") or "").split())
            or "Wikimedia Commons Studio"
        )
        region_tag = normalize_region_tag(
            str(row.get("region_tag") or "").strip() or None, canon
        )
        raw_q = row.get("acoustic_studio_score")
        quality = (
            max(0.0, min(1.0, float(raw_q)))
            if isinstance(raw_q, (int, float)) and not isinstance(raw_q, bool)
            else 0.92
        )
        raw_source = str(row.get("source_url") or "").strip()
        if not raw_source or raw_source == COMMONS_FILE_BASE_URL:
            slug_part = slug[5:] if slug.startswith("File:") else slug
            encoded = urllib.parse.quote(slug_part.replace(" ", "_"), safe="/():,-.")
            source_url = f"{COMMONS_FILE_BASE_URL}{encoded}"
        else:
            source_url = raw_source
        raw_base = str(row.get("base_url") or "").strip()
        base_url = (
            COMMONS_LANDING_URL
            if (not raw_base or raw_base.startswith(COMMONS_FILE_BASE_URL))
            else raw_base
        )
        candidates.append(
            AudioCandidate(
                lang=canon,
                display_text=display_text or canon_key,
                canonical_key=canon_key,
                speaker_name=speaker,
                source_id=COMMONS_STUDIO_SOURCE_ID,
                raw_license=raw_license,
                source_url=source_url,
                base_url=base_url,
                slug=slug,
                audio_url=str(row.get("audio_url") or "").strip() or None,
                local_audio_path=audio_path,
                region_tag=region_tag,
                is_phrase=False,
                is_studio=True,
                is_cv_extracted=False,
                quality_score=quality,
                extra={
                    "origin_source": str(row.get("origin_source") or "commons_studio")
                },
            )
        )
    return candidates
