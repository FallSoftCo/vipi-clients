"""Google FLEURS (CC BY 4.0) manifest & HuggingFace archive ingestor for 60/65 languages."""

from __future__ import annotations

import csv
import os
import secrets
import shutil
import tarfile
import zlib
from pathlib import Path

from ops.pronunciation_ingest.models import AudioCandidate
from ops.pronunciation_ingest.normalizer import (
    canonical_lang_code,
    normalize_region_tag,
    normalize_term,
)
from ops.pronunciation_ingest.sources.http_client import PoliteHttpClient
from ops.pronunciation_ingest.sources.lang_catalog import (
    ULTRA_SPARSE_LANGS,
    VIPI_TO_FLEURS_LOCALE,
)

FLEURS_BASE_URL = "https://huggingface.co/datasets/google/fleurs"
FLEURS_RESOLVE_BASE = "https://huggingface.co/datasets/google/fleurs/resolve/main/data"
FLEURS_SAMPLE_RATE = 16000
_NO_SPACE_LANGS = {"zh", "ja", "th"}


def _build_fleurs_locale_map() -> dict[str, tuple[str, str]]:
    mapping: dict[str, tuple[str, str]] = {"eu_es": ("eu", "eu-ES")}
    for lang, locale in VIPI_TO_FLEURS_LOCALE.items():
        parts = locale.split("_")
        region_part = parts[-1] if len(parts) >= 2 else ""
        if region_part.isdigit():
            region = f"{lang}-{region_part}"
        elif len(region_part) == 2 and region_part.isalpha():
            region = f"{lang}-{region_part.upper()}"
        else:
            region = lang
        mapping[locale] = (lang, region)
    return mapping


# FLEURS locale folder name -> (Vipi canonical lang, BCP-47 region).
FLEURS_LOCALE_MAP: dict[str, tuple[str, str]] = _build_fleurs_locale_map()


def resolve_fleurs_locale(fleurs_locale: str) -> tuple[str, str]:
    """Map FLEURS locale code (e.g. `sw_ke`, `ar_eg`, `ja_jp`) to `(lang, region)`."""
    cleaned = fleurs_locale.strip().lower()
    if cleaned in FLEURS_LOCALE_MAP:
        return FLEURS_LOCALE_MAP[cleaned]
    parts = cleaned.replace("-", "_").split("_")
    canon_lang = canonical_lang_code(parts[0])
    region = normalize_region_tag(
        f"{canon_lang}-{parts[-1]}"
        if len(parts) >= 2 and len(parts[-1]) == 2
        else None,
        canon_lang,
    )
    return canon_lang, region


def load_fleurs_tsv(
    tsv_path: Path,
    *,
    fleurs_locale: str,
    audio_dir: Path | None = None,
    max_words: int = 3,
    max_duration_ms: int = 4500,
) -> list[AudioCandidate]:
    """Ingest a Google FLEURS (`CC-BY-4.0`) split TSV manifest.

    Standard FLEURS TSV format (headerless 7 columns or named DictReader header):
        id \\t file_name \\t raw_transcription \\t transcription \\t phonemes \\t num_samples \\t gender
    """
    canon_lang, region_tag = resolve_fleurs_locale(fleurs_locale)
    candidates: list[AudioCandidate] = []

    with tsv_path.open("r", encoding="utf-8", errors="replace") as fh:
        reader = csv.reader(fh, delimiter="\t", quoting=csv.QUOTE_NONE)
        for row_idx, row in enumerate(reader):
            if len(row) < 3:
                continue
            if row_idx == 0 and row[0].strip().lower() in ("id", "utt_id"):
                continue

            utt_id = row[0].strip()
            file_name = row[1].strip()
            raw_text = row[2].strip()
            norm_fallback = row[3].strip() if len(row) > 3 else ""
            num_samples_raw = row[5].strip() if len(row) > 5 else ""
            gender = row[6].strip().upper() if len(row) > 6 else ""

            display_text = raw_text or norm_fallback
            if not display_text or not file_name:
                continue

            canon_key = normalize_term(display_text, canon_lang)
            if not canon_key:
                continue

            if canon_lang in _NO_SPACE_LANGS:
                compact = "".join(canon_key.split())
                if not compact or len(compact) > max_words * 3:
                    continue
                is_phrase = len(compact) > 4
            else:
                words = canon_key.split()
                if not words or len(words) > max_words:
                    continue
                is_phrase = len(words) > 1

            duration_ms: int | None = None
            if num_samples_raw:
                try:
                    samples = int(num_samples_raw)
                    duration_ms = int(round(samples * 1000.0 / FLEURS_SAMPLE_RATE))
                except ValueError:
                    duration_ms = None
            if duration_ms is not None and (
                duration_ms <= 0 or duration_ms > max_duration_ms
            ):
                continue

            local_path: Path | None = None
            if audio_dir is not None:
                maybe = audio_dir / file_name
                if maybe.exists():
                    local_path = maybe

            gender_suffix = f"_{gender.lower()}" if gender in ("MALE", "FEMALE") else ""
            speaker_name = f"Google FLEURS ({fleurs_locale}{gender_suffix})"
            slug = f"fleurs/{fleurs_locale}/{file_name}"

            candidates.append(
                AudioCandidate(
                    lang=canon_lang,
                    display_text=display_text,
                    canonical_key=canon_key,
                    speaker_name=speaker_name,
                    source_id="fleurs",
                    raw_license="CC-BY-4.0",
                    source_url=f"{FLEURS_BASE_URL}#/{fleurs_locale}/{utt_id}",
                    base_url=FLEURS_BASE_URL,
                    slug=slug,
                    local_audio_path=local_path,
                    region_tag=region_tag,
                    is_phrase=is_phrase,
                    is_studio=True,
                    duration_hint_ms=duration_ms,
                    quality_score=0.88,
                    extra={
                        "fleurs_id": utt_id,
                        "gender": gender,
                        "file_name": file_name,
                    },
                )
            )
    return candidates


