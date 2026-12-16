"""Comprehensive regression tests for verified P0/P1/P2 pronunciation_ingest audit fixes."""

from __future__ import annotations

import array
import hashlib
import json
import math
import struct
import subprocess
import wave
from pathlib import Path

import pytest

from ops.pronunciation_ingest.audio_dsp import analyze_wav_48k, condition_audio_file
from ops.pronunciation_ingest.audio_vad import compute_acoustic_studio_score
from ops.pronunciation_ingest.bloom import crc32c_update
from ops.pronunciation_ingest.bunny_upload import (
    BunnyVoicesConfig,
    _list_remote_dir_checksums,
    _plan_edge_purge,
    _purge_cdn_url,
    _purge_pull_zone_cache,
    upload_cdn_tree,
)
from ops.pronunciation_ingest.catalog_merge import merge_catalog
from ops.pronunciation_ingest.catalog_validation import (
    CatalogValidationError,
    validate_catalog_manifest_parity,
)
from ops.pronunciation_ingest.cli import run_build_pipeline
from ops.pronunciation_ingest.dsp_cache import (
    CONDITION_CACHE_VERSION,
    DSP_CONFIG_SIGNATURE,
    V3_BASELINE_DSP_CONFIG_SIGNATURE,
    build_dsp_config_signature,
    compute_audio_cache_key,
    sha256_path,
)
from ops.pronunciation_ingest.freq_ranker import SurfaceFrequencyRanker
from ops.pronunciation_ingest.license_policy import (
    COMMONS_LANDING_URL,
    LicenseId,
    build_third_party_audio_notices,
    classify_license,
    validate_collection_metadata,
)
from ops.pronunciation_ingest.models import (
    AudioCandidate,
    ClipFlags,
    ConditionedClip,
    PackFlags,
    TermEntry,
    TimbreClass,
)
from ops.pronunciation_ingest.selector import select_pack_terms
from ops.pronunciation_ingest.sources.commons_studio import (
    COMMONS_STUDIO_SOURCE_ID,
    load_commons_studio_candidates,
)
from ops.pronunciation_ingest.sources.commons_studio_stages import (
    _verified_row_from_candidate,
)
from ops.pronunciation_ingest.tests.test_acoustic_studio_score import (
    write_calibrated_wav,
)
from ops.pronunciation_ingest.vpack_reader import (
    VpackErrorCode,
    VpackFormatError,
    VpackVerifier,
)
from ops.pronunciation_ingest.vpack_writer import serialize_vpack

_VALID_OPUS = (
    b"OggS" + b"\x00" * 24 + b"OpusHead" + b"\x00" * 32 + b"OpusTags" + b"\x00" * 64
)


def _clip(
    term: str = "hola",
    *,
    speaker: str = "Marreromarco",
    source_id: str = "lingualibre",
    license_id: int = int(LicenseId.CC_BY_SA_4_0),
    source_url: str = "https://commons.wikimedia.org/wiki/File:LL-hola.wav",
    base_url: str = "https://commons.wikimedia.org/",
    slug: str = "LL-hola.wav",
    region: str = "es-MX",
    duration_ms: int = 600,
    speech_start_ms: int = 80,
    speech_end_ms: int = 480,
    f0_hz: float = 130.0,
    quality_score: float = 0.90,
    clip_flags: ClipFlags = ClipFlags.STUDIO,
) -> ConditionedClip:
    return ConditionedClip(
        lang="es",
        canonical_key=term,
        display_text=term,
        speaker_name=speaker,
        source_id=source_id,
        license_id=license_id,
        source_url=source_url,
        base_url=base_url,
        slug=slug,
        region_tag=region,
        opus_bytes=_VALID_OPUS,
        duration_ms=duration_ms,
        speech_start_ms=speech_start_ms,
        speech_end_ms=speech_end_ms,
        lufs=-16.0,
        f0_median_hz=f0_hz,
        rms_dbfs=-18.0,
        snr_db=28.0,
        clip_flags=clip_flags,
        quality_score=quality_score,
    )


def _re_crc(buf: bytearray) -> bytes:
    mv = memoryview(buf)
    crc = crc32c_update(0xFFFFFFFF, mv[:60])
    full_crc = crc32c_update(crc, mv[64:]) ^ 0xFFFFFFFF
    struct.pack_into("<I", buf, 60, full_crc)
    return bytes(buf)


