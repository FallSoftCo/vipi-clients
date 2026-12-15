"""Tests for strict commercial-safe license gating and attribution ledgers."""

from __future__ import annotations

import json
from pathlib import Path

import pytest

from ops.pronunciation_ingest.license_policy import (
    ALLOWED_LICENSES,
    LicenseId,
    LicensePolicyError,
    LicenseVerifier,
    build_third_party_audio_notices,
    classify_license,
    write_third_party_audio_notices,
)
from ops.pronunciation_ingest.models import AudioCandidate, ConditionedClip


def _cand(
    raw_license: str,
    *,
    speaker: str = "Marreromarco",
    url: str = "https://commons.wikimedia.org/wiki/File:Test.wav",
) -> AudioCandidate:
    return AudioCandidate(
        lang="es",
        display_text="hola",
        canonical_key="hola",
        speaker_name=speaker,
        source_id="lingualibre",
        raw_license=raw_license,
        source_url=url,
        slug="Test.wav",
        base_url="https://commons.wikimedia.org/wiki/File:",
    )


@pytest.mark.parametrize(
    ("raw", "expected_id", "expected_spdx"),
    [
        ("CC0", LicenseId.CC0_1_0, "CC0-1.0"),
        ("CC0-1.0", LicenseId.CC0_1_0, "CC0-1.0"),
        ("CC0 1.0", LicenseId.CC0_1_0, "CC0-1.0"),
        ("cc-zero", LicenseId.CC0_1_0, "CC0-1.0"),
        ("PD", LicenseId.PD, "PD"),
        ("Public domain", LicenseId.PD, "PD"),
        ("PD-self", LicenseId.PD, "PD"),
        ("CC-BY-2.0-FR", LicenseId.CC_BY_2_0_FR, "CC-BY-2.0-FR"),
        ("CC BY 2.0 fr", LicenseId.CC_BY_2_0_FR, "CC-BY-2.0-FR"),
        (
            "Creative Commons Attribution 2.0 France",
            LicenseId.CC_BY_2_0_FR,
            "CC-BY-2.0-FR",
        ),
        ("CC BY 3.0", LicenseId.CC_BY_3_0, "CC-BY-3.0"),
        ("CC-BY-3.0", LicenseId.CC_BY_3_0, "CC-BY-3.0"),
        ("CC BY 4.0", LicenseId.CC_BY_4_0, "CC-BY-4.0"),
        ("CC-BY-4.0", LicenseId.CC_BY_4_0, "CC-BY-4.0"),
        ("CC BY-SA 3.0", LicenseId.CC_BY_SA_3_0, "CC-BY-SA-3.0"),
        ("CC BY-SA 3.0, 2.5, 2.0, 1.0", LicenseId.CC_BY_SA_3_0, "CC-BY-SA-3.0"),
        ("CC BY-SA 4.0", LicenseId.CC_BY_SA_4_0, "CC-BY-SA-4.0"),
        ("CC-BY-SA-4.0", LicenseId.CC_BY_SA_4_0, "CC-BY-SA-4.0"),
        # Commons dual-license where CC BY-SA 3.0 can be elected:
        ("CC BY-SA 3.0 / GFDL", LicenseId.CC_BY_SA_3_0, "CC-BY-SA-3.0"),
        ("GFDL / CC BY-SA 4.0", LicenseId.CC_BY_SA_4_0, "CC-BY-SA-4.0"),
    ],
)
def test_allowlisted_licenses_map_to_exact_blueprint_enum_ids(
    raw: str, expected_id: LicenseId, expected_spdx: str
) -> None:
    decision = classify_license(raw)
    assert decision.allowed is True
    assert decision.license_id == expected_id
    assert decision.spdx_id == expected_spdx
    assert ALLOWED_LICENSES[expected_id].spdx_id == expected_spdx


def test_exact_enum_integer_values() -> None:
    assert int(LicenseId.CC0_1_0) == 0
    assert int(LicenseId.PD) == 1
    assert int(LicenseId.CC_BY_2_0_FR) == 2
    assert int(LicenseId.CC_BY_3_0) == 3
    assert int(LicenseId.CC_BY_4_0) == 4
    assert int(LicenseId.CC_BY_SA_3_0) == 5
    assert int(LicenseId.CC_BY_SA_4_0) == 6
    assert len(ALLOWED_LICENSES) == 7