def _extract_selected_tar_members(
    tar_path: Path,
    dest_dir: Path,
    wanted_names: set[str],
) -> dict[str, Path]:
    """Extract only `wanted_names` (by basename) from a `.tar.gz` safely into `dest_dir`."""
    dest_dir.mkdir(parents=True, exist_ok=True)
    extracted_paths: dict[str, Path] = {}
    remaining = {name for name in wanted_names if not (dest_dir / name).is_file()}
    for name in wanted_names:
        existing = dest_dir / name
        if existing.is_file() and existing.stat().st_size > 0:
            extracted_paths[name] = existing
    if not remaining:
        return extracted_paths

    with tarfile.open(tar_path, mode="r:*") as tf:
        for member in tf:
            if not member.isfile():
                continue
            rel = Path(member.name)
            if rel.is_absolute() or ".." in rel.parts:
                continue
            base = rel.name
            if base not in remaining:
                continue
            src = tf.extractfile(member)
            if src is None:
                continue
            target = dest_dir / base
            tmp = dest_dir / f".{base}.tmp.{os.getpid()}.{secrets.token_hex(4)}"
            try:
                with tmp.open("wb") as out_fh:
                    shutil.copyfileobj(src, out_fh, length=131_072)
                os.replace(tmp, target)
            except BaseException:
                tmp.unlink(missing_ok=True)
                raise
            extracted_paths[base] = target
            remaining.discard(base)
            if not remaining:
                break
    return extracted_paths


def _download_and_extract_tar_with_retry(
    http: PoliteHttpClient,
    tar_url: str,
    tar_path: Path,
    dest_dir: Path,
    wanted_names: set[str],
) -> dict[str, Path]:
    """Extract `wanted_names` from `tar_path`, deleting & retrying once on truncated archives."""
    for attempt in range(2):
        if not tar_path.is_file() or tar_path.stat().st_size == 0:
            http.download_to_file_streaming(tar_url, tar_path)
        try:
            return _extract_selected_tar_members(tar_path, dest_dir, wanted_names)
        except (EOFError, tarfile.ReadError, tarfile.TarError, zlib.error):
            tar_path.unlink(missing_ok=True)
            if attempt == 1:
                raise
    return {}


def fetch_fleurs_split(
    lang: str,
    cache_dir: Path,
    *,
    splits: tuple[str, ...] = ("dev", "test"),
    max_words: int | None = None,
    max_duration_ms: int | None = None,
    max_clips: int | None = None,
    client: PoliteHttpClient | None = None,
) -> list[AudioCandidate]:
    """Fetch & selectively extract Google FLEURS (`CC-BY-4.0`) short utterances from HuggingFace.

    Defaults to `<= 2` words on normal languages (capturing single words & 2-word greetings while
    rejecting long Wikipedia sentences) and `<= 3` words ONLY on `ULTRA_SPARSE_LANGS`.
    Automatically recovers from truncated cached `.tar.gz` archives by unlinking & retrying once.
    """
    canon_lang = canonical_lang_code(lang)
    locale = VIPI_TO_FLEURS_LOCALE.get(canon_lang)
    if not locale:
        return []

    is_ultra_sparse = canon_lang in ULTRA_SPARSE_LANGS
    eff_max_words = (
        max_words if max_words is not None else (3 if is_ultra_sparse else 2)
    )
    eff_max_dur = (
        max_duration_ms
        if max_duration_ms is not None
        else (4000 if is_ultra_sparse else 3000)
    )

    http = client or PoliteHttpClient()
    locale_dir = cache_dir / "fleurs" / locale
    results: list[AudioCandidate] = []
    seen_slugs: set[str] = set()

    for split in splits:
        if max_clips is not None and len(results) >= max_clips:
            break
        tsv_path = locale_dir / f"{split}.tsv"
        tsv_url = f"{FLEURS_RESOLVE_BASE}/{locale}/{split}.tsv"
        try:
            if not tsv_path.is_file() or tsv_path.stat().st_size == 0:
                http.download_to_file(tsv_url, tsv_path)
        except RuntimeError:
            continue

        split_audio_dir = locale_dir / split
        cands = load_fleurs_tsv(
            tsv_path,
            fleurs_locale=locale,
            audio_dir=split_audio_dir,
            max_words=eff_max_words,
            max_duration_ms=eff_max_dur,
        )
        if not cands:
            continue

        if max_clips is not None:
            budget = max(0, max_clips - len(results))
            cands = cands[:budget]

        wanted_files = {
            c.extra["file_name"]
            for c in cands
            if c.local_audio_path is None and c.extra.get("file_name")
        }
        if wanted_files:
            tar_path = locale_dir / f"{split}.tar.gz"
            tar_url = f"{FLEURS_RESOLVE_BASE}/{locale}/audio/{split}.tar.gz"
            try:
                extracted = _download_and_extract_tar_with_retry(
                    http, tar_url, tar_path, split_audio_dir, wanted_files
                )
                for c in cands:
                    fn = c.extra.get("file_name", "")
                    if c.local_audio_path is None and fn in extracted:
                        c.local_audio_path = extracted[fn]
            except (RuntimeError, OSError, EOFError, tarfile.TarError, zlib.error):
                continue

        for c in cands:
            if c.local_audio_path is not None and c.slug not in seen_slugs:
                seen_slugs.add(c.slug)
                results.append(c)
                if max_clips is not None and len(results) >= max_clips:
                    break
    return results