def test_a1_p0_2_cc_by_4_0_and_cc_by_sa_notices_and_commons_studio_urls(
    tmp_path: Path,
) -> None:
    """Accurate modification notice, warranty disclaimer, share_alike, and commons_studio URLs."""
    sa_clip = _clip(
        "casa",
        speaker="Saviourofthe",
        source_id=COMMONS_STUDIO_SOURCE_ID,
        license_id=int(LicenseId.CC_BY_SA_4_0),
        source_url="https://commons.wikimedia.org/wiki/File:(spa)-Saviourofthe-casa.flac",
        base_url="https://commons.wikimedia.org/wiki/File:",
        slug="(spa)-Saviourofthe-casa.flac",
    )
    by_clip = _clip(
        "agua",
        speaker="Google FLEURS",
        source_id="cv_extracted",
        license_id=int(LicenseId.CC_BY_4_0),
        source_url="https://huggingface.co/datasets/google/fleurs",
        base_url="https://huggingface.co/datasets/google/fleurs",
        slug="fleurs_es_agua.opus",
        clip_flags=ClipFlags.CV_EXTRACTED,
    )
    ledger = build_third_party_audio_notices(
        pack_id="es-core-v1", lang="es", clips=[sa_clip, by_clip]
    )

    policy = ledger["collection_policy"]
    assert isinstance(policy, dict)
    fmt_note = str(policy["format_conversion_note"]).lower()
    assert "no expressive modifications" not in fmt_note
    assert "48 khz mono" in fmt_note
    assert "90 hz" in fmt_note and "11 khz" in fmt_note
    assert "vad" in fmt_note
    assert "-16.0 lufs" in fmt_note
    assert "-1.5 dbtp" in fmt_note
    assert "spoken words are unmodified" in fmt_note

    # CC-BY 4.0 §3(a)(1)(A)(iv) warranty disclaimer + CC-BY-SA share_alike_notice.
    assert "as-is without warranties" in str(ledger["warranty_disclaimer"]).lower()
    assert "as-is without warranties" in str(policy["warranty_disclaimer"]).lower()
    assert "cc-by-sa" in str(ledger["share_alike_notice"]).lower()
    assert "drm" in str(ledger["share_alike_notice"]).lower()

    # share_alike flags on license_summary and clips.
    lic_by_spdx = {row["spdx_id"]: row for row in ledger["license_summary"]}  # type: ignore[union-attr]
    assert lic_by_spdx["CC-BY-SA-4.0"]["share_alike"] is True
    assert lic_by_spdx["CC-BY-4.0"]["share_alike"] is False

    clips_by_term = {row["term"]: row for row in ledger["clips"]}  # type: ignore[union-attr]
    assert clips_by_term["casa"]["share_alike"] is True
    assert clips_by_term["agua"]["share_alike"] is False
    assert (
        "audio content unmodified"
        not in clips_by_term["casa"]["modification_note"].lower()
    )
    assert "48 khz mono" in clips_by_term["casa"]["modification_note"].lower()
    assert "forced alignment" in clips_by_term["agua"]["modification_note"].lower()
    assert (
        "open-licensed sentence" in clips_by_term["agua"]["modification_note"].lower()
    )

    # commons_studio speaker base_url uses landing URL in .vpack, while clip source_url keeps File: URL!
    assert (
        clips_by_term["casa"]["source_url"]
        == "https://commons.wikimedia.org/wiki/File:(spa)-Saviourofthe-casa.flac"
    )
    contrib_by_name = {
        row["speaker_name"]: row
        for row in ledger["contributors"]  # type: ignore[union-attr]
    }
    assert contrib_by_name["Saviourofthe"]["base_url"] == COMMONS_LANDING_URL

    raw_pack = serialize_vpack(
        lang="es",
        terms=[
            TermEntry(
                lang="es", canonical_key="casa", display_text="casa", clips=[sa_clip]
            )
        ],
        flags=PackFlags.CORE,
    )
    verifier = VpackVerifier(raw_pack)
    assert verifier.speakers[0].base_url == COMMONS_LANDING_URL

    # Verify stage3 row builder and load_commons_studio_candidates also normalize legacy File: base_url.
    cand = AudioCandidate(
        lang="es",
        display_text="casa",
        canonical_key="casa",
        speaker_name="Saviourofthe",
        source_id="lingualibre",
        raw_license="CC BY-SA 4.0",
        source_url="https://commons.wikimedia.org/wiki/File:(spa)-Saviourofthe-casa.flac",
        base_url="https://commons.wikimedia.org/wiki/File:",
        slug="(spa)-Saviourofthe-casa.flac",
        audio_url="https://upload.wikimedia.org/casa.flac",
    )
    row = _verified_row_from_candidate(cand, origin="top_freq")
    assert row["base_url"] == COMMONS_LANDING_URL
    assert row["source_url"] == cand.source_url

    studio_dir = tmp_path / "studio"
    audio_file = studio_dir / "es" / "04_audio" / "casa.wav"
    write_calibrated_wav(audio_file)
    (studio_dir / "es" / "04_manifest.jsonl").write_text(
        json.dumps(
            {
                "lang": "es",
                "display_text": "casa",
                "canonical_key": "casa",
                "speaker_name": "Saviourofthe",
                "raw_license": "CC-BY-SA-4.0",
                "source_url": "https://commons.wikimedia.org/wiki/File:(spa)-Saviourofthe-casa.flac",
                "base_url": "https://commons.wikimedia.org/wiki/File:",
                "slug": "(spa)-Saviourofthe-casa.flac",
                "local_audio_path": "04_audio/casa.wav",
            }
        )
        + "\n",
        encoding="utf-8",
    )
    loaded = load_commons_studio_candidates("es", studio_dir)
    assert len(loaded) == 1
    assert loaded[0].base_url == COMMONS_LANDING_URL
    assert (
        loaded[0].source_url
        == "https://commons.wikimedia.org/wiki/File:(spa)-Saviourofthe-casa.flac"
    )


