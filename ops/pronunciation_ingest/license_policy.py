"""Strict commercial-safe license verifier & THIRD_PARTY_AUDIO_NOTICES generator.

Hard allowlist ONLY (exact integer IDs from native_pronunciation_flagship_blueprint.md):
    0 = CC0-1.0
    1 = PD (Public Domain)
    2 = CC-BY-2.0-FR
    3 = CC-BY-3.0
    4 = CC-BY-4.0
    5 = CC-BY-SA-3.0
    6 = CC-BY-SA-4.0

Any NC, ND, GFDL-only, GPL, LGPL, AGPL, proprietary, restricted, or blank/unknown
license is HARD-REJECTED and recorded in the audit ledger.
"""

from __future__ import annotations

import json
import re
from dataclasses import dataclass
from datetime import datetime, timezone
from enum import IntEnum
from pathlib import Path

from ops.pronunciation_ingest.models import (
    AudioCandidate,
    AuditRecord,
    ClipFlags,
    ConditionedClip,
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


@dataclass(frozen=True, slots=True)
class LicenseDecision:
    """Result of verifying a raw license string and attribution fields."""

    allowed: bool
    license_id: LicenseId | None
    spdx_id: str | None
    reason: str


# Explicit denylist patterns checked BEFORE any allowlist matching.
_FORBIDDEN_PATTERNS: tuple[tuple[str, re.Pattern[str]], ...] = (
    (
        "non_commercial",
        re.compile(
            r"(?:^|[\s\-_/,(])(?:nc|non[\s\-]?commercial)(?:$|[\s\-_/,)])", re.I
        ),
    ),
    (
        "no_derivatives",
        re.compile(
            r"(?:^|[\s\-_/,(])(?:nd|no[\s\-]?deriv(?:ative)?s?)(?:$|[\s\-_/,)])", re.I
        ),
    ),
    ("gpl_copyleft", re.compile(r"(?:^|[\s\-_/,(])(?:a?l?gpl)(?:v?\d|\b)", re.I)),
    (
        "proprietary_or_restricted",
        re.compile(
            r"\b(?:proprietary|all\s+rights\s+reserved|copyrighted|fair\s+use|restricted|"
            r"personal\s+use|educational\s+only|forvo|speechling|ankiweb|unknown|none)\b",
            re.I,
        ),
    ),
)

# Strict allowlist matchers checked in deterministic specificity order.
_ALLOW_PATTERNS: tuple[tuple[LicenseId, re.Pattern[str]], ...] = (
    (
        LicenseId.CC0_1_0,
        re.compile(
            r"^(?:cc[\s\-]?0(?:[\s\-]?1\.0)?|cc[\s\-]?zero|creative\s+commons\s+zero"
            r"(?:\s+1\.0)?(?:\s+universal)?|public\s+domain\s+dedication)$",
            re.I,
        ),
    ),
    (
        LicenseId.PD,
        re.compile(
            r"^(?:pd(?:[\s\-](?:self|ineligible|us|old|author|user|link|textlogo|gov))?|"
            r"public\s+domain(?:\s+mark)?(?:\s+1\.0)?|unlicense)$",
            re.I,
        ),
    ),
    (
        LicenseId.CC_BY_2_0_FR,
        re.compile(
            r"^(?:cc[\s\-]?by[\s\-]?2\.0[\s\-]?(?:fr|france)|"
            r"creative\s+commons\s+attribution\s+2\.0\s+france)$",
            re.I,
        ),
    ),
    (
        LicenseId.CC_BY_4_0,
        re.compile(
            r"^(?:cc[\s\-]?by[\s\-]?4\.0(?:[\s\-]?(?:intl|international))?|"
            r"creative\s+commons\s+attribution\s+4\.0(?:\s+international)?)$",
            re.I,
        ),
    ),
    (
        LicenseId.CC_BY_3_0,
        re.compile(
            r"^(?:cc[\s\-]?by[\s\-]?3\.0(?:[\s\-]?(?:unported|us|de|fr|es))?|"
            r"creative\s+commons\s+attribution\s+3\.0(?:\s+unported)?)$",
            re.I,
        ),
    ),
    (
        LicenseId.CC_BY_SA_4_0,
        re.compile(
            r"^(?:cc[\s\-]?by[\s\-]?sa[\s\-]?4\.0(?:[\s\-]?(?:intl|international))?|"
            r"creative\s+commons\s+attribution[\s\-]share[\s\-]?alike\s+4\.0"
            r"(?:\s+international)?)$",
            re.I,
        ),
    ),
    (
        LicenseId.CC_BY_SA_3_0,
        re.compile(
            r"^(?:cc[\s\-]?by[\s\-]?sa[\s\-]?3\.0"
            r"(?:(?:,\s*2\.5(?:,\s*2\.0)?(?:,\s*1\.0)?)?|[\s\-]?(?:unported|migrated|us|de|fr|es))?|"
            r"creative\s+commons\s+attribution[\s\-]share[\s\-]?alike\s+3\.0"
            r"(?:\s+unported)?)$",
            re.I,
        ),
    ),
)

_GFDL_ONLY_RE = re.compile(r"\bgfdl\b|gnu\s+free\s+documentation", re.I)
_MULTI_SPLIT_RE = re.compile(r"\s*(?:/|\||;|\bor\b)\s*", re.I)
_URL_SCHEME_RE = re.compile(r"^https?://[^\s]+$", re.I)


def classify_license(raw_license: str | None) -> LicenseDecision:
    """Strictly verify `raw_license` against Vipi's commercial-safe allowlist."""
    if raw_license is None:
        return LicenseDecision(False, None, None, "blank_or_missing_license")

    cleaned = " ".join(raw_license.strip().split())
    if not cleaned:
        return LicenseDecision(False, None, None, "blank_or_missing_license")

    # 1. Hard-reject any explicitly forbidden marker anywhere in the string.
    for reason, pattern in _FORBIDDEN_PATTERNS:
        if pattern.search(cleaned):
            return LicenseDecision(False, None, None, f"rejected_{reason}:{cleaned}")

    # 2. Direct single-license match.
    for lic_id, pattern in _ALLOW_PATTERNS:
        if pattern.match(cleaned):
            spec = ALLOWED_LICENSES[lic_id]
            return LicenseDecision(True, lic_id, spec.spdx_id, "allowlisted")

    # 3. Handle Wikimedia dual-license strings (e.g. "CC BY-SA 3.0 / GFDL"),
    #    where recipient may elect the allowlisted CC license; reject GFDL-only!
    parts = [p.strip() for p in _MULTI_SPLIT_RE.split(cleaned) if p.strip()]
    if len(parts) > 1:
        matched: list[LicenseId] = []
        for part in parts:
            for lic_id, pattern in _ALLOW_PATTERNS:
                if pattern.match(part):
                    matched.append(lic_id)
                    break
        if matched:
            # Prefer most permissive (lowest LicenseId: CC0 < PD < CC-BY < CC-BY-SA).
            best = min(matched, key=int)
            spec = ALLOWED_LICENSES[best]
            return LicenseDecision(
                True, best, spec.spdx_id, "allowlisted_dual_license_choice"
            )

    if _GFDL_ONLY_RE.search(cleaned):
        return LicenseDecision(False, None, None, f"rejected_gfdl_only:{cleaned}")

    return LicenseDecision(
        False, None, None, f"rejected_unrecognized_license:{cleaned}"
    )


def validate_collection_metadata(
    *,
    speaker_name: str,
    source_id: str,
    license_id: int,
    source_url: str,
) -> tuple[bool, str]:
    """Enforce required audio-only Collection attribution metadata per clip."""
    if not speaker_name or not speaker_name.strip():
        return False, "missing_speaker_name"
    if not source_id or not source_id.strip():
        return False, "missing_source_id"
    if license_id < 0 or license_id > MAX_ALLOWED_LICENSE_ID:
        return False, f"illegal_license_id:{license_id}"
    if not source_url or not _URL_SCHEME_RE.match(source_url.strip()):
        return False, f"invalid_source_url:{source_url!r}"
    return True, "ok"


class LicenseVerifier:
    """Stateful verifier maintaining an immutable audit log for an ingest run."""

    def __init__(self) -> None:
        self._records: list[AuditRecord] = []

    @property
    def records(self) -> list[AuditRecord]:
        return list(self._records)

    @property
    def accepted_count(self) -> int:
        return sum(1 for r in self._records if r.status == "accepted")

    @property
    def rejected_count(self) -> int:
        return sum(1 for r in self._records if r.status == "rejected")

    def verify_candidate(self, candidate: AudioCandidate) -> LicenseDecision:
        """Verify license AND required attribution metadata, recording an audit entry."""
        decision = classify_license(candidate.raw_license)
        if not decision.allowed or decision.license_id is None:
            self._records.append(
                AuditRecord(
                    status="rejected",
                    source_id=candidate.source_id,
                    lang=candidate.lang,
                    term=candidate.display_text,
                    speaker_name=candidate.speaker_name,
                    raw_license=candidate.raw_license,
                    normalized_license=None,
                    license_id=None,
                    source_url=candidate.source_url,
                    reason=decision.reason,
                )
            )
            return decision

        meta_ok, meta_reason = validate_collection_metadata(
            speaker_name=candidate.speaker_name,
            source_id=candidate.source_id,
            license_id=int(decision.license_id),
            source_url=candidate.source_url,
        )
        if not meta_ok:
            self._records.append(
                AuditRecord(
                    status="rejected",
                    source_id=candidate.source_id,
                    lang=candidate.lang,
                    term=candidate.display_text,
                    speaker_name=candidate.speaker_name,
                    raw_license=candidate.raw_license,
                    normalized_license=decision.spdx_id,
                    license_id=int(decision.license_id),
                    source_url=candidate.source_url,
                    reason=f"metadata_{meta_reason}",
                )
            )
            return LicenseDecision(False, None, None, f"metadata_{meta_reason}")

        self._records.append(
            AuditRecord(
                status="accepted",
                source_id=candidate.source_id,
                lang=candidate.lang,
                term=candidate.display_text,
                speaker_name=candidate.speaker_name,
                raw_license=candidate.raw_license,
                normalized_license=decision.spdx_id,
                license_id=int(decision.license_id),
                source_url=candidate.source_url,
                reason=decision.reason,
            )
        )
        return decision

    def filter_candidates(
        self, candidates: list[AudioCandidate]
    ) -> list[tuple[AudioCandidate, LicenseId]]:
        """Filter a list of candidates, returning only verified commercial-safe items."""
        accepted: list[tuple[AudioCandidate, LicenseId]] = []
        for candidate in candidates:
            decision = self.verify_candidate(candidate)
            if decision.allowed and decision.license_id is not None:
                accepted.append((candidate, decision.license_id))
        return accepted

    def summary(self) -> dict[str, object]:
        """Return machine-readable audit statistics grouped by license & rejection reason."""
        by_license: dict[str, int] = {}
        by_rejection: dict[str, int] = {}
        for rec in self._records:
            if rec.status == "accepted" and rec.normalized_license:
                by_license[rec.normalized_license] = (
                    by_license.get(rec.normalized_license, 0) + 1
                )
            else:
                key = rec.reason.split(":", 1)[0]
                by_rejection[key] = by_rejection.get(key, 0) + 1
        return {
            "total_evaluated": len(self._records),
            "accepted": self.accepted_count,
            "rejected": self.rejected_count,
            "accepted_by_license": dict(sorted(by_license.items())),
            "rejected_by_reason": dict(sorted(by_rejection.items())),
        }

    def write_audit_log(self, output_path: Path) -> None:
        """Write full JSON audit log (accepted + rejected rows) for legal traceability."""
        output_path.parent.mkdir(parents=True, exist_ok=True)
        payload = {
            "generated_at": datetime.now(timezone.utc).isoformat(),
            "summary": self.summary(),
            "records": [
                {
                    "status": r.status,
                    "source_id": r.source_id,
                    "lang": r.lang,
                    "term": r.term,
                    "speaker_name": r.speaker_name,
                    "raw_license": r.raw_license,
                    "normalized_license": r.normalized_license,
                    "license_id": r.license_id,
                    "source_url": r.source_url,
                    "reason": r.reason,
                }
                for r in self._records
            ],
        }
        output_path.write_text(
            json.dumps(payload, ensure_ascii=False, indent=2) + "\n",
            encoding="utf-8",
        )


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
                "base_url": clip.base_url,
                "clip_count": 0,
            }
        speaker_map[spk_key]["clip_count"] = int(speaker_map[spk_key]["clip_count"]) + 1

        is_aligned = (
            ClipFlags.CV_EXTRACTED in clip.clip_flags
            or clip.source_id == "cv_extracted"
        )
        mod_note = (
            "Single-word span extracted via forced alignment; format-converted to Ogg Opus (-16 LUFS)."
            if is_aligned
            else "Format-converted to Ogg Opus (-16 LUFS); audio content unmodified."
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
        "collection_policy": {
            "audio_only_collection": True,
            "no_video_sync": True,
            "no_drm": True,
            "format_conversion_note": (
                "Standalone Ogg Opus clips normalized to -16.0 LUFS for uniform playback; "
                "no expressive modifications or adaptations."
            ),
        },
        "total_clips": len(clips),
        "license_summary": [
            {
                "spdx_id": ALLOWED_LICENSES[lic_id].spdx_id,
                "license_id": int(lic_id),
                "display_name": ALLOWED_LICENSES[lic_id].display_name,
                "legal_url": ALLOWED_LICENSES[lic_id].legal_url,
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