@pytest.mark.parametrize(
    "forbidden",
    [
        "",
        "   ",
        "CC BY-NC 4.0",
        "CC-BY-NC-SA-3.0",
        "CC BY-NC-ND 4.0",
        "CC BY-ND 4.0",
        "Creative Commons Attribution-NonCommercial 4.0",
        "Creative Commons Attribution-NoDerivatives 4.0",
        "GFDL",
        "GFDL-1.2",
        "GNU Free Documentation License",
        "GPL",
        "GPL-3.0",
        "LGPL-2.1",
        "AGPL-3.0",
        "CC BY-SA 4.0 / GPL-3.0",
        "CC BY-NC 3.0 / GFDL",
        "Proprietary",
        "All rights reserved",
        "Forvo Personal API",
        "Speechling Educational",
        "AnkiWeb Shared Deck",
        "Fair use",
        "Unknown",
        "CC BY 2.0",  # Not CC-BY-2.0-FR!
        "CC BY-SA 2.0",
    ],
)
def test_forbidden_and_unknown_licenses_are_hard_rejected(forbidden: str) -> None:
    decision = classify_license(forbidden)
    assert decision.allowed is False
    assert decision.license_id is None


def test_license_verifier_audit_log_and_metadata_enforcement(tmp_path: Path) -> None:
    verifier = LicenseVerifier()
    batch = [
        _cand("CC BY-SA 4.0"),
        _cand("CC0-1.0"),
        _cand("CC BY-NC 4.0"),
        _cand("GFDL"),
        _cand("GPL-3.0"),
        _cand(""),
        _cand("CC BY 4.0", speaker=""),  # Missing speaker -> rejected
        _cand("CC BY 4.0", url="ftp://invalid.example/x"),  # Invalid URL -> rejected
    ]

    accepted = verifier.filter_candidates(batch)
    assert len(accepted) == 2
    assert verifier.accepted_count == 2
    assert verifier.rejected_count == 6

    summary = verifier.summary()
    assert summary["total_evaluated"] == 8
    assert summary["accepted"] == 2
    assert summary["rejected"] == 6
    assert summary["accepted_by_license"] == {"CC-BY-SA-4.0": 1, "CC0-1.0": 1}

    audit_file = tmp_path / "audit.json"
    verifier.write_audit_log(audit_file)
    parsed = json.loads(audit_file.read_text(encoding="utf-8"))
    assert len(parsed["records"]) == 8
    rejected_reasons = [
        r["reason"] for r in parsed["records"] if r["status"] == "rejected"
    ]
    assert any("non_commercial" in r for r in rejected_reasons)
    assert any("gfdl_only" in r for r in rejected_reasons)
    assert any("gpl_copyleft" in r for r in rejected_reasons)
    assert any("blank_or_missing" in r for r in rejected_reasons)
    assert any("missing_speaker_name" in r for r in rejected_reasons)


def test_third_party_audio_notices_ledger_and_illegal_id_rejection(
    tmp_path: Path,
) -> None:
    clip = ConditionedClip(
        lang="es",
        canonical_key="hola",
        display_text="hola",
        speaker_name="Marreromarco",
        source_id="lingualibre",
        license_id=int(LicenseId.CC_BY_SA_4_0),
        source_url="https://commons.wikimedia.org/wiki/File:LL-Q1321_(spa)-Marreromarco-hola.wav",
        base_url="https://commons.wikimedia.org/wiki/File:",
        slug="LL-Q1321_(spa)-Marreromarco-hola.wav",
        region_tag="es-MX",
        opus_bytes=b"OggS" + b"\x00" * 100,
        duration_ms=700,
        speech_start_ms=20,
        speech_end_ms=660,
        lufs=-16.0,
        f0_median_hz=130.0,
        rms_dbfs=-18.0,
        snr_db=28.0,
    )

    notices_path = tmp_path / "THIRD_PARTY_AUDIO_NOTICES.json"
    ledger = write_third_party_audio_notices(
        notices_path, pack_id="es-core-v1", lang="es", clips=[clip]
    )
    assert notices_path.exists()
    assert ledger["collection_policy"]["audio_only_collection"] is True
    assert ledger["collection_policy"]["no_video_sync"] is True
    assert ledger["collection_policy"]["no_drm"] is True
    assert ledger["total_clips"] == 1
    assert ledger["contributors"][0]["speaker_name"] == "Marreromarco"
    assert ledger["clips"][0]["license"] == "CC-BY-SA-4.0"

    # Illegal license_id > 6 must raise LicensePolicyError.
    bad_clip = ConditionedClip(
        lang="es",
        canonical_key="bad",
        display_text="bad",
        speaker_name="Bad",
        source_id="bad",
        license_id=99,
        source_url="https://example.com/bad",
        base_url="https://example.com/",
        slug="bad.wav",
        region_tag="es",
        opus_bytes=b"OggS" + b"\x00" * 100,
        duration_ms=500,
        speech_start_ms=20,
        speech_end_ms=460,
        lufs=-16.0,
        f0_median_hz=130.0,
        rms_dbfs=-18.0,
        snr_db=25.0,
    )
    with pytest.raises(LicensePolicyError):
        build_third_party_audio_notices(
            pack_id="es-core-v1", lang="es", clips=[bad_clip]
        )
