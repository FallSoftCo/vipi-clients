"""Strict commercial-safe license verifier & THIRD_PARTY_AUDIO_NOTICES generator.

Hard allowlist ONLY (exact integer IDs from native_pronunciation_flagship_blueprint.md):
    0 = CC0-1.0
    1 = PD (Public Domain)
    2 = CC-BY-2.0-FR
    3 = CC-BY-3.0
    4 = CC-BY-4.0
    5 = CC-BY-SA-3.0
    6 = CC-BY-SA-4.0

Any NC, ND, ARR, commercial-use prohibition, GFDL-only, GPL, LGPL, AGPL,
jurisdiction-limited PD-US, proprietary, restricted, or blank/unknown license is
HARD-REJECTED and recorded in the audit ledger.
"""

from __future__ import annotations

import json
import re
from dataclasses import dataclass
from datetime import datetime, timezone
from pathlib import Path

from ops.pronunciation_ingest.audio_notices import (
    ALLOWED_LICENSES,
    AUDIO_MODIFICATION_NOTICE,
    CC_BY_SA_SHARE_ALIKE_NOTICE,
    CC_BY_WARRANTY_DISCLAIMER,
    COLLECTION_FORMAT_CONVERSION_NOTE,
    COMMONS_LANDING_URL,
    EXTRACTED_AUDIO_MODIFICATION_NOTICE,
    MAX_ALLOWED_LICENSE_ID,
    LicenseId,
    LicensePolicyError,
    LicenseSpec,
    build_collection_policy,
    build_third_party_audio_notices,
    write_third_party_audio_notices,
)
from ops.pronunciation_ingest.models import AudioCandidate, AuditRecord

__all__ = [
    "ALLOWED_LICENSES",
    "AUDIO_MODIFICATION_NOTICE",
    "CC_BY_SA_SHARE_ALIKE_NOTICE",
    "CC_BY_WARRANTY_DISCLAIMER",
    "COLLECTION_FORMAT_CONVERSION_NOTE",
    "COMMONS_LANDING_URL",
    "EXTRACTED_AUDIO_MODIFICATION_NOTICE",
    "MAX_ALLOWED_LICENSE_ID",
    "LicenseDecision",
    "LicenseId",
    "LicensePolicyError",
    "LicenseSpec",
    "LicenseVerifier",
    "build_collection_policy",
    "build_third_party_audio_notices",
    "classify_license",
    "validate_collection_metadata",
    "write_third_party_audio_notices",
]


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
            r"(?:^|[\s\-_/,;(])(?:nc|non[\s\-]?commercial|no[\s\-]+commercial|"
            r"commercial\s+use\s+prohibited)(?:$|[\s\-_/,;)])",
            re.I,
        ),
    ),
    (
        "no_derivatives",
        re.compile(
            r"(?:^|[\s\-_/,;(])(?:nd|no[\s\-]?deriv(?:ative)?s?)(?:$|[\s\-_/,;)])",
            re.I,
        ),
    ),
    (
        "gpl_copyleft",
        re.compile(
            r"(?:^|[\s\-_/,;(])(?:a?l?gpl)(?:v?\d|\b)|"
            r"\bgnu\s+(?:lesser\s+|affero\s+)?general\s+public\b",
            re.I,
        ),
    ),
    (
        "gfdl_only",
        re.compile(r"\bgfdl\b|gnu\s+free\s+documentation", re.I),
    ),
    (
        "proprietary_or_restricted",
        re.compile(
            r"(?:^|[\s\-_/,;(])(?:arr)(?:$|[\s\-_/,;)])|"
            r"\b(?:proprietary|all\s+rights\s+reserved|copyrighted|fair\s+use|"
            r"restricted|personal\s+use|educational\s+only|forvo|speechling|"
            r"ankiweb|unknown|none)\b",
            re.I,
        ),
    ),
)

# Strict allowlist matchers checked in deterministic specificity order.
# Jurisdiction-limited tags such as `PD-US` are intentionally excluded.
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
            r"^(?:pd(?:[\s\-](?:self|ineligible|author|user))?|"
            r"pdm(?:[\s\-]?1\.0)?|"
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

_GFDL_STANDALONE_RE = re.compile(
    r"^(?:gfdl(?:[\s\-]?\d+(?:\.\d+)?)?|"
    r"gnu\s+free\s+documentation(?:\s+license)?(?:[\s\-]?\d+(?:\.\d+)?)?)$",
    re.I,
)
# Disjunctive dual-license separators ONLY (`;` is NOT disjunctive and may append restrictions).
_MULTI_SPLIT_RE = re.compile(r"\s*(?:/|\||\bor\b)\s*", re.I)
_URL_SCHEME_RE = re.compile(r"^https://[^\s]+$", re.I)


def _match_allowlisted_segment(segment: str) -> LicenseId | None:
    for lic_id, pattern in _ALLOW_PATTERNS:
        if pattern.match(segment):
            return lic_id
    return None


def classify_license(raw_license: str | None) -> LicenseDecision:
    """Strictly verify `raw_license` against Vipi's commercial-safe allowlist."""
    if raw_license is None:
        return LicenseDecision(False, None, None, "blank_or_missing_license")

    cleaned = " ".join(raw_license.strip().split())
    if not cleaned:
        return LicenseDecision(False, None, None, "blank_or_missing_license")

    # 1. Hard-reject any explicitly forbidden marker anywhere in the string
    #    (deferring GFDL-only until after verifying valid Wikimedia dual-license disjunctions).
    for reason, pattern in _FORBIDDEN_PATTERNS:
        if reason == "gfdl_only":
            continue
        if pattern.search(cleaned):
            return LicenseDecision(False, None, None, f"rejected_{reason}:{cleaned}")

    # 2. Direct single-license match.
    direct = _match_allowlisted_segment(cleaned)
    if direct is not None:
        spec = ALLOWED_LICENSES[direct]
        return LicenseDecision(True, direct, spec.spdx_id, "allowlisted")

    # 3. Handle disjunctive dual-license strings (e.g. "CC BY-SA 3.0 / GFDL" or
    #    "CC0-1.0 / CC-BY-4.0"), strictly verifying EVERY segment so no forbidden or
    #    unrecognized restriction segment can piggyback on an allowlisted segment.
    if ";" not in cleaned:
        parts = [p.strip() for p in _MULTI_SPLIT_RE.split(cleaned) if p.strip()]
        if len(parts) > 1:
            matched: list[LicenseId] = []
            all_segments_valid = True
            for part in parts:
                part_lic = _match_allowlisted_segment(part)
                if part_lic is not None:
                    matched.append(part_lic)
                elif _GFDL_STANDALONE_RE.match(part):
                    # Valid Wikimedia dual-license alternative ONLY when paired with an allowlisted license.
                    continue
                else:
                    all_segments_valid = False
                    break
            if all_segments_valid and matched:
                # Prefer most permissive (lowest LicenseId: CC0 < PD < CC-BY < CC-BY-SA).
                best = min(matched, key=int)
                spec = ALLOWED_LICENSES[best]
                return LicenseDecision(
                    True, best, spec.spdx_id, "allowlisted_dual_license_choice"
                )

    for reason, pattern in _FORBIDDEN_PATTERNS:
        if pattern.search(cleaned):
            return LicenseDecision(False, None, None, f"rejected_{reason}:{cleaned}")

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
