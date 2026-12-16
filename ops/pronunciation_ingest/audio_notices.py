"""Canonical commercial-safe license specs & `THIRD_PARTY_AUDIO_NOTICES.json` builder."""

from __future__ import annotations

import json
from dataclasses import dataclass
from datetime import datetime, timezone
from enum import IntEnum
from pathlib import Path

from ops.pronunciation_ingest.models import ClipFlags, ConditionedClip

COMMONS_LANDING_URL = "https://commons.wikimedia.org/"
_COMMONS_FILE_PREFIX = "https://commons.wikimedia.org/wiki/File:"

AUDIO_MODIFICATION_NOTICE = (
    "Resampled to 48 kHz mono, 90 Hz-11 kHz band-pass filtered, VAD-trimmed, "
    "clarity EQ and dynamic leveling applied, loudness-normalized to -16.0 LUFS "
    "with -1.5 dBTP true-peak limiting and edge fades, and transcoded to Ogg Opus; "
    "spoken words are unmodified."
)

EXTRACTED_AUDIO_MODIFICATION_NOTICE = (
    "Single-word span extracted via forced alignment from an open-licensed sentence; "
    "resampled to 48 kHz mono, 90 Hz-11 kHz band-pass filtered, VAD-trimmed, "
    "clarity EQ and dynamic leveling applied, loudness-normalized to -16.0 LUFS "
    "with -1.5 dBTP true-peak limiting and edge fades, and transcoded to Ogg Opus; "
    "spoken words are unmodified."
)

COLLECTION_FORMAT_CONVERSION_NOTE = (
    "Standalone Ogg Opus clips processed via 48 kHz mono resampling, 90 Hz-11 kHz "
    "band-pass filtering, VAD trimming, clarity EQ/dynamics, -16.0 LUFS loudness "
    "normalization, -1.5 dBTP limiting, edge fades, and Ogg Opus transcoding "
    "(plus forced-alignment single-word extraction from open-licensed sentences for "
    "cv_extracted clips); spoken words are unmodified."
)

CC_BY_WARRANTY_DISCLAIMER = (
    "Licensed Material is provided as-is without warranties of any kind (express, "
    "implied, statutory, or otherwise), including warranties of merchantability, "
    "fitness for a particular purpose, non-infringement, or accuracy, to the extent "
    "permitted by applicable law."
)

CC_BY_SA_SHARE_ALIKE_NOTICE = (
    "Any adaptations of CC-BY-SA audio (CC-BY-SA-3.0 and CC-BY-SA-4.0) are "
    "distributed under the same applicable CC-BY-SA license without effective "
    "technological measures (DRM)."
)


class LicenseId(IntEnum):
    """Canonical `.vpack` v1 8-bit license enum (`license_id > 6` is illegal)."""

    CC0_1_0 = 0
    PD = 1
    CC_BY_2_0_FR = 2
    CC_BY_3_0 = 3
    CC_BY_4_0 = 4
    CC_BY_SA_3_0 = 5
    CC_BY_SA_4_0 = 6


MAX_ALLOWED_LICENSE_ID = int(LicenseId.CC_BY_SA_4_0)


@dataclass(frozen=True, slots=True)
class LicenseSpec:
    """Canonical display metadata and legal URL for an allowlisted license."""

    license_id: LicenseId
    spdx_id: str
    display_name: str
    legal_url: str
    requires_attribution: bool
    share_alike: bool


