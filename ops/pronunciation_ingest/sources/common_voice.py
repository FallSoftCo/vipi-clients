"""Mozilla Common Voice (CC0-1.0) TSV ingestor for high-vote words & short phrases."""

from __future__ import annotations

import csv
import hashlib
from pathlib import Path

from ops.pronunciation_ingest.models import AudioCandidate
from ops.pronunciation_ingest.normalizer import (
    canonical_lang_code,
    normalize_region_tag,
    normalize_term,
)

COMMON_VOICE_BASE_URL = "https://commonvoice.mozilla.org/"
_NO_SPACE_LANGS = {"zh", "ja", "th"}

_ACCENT_KEYWORDS: tuple[tuple[str, str], ...] = (
    ("mexican", "es-MX"),
    ("mexico", "es-MX"),
    ("spain", "es-ES"),
    ("castilian", "es-ES"),
    ("argentin", "es-AR"),
    ("rioplatense", "es-AR"),
    ("colombia", "es-CO"),
    ("united states", "en-US"),
    ("american", "en-US"),
    ("england", "en-GB"),
    ("british", "en-GB"),
    ("scottish", "en-GB"),
    ("australian", "en-AU"),
    ("canadian", "en-CA"),
    ("france", "fr-FR"),
    ("quebec", "fr-CA"),
    ("canadien", "fr-CA"),
    ("belg", "fr-BE"),
    ("brazil", "pt-BR"),
    ("brasil", "pt-BR"),
    ("portugal", "pt-PT"),
    ("germany", "de-DE"),
    ("deutschland", "de-DE"),
    ("austria", "de-AT"),
    ("swiss", "de-CH"),
    ("kenya", "sw-KE"),
    ("tanzania", "sw-TZ"),
    ("egypt", "ar-EG"),
)


def _phrase_length_ok(text: str, lang: str, max_words: int) -> tuple[bool, bool]:
    """Check whether `text` fits single-word/short-phrase bounds; returns `(ok, is_phrase)`."""
    if lang in _NO_SPACE_LANGS:
        compact = "".join(text.split())
        if not compact or len(compact) > max_words * 3:
            return False, False
        return True, len(compact) > 4
    tokens = text.split()
    if not tokens or len(tokens) > max_words:
        return False, False
    return True, len(tokens) > 1


def _load_clip_durations(durations_path: Path | None) -> dict[str, int]:
    """Load Common Voice `clip_durations.tsv` (`clip\\tduration[ms]`)."""
    if durations_path is None or not durations_path.exists():
        return {}
    durations: dict[str, int] = {}
    with durations_path.open("r", encoding="utf-8") as fh:
        reader = csv.DictReader(fh, delimiter="\t")
        for row in reader:
            clip = (row.get("clip") or "").strip()
            raw_ms = (row.get("duration[ms]") or row.get("duration_ms") or "").strip()
            if clip and raw_ms:
                try:
                    durations[clip] = int(float(raw_ms))
                except ValueError:
                    continue
    return durations


def _region_from_accents(accents: str, canon_lang: str) -> str:
    lower = accents.strip().lower()
    if lower:
        for keyword, tag in _ACCENT_KEYWORDS:
            if keyword in lower and tag.startswith(f"{canon_lang}-"):
                return tag
    return normalize_region_tag(None, canon_lang)


def _anonymized_speaker_id(client_id: str) -> str:
    cleaned = client_id.strip()
    if not cleaned:
        return "CommonVoice_anon"
    digest = hashlib.sha256(cleaned.encode("utf-8")).hexdigest()[:8]
    return f"cv_{digest}"


def load_common_voice_tsv(
    tsv_path: Path,
    *,
    lang: str,
    clips_dir: Path | None = None,
    durations_tsv: Path | None = None,
    min_up_votes: int = 2,
    max_down_votes: int = 0,
    max_words: int = 6,
    max_duration_ms: int = 4500,
) -> list[AudioCandidate]:
    """Ingest Mozilla Common Voice (`CC0-1.0`) TSV extracting high-vote words & short phrases."""
    canon_lang = canonical_lang_code(lang)
    durations = _load_clip_durations(durations_tsv)
    candidates: list[AudioCandidate] = []

    with tsv_path.open("r", encoding="utf-8") as fh:
        reader = csv.DictReader(fh, delimiter="\t")
        for row in reader:
            sentence = (row.get("sentence") or "").strip()
            clip_rel = (row.get("path") or "").strip()
            if not sentence or not clip_rel:
                continue

            try:
                up_votes = int(row.get("up_votes") or 0)
                down_votes = int(row.get("down_votes") or 0)
            except ValueError:
                continue

            if up_votes < min_up_votes or down_votes > max_down_votes:
                continue

            canon_key = normalize_term(sentence, canon_lang)
            if not canon_key:
                continue

            length_ok, is_phrase = _phrase_length_ok(canon_key, canon_lang, max_words)
            if not length_ok:
                continue

            duration_ms = durations.get(clip_rel)
            if duration_ms is None and row.get("duration_ms"):
                try:
                    duration_ms = int(float(str(row["duration_ms"])))
                except ValueError:
                    duration_ms = None
            if duration_ms is not None and (
                duration_ms <= 0 or duration_ms > max_duration_ms
            ):
                continue

            row_locale = (row.get("locale") or "").strip()
            if row_locale:
                try:
                    if canonical_lang_code(row_locale) != canon_lang:
                        continue
                except ValueError:
                    continue

            speaker = _anonymized_speaker_id(row.get("client_id") or "")
            accents = (row.get("accents") or row.get("accent") or "").strip()
            region_tag = _region_from_accents(accents, canon_lang)

            local_path: Path | None = None
            if clips_dir is not None:
                maybe = clips_dir / clip_rel
                if maybe.exists():
                    local_path = maybe

            slug = f"cv/{canon_lang}/{clip_rel}"
            # Higher vote ratio yields slightly higher prior quality.
            vote_bonus = min(0.12, 0.03 * max(0, up_votes - min_up_votes))

            candidates.append(
                AudioCandidate(
                    lang=canon_lang,
                    display_text=sentence,
                    canonical_key=canon_key,
                    speaker_name=speaker,
                    source_id="common_voice",
                    raw_license="CC0-1.0",
                    source_url=f"{COMMON_VOICE_BASE_URL}datasets",
                    base_url=COMMON_VOICE_BASE_URL,
                    slug=slug,
                    local_audio_path=local_path,
                    region_tag=region_tag,
                    is_phrase=is_phrase,
                    is_cv_extracted=True,
                    duration_hint_ms=duration_ms,
                    up_votes=up_votes,
                    down_votes=down_votes,
                    quality_score=min(0.95, 0.80 + vote_bonus),
                )
            )
    return candidates
