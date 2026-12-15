"""Tatoeba `sentences_with_audio.csv` ingestor (strictly CC0 / CC BY speakers only)."""

from __future__ import annotations

import bz2
import csv
import os
import secrets
import shutil
import tarfile
from pathlib import Path

from ops.pronunciation_ingest.license_policy import LicenseVerifier
from ops.pronunciation_ingest.models import AudioCandidate
from ops.pronunciation_ingest.normalizer import canonical_lang_code, normalize_term
from ops.pronunciation_ingest.sources.http_client import PoliteHttpClient
from ops.pronunciation_ingest.sources.lang_catalog import (
    SPARSE_SINGLE_WORD_LANGS,
    VIPI_TO_TATOEBA_ISO3,
)

TATOEBA_BASE_URL = "https://tatoeba.org/en/sentences/show/"
TATOEBA_AUDIO_DOWNLOAD_URL = "https://tatoeba.org/audio/download/"
TATOEBA_AUDIO_EXPORT_URL = (
    "https://downloads.tatoeba.org/exports/sentences_with_audio.tar.bz2"
)
TATOEBA_PER_LANG_BASE = "https://downloads.tatoeba.org/exports/per_language"
_NO_SPACE_LANGS = {"zh", "ja", "th"}


def load_tatoeba_sentences_map(
    sentences_csv: Path,
    *,
    lang_filter: str | None = None,
) -> dict[str, tuple[str, str]]:
    """Load Tatoeba `sentences.csv` (`sentence_id\\tlang\\ttext`) into `{id: (lang, text)}`."""
    target_lang = canonical_lang_code(lang_filter) if lang_filter else None
    mapping: dict[str, tuple[str, str]] = {}
    with sentences_csv.open("r", encoding="utf-8", errors="replace") as fh:
        reader = csv.reader(fh, delimiter="\t", quoting=csv.QUOTE_NONE)
        for row in reader:
            if len(row) < 3:
                continue
            sid, raw_lang, text = row[0].strip(), row[1].strip(), row[2].strip()
            if not sid or not raw_lang or not text:
                continue
            try:
                canon_lang = canonical_lang_code(raw_lang)
            except ValueError:
                continue
            if target_lang and canon_lang != target_lang:
                continue
            mapping[sid] = (canon_lang, text)
    return mapping


def _short_phrase_ok(canon_key: str, lang: str, max_words: int) -> tuple[bool, bool]:
    if lang in _NO_SPACE_LANGS:
        compact = "".join(canon_key.split())
        if not compact or len(compact) > max_words * 3:
            return False, False
        return True, len(compact) > 4
    words = canon_key.split()
    if not words or len(words) > max_words:
        return False, False
    return True, len(words) > 1


def load_tatoeba_audio(
    audio_csv: Path,
    *,
    sentences_csv: Path | None = None,
    sentences_map: dict[str, tuple[str, str]] | None = None,
    lang_filter: str | None = None,
    audio_dir: Path | None = None,
    max_words: int = 6,
    verifier: LicenseVerifier | None = None,
    strict_filter: bool = True,
) -> list[AudioCandidate]:
    """Ingest Tatoeba `sentences_with_audio.csv` allowing ONLY CC0 / CC BY rows.

    Official TSV format (headerless or with header):
        sentence_id \\t audio_id \\t username \\t license \\t attribution_url [\\t lang \\t text]

    When `strict_filter=True` (default), non-commercial (`CC BY-NC`), `ND`, `\\N`,
    and blank-license rows are immediately rejected & audit-logged via `verifier`.
    """
    target_lang = canonical_lang_code(lang_filter) if lang_filter else None
    sent_lookup: dict[str, tuple[str, str]] = dict(sentences_map or {})
    if sentences_csv is not None:
        sent_lookup.update(
            load_tatoeba_sentences_map(sentences_csv, lang_filter=target_lang)
        )

    gate = verifier or LicenseVerifier()
    candidates: list[AudioCandidate] = []

    with audio_csv.open("r", encoding="utf-8", errors="replace") as fh:
        reader = csv.reader(fh, delimiter="\t", quoting=csv.QUOTE_NONE)
        for row_idx, row in enumerate(reader):
            if len(row) < 4:
                continue
            if row_idx == 0 and row[0].strip().lower() in ("sentence_id", "id"):
                continue

            sid = row[0].strip()
            audio_id = row[1].strip()
            username = row[2].strip()
            raw_license = row[3].strip()
            attribution_url = row[4].strip() if len(row) > 4 else ""

            if raw_license == "\\N":
                raw_license = ""
            if attribution_url == "\\N":
                attribution_url = ""

            inline_lang = row[5].strip() if len(row) > 5 else ""
            inline_text = row[6].strip() if len(row) > 6 else ""

            if sid in sent_lookup:
                canon_lang, display_text = sent_lookup[sid]
            elif inline_lang and inline_text:
                try:
                    canon_lang = canonical_lang_code(inline_lang)
                except ValueError:
                    continue
                display_text = inline_text
            else:
                continue

            if target_lang and canon_lang != target_lang:
                continue

            canon_key = normalize_term(display_text, canon_lang)
            if not canon_key:
                continue

            ok_len, is_phrase = _short_phrase_ok(canon_key, canon_lang, max_words)
            if not ok_len:
                continue

            source_url = attribution_url or f"{TATOEBA_BASE_URL}{sid}"
            if not source_url.startswith(("http://", "https://")):
                source_url = f"{TATOEBA_BASE_URL}{sid}"

            slug = f"tatoeba/{canon_lang}/{audio_id or sid}.mp3"
            local_path: Path | None = None
            if audio_dir is not None:
                for name in (
                    f"{audio_id}.mp3",
                    f"{sid}.mp3",
                    f"{audio_id}.ogg",
                    f"{sid}.ogg",
                ):
                    maybe = audio_dir / name
                    if maybe.exists():
                        local_path = maybe
                        break

            cand = AudioCandidate(
                lang=canon_lang,
                display_text=display_text,
                canonical_key=canon_key,
                speaker_name=username,
                source_id="tatoeba",
                raw_license=raw_license,
                source_url=source_url,
                base_url=TATOEBA_BASE_URL,
                slug=slug,
                audio_url=f"{TATOEBA_AUDIO_DOWNLOAD_URL}{audio_id or sid}",
                local_audio_path=local_path,
                region_tag=canon_lang,
                is_phrase=is_phrase,
                quality_score=0.84,
            )

            if strict_filter:
                decision = gate.verify_candidate(cand)
                if not decision.allowed:
                    continue
            candidates.append(cand)
    return candidates