@pytest.mark.parametrize(
    "bad_license",
    [
        "ARR",
        "CC-BY-4.0; ARR",
        "CC-BY-4.0 / ARR",
        "CC-BY-4.0; all rights reserved",
        "CC-BY-4.0; commercial use prohibited",
        "CC-BY-4.0 / commercial use prohibited",
        "CC-BY-4.0; no commercial",
        "CC-BY-4.0; no derivatives",
        "CC-BY-4.0; custom proprietary rider",
        "CC-BY-4.0 / custom proprietary rider",
        "CC-BY-4.0; GFDL",
        "CC-BY-4.0; CC0-1.0",
        "PD-US",
        "PD-US-expired",
        "PD-gov",
        "PD-old",
        "LGPL-3.0",
        "GPLv2",
        "GNU General Public License",
    ],
)
def test_a1_p1_2_license_classifier_hardening_rejects_restrictions_and_pd_us(
    bad_license: str,
) -> None:
    decision = classify_license(bad_license)
    assert decision.allowed is False, f"Expected rejection for {bad_license!r}"
    assert decision.license_id is None


@pytest.mark.parametrize(
    ("good_license", "expected_id"),
    [
        ("PD", LicenseId.PD),
        ("PDM-1.0", LicenseId.PD),
        ("Public Domain Mark 1.0", LicenseId.PD),
        ("CC0-1.0", LicenseId.CC0_1_0),
        ("CC-BY-4.0 / CC0-1.0", LicenseId.CC0_1_0),
        ("CC BY-SA 3.0 / GFDL", LicenseId.CC_BY_SA_3_0),
    ],
)
def test_a1_p1_2_license_classifier_accepts_global_pd_and_valid_dual_licenses(
    good_license: str, expected_id: LicenseId
) -> None:
    decision = classify_license(good_license)
    assert decision.allowed is True
    assert decision.license_id == expected_id