ALLOWED_LICENSES: dict[LicenseId, LicenseSpec] = {
    LicenseId.CC0_1_0: LicenseSpec(
        license_id=LicenseId.CC0_1_0,
        spdx_id="CC0-1.0",
        display_name="CC0 1.0 Universal (Public Domain Dedication)",
        legal_url="https://creativecommons.org/publicdomain/zero/1.0/",
        requires_attribution=False,
        share_alike=False,
    ),
    LicenseId.PD: LicenseSpec(
        license_id=LicenseId.PD,
        spdx_id="PD",
        display_name="Public Domain",
        legal_url="https://creativecommons.org/publicdomain/mark/1.0/",
        requires_attribution=False,
        share_alike=False,
    ),
    LicenseId.CC_BY_2_0_FR: LicenseSpec(
        license_id=LicenseId.CC_BY_2_0_FR,
        spdx_id="CC-BY-2.0-FR",
        display_name="Creative Commons Attribution 2.0 France",
        legal_url="https://creativecommons.org/licenses/by/2.0/fr/",
        requires_attribution=True,
        share_alike=False,
    ),
    LicenseId.CC_BY_3_0: LicenseSpec(
        license_id=LicenseId.CC_BY_3_0,
        spdx_id="CC-BY-3.0",
        display_name="Creative Commons Attribution 3.0 Unported",
        legal_url="https://creativecommons.org/licenses/by/3.0/",
        requires_attribution=True,
        share_alike=False,
    ),
    LicenseId.CC_BY_4_0: LicenseSpec(
        license_id=LicenseId.CC_BY_4_0,
        spdx_id="CC-BY-4.0",
        display_name="Creative Commons Attribution 4.0 International",
        legal_url="https://creativecommons.org/licenses/by/4.0/",
        requires_attribution=True,
        share_alike=False,
    ),
    LicenseId.CC_BY_SA_3_0: LicenseSpec(
        license_id=LicenseId.CC_BY_SA_3_0,
        spdx_id="CC-BY-SA-3.0",
        display_name="Creative Commons Attribution-ShareAlike 3.0 Unported",
        legal_url="https://creativecommons.org/licenses/by-sa/3.0/",
        requires_attribution=True,
        share_alike=True,
    ),
    LicenseId.CC_BY_SA_4_0: LicenseSpec(
        license_id=LicenseId.CC_BY_SA_4_0,
        spdx_id="CC-BY-SA-4.0",
        display_name="Creative Commons Attribution-ShareAlike 4.0 International",
        legal_url="https://creativecommons.org/licenses/by-sa/4.0/",
        requires_attribution=True,
        share_alike=True,
    ),
}


class LicensePolicyError(ValueError):
    """Raised when an unapproved license or missing attribution is encountered."""


def build_collection_policy() -> dict[str, object]:
    """Return canonical CC-BY 4.0 / CC-BY-SA collection policy metadata."""
    return {
        "audio_only_collection": True,
        "no_video_sync": True,
        "no_drm": True,
        "format_conversion_note": COLLECTION_FORMAT_CONVERSION_NOTE,
        "warranty_disclaimer": CC_BY_WARRANTY_DISCLAIMER,
        "share_alike_notice": CC_BY_SA_SHARE_ALIKE_NOTICE,
    }


def _detect_extracted_corpus(clip: ConditionedClip) -> str | None:
    """Classify Common Voice 22.0 vs Google FLEURS attribution for bulk/aligned clips."""
    meta = f"{clip.base_url} {clip.source_url} {clip.speaker_name}".lower()
    if clip.source_id == "fleurs" or "fleurs" in meta:
        return "fleurs"
    if (
        clip.source_id == "common_voice"
        or "commonvoice" in meta
        or "common voice" in meta
    ):
        return "common_voice"
    if clip.source_id == "cv_extracted":
        if clip.license_id == int(LicenseId.CC_BY_4_0):
            return "fleurs"
        if clip.license_id == int(LicenseId.CC0_1_0):
            return "common_voice"
    return None


def _contributor_base_url(clip: ConditionedClip) -> str:
    trimmed = clip.base_url.strip()
    if clip.source_id == "commons_studio" and (
        not trimmed or trimmed.startswith(_COMMONS_FILE_PREFIX)
    ):
        return COMMONS_LANDING_URL
    return trimmed