def _ensure_tatoeba_audio_csv(cache_dir: Path, client: PoliteHttpClient) -> Path:
    """Download & extract `sentences_with_audio.tar.bz2` ONCE into shared `cache_dir/tatoeba`."""
    tdir = cache_dir / "tatoeba"
    csv_path = tdir / "sentences_with_audio.csv"
    if csv_path.is_file() and csv_path.stat().st_size > 0:
        return csv_path

    archive = tdir / "sentences_with_audio.tar.bz2"
    if not archive.is_file() or archive.stat().st_size == 0:
        client.download_to_file_streaming(TATOEBA_AUDIO_EXPORT_URL, archive)

    tdir.mkdir(parents=True, exist_ok=True)
    with tarfile.open(archive, mode="r:bz2") as tf:
        for member in tf:
            if member.isfile() and member.name.endswith(".csv"):
                extracted = tf.extractfile(member)
                if extracted is None:
                    continue
                tmp = tdir / f".audio.csv.tmp.{os.getpid()}.{secrets.token_hex(4)}"
                try:
                    with tmp.open("wb") as out_fh:
                        shutil.copyfileobj(extracted, out_fh, length=262_144)
                        out_fh.flush()
                        os.fsync(out_fh.fileno())
                    os.replace(tmp, csv_path)
                except BaseException:
                    tmp.unlink(missing_ok=True)
                    raise
                return csv_path
    raise RuntimeError(f"No CSV found inside {archive}")


def _ensure_tatoeba_lang_sentences(
    iso3: str, cache_dir: Path, client: PoliteHttpClient
) -> Path | None:
    """Download & decompress per-language Tatoeba `{iso3}_sentences.tsv.bz2`."""
    tdir = cache_dir / "tatoeba" / "sentences"
    tsv_path = tdir / f"{iso3}_sentences.tsv"
    if tsv_path.is_file() and tsv_path.stat().st_size > 0:
        return tsv_path

    bz2_path = tdir / f"{iso3}_sentences.tsv.bz2"
    url = f"{TATOEBA_PER_LANG_BASE}/{iso3}/{iso3}_sentences.tsv.bz2"
    try:
        if not bz2_path.is_file() or bz2_path.stat().st_size == 0:
            client.download_to_file_streaming(url, bz2_path)
        tdir.mkdir(parents=True, exist_ok=True)
        tmp = tdir / f".{iso3}.tsv.tmp.{os.getpid()}.{secrets.token_hex(4)}"
        try:
            with bz2.open(bz2_path, "rb") as src, tmp.open("wb") as dst:
                shutil.copyfileobj(src, dst, length=262_144)
                dst.flush()
                os.fsync(dst.fileno())
            os.replace(tmp, tsv_path)
        except BaseException:
            tmp.unlink(missing_ok=True)
            raise
        return tsv_path
    except (RuntimeError, OSError, EOFError):
        return None


def fetch_tatoeba_audio(
    lang: str,
    cache_dir: Path,
    *,
    max_words: int | None = None,
    max_clips: int | None = 1000,
    verifier: LicenseVerifier | None = None,
    client: PoliteHttpClient | None = None,
) -> list[AudioCandidate]:
    """Fetch strictly allowlisted (CC0 / CC-BY / CC-BY-SA) Tatoeba audio candidates for `lang`.

    Caches `sentences_with_audio.csv` ONCE across all 65 languages, fetches lightweight
    per-language `{iso3}_sentences.tsv.bz2`, and drops all NC/ND/blank rows immediately.
    """
    canon_lang = canonical_lang_code(lang)
    iso_codes = VIPI_TO_TATOEBA_ISO3.get(canon_lang, ())
    if not iso_codes:
        return []

    eff_max_words = (
        max_words
        if max_words is not None
        else (8 if canon_lang in SPARSE_SINGLE_WORD_LANGS else 6)
    )
    http = client or PoliteHttpClient()
    try:
        audio_csv = _ensure_tatoeba_audio_csv(cache_dir, http)
    except (RuntimeError, OSError, tarfile.TarError):
        return []

    sentences_map: dict[str, tuple[str, str]] = {}
    for iso3 in iso_codes:
        sent_path = _ensure_tatoeba_lang_sentences(iso3, cache_dir, http)
        if sent_path is not None:
            sentences_map.update(
                load_tatoeba_sentences_map(sent_path, lang_filter=canon_lang)
            )
    if not sentences_map:
        return []

    cands = load_tatoeba_audio(
        audio_csv,
        sentences_map=sentences_map,
        lang_filter=canon_lang,
        max_words=eff_max_words,
        verifier=verifier,
        strict_filter=True,
    )
    if max_clips is not None and len(cands) > max_clips:
        cands = cands[:max_clips]
    return cands