def test_a1_p1_2_https_urls_and_vpack_writer_reader_invariants() -> None:
    # Cleartext http:// source_url must be rejected by validate_collection_metadata.
    ok, reason = validate_collection_metadata(
        speaker_name="Alice",
        source_id="lingualibre",
        license_id=int(LicenseId.CC_BY_4_0),
        source_url="http://commons.wikimedia.org/wiki/File:Test.wav",
    )
    assert ok is False
    assert "invalid_source_url" in reason

    def _pack_single(clip: ConditionedClip) -> bytes:
        return serialize_vpack(
            lang="es",
            terms=[
                TermEntry(
                    lang="es", canonical_key="hola", display_text="hola", clips=[clip]
                )
            ],
            flags=PackFlags.CORE,
        )

    # Writer rejects empty speaker_name, empty source_id, non-HTTPS base_url, and bad VAD bounds.
    with pytest.raises(VpackFormatError) as exc:
        _pack_single(_clip(speaker="   "))
    assert exc.value.code == VpackErrorCode.INVALID_SPEAKER_RECORD

    with pytest.raises(VpackFormatError) as exc:
        _pack_single(_clip(source_id=""))
    assert exc.value.code == VpackErrorCode.INVALID_SPEAKER_RECORD

    with pytest.raises(VpackFormatError) as exc:
        _pack_single(_clip(base_url="http://insecure.example/"))
    assert exc.value.code == VpackErrorCode.INVALID_SPEAKER_RECORD

    with pytest.raises(VpackFormatError) as exc:
        _pack_single(_clip(speech_start_ms=200, speech_end_ms=200, duration_ms=500))
    assert exc.value.code == VpackErrorCode.INVALID_CLIP_BOUNDS

    with pytest.raises(VpackFormatError) as exc:
        _pack_single(_clip(speech_start_ms=100, speech_end_ms=650, duration_ms=600))
    assert exc.value.code == VpackErrorCode.INVALID_CLIP_BOUNDS

    # Reader also rejects empty speaker_name and vad_start_ms == vad_end_ms in tampered binaries!
    good = _pack_single(_clip())
    hdr = VpackVerifier(good).header

    bad_vad = bytearray(good)
    struct.pack_into("<HH", bad_vad, hdr.clip_off + 16, 200, 200)
    with pytest.raises(VpackFormatError) as exc:
        VpackVerifier(_re_crc(bad_vad))
    assert exc.value.code == VpackErrorCode.INVALID_CLIP_BOUNDS

    bad_spk_name = bytearray(good)
    struct.pack_into("<H", bad_spk_name, hdr.spk_off + 12, 0)  # name_len = 0
    with pytest.raises(VpackFormatError) as exc:
        VpackVerifier(_re_crc(bad_spk_name))
    assert exc.value.code == VpackErrorCode.INVALID_SPEAKER_RECORD


def test_a1_p1_3_true_per_speaker_median_f0_and_timbre_class() -> None:
    """Speaker table stores true median across all clips with f0 > 0, not first clip's f0."""
    # Speaker A's first clip is unvoiced (0.0 Hz), second is an outlier (260 Hz), rest are low (~128 Hz).
    terms = [
        TermEntry(
            lang="es",
            canonical_key="uno",
            display_text="uno",
            clips=[_clip("uno", speaker="Marco", f0_hz=0.0, slug="uno.wav")],
        ),
        TermEntry(
            lang="es",
            canonical_key="dos",
            display_text="dos",
            clips=[_clip("dos", speaker="Marco", f0_hz=260.0, slug="dos.wav")],
        ),
        TermEntry(
            lang="es",
            canonical_key="tres",
            display_text="tres",
            clips=[_clip("tres", speaker="Marco", f0_hz=124.0, slug="tres.wav")],
        ),
        TermEntry(
            lang="es",
            canonical_key="cuatro",
            display_text="cuatro",
            clips=[_clip("cuatro", speaker="Marco", f0_hz=132.0, slug="cuatro.wav")],
        ),
        # Speaker B has even count of positive F0 clips: median(160, 180) = 170 Hz -> MID.
        TermEntry(
            lang="es",
            canonical_key="cinco",
            display_text="cinco",
            clips=[_clip("cinco", speaker="Sofia", f0_hz=160.0, slug="cinco.wav")],
        ),
        TermEntry(
            lang="es",
            canonical_key="seis",
            display_text="seis",
            clips=[_clip("seis", speaker="Sofia", f0_hz=180.0, slug="seis.wav")],
        ),
    ]
    raw = serialize_vpack(lang="es", terms=terms, flags=PackFlags.CORE)
    verifier = VpackVerifier(raw)
    by_name = {s.name: s for s in verifier.speakers}

    # Positive F0s for Marco: [124.0, 132.0, 260.0] -> exact median = 132 Hz -> TimbreClass.LOW!
    assert by_name["Marco"].f0_median_hz == 132
    assert by_name["Marco"].timbre == TimbreClass.LOW
    assert by_name["Sofia"].f0_median_hz == 170
    assert by_name["Sofia"].timbre == TimbreClass.MID


