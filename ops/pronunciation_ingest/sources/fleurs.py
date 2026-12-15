"""Google FLEURS (CC BY 4.0) manifest ingestor for underserved & long-tail languages."""

from __future__ import annotations

import csv
from pathlib import Path

from ops.pronunciation_ingest.models import AudioCandidate
from ops.pronunciation_ingest.normalizer import (
    canonical_lang_code,
    normalize_region_tag,
    normalize_term,
)

FLEURS_BASE_URL = "https://huggingface.co/datasets/google/fleurs"
FLEURS_SAMPLE_RATE = 16000
_NO_SPACE_LANGS = {"zh", "ja", "th"}

# FLEURS locale folder name -> (Vipi canonical lang, BCP-47 region).
FLEURS_LOCALE_MAP: dict[str, tuple[str, str]] = {
    "sw_ke": ("sw", "sw-KE"),
    "ar_eg": ("ar", "ar-EG"),
    "ja_jp": ("ja", "ja-JP"),
    "ko_kr": ("ko", "ko-KR"),
    "cmn_hans_cn": ("zh", "zh-CN"),
    "es_419": ("es", "es-419"),
    "fr_fr": ("fr", "fr-FR"),
    "de_de": ("de", "de-DE"),
    "it_it": ("it", "it-IT"),
    "pt_br": ("pt", "pt-BR"),
    "en_us": ("en", "en-US"),
    "eu_es": ("eu", "eu-ES"),
    "az_az": ("az", "az-AZ"),
    "bs_ba": ("bs", "bs-BA"),
    "ml_in": ("ml", "ml-IN"),
    "sr_rs": ("sr", "sr-RS"),
}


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
    max_words: int = 8,
    max_duration_ms: int = 6000,
) -> list[AudioCandidate]:
    """Ingest a Google FLEURS (`CC-BY-4.0`) split TSV manifest.

    Standard FLEURS TSV format (headerless 7 columns or named DictReader header):
        id \\t file_name \\t raw_transcription \\t transcription \\t phonemes \\t num_samples \\t gender
    """
    canon_lang, region_tag = resolve_fleurs_locale(fleurs_locale)
    candidates: list[AudioCandidate] = []

    with tsv_path.open("r", encoding="utf-8") as fh:
        reader = csv.reader(fh, delimiter="\t")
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
                    extra={"fleurs_id": utt_id, "gender": gender},
                )
            )
    return candidates