def build_third_party_audio_notices(
    *,
    pack_id: str,
    lang: str,
    clips: list[ConditionedClip],
    frequency_sources: list[dict[str, str]] | None = None,
) -> dict[str, object]:
    """Generate a complete `THIRD_PARTY_AUDIO_NOTICES.json` ledger for a `.vpack`."""
    license_counts: dict[str, int] = {}
    corpus_counts: dict[str, int] = {}
    speaker_map: dict[tuple[str, str, int], dict[str, object]] = {}
    clip_entries: list[dict[str, object]] = []

    for clip in clips:
        if clip.license_id < 0 or clip.license_id > MAX_ALLOWED_LICENSE_ID:
            raise LicensePolicyError(
                f"Illegal license_id {clip.license_id} on clip {clip.slug!r}"
            )
        spec = ALLOWED_LICENSES[LicenseId(clip.license_id)]
        license_counts[spec.spdx_id] = license_counts.get(spec.spdx_id, 0) + 1
        corpus_key = _detect_extracted_corpus(clip)
        if corpus_key is not None:
            corpus_counts[corpus_key] = corpus_counts.get(corpus_key, 0) + 1

        spk_key = (clip.speaker_name, clip.source_id, clip.license_id)
        if spk_key not in speaker_map:
            speaker_map[spk_key] = {
                "speaker_name": clip.speaker_name,
                "source_id": clip.source_id,
                "license": spec.spdx_id,
                "license_id": int(spec.license_id),
                "license_url": spec.legal_url,
                "share_alike": spec.share_alike,
                "base_url": _contributor_base_url(clip),
                "clip_count": 0,
            }
        speaker_map[spk_key]["clip_count"] = int(speaker_map[spk_key]["clip_count"]) + 1

        is_aligned = (
            ClipFlags.CV_EXTRACTED in clip.clip_flags
            or clip.source_id == "cv_extracted"
        )
        mod_note = (
            EXTRACTED_AUDIO_MODIFICATION_NOTICE
            if is_aligned
            else AUDIO_MODIFICATION_NOTICE
        )
        clip_entries.append(
            {
                "term": clip.display_text,
                "canonical_key": clip.canonical_key,
                "region": clip.region_tag,
                "speaker_name": clip.speaker_name,
                "source_id": clip.source_id,
                "license": spec.spdx_id,
                "license_id": int(spec.license_id),
                "license_url": spec.legal_url,
                "share_alike": spec.share_alike,
                "source_url": clip.source_url,
                "slug": clip.slug,
                "modification_note": mod_note,
            }
        )

    corpus_attributions: list[dict[str, object]] = []
    if corpus_counts.get("common_voice"):
        corpus_attributions.append(
            {
                "corpus": "Mozilla Common Voice 22.0 (CC0-1.0)",
                "license": "CC0-1.0",
                "license_url": ALLOWED_LICENSES[LicenseId.CC0_1_0].legal_url,
                "url": "https://commonvoice.mozilla.org/",
                "clip_count": corpus_counts["common_voice"],
            }
        )
    if corpus_counts.get("fleurs"):
        corpus_attributions.append(
            {
                "corpus": "Google FLEURS (CC-BY-4.0)",
                "license": "CC-BY-4.0",
                "license_url": ALLOWED_LICENSES[LicenseId.CC_BY_4_0].legal_url,
                "url": "https://huggingface.co/datasets/google/fleurs",
                "clip_count": corpus_counts["fleurs"],
            }
        )

    contributors = sorted(
        speaker_map.values(),
        key=lambda item: (-int(item["clip_count"]), str(item["speaker_name"])),
    )

    return {
        "schema_version": 1,
        "pack_id": pack_id,
        "lang": lang,
        "generated_at": datetime.now(timezone.utc).isoformat(),
        "collection_policy": build_collection_policy(),
        "warranty_disclaimer": CC_BY_WARRANTY_DISCLAIMER,
        "share_alike_notice": CC_BY_SA_SHARE_ALIKE_NOTICE,
        "total_clips": len(clips),
        "license_summary": [
            {
                "spdx_id": ALLOWED_LICENSES[lic_id].spdx_id,
                "license_id": int(lic_id),
                "display_name": ALLOWED_LICENSES[lic_id].display_name,
                "legal_url": ALLOWED_LICENSES[lic_id].legal_url,
                "share_alike": ALLOWED_LICENSES[lic_id].share_alike,
                "clip_count": license_counts[ALLOWED_LICENSES[lic_id].spdx_id],
            }
            for lic_id in LicenseId
            if ALLOWED_LICENSES[lic_id].spdx_id in license_counts
        ],
        "corpus_attributions": corpus_attributions,
        "frequency_ranking_notices": frequency_sources
        or [
            {
                "name": "wordfreq / OpenSubtitles / SUBTLEX (build-time ranking only)",
                "license": "CC-BY-SA-4.0 / Apache-2.0",
                "url": "https://github.com/rspeer/wordfreq",
                "note": "Used offline during pack selection; raw frequency counts are not shipped.",
            }
        ],
        "contributors": contributors,
        "clips": clip_entries,
    }


def write_third_party_audio_notices(
    output_path: Path,
    *,
    pack_id: str,
    lang: str,
    clips: list[ConditionedClip],
    frequency_sources: list[dict[str, str]] | None = None,
) -> dict[str, object]:
    """Generate and persist `THIRD_PARTY_AUDIO_NOTICES.json`."""
    ledger = build_third_party_audio_notices(
        pack_id=pack_id,
        lang=lang,
        clips=clips,
        frequency_sources=frequency_sources,
    )
    output_path.parent.mkdir(parents=True, exist_ok=True)
    output_path.write_text(
        json.dumps(ledger, ensure_ascii=False, indent=2) + "\n",
        encoding="utf-8",
    )
    return ledger