def test_a1_p1_4_bunny_errors_retries_min_terms_pruning_and_dsp_version(
    tmp_path: Path,
) -> None:
    cfg = BunnyVoicesConfig(
        storage_zone="vipi-voices",
        storage_password="secret",
        account_api_key="acct-key",
        pull_zone_id="7204955",
    )

    # 1. _list_remote_dir_checksums: 404 -> empty dict; 401/403/500 -> RuntimeError!
    assert (
        _list_remote_dir_checksums(cfg, "v1/newlang", lambda *_a: (404, b"Not Found"))
        == {}
    )
    for err_status in (401, 403, 500, 503):
        with pytest.raises(RuntimeError, match=f"HTTP {err_status}"):
            _list_remote_dir_checksums(
                cfg, "v1/es", lambda *_a, s=err_status: (s, b"err")
            )

    # 2. Edge purge retries 3 attempts with exponential backoff; non-retryable 401 fails fast.
    sleeps: list[float] = []
    attempts = {"n": 0}

    def _flaky_purge(*_a: object) -> tuple[int, bytes]:
        attempts["n"] += 1
        return (503, b"busy") if attempts["n"] < 3 else (204, b"")

    assert _purge_pull_zone_cache(cfg, _flaky_purge, sleep_fn=sleeps.append) is True
    assert attempts["n"] == 3
    assert sleeps == [0.75, 1.5]

    always_502_sleeps: list[float] = []
    with pytest.raises(RuntimeError, match="HTTP 502"):
        _purge_cdn_url(
            cfg,
            "https://voices.mambovipi.app/v1/catalog-v1.json",
            lambda *_a: (502, b"bad gateway"),
            sleep_fn=always_502_sleeps.append,
        )
    assert always_502_sleeps == [0.75, 1.5]

    auth_sleeps: list[float] = []
    with pytest.raises(RuntimeError, match="HTTP 401"):
        _purge_cdn_url(
            cfg,
            "https://voices.mambovipi.app/v1/catalog-v1.json",
            lambda *_a: (401, b"unauthorized"),
            sleep_fn=auth_sleeps.append,
        )
    assert auth_sleeps == []

    # 3. merge_catalog prunes stale output_dir/v1/<lang> on --min-terms skip + master notices fields
    #    + quality-report.json stamps dsp_version == CONDITION_CACHE_VERSION!
    wav = write_calibrated_wav(tmp_path / "seed.wav")
    shard = tmp_path / "shard"
    for lang, words in [("es", ["hola", "gracias", "agua"]), ("ht", ["bonjou"])]:
        cands = [
            AudioCandidate(
                lang=lang,
                display_text=w,
                canonical_key=w,
                speaker_name=f"Spk_{lang}",
                source_id=COMMONS_STUDIO_SOURCE_ID,
                raw_license="CC BY-SA 4.0",
                source_url=f"https://commons.wikimedia.org/wiki/File:{lang}_{w}.wav",
                base_url=COMMONS_LANDING_URL,
                slug=f"{lang}_{w}.wav",
                local_audio_path=wav,
                region_tag=lang,
                is_studio=True,
            )
            for w in words
        ]
        rep = run_build_pipeline(
            lang=lang, candidates=cands, output_dir=shard, workers=1
        )
        qrep = json.loads(
            Path(str(rep["quality_report_path"])).read_text(encoding="utf-8")
        )
        assert qrep["dsp_version"] == CONDITION_CACHE_VERSION

    merged = tmp_path / "merged"
    # First merge without min_terms creates both v1/es and v1/ht.
    merge_catalog([shard], merged, copy_assets=True, min_terms=0)
    assert (merged / "v1" / "ht").is_dir()
    assert (merged / "ht-quality-report.json").is_file()

    # Re-merge with min_terms=2 MUST prune stale merged/v1/ht while preserving shard/v1/ht!
    merge_rep = merge_catalog([shard], merged, copy_assets=True, min_terms=2)
    assert merge_rep["languages"] == ["es"]
    assert not (merged / "v1" / "ht").exists()
    assert not (merged / "ht-quality-report.json").exists()
    assert (shard / "v1" / "ht").is_dir()

    master = json.loads(
        (merged / "v1" / "THIRD_PARTY_AUDIO_NOTICES.json").read_text(encoding="utf-8")
    )
    assert "as-is without warranties" in master["warranty_disclaimer"].lower()
    assert "cc-by-sa" in master["share_alike_notice"].lower()
    assert master["license_summary"][0]["share_alike"] is True

    # Fail-fast without pull_zone_id when >10 assets change unless --no-purge (purge_catalog=False).
    cfg_no_pz = BunnyVoicesConfig(
        storage_zone="vipi-voices",
        storage_password="secret",
        account_api_key="acct-key",
        pull_zone_id="",
    )
    eleven_assets = [f"v1/es/b/{i:02x}.vpack" for i in range(11)]
    with pytest.raises(ValueError, match="BUNNY_VOICES_PULL_ZONE_ID"):
        _plan_edge_purge(
            eleven_assets, config=cfg_no_pz, purge_catalog=True, purge_pullzone=True
        )
    assert _plan_edge_purge(
        eleven_assets, config=cfg_no_pz, purge_catalog=False, purge_pullzone=False
    ) == (False, [])
    rep_no_purge = upload_cdn_tree(
        merged,
        cfg_no_pz,
        dry_run=True,
        skip_remote_check=True,
        purge_catalog=False,
    )
    assert rep_no_purge["pullzone_will_purge"] is False


