"""GPU forced-alignment single-word connector (`cv_extracted`).

Reads pre-extracted single-word aligned audio clips produced by the RTX 3090
`faster-whisper` forced-alignment pipeline from `<cv_extracted_dir>/<lang>/manifest.jsonl`.
Enforces strict commercial-safe license gating (`classify_license(raw_license).allowed`),
validates local audio file presence and non-emptiness, prevents path traversal on
relative audio paths, and emits `AudioCandidate(..., is_cv_extracted=True,
is_studio=False, is_phrase=False)` so isolated human studio/Lingua Libre clips
always win when present and `cv_extracted` fills genuine missing words.
"""

from __future__ import annotations

import json
import re
from pathlib import Path

from ops.pronunciation_ingest.license_policy import LicenseId, classify_license
from ops.pronunciation_ingest.models import AudioCandidate
from ops.pronunciation_ingest.normalizer import (
    canonical_lang_code,
    normalize_region_tag,
    normalize_term,
)

CV_EXTRACTED_SOURCE_ID = "cv_extracted"
CV_DEFAULT_BASE_URL = "https://commonvoice.mozilla.org/"
CV_DEFAULT_SOURCE_URL = "https://commonvoice.mozilla.org/datasets"
FLEURS_DEFAULT_BASE_URL = "https://huggingface.co/datasets/google/fleurs"
_URL_RE = re.compile(r"^https?://[^\s]+$", re.IGNORECASE)


def _resolve_manifest_and_root(
    cv_extracted_dir: Path, canon_lang: str
) -> tuple[Path | None, Path]:
    if cv_extracted_dir.is_file():
        return cv_extracted_dir, cv_extracted_dir.parent
    lang_dir = cv_extracted_dir / canon_lang
    manifest = lang_dir / "manifest.jsonl"
    if manifest.is_file():
        return manifest, lang_dir
    return None, lang_dir


def _resolve_safe_audio_path(raw_path: str, base_dir: Path) -> Path | None:
    cleaned = raw_path.strip()
    if not cleaned:
        return None
    cand_path = Path(cleaned)
    if cand_path.is_absolute():
        resolved = cand_path
    else:
        if ".." in cand_path.parts:
            return None
        base_resolved = base_dir.resolve()
        resolved = (base_resolved / cand_path).resolve()
        try:
            resolved.relative_to(base_resolved)
        except ValueError:
            return None
    if not resolved.is_file() or resolved.stat().st_size <= 0:
        return None
    return resolved


def _optional_float(val: object) -> float | None:
    if val is None or isinstance(val, bool):
        return None
    try:
        return float(val)  # type: ignore[arg-type]
    except (TypeError, ValueError):
        return None


def _optional_int(val: object) -> int | None:
    fval = _optional_float(val)
    return int(round(fval)) if fval is not None else None


def load_cv_extracted_candidates(
    lang: str,
    cv_extracted_dir: Path,
    *,
    min_confidence: float = 0.0,
) -> list[AudioCandidate]:
    """Load license-verified single-word forced-alignment clips from `manifest.jsonl`."""
    canon_lang = canonical_lang_code(lang)
    manifest_path, base_dir = _resolve_manifest_and_root(cv_extracted_dir, canon_lang)
    if manifest_path is None or not manifest_path.is_file():
        return []

    candidates: list[AudioCandidate] = []
    seen_slugs: set[str] = set()

    with manifest_path.open("r", encoding="utf-8", errors="replace") as fh:
        for line_idx, raw_line in enumerate(fh):
            line = raw_line.strip()
            if not line:
                continue
            try:
                row = json.loads(line)
            except json.JSONDecodeError:
                continue
            if not isinstance(row, dict):
                continue

            row_lang_raw = str(row.get("lang") or "").strip()
            if row_lang_raw:
                try:
                    if canonical_lang_code(row_lang_raw) != canon_lang:
                        continue
                except ValueError:
                    continue

            raw_license = str(row.get("raw_license") or "").strip()
            decision = classify_license(raw_license)
            if not decision.allowed or decision.license_id is None:
                continue

            audio_path = _resolve_safe_audio_path(
                str(row.get("local_audio_path") or ""), base_dir
            )
            if audio_path is None:
                continue

            display_raw = str(row.get("display_text") or "").strip()
            key_raw = str(row.get("canonical_key") or "").strip()
            display_text = " ".join((display_raw or key_raw).split())
            canon_key = normalize_term(key_raw or display_text, canon_lang)
            if not canon_key or len(canon_key.split()) != 1:
                continue

            confidence = _optional_float(row.get("confidence"))
            if confidence is not None and confidence < min_confidence:
                continue

            snr_db = _optional_float(row.get("snr_db"))
            duration_ms = _optional_int(row.get("duration_ms"))
            if duration_ms is not None and duration_ms <= 0:
                duration_ms = None

            raw_source_url = str(row.get("source_url") or "").strip()
            raw_base_url = str(row.get("base_url") or "").strip()
            raw_speaker = " ".join(str(row.get("speaker_name") or "").strip().split())
            meta_hint = f"{raw_base_url} {raw_source_url} {raw_speaker}".lower()
            is_fleurs = (
                "fleurs" in meta_hint or decision.license_id == LicenseId.CC_BY_4_0
            )
            default_base = FLEURS_DEFAULT_BASE_URL if is_fleurs else CV_DEFAULT_BASE_URL
            default_src = (
                FLEURS_DEFAULT_BASE_URL if is_fleurs else CV_DEFAULT_SOURCE_URL
            )
            default_speaker = (
                "Google FLEURS (CC-BY-4.0)"
                if is_fleurs
                else "Mozilla Common Voice 22.0 (CC0-1.0)"
            )

            base_url = raw_base_url if _URL_RE.match(raw_base_url) else default_base
            source_url = (
                raw_source_url if _URL_RE.match(raw_source_url) else default_src
            )
            speaker_name = raw_speaker or default_speaker

            slug = str(row.get("slug") or "").strip() or (
                f"cv_extracted/{canon_lang}/{line_idx}_{audio_path.name}"
            )
            if slug in seen_slugs:
                continue
            seen_slugs.add(slug)

            raw_quality = _optional_float(row.get("quality_score"))
            quality = (
                max(0.10, min(0.95, raw_quality)) if raw_quality is not None else 0.78
            )
            region_tag = normalize_region_tag(
                str(row.get("region_tag") or "").strip() or None, canon_lang
            )

            extra: dict[str, str] = {}
            if confidence is not None:
                extra["confidence"] = f"{confidence:.4f}"
            manifest_src = str(row.get("source_id") or "").strip()
            if manifest_src and manifest_src != CV_EXTRACTED_SOURCE_ID:
                extra["manifest_source_id"] = manifest_src

            candidates.append(
                AudioCandidate(
                    lang=canon_lang,
                    display_text=display_text,
                    canonical_key=canon_key,
                    speaker_name=speaker_name,
                    source_id=CV_EXTRACTED_SOURCE_ID,
                    raw_license=raw_license,
                    source_url=source_url,
                    base_url=base_url,
                    slug=slug,
                    local_audio_path=audio_path,
                    region_tag=region_tag,
                    is_phrase=False,
                    is_studio=False,
                    is_cv_extracted=True,
                    duration_hint_ms=duration_ms,
                    snr_db_hint=snr_db,
                    quality_score=quality,
                    extra=extra,
                )
            )
    return candidates
