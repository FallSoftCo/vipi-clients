"""Tatoeba `sentences_with_audio.csv` ingestor (strictly CC0 / CC BY speakers only)."""

from __future__ import annotations

import csv
from pathlib import Path

from ops.pronunciation_ingest.license_policy import LicenseVerifier
from ops.pronunciation_ingest.models import AudioCandidate
from ops.pronunciation_ingest.normalizer import canonical_lang_code, normalize_term

TATOEBA_BASE_URL = "https://tatoeba.org/en/sentences/show/"
TATOEBA_AUDIO_BASE_URL = "https://audio.tatoeba.org/sentences/"
_NO_SPACE_LANGS = {"zh", "ja", "th"}


def load_tatoeba_sentences_map(
    sentences_csv: Path,
    *,
    lang_filter: str | None = None,
) -> dict[str, tuple[str, str]]:
    """Load Tatoeba `sentences.csv` (`sentence_id\\tlang\\ttext`) into `{id: (lang, text)}`."""
    target_lang = canonical_lang_code(lang_filter) if lang_filter else None
    mapping: dict[str, tuple[str, str]] = {}
    with sentences_csv.open("r", encoding="utf-8") as fh:
        reader = csv.reader(fh, delimiter="\t")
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

    with audio_csv.open("r", encoding="utf-8") as fh:
        reader = csv.reader(fh, delimiter="\t")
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
                audio_url=f"{TATOEBA_AUDIO_BASE_URL}{canon_lang}/{audio_id or sid}.mp3",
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