def test_a1_p2_1_dsp_cache_v3_signature_tail_drop_hpf_selector_and_cdn_base_url(
    tmp_path: Path,
) -> None:
    # 1. DSP cache v3 key stays bit-for-bit identical for v3 constants, but future drift changes key!
    wav = write_calibrated_wav(tmp_path / "sig.wav")
    assert CONDITION_CACHE_VERSION == 3
    assert DSP_CONFIG_SIGNATURE == V3_BASELINE_DSP_CONFIG_SIGNATURE

    file_digest = sha256_path(wav)
    legacy_spec = f"vipi-dsp-v3|dsp_v3|20k|pre=100|tail=180|fi=5|fo=10|150|6000|-45.0000|6.0000|{file_digest}"
    expected_legacy_key = hashlib.sha256(legacy_spec.encode("utf-8")).hexdigest()
    actual_key = compute_audio_cache_key(
        wav,
        bitrate="20k",
        min_duration_ms=150,
        max_duration_ms=6000,
        min_rms_dbfs=-45.0,
        min_snr_db=6.0,
    )
    assert actual_key == expected_legacy_key

    drifted_sig = build_dsp_config_signature(hpf_hz=120)
    assert drifted_sig != DSP_CONFIG_SIGNATURE
    drifted_key = compute_audio_cache_key(
        wav,
        bitrate="20k",
        min_duration_ms=150,
        max_duration_ms=6000,
        min_rms_dbfs=-45.0,
        min_snr_db=6.0,
        dsp_config_signature=drifted_sig,
    )
    assert drifted_key != actual_key

    # 2. tail_drop_db uses hpf_wav (90 Hz HPF domain), so sub-90 Hz rumble / DC offset in
    #    raw_wav (removed by 90 Hz HPF) does NOT drag down dry_score via mismatched domains!
    sr = 48000
    clean_wav = write_calibrated_wav(tmp_path / "clean_no_hum.wav")
    with wave.open(str(clean_wav), "rb") as wf:
        raw_arr = array.array("h")
        raw_arr.frombytes(wf.readframes(wf.getnframes()))
    # Add DC offset + 8 Hz subsonic rumble (-16 dBFS) throughout: 90 Hz HPF strips it >40 dB,
    # while raw_wav retains full -16 dBFS energy in the release tail!
    hum_arr = array.array(
        "h",
        [
            max(
                -32768,
                min(
                    32767,
                    int(
                        round(
                            raw_arr[i]
                            + 0.18 * 32767.0
                            + 0.06 * 32767.0 * math.sin(2.0 * math.pi * 8.0 * i / sr)
                        )
                    ),
                ),
            )
            for i in range(len(raw_arr))
        ],
    )
    hum_wav = tmp_path / "studio_with_20hz_rumble.wav"
    with wave.open(str(hum_wav), "wb") as wf:
        wf.setnchannels(1)
        wf.setsampwidth(2)
        wf.setframerate(sr)
        wf.writeframes(hum_arr.tobytes())

    hpf_hum = tmp_path / "hpf_hum.wav"
    subprocess.run(
        [
            "ffmpeg",
            "-hide_banner",
            "-nostdin",
            "-y",
            "-i",
            str(hum_wav),
            "-af",
            "highpass=f=90:poles=2,lowpass=f=11000:poles=2",
            "-ac",
            "1",
            "-ar",
            "48000",
            "-c:a",
            "pcm_s16le",
            str(hpf_hum),
        ],
        check=True,
        capture_output=True,
    )
    hum_analysis = analyze_wav_48k(hpf_hum, raw_wav_path=hum_wav)
    # Non-tautology proof: measuring tail_drop_db on raw_wav (omitting hpf_samples) drops score
    # sharply because raw_wav tail RMS includes the 20 Hz rumble, whereas hpf_wav domain passes!
    broken_raw_tail_score = compute_acoustic_studio_score(hum_arr, sr, hum_analysis)
    assert hum_analysis.acoustic_studio_score >= 0.85
    assert hum_analysis.acoustic_studio_score > broken_raw_tail_score + 0.15
    assert condition_audio_file(hum_wav).acoustic_studio_score >= 0.85

    # 3. selector.py: no in-place ANCHOR mutation + secondary quality >= 0.55 + skip generic base lang!
    anchor_clip = _clip(
        "hola",
        speaker="AnchorMX",
        region="es-MX",
        quality_score=0.92,
        clip_flags=ClipFlags.STUDIO,
    )
    generic_es_clip = _clip(
        "hola",
        speaker="GenericES",
        region="es",
        quality_score=0.90,
        clip_flags=ClipFlags.STUDIO,
    )
    low_q_es_clip = _clip(
        "hola",
        speaker="CrushedES",
        region="es-ES",
        quality_score=0.40,
        clip_flags=ClipFlags.STUDIO,
    )
    good_ar_clip = _clip(
        "hola",
        speaker="GoodAR",
        region="es-AR",
        quality_score=0.88,
        clip_flags=ClipFlags.STUDIO,
    )
    ranker = SurfaceFrequencyRanker("es", use_wordfreq=False)
    sel = select_pack_terms(
        "es",
        [anchor_clip, generic_es_clip, low_q_es_clip, good_ar_clip],
        ranker,
        max_core_terms=10,
        secondary_accent_top_n=10,
        max_secondary_accents_core=2,
    )
    # Input clip MUST NOT be mutated in place!
    assert ClipFlags.ANCHOR not in anchor_clip.clip_flags
    chosen = sel.core_terms[0].clips
    assert ClipFlags.ANCHOR in chosen[0].clip_flags
    assert chosen[0].speaker_name == "AnchorMX"
    # Generic "es" skipped because regional "es-MX" won; low-quality "es-ES" (<0.55) rejected;
    # clean regional "es-AR" admitted!
    assert [c.speaker_name for c in chosen] == ["AnchorMX", "GoodAR"]

    # 4. catalog_validation.py rejects missing / empty cdn_base_url instead of silently defaulting!
    base_manifest: dict[str, object] = {
        "schema_version": 1,
        "languages": [],
    }
    with pytest.raises(CatalogValidationError, match="cdn_base_url"):
        validate_catalog_manifest_parity(base_manifest)
    with pytest.raises(CatalogValidationError, match="cdn_base_url"):
        validate_catalog_manifest_parity({**base_manifest, "cdn_base_url": ""})
    with pytest.raises(CatalogValidationError, match="cdn_base_url"):
        validate_catalog_manifest_parity({**base_manifest, "cdn_base_url": "   "})
